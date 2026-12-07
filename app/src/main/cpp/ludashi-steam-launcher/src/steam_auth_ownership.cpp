#include "launcher_internal.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <filesystem>
#include <string>
#include <vector>

static bool file_contains_valve_company(const std::filesystem::path& p) {
    static const char kNeedle[] =
        "V\0a\0l\0v\0e\0 \0C\0o\0r\0p\0o\0r\0a\0t\0i\0o\0n\0";
    const size_t needleLen = sizeof(kNeedle) - 1;
    FILE* f = fopen(p.string().c_str(), "rb");
    if (!f) return false;
    std::vector<char> buf(1 << 20);
    size_t carry = 0;
    bool found = false;
    while (!found) {
        size_t n = fread(buf.data() + carry, 1, buf.size() - carry, f);
        if (n == 0) break;
        size_t total = carry + n;
        for (size_t i = 0; i + needleLen <= total; ++i) {
            if (memcmp(buf.data() + i, kNeedle, needleLen) == 0) { found = true; break; }
        }
        carry = (total >= needleLen - 1) ? needleLen - 1 : total;
        memmove(buf.data(), buf.data() + (total - carry), carry);
    }
    fclose(f);
    return found;
}

void verify_game_steam_api(const char* gameRootDir) {
    if (!gameRootDir || !gameRootDir[0]) return;

    std::vector<std::filesystem::path> apis;
    try {
        for (auto it = std::filesystem::recursive_directory_iterator(
                     gameRootDir, std::filesystem::directory_options::skip_permission_denied);
             it != std::filesystem::recursive_directory_iterator(); ++it) {
            if (!it->is_regular_file()) continue;
            std::string lower = it->path().filename().string();
            for (char& c : lower) c = (char) tolower((unsigned char) c);
            if (lower == "steam_api.dll" || lower == "steam_api64.dll") {
                apis.push_back(it->path());
            }
        }
    } catch (const std::exception& e) {
        log_line("[ludashi-launcher] steam_api: scan failed (%s)", e.what());
        return;
    }

    int emulated = 0, restored = 0;
    for (const auto& api : apis) {
        std::string name = api.filename().string();
        std::string lower = name;
        for (char& c : lower) c = (char) tolower((unsigned char) c);

        uintmax_t size = 0;
        try { size = std::filesystem::file_size(api); } catch (...) {}
        bool genuine = file_contains_valve_company(api);
        std::filesystem::path backup = api;
        backup += ".orig";
        bool haveBackup = std::filesystem::is_regular_file(backup);
        uintmax_t backupSize = 0;
        if (haveBackup) {
            try { backupSize = std::filesystem::file_size(backup); } catch (...) {}
        }
        log_line("[ludashi-launcher] steam_api: %s size=%llu valve-signed=%d backup=%s%llu",
                 api.string().c_str(), (unsigned long long) size, genuine ? 1 : 0,
                 haveBackup ? "yes:" : "none:", (unsigned long long) backupSize);

        if (genuine) continue;
        emulated++;
        if (!haveBackup || backupSize == 0) {
            log_line("[ludashi-launcher] steam_api: WARNING — \"%s\" is NOT the game's genuine "
                     "Valve DLL and there is no .orig backup to restore. The game's "
                     "SteamAPI_Init cannot reach this client, so its online/version "
                     "handshake will fail. Verify the game files.", name.c_str());
            continue;
        }
        if (!CopyFileA(backup.string().c_str(), api.string().c_str(), FALSE)) {
            log_line("[ludashi-launcher] steam_api: restore of \"%s\" from .orig FAILED (GLE=%lu)",
                     name.c_str(), GetLastError());
            continue;
        }
        restored++;
        log_line("[ludashi-launcher] steam_api: restored genuine \"%s\" from .orig backup",
                 name.c_str());

        std::filesystem::path stub = api.parent_path() /
            (lower == "steam_api64.dll" ? "steamclient64.dll" : "steamclient.dll");
        std::error_code sec;
        if (std::filesystem::is_regular_file(stub, sec)) {
            uintmax_t stubSize = std::filesystem::file_size(stub, sec);
            if (!sec && stubSize < 200000 && !file_contains_valve_company(stub)) {
                std::filesystem::remove(stub, sec);
                log_line("[ludashi-launcher] steam_api: removed emulator steamclient stub %s",
                         stub.string().c_str());
            }
        }
    }
    log_line("[ludashi-launcher] steam_api: %zu checked, %d non-genuine, %d restored",
             apis.size(), emulated, restored);
}


