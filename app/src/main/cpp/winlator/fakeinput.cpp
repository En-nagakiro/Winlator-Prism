#define BIONIC_IOCTL_NO_SIGNEDNESS_OVERLOAD

#include <cstring>
#include <string>
#include <vector>
#include <iostream>
#include <unordered_map>
#include <memory>
#include <fstream>
#include <algorithm>
#include <atomic>
#include <climits>
#include "fakeinput_wait.h"

#include <errno.h>
#include <fcntl.h>
#include <dirent.h>
#include <pthread.h>
#include <stdio.h>
#include <sys/resource.h>
#include <sys/types.h>
#include <unistd.h>
#include <dlfcn.h>
#include <poll.h>
#include <stdarg.h>
#include <string.h>
#include <stdbool.h>
#include <signal.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/uio.h>
#include <sys/stat.h>
#include <sys/inotify.h>
#include <sys/syscall.h>
#include <sys/sysmacros.h>
#include <linux/input.h>

#ifndef IOV_MAX
#define IOV_MAX 1024
#endif

#define EXPORT extern "C" __attribute__((visibility("default")))

namespace {

// POD mutexes and immortal maps: never destroyed during C++ static teardown at exit(),
// preventing Bionic HandleUsingDestroyedMutex crashes when stdio/atexit calls write()/close().
// Strict lock order (used by pthread_atfork): controller_mutex -> ff_mutex.
pthread_mutex_t controller_mutex = PTHREAD_MUTEX_INITIALIZER;
pthread_mutex_t ff_mutex = PTHREAD_MUTEX_INITIALIZER;

struct PthreadLockGuard {
    pthread_mutex_t &mtx;
    explicit PthreadLockGuard(pthread_mutex_t &m) : mtx(m) { pthread_mutex_lock(&mtx); }
    ~PthreadLockGuard() { pthread_mutex_unlock(&mtx); }
    PthreadLockGuard(const PthreadLockGuard &) = delete;
    PthreadLockGuard &operator=(const PthreadLockGuard &) = delete;
};

std::atomic<size_t> controller_count{0};

std::unordered_map<int, std::shared_ptr<const std::string>> &get_controller_map() {
    static auto *map = new std::unordered_map<int, std::shared_ptr<const std::string>>();
    return *map;
}

std::unordered_map<int, struct ff_effect> &get_ff_effects() {
    static auto *map = new std::unordered_map<int, struct ff_effect>();
    return *map;
}

int next_ff_id = 0;

void atfork_prepare() {
    pthread_mutex_lock(&controller_mutex);
    pthread_mutex_lock(&ff_mutex);
}

void atfork_parent() {
    pthread_mutex_unlock(&ff_mutex);
    pthread_mutex_unlock(&controller_mutex);
}

void atfork_child() {
    pthread_mutex_unlock(&ff_mutex);
    pthread_mutex_unlock(&controller_mutex);
}

pthread_once_t g_atfork_once = PTHREAD_ONCE_INIT;

void register_atfork_once() {
    pthread_atfork(atfork_prepare, atfork_parent, atfork_child);
}

inline void ensure_atfork() {
    pthread_once(&g_atfork_once, register_atfork_once);
}

std::atomic<const char *> g_hook_dir{nullptr};
std::atomic<bool> g_vibration_enabled{true};

const char *get_hook_dir() {
    const char *dir = g_hook_dir.load(std::memory_order_acquire);
    if (!dir) {
        const char *env = getenv("FAKE_EVDEV_DIR");
        dir = (env && env[0] != '\0') ? env : "/data/data/com.termux/files/home/fake-input";
        g_hook_dir.store(dir, std::memory_order_release);
    }
    return dir;
}

inline bool open_needs_mode(int flags) {
    if (flags & O_CREAT) return true;
#ifdef O_TMPFILE
    if ((flags & O_TMPFILE) == O_TMPFILE) return true;
#endif
    return false;
}

template <typename Fn>
Fn resolve_next(std::atomic<Fn> &slot, const char *name) {
    Fn fn = slot.load(std::memory_order_acquire);
    if (!fn) {
        int saved = errno;
        fn = reinterpret_cast<Fn>(dlsym(RTLD_NEXT, name));
        if (fn) {
            slot.store(fn, std::memory_order_release);
        }
        errno = saved;
    }
    return fn;
}

std::atomic<int (*)(const char *, int, ...)> my_open{nullptr};
std::atomic<int (*)(int, const char *, int, ...)> my_openat{nullptr};
std::atomic<int (*)(const char *, struct stat *)> my_stat{nullptr};
std::atomic<int (*)(int, struct stat *)> my_fstat{nullptr};
std::atomic<int (*)(const char *, struct dirent ***, int (*)(const struct dirent *), int (*)(const struct dirent **, const struct dirent **))> my_scandir{nullptr};
std::atomic<DIR *(*)(const char *)> my_opendir{nullptr};
std::atomic<int (*)(int, const char *, uint32_t)> my_inotify_add_watch{nullptr};
std::atomic<int (*)(int)> my_close{nullptr};
std::atomic<ssize_t (*)(int, const void *, size_t)> my_write{nullptr};
std::atomic<ssize_t (*)(int, const struct iovec *, int)> my_writev{nullptr};
std::atomic<ssize_t (*)(int, void *, size_t)> my_read{nullptr};
std::atomic<int (*)(int, int, ...)> my_ioctl{nullptr};
std::atomic<int (*)(struct pollfd *, nfds_t, int)> my_poll{nullptr};
std::atomic<int (*)(struct pollfd *, nfds_t, const struct timespec *, const sigset_t *)> my_ppoll{nullptr};

std::shared_ptr<const std::string> controller_event(int fd) {
    if (controller_count.load(std::memory_order_acquire) == 0) return nullptr;
    PthreadLockGuard lock(controller_mutex);
    auto &map = get_controller_map();
    auto it = map.find(fd);
    return it == map.end() ? nullptr : it->second;
}

bool controller_tracked(int fd) {
    if (controller_count.load(std::memory_order_acquire) == 0) return false;
    PthreadLockGuard lock(controller_mutex);
    auto &map = get_controller_map();
    return map.find(fd) != map.end();
}

void controller_add(int fd, const char *name) {
    if (fd < 0 || !name) return;
    ensure_atfork();
    auto event = std::make_shared<const std::string>(name);
    PthreadLockGuard lock(controller_mutex);
    auto &map = get_controller_map();
    map[fd] = std::move(event);
    controller_count.store(map.size(), std::memory_order_release);
}

int copy_ioctl_out(void *argp, int op, const void *src, size_t src_len) {
    if (!argp) {
        errno = EFAULT;
        return -1;
    }
    size_t dst_len = static_cast<size_t>(_IOC_SIZE(op));
    size_t copy_len = dst_len > 0 ? std::min(src_len, dst_len) : src_len;
    if (copy_len > 0) {
        memcpy(argp, src, copy_len);
    }
    return 0;
}

} // namespace

