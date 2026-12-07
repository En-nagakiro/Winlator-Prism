#include "launcher_internal.h"
#include "clean_shutdown.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

bool parse_launcher_config(int argc, char** argv, LauncherConfig& cfg) {
    cfg.appIdStr = getenv("LUDASHI_STEAM_APPID");
    cfg.user     = getenv("LUDASHI_STEAM_USERNAME");
    cfg.token    = getenv("LUDASHI_STEAM_TOKEN");
    cfg.steamId  = env_u64("LUDASHI_STEAM_STEAMID");
    cfg.appId    = cfg.appIdStr ? (uint32_t) strtoul(cfg.appIdStr, NULL, 10) : 0;

    const char* specSrc = (argc > 1) ? argv[1] : getenv("LUDASHI_STEAM_GAMEEXE_FILE");
    bool specIsFile = false;
    if (specSrc) {
        FILE* spec = fopen(specSrc, "r");
        if (spec) {
            if (fgets(cfg.gameExeBuf, sizeof(cfg.gameExeBuf), spec)) {
                size_t n = strlen(cfg.gameExeBuf);
                while (n && (cfg.gameExeBuf[n - 1] == '\n' || cfg.gameExeBuf[n - 1] == '\r')) {
                    cfg.gameExeBuf[--n] = 0;
                }
                if (is_windows_path(cfg.gameExeBuf)) {
                    specIsFile = true;
                    cfg.gameExe = cfg.gameExeBuf;
                }
            }
            if (specIsFile && fgets(cfg.specAppBuf, sizeof(cfg.specAppBuf), spec)) {
                uint32_t specAppId = (uint32_t) strtoul(cfg.specAppBuf, NULL, 10);
                if (specAppId) cfg.appId = specAppId;
            }
            fclose(spec);
            if (specIsFile) {
                log_line("[ludashi-launcher] spec file %s -> exe=%s appId=%u",
                         specSrc, cfg.gameExe, cfg.appId);
            }
        }
    }
    if (!cfg.gameExe && argc > 1 && !specIsFile) cfg.gameExe = argv[1];

    log_line("[ludashi-launcher] env appId=%u steamId=%llu user=%s exe=%s",
             cfg.appId,
             (unsigned long long) cfg.steamId,
             cfg.user ? cfg.user : "(null)",
             cfg.gameExe ? cfg.gameExe : "(null)");
    if (cfg.token && *cfg.token) {
        log_line("[ludashi-launcher] token supplied");
    } else {
        log_line("[ludashi-launcher] token missing");
    }
    if (!cfg.gameExe || !*cfg.gameExe) {
        log_line("[ludashi-launcher] no game exe from argv[1], spec file or LUDASHI_STEAM_GAMEEXE_FILE");
        return false;
    }

    const char* exeName = strrchr(cfg.gameExe, '\\');
    cfg.exeName = exeName ? exeName + 1 : cfg.gameExe;

    resolve_game_root_dir(cfg.gameExe, cfg.gameRootDir, sizeof(cfg.gameRootDir));
    ludashi_launcher_set_game_exe(cfg.exeName);
    ludashi_launcher_set_game_dir(cfg.gameRootDir);
    {
        char stem[260];
        ludashi_game_exe_stem(cfg.exeName, stem, sizeof(stem));
        log_line("[ludashi-launcher] game identity: exe=\"%s\" stem=\"%s\" root=\"%s\"",
                 cfg.exeName, stem, cfg.gameRootDir[0] ? cfg.gameRootDir : "(none)");
    }

    cfg.netDown = env_int("LUDASHI_STEAM_NET_DOWN", 0) != 0;
    cfg.offlineMode = env_int("LUDASHI_STEAM_OFFLINE", 0) != 0 || cfg.netDown;
    return true;
}

