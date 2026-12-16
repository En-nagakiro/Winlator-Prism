/*
 * libsubreaper.so — Minimal static-PIE ARM64 process subreaper for Android 15/16+.
 *
 * Why this exists:
 *   Wine/Proton processes fork detached background daemons (wineserver, services.exe,
 *   winedevice.exe, plugplay.exe, rpcss.exe, explorer.exe) whose intermediate parent
 *   exits immediately. On standard Linux those daemons are reparented to PID 1 (init)
 *   and keep running. On Android 16 / Flyme 12 and similar strict OEM ROMs, orphaned
 *   app processes reparented to PID 1 are aggressively reaped/killed, causing Wine
 *   containers to hang or crash at startup across both ARM64EC and x86_64 builds.
 *
 * How it works:
 *   Android unpacks lib/arm64-v8a/libsubreaper.so into nativeLibraryDir with 0755
 *   permissions. Because this ELF has no PT_INTERP and zero dynamic relocations, the
 *   Linux kernel executes it directly at _start:
 *     1. prctl(PR_SET_CHILD_SUBREAPER, 1, 0, 0, 0)
 *     2. clone(SIGCHLD, 0, 0, 0, 0)
 *     3. Child: execve(argv[1], &argv[1], envp)
 *     4. Parent: wait4(-1, &status, 0, NULL) loop until ECHILD (reaping all descendants)
 *
 *   The binary name intentionally avoids "wine" and "exe" so ProcessHelper's
 *   listRunningWineProcesses() does not misclassify it as a Wine guest process.
 *
 * License: GPL-3.0-or-later (matching Winlator-Ludashi).
 */

#include <stdint.h>

#if !defined(__aarch64__)
#error "libsubreaper.so currently targets AArch64 (arm64-v8a)"
#endif

#define SYS_exit_group 94L
#define SYS_nanosleep  101L
#define SYS_prctl      167L
#define SYS_clone      220L
#define SYS_execve     221L
#define SYS_wait4      260L
#define SYS_prlimit64  261L

#define PR_SET_PDEATHSIG       1L
#define PR_SET_CHILD_SUBREAPER 36L
#define RLIMIT_NOFILE          7L
#define SIGTERM                15L
#define SIGCHLD                17L
#define EINTR                  4L
#define ECHILD                 10L
#define WNOHANG                1L

/* After the primary child exits, give wineserver/services a bounded window to flush
 * registry/saves and exit cleanly before returning so the container cannot hang forever. */
#define POST_EXIT_POLL_NS      50000000L /* 50 ms */
#define POST_EXIT_MAX_POLLS    60        /* 3.0 s */

struct rlimit64 {
    uint64_t rlim_cur;
    uint64_t rlim_max;
};

struct timespec64 {
    int64_t tv_sec;
    int64_t tv_nsec;
};

static inline long sys_call1(long nr, long a0) {
    register long x8 __asm__("x8") = nr;
    register long x0 __asm__("x0") = a0;
    __asm__ volatile("svc #0" : "+r"(x0) : "r"(x8) : "memory");
    return x0;
}

static inline long sys_call2(long nr, long a0, long a1) {
    register long x8 __asm__("x8") = nr;
    register long x0 __asm__("x0") = a0;
    register long x1 __asm__("x1") = a1;
    __asm__ volatile("svc #0" : "+r"(x0) : "r"(x1), "r"(x8) : "memory");
    return x0;
}