namespace Logger {
    int log_enabled = 0;

    void init() {
        const char *env = getenv("FAKE_EVDEV_LOG");
        log_enabled = (env != nullptr) && (atoi(env) != 0);
    }

    void log(const char *message, ...) {
        if (!log_enabled)
            return;

        va_list args;
        va_start(args, message);
        vfprintf(stderr, message, args);
        va_end(args);

        fflush(stderr);
    }
}

void send_vibration(int strong, int weak, uint16_t duration_ms, uint16_t slot) {
    if (!g_vibration_enabled.load(std::memory_order_relaxed))
        return;

    int sock = socket(AF_UNIX, SOCK_STREAM, 0);
    if (sock < 0)
        return;

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    const char *name = "winlator_vibration";
    memcpy(addr.sun_path + 1, name, strlen(name));
    socklen_t addrlen = offsetof(struct sockaddr_un, sun_path) + 1 + strlen(name);

    if (connect(sock, (struct sockaddr *)&addr, addrlen) < 0) {
        syscall(SYS_close, sock);
        return;
    }

    uint16_t data[4];
    data[0] = (uint16_t)strong;
    data[1] = (uint16_t)weak;
    data[2] = duration_ms;
    data[3] = slot;
    send(sock, data, sizeof(data), MSG_NOSIGNAL);
    syscall(SYS_close, sock);
}

