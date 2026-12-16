/*
 * libfusedircache.so — LD_PRELOAD FUSE directory-entry cache and VFAT ioctl filter
 *
 * Mitigates the Android FUSE + Wine ntdll O(N^2) directory-scan bottleneck on
 * /storage/emulated/0 (FUSE_SUPER_MAGIC = 0x65735546), where Wine's
 * find_file_in_dir() and NtQueryDirectoryFile() repeatedly scan directories
 * through libc opendir()/fdopendir()/readdir()/closedir() and probe
 * ioctl(fd, VFAT_IOCTL_READDIR_BOTH, ...).
 *
 * Design invariants:
 * - Pure pass-through when PRISM_FUSE_DIRCACHE=0.
 * - Activates ONLY for directories on FUSE_SUPER_MAGIC (0x65735546); native
 *   f2fs/ext4/tmpfs/proc pass directly through to Bionic.
 * - Never inspects or modifies real Bionic DIR internals; virtual DIR* handles
 *   come exclusively from a static pool identified by address-range check.
 * - No mutex is ever held across blocking syscalls or heap free().
 * - pthread_atfork() protects lock state across Wine's frequent fork() calls.
 * - All non-intercepted open/openat/ioctl calls chain via dlsym(RTLD_NEXT) so
 *   downstream LD_PRELOAD libraries (e.g. libfakeinput.so) continue to run.
 */

#define _GNU_SOURCE
#define BIONIC_IOCTL_NO_SIGNEDNESS_OVERLOAD

#include <dirent.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/magic.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <sys/vfs.h>
#include <time.h>
#include <unistd.h>

#ifdef __ANDROID__
#include <android/log.h>
#endif

#ifndef FUSE_SUPER_MAGIC
#define FUSE_SUPER_MAGIC 0x65735546
#endif

#define VFAT_IOCTL_READDIR_BOTH_CMD 0x82307201U

#define CACHE_CAPACITY      64
#define VDIR_POOL_SIZE      512
#define VDIR_MAGIC          0x46555345U /* 'FUSE' */
#define DEFAULT_TTL_MS      3000ULL
#define MIN_TTL_MS          50ULL
#define MAX_TTL_MS          30000ULL
#define MAX_ENTRIES_PER_DIR 16384U
#define GETDENTS_BUF_SIZE   32768U

#define EXPORT __attribute__((visibility("default")))

_Static_assert(sizeof(struct dirent) == sizeof(struct dirent64),
               "struct dirent and struct dirent64 must match in size");
_Static_assert(offsetof(struct dirent, d_name) == offsetof(struct dirent64, d_name),
               "struct dirent and struct dirent64 d_name offset must match");

/* Kernel ABI layout for SYS_getdents64. */
struct kernel_dirent64 {
    uint64_t       d_ino;
    int64_t        d_off;
    unsigned short d_reclen;
    unsigned char  d_type;
    char           d_name[];
};

typedef struct fuse_dir_snapshot {
    atomic_int      refcount;
    dev_t           dev;
    ino_t           ino;
    struct timespec mtim;
    struct timespec ctim;
    uint64_t        cached_ms;
    uint64_t        epoch;
    size_t          count;
    struct dirent  *entries;
} fuse_dir_snapshot_t;

typedef struct cache_slot {
    fuse_dir_snapshot_t *snap;
    uint64_t             last_used;
} cache_slot_t;

typedef struct vdir_handle {
    atomic_int           in_use;
    uint32_t             magic;
    int                  fd;
    size_t               index;
    fuse_dir_snapshot_t *snap;
    struct dirent        scratch;
} vdir_handle_t;

/* Real libc / downstream LD_PRELOAD function pointers. */
static DIR *(*real_opendir)(const char *) = NULL;
static DIR *(*real_fdopendir)(int) = NULL;
static struct dirent *(*real_readdir)(DIR *) = NULL;
static struct dirent64 *(*real_readdir64)(DIR *) = NULL;
static int (*real_readdir_r)(DIR *, struct dirent *, struct dirent **) = NULL;
static int (*real_readdir64_r)(DIR *, struct dirent64 *, struct dirent64 **) = NULL;
static int (*real_closedir)(DIR *) = NULL;
static void (*real_rewinddir)(DIR *) = NULL;
static long (*real_telldir)(DIR *) = NULL;
static void (*real_seekdir)(DIR *, long) = NULL;
static int (*real_dirfd)(DIR *) = NULL;

static int (*real_ioctl)(int, int, ...) = NULL;

static int (*real_open)(const char *, int, ...) = NULL;
static int (*real_open64)(const char *, int, ...) = NULL;
static int (*real_openat)(int, const char *, int, ...) = NULL;
static int (*real_openat64)(int, const char *, int, ...) = NULL;
static int (*real_creat)(const char *, mode_t) = NULL;
static int (*real_creat64)(const char *, mode_t) = NULL;
static int (*real_unlink)(const char *) = NULL;
static int (*real_unlinkat)(int, const char *, int) = NULL;
static int (*real_rename)(const char *, const char *) = NULL;
static int (*real_renameat)(int, const char *, int, const char *) = NULL;
static int (*real_renameat2)(int, const char *, int, const char *, unsigned int) = NULL;
static int (*real_mkdir)(const char *, mode_t) = NULL;
static int (*real_mkdirat)(int, const char *, mode_t) = NULL;
static int (*real_rmdir)(const char *) = NULL;
static int (*real_link)(const char *, const char *) = NULL;
static int (*real_linkat)(int, const char *, int, const char *, int) = NULL;
static int (*real_symlink)(const char *, const char *) = NULL;
static int (*real_symlinkat)(const char *, int, const char *) = NULL;

/* Global state. Lock order (atfork only): g_cache_lock -> g_vdir_lock. */
static pthread_mutex_t g_cache_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_mutex_t g_vdir_lock  = PTHREAD_MUTEX_INITIALIZER;