int preload_and_load_steamclient(const LauncherConfig& cfg, SteamClientSession& s) {
    const char* kSteamDir = "C:\\Program Files (x86)\\Steam";
    SetDllDirectoryA(kSteamDir);
    SetCurrentDirectoryA(kSteamDir);
    SetEnvironmentVariableA("SteamPath", kSteamDir);
    SetEnvironmentVariableA("SteamGameId", cfg.appIdStr ? cfg.appIdStr : "0");
    SetEnvironmentVariableA("SteamAppId",  cfg.appIdStr ? cfg.appIdStr : "0");
    SetEnvironmentVariableA("SteamUser",   cfg.user ? cfg.user : "");
    SetEnvironmentVariableA("Steam3Master", "127.0.0.1:27036");
    SetEnvironmentVariableA("SteamClientLaunch", "1");
    SetEnvironmentVariableA("SteamNoOverlayUIDrawing", "1");

    CreateDirectoryA("C:\\Program Files (x86)", NULL);
    CreateDirectoryA(kSteamDir, NULL);

    stage_steam_config(cfg.user, cfg.steamId);
    seed_active_process_registry(GetCurrentProcessId(), (uint32_t)(cfg.steamId & 0xFFFFFFFFu));
    stage_app_manifest(cfg.appId, cfg.gameExe);

#ifdef __i386__
    const char* preloadDlls[] = {
        "tier0_s.dll",
        "vstdlib_s.dll",
        "crashhandler.dll",
        "steamservice.dll",
    };
#else
    const char* preloadDlls[] = {
        "tier0_s64.dll",
        "vstdlib_s64.dll",
        "crashhandler64.dll",
        "steamservice.dll",
    };
#endif
    for (const char* dll : preloadDlls) {
        char path[MAX_PATH];
        snprintf(path, sizeof(path), "%s\\%s", kSteamDir, dll);
        HMODULE dm = LoadLibraryExA(path, NULL, LOAD_WITH_ALTERED_SEARCH_PATH);
        if (dm) {
            log_line("[ludashi-launcher] preload %s: ok (%p)", dll, dm);
        } else {
            log_line("[ludashi-launcher] preload %s: FAIL GLE=%lu", dll, GetLastError());
        }
    }

    log_line("[ludashi-launcher] preloads done; installing unhandled-exception filter");
    LPTOP_LEVEL_EXCEPTION_FILTER prevFilter =
        SetUnhandledExceptionFilter(launcher_unhandled_filter);
    log_line("[ludashi-launcher] UEF installed (prev=%p)", prevFilter);
    dump_loaded_modules("pre-LoadLibrary");

    char steamclientPath[MAX_PATH];
    snprintf(steamclientPath, sizeof(steamclientPath),
             "%s\\%s", kSteamDir, kSteamClientDll);

    struct LoadAttempt { DWORD flags; const char* desc; };
    const LoadAttempt attempts[] = {
        { LOAD_WITH_ALTERED_SEARCH_PATH, "LOAD_WITH_ALTERED_SEARCH_PATH" },
        { LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_DEFAULT_DIRS,
          "DLL_LOAD_DIR|DEFAULT_DIRS" },
        { LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_SYSTEM32,
          "DLL_LOAD_DIR|SYSTEM32" },
        { LOAD_IGNORE_CODE_AUTHZ_LEVEL | LOAD_WITH_ALTERED_SEARCH_PATH,
          "IGNORE_CODE_AUTHZ|ALTERED_SEARCH_PATH" },
    };

    const int kAttempts = (int)(sizeof(attempts) / sizeof(attempts[0]));
    HMODULE lsc = NULL;
    DWORD lastErr = 0;
    for (int i = 0; i < kAttempts && !lsc; i++) {
        lsc = LoadLibraryExA(steamclientPath, NULL, attempts[i].flags);
        if (lsc) {
            log_line("[ludashi-launcher] %s loaded at %p "
                     "(strategy %d/%d: %s)",
                     kSteamClientDll, lsc, i + 1, kAttempts, attempts[i].desc);
            break;
        }
        lastErr = GetLastError();
        log_line("[ludashi-launcher] steamclient64.dll load fail strategy %d/%d (%s) "
                 "GLE=%lu",
                 i + 1, kAttempts, attempts[i].desc, lastErr);
        Sleep(50);
    }
    for (int round = 0; round < 3 && !lsc; round++) {
        log_line("[ludashi-launcher] steamclient64.dll cold-start retry "
                 "round %d/3 after 500ms", round + 1);
        Sleep(500);
        for (int i = 0; i < kAttempts && !lsc; i++) {
            lsc = LoadLibraryExA(steamclientPath, NULL, attempts[i].flags);
            if (!lsc) lastErr = GetLastError();
        }
        if (lsc) {
            log_line("[ludashi-launcher] %s loaded at %p "
                     "(retry round %d)", kSteamClientDll, lsc, round + 1);
        }
    }
    if (!lsc) {
        lsc = LoadLibraryA(steamclientPath);
        if (lsc) {
            log_line("[ludashi-launcher] %s loaded at %p "
                     "(plain LoadLibraryA)", kSteamClientDll, lsc);
        } else {
            lastErr = GetLastError();
        }
    }
    if (!lsc) {
        HMODULE probe = LoadLibraryExA(steamclientPath, NULL,
                                        LOAD_LIBRARY_AS_DATAFILE);
        if (probe) {
            log_line("[ludashi-launcher] diag: DATAFILE load OK — file is "
                     "well-formed; failure is in DllMain/runtime init");
        } else {
            log_line("[ludashi-launcher] diag: DATAFILE load also FAILED, GLE=%lu",
                     GetLastError());
        }
        log_line("[ludashi-launcher] LoadLibrary(%s) FAILED after all strategies, "
                 "last GLE=%lu", steamclientPath, lastErr);
        return 2;
    }

    s.lsc = lsc;
    s.createInterface =
        (CreateInterfaceFn) GetProcAddress(lsc, "CreateInterface");
    s.createGlobalUser =
        (Steam_CreateGlobalUser_fn) GetProcAddress(lsc, "Steam_CreateGlobalUser");
    s.bLoggedOn =
        (Steam_BLoggedOn_fn) GetProcAddress(lsc, "Steam_BLoggedOn");
    s.bGetCallback =
        (Steam_BGetCallback_fn) GetProcAddress(lsc, "Steam_BGetCallback");
    s.freeLastCallback =
        (Steam_FreeLastCallback_fn) GetProcAddress(lsc, "Steam_FreeLastCallback");
    s.breakpadSetAppId =
        (Breakpad_SteamSetAppID_fn) GetProcAddress(lsc, "Breakpad_SteamSetAppID");

    log_line("[ludashi-launcher] exports CreateInterface=%p CreateGlobalUser=%p "
             "BLoggedOn=%p BGetCallback=%p FreeLastCallback=%p Breakpad=%p",
             (void*) s.createInterface, (void*) s.createGlobalUser, (void*) s.bLoggedOn,
             (void*) s.bGetCallback, (void*) s.freeLastCallback, (void*) s.breakpadSetAppId);

    if (!s.createInterface || !s.createGlobalUser) {
        log_line("[ludashi-launcher] required steamclient exports missing");
        return 3;
    }

    if (s.breakpadSetAppId && cfg.appId != 0) {
        s.breakpadSetAppId(cfg.appId);
        log_line("[ludashi-launcher] Breakpad_SteamSetAppID(%u)", cfg.appId);
    }

    int retCode = 0;
    s.engine = s.createInterface("CLIENTENGINE_INTERFACE_VERSION005", &retCode);
    log_line("[ludashi-launcher] CreateInterface(CLIENTENGINE_INTERFACE_VERSION005) -> %p rc=%d",
             s.engine, retCode);
    if (!s.engine) {
        s.engine = s.createInterface("CLIENTENGINE_INTERFACE_VERSION004", &retCode);
        log_line("[ludashi-launcher] CreateInterface(CLIENTENGINE_INTERFACE_VERSION004) -> %p rc=%d",
                 s.engine, retCode);
    }
    if (!s.engine) {
        log_line("[ludashi-launcher] failed to acquire IClientEngine");
        return 4;
    }

    s.pipe = 0;
    s.hUser = s.createGlobalUser(&s.pipe);
    log_line("[ludashi-launcher] Steam_CreateGlobalUser -> pipe=%d user=%d",
             s.pipe, s.hUser);
    if (s.pipe == 0 || s.hUser == 0) {
        log_line("[ludashi-launcher] invalid pipe/user from Steam_CreateGlobalUser");
        return 5;
    }
    return 0;
}

