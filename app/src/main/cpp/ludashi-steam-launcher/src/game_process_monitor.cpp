#include "launcher_internal.h"
#include "clean_shutdown.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <tlhelp32.h>
#include <filesystem>
#include <string>
#include <vector>

void log_game_process_modules(unsigned long pid) {
    if (pid == 0) {
        log_line("[ludashi-launcher] gamemodules: no game pid resolved");
        return;
    }
    HANDLE snap = INVALID_HANDLE_VALUE;
    for (int attempt = 0; attempt < 5 && snap == INVALID_HANDLE_VALUE; ++attempt) {
        snap = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE | TH32CS_SNAPMODULE32,
                                        (DWORD) pid);
        if (snap == INVALID_HANDLE_VALUE) Sleep(200);
    }
    if (snap == INVALID_HANDLE_VALUE) {
        DWORD gle = GetLastError();
        log_line("[ludashi-launcher] gamemodules: snapshot of pid=%lu failed GLE=%lu%s",
                 pid, gle,
                 gle == 299 ? " (ERROR_PARTIAL_COPY — a 32-bit agent cannot enumerate a "
                              "64-bit game's modules; diagnostic only)" : "");
        return;
    }
    MODULEENTRY32 me;
    me.dwSize = sizeof(me);
    int total = 0, steamish = 0;
    std::vector<std::string> allNames;
    if (Module32First(snap, &me)) {
        do {
            total++;
            if (allNames.size() < 40) allNames.emplace_back(me.szModule);
            char lower[MAX_PATH];
            snprintf(lower, sizeof(lower), "%s", me.szModule);
            for (char* p = lower; *p; ++p) *p = (char) tolower((unsigned char) *p);
            if (strstr(lower, "steam") || strstr(lower, "gameoverlay")) {
                steamish++;
                log_line("[ludashi-launcher] gamemodules: pid=%lu %s <- %s",
                         pid, me.szModule, me.szExePath);
            }
        } while (Module32Next(snap, &me));
    }
    CloseHandle(snap);
    log_line("[ludashi-launcher] gamemodules: pid=%lu total=%d steam-related=%d",
             pid, total, steamish);
    if (steamish == 0) {
        std::string joined;
        for (const auto& n : allNames) {
            if (!joined.empty()) joined += " ";
            joined += n;
        }
        log_line("[ludashi-launcher] gamemodules: pid=%lu loaded NO steam module — the game "
                 "never bound to this client. modules: %s", pid, joined.c_str());
    }
}

void resolve_game_root_dir(const char* gameExe, char* out, size_t outSize) {
    if (!out || outSize == 0) return;
    out[0] = '\0';
    if (!gameExe || !*gameExe) return;

    const char* marker = "\\steamapps\\common\\";
    size_t mlen = strlen(marker);
    for (const char* s = gameExe; *s; ++s) {
        if (_strnicmp(s, marker, mlen) != 0) continue;
        const char* dirStart = s + mlen;
        const char* dirEnd = strchr(dirStart, '\\');
        if (!dirEnd) break;
        size_t len = (size_t)(dirEnd - gameExe);
        if (len == 0 || len >= outSize) return;
        memcpy(out, gameExe, len);
        out[len] = '\0';
        return;
    }

    const char* slash = strrchr(gameExe, '\\');
    if (!slash || slash == gameExe) return;
    size_t len = (size_t)(slash - gameExe);
    if (len >= outSize) return;
    memcpy(out, gameExe, len);
    out[len] = '\0';
}

static const int kLaunchRegisterGraceMs = 20000;