static cache_slot_t  g_cache[CACHE_CAPACITY];
static uint64_t      g_lru_clock = 0;
static vdir_handle_t g_vdir_pool[VDIR_POOL_SIZE];

static atomic_uint_fast64_t g_mutation_epoch = 1;

static pthread_once_t     g_init_once   = PTHREAD_ONCE_INIT;
static atomic_int         g_initialized = 0;
static atomic_uintptr_t   g_init_tid    = 0;

static int      g_disabled    = 0;
static int      g_log_enabled = 0;
static uint64_t g_ttl_ms      = DEFAULT_TTL_MS;

/* Optional diagnostics (only printed when PRISM_FUSE_DIRCACHE_LOG=1). */
static atomic_uint_fast64_t g_stat_hits          = 0;
static atomic_uint_fast64_t g_stat_misses        = 0;
static atomic_uint_fast64_t g_stat_invalidations = 0;
static atomic_uint_fast64_t g_stat_ioctl_blocked = 0;

static void log_info(const char *fmt, ...) {
    if (!g_log_enabled) return;
    va_list ap;
    va_start(ap, fmt);
#ifdef __ANDROID__
    __android_log_vprint(ANDROID_LOG_INFO, "FuseDirCache", fmt, ap);
#else
    vfprintf(stderr, fmt, ap);
    fputc('\n', stderr);
#endif
    va_end(ap);
}

static uint64_t monotonic_ms(void) {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) {
        return 0;
    }
    return (uint64_t)ts.tv_sec * 1000ULL + (uint64_t)(ts.tv_nsec / 1000000L);
}

static inline int raw_fstat(int fd, struct stat *st) {
#if defined(__aarch64__) && defined(SYS_fstat)
    return (int)syscall(SYS_fstat, fd, st);
#else
    return fstat(fd, st);
#endif
}

static inline int raw_close(int fd) {
    return (int)syscall(SYS_close, fd);
}

static inline int is_fuse_fd(int fd) {
    if (fd < 0) return 0;
    struct statfs sfs;
    if (fstatfs(fd, &sfs) != 0) return 0;
    return (uint64_t)sfs.f_type == (uint64_t)FUSE_SUPER_MAGIC;
}

static inline void bump_mutation_epoch(void) {
    atomic_fetch_add_explicit(&g_mutation_epoch, 1, memory_order_release);
    atomic_fetch_add_explicit(&g_stat_invalidations, 1, memory_order_relaxed);
}

static inline void maybe_bump_epoch_for_fd(int fd) {
    if (fd < 0) return;
    int saved = errno;
    struct statfs sfs;
    /* Only FUSE (or conservative fallback if fstatfs fails) invalidates FUSE cache. */
    if (fstatfs(fd, &sfs) != 0 || (uint64_t)sfs.f_type == (uint64_t)FUSE_SUPER_MAGIC) {
        bump_mutation_epoch();
    }
    errno = saved;
}

static inline int open_needs_mode(int flags) {
    if (flags & O_CREAT) return 1;
#ifdef O_TMPFILE
    /* O_TMPFILE is a multi-bit flag (__O_TMPFILE | O_DIRECTORY); test full mask. */
    if ((flags & O_TMPFILE) == O_TMPFILE) return 1;
#endif
    return 0;
}

static void atfork_prepare(void) {
    pthread_mutex_lock(&g_cache_lock);
    pthread_mutex_lock(&g_vdir_lock);
}

static void atfork_parent(void) {
    pthread_mutex_unlock(&g_vdir_lock);
    pthread_mutex_unlock(&g_cache_lock);
}

static void atfork_child(void) {
    pthread_mutex_unlock(&g_vdir_lock);
    pthread_mutex_unlock(&g_cache_lock);
}

static void resolve_symbol(void **dst, const char *name) {
    *dst = dlsym(RTLD_NEXT, name);
}