void perform_steam_logon(const LauncherConfig& cfg, SteamClientSession& s) {
    const char* user    = cfg.user;
    const char* token   = cfg.token;
    uint64_t    steamId = cfg.steamId;
    uint32_t    appId   = cfg.appId;
    const bool  netDown     = cfg.netDown;
    const bool  offlineMode = cfg.offlineMode;

    void* offlineUtils = NULL;
    void* offlineUser  = NULL;
    if (offlineMode) {
        log_line("[ludashi-launcher] Steam Offline Mode is on for this shortcut (%s) — signing in "
                 "against the credentials cached in this prefix and skipping every cloud sync "
                 "this session", netDown ? "the device has no network" : "user setting");
        void** engine_vt = *(void***) s.engine;
        typedef void* (LUDASHI_THISCALL *GetIClientUserFn)(void* self, int hUser, int hPipe);
        void* getUserP = engine_vt[kVtEngine_GetIClientUser];
        void* iuser = is_exec_ptr(getUserP)
            ? ((GetIClientUserFn) getUserP)(s.engine, s.hUser, s.pipe) : NULL;
        log_line("[ludashi-launcher] IClientEngine.GetIClientUser -> %p", iuser);
        offlineUser = iuser;
        if (iuser) {
            void** iuser_vt = *(void***) iuser;
            if (user && *user && token && *token
                && is_exec_ptr(iuser_vt[kVtUser_SetLoginToken])) {
                typedef void (LUDASHI_THISCALL *SetLoginTokenFn)(void* self, const char* token,
                                                                 const char* account);
                ((SetLoginTokenFn) iuser_vt[kVtUser_SetLoginToken])(iuser, token, user);
                log_line("[ludashi-launcher] SetLoginToken(account=%s) — account name and token "
                         "seeded for the offline sign-in", user);
            }
            if (user && *user
                && is_exec_ptr(iuser_vt[kVtUser_SetAccountNameForCachedCredentialLogin])) {
                typedef bool (LUDASHI_THISCALL *SetAccountNameFn)(void* self, const char* account,
                                                                  bool requireCached);
                bool nameRc = ((SetAccountNameFn)
                    iuser_vt[kVtUser_SetAccountNameForCachedCredentialLogin])(iuser, user, true);
                log_line("[ludashi-launcher] SetAccountNameForCachedCredentialLogin(%s) -> %d "
                         "(resolves the cached SteamID that LogOnOffline requires)",
                         user, nameRc ? 1 : 0);
            } else {
                log_line("[ludashi-launcher] SetAccountNameForCachedCredentialLogin slot not "
                         "executable — LogOnOffline will very likely report InvalidSteamID");
            }
            if (user && *user && is_exec_ptr(iuser_vt[kVtUser_BHasCachedCreds])) {
                typedef bool (LUDASHI_THISCALL *BHasCachedCredsFn)(void* self, const char* account);
                log_line("[ludashi-launcher] BHasCachedCredentials(%s) -> %d "
                         "(0 means config.vdf/local.vdf carry no ConnectCache entry for this "
                         "account in this prefix)",
                         user, ((BHasCachedCredsFn) iuser_vt[kVtUser_BHasCachedCreds])(
                             iuser, user) ? 1 : 0);
            }
            typedef void* (LUDASHI_THISCALL *GetIClientUtilsFn)(void* self, int hPipe);
            void* getUtilsP = engine_vt[kVtEngine_GetIClientUtils];
            offlineUtils = is_exec_ptr(getUtilsP)
                ? ((GetIClientUtilsFn) getUtilsP)(s.engine, s.pipe) : NULL;
            if (offlineUtils) {
                void** utils_vt = *(void***) offlineUtils;
                void* setOffP = utils_vt[kVtUtils_SetOfflineMode];
                if (is_exec_ptr(setOffP)) {
                    typedef void (LUDASHI_THISCALL *SetOfflineModeFn)(void* self, bool offline);
                    ((SetOfflineModeFn) setOffP)(offlineUtils, true);
                    log_line("[ludashi-launcher] IClientUtils.SetOfflineMode(true)");
                }
            }
            void* validP = iuser_vt[kVtUser_ValidateOfflineLogonTicket];
            if (user && *user && is_exec_ptr(validP)) {
                typedef int (LUDASHI_THISCALL *ValidateOfflineTicketFn)(void* self,
                                                                        const char* account);
                log_line("[ludashi-launcher] ValidateOfflineLogonTicket(%s) -> EResult=%d "
                         "(1=OK — a Valve-signed offline ticket is cached for this account)",
                         user, ((ValidateOfflineTicketFn) validP)(iuser, user));
            }
            void* canP = iuser_vt[kVtUser_CanLogonOffline];
            if (is_exec_ptr(canP)) {
                typedef int (LUDASHI_THISCALL *CanLogonOfflineFn)(void* self);
                log_line("[ludashi-launcher] CanLogonOffline -> EResult=%d %s",
                         ((CanLogonOfflineFn) canP)(iuser), kOfflineEResultLegend);
            }
            void* logonP = iuser_vt[kVtUser_LogOnOffline];
            if (is_exec_ptr(logonP)) {
                typedef int (LUDASHI_THISCALL *LogOnOfflineFn)(void* self, bool bOfflineMode);
                int rc = ((LogOnOfflineFn) logonP)(iuser, true);
                s.offlineLogonOk = (rc == 1);
                log_line("[ludashi-launcher] LogOnOffline(true) -> EResult=%d %s", rc,
                         kOfflineEResultLegend);
            } else {
                log_line("[ludashi-launcher] LogOnOffline slot not executable");
            }
        }
        if (!s.offlineLogonOk) {
            log_line("[ludashi-launcher] offline sign-in unavailable — this prefix has never "
                     "completed an online Steam sign-in, so it carries no licence cache and no "
                     "offline logon ticket (both are minted by Steam's servers). %s",
                     "Falling back to the normal sign-in so the prefix picks them up for "
                     "next time; cloud saves stay off for this session.");
            if (offlineUtils) {
                void** utils_vt = *(void***) offlineUtils;
                void* setOffP = utils_vt[kVtUtils_SetOfflineMode];
                if (is_exec_ptr(setOffP)) {
                    typedef void (LUDASHI_THISCALL *SetOfflineModeFn)(void* self, bool offline);
                    ((SetOfflineModeFn) setOffP)(offlineUtils, false);
                    log_line("[ludashi-launcher] IClientUtils.SetOfflineMode(false) — undone for the "
                             "fallback sign-in");
                }
            }
        }
    }

    const bool wantOnlineLogon = (!offlineMode || !s.offlineLogonOk)
        && user && *user && token && *token && steamId != 0;
    if (wantOnlineLogon && netDown) {
        log_line("[ludashi-launcher] the device reports no validated network and the offline "
                 "sign-in did not take — trying the refresh-token logon anyway on a short "
                 "budget, because Android withholds NET_CAPABILITY_VALIDATED from plenty of "
                 "networks that Steam can still reach");
    }
    if (wantOnlineLogon) {
        void** engine_vt = *(void***) s.engine;
        typedef void* (LUDASHI_THISCALL *GetIClientUserFn)(void* self, int hUser, int hPipe);
        GetIClientUserFn getIClientUser = (GetIClientUserFn)
            engine_vt[kVtEngine_GetIClientUser];
        void* iuser = getIClientUser(s.engine, s.hUser, s.pipe);
        log_line("[ludashi-launcher] IClientEngine.GetIClientUser -> %p", iuser);
        if (iuser) {
            void** iuser_vt = *(void***) iuser;
            if (is_exec_ptr(iuser_vt[kVtUser_BHasCachedCreds])) {
                typedef bool (LUDASHI_THISCALL *HasCachedCredsFn)(void* self, const char*);
                HasCachedCredsFn hasCachedCreds = (HasCachedCredsFn)
                    iuser_vt[kVtUser_BHasCachedCreds];
                bool cached = hasCachedCreds(iuser, user);
                log_line("[ludashi-launcher] BHasCachedCredentials(%s) -> %d", user, cached ? 1 : 0);
            }
            if (is_exec_ptr(iuser_vt[kVtUser_SetLoginToken])) {
                typedef void (LUDASHI_THISCALL *SetLoginTokenFn)(void* self, const char* token,
                                                                 const char* account);
                SetLoginTokenFn setLoginToken = (SetLoginTokenFn)
                    iuser_vt[kVtUser_SetLoginToken];
                setLoginToken(iuser, token, user);
                log_line("[ludashi-launcher] SetLoginToken(tokenLen=%d, account=%s)",
                         (int) strlen(token), user);

                typedef void* (LUDASHI_THISCALL *GetSteamIDFn)(void* self, void* outBuf);
                GetSteamIDFn getSteamID = (GetSteamIDFn)
                    iuser_vt[kVtUser_GetSteamID];
                uint64_t outSid = 0;
                void* sidRet = getSteamID(iuser, &outSid);
                uint64_t logonSid = outSid;
                if (logonSid == 0 && sidRet) logonSid = *(uint64_t*) sidRet;
                if (logonSid == 0) {
                    logonSid = steamId;  // fall back to the env-supplied SteamID
                    log_line("[ludashi-launcher] GetSteamID returned 0 — falling back "
                             "to env steamId=%llu", (unsigned long long) steamId);
                } else {
                    log_line("[ludashi-launcher] GetSteamID -> %llu (env steamId=%llu)",
                             (unsigned long long) logonSid,
                             (unsigned long long) steamId);
                }

                typedef int (LUDASHI_THISCALL *LogOnFn)(void* self, uint64_t steamID);
                LogOnFn logOn = (LogOnFn) iuser_vt[kVtUser_LogOn];
                int logonRc = logOn(iuser, logonSid);
                log_line("[ludashi-launcher] LogOn(%llu) -> EResult=%d "
                         "(1=OK 5=InvalidPassword 15=AccessDenied 16=Timeout 84=RateLimit)",
                         (unsigned long long) logonSid, logonRc);
                if (logonRc == 15) {
                    log_line("[ludashi-launcher] WARNING: LogOn returned AccessDenied "
                             "synchronously — credentials rejected pre-network");
                }
            }
        }
    } else if (!offlineMode || !s.offlineLogonOk) {
        log_line("[ludashi-launcher] no creds — skipping refresh-token logon "
                 "(game may run in offline / no-auth mode)");
    }

    bool sawConnFail = false;
    int  connFailEResult = 0;
    int  polls = 0;
    if (s.bLoggedOn) {
        const bool noLogonDispatched = !s.offlineLogonOk && !wantOnlineLogon;
        int maxPolls;
        if (offlineMode && s.offlineLogonOk) {
            maxPolls = env_int("LUDASHI_STEAM_OFFLINE_LOGON_WAIT_MS", kOfflineLogonWaitMsDefault) / 100;
        } else if (noLogonDispatched) {
            maxPolls = netDown ? 5 : 100;
        } else if (netDown) {
            maxPolls = env_int("LUDASHI_STEAM_NETDOWN_LOGON_WAIT_MS", kNetDownLogonWaitMsDefault) / 100;
        } else {
            maxPolls = 600;
        }
        const int kMaxPolls = maxPolls;
        if (noLogonDispatched) {
            log_line("[ludashi-launcher] no logon was dispatched (no usable cached credentials and no "
                     "refresh token) — polling Steam_BLoggedOn only %dx100ms, in case the client "
                     "signs itself in from cached credentials", kMaxPolls);
        } else if (netDown) {
            log_line("[ludashi-launcher] the device reports no validated network — capping the "
                     "sign-in wait at %dx100ms", kMaxPolls);
        }
        char cbBuf[64] = {0};
        for (; polls < kMaxPolls; ++polls) {
            if (s.bGetCallback && s.freeLastCallback) {
                while (s.bGetCallback(s.pipe, cbBuf)) {
                    int cbId = *(int*)(cbBuf + 4);
                    void* param = *(void**)(cbBuf + 8);
                    if (cbId == 101) {
                        s.sawConnected = true;
                        log_line("[ludashi-launcher] callback 101 SteamServersConnected");
                    } else if (cbId == 102) {
                        sawConnFail = true;
                        int er = param ? *(int*)param : -1;
                        connFailEResult = er;
                        log_line("[ludashi-launcher] callback 102 SteamServerConnectFailure "
                                 "EResult=%d (3=NoConnection 5=InvalidPassword "
                                 "15=AccessDenied 16=Timeout 84=RateLimit)", er);
                    } else if (cbId == 103) {
                        int er = param ? *(int*)param : -1;
                        log_line("[ludashi-launcher] callback 103 SteamServersDisconnected "
                                 "EResult=%d", er);
                    } else {
                        log_line("[ludashi-launcher] callback id=%d drained", cbId);
                    }
                    s.freeLastCallback(s.pipe);
                }
            }
            if (s.bLoggedOn(s.pipe, s.hUser)) {
                s.loggedOn = true;
                log_line("[ludashi-launcher] Steam_BLoggedOn=true after %dx100ms (%s)",
                         polls + 1,
                         (offlineMode && s.offlineLogonOk) ? "offline sign-in" : "online sign-in");
                break;
            }
            if (offlineMode && s.offlineLogonOk && offlineUser) {
                void** offline_vt = *(void***) offlineUser;
                void* stateP = offline_vt[kVtUser_GetLogonState];
                if (is_exec_ptr(stateP)) {
                    typedef int (LUDASHI_THISCALL *GetLogonStateFn)(void* self);
                    int logonState = ((GetLogonStateFn) stateP)(offlineUser);
                    if (logonState == 4) {
                        s.loggedOn = true;
                        log_line("[ludashi-launcher] IClientUser.GetLogonState=4 after %dx100ms "
                                 "(offline sign-in complete)", polls + 1);
                        break;
                    }
                }
            }
            if (sawConnFail && (netDown ||
                                connFailEResult == 5 ||
                                connFailEResult == 15 ||
                                connFailEResult == 84)) {
                log_line("[ludashi-launcher] hard logon failure (EResult=%d) — "
                         "skipping remaining logon wait", connFailEResult);
                break;
            }
            if (polls != 0 && polls % 50 == 0) {
                log_line("[ludashi-launcher] still waiting for the %s sign-in to finish (%ds of %ds)",
                         (offlineMode && s.offlineLogonOk) ? "offline" : "online",
                         polls / 10, kMaxPolls / 10);
            }
            Sleep(100);
        }
    }
    if (!s.loggedOn) {
        log_line("[ludashi-launcher] WARNING: Steam_BLoggedOn not true after %dx100ms "
                 "(sawConnected=%d sawConnFail=%d) — proceeding with game launch "
                 "anyway (game may end up in offline mode)",
                 polls, s.sawConnected ? 1 : 0, sawConnFail ? 1 : 0);
    }

    ludashi_launcher_arm_clean_shutdown(s.lsc, s.pipe, s.hUser, "C:\\ludashi-launcher.log");
    s.cleanShutdownArmed = true;

    s.noSteamNetwork = (offlineMode && s.offlineLogonOk) || (netDown && !s.sawConnected);
    if (s.noSteamNetwork) {
        log_line("[ludashi-launcher] treating this session as having no Steam connection "
                 "(offlineLogonOk=%d netDown=%d sawConnected=%d) — anything that can only come "
                 "from a CM is skipped", s.offlineLogonOk ? 1 : 0, netDown ? 1 : 0,
                 s.sawConnected ? 1 : 0);
    }

    if (offlineMode && s.offlineLogonOk) {
        seed_active_process_registry(GetCurrentProcessId(),
                                     (uint32_t)(steamId & 0xFFFFFFFFu));
        log_line("[ludashi-launcher] re-seeded HKCU ActiveProcess after the offline sign-in "
                 "(CreateGlobalUser zeroes ActiveUser and only an online logon rewrites it)");
    }

    const bool ownershipUsable = s.loggedOn && !(offlineMode && s.offlineLogonOk);
    if (ownershipUsable && s.engine && appId != 0) {
        sync_app_ownership(s.engine, s.hUser, s.pipe, appId, s.bGetCallback, s.freeLastCallback);
        prewarm_encrypted_app_ticket(s.engine, s.hUser, s.pipe, appId, s.bGetCallback,
                                     s.freeLastCallback);
    } else if (offlineMode && s.offlineLogonOk && appId != 0) {
        log_line("[ludashi-launcher] ownership sync skipped — app ownership tickets are minted by "
                 "Steam's servers and are never cached on disk, so offline there is nothing to "
                 "wait for; multiplayer that needs GetAuthSessionTicket will not work offline");
    }

    if (s.loggedOn && !offlineMode && s.engine && user && *user) {
        log_offline_readiness(s.engine, s.hUser, s.pipe, user, steamId);
    }
}