static const char* const kBlockedRequestPath = "C:\\ludashi-steam-blocked.txt";
static const char* const kBlockedAnswerPath  = "C:\\ludashi-steam-blocked-answer.txt";

void query_running_game_quiet(void* user, int* countOut) {
    if (countOut) *countOut = 0;
    if (!user) return;
    void** vt = *(void***) user;
    void* numP = vt[kVtUser_NumGamesRunning];
    if (!is_exec_ptr(numP)) return;
    typedef int (LUDASHI_THISCALL *NumGamesRunningFn2)(void* self);
    int n = ((NumGamesRunningFn2) numP)(user);
    if (countOut) *countOut = n;
}

uint32_t query_running_game(void* user, uint32_t* pidOut, int* countOut) {
    if (pidOut) *pidOut = 0;
    if (countOut) *countOut = 0;
    if (!user) return 0;
    void** vt = *(void***) user;
    void* numP = vt[kVtUser_NumGamesRunning];
    void* idP  = vt[kVtUser_GetRunningGameID];
    if (!is_exec_ptr(numP) || !is_exec_ptr(idP)) {
        log_line("[ludashi-launcher] blocked-check: running-game slots not executable");
        return 0;
    }
    typedef int (LUDASHI_THISCALL *NumGamesRunningFn)(void* self);
    typedef uint64_t* (LUDASHI_THISCALL *GetRunningGameIDFn)(void* self, uint64_t* out, int index);
    int n = ((NumGamesRunningFn) numP)(user);
    if (countOut) *countOut = n;
    if (n <= 0) return 0;
    uint64_t gameId = 0;
    ((GetRunningGameIDFn) idP)(user, &gameId, 0);
    uint32_t appId = (uint32_t) (gameId & 0xFFFFFFull);
    uint32_t pid = 0;
    void* pidP = vt[kVtUser_GetRunningGamePID];
    if (is_exec_ptr(pidP)) {
        typedef int (LUDASHI_THISCALL *GetRunningGamePIDFn)(void* self, int index);
        int rc = ((GetRunningGamePIDFn) pidP)(user, 0);
        if (rc > 0) pid = (uint32_t) rc;
    }
    if (pidOut) *pidOut = pid;
    log_line("[ludashi-launcher] blocked-check: NumGamesRunning=%d gameID=0x%llx appId=%u pid=%u",
             n, (unsigned long long) gameId, appId, pid);
    return appId;
}

bool query_other_session(void* user, uint32_t* appIdOut) {
    if (appIdOut) *appIdOut = 0;
    if (!user) return false;
    void** vt = *(void***) user;
    void* p = vt[kVtUser_BIsOtherSessionPlaying];
    if (!is_exec_ptr(p)) return false;
    typedef bool (LUDASHI_THISCALL *BIsOtherSessionPlayingFn)(void* self, uint32_t* out);
    uint32_t appId = 0;
    bool blocked = ((BIsOtherSessionPlayingFn) p)(user, &appId);
    if (appIdOut) *appIdOut = appId;
    if (blocked) {
        log_line("[ludashi-launcher] blocked-check: BIsOtherSessionPlaying=1 appId=%u", appId);
    }
    return blocked;
}

void write_blocked_request(const char* kind, uint32_t blockingAppId,
                                  uint32_t targetAppId, uint32_t pid) {
    DeleteFileA(kBlockedAnswerPath);
    FILE* f = fopen(kBlockedRequestPath, "wb");
    if (f) {
        fprintf(f, "kind=%s\nblocking=%u\ntarget=%u\npid=%u\n",
                kind, blockingAppId, targetAppId, pid);
        fclose(f);
    }
    log_line("[ludashi-launcher] BLOCKED: kind=%s blocking=%u target=%u pid=%u",
             kind, blockingAppId, targetAppId, pid);
}