static inline long sys_call3(long nr, long a0, long a1, long a2) {
    register long x8 __asm__("x8") = nr;
    register long x0 __asm__("x0") = a0;
    register long x1 __asm__("x1") = a1;
    register long x2 __asm__("x2") = a2;
    __asm__ volatile("svc #0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x8) : "memory");
    return x0;
}

static inline long sys_call4(long nr, long a0, long a1, long a2, long a3) {
    register long x8 __asm__("x8") = nr;
    register long x0 __asm__("x0") = a0;
    register long x1 __asm__("x1") = a1;
    register long x2 __asm__("x2") = a2;
    register long x3 __asm__("x3") = a3;
    __asm__ volatile("svc #0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x3), "r"(x8) : "memory");
    return x0;
}

static inline long sys_call5(long nr, long a0, long a1, long a2, long a3, long a4) {
    register long x8 __asm__("x8") = nr;
    register long x0 __asm__("x0") = a0;
    register long x1 __asm__("x1") = a1;
    register long x2 __asm__("x2") = a2;
    register long x3 __asm__("x3") = a3;
    register long x4 __asm__("x4") = a4;
    __asm__ volatile("svc #0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x8) : "memory");
    return x0;
}

__attribute__((noreturn))
static void sys_exit_group(int code) {
    sys_call1(SYS_exit_group, (long)code);
    for (;;) {
        __asm__ volatile("brk #0");
    }
}

__attribute__((used, visibility("hidden"), noreturn))
void subreaper_main(uint64_t *sp) {
    long argc = (long)sp[0];
    if (argc < 2) {
        sys_exit_group(2);
    }

    char **argv = (char **)&sp[1];
    char **envp = (char **)&sp[1 + argc + 1];

    /* Raise RLIMIT_NOFILE soft limit to hard limit before exec so Wine ESYNC eventfds
     * do not exhaust a low inherited soft FD cap (Ludashi #692). */
    struct rlimit64 rl = {0, 0};
    if (sys_call4(SYS_prlimit64, 0L, RLIMIT_NOFILE, 0L, (long)&rl) == 0 && rl.rlim_cur < rl.rlim_max) {
        rl.rlim_cur = rl.rlim_max;
        (void)sys_call4(SYS_prlimit64, 0L, RLIMIT_NOFILE, (long)&rl, 0L);
    }

    /* Become a child subreaper so detached grandchildren never reparent to PID 1.
     * Note: do NOT set PR_SET_PDEATHSIG on this parent process because ProcessHelper
     * launches us from a short-lived Java worker thread, and Linux delivers PDEATHSIG
     * when the spawning thread exits rather than when the Android app process exits. */
    (void)sys_call5(SYS_prctl, PR_SET_CHILD_SUBREAPER, 1L, 0L, 0L, 0L);

    /* Fork via clone(SIGCHLD, ...) without touching userspace TLS/libc. */
    long pid = sys_call5(SYS_clone, SIGCHLD, 0L, 0L, 0L, 0L);
    if (pid == 0) {
        /* Safe here: subreaper_main is single-threaded and stays alive for the whole
         * container lifetime. If subreaper is ever killed externally, notify the primary
         * guest child cleanly via SIGTERM instead of leaving it detached. */
        (void)sys_call5(SYS_prctl, PR_SET_PDEATHSIG, SIGTERM, 0L, 0L, 0L);
        (void)sys_call3(SYS_execve, (long)argv[1], (long)&argv[1], (long)envp);
        sys_exit_group(127);
    }
    if (pid < 0) {
        sys_exit_group(126);
    }

    int child_exit = 0;
    int primary_exited = 0;
    int grace_polls = 0;
    for (;;) {
        int status = 0;
        long options = primary_exited ? WNOHANG : 0L;
        long w = sys_call4(SYS_wait4, -1L, (long)&status, options, 0L);
        if (w == pid) {
            if ((status & 0x7f) == 0) {
                child_exit = (status >> 8) & 0xff;
            } else {
                child_exit = 128 + (status & 0x7f);
            }
            primary_exited = 1;
        } else if (w > 0) {
            /* Reaped a detached child/grandchild; immediately check for more. */
            continue;
        } else if (w == 0) {
            /* Only reachable when primary_exited == 1 (WNOHANG). */
            if (grace_polls >= POST_EXIT_MAX_POLLS) {
                break;
            }
            struct timespec64 ts = {0, POST_EXIT_POLL_NS};
            (void)sys_call2(SYS_nanosleep, (long)&ts, 0L);
            grace_polls++;
        } else {
            if (w == -EINTR) {
                continue;
            }
            /* -ECHILD: every child and adopted orphan has exited. */
            break;
        }
    }

    sys_exit_group(child_exit);
}

__attribute__((naked, used, visibility("default")))
void _start(void) {
    __asm__ volatile(
        "mov x0, sp\n"
        "mov x29, xzr\n"
        "mov x30, xzr\n"
        "b subreaper_main\n"
    );
}