__attribute__((constructor))
static void library_init() {
    ensure_atfork();
    (void)get_hook_dir();

    const char *vib = getenv("FAKE_EVDEV_VIBRATION");
    g_vibration_enabled.store((vib != nullptr) && (atoi(vib) != 0), std::memory_order_relaxed);
    Logger::init();

    // Eagerly resolve downstream hooks while single-threaded.
    (void)resolve_next(my_open, "open");
    (void)resolve_next(my_openat, "openat");
    (void)resolve_next(my_stat, "stat");
    (void)resolve_next(my_fstat, "fstat");
    (void)resolve_next(my_scandir, "scandir");
    (void)resolve_next(my_opendir, "opendir");
    (void)resolve_next(my_inotify_add_watch, "inotify_add_watch");
    (void)resolve_next(my_close, "close");
    (void)resolve_next(my_write, "write");
    (void)resolve_next(my_writev, "writev");
    (void)resolve_next(my_read, "read");
    (void)resolve_next(my_ioctl, "ioctl");
    (void)resolve_next(my_poll, "poll");
    (void)resolve_next(my_ppoll, "ppoll");
}

__attribute__((visibility("hidden")))
char *from_real_to_fake_path(const char *pathname) {
    const char *slash = strrchr(pathname, '/');
    const char *event = slash ? (slash + 1) : pathname;
    char *fake_path = nullptr;
    if (asprintf(&fake_path, "%s/%s", get_hook_dir(), event) < 0) {
        return nullptr;
    }
    return fake_path;
}

__attribute__((visibility("hidden")))
const char *get_event(const char *pathname) {
    const char *slash = strrchr(pathname, '/');
    return slash ? (slash + 1) : pathname;
}

__attribute__((visibility("hidden")))
int get_event_number(const char *event) {
    if (!event || event[0] == '\0') return 0;
    size_t len = strlen(event);
    return atoi(event + len - 1);
}

EXPORT int open(const char *pathname, int flags, ...) {
    mode_t mode = 0;
    bool hasMode = open_needs_mode(flags);
    if (hasMode) {
        va_list va;
        va_start(va, flags);
        mode = (mode_t)va_arg(va, unsigned int);
        va_end(va);
    }

    auto real_open = resolve_next(my_open, "open");
    char *allocated_path = nullptr;
    bool isFromInput = false;

    if (pathname) {
        if (strstr(pathname, "/dev/input/event")) {
            allocated_path = from_real_to_fake_path(pathname);
            if (allocated_path) {
                pathname = allocated_path;
                isFromInput = true;
            }
        } else if (!strcmp(pathname, "/dev/input") || !strcmp(pathname, "/dev/input/")) {
            pathname = get_hook_dir();
        }
    }

    int fd;
    if (real_open) {
        fd = hasMode ? real_open(pathname, flags, mode) : real_open(pathname, flags);
    } else {
        fd = (int)syscall(SYS_openat, AT_FDCWD, pathname, flags, mode);
    }

    if (isFromInput) {
        if (fd >= 0) {
            Logger::log("Adding controller, fd %d event %s\n", fd, get_event(pathname));
            controller_add(fd, get_event(pathname));
        }
        free(allocated_path);
    }

    return fd;
}