void refresh_appinfo_and_check_readiness(const LauncherConfig& cfg,
                                         const SteamClientSession& s) {
    const uint32_t appId = cfg.appId;
    const char* skipAppInfoEnv = getenv("LUDASHI_STEAM_SKIP_APPINFO");
    const bool skipAppInfo = skipAppInfoEnv && skipAppInfoEnv[0] != '\0';
    if (skipAppInfo) {
        log_line("[ludashi-launcher] LUDASHI_STEAM_SKIP_APPINFO set — not refreshing appinfo "
                 "(LaunchApp will use whatever the client already has)");
    }
    if (s.noSteamNetwork && !skipAppInfo && appId != 0) {
        log_line("[ludashi-launcher] no Steam connection — skipping the appinfo refresh, "
                 "AppInfoUpdateComplete_t is only ever delivered by a CM "
                 "(LaunchApp uses the cached appinfo)");
    }

    if (s.loggedOn && s.engine && appId != 0 && !skipAppInfo && !s.noSteamNetwork) {
        void** engine_vt = *(void***) s.engine;
        typedef void* (LUDASHI_THISCALL *GetIClientAppsFn)(void* self, int hUser, int hPipe);
        GetIClientAppsFn getApps = (GetIClientAppsFn)
            engine_vt[kVtEngine_GetIClientApps];
        void* iApps = getApps(s.engine, s.hUser, s.pipe);
        log_line("[ludashi-launcher] IClientEngine.GetIClientApps -> %p", iApps);
        log_iface_vtable("IClientApps", iApps);
        if (iApps) {
            void** apps_vt = *(void***) iApps;
            void* reqP = apps_vt[kVtApps_RequestAppInfoUpdate];
            if (!is_exec_ptr(reqP)) {
                log_line("[ludashi-launcher] RequestAppInfoUpdate slot not executable — "
                         "skipping appinfo refresh");
            } else {
                typedef bool (LUDASHI_THISCALL *RequestAppInfoUpdateFn)(void* self,
                                                                        uint32_t* appIds, int count);
                RequestAppInfoUpdateFn reqInfo = (RequestAppInfoUpdateFn) reqP;
                uint32_t appIds[1] = { appId };
                bool reqRc = reqInfo(iApps, appIds, 1);
                log_line("[ludashi-launcher] RequestAppInfoUpdate(appId=%u) -> %d",
                         appId, reqRc ? 1 : 0);
                char missMarker[MAX_PATH];
                snprintf(missMarker, sizeof(missMarker),
                         "C:\\ludashi-appinfo-miss-%u.txt", appId);
                const bool missedBefore =
                    GetFileAttributesA(missMarker) != INVALID_FILE_ATTRIBUTES;
                const int appInfoWaitMs =
                    env_int("LUDASHI_STEAM_APPINFO_WAIT_MS",
                            missedBefore ? kAppInfoWaitMsAfterMiss : kAppInfoWaitMsDefault);
                if (missedBefore) {
                    log_line("[ludashi-launcher] appinfo: this app never delivered "
                             "AppInfoUpdateComplete_t before — waiting only %dms "
                             "(LaunchApp retries on MissingConfig anyway)", appInfoWaitMs);
                }
                bool appInfoDone = false;
                int  waited = 0;
                while (!appInfoDone && waited < appInfoWaitMs) {
                    if (s.bGetCallback && s.freeLastCallback) {
                        char cb[64];
                        while (s.bGetCallback(s.pipe, cb)) {
                            if (*(int*)(cb + 4) == 1003) appInfoDone = true;
                            s.freeLastCallback(s.pipe);
                        }
                    }
                    if (appInfoDone) break;
                    Sleep(100);
                    waited += 100;
                }
                log_line("[ludashi-launcher] AppInfoUpdateComplete_t %s after %dms",
                         appInfoDone ? "received" : "NOT received", waited);
                if (appInfoDone) {
                    DeleteFileA(missMarker);
                } else if (!missedBefore) {
                    HANDLE mh = CreateFileA(missMarker, GENERIC_WRITE, 0, NULL,
                                            CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
                    if (mh != INVALID_HANDLE_VALUE) CloseHandle(mh);
                }
            }
        }
    }

    if (s.loggedOn && s.engine && appId != 0) {
        void** engine_vt = *(void***) s.engine;
        typedef void* (LUDASHI_THISCALL *GetIfaceFn)(void* self, int hUser, int hPipe);
        void* appMgr = ((GetIfaceFn) engine_vt[kVtEngine_GetIClientAppManager])
                           (s.engine, s.hUser, s.pipe);
        log_line("[ludashi-launcher] readiness: IClientAppManager=%p", appMgr);
        log_iface_vtable("IClientAppManager", appMgr);

        if (appMgr) {
            void** am_vt = *(void***) appMgr;
            void* stateP = am_vt[kVtAppMgr_GetAppInstallState];
            log_line("[ludashi-launcher] readiness: stateP=%p (index %d)",
                     stateP, kVtAppMgr_GetAppInstallState);
            if (is_exec_ptr(stateP)) {
                log_line("[ludashi-launcher] readiness: calling GetAppInstallState(%u)", appId);
                typedef int (LUDASHI_THISCALL *GetAppInstallStateFn)(void* self, uint32_t app);
                GetAppInstallStateFn getInstallState = (GetAppInstallStateFn) stateP;
                // 2s — stage_app_manifest already wrote StateFlags=4, so this
                // usually returns FullyInstalled at once; loop absorbs a slow re-parse.
                int st = 0;
                for (int i = 0; i < 20; ++i) {
                    st = getInstallState(appMgr, appId);
                    if (st & 4) break;
                    if (s.bGetCallback && s.freeLastCallback) {
                        char cb[64];
                        while (s.bGetCallback(s.pipe, cb)) {
                            launcher_agent_on_callback(cb);
                            s.freeLastCallback(s.pipe);
                        }
                    }
                    Sleep(100);
                }
                log_line("[ludashi-launcher] GetAppInstallState(appId=%u) = 0x%x (%s)",
                         appId, st,
                         (st & 4) ? "FullyInstalled"
                                  : "NOT installed — LaunchApp may no-op");
            }
            void* upToDateP = am_vt[kVtAppMgr_BIsAppUpToDate];
            if (is_exec_ptr(upToDateP)) {
                typedef bool (LUDASHI_THISCALL *BIsAppUpToDateFn)(void* self, uint32_t app);
                bool upToDate = ((BIsAppUpToDateFn) upToDateP)(appMgr, appId);
                log_line("[ludashi-launcher] BIsAppUpToDate(appId=%u) = %d (%s)",
                         appId, upToDate ? 1 : 0,
                         upToDate ? "installed build is current"
                                  : "Steam considers this install OUT OF DATE");
            } else {
                log_line("[ludashi-launcher] BIsAppUpToDate slot not executable — skipping");
            }
        }
    }
}