bool wait_for_game_process(const char* exeName, int maxSeconds, const char* context,
                                  Steam_BGetCallback_fn bGetCallback,
                                  Steam_FreeLastCallback_fn freeLastCallback,
                                  int pipe, void* blockUser) {
    const int kPollMs = 500;
    const int kHeartbeatMs = 5000;
    int elapsed = 0;
    int sinceHeartbeat = 0;
    bool steamRegistered = false;
    while (elapsed < maxSeconds * 1000) {
        if (ludashi_launcher_count_game_processes() > 0) {
            log_line("[ludashi-launcher] LaunchApp: \"%s\" is running after %dms (%s)",
                     exeName, elapsed, context);
            return true;
        }
        if (bGetCallback && freeLastCallback) {
            char cb[64];
            while (bGetCallback(pipe, cb)) { launcher_agent_on_callback(cb); freeLastCallback(pipe); }
        }
        if (blockUser) {
            int running = 0;
            query_running_game_quiet(blockUser, &running);
            if (!steamRegistered) {
                if (running > 0) {
                    steamRegistered = true;
                    log_line("[ludashi-launcher] LaunchApp: Steam registered the app as running "
                             "after %dms — the launch was accepted, waiting for the process",
                             elapsed);
                } else if (elapsed >= kLaunchRegisterGraceMs) {
                    log_line("[ludashi-launcher] LaunchApp: Steam still reports 0 running games "
                             "after %dms and \"%s\" has not spawned — the dispatch did not "
                             "take effect; stopping the wait early instead of burning %ds",
                             elapsed, exeName, maxSeconds);
                    return false;
                }
            } else if (running == 0) {
                log_line("[ludashi-launcher] LaunchApp: Steam de-registered the app after %dms "
                         "and \"%s\" was never seen alive — the game started and exited "
                         "immediately (startup crash); not waiting the remaining %ds",
                         elapsed, exeName, maxSeconds - elapsed / 1000);
                return false;
            }
        }
        Sleep(kPollMs);
        elapsed += kPollMs;
        sinceHeartbeat += kPollMs;
        if (sinceHeartbeat >= kHeartbeatMs) {
            sinceHeartbeat = 0;
            log_line("[ludashi-launcher] LaunchApp: still waiting for \"%s\" to appear "
                     "(%ds/%ds, steam-registered=%d, %s)",
                     exeName, elapsed / 1000, maxSeconds, steamRegistered ? 1 : 0, context);
        }
    }
    return ludashi_launcher_count_game_processes() > 0;
}

bool create_process_game(const char* gameExe, const char* exeName) {
    if (ludashi_launcher_count_game_processes() > 0) {
        log_line("[ludashi-launcher] CreateProcess fallback skipped — \"%s\" is already "
                 "running (Steam owns the launch)", exeName);
        return true;
    }

    char cwd[MAX_PATH];
    snprintf(cwd, sizeof(cwd), "%s", gameExe);
    char* slash = strrchr(cwd, '\\');
    if (slash) *slash = '\0'; else cwd[0] = '\0';

    // The same arguments LaunchApp would have handed Steam, so a +connect join survives the fallback.
    const char* userArgs = getenv("LUDASHI_STEAM_USER_ARGS");
    char cmd[MAX_PATH + 4096];
    snprintf(cmd, sizeof(cmd), "\"%s\"%s%s", gameExe,
             (userArgs && *userArgs) ? " " : "", (userArgs && *userArgs) ? userArgs : "");

    STARTUPINFOA si;
    memset(&si, 0, sizeof(si));
    si.cb = sizeof(si);
    PROCESS_INFORMATION pi;
    memset(&pi, 0, sizeof(pi));

    // Inherit our env (SteamAppId etc.) so the game's SteamAPI_Init attaches to
    // our logged-on steamclient session.
    BOOL ok = CreateProcessA(gameExe, cmd, NULL, NULL, FALSE,
                             0, NULL, cwd[0] ? cwd : NULL, &si, &pi);
    if (!ok) {
        log_line("[ludashi-launcher] CreateProcess fallback FAILED for \"%s\" (GLE=%lu)",
                 exeName, GetLastError());
        return false;
    }
    log_line("[ludashi-launcher] game process started pid=%lu via CreateProcess "
             "fallback (\"%s\")", (unsigned long) pi.dwProcessId, exeName);
    if (pi.hThread) CloseHandle(pi.hThread);
    if (pi.hProcess) CloseHandle(pi.hProcess);
    return true;
}

void dump_loaded_modules(const char* when) {
    HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE | TH32CS_SNAPMODULE32,
                                           GetCurrentProcessId());
    if (snap == INVALID_HANDLE_VALUE) {
        log_line("[ludashi-launcher] modules(%s): CreateToolhelp32Snapshot failed GLE=%lu",
                 when, GetLastError());
        return;
    }
    MODULEENTRY32 me;
    me.dwSize = sizeof(me);
    int n = 0;
    if (Module32First(snap, &me)) {
        do {
            log_line("[ludashi-launcher] modules(%s): base=%p size=0x%lx name=%s path=%s",
                     when, me.modBaseAddr, (unsigned long) me.modBaseSize,
                     me.szModule, me.szExePath);
            n++;
        } while (Module32Next(snap, &me));
    }
    log_line("[ludashi-launcher] modules(%s): total=%d", when, n);
    CloseHandle(snap);
}