EXPORT int openat(int dirfd, const char *pathname, int flags, ...) {
    mode_t mode = 0;
    bool hasMode = open_needs_mode(flags);
    if (hasMode) {
        va_list va;
        va_start(va, flags);
        mode = (mode_t)va_arg(va, unsigned int);
        va_end(va);
    }

    auto real_openat = resolve_next(my_openat, "openat");
    char *allocated_path = nullptr;
    bool isFromInput = false;

    if (pathname) {
        if (strstr(pathname, "/dev/input/event")) {
            allocated_path = from_real_to_fake_path(pathname);
            if (allocated_path) {
                pathname = allocated_path;
                isFromInput = true;
            }
        } else if (!strcmp(pathname, "/dev/input") || !strcmp(pathname, "/dev/input/")) {
            pathname = get_hook_dir();
        }
    }

    int fd;
    if (real_openat) {
        fd = hasMode ? real_openat(dirfd, pathname, flags, mode)
                     : real_openat(dirfd, pathname, flags);
    } else {
        fd = (int)syscall(SYS_openat, dirfd, pathname, flags, mode);
    }

    if (isFromInput) {
        if (fd >= 0) {
            Logger::log("Adding controller, fd %d event %s\n", fd, get_event(pathname));
            controller_add(fd, get_event(pathname));
        }
        free(allocated_path);
    }

    return fd;
}

EXPORT int stat(const char *pathname, struct stat *statbuf) {
    auto real_stat = resolve_next(my_stat, "stat");
    char *allocated_path = nullptr;
    int event_number = -1;

    if (pathname) {
        if (strstr(pathname, "/dev/input/event")) {
            allocated_path = from_real_to_fake_path(pathname);
            if (allocated_path) {
                pathname = allocated_path;
                event_number = get_event_number(get_event(allocated_path));
            }
        } else if (!strcmp(pathname, "/dev/input") || !strcmp(pathname, "/dev/input/")) {
            pathname = get_hook_dir();
        }
    }

    int ret = real_stat ? real_stat(pathname, statbuf)
                        : (int)syscall(SYS_newfstatat, AT_FDCWD, pathname, statbuf, 0);

    free(allocated_path);

    if (ret == 0 && statbuf != nullptr && event_number >= 0) {
        statbuf->st_rdev = makedev(1, event_number);
    }

    return ret;
}

EXPORT int fstat(int fd, struct stat *buf) {
    auto real_fstat = resolve_next(my_fstat, "fstat");
    int ret = real_fstat ? real_fstat(fd, buf) : (int)syscall(SYS_fstat, fd, buf);

    if (ret == 0 && buf != nullptr) {
        auto controller = controller_event(fd);
        if (controller != nullptr) {
            buf->st_rdev = makedev(1, get_event_number(controller->c_str()));
        }
    }

    return ret;
}

EXPORT int scandir(const char *dirp, struct dirent ***namelist,
                   int (*filter)(const struct dirent *),
                   int (*compar)(const struct dirent **, const struct dirent **)) {
    auto real_scandir = resolve_next(my_scandir, "scandir");

    if (dirp && (!strcmp(dirp, "/dev/input") || !strcmp(dirp, "/dev/input/"))) {
        dirp = get_hook_dir();
    }

    if (!real_scandir) {
        errno = ENOSYS;
        return -1;
    }
    return real_scandir(dirp, namelist, filter, compar);
}

EXPORT DIR *opendir(const char *name) {
    auto real_opendir = resolve_next(my_opendir, "opendir");

    if (name && (!strcmp(name, "/dev/input") || !strcmp(name, "/dev/input/"))) {
        name = get_hook_dir();
    }

    if (!real_opendir) {
        errno = ENOSYS;
        return nullptr;
    }
    return real_opendir(name);
}

EXPORT int inotify_add_watch(int fd, const char *pathname, uint32_t mask) {
    auto real_inotify = resolve_next(my_inotify_add_watch, "inotify_add_watch");
    char *allocated_path = nullptr;

    if (pathname) {
        if (strstr(pathname, "/dev/input/event")) {
            allocated_path = from_real_to_fake_path(pathname);
            if (allocated_path) {
                pathname = allocated_path;
            }
        } else if (!strcmp(pathname, "/dev/input") || !strcmp(pathname, "/dev/input/")) {
            pathname = get_hook_dir();
        }
    }

    int ret = real_inotify ? real_inotify(fd, pathname, mask)
                           : (int)syscall(SYS_inotify_add_watch, fd, pathname, mask);
    free(allocated_path);
    return ret;
}