bool wait_blocked_answer(int timeoutMs, Steam_BGetCallback_fn bGetCallback,
                                Steam_FreeLastCallback_fn freeLastCallback, int pipe) {
    const int stepMs = 100;
    for (int waited = 0; waited < timeoutMs; waited += stepMs) {
        if (bGetCallback && freeLastCallback) {
            char cb[64];
            while (bGetCallback(pipe, cb)) { launcher_agent_on_callback(cb); freeLastCallback(pipe); }
        }
        FILE* f = fopen(kBlockedAnswerPath, "rb");
        if (f) {
            char buf[32] = {0};
            size_t got = fread(buf, 1, sizeof(buf) - 1, f);
            fclose(f);
            buf[got] = '\0';
            for (char* p = buf; *p; ++p) {
                if (*p == '\r' || *p == '\n') { *p = '\0'; break; }
            }
            DeleteFileA(kBlockedAnswerPath);
            DeleteFileA(kBlockedRequestPath);
            log_line("[ludashi-launcher] BLOCKED: answer=\"%s\"", buf);
            return strcmp(buf, "stop") == 0;
        }
        Sleep(stepMs);
    }
    DeleteFileA(kBlockedRequestPath);
    log_line("[ludashi-launcher] BLOCKED: no answer within %dms", timeoutMs);
    return false;
}

bool clear_running_game(void* engine, void* user, void* appMgr, uint32_t blockingAppId,
                               Steam_BGetCallback_fn bGetCallback,
                               Steam_FreeLastCallback_fn freeLastCallback, int pipe) {
    (void) engine;
    if (appMgr && blockingAppId != 0) {
        void** amVt = *(void***) appMgr;
        void* shutdownP = amVt[kVtAppMgr_ShutdownApp];
        if (is_exec_ptr(shutdownP)) {
            typedef void (LUDASHI_THISCALL *ShutdownAppFn)(void* self, uint32_t appId, bool bForce);
            ((ShutdownAppFn) shutdownP)(appMgr, blockingAppId, true);
            log_line("[ludashi-launcher] BLOCKED: IClientAppManager.ShutdownApp(%u, force) dispatched",
                     blockingAppId);
        } else {
            log_line("[ludashi-launcher] BLOCKED: ShutdownApp slot not executable");
        }
    }
    for (int waited = 0; waited < 15000; waited += 200) {
        if (bGetCallback && freeLastCallback) {
            char cb[64];
            while (bGetCallback(pipe, cb)) { launcher_agent_on_callback(cb); freeLastCallback(pipe); }
        }
        int count = 0;
        query_running_game(user, NULL, &count);
        if (count <= 0) {
            log_line("[ludashi-launcher] BLOCKED: running-game registration cleared after %dms", waited);
            return true;
        }
        Sleep(200);
    }
    log_line("[ludashi-launcher] BLOCKED: running-game registration still set after 15000ms");
    return false;
}

bool clear_other_session(void* user, Steam_BGetCallback_fn bGetCallback,
                                Steam_FreeLastCallback_fn freeLastCallback, int pipe) {
    if (!user) return false;
    void** vt = *(void***) user;
    void* p = vt[kVtUser_BKickOtherPlayingSession];
    if (!is_exec_ptr(p)) {
        log_line("[ludashi-launcher] BLOCKED: BKickOtherPlayingSession slot not executable");
        return false;
    }
    typedef bool (LUDASHI_THISCALL *BKickOtherPlayingSessionFn)(void* self);
    bool rc = ((BKickOtherPlayingSessionFn) p)(user);
    log_line("[ludashi-launcher] BLOCKED: BKickOtherPlayingSession() -> %d", rc ? 1 : 0);
    for (int waited = 0; waited < 15000; waited += 200) {
        if (bGetCallback && freeLastCallback) {
            char cb[64];
            while (bGetCallback(pipe, cb)) { launcher_agent_on_callback(cb); freeLastCallback(pipe); }
        }
        uint32_t blocking = 0;
        if (!query_other_session(user, &blocking)) {
            log_line("[ludashi-launcher] BLOCKED: other session cleared after %dms", waited);
            return true;
        }
        Sleep(200);
    }
    log_line("[ludashi-launcher] BLOCKED: other session still playing after 15000ms");
    return false;
}