static void do_init(void) {
    int saved_errno = errno;
    atomic_store_explicit(&g_init_tid, (uintptr_t)syscall(SYS_gettid), memory_order_relaxed);

    const char *env_enable = getenv("PRISM_FUSE_DIRCACHE");
    if (env_enable != NULL &&
        (strcmp(env_enable, "0") == 0 ||
         strcasecmp(env_enable, "false") == 0 ||
         strcasecmp(env_enable, "off") == 0)) {
        g_disabled = 1;
    }

    const char *env_ttl = getenv("PRISM_FUSE_DIRCACHE_TTL_MS");
    if (env_ttl != NULL && env_ttl[0] != '\0') {
        char *endptr = NULL;
        unsigned long long v = strtoull(env_ttl, &endptr, 10);
        if (endptr != env_ttl && *endptr == '\0') {
            if (v < MIN_TTL_MS) v = MIN_TTL_MS;
            if (v > MAX_TTL_MS) v = MAX_TTL_MS;
            g_ttl_ms = (uint64_t)v;
        }
    }

    const char *env_log = getenv("PRISM_FUSE_DIRCACHE_LOG");
    if (env_log != NULL && strcmp(env_log, "1") == 0) {
        g_log_enabled = 1;
    }

    resolve_symbol((void **)&real_opendir,     "opendir");
    resolve_symbol((void **)&real_fdopendir,   "fdopendir");
    resolve_symbol((void **)&real_readdir,     "readdir");
    resolve_symbol((void **)&real_readdir64,   "readdir64");
    resolve_symbol((void **)&real_readdir_r,   "readdir_r");
    resolve_symbol((void **)&real_readdir64_r, "readdir64_r");
    resolve_symbol((void **)&real_closedir,    "closedir");
    resolve_symbol((void **)&real_rewinddir,   "rewinddir");
    resolve_symbol((void **)&real_telldir,     "telldir");
    resolve_symbol((void **)&real_seekdir,     "seekdir");
    resolve_symbol((void **)&real_dirfd,       "dirfd");

    if (!real_readdir64) {
        real_readdir64 = (struct dirent64 *(*)(DIR *))real_readdir;
    }
    if (!real_readdir64_r) {
        real_readdir64_r = (int (*)(DIR *, struct dirent64 *, struct dirent64 **))real_readdir_r;
    }

    resolve_symbol((void **)&real_ioctl,     "ioctl");

    resolve_symbol((void **)&real_open,      "open");
    resolve_symbol((void **)&real_open64,    "open64");
    resolve_symbol((void **)&real_openat,    "openat");
    resolve_symbol((void **)&real_openat64,  "openat64");
    resolve_symbol((void **)&real_creat,     "creat");
    resolve_symbol((void **)&real_creat64,   "creat64");
    resolve_symbol((void **)&real_unlink,    "unlink");
    resolve_symbol((void **)&real_unlinkat,  "unlinkat");
    resolve_symbol((void **)&real_rename,    "rename");
    resolve_symbol((void **)&real_renameat,  "renameat");
    resolve_symbol((void **)&real_renameat2, "renameat2");
    resolve_symbol((void **)&real_mkdir,     "mkdir");
    resolve_symbol((void **)&real_mkdirat,   "mkdirat");
    resolve_symbol((void **)&real_rmdir,     "rmdir");
    resolve_symbol((void **)&real_link,      "link");
    resolve_symbol((void **)&real_linkat,    "linkat");
    resolve_symbol((void **)&real_symlink,   "symlink");
    resolve_symbol((void **)&real_symlinkat, "symlinkat");

    if (!real_open64)   real_open64   = real_open;
    if (!real_openat64) real_openat64 = real_openat;
    if (!real_creat64)  real_creat64  = real_creat;

    (void)pthread_atfork(atfork_prepare, atfork_parent, atfork_child);

    atomic_store_explicit(&g_init_tid, 0, memory_order_relaxed);
    atomic_store_explicit(&g_initialized, 1, memory_order_release);

    log_info("init: disabled=%d ttl_ms=%llu pid=%d",
             g_disabled, (unsigned long long)g_ttl_ms, (int)getpid());
    errno = saved_errno;
}

static inline int ensure_init(void) {
    if (atomic_load_explicit(&g_initialized, memory_order_acquire)) {
        return 1;
    }
    uintptr_t init_tid = atomic_load_explicit(&g_init_tid, memory_order_relaxed);
    if (init_tid != 0 && init_tid == (uintptr_t)syscall(SYS_gettid)) {
        return 0;
    }
    pthread_once(&g_init_once, do_init);
    return 1;
}

__attribute__((constructor))
static void fusedircache_ctor(void) {
    ensure_init();
}

__attribute__((destructor))
static void fusedircache_dtor(void) {
    if (g_log_enabled && atomic_load_explicit(&g_initialized, memory_order_acquire)) {
        log_info("exit pid=%d hits=%llu misses=%llu invalidations=%llu ioctl_blocked=%llu",
                 (int)getpid(),
                 (unsigned long long)atomic_load_explicit(&g_stat_hits, memory_order_relaxed),
                 (unsigned long long)atomic_load_explicit(&g_stat_misses, memory_order_relaxed),
                 (unsigned long long)atomic_load_explicit(&g_stat_invalidations, memory_order_relaxed),
                 (unsigned long long)atomic_load_explicit(&g_stat_ioctl_blocked, memory_order_relaxed));
    }
}

/* Address-range check: NEVER dereferences unknown DIR* pointers. */
static inline int is_vdir_ptr(const DIR *dirp) {
    uintptr_t p    = (uintptr_t)dirp;
    uintptr_t base = (uintptr_t)&g_vdir_pool[0];
    uintptr_t end  = (uintptr_t)&g_vdir_pool[VDIR_POOL_SIZE];
    if (p < base || p >= end) {
        return 0;
    }
    return ((p - base) % sizeof(vdir_handle_t)) == 0;
}

static void snapshot_unref(fuse_dir_snapshot_t *snap) {
    if (!snap) return;
    if (atomic_fetch_sub_explicit(&snap->refcount, 1, memory_order_acq_rel) == 1) {
        free(snap->entries);
        free(snap);
    }
}

static inline int timespec_eq(struct timespec a, struct timespec b) {
    return a.tv_sec == b.tv_sec && a.tv_nsec == b.tv_nsec;
}

static inline int snapshot_valid(const fuse_dir_snapshot_t *s,
                                 const struct stat *st,
                                 uint64_t now_ms,
                                 uint64_t cur_epoch) {
    return s->epoch == cur_epoch &&
           timespec_eq(s->mtim, st->st_mtim) &&
           timespec_eq(s->ctim, st->st_ctim) &&
           now_ms >= s->cached_ms &&
           (now_ms - s->cached_ms) <= g_ttl_ms;
}

static fuse_dir_snapshot_t *cache_lookup(const struct stat *st,
                                         uint64_t now_ms,
                                         uint64_t cur_epoch) {
    fuse_dir_snapshot_t *hit = NULL;
    fuse_dir_snapshot_t *stale = NULL;

    pthread_mutex_lock(&g_cache_lock);
    for (int i = 0; i < CACHE_CAPACITY; i++) {
        fuse_dir_snapshot_t *s = g_cache[i].snap;
        if (!s) continue;
        if (s->dev == st->st_dev && s->ino == st->st_ino) {
            if (snapshot_valid(s, st, now_ms, cur_epoch)) {
                atomic_fetch_add_explicit(&s->refcount, 1, memory_order_relaxed);
                g_cache[i].last_used = ++g_lru_clock;
                hit = s;
            } else {
                stale = s;
                g_cache[i].snap = NULL;
                g_cache[i].last_used = 0;
            }
            break;
        }
    }
    pthread_mutex_unlock(&g_cache_lock);

    if (stale) {
        snapshot_unref(stale);
    }
    return hit;
}