EXPORT int ioctl(int fd, int op, ...) {
    va_list va;
    va_start(va, op);
    void *argp = va_arg(va, void *);
    va_end(va);

    auto controller = controller_event(fd);
    if (controller == nullptr) {
        auto real_ioctl = resolve_next(my_ioctl, "ioctl");
        if (real_ioctl) {
            return real_ioctl(fd, op, argp);
        }
        return (int)syscall(SYS_ioctl, fd, (unsigned long)(uint32_t)op, argp);
    }

    int type = (op >> 8) & 0xFF;
    int number = op & 0xFF;
    const char *event = controller->c_str();
    int event_number = get_event_number(event);

    if (type == 0x45 && number == 0x1) {
        Logger::log("Hooking ioctl EVIOCGVERSION for event %s\n", event);
        int version = 65536;
        return copy_ioctl_out(argp, op, &version, sizeof(version));
    } else if (type == 0x45 && number == 0x2) {
        Logger::log("Hooking ioctl EVIOCGID for event %s\n", event);
        struct input_id id;
        memset(&id, 0, sizeof(id));
        // Expose a standard wired Xbox 360 identity so SDL/Wine and games that
        // filter or map controllers by VID/PID recognize the synthetic gamepad.
        // EVIOCGNAME intentionally stays "Generic HID Gamepad N" because the
        // DirectInput registry visibility keys in WineUtils use that name.
        id.bustype = 0x03;
        id.vendor = 0x045e;
        id.product = 0x028e;
        id.version = 0x0114;
        return copy_ioctl_out(argp, op, &id, sizeof(id));
    } else if (type == 0x45 && number == 0x6) {
        Logger::log("Hooking ioctl EVIOCGNAME for event %s\n", event);
        if (!argp) {
            errno = EFAULT;
            return -1;
        }
        size_t sz = static_cast<size_t>(_IOC_SIZE(op));
        if (sz > 0) {
            snprintf((char *)argp, sz, "Generic HID Gamepad %d", event_number);
        }
        return 0;
    } else if (type == 0x45 && number == 0x9) {
        Logger::log("Hooking ioctl EVIOCGPROP for event %s\n", event);
        return 0;
    } else if (type == 0x45 && number == 0x18) {
        Logger::log("Hooking ioctl EVIOCGKEY(len) for event %s\n", event);
        char bitmask[KEY_MAX / 8] = {0};
        return copy_ioctl_out(argp, op, bitmask, sizeof(bitmask));
    } else if (type == 0x45 && number == 0x20) {
        Logger::log("Hooking ioctl EVIOCGBIT(0, len) for event %s\n", event);
        char bitmask[EV_MAX / 8] = {0};
        bitmask[EV_SYN / 8] |= (1 << (EV_SYN % 8));
        bitmask[EV_KEY / 8] |= (1 << (EV_KEY % 8));
        bitmask[EV_ABS / 8] |= (1 << (EV_ABS % 8));
        return copy_ioctl_out(argp, op, bitmask, sizeof(bitmask));
    } else if (type == 0x45 && number == 0x21) {
        Logger::log("Hooking ioctl EVIOCGBIT(EV_KEY, len) for event %s\n", event);
        char bitmask[KEY_MAX / 8] = {0};
        for (int i = 0x130; i <= 0x13e; i++) {
            if (i == 0x130)
                bitmask[BTN_A / 8] |= (1 << (BTN_A % 8));
            else if (i == 0x131)
                bitmask[BTN_B / 8] |= (1 << (BTN_B % 8));
            else if (i == 0x132)
                continue;
            else if (i == 0x133)
                bitmask[BTN_X / 8] |= (1 << (BTN_X % 8));
            else if (i == 0x134)
                bitmask[BTN_Y / 8] |= (1 << (BTN_Y % 8));
            else if (i == 0x135)
                continue;
            else if (i == 0x138 || i == 0x139)
                continue; // BTN_TL2/BTN_TR2 are never emitted; skip them so SDL's X360 raw button indices stay aligned
            else
                bitmask[i / 8] |= (1 << (i % 8));
        }
        return copy_ioctl_out(argp, op, bitmask, sizeof(bitmask));
    } else if (type == 0x45 && number == 0x22) {
        Logger::log("Hooking ioctl EVIOCGBIT(EV_REL, len) for event %s\n", event);
        char bitmask[REL_MAX / 8] = {0};
        return copy_ioctl_out(argp, op, bitmask, sizeof(bitmask));
    } else if (type == 0x45 && number == 0x23) {
        Logger::log("Hooking ioctl EVIOCGBIT(EV_ABS, len) for event %s\n", event);
        char bitmask[ABS_MAX / 8] = {0};
        bitmask[ABS_X / 8] |= (1 << (ABS_X % 8));
        bitmask[ABS_Y / 8] |= (1 << (ABS_Y % 8));
        bitmask[ABS_Z / 8] |= (1 << (ABS_Z % 8));
        bitmask[ABS_RX / 8] |= (1 << (ABS_RX % 8));
        bitmask[ABS_RY / 8] |= (1 << (ABS_RY % 8));
        bitmask[ABS_RZ / 8] |= (1 << (ABS_RZ % 8));
        bitmask[ABS_HAT0X / 8] |= (1 << (ABS_HAT0X % 8));
        bitmask[ABS_HAT0Y / 8] |= (1 << (ABS_HAT0Y % 8));
        return copy_ioctl_out(argp, op, bitmask, sizeof(bitmask));
    } else if (type == 0x45 && number == 0x35) {
        Logger::log("Hooking ioctl EVIOCGBIT(EV_FF, len) for event %s\n", event);
        char bitmask[FF_MAX / 8] = {0};
        bitmask[FF_RUMBLE / 8] |= (1 << (FF_RUMBLE % 8));
        bitmask[FF_PERIODIC / 8] |= (1 << (FF_PERIODIC % 8));
        return copy_ioctl_out(argp, op, bitmask, sizeof(bitmask));
    } else if (type == 0x45 && number == 0x80) {
        if (!argp) {
            errno = EFAULT;
            return -1;
        }
        struct ff_effect *effect = (struct ff_effect *)argp;
        int strong = 0;
        int weak = 0;
        uint16_t duration = 0;
        bool should_vibrate = false;
        {
            PthreadLockGuard lock(ff_mutex);
            if (effect->id == -1) {
                effect->id = next_ff_id++;
            }
            get_ff_effects()[effect->id] = *effect;
            duration = effect->replay.length;
            if (effect->type == FF_RUMBLE) {
                strong = effect->u.rumble.strong_magnitude;
                weak = effect->u.rumble.weak_magnitude;
                should_vibrate = true;
            } else if (effect->type == FF_PERIODIC) {
                strong = effect->u.periodic.magnitude;
                weak = effect->u.periodic.magnitude;
                should_vibrate = true;
            }
        }
        if (should_vibrate) {
            send_vibration(strong, weak, duration, (uint16_t)event_number);
        }
        return 0;
    } else if (type == 0x45 && number == 0x81) {
        int id = (int)(intptr_t)argp;
        PthreadLockGuard lock(ff_mutex);
        get_ff_effects().erase(id);
        return 0;
    } else if (type == 0x45 && number == 0x84) {
        int max_effects = 16;
        return copy_ioctl_out(argp, op, &max_effects, sizeof(max_effects));
    } else if (type == 0x45 && number >= 0x40 && number <= 0x51) {
        Logger::log("Hooking ioctl EVIOCGABS(ABS) for event %s\n", event);
        struct input_absinfo abs_info;
        memset(&abs_info, 0, sizeof(abs_info));
        if (number == 0x42 || number == 0x45 || (number >= 0x49 && number <= 0x4A)) {
            abs_info.value = 0;
            abs_info.minimum = 0;
            abs_info.maximum = 255;
        } else if (number >= 0x40 && number <= 0x44) {
            abs_info.value = 0;
            abs_info.minimum = -32768;
            abs_info.maximum = 32767;
        } else if (number >= 0x50 && number <= 0x51) {
            abs_info.value = 0;
            abs_info.minimum = -1;
            abs_info.maximum = 1;
        }
        return copy_ioctl_out(argp, op, &abs_info, sizeof(abs_info));
    } else if (type == 0x45 && number == 0x90) {
        Logger::log("Hooking ioctl EVIOCGRAB for event %s\n", event);
        /* Always pretend this succeeds */
        return 0;
    } else if (type == 0x6A && number == 0x13) {
        Logger::log("Hooking ioctl JSIOCGNAME(len) for event %s\n", event);
        if (!argp) {
            errno = EFAULT;
            return -1;
        }
        size_t sz = static_cast<size_t>(_IOC_SIZE(op));
        if (sz > 0) {
            snprintf((char *)argp, sz, "Generic HID Gamepad %d", event_number);
        }
        return 0;
    } else {
        Logger::log("Unhandled evdev ioctl, type %d number %d\n", type, number);
        auto real_ioctl = resolve_next(my_ioctl, "ioctl");
        if (real_ioctl) {
            return real_ioctl(fd, op, argp);
        }
        return (int)syscall(SYS_ioctl, fd, (unsigned long)(uint32_t)op, argp);
    }
}

