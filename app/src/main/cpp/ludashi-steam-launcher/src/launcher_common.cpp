#include "launcher_internal.h"
#include "agent_channel.h"
#include "agent_friends.h"

#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static FILE* g_logFile = NULL;

void open_log(void) {
    if (g_logFile) return;
    g_logFile = fopen("C:\\ludashi-launcher.log", "w");
    if (g_logFile) setvbuf(g_logFile, NULL, _IONBF, 0);
}

void log_line(const char* fmt, ...) __attribute__((format(gnu_printf, 1, 2)));

static DWORD g_logT0 = 0;

void log_line(const char* fmt, ...) {
    char msg[1024];
    va_list ap;
    va_start(ap, fmt);
    int n = vsnprintf(msg, sizeof(msg), fmt, ap);
    va_end(ap);
    if (n < 0) n = 0;
    if (n > (int)sizeof(msg) - 1) n = (int)sizeof(msg) - 1;
    msg[n] = '\0';

    if (g_logT0 == 0) g_logT0 = GetTickCount();
    DWORD elapsed = GetTickCount() - g_logT0;

    char buf[1152];
    int m = snprintf(buf, sizeof(buf) - 2, "[%3lu.%03lus] %s",
                     (unsigned long)(elapsed / 1000),
                     (unsigned long)(elapsed % 1000), msg);
    if (m < 0) m = 0;
    if (m > (int)sizeof(buf) - 2) m = (int)sizeof(buf) - 2;
    buf[m] = '\n';
    buf[m + 1] = '\0';

    fputs(buf, stderr);
    OutputDebugStringA(buf);
    if (g_logFile) {
        fputs(buf, g_logFile);
    } else {
        FILE* lf = fopen("C:\\ludashi-launcher.log", "a");
        if (lf) { fputs(buf, lf); fclose(lf); }
    }
}

// Route clean_shutdown.cpp's [ludashi-launcher] markers through our single log handle;
// a separate fopen() there gets clobbered by our next write, dropping the markers
// the Android close path keys off.
void clean_shutdown_log_sink(const char* line) {
    if (line) log_line("%s", line);
}

uint64_t env_u64(const char* name) {
    const char* v = getenv(name);
    if (!v || !*v) return 0;
    return (uint64_t) _strtoui64(v, NULL, 10);
}


int env_int_signed(const char* name, int fallback) {
    const char* v = getenv(name);
    if (!v || !*v) return fallback;
    char* end = NULL;
    long n = strtol(v, &end, 0);
    if (end == v) return fallback;
    return (int) n;
}

int env_int(const char* name, int fallback) {
    const char* v = getenv(name);
    if (!v || !*v) return fallback;
    long n = strtol(v, NULL, 0);
    return (n > 0) ? (int) n : fallback;
}

static const char* const kEAppUpdateErrorNames[] = {
    "No Error", "Unspecified Error", "Paused", "Canceled", "Suspended",
    "No subscription", "No connection", "Connection timeout", "Missing decryption key",
    "Missing configuration", "Disk read failure", "Disk write failure",
    "Not enough disk space", "Corrupt game files", "Waiting for disk",
    "Invalid install path", "Application running", "Dependency failure", "Not installed",
    "Update required", "Still busy", "No connection to content servers",
    "Invalid application configuration", "Invalid content configuration",
    "Manifest unavailable", "Not released", "Region restricted", "Corrupt depot cache",
    "Missing executable", "Invalid platform", "Invalid file system",
    "Corrupt update files", "Download disabled", "Shared library locked",
    "Purchase pending", "Other session playing", "Corrupt download", "Corrupt disk",
    "Missing file permissions", "File locked", "Content unavailable",
    "Requires 64bit operating system", "Missing update files", "Not enough disk quota",
    "Site License locked", "Parental control blocked", "Create process failed",
    "Steam client out of date", "Allowed playtime exceeded", "Corrupt file signature",
    "Missing game files", "Compat tool failed", "Install path removed",
    "Invalid backup path", "Invalid Passcode", "Self updating",
    "Allowed playtime exceeded", "Blocked arguments",
};

const char* eapp_update_error_name(int e) {
    const int count = (int) (sizeof(kEAppUpdateErrorNames) / sizeof(kEAppUpdateErrorNames[0]));
    if (e < 0 || e >= count) return "unknown";
    return kEAppUpdateErrorNames[e];
}