static bool run_probe_exe(const char* probeExe, const char* logPath,
                          const char* gameRootDir, uint32_t appId) {
    if (GetFileAttributesA(probeExe) == INVALID_FILE_ATTRIBUTES) {
        log_line("[ludashi-launcher] iface-probe: %s not present", probeExe);
        return false;
    }
    char cmd[2048];
    snprintf(cmd, sizeof(cmd), "\"%s\" \"%s\" %u \"%s\"",
             probeExe, gameRootDir ? gameRootDir : "", (unsigned) appId, logPath);
    STARTUPINFOA si;
    PROCESS_INFORMATION pi;
    memset(&si, 0, sizeof(si));
    si.cb = sizeof(si);
    memset(&pi, 0, sizeof(pi));
    log_line("[ludashi-launcher] iface-probe: launching %s", cmd);
    if (!CreateProcessA(probeExe, cmd, NULL, NULL, FALSE, 0, NULL, NULL, &si, &pi)) {
        log_line("[ludashi-launcher] iface-probe: CreateProcess failed GLE=%lu",
                 (unsigned long) GetLastError());
        return false;
    }
    WaitForSingleObject(pi.hProcess, 25000);
    DWORD rc = 0;
    GetExitCodeProcess(pi.hProcess, &rc);
    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);
    log_line("[ludashi-launcher] iface-probe: %s exited rc=%lu", probeExe, (unsigned long) rc);
    FILE* f = fopen(logPath, "r");
    if (!f) {
        log_line("[ludashi-launcher] iface-probe: no log produced at %s", logPath);
        return true;
    }
    char line[1024];
    while (fgets(line, sizeof(line), f)) {
        size_t n = strlen(line);
        while (n && (line[n - 1] == '\n' || line[n - 1] == '\r')) line[--n] = '\0';
        log_line("%s", line);
    }
    fclose(f);
    return true;
}

bool run_iface_probe(const char* gameRootDir, uint32_t appId) {
    if (GetFileAttributesA("C:\\ludashi-iface-probe.on") == INVALID_FILE_ATTRIBUTES) return false;
    bool ran = run_probe_exe("C:\\Program Files (x86)\\Steam\\ludashi-iface-probe.exe",
                             "C:\\ludashi-iface-probe.log", gameRootDir, appId);
    if (run_probe_exe("C:\\Program Files (x86)\\Steam\\ludashi-iface-probe32.exe",
                      "C:\\ludashi-iface-probe32.log", gameRootDir, appId)) {
        ran = true;
    }
    return ran;
}