LONG WINAPI launcher_unhandled_filter(EXCEPTION_POINTERS* info) {
    if (!info || !info->ExceptionRecord) return EXCEPTION_EXECUTE_HANDLER;
    const EXCEPTION_RECORD* er = info->ExceptionRecord;
    void* ip = er->ExceptionAddress;

    char modName[MAX_PATH] = {0};
    HMODULE faultMod = NULL;
    if (GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS
                           | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                           (LPCSTR)ip, &faultMod)) {
        GetModuleFileNameA(faultMod, modName, sizeof(modName));
    }

    char bytes[3 * 16 + 1] = {0};
    {
        MEMORY_BASIC_INFORMATION mbi;
        if (VirtualQuery(ip, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT) {
            const unsigned char* p = (const unsigned char*)ip;
            int hp = 0;
            for (int i = 0; i < 16 && hp + 3 < (int)sizeof(bytes); ++i) {
                hp += snprintf(bytes + hp, sizeof(bytes) - hp, "%02x ", p[i]);
            }
        }
    }

    log_line("[ludashi-launcher] UEF: tid=%lu pid=%lu exc=0x%lx at %p mod='%s' bytes=%s",
             (unsigned long) GetCurrentThreadId(),
             (unsigned long) GetCurrentProcessId(),
             er->ExceptionCode, ip, modName[0] ? modName : "(unknown)", bytes);
    if (er->ExceptionCode == EXCEPTION_ACCESS_VIOLATION && er->NumberParameters >= 2) {
        const char* op = (er->ExceptionInformation[0] == 0) ? "read"
                       : (er->ExceptionInformation[0] == 1) ? "write"
                       : (er->ExceptionInformation[0] == 8) ? "DEP" : "?";
        log_line("[ludashi-launcher] UEF: AV %s fault_addr=0x%llx",
                 op, (unsigned long long) er->ExceptionInformation[1]);
    }

    {
        MEMORY_BASIC_INFORMATION mbi;
        if (VirtualQuery(ip, &mbi, sizeof(mbi))) {
            log_line("[ludashi-launcher] UEF: page base=%p size=0x%llx state=0x%lx "
                     "protect=0x%lx alloc_protect=0x%lx type=0x%lx",
                     mbi.BaseAddress, (unsigned long long) mbi.RegionSize,
                     mbi.State, mbi.Protect, mbi.AllocationProtect, mbi.Type);
        }
    }

    if (info->ContextRecord) {
        const CONTEXT* c = info->ContextRecord;
#ifdef __i386__
        log_line("[ludashi-launcher] UEF: ctx Eip=%lx Esp=%lx Ebp=%lx",
                 (unsigned long) c->Eip, (unsigned long) c->Esp,
                 (unsigned long) c->Ebp);
        log_line("[ludashi-launcher] UEF: ctx Eax=%lx Ecx=%lx Edx=%lx Ebx=%lx",
                 (unsigned long) c->Eax, (unsigned long) c->Ecx,
                 (unsigned long) c->Edx, (unsigned long) c->Ebx);
        log_line("[ludashi-launcher] UEF: ctx Esi=%lx Edi=%lx",
                 (unsigned long) c->Esi, (unsigned long) c->Edi);
        const uintptr_t* sp = (const uintptr_t*) c->Esp;
#else
        log_line("[ludashi-launcher] UEF: ctx Rip=%llx Rsp=%llx Rbp=%llx",
                 (unsigned long long) c->Rip,
                 (unsigned long long) c->Rsp,
                 (unsigned long long) c->Rbp);
        log_line("[ludashi-launcher] UEF: ctx Rax=%llx Rcx=%llx Rdx=%llx Rbx=%llx",
                 (unsigned long long) c->Rax, (unsigned long long) c->Rcx,
                 (unsigned long long) c->Rdx, (unsigned long long) c->Rbx);
        log_line("[ludashi-launcher] UEF: ctx Rsi=%llx Rdi=%llx R8=%llx R9=%llx",
                 (unsigned long long) c->Rsi, (unsigned long long) c->Rdi,
                 (unsigned long long) c->R8,  (unsigned long long) c->R9);
        const uintptr_t* sp = (const uintptr_t*) c->Rsp;
#endif
        MEMORY_BASIC_INFORMATION smbi;
        if (sp && VirtualQuery((LPCVOID) sp, &smbi, sizeof(smbi))
            && smbi.State == MEM_COMMIT) {
            char chain[256]; int p = 0;
            for (int i = 0; i < 8; ++i) {
                p += snprintf(chain + p, sizeof(chain) - p, "%llx ",
                              (unsigned long long) sp[i]);
            }
            log_line("[ludashi-launcher] UEF: stack[0..7]=%s", chain);
        }
    }

    dump_loaded_modules("UEF");
    return EXCEPTION_EXECUTE_HANDLER;
}