static void cache_insert(fuse_dir_snapshot_t *snap) {
    if (!snap) return;

    /* Skip caching if a mutation already occurred while reading entries. */
    if (snap->epoch != atomic_load_explicit(&g_mutation_epoch, memory_order_acquire)) {
        return;
    }

    fuse_dir_snapshot_t *evicted = NULL;

    pthread_mutex_lock(&g_cache_lock);
    int target = -1;
    int empty_slot = -1;
    int lru_slot = 0;
    uint64_t lru_val = UINT64_MAX;

    for (int i = 0; i < CACHE_CAPACITY; i++) {
        fuse_dir_snapshot_t *s = g_cache[i].snap;
        if (!s) {
            if (empty_slot < 0) empty_slot = i;
            continue;
        }
        if (s->dev == snap->dev && s->ino == snap->ino) {
            target = i;
            break;
        }
        if (g_cache[i].last_used < lru_val) {
            lru_val = g_cache[i].last_used;
            lru_slot = i;
        }
    }

    if (target < 0) {
        target = (empty_slot >= 0) ? empty_slot : lru_slot;
    }

    evicted = g_cache[target].snap;
    atomic_fetch_add_explicit(&snap->refcount, 1, memory_order_relaxed);
    g_cache[target].snap = snap;
    g_cache[target].last_used = ++g_lru_clock;
    pthread_mutex_unlock(&g_cache_lock);

    if (evicted) {
        snapshot_unref(evicted);
    }
}

/* Read all directory entries from fd (assumed at offset 0) into a new snapshot. */
static fuse_dir_snapshot_t *read_dir_snapshot(int fd,
                                              const struct stat *st,
                                              uint64_t pre_epoch) {
    unsigned char *buf = (unsigned char *)malloc(GETDENTS_BUF_SIZE);
    if (!buf) {
        return NULL;
    }

    size_t cap = 64;
    size_t count = 0;
    struct dirent *entries = (struct dirent *)malloc(cap * sizeof(struct dirent));
    if (!entries) {
        free(buf);
        return NULL;
    }

    for (;;) {
        ssize_t nread = syscall(SYS_getdents64, fd, buf, GETDENTS_BUF_SIZE);
        if (nread < 0) {
            if (errno == EINTR) continue;
            goto fail;
        }
        if (nread == 0) {
            break;
        }

        size_t bpos = 0;
        const size_t hdr_size = offsetof(struct kernel_dirent64, d_name);
        while (bpos < (size_t)nread) {
            if ((size_t)nread - bpos < hdr_size) {
                goto fail;
            }

            struct kernel_dirent64 d64;
            memcpy(&d64, buf + bpos, hdr_size);
            if (d64.d_reclen < hdr_size || bpos + d64.d_reclen > (size_t)nread) {
                goto fail;
            }

            if (count >= MAX_ENTRIES_PER_DIR) {
                goto fail;
            }
            if (count == cap) {
                size_t new_cap = cap * 2;
                if (new_cap > MAX_ENTRIES_PER_DIR) new_cap = MAX_ENTRIES_PER_DIR;
                struct dirent *grown = (struct dirent *)realloc(entries, new_cap * sizeof(struct dirent));
                if (!grown) {
                    goto fail;
                }
                entries = grown;
                cap = new_cap;
            }

            const char *name_ptr = (const char *)(buf + bpos + hdr_size);
            size_t max_name_bytes = d64.d_reclen - hdr_size;
            size_t name_len = strnlen(name_ptr, max_name_bytes);
            if (name_len >= sizeof(entries[0].d_name)) {
                name_len = sizeof(entries[0].d_name) - 1;
            }

            struct dirent *dst = &entries[count++];
            memset(dst, 0, sizeof(*dst));
            dst->d_ino    = (ino_t)d64.d_ino;
            dst->d_off    = (off64_t)d64.d_off;
            dst->d_reclen = (unsigned short)(offsetof(struct dirent, d_name) + name_len + 1);
            dst->d_type   = d64.d_type;
            memcpy(dst->d_name, name_ptr, name_len);
            dst->d_name[name_len] = '\0';

            bpos += d64.d_reclen;
        }
    }

    free(buf);
    buf = NULL;

    if (count == 0) {
        free(entries);
        entries = NULL;
    } else if (count < cap) {
        struct dirent *shrunk = (struct dirent *)realloc(entries, count * sizeof(struct dirent));
        if (shrunk) entries = shrunk;
    }

    fuse_dir_snapshot_t *snap = (fuse_dir_snapshot_t *)malloc(sizeof(*snap));
    if (!snap) {
        free(entries);
        return NULL;
    }

    atomic_init(&snap->refcount, 1);
    snap->dev       = st->st_dev;
    snap->ino       = st->st_ino;
    snap->mtim      = st->st_mtim;
    snap->ctim      = st->st_ctim;
    snap->cached_ms = monotonic_ms();
    snap->epoch     = pre_epoch;
    snap->count     = count;
    snap->entries   = entries;
    return snap;

fail:
    free(entries);
    free(buf);
    return NULL;
}

static vdir_handle_t *vdir_alloc(int fd, fuse_dir_snapshot_t *snap) {
    vdir_handle_t *chosen = NULL;

    pthread_mutex_lock(&g_vdir_lock);
    for (int i = 0; i < VDIR_POOL_SIZE; i++) {
        if (atomic_load_explicit(&g_vdir_pool[i].in_use, memory_order_relaxed) == 0) {
            chosen = &g_vdir_pool[i];
            chosen->fd    = fd;
            chosen->index = 0;
            chosen->snap  = snap;
            chosen->magic = VDIR_MAGIC;
            atomic_store_explicit(&chosen->in_use, 1, memory_order_release);
            break;
        }
    }
    pthread_mutex_unlock(&g_vdir_lock);

    return chosen;
}

