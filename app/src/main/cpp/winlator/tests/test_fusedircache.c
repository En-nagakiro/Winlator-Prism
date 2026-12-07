/*
 * Standalone verification and benchmark harness for libfusedircache.so.
 * Cross-compile with Android NDK clang for arm64-v8a and run on-device under
 * /data/local/tmp with and without LD_PRELOAD=/data/local/tmp/libfusedircache.so.
 */

#define _GNU_SOURCE
#define BIONIC_IOCTL_NO_SIGNEDNESS_OVERLOAD

#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/vfs.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#define VFAT_IOCTL_READDIR_BOTH_CMD 0x82307201U

static uint64_t now_us(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000000ULL + (uint64_t)(ts.tv_nsec / 1000L);
}

static int count_open_fds(void) {
    DIR *d = opendir("/proc/self/fd");
    if (!d) return -1;
    int n = 0;
    while (readdir(d) != NULL) n++;
    closedir(d);
    return n;
}

static int dir_contains(const char *path, const char *target, int *out_count) {
    DIR *d = opendir(path);
    if (!d) return -1;
    int found = 0;
    int count = 0;
    struct dirent *e;
    errno = 0;
    while ((e = readdir(d)) != NULL) {
        count++;
        if (target && strcmp(e->d_name, target) == 0) found = 1;
    }
    int saved = errno;
    closedir(d);
    if (saved != 0) {
        fprintf(stderr, "FAIL: readdir modified errno to %d at EOF\n", saved);
        return -2;
    }
    if (out_count) *out_count = count;
    return found;
}

static int check_assert(int cond, const char *msg) {
    if (!cond) {
        fprintf(stderr, "FAIL: %s (errno=%d: %s)\n", msg, errno, strerror(errno));
        return 0;
    }
    return 1;
}

static int test_bench(const char *dir, int iters) {
    int first_count = -1;
    uint64_t t0 = now_us();
    for (int i = 0; i < iters; i++) {
        DIR *d;
        if (i & 1) {
            int fd = open(dir, O_RDONLY | O_DIRECTORY | O_CLOEXEC);
            if (!check_assert(fd >= 0, "bench open dir")) return 1;
            d = fdopendir(fd);
            if (!check_assert(d != NULL, "bench fdopendir")) { close(fd); return 1; }
        } else {
            d = opendir(dir);
            if (!check_assert(d != NULL, "bench opendir")) return 1;
        }
        int c = 0;
        errno = 42; /* Sentinel: EOF must preserve errno. */
        while (readdir(d) != NULL) c++;
        if (!check_assert(errno == 42, "bench readdir EOF must not modify errno")) {
            closedir(d);
            return 1;
        }
        if (first_count < 0) first_count = c;
        if (!check_assert(c == first_count, "bench entry count mismatch across iterations")) {
            closedir(d);
            return 1;
        }
        if (!check_assert(closedir(d) == 0, "bench closedir")) return 1;
    }
    uint64_t dt_us = now_us() - t0;
    printf("BENCH dir=\"%s\" iters=%d entries=%d total_ms=%.2f avg_us=%.1f\n",
           dir, iters, first_count, dt_us / 1000.0, (double)dt_us / (double)iters);
    return 0;
}