EXPORT int close(int fd) {
    auto real_close = resolve_next(my_close, "close");
    if (controller_count.load(std::memory_order_acquire) != 0) {
        PthreadLockGuard lock(controller_mutex);
        auto &map = get_controller_map();
        if (map.erase(fd) > 0) {
            controller_count.store(map.size(), std::memory_order_release);
        }
    }
    if (real_close) {
        return real_close(fd);
    }
    return (int)syscall(SYS_close, fd);
}

EXPORT ssize_t read(int fd, void *buf, size_t count) {
    if (!controller_tracked(fd)) {
        auto real_read = resolve_next(my_read, "read");
        if (real_read) {
            return real_read(fd, buf, count);
        }
        return syscall(SYS_read, fd, buf, count);
    }
    return FakeInputWait::read(fd, buf, count, controller_tracked);
}

EXPORT int poll(struct pollfd *fds, nfds_t count, int timeout) {
    auto real_poll = resolve_next(my_poll, "poll");
    if (!real_poll) {
        errno = ENOSYS;
        return -1;
    }
    if (!controller_count.load(std::memory_order_acquire) || !fds)
        return real_poll(fds, count, timeout);
    if (count > 4096) {
        struct rlimit limit{};
        if (getrlimit(RLIMIT_NOFILE, &limit) == 0 && count > limit.rlim_cur)
            return real_poll(fds, count, timeout);
    }
    bool fake = false;
    for (nfds_t i = 0; i < count; ++i) {
        if (controller_tracked(fds[i].fd)) {
            fake = true;
            break;
        }
    }
    if (!fake) return real_poll(fds, count, timeout);
    timespec wait{timeout / 1000, (timeout % 1000) * 1000000L};
    return FakeInputWait::poll(fds, count, timeout < 0 ? nullptr : &wait, nullptr, controller_tracked);
}