static fuse_dir_snapshot_t *get_or_load_snapshot(int fd, const struct stat *st) {
    uint64_t now_ms = monotonic_ms();
    uint64_t cur_epoch = atomic_load_explicit(&g_mutation_epoch, memory_order_acquire);

    fuse_dir_snapshot_t *snap = cache_lookup(st, now_ms, cur_epoch);
    if (snap) {
        atomic_fetch_add_explicit(&g_stat_hits, 1, memory_order_relaxed);
        return snap;
    }

    atomic_fetch_add_explicit(&g_stat_misses, 1, memory_order_relaxed);

    uint64_t pre_epoch = atomic_load_explicit(&g_mutation_epoch, memory_order_acquire);
    snap = read_dir_snapshot(fd, st, pre_epoch);
    if (!snap) {
        return NULL;
    }

    cache_insert(snap);
    return snap;
}

static inline DIR *fallback_real_fdopendir(int fd) {
    if (real_fdopendir) return real_fdopendir(fd);
    errno = ENOSYS;
    return NULL;
}

/* =========================================================================
 * Directory stream hooks
 * ========================================================================= */

EXPORT DIR *opendir(const char *name) {
    if (!ensure_init() || g_disabled || name == NULL) {
        if (real_opendir) return real_opendir(name);
        errno = ENOSYS;
        return NULL;
    }

    /* Never bypass downstream LD_PRELOAD hooks (e.g. libfakeinput.so) for /dev/input. */
    if (strcmp(name, "/dev/input") == 0 || strncmp(name, "/dev/input/", 11) == 0) {
        if (real_opendir) return real_opendir(name);
        if (real_openat && real_fdopendir) {
            int dev_fd = real_openat(AT_FDCWD, name, O_RDONLY | O_DIRECTORY | O_CLOEXEC);
            if (dev_fd < 0) return NULL;
            DIR *d = real_fdopendir(dev_fd);
            if (!d) {
                int saved = errno;
                raw_close(dev_fd);
                errno = saved;
            }
            return d;
        }
        errno = ENOSYS;
        return NULL;
    }

    int fd = (int)syscall(SYS_openat, AT_FDCWD, name, O_RDONLY | O_DIRECTORY | O_CLOEXEC);
    if (fd < 0) {
        return NULL;
    }

    if (!is_fuse_fd(fd)) {
        if (!real_fdopendir) {
            raw_close(fd);
            errno = ENOSYS;
            return NULL;
        }
        DIR *d = real_fdopendir(fd);
        if (!d) {
            int saved = errno;
            raw_close(fd);
            errno = saved;
        }
        return d;
    }

    struct stat st;
    if (raw_fstat(fd, &st) == 0 && S_ISDIR(st.st_mode)) {
        fuse_dir_snapshot_t *snap = get_or_load_snapshot(fd, &st);
        if (snap) {
            vdir_handle_t *v = vdir_alloc(fd, snap);
            if (v) {
                return (DIR *)v;
            }
            snapshot_unref(snap);
        }
        (void)lseek(fd, 0, SEEK_SET);
    }

    if (!real_fdopendir) {
        raw_close(fd);
        errno = ENOSYS;
        return NULL;
    }
    DIR *d = real_fdopendir(fd);
    if (!d) {
        int saved = errno;
        raw_close(fd);
        errno = saved;
    }
    return d;
}

EXPORT DIR *fdopendir(int fd) {
    if (!ensure_init() || g_disabled || fd < 0) {
        return fallback_real_fdopendir(fd);
    }

    if (!is_fuse_fd(fd)) {
        return fallback_real_fdopendir(fd);
    }

    struct stat st;
    if (raw_fstat(fd, &st) != 0) {
        return fallback_real_fdopendir(fd);
    }
    if (!S_ISDIR(st.st_mode)) {
        /* POSIX: fdopendir failure must NOT close fd. */
        errno = ENOTDIR;
        return NULL;
    }

    int fl = fcntl(fd, F_GETFL);
    if (fl < 0 || (fl & O_ACCMODE) == O_WRONLY
#ifdef O_PATH
        || (fl & O_PATH)
#endif
    ) {
        return fallback_real_fdopendir(fd);
    }

    /* Preserve non-zero pre-seeked stream positions by delegating to Bionic. */
    off_t cur_off = lseek(fd, 0, SEEK_CUR);
    if (cur_off != 0) {
        return fallback_real_fdopendir(fd);
    }

    fuse_dir_snapshot_t *snap = get_or_load_snapshot(fd, &st);
    if (snap) {
        vdir_handle_t *v = vdir_alloc(fd, snap);
        if (v) {
            return (DIR *)v;
        }
        snapshot_unref(snap);
    }

    (void)lseek(fd, 0, SEEK_SET);
    return fallback_real_fdopendir(fd);
}

static struct dirent *vdir_readdir_next(DIR *dirp) {
    vdir_handle_t *v = (vdir_handle_t *)dirp;
    struct dirent *ret = NULL;

    pthread_mutex_lock(&g_vdir_lock);
    if (atomic_load_explicit(&v->in_use, memory_order_relaxed) == 1 &&
        v->magic == VDIR_MAGIC &&
        v->snap != NULL) {
        if (v->index < v->snap->count) {
            v->scratch = v->snap->entries[v->index++];
            ret = &v->scratch;
        }
        /* At EOF: return NULL without modifying errno (POSIX requirement). */
    } else {
        errno = EBADF;
    }
    pthread_mutex_unlock(&g_vdir_lock);

    return ret;
}