static int test_api_and_invalidation(const char *fuse_parent) {
    char tmpdir[512];
    snprintf(tmpdir, sizeof(tmpdir), "%s/.prism_fusedircache_test_%d", fuse_parent, (int)getpid());
    if (!check_assert(mkdir(tmpdir, 0755) == 0, "mkdir temp FUSE dir")) return 1;

    int rc = 1;
    char p1[600], p2[600], p3[600], sub[600];
    snprintf(p1, sizeof(p1), "%s/alpha.txt", tmpdir);
    snprintf(p2, sizeof(p2), "%s/beta.txt", tmpdir);
    snprintf(p3, sizeof(p3), "%s/gamma.txt", tmpdir);
    snprintf(sub, sizeof(sub), "%s/subdir", tmpdir);

    /* 1. Regression test for MediaProvider FUSE DirHandle freeze on rewinddir():
     *    cold cache-miss opendir -> read to EOF -> create file -> rewinddir ->
     *    both rewinddir() and a brand-new opendir() MUST see the new file. */
    int cnt = 0;
    {
        char poison_dir[560], poison_file[640];
        snprintf(poison_dir, sizeof(poison_dir), "%s/rewind_poison", tmpdir);
        snprintf(poison_file, sizeof(poison_file), "%s/after_open.txt", poison_dir);
        if (!check_assert(mkdir(poison_dir, 0755) == 0, "mkdir rewind_poison")) goto cleanup;
        DIR *pd = opendir(poison_dir);
        if (!check_assert(pd != NULL, "cold opendir rewind_poison")) { rmdir(poison_dir); goto cleanup; }
        int c0 = 0;
        while (readdir(pd) != NULL) c0++;
        if (!check_assert(c0 == 0 || c0 == 2, "initial empty rewind_poison dir count")) {
            closedir(pd); rmdir(poison_dir); goto cleanup;
        }
        int pfd = open(poison_file, O_CREAT | O_WRONLY | O_TRUNC, 0644);
        if (!check_assert(pfd >= 0, "create after_open.txt while dir open")) {
            closedir(pd); rmdir(poison_dir); goto cleanup;
        }
        close(pfd);
        rewinddir(pd);
        int saw_rew = 0;
        struct dirent *pe;
        while ((pe = readdir(pd)) != NULL) {
            if (strcmp(pe->d_name, "after_open.txt") == 0) saw_rew = 1;
        }
        closedir(pd);
        int saw_fresh = dir_contains(poison_dir, "after_open.txt", &cnt);
        unlink(poison_file);
        rmdir(poison_dir);
        if (!check_assert(saw_rew == 1, "rewinddir after cold cache-miss observes new file")) goto cleanup;
        if (!check_assert(saw_fresh == 1, "fresh opendir after rewinddir not poisoned")) goto cleanup;
    }

    /* Prime cache when empty. */
    if (!check_assert(dir_contains(tmpdir, "alpha.txt", &cnt) == 0, "initially alpha absent")) goto cleanup;

    /* 2. open(O_CREAT) invalidates immediately. */
    int fd = open(p1, O_CREAT | O_WRONLY | O_TRUNC, 0644);
    if (!check_assert(fd >= 0, "open O_CREAT alpha.txt")) goto cleanup;
    close(fd);
    if (!check_assert(dir_contains(tmpdir, "alpha.txt", &cnt) == 1, "alpha visible after open O_CREAT")) goto cleanup;

    /* 3. creat() invalidates immediately. */
    fd = creat(p2, 0644);
    if (!check_assert(fd >= 0, "creat beta.txt")) goto cleanup;
    close(fd);
    if (!check_assert(dir_contains(tmpdir, "beta.txt", &cnt) == 1, "beta visible after creat")) goto cleanup;

    /* 4. rename() invalidates immediately. */
    if (!check_assert(rename(p2, p3) == 0, "rename beta->gamma")) goto cleanup;
    if (!check_assert(dir_contains(tmpdir, "beta.txt", &cnt) == 0, "beta gone after rename")) goto cleanup;
    if (!check_assert(dir_contains(tmpdir, "gamma.txt", &cnt) == 1, "gamma visible after rename")) goto cleanup;

    /* 5. mkdir() & rmdir() invalidate immediately. */
    if (!check_assert(mkdir(sub, 0755) == 0, "mkdir subdir")) goto cleanup;
    if (!check_assert(dir_contains(tmpdir, "subdir", &cnt) == 1, "subdir visible after mkdir")) goto cleanup;
    if (!check_assert(rmdir(sub) == 0, "rmdir subdir")) goto cleanup;
    if (!check_assert(dir_contains(tmpdir, "subdir", &cnt) == 0, "subdir gone after rmdir")) goto cleanup;

    /* 6. dirfd(), telldir(), seekdir(), rewinddir(), readdir64(), readdir_r() */
    DIR *d = opendir(tmpdir);
    if (!check_assert(d != NULL, "opendir for API checks")) goto cleanup;
    int dfd = dirfd(d);
    if (!check_assert(dfd >= 0, "dirfd >= 0")) { closedir(d); goto cleanup; }
    struct stat st_dir, st_dfd;
    if (!check_assert(stat(tmpdir, &st_dir) == 0 && fstat(dfd, &st_dfd) == 0, "fstat(dirfd)")) {
        closedir(d);
        goto cleanup;
    }
    if (!check_assert(st_dir.st_dev == st_dfd.st_dev && st_dir.st_ino == st_dfd.st_ino,
                      "dirfd matches directory dev/ino")) {
        closedir(d);
        goto cleanup;
    }

    /* Check VFAT ioctl short-circuit on FUSE dirfd. */
    char vfat_buf[640];
    memset(vfat_buf, 0, sizeof(vfat_buf));
    errno = 0;
    int ioctl_rc = ioctl(dfd, (int)VFAT_IOCTL_READDIR_BOTH_CMD, vfat_buf);
    if (!check_assert(ioctl_rc == -1 && errno == ENOTTY, "VFAT ioctl returns -1/ENOTTY on FUSE")) {
        closedir(d);
        goto cleanup;
    }

    /* telldir / seekdir */
    struct dirent *e0 = readdir(d);
    long pos1 = telldir(d);
    struct dirent *e1 = readdir(d);
    if (!check_assert(e0 != NULL && e1 != NULL && pos1 == 1, "readdir + telldir")) {
        closedir(d);
        goto cleanup;
    }
    char saved_name[256];
    strncpy(saved_name, e1->d_name, sizeof(saved_name) - 1);
    saved_name[sizeof(saved_name) - 1] = '\0';
    seekdir(d, pos1);
    struct dirent *e1_again = readdir(d);
    if (!check_assert(e1_again != NULL && strcmp(e1_again->d_name, saved_name) == 0,
                      "seekdir replays exact entry")) {
        closedir(d);
        goto cleanup;
    }

    /* Mutate via openat(dirfd) and verify rewinddir() observes new file. */
    int fd_at = openat(dfd, "delta.txt", O_CREAT | O_WRONLY | O_TRUNC, 0644);
    if (!check_assert(fd_at >= 0, "openat(dirfd, delta.txt)")) { closedir(d); goto cleanup; }
    close(fd_at);
    rewinddir(d);
    int found_delta = 0;
    int readdir64_count = 0;
    struct dirent64 *e64;
    while ((e64 = readdir64(d)) != NULL) {
        readdir64_count++;
        if (strcmp(e64->d_name, "delta.txt") == 0) found_delta = 1;
    }
    if (!check_assert(found_delta == 1 && readdir64_count >= 3,
                      "rewinddir + readdir64 observes newly created file")) {
        closedir(d);
        goto cleanup;
    }

#if defined(__clang__)
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wdeprecated-declarations"
#endif
    rewinddir(d);
    struct dirent rr_entry;
    struct dirent *rr_res = NULL;
    int rr_count = 0;
    while (readdir_r(d, &rr_entry, &rr_res) == 0 && rr_res != NULL) {
        rr_count++;
    }
#if defined(__clang__)
#pragma clang diagnostic pop
#endif
    if (!check_assert(rr_count == readdir64_count, "readdir_r iterated exact same entry count")) {
        closedir(d);
        goto cleanup;
    }

    if (!check_assert(closedir(d) == 0, "closedir virtual dir")) goto cleanup;
    /* Verify fd was closed by closedir. */
    errno = 0;
    if (!check_assert(fcntl(dfd, F_GETFD) == -1 && errno == EBADF, "closedir closed underlying fd")) goto cleanup;

    /* 6b. External mutation detection (raw SYS_openat bypasses libc hooks, changes dir mtime/ctime). */
    if (!check_assert(dir_contains(tmpdir, "external.txt", &cnt) == 0, "prime cache before external create")) goto cleanup;
    /* Wait 20ms so coarse filesystem timestamps advance if needed, then create via raw syscall. */
    usleep(20000);
    char p_ext[600];
    snprintf(p_ext, sizeof(p_ext), "%s/external.txt", tmpdir);
    int ext_fd = (int)syscall(SYS_openat, AT_FDCWD, p_ext, O_CREAT | O_WRONLY | O_TRUNC, 0644);
    if (!check_assert(ext_fd >= 0, "raw SYS_openat external.txt")) goto cleanup;
    syscall(SYS_close, ext_fd);
    if (!check_assert(dir_contains(tmpdir, "external.txt", &cnt) == 1,
                      "external mutation detected via fstat mtime/ctime")) {
        syscall(SYS_unlinkat, AT_FDCWD, p_ext, 0);
        goto cleanup;
    }
    if (!check_assert(unlink(p_ext) == 0, "unlink external.txt")) goto cleanup;
    if (!check_assert(dir_contains(tmpdir, "external.txt", &cnt) == 0,
                      "external.txt gone after unlink")) goto cleanup;

    /* 6c. renameat / mkdirat / unlinkat checks. */
    int parent_dfd = open(tmpdir, O_RDONLY | O_DIRECTORY | O_CLOEXEC);
    if (!check_assert(parent_dfd >= 0, "open parent_dfd for *at tests")) goto cleanup;
    if (!check_assert(mkdirat(parent_dfd, "sub_at", 0755) == 0, "mkdirat sub_at")) { close(parent_dfd); goto cleanup; }
    if (!check_assert(dir_contains(tmpdir, "sub_at", &cnt) == 1, "sub_at visible")) { close(parent_dfd); goto cleanup; }
    if (!check_assert(renameat(parent_dfd, "sub_at", parent_dfd, "sub_at2") == 0, "renameat sub_at->sub_at2")) {
        close(parent_dfd);
        goto cleanup;
    }
    if (!check_assert(dir_contains(tmpdir, "sub_at2", &cnt) == 1 && dir_contains(tmpdir, "sub_at", &cnt) == 0,
                      "renameat reflected immediately")) {
        close(parent_dfd);
        goto cleanup;
    }
    if (!check_assert(unlinkat(parent_dfd, "sub_at2", AT_REMOVEDIR) == 0, "unlinkat AT_REMOVEDIR sub_at2")) {
        close(parent_dfd);
        goto cleanup;
    }
    if (!check_assert(dir_contains(tmpdir, "sub_at2", &cnt) == 0, "sub_at2 gone")) {
        close(parent_dfd);
        goto cleanup;
    }
    close(parent_dfd);

    /* 7. fdopendir on regular file MUST fail with ENOTDIR and keep fd open. */
    int rfd = open(p1, O_RDONLY);
    if (!check_assert(rfd >= 0, "open regular file on FUSE")) goto cleanup;
    errno = 0;
    DIR *bad_d = fdopendir(rfd);
    int bad_errno = errno;
    int still_open = (fcntl(rfd, F_GETFD) != -1);
    close(rfd);
    if (!check_assert(bad_d == NULL && bad_errno == ENOTDIR && still_open,
                      "fdopendir(regular_file) returns NULL/ENOTDIR without closing fd")) goto cleanup;

    /* 8. unlink() and unlinkat() invalidate immediately. */
    if (!check_assert(unlink(p1) == 0, "unlink alpha.txt")) goto cleanup;
    if (!check_assert(dir_contains(tmpdir, "alpha.txt", &cnt) == 0, "alpha gone after unlink")) goto cleanup;
    if (!check_assert(unlink(p3) == 0, "unlink gamma.txt")) goto cleanup;
    char p4[600];
    snprintf(p4, sizeof(p4), "%s/delta.txt", tmpdir);
    if (!check_assert(unlink(p4) == 0, "unlink delta.txt")) goto cleanup;

    /* 9. Native non-FUSE directory pass-through (/data/local/tmp) + non-VFAT ioctl. */
    DIR *nat = opendir("/data/local/tmp");
    if (!check_assert(nat != NULL, "opendir native /data/local/tmp")) goto cleanup;
    int nat_cnt = 0;
    while (readdir(nat) != NULL) nat_cnt++;
    if (!check_assert(nat_cnt >= 2 && closedir(nat) == 0, "native readdir+closedir")) goto cleanup;

    int pipefds[2];
    if (!check_assert(pipe(pipefds) == 0, "pipe for FIONREAD ioctl check")) goto cleanup;
    int avail = -1;
    int fion_rc = ioctl(pipefds[0], FIONREAD, &avail);
    close(pipefds[0]);
    close(pipefds[1]);
    if (!check_assert(fion_rc == 0 && avail == 0, "non-VFAT ioctl FIONREAD works")) goto cleanup;

    printf("PASS: API + invalidation + dirfd + rewinddir + ioctl + native pass-through\n");
    rc = 0;

cleanup:
    unlink(p1);
    unlink(p2);
    unlink(p3);
    {
        char extra[600];
        snprintf(extra, sizeof(extra), "%s/delta.txt", tmpdir);
        unlink(extra);
        snprintf(extra, sizeof(extra), "%s/external.txt", tmpdir);
        unlink(extra);
        snprintf(extra, sizeof(extra), "%s/sub_at", tmpdir);
        rmdir(extra);
        snprintf(extra, sizeof(extra), "%s/sub_at2", tmpdir);
        rmdir(extra);
    }
    rmdir(sub);
    rmdir(tmpdir);
    return rc;
}