EXPORT int ppoll(struct pollfd *fds, nfds_t count, const timespec *timeout, const sigset_t *mask) {
    auto real_ppoll = resolve_next(my_ppoll, "ppoll");
    if (!real_ppoll) {
        errno = ENOSYS;
        return -1;
    }
    if (!controller_count.load(std::memory_order_acquire) || !fds)
        return real_ppoll(fds, count, timeout, mask);
    if (count > 4096) {
        struct rlimit limit{};
        if (getrlimit(RLIMIT_NOFILE, &limit) == 0 && count > limit.rlim_cur)
            return real_ppoll(fds, count, timeout, mask);
    }
    bool fake = false;
    for (nfds_t i = 0; i < count; ++i) {
        if (controller_tracked(fds[i].fd)) {
            fake = true;
            break;
        }
    }
    if (!fake) return real_ppoll(fds, count, timeout, mask);
    return FakeInputWait::poll(fds, count, timeout, mask, controller_tracked);
}

static void check_ff_event(const struct input_event *ev, uint16_t slot) {
    if (ev->type != EV_FF) return;

    int id = ev->code;
    int value = ev->value;
    if (value > 0) {
        int strong = 0;
        int weak = 0;
        uint16_t duration = 0;
        bool found = false;
        {
            PthreadLockGuard lock(ff_mutex);
            auto &effects = get_ff_effects();
            auto it = effects.find(id);
            if (it != effects.end()) {
                duration = it->second.replay.length;
                if (it->second.type == FF_RUMBLE) {
                    strong = it->second.u.rumble.strong_magnitude;
                    weak = it->second.u.rumble.weak_magnitude;
                    found = true;
                } else if (it->second.type == FF_PERIODIC) {
                    strong = it->second.u.periodic.magnitude;
                    weak = it->second.u.periodic.magnitude;
                    found = true;
                }
            }
        }
        if (found) {
            send_vibration(strong, weak, duration, slot);
        }
    } else {
        send_vibration(0, 0, 0, slot);
    }
}