EXPORT struct dirent *readdir(DIR *dirp) {
    if (is_vdir_ptr(dirp)) {
        return vdir_readdir_next(dirp);
    }
    if (ensure_init() && real_readdir) {
        return real_readdir(dirp);
    }
    errno = ENOSYS;
    return NULL;
}

EXPORT struct dirent64 *readdir64(DIR *dirp) {
    if (is_vdir_ptr(dirp)) {
        return (struct dirent64 *)vdir_readdir_next(dirp);
    }
    if (ensure_init() && real_readdir64) {
        return real_readdir64(dirp);
    }
    errno = ENOSYS;
    return NULL;
}

#if defined(__clang__)
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wdeprecated-declarations"
#endif

EXPORT int readdir_r(DIR *dirp, struct dirent *entry, struct dirent **result) {
    if (is_vdir_ptr(dirp)) {
        vdir_handle_t *v = (vdir_handle_t *)dirp;
        int rc = 0;

        pthread_mutex_lock(&g_vdir_lock);
        if (atomic_load_explicit(&v->in_use, memory_order_relaxed) != 1 ||
            v->magic != VDIR_MAGIC ||
            v->snap == NULL) {
            if (result) *result = NULL;
            rc = EBADF;
        } else if (v->index >= v->snap->count) {
            if (result) *result = NULL;
            rc = 0;
        } else {
            if (entry) *entry = v->snap->entries[v->index];
            v->index++;
            if (result) *result = entry;
            rc = 0;
        }
        pthread_mutex_unlock(&g_vdir_lock);
        return rc;
    }

    if (ensure_init() && real_readdir_r) {
        return real_readdir_r(dirp, entry, result);
    }
    if (result) *result = NULL;
    return ENOSYS;
}

EXPORT int readdir64_r(DIR *dirp, struct dirent64 *entry, struct dirent64 **result) {
    if (is_vdir_ptr(dirp)) {
        struct dirent *res = NULL;
        int rc = readdir_r(dirp, (struct dirent *)entry, &res);
        if (result) *result = (struct dirent64 *)res;
        return rc;
    }

    if (ensure_init() && real_readdir64_r) {
        return real_readdir64_r(dirp, entry, result);
    }
    if (result) *result = NULL;
    return ENOSYS;
}

#if defined(__clang__)
#pragma clang diagnostic pop
#endif

EXPORT int closedir(DIR *dirp) {
    if (is_vdir_ptr(dirp)) {
        vdir_handle_t *v = (vdir_handle_t *)dirp;
        int fd = -1;
        fuse_dir_snapshot_t *snap = NULL;
        int valid = 0;

        pthread_mutex_lock(&g_vdir_lock);
        if (atomic_load_explicit(&v->in_use, memory_order_relaxed) == 1 &&
            v->magic == VDIR_MAGIC) {
            valid = 1;
            fd    = v->fd;
            snap  = v->snap;
            v->magic = 0;
            v->fd    = -1;
            v->snap  = NULL;
            v->index = 0;
            atomic_store_explicit(&v->in_use, 0, memory_order_release);
        }
        pthread_mutex_unlock(&g_vdir_lock);

        if (!valid) {
            errno = EBADF;
            return -1;
        }

        snapshot_unref(snap);
        return (fd >= 0) ? raw_close(fd) : 0;
    }

    if (ensure_init() && real_closedir) {
        return real_closedir(dirp);
    }
    errno = ENOSYS;
    return -1;
}

EXPORT void rewinddir(DIR *dirp) {
    if (is_vdir_ptr(dirp)) {
        vdir_handle_t *v = (vdir_handle_t *)dirp;
        int fd = -1;
        fuse_dir_snapshot_t *cur_snap = NULL;

        pthread_mutex_lock(&g_vdir_lock);
        if (atomic_load_explicit(&v->in_use, memory_order_relaxed) == 1 &&
            v->magic == VDIR_MAGIC &&
            v->snap != NULL) {
            v->index = 0;
            fd = v->fd;
            cur_snap = v->snap;
            atomic_fetch_add_explicit(&cur_snap->refcount, 1, memory_order_relaxed);
        }
        pthread_mutex_unlock(&g_vdir_lock);

        if (!cur_snap) return;

        /* POSIX: rewinddir should observe directory changes if snapshot is stale.
         * On Android MediaProvider FUSE, lseek(old_fd, 0) + getdents64(old_fd)
         * returns frozen pre-mutation entries from the existing FUSE DirHandle.
         * Open a fresh dirfd via openat(fd, ".") so we never poison g_cache. */
        int saved = errno;
        struct stat st;
        if (fd >= 0 && raw_fstat(fd, &st) == 0) {
            uint64_t now_ms = monotonic_ms();
            uint64_t cur_epoch = atomic_load_explicit(&g_mutation_epoch, memory_order_acquire);
            if (!snapshot_valid(cur_snap, &st, now_ms, cur_epoch)) {
                int fresh_fd = (int)syscall(SYS_openat, fd, ".",
                                            O_RDONLY | O_DIRECTORY | O_CLOEXEC);
                if (fresh_fd >= 0) {
                    struct stat fresh_st;
                    fuse_dir_snapshot_t *fresh = NULL;
                    if (raw_fstat(fresh_fd, &fresh_st) == 0 && S_ISDIR(fresh_st.st_mode)) {
                        fresh = get_or_load_snapshot(fresh_fd, &fresh_st);
                    }
                    raw_close(fresh_fd);

                    if (fresh) {
                        fuse_dir_snapshot_t *old = NULL;
                        pthread_mutex_lock(&g_vdir_lock);
                        if (atomic_load_explicit(&v->in_use, memory_order_relaxed) == 1 &&
                            v->magic == VDIR_MAGIC &&
                            v->fd == fd) {
                            old = v->snap;
                            v->snap = fresh;
                            v->index = 0;
                            fresh = NULL;
                        }
                        pthread_mutex_unlock(&g_vdir_lock);
                        if (old) snapshot_unref(old);
                        if (fresh) snapshot_unref(fresh);
                    }
                }
            }
        }
        snapshot_unref(cur_snap);
        errno = saved;
        return;
    }

    if (ensure_init() && real_rewinddir) {
        real_rewinddir(dirp);
    }
}