void sync_app_ownership(void* engine, int hUser, int pipe, uint32_t appId,
                               Steam_BGetCallback_fn bGetCallback,
                               Steam_FreeLastCallback_fn freeLastCallback) {
    if (!engine || appId == 0) return;
    log_line("[ludashi-launcher] ownership: entry appId=%u hUser=%d pipe=%d", appId, hUser, pipe);

    void** engine_vt = *(void***) engine;
    typedef void* (LUDASHI_THISCALL *GetIClientUserFn)(void* self, int hUser, int hPipe);
    void* getUserP = engine_vt[kVtEngine_GetIClientUser];
    if (!is_exec_ptr(getUserP)) {
        log_line("[ludashi-launcher] ownership: GetIClientUser slot not executable — skipping license wait");
        return;
    }
    {
        char mod[MAX_PATH] = {0};
        HMODULE m = NULL;
        if (GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS
                               | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                               (LPCSTR) getUserP, &m)) {
            GetModuleFileNameA(m, mod, sizeof(mod));
        }
        log_line("[ludashi-launcher] ownership: engine slot %d fn=%p base=%p rva=0x%tx mod=%s",
                 kVtEngine_GetIClientUser, getUserP, (void*) m,
                 (ptrdiff_t) ((char*) getUserP - (char*) m), mod[0] ? mod : "?");
    }
    void* iuser = ((GetIClientUserFn) getUserP)(engine, hUser, pipe);
    log_line("[ludashi-launcher] ownership: IClientUser=%p (BIsSubscribedApp index %d)",
             iuser, kVtUser_BIsSubscribedApp);
    log_iface_vtable("IClientUser", iuser);
    if (!iuser) {
        log_line("[ludashi-launcher] ownership: no IClientUser — skipping license wait");
        return;
    }
    if (!interface_looks_valid(iuser, kVtUser_BIsSubscribedApp)) {
        log_line("[ludashi-launcher] ownership: IClientUser=%p FAILED validation — engine slot %d did "
                 "not return a usable interface for this client build; dumping the engine vtable",
                 iuser, kVtEngine_GetIClientUser);
        dump_engine_vtable(engine, 64);
        return;
    }
    void** user_vt = *(void***) iuser;

    void* subscribedP = user_vt[kVtUser_BIsSubscribedApp];
    if (!is_exec_ptr(subscribedP)) {
        log_line("[ludashi-launcher] ownership: BIsSubscribedApp(appId=%u) initial -> -1 "
                 "(slot-unavailable) — proceeding without the license wait", appId);
        return;
    }
    typedef bool (LUDASHI_THISCALL *BIsSubscribedAppFn)(void* self, uint32_t app);
    BIsSubscribedAppFn isSubscribed = (BIsSubscribedAppFn) subscribedP;

    bool owned = isSubscribed(iuser, appId);
    log_line("[ludashi-launcher] ownership: BIsSubscribedApp(appId=%u) initial -> %d "
             "(0=no 1=yes)", appId, owned ? 1 : 0);

    const int waitMs = env_int("LUDASHI_STEAM_OWNERSHIP_WAIT_MS", kOwnershipWaitMsDefault);
    int waited = 0;
    while (!owned && waited < waitMs) {
        if (bGetCallback && freeLastCallback) {
            char cb[64];
            while (bGetCallback(pipe, cb)) { launcher_agent_on_callback(cb); freeLastCallback(pipe); }
        }
        Sleep(200);
        waited += 200;
        owned = isSubscribed(iuser, appId);
    }
    log_line("[ludashi-launcher] ownership: BIsSubscribedApp(appId=%u)=%d after %dms "
             "(license sync %s)", appId, owned ? 1 : 0, waited,
             owned ? "complete" : "INCOMPLETE — appinfo and the game's own entitlement "
                                  "checks may see stale data");

    void* tokensP = user_vt[kVtUser_BGameConnectTokensAvailable];
    if (is_exec_ptr(tokensP)) {
        typedef bool (LUDASHI_THISCALL *BGameConnectTokensAvailableFn)(void* self);
        bool tokens = ((BGameConnectTokensAvailableFn) tokensP)(iuser);
        log_line("[ludashi-launcher] ownership: BGameConnectTokensAvailable -> %d — %s",
                 tokens ? 1 : 0,
                 tokens ? "the client holds game-connect tokens, so the game can "
                          "authenticate to secure (VAC-enabled) servers"
                        : "NO game-connect tokens: joining a secure server will fail "
                          "auth even though the launch itself is secure");
    } else {
        log_line("[ludashi-launcher] ownership: BGameConnectTokensAvailable slot %d not "
                 "executable — secure-server readiness unknown",
                 kVtUser_BGameConnectTokensAvailable);
    }

    const long ticketSlot =
        env_int("LUDASHI_STEAM_OWNERSHIP_SLOT",
                kVtUser_BUpdateAppOwnershipTicket * (int) sizeof(void*));
    void* lengthP = user_vt[kVtUser_GetAppOwnershipTicketLength];
    void* ticketP = (ticketSlot > 0 && (ticketSlot % (long) sizeof(void*)) == 0)
        ? user_vt[ticketSlot / (long) sizeof(void*)] : NULL;
    typedef uint32_t (LUDASHI_THISCALL *GetTicketLengthFn)(void* self, uint32_t app);
    typedef bool (LUDASHI_THISCALL *UpdateOwnershipTicketFn)(void* self, uint32_t app,
                                                        bool onlyIfStale);

    if (!is_exec_ptr(lengthP)) {
        log_line("[ludashi-launcher] ownership: GetAppOwnershipTicketLength slot 0x%x not "
                 "executable — cannot verify the app ownership ticket",
                 kVtUser_GetAppOwnershipTicketLength);
        return;
    }
    GetTicketLengthFn ticketLength = (GetTicketLengthFn) lengthP;
    uint32_t before = ticketLength(iuser, appId);
    log_line("[ludashi-launcher] ownership: app ownership ticket length before = %u", before);
    if (before != 0) return;

    if (!ticketP || !is_exec_ptr(ticketP)) {
        log_line("[ludashi-launcher] ownership: BUpdateAppOwnershipTicket slot 0x%lx invalid or "
                 "not executable — the game's GetAuthSessionTicket will have no ticket",
                 ticketSlot);
        return;
    }
    bool rc = ((UpdateOwnershipTicketFn) ticketP)(iuser, appId, false);
    log_line("[ludashi-launcher] ownership: BUpdateAppOwnershipTicket[slot 0x%lx](appId=%u) -> %d",
             ticketSlot, appId, rc ? 1 : 0);

    const int ticketWaitMs = env_int("LUDASHI_STEAM_TICKET_WAIT_MS", kTicketWaitMsDefault);
    int ticketWaited = 0;
    uint32_t after = ticketLength(iuser, appId);
    while (after == 0 && ticketWaited < ticketWaitMs) {
        if (bGetCallback && freeLastCallback) {
            char cb[64];
            while (bGetCallback(pipe, cb)) { launcher_agent_on_callback(cb); freeLastCallback(pipe); }
        }
        Sleep(200);
        ticketWaited += 200;
        after = ticketLength(iuser, appId);
    }
    log_line("[ludashi-launcher] ownership: app ownership ticket length after = %u (%dms) — %s",
             after, ticketWaited,
             after ? "ticket acquired; GetAuthSessionTicket can now produce a signed ticket"
                   : "STILL EMPTY — the game's GetAuthSessionTicket will fail and its "
                     "online/version handshake with the publisher will be rejected");
}