bool is_exec_ptr(void* p) {
    if (!p) return false;
    MEMORY_BASIC_INFORMATION mbi;
    if (VirtualQuery(p, &mbi, sizeof(mbi)) == 0) return false;
    if (mbi.State != MEM_COMMIT) return false;
    DWORD x = mbi.Protect & 0xFF;
    return x == PAGE_EXECUTE || x == PAGE_EXECUTE_READ ||
           x == PAGE_EXECUTE_READWRITE || x == PAGE_EXECUTE_WRITECOPY;
}


void log_iface_vtable(const char* name, void* iface) {
    if (!iface) { log_line("[ludashi-launcher] ifacevt: %s = NULL", name); return; }
    MEMORY_BASIC_INFORMATION mbi;
    if (VirtualQuery(iface, &mbi, sizeof(mbi)) == 0 || mbi.State != MEM_COMMIT) {
        log_line("[ludashi-launcher] ifacevt: %s = %p (unreadable)", name, iface); return;
    }
    void** vt = *(void***) iface;
    char mod[MAX_PATH] = {0};
    HMODULE m = NULL;
    if (vt && GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS
                                 | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                                 (LPCSTR) vt, &m)) {
        GetModuleFileNameA(m, mod, sizeof(mod));
    }
    log_line("[ludashi-launcher] ifacevt: %s iface=%p vtable=%p base=%p vt_rva=0x%tx mod=%s",
             name, iface, (void*) vt, (void*) m,
             (ptrdiff_t) ((char*) vt - (char*) m), mod[0] ? mod : "?");
}

bool interface_looks_valid(void* iface, int probeSlot) {
    if (!iface) return false;
    MEMORY_BASIC_INFORMATION mbi;
    if (VirtualQuery(iface, &mbi, sizeof(mbi)) == 0 || mbi.State != MEM_COMMIT) return false;
    void** vt = *(void***) iface;
    if (!vt) return false;
    if (VirtualQuery(vt, &mbi, sizeof(mbi)) == 0 || mbi.State != MEM_COMMIT) return false;
    return is_exec_ptr(vt[0]) && is_exec_ptr(vt[probeSlot]);
}

void dump_engine_vtable(void* engine, int count) {
    if (!engine) return;
    void** vt = *(void***) engine;
    MEMORY_BASIC_INFORMATION mbi;
    if (!vt || VirtualQuery(vt, &mbi, sizeof(mbi)) == 0 || mbi.State != MEM_COMMIT) {
        log_line("[ludashi-launcher] enginevt: vtable pointer %p unreadable", (void*) vt);
        return;
    }
    log_line("[ludashi-launcher] enginevt: engine=%p vtable=%p ptrsize=%d",
             engine, (void*) vt, (int) sizeof(void*));
    for (int i = 0; i < count; ++i) {
        void* fn = vt[i];
        if (!is_exec_ptr(fn)) continue;
        char mod[MAX_PATH] = {0};
        HMODULE m = NULL;
        if (GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS
                               | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                               (LPCSTR) fn, &m)) {
            GetModuleFileNameA(m, mod, sizeof(mod));
        }
        const char* base = strrchr(mod, '\\');
        base = base ? base + 1 : mod;
        log_line("[ludashi-launcher] enginevt: [%d] off=0x%X fn=%p mod=%s",
                 i, (unsigned) (i * sizeof(void*)), fn, base[0] ? base : "?");
    }
}


void launcher_agent_init(void) {
    ac::init_from_env(log_line);
}

void launcher_agent_on_callback(const char* cb) {
    af::on_callback(cb);
}

void launcher_social_callback(void* buffer, unsigned int appId) {
    char* cb = (char*)buffer;
    af::on_callback(cb);
    int cbid = 0;
    memcpy(&cbid, cb + 4, 4);
    if (cbid == 1103) {
        void* param = nullptr;
        memcpy(&param, cb + 8, sizeof(param));
        if (param && !IsBadReadPtr(param, 148)) {
            uint64_t gid = 0;
            memcpy(&gid, param, 8);
            char name[128];
            memcpy(name, (char*)param + 9, 127);
            name[127] = 0;
            unsigned int aid = (unsigned int)(gid & 0xffffffu);
            unsigned int current = 0, maximum = 0;
            memcpy(&current, (char*)param + 140, 4);
            memcpy(&maximum, (char*)param + 144, 4);
            if (aid == appId && name[0] && (maximum == 0 || current >= maximum)) {
                ac::emit_achievement(name);
            }
        }
    }
}

void launcher_friends_init(CreateInterfaceFn ci, int hUser, int pipe, const char* gameName) {
    af::init(ci, hUser, pipe, log_line, gameName);
}

void launcher_friends_tick(void) {
    af::tick();
}