typedef struct {
    const char *dir;
    atomic_int *stop;
    atomic_int *errors;
} stress_arg_t;

static void *stress_worker(void *arg) {
    stress_arg_t *a = (stress_arg_t *)arg;
    while (!atomic_load(a->stop)) {
        DIR *d = opendir(a->dir);
        if (!d) {
            atomic_fetch_add(a->errors, 1);
            break;
        }
        int c = 0;
        while (readdir(d) != NULL) c++;
        if (c < 2) atomic_fetch_add(a->errors, 1);
        if (closedir(d) != 0) atomic_fetch_add(a->errors, 1);
    }
    return NULL;
}

static int test_mt_and_fork(const char *dir) {
    atomic_int stop = 0;
    atomic_int errors = 0;
    stress_arg_t arg = { dir, &stop, &errors };
    pthread_t threads[6];

    for (int i = 0; i < 6; i++) {
        if (!check_assert(pthread_create(&threads[i], NULL, stress_worker, &arg) == 0, "pthread_create")) {
            return 1;
        }
    }

    for (int f = 0; f < 15; f++) {
        pid_t pid = fork();
        if (!check_assert(pid >= 0, "fork()")) {
            atomic_store(&stop, 1);
            for (int i = 0; i < 6; i++) pthread_join(threads[i], NULL);
            return 1;
        }
        if (pid == 0) {
            /* Child: must NOT deadlock on inherited cache/vdir locks. */
            DIR *d = opendir(dir);
            if (!d) _exit(10);
            int c = 0;
            while (readdir(d) != NULL) c++;
            if (closedir(d) != 0 || c < 2) _exit(11);
            _exit(0);
        }
        int status = 0;
        if (!check_assert(waitpid(pid, &status, 0) == pid && WIFEXITED(status) && WEXITSTATUS(status) == 0,
                          "forked child completed opendir/readdir/closedir cleanly")) {
            atomic_store(&stop, 1);
            for (int i = 0; i < 6; i++) pthread_join(threads[i], NULL);
            return 1;
        }
    }

    atomic_store(&stop, 1);
    for (int i = 0; i < 6; i++) {
        pthread_join(threads[i], NULL);
    }

    if (!check_assert(atomic_load(&errors) == 0, "zero errors in 6-thread stress")) return 1;
    printf("PASS: 6-thread concurrency + 15x fork() deadlock test\n");
    return 0;
}