void prewarm_encrypted_app_ticket(void* engine, int hUser, int pipe, uint32_t appId,
                                         Steam_BGetCallback_fn bGetCallback,
                                         Steam_FreeLastCallback_fn freeLastCallback) {
    if (!engine || appId == 0) return;
    if (env_int("LUDASHI_STEAM_APPTICKET_PREWARM", 0) == 0) {
        return;
    }

    void** engine_vt = *(void***) engine;
    typedef void* (LUDASHI_THISCALL *GetIClientUserFn)(void* self, int hUser, int hPipe);
    void* getUserP = engine_vt[kVtEngine_GetIClientUser];
    if (!is_exec_ptr(getUserP)) return;
    void* iuser = ((GetIClientUserFn) getUserP)(engine, hUser, pipe);
    if (!iuser || !interface_looks_valid(iuser, kVtUser_BIsSubscribedApp)) {
        log_line("[ludashi-launcher] appticket: no usable IClientUser — skipping prewarm");
        return;
    }

    void** user_vt = *(void***) iuser;
    void* reqP = user_vt[kVtUser_RequestEncryptedAppTicket];
    void* getP = user_vt[kVtUser_GetEncryptedAppTicket];
    if (!is_exec_ptr(reqP) || !is_exec_ptr(getP)) {
        log_line("[ludashi-launcher] appticket: slots %d/%d not executable — cannot prewarm the "
                 "encrypted app ticket the game needs for publisher auth",
                 kVtUser_RequestEncryptedAppTicket, kVtUser_GetEncryptedAppTicket);
        return;
    }

    typedef uint64_t (LUDASHI_THISCALL *RequestEncFn)(void* self, void* data, int cbData);
    typedef bool (LUDASHI_THISCALL *GetEncFn)(void* self, void* ticket, int cbMax, uint32_t* pcb);

    static unsigned char ticket[4096];
    uint32_t cb = 0;
    memset(ticket, 0, sizeof(ticket));
    bool have = ((GetEncFn) getP)(iuser, ticket, (int) sizeof(ticket), &cb);
    if (have && cb) {
        log_line("[ludashi-launcher] appticket: already cached (%u bytes) — the game's "
                 "GetEncryptedAppTicket will return immediately", cb);
        return;
    }

    typedef void* (LUDASHI_THISCALL *GetIClientUtilsFn)(void* self, int hPipe);
    typedef uint32_t (LUDASHI_THISCALL *GetAppIDFn)(void* self);
    typedef void (LUDASHI_THISCALL *SetAppIDForCurrentPipeFn)(void* self, uint32_t app, bool track);
    void* utils = NULL;
    uint32_t priorApp = 0;
    bool contextSet = false;
    void* getUtilsP = engine_vt[kVtEngine_GetIClientUtils];
    if (is_exec_ptr(getUtilsP)) utils = ((GetIClientUtilsFn) getUtilsP)(engine, pipe);
    if (utils) {
        void** utils_vt = *(void***) utils;
        void* getAppP = utils_vt[kVtUtils_GetAppID];
        void* setAppP = utils_vt[kVtUtils_SetAppIDForCurrentPipe];
        if (is_exec_ptr(getAppP)) priorApp = ((GetAppIDFn) getAppP)(utils);
        log_line("[ludashi-launcher] appticket: pipe app context = %u (want %u)", priorApp, appId);
        if (priorApp != appId && is_exec_ptr(setAppP)) {
            ((SetAppIDForCurrentPipeFn) setAppP)(utils, appId, false);
            contextSet = true;
            uint32_t nowApp = is_exec_ptr(getAppP) ? ((GetAppIDFn) getAppP)(utils) : 0;
            log_line("[ludashi-launcher] appticket: SetAppIDForCurrentPipe(%u, track=false) -> "
                     "context now %u (encrypted app tickets are scoped to the pipe's app)",
                     appId, nowApp);
        }
    } else {
        log_line("[ludashi-launcher] appticket: no IClientUtils — cannot scope the pipe to appId %u",
                 appId);
    }

    uint64_t call = ((RequestEncFn) reqP)(iuser, NULL, 0);
    log_line("[ludashi-launcher] appticket: RequestEncryptedAppTicket -> HSteamAPICall=0x%llx",
             (unsigned long long) call);

    const int waitMs = env_int("LUDASHI_STEAM_APPTICKET_WAIT_MS", 5000);
    int waited = 0;
    while (waited < waitMs) {
        if (bGetCallback && freeLastCallback) {
            char cbbuf[64];
            while (bGetCallback(pipe, cbbuf)) freeLastCallback(pipe);
        }
        Sleep(100);
        waited += 100;
        cb = 0;
        memset(ticket, 0, sizeof(ticket));
        have = ((GetEncFn) getP)(iuser, ticket, (int) sizeof(ticket), &cb);
        if (have && cb) break;
    }
    log_line("[ludashi-launcher] appticket: GetEncryptedAppTicket -> rc=%d length=%u (%dms) — %s",
             have ? 1 : 0, cb, waited,
             (have && cb)
                 ? "ticket cached before launch; the game's DNA/publisher init can proceed"
                 : "STILL EMPTY — the game will see an empty encrypted app ticket and skip "
                   "its publisher (Ubisoft/DNA) initialisation entirely");

    if (contextSet && utils) {
        void** utils_vt = *(void***) utils;
        void* setAppP = utils_vt[kVtUtils_SetAppIDForCurrentPipe];
        if (is_exec_ptr(setAppP)) {
            ((SetAppIDForCurrentPipeFn) setAppP)(utils, priorApp, false);
            log_line("[ludashi-launcher] appticket: pipe app context restored to %u", priorApp);
        }
    }
}