EXPORT long telldir(DIR *dirp) {
    if (is_vdir_ptr(dirp)) {
        vdir_handle_t *v = (vdir_handle_t *)dirp;
        long pos = -1;

        pthread_mutex_lock(&g_vdir_lock);
        if (atomic_load_explicit(&v->in_use, memory_order_relaxed) == 1 &&
            v->magic == VDIR_MAGIC &&
            v->snap != NULL) {
            pos = (long)v->index;
        } else {
            errno = EBADF;
        }
        pthread_mutex_unlock(&g_vdir_lock);
        return pos;
    }

    if (ensure_init() && real_telldir) {
        return real_telldir(dirp);
    }
    errno = ENOSYS;
    return -1;
}

EXPORT void seekdir(DIR *dirp, long loc) {
    if (is_vdir_ptr(dirp)) {
        vdir_handle_t *v = (vdir_handle_t *)dirp;

        pthread_mutex_lock(&g_vdir_lock);
        if (atomic_load_explicit(&v->in_use, memory_order_relaxed) == 1 &&
            v->magic == VDIR_MAGIC &&
            v->snap != NULL) {
            if (loc <= 0) {
                v->index = 0;
            } else if ((size_t)loc > v->snap->count) {
                v->index = v->snap->count;
            } else {
                v->index = (size_t)loc;
            }
        }
        pthread_mutex_unlock(&g_vdir_lock);
        return;
    }

    if (ensure_init() && real_seekdir) {
        real_seekdir(dirp, loc);
    }
}

EXPORT int dirfd(DIR *dirp) {
    if (is_vdir_ptr(dirp)) {
        vdir_handle_t *v = (vdir_handle_t *)dirp;
        int fd = -1;

        pthread_mutex_lock(&g_vdir_lock);
        if (atomic_load_explicit(&v->in_use, memory_order_relaxed) == 1 &&
            v->magic == VDIR_MAGIC) {
            fd = v->fd;
        }
        pthread_mutex_unlock(&g_vdir_lock);

        if (fd < 0) {
            errno = EINVAL;
            return -1;
        }
        return fd;
    }

    if (ensure_init() && real_dirfd) {
        return real_dirfd(dirp);
    }
    errno = ENOSYS;
    return -1;
}

/* =========================================================================
 * VFAT_IOCTL_READDIR_BOTH short-circuit on FUSE
 * ========================================================================= */

EXPORT int ioctl(int fd, int op, ...) {
    va_list ap;
    va_start(ap, op);
    void *arg = va_arg(ap, void *);
    va_end(ap);

    if (ensure_init()) {
        if (!g_disabled && (uint32_t)op == VFAT_IOCTL_READDIR_BOTH_CMD && fd >= 0) {
            int saved = errno;
            if (is_fuse_fd(fd)) {
                atomic_fetch_add_explicit(&g_stat_ioctl_blocked, 1, memory_order_relaxed);
                errno = ENOTTY;
                return -1;
            }
            errno = saved;
        }
        if (real_ioctl) {
            return real_ioctl(fd, op, arg);
        }
    }

    return (int)syscall(SYS_ioctl, fd, (unsigned long)(uint32_t)op, arg);
}

/* =========================================================================
 * Mutating filesystem hooks (cache invalidation)
 * ========================================================================= */

EXPORT int open(const char *pathname, int flags, ...) {
    mode_t mode = 0;
    int has_mode = open_needs_mode(flags);
    if (has_mode) {
        va_list ap;
        va_start(ap, flags);
        mode = (mode_t)va_arg(ap, unsigned int);
        va_end(ap);
    }

    int fd;
    if (ensure_init() && real_open) {
        fd = has_mode ? real_open(pathname, flags, mode) : real_open(pathname, flags);
    } else {
        fd = (int)syscall(SYS_openat, AT_FDCWD, pathname, flags, mode);
    }

    if (fd >= 0 && !g_disabled && (flags & (O_CREAT | O_TRUNC))) {
        maybe_bump_epoch_for_fd(fd);
    }
    return fd;
}

EXPORT int open64(const char *pathname, int flags, ...) {
    mode_t mode = 0;
    int has_mode = open_needs_mode(flags);
    if (has_mode) {
        va_list ap;
        va_start(ap, flags);
        mode = (mode_t)va_arg(ap, unsigned int);
        va_end(ap);
    }

    int fd;
    if (ensure_init() && real_open64) {
        fd = has_mode ? real_open64(pathname, flags, mode) : real_open64(pathname, flags);
    } else {
        fd = (int)syscall(SYS_openat, AT_FDCWD, pathname, flags, mode);
    }

    if (fd >= 0 && !g_disabled && (flags & (O_CREAT | O_TRUNC))) {
        maybe_bump_epoch_for_fd(fd);
    }
    return fd;
}

EXPORT int openat(int dirfd_arg, const char *pathname, int flags, ...) {
    mode_t mode = 0;
    int has_mode = open_needs_mode(flags);
    if (has_mode) {
        va_list ap;
        va_start(ap, flags);
        mode = (mode_t)va_arg(ap, unsigned int);
        va_end(ap);
    }

    int fd;
    if (ensure_init() && real_openat) {
        fd = has_mode ? real_openat(dirfd_arg, pathname, flags, mode)
                      : real_openat(dirfd_arg, pathname, flags);
    } else {
        fd = (int)syscall(SYS_openat, dirfd_arg, pathname, flags, mode);
    }

    if (fd >= 0 && !g_disabled && (flags & (O_CREAT | O_TRUNC))) {
        maybe_bump_epoch_for_fd(fd);
    }
    return fd;
}