void log_steam_named_pipes(const char* when) {
    WIN32_FIND_DATAA fd;
    HANDLE h = FindFirstFileA("\\\\.\\pipe\\*", &fd);
    if (h == INVALID_HANDLE_VALUE) {
        log_line("[ludashi-launcher] pipes(%s): enumeration unavailable GLE=%lu",
                 when, GetLastError());
        return;
    }
    int total = 0, steamish = 0;
    do {
        total++;
        char lower[MAX_PATH];
        snprintf(lower, sizeof(lower), "%s", fd.cFileName);
        for (char* p = lower; *p; ++p) *p = (char) tolower((unsigned char) *p);
        if (strstr(lower, "steam") || strstr(lower, "valve")) {
            steamish++;
            log_line("[ludashi-launcher] pipes(%s): %s", when, fd.cFileName);
        }
    } while (FindNextFileA(h, &fd));
    FindClose(h);
    log_line("[ludashi-launcher] pipes(%s): total=%d steam-related=%d", when, total, steamish);
}

bool start_steam_client_service(void) {
    const char* kSvcName = "Steam Client Service";
    static const char* const kSvcExeCandidates[] = {
        "C:\\Program Files (x86)\\Steam\\bin\\steamservice.exe",
        "C:\\Program Files (x86)\\Common Files\\Steam\\steamservice.exe",
    };
    const char* kSvcExe = NULL;
    for (const char* cand : kSvcExeCandidates) {
        DWORD a = GetFileAttributesA(cand);
        if (a != INVALID_FILE_ATTRIBUTES && !(a & FILE_ATTRIBUTE_DIRECTORY)) { kSvcExe = cand; break; }
    }
    if (!kSvcExe) {
        log_line("[ludashi-launcher] steamservice: binary not present at %s or %s — "
                 "LaunchApp's IPC queue will have no peer; will use "
                 "CreateProcess fallback", kSvcExeCandidates[0], kSvcExeCandidates[1]);
        return false;
    }
    char svcBinPathBuf[MAX_PATH + 32];
    snprintf(svcBinPathBuf, sizeof(svcBinPathBuf), "\"%s\" /RunAsService", kSvcExe);
    const char* kSvcBinPath = svcBinPathBuf;
    log_line("[ludashi-launcher] steamservice: found %s", kSvcExe);

    SC_HANDLE scm = OpenSCManagerA(NULL, NULL, SC_MANAGER_ALL_ACCESS);
    if (!scm) {
        log_line("[ludashi-launcher] steamservice: OpenSCManager failed GLE=%lu",
                 GetLastError());
        return false;
    }

    SC_HANDLE svc = OpenServiceA(scm, kSvcName, SERVICE_ALL_ACCESS);
    if (!svc) {
        DWORD err = GetLastError();
        if (err == ERROR_SERVICE_DOES_NOT_EXIST) {
            log_line("[ludashi-launcher] steamservice: service missing — "
                     "installing as \"%s\"", kSvcName);
            svc = CreateServiceA(
                scm, kSvcName, kSvcName,
                SERVICE_ALL_ACCESS,
                SERVICE_WIN32_OWN_PROCESS,
                SERVICE_DEMAND_START,
                SERVICE_ERROR_NORMAL,
                kSvcBinPath,
                NULL, NULL, NULL, NULL, NULL);
            if (!svc) {
                log_line("[ludashi-launcher] steamservice: CreateService failed GLE=%lu",
                         GetLastError());
                CloseServiceHandle(scm);
                return false;
            }
            log_line("[ludashi-launcher] steamservice: service installed");
        } else {
            log_line("[ludashi-launcher] steamservice: OpenService failed GLE=%lu", err);
            CloseServiceHandle(scm);
            return false;
        }
    }

    {
        BYTE cfgBuf[8192];
        DWORD needed = 0;
        LPQUERY_SERVICE_CONFIGA cfg = (LPQUERY_SERVICE_CONFIGA) cfgBuf;
        if (QueryServiceConfigA(svc, cfg, sizeof(cfgBuf), &needed)
            && cfg->lpBinaryPathName
            && _stricmp(cfg->lpBinaryPathName, kSvcBinPath) != 0) {
            log_line("[ludashi-launcher] steamservice: registered path \"%s\" differs from "
                     "\"%s\" — reconfiguring", cfg->lpBinaryPathName, kSvcBinPath);
            SERVICE_STATUS st;
            memset(&st, 0, sizeof(st));
            QueryServiceStatus(svc, &st);
            if (st.dwCurrentState != SERVICE_STOPPED) {
                ControlService(svc, SERVICE_CONTROL_STOP, &st);
                for (int i = 0; i < 25; ++i) {
                    if (!QueryServiceStatus(svc, &st)) break;
                    if (st.dwCurrentState == SERVICE_STOPPED) break;
                    Sleep(200);
                }
            }
            if (!ChangeServiceConfigA(svc, SERVICE_NO_CHANGE, SERVICE_NO_CHANGE,
                                      SERVICE_NO_CHANGE, kSvcBinPath, NULL, NULL,
                                      NULL, NULL, NULL, NULL)) {
                log_line("[ludashi-launcher] steamservice: ChangeServiceConfig failed GLE=%lu",
                         GetLastError());
            }
        }
    }

    SERVICE_STATUS status;
    memset(&status, 0, sizeof(status));
    QueryServiceStatus(svc, &status);
    log_line("[ludashi-launcher] steamservice: pre-start state=%lu", status.dwCurrentState);

    if (status.dwCurrentState != SERVICE_RUNNING) {
        if (!StartServiceA(svc, 0, NULL)) {
            DWORD err = GetLastError();
            if (err != ERROR_SERVICE_ALREADY_RUNNING) {
                log_line("[ludashi-launcher] steamservice: StartService failed GLE=%lu", err);
                memset(&status, 0, sizeof(status));
                QueryServiceStatus(svc, &status);
            }
        }
        int waited = 0;
        while (waited < 30000) {
            if (!QueryServiceStatus(svc, &status)) break;
            if (status.dwCurrentState == SERVICE_RUNNING ||
                status.dwCurrentState == SERVICE_STOPPED) break;
            Sleep(200);
            waited += 200;
        }
        log_line("[ludashi-launcher] steamservice: post-start state=%lu after %dms",
                 status.dwCurrentState, waited);
        if (status.dwCurrentState != SERVICE_RUNNING
            && _stricmp(kSvcExe, kSvcExeCandidates[0]) == 0) {
            DWORD altAttr = GetFileAttributesA(kSvcExeCandidates[1]);
            if (altAttr != INVALID_FILE_ATTRIBUTES && !(altAttr & FILE_ATTRIBUTE_DIRECTORY)) {
                char altBin[MAX_PATH + 32];
                snprintf(altBin, sizeof(altBin), "\"%s\" /RunAsService", kSvcExeCandidates[1]);
                log_line("[ludashi-launcher] steamservice: canonical path did not start — "
                         "reconfiguring to %s and retrying", kSvcExeCandidates[1]);
                if (ChangeServiceConfigA(svc, SERVICE_NO_CHANGE, SERVICE_NO_CHANGE,
                                         SERVICE_NO_CHANGE, altBin, NULL, NULL,
                                         NULL, NULL, NULL, NULL)
                    && (StartServiceA(svc, 0, NULL)
                        || GetLastError() == ERROR_SERVICE_ALREADY_RUNNING)) {
                    int w2 = 0;
                    while (w2 < 30000) {
                        if (!QueryServiceStatus(svc, &status)) break;
                        if (status.dwCurrentState == SERVICE_RUNNING ||
                            status.dwCurrentState == SERVICE_STOPPED) break;
                        Sleep(200);
                        w2 += 200;
                    }
                    log_line("[ludashi-launcher] steamservice: fallback post-start state=%lu "
                             "after %dms", status.dwCurrentState, w2);
                } else {
                    log_line("[ludashi-launcher] steamservice: fallback start failed GLE=%lu",
                             GetLastError());
                }
            }
        }
        if (status.dwCurrentState != SERVICE_RUNNING) {
            if (DeleteService(svc)) {
                log_line("[ludashi-launcher] steamservice: service is wedged — deregistered so the "
                         "next launch recreates it cleanly");
            } else {
                log_line("[ludashi-launcher] steamservice: DeleteService failed GLE=%lu",
                         GetLastError());
            }
        }
    }

    bool running = (status.dwCurrentState == SERVICE_RUNNING);
    CloseServiceHandle(svc);
    CloseServiceHandle(scm);
    log_steam_named_pipes("post-service-start");
    return running;
}