EXPORT ssize_t write(int fd, const void *buf, size_t count) {
    auto real_write = resolve_next(my_write, "write");

    auto controller = controller_event(fd);
    if (controller != nullptr && buf != nullptr) {
        if (count == sizeof(struct input_event)) {
            const struct input_event *ev = (const struct input_event *)buf;
            uint16_t slot = (uint16_t)get_event_number(controller->c_str());
            check_ff_event(ev, slot);
            // EV_FF events are FF control commands sent by Wine to the fake device.
            // Writing them to the fake evdev file causes Wine to read them back as
            // input events, corrupting controller state and blocking input. Consume
            // them here and return success without writing to the file.
            if (ev->type == EV_FF)
                return (ssize_t)count;
        }
    }
    if (real_write) {
        return real_write(fd, buf, count);
    }
    return syscall(SYS_write, fd, buf, count);
}

EXPORT ssize_t writev(int fd, const struct iovec *iov, int iovcnt) {
    auto real_writev = resolve_next(my_writev, "writev");

    auto controller = controller_event(fd);
    if (controller != nullptr) {
        if (iovcnt <= 0) {
            return real_writev ? real_writev(fd, iov, iovcnt)
                               : syscall(SYS_writev, fd, iov, iovcnt);
        }
        if (!iov) {
            errno = EFAULT;
            return -1;
        }
        if (iovcnt > IOV_MAX) {
            errno = EINVAL;
            return -1;
        }
        uint16_t slot = (uint16_t)get_event_number(controller->c_str());
        // Separate FF control events from regular input events.
        // FF events must not be written to the fake evdev file (see write() above).
        std::vector<struct iovec> filtered;
        try {
            filtered.reserve(static_cast<size_t>(iovcnt));
        } catch (const std::bad_alloc &) {
            errno = ENOMEM;
            return -1;
        }
        for (int i = 0; i < iovcnt; i++) {
            if (iov[i].iov_base != nullptr && iov[i].iov_len == sizeof(struct input_event)) {
                const struct input_event *ev = (const struct input_event *)iov[i].iov_base;
                check_ff_event(ev, slot);
                if (ev->type == EV_FF)
                    continue;
            }
            filtered.push_back(iov[i]);
        }
        if (filtered.empty())
            return (ssize_t)((size_t)iovcnt * sizeof(struct input_event));
        return real_writev ? real_writev(fd, filtered.data(), (int)filtered.size())
                           : syscall(SYS_writev, fd, filtered.data(), (int)filtered.size());
    }
    if (real_writev) {
        return real_writev(fd, iov, iovcnt);
    }
    return syscall(SYS_writev, fd, iov, iovcnt);
}