EXPORT int openat64(int dirfd_arg, const char *pathname, int flags, ...) {
    mode_t mode = 0;
    int has_mode = open_needs_mode(flags);
    if (has_mode) {
        va_list ap;
        va_start(ap, flags);
        mode = (mode_t)va_arg(ap, unsigned int);
        va_end(ap);
    }

    int fd;
    if (ensure_init() && real_openat64) {
        fd = has_mode ? real_openat64(dirfd_arg, pathname, flags, mode)
                      : real_openat64(dirfd_arg, pathname, flags);
    } else {
        fd = (int)syscall(SYS_openat, dirfd_arg, pathname, flags, mode);
    }

    if (fd >= 0 && !g_disabled && (flags & (O_CREAT | O_TRUNC))) {
        maybe_bump_epoch_for_fd(fd);
    }
    return fd;
}

EXPORT int creat(const char *pathname, mode_t mode) {
    int fd;
    if (ensure_init() && real_creat) {
        fd = real_creat(pathname, mode);
    } else {
        fd = (int)syscall(SYS_openat, AT_FDCWD, pathname, O_CREAT | O_WRONLY | O_TRUNC, mode);
    }

    if (fd >= 0 && !g_disabled) {
        maybe_bump_epoch_for_fd(fd);
    }
    return fd;
}

EXPORT int creat64(const char *pathname, mode_t mode) {
    int fd;
    if (ensure_init() && real_creat64) {
        fd = real_creat64(pathname, mode);
    } else {
        fd = (int)syscall(SYS_openat, AT_FDCWD, pathname, O_CREAT | O_WRONLY | O_TRUNC, mode);
    }

    if (fd >= 0 && !g_disabled) {
        maybe_bump_epoch_for_fd(fd);
    }
    return fd;
}

EXPORT int unlink(const char *pathname) {
    int ret;
    if (ensure_init() && real_unlink) {
        ret = real_unlink(pathname);
    } else {
        ret = (int)syscall(SYS_unlinkat, AT_FDCWD, pathname, 0);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int unlinkat(int dirfd_arg, const char *pathname, int flags) {
    int ret;
    if (ensure_init() && real_unlinkat) {
        ret = real_unlinkat(dirfd_arg, pathname, flags);
    } else {
        ret = (int)syscall(SYS_unlinkat, dirfd_arg, pathname, flags);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int rename(const char *oldpath, const char *newpath) {
    int ret;
    if (ensure_init() && real_rename) {
        ret = real_rename(oldpath, newpath);
    } else {
        ret = (int)syscall(SYS_renameat2, AT_FDCWD, oldpath, AT_FDCWD, newpath, 0);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int renameat(int olddirfd, const char *oldpath, int newdirfd, const char *newpath) {
    int ret;
    if (ensure_init() && real_renameat) {
        ret = real_renameat(olddirfd, oldpath, newdirfd, newpath);
    } else {
        ret = (int)syscall(SYS_renameat2, olddirfd, oldpath, newdirfd, newpath, 0);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int renameat2(int olddirfd, const char *oldpath,
                     int newdirfd, const char *newpath, unsigned int flags) {
    int ret;
    if (ensure_init() && real_renameat2) {
        ret = real_renameat2(olddirfd, oldpath, newdirfd, newpath, flags);
    } else {
        ret = (int)syscall(SYS_renameat2, olddirfd, oldpath, newdirfd, newpath, flags);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int mkdir(const char *pathname, mode_t mode) {
    int ret;
    if (ensure_init() && real_mkdir) {
        ret = real_mkdir(pathname, mode);
    } else {
        ret = (int)syscall(SYS_mkdirat, AT_FDCWD, pathname, mode);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int mkdirat(int dirfd_arg, const char *pathname, mode_t mode) {
    int ret;
    if (ensure_init() && real_mkdirat) {
        ret = real_mkdirat(dirfd_arg, pathname, mode);
    } else {
        ret = (int)syscall(SYS_mkdirat, dirfd_arg, pathname, mode);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int rmdir(const char *pathname) {
    int ret;
    if (ensure_init() && real_rmdir) {
        ret = real_rmdir(pathname);
    } else {
        ret = (int)syscall(SYS_unlinkat, AT_FDCWD, pathname, AT_REMOVEDIR);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int link(const char *oldpath, const char *newpath) {
    int ret;
    if (ensure_init() && real_link) {
        ret = real_link(oldpath, newpath);
    } else {
        ret = (int)syscall(SYS_linkat, AT_FDCWD, oldpath, AT_FDCWD, newpath, 0);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int linkat(int olddirfd, const char *oldpath,
                  int newdirfd, const char *newpath, int flags) {
    int ret;
    if (ensure_init() && real_linkat) {
        ret = real_linkat(olddirfd, oldpath, newdirfd, newpath, flags);
    } else {
        ret = (int)syscall(SYS_linkat, olddirfd, oldpath, newdirfd, newpath, flags);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int symlink(const char *target, const char *linkpath) {
    int ret;
    if (ensure_init() && real_symlink) {
        ret = real_symlink(target, linkpath);
    } else {
        ret = (int)syscall(SYS_symlinkat, target, AT_FDCWD, linkpath);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}

EXPORT int symlinkat(const char *target, int newdirfd, const char *linkpath) {
    int ret;
    if (ensure_init() && real_symlinkat) {
        ret = real_symlinkat(target, newdirfd, linkpath);
    } else {
        ret = (int)syscall(SYS_symlinkat, target, newdirfd, linkpath);
    }
    if (ret == 0 && !g_disabled) {
        bump_mutation_epoch();
    }
    return ret;
}