int main(int argc, char **argv) {
    const char *bench_dir = (argc > 1) ? argv[1] : "/storage/emulated/0/Download";
    const char *fuse_parent = (argc > 2) ? argv[2] : "/storage/emulated/0/Download";
    int iters = (argc > 3) ? atoi(argv[3]) : 200;
    int bench_only = (argc > 4 && strcmp(argv[4], "--bench-only") == 0);

    int fds_before = count_open_fds();

    if (test_bench(bench_dir, iters) != 0) return 1;
    if (!bench_only) {
        if (test_api_and_invalidation(fuse_parent) != 0) return 1;
        if (test_mt_and_fork(bench_dir) != 0) return 1;
    }

    int fds_after = count_open_fds();
    if (!check_assert(fds_before == fds_after, "no fd leak across full test suite")) {
        fprintf(stderr, "FD count mismatch: before=%d after=%d\n", fds_before, fds_after);
        return 1;
    }
    printf("PASS: fd count unchanged (%d -> %d)\n", fds_before, fds_after);
    fflush(stdout);
    /* Optional fast exit for stacked LD_PRELOAD tests with libfakeinput.so
     * (fakeinput.cpp has a pre-existing static std::mutex destructor race on exit()). */
    if (getenv("TEST_FAST_EXIT") != NULL) {
        _exit(0);
    }
    return 0;
}