static bool offline_licence_cache_present(uint64_t steamId, char* pathOut, size_t pathLen) {
    snprintf(pathOut, pathLen,
             "C:\\Program Files (x86)\\Steam\\userdata\\%u\\config\\licensecache",
             (uint32_t)(steamId & 0xFFFFFFFFu));
    WIN32_FILE_ATTRIBUTE_DATA fad;
    if (!GetFileAttributesExA(pathOut, GetFileExInfoStandard, &fad)) return false;
    return fad.nFileSizeLow != 0 || fad.nFileSizeHigh != 0;
}

static bool offline_parental_settings_present(uint64_t steamId, char* pathOut, size_t pathLen) {
    snprintf(pathOut, pathLen,
             "C:\\Program Files (x86)\\Steam\\userdata\\%u\\config\\localconfig.vdf",
             (uint32_t)(steamId & 0xFFFFFFFFu));
    std::string body;
    if (!read_text_file(pathOut, body)) return false;
    return body.find("ParentalSettings") != std::string::npos
        && body.find("Signature") != std::string::npos;
}

void log_offline_readiness(void* engine, int hUser, int pipe, const char* account,
                                  uint64_t steamId) {
    char cachePath[MAX_PATH];
    bool licences = offline_licence_cache_present(steamId, cachePath, sizeof(cachePath));
    log_line("[ludashi-launcher] offline-readiness: licence cache %s (%s)",
             licences ? "present" : "MISSING", cachePath);
    char parentalPath[MAX_PATH];
    bool parental = offline_parental_settings_present(steamId, parentalPath, sizeof(parentalPath));
    log_line("[ludashi-launcher] offline-readiness: cached parental settings %s (%s) — without the "
             "Valve-signed ParentalSettings\\Settings + ParentalSettings\\Signature pair "
             "LogOnOffline returns EResult 18 no matter what else is cached",
             parental ? "present" : "MISSING", parentalPath);
    std::string installCfg;
    if (read_text_file("C:\\Program Files (x86)\\Steam\\config\\config.vdf", installCfg)
        && installCfg.find("NoSavePersonalInfo") != std::string::npos) {
        log_line("[ludashi-launcher] offline-readiness: config.vdf carries NoSavePersonalInfo — Steam "
                 "refuses to cache the parental settings that LogOnOffline requires, so offline "
                 "sign-in can never work in this prefix");
    }
    if (!engine || !account || !*account) return;
    void** engine_vt = *(void***) engine;
    typedef void* (LUDASHI_THISCALL *GetIClientUserFn)(void* self, int hUser, int hPipe);
    void* getUserP = engine_vt[kVtEngine_GetIClientUser];
    if (!is_exec_ptr(getUserP)) return;
    void* iuser = ((GetIClientUserFn) getUserP)(engine, hUser, pipe);
    if (!iuser || !interface_looks_valid(iuser, kVtUser_BIsSubscribedApp)) return;
    void** iuser_vt = *(void***) iuser;
    int ticketRc = -1;
    void* validP = iuser_vt[kVtUser_ValidateOfflineLogonTicket];
    if (is_exec_ptr(validP)) {
        typedef int (LUDASHI_THISCALL *ValidateOfflineTicketFn)(void* self, const char* account);
        ticketRc = ((ValidateOfflineTicketFn) validP)(iuser, account);
    }
    int canRc = -1;
    void* canP = iuser_vt[kVtUser_CanLogonOffline];
    if (is_exec_ptr(canP)) {
        typedef int (LUDASHI_THISCALL *CanLogonOfflineFn)(void* self);
        canRc = ((CanLogonOfflineFn) canP)(iuser);
    }
    log_line("[ludashi-launcher] offline-readiness: ValidateOfflineLogonTicket=%d CanLogonOffline=%d "
             "%s — this prefix %s survive a later launch with no network",
             ticketRc, canRc, kOfflineEResultLegend,
             (licences && canRc == 1) ? "should" : "will NOT");
}

