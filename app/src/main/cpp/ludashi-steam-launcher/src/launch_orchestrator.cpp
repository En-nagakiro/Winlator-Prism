#include "launcher_internal.h"
#include "clean_shutdown.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

bool run_prelaunch_cloud_sync(const LauncherConfig& cfg, const SteamClientSession& s,
                              std::thread& steamApiScanThread) {
    // Pull cloud saves + set the teardown cloud context now, so the exit upload
    // has a baseline to diff.
    const bool cloudEnvOn = env_int_signed("LUDASHI_STEAM_AGENT_CLOUD", 1) != 0;
    const bool agentCloud = cloudEnvOn && !cfg.offlineMode;
    if (s.loggedOn && s.engine && cfg.appId != 0 && agentCloud) {
        bool syncReady = false;
        while (!syncReady) {
            const int cloudState = ludashi_launcher_cloud_run(
                s.engine, s.hUser, s.pipe, cfg.appId, 0, 120000);
            syncReady = cloudState == 0 || cloudState == 2 || cloudState == 5;
            if (syncReady) break;
            log_line("[ludashi-launcher] waiting for Cloud launch decision (state=%d)", cloudState);
            const int choice = ludashi_launcher_cloud_choice();
            if (choice == 1) continue;
            if (choice == 2) {
                _putenv_s("LUDASHI_STEAM_AGENT_CLOUD", "0");
                log_line("[ludashi-launcher] continuing with local saves; launcher Cloud disabled for this session");
                break;
            }
            if (steamApiScanThread.joinable()) steamApiScanThread.join();
            ludashi_launcher_clean_shutdown_now("launch-failed");
            return false;
        }
        if (syncReady) ludashi_launcher_set_cloud_context(s.engine, s.hUser, s.pipe, cfg.appId);
    } else if (cfg.offlineMode && s.engine && cfg.appId != 0) {
        log_line("[ludashi-launcher] cloud: launch download skipped — Steam Offline Mode keeps local "
                 "saves off the cloud until the shortcut goes back online");
    } else if (!cloudEnvOn && s.engine && cfg.appId != 0) {
        log_line("[ludashi-launcher] cloud: launch download skipped — cloud saves are turned off "
                 "for this shortcut");
    } else if (s.loggedOn && s.engine && cfg.appId != 0) {
        log_line("[ludashi-launcher] cloud: agent-side sync disabled "
                 "(RemoteStorage vtable slots unvalidated on this steamclient build); "
                 "the app handles Steam Cloud");
    }

    if (steamApiScanThread.joinable()) {
        DWORD joinT0 = GetTickCount();
        steamApiScanThread.join();
        log_line("[ludashi-launcher] steam_api: background scan joined (blocked %lums)",
                 (unsigned long)(GetTickCount() - joinT0));
    }
    return true;
}

void dispatch_game_launch(const LauncherConfig& cfg, const SteamClientSession& s,
                          bool& launchedViaApp, bool& launchedViaFallback,
                          const char*& launchFailureReason) {
    const uint32_t appId = cfg.appId;
    const char* exeName  = cfg.exeName;
    const char* gameExe  = cfg.gameExe;

    launchedViaApp = false;
    launchedViaFallback = false;
    bool blockedAbort = false;
    bool probeOnly = false;
    launchFailureReason = "LaunchApp path unavailable";

    // User override: skip LaunchApp (it would spawn the app's configured entry, not the chosen exe)
    // and CreateProcess the selected exe directly; the Steam session is already up.
    const char* directExeEnv = getenv("LUDASHI_STEAM_DIRECT_EXE");
    const bool directExe = directExeEnv && directExeEnv[0] != '\0';

    if (directExe) {
        log_line("[ludashi-launcher] LUDASHI_STEAM_DIRECT_EXE set — user-selected exe \"%s\"; "
                 "skipping Steam LaunchApp, launching directly via CreateProcess",
                 exeName);
        launchFailureReason = "direct-exe mode (LaunchApp skipped by override)";
    } else if (s.engine && appId != 0) {
        void** engine_vt = *(void***) s.engine;
        typedef void* (LUDASHI_THISCALL *GetIClientAppManagerFn)(void* self, int hUser, int hPipe);
        GetIClientAppManagerFn getAppMgr = (GetIClientAppManagerFn)
            engine_vt[kVtEngine_GetIClientAppManager];
        void* appMgr = getAppMgr(s.engine, s.hUser, s.pipe);
        log_line("[ludashi-launcher] IClientEngine.GetIClientAppManager -> %p", appMgr);
        if (appMgr) {
            void** appMgr_vt = *(void***) appMgr;
#ifdef __i386__
            typedef uint64_t (LUDASHI_THISCALL *LaunchAppFn)(void* self, uint64_t gameId,
                                                             uint32_t uLaunchOption,
                                                             uint32_t eLaunchSource,
                                                             const char* pszUserArgs);
#else
            typedef uint64_t (LUDASHI_THISCALL *LaunchAppFn)(void* self, void* pGameId,
                                                             uint32_t uLaunchOption,
                                                             uint32_t eLaunchSource,
                                                             const char* pszUserArgs);
#endif
            LaunchAppFn launchApp = (LaunchAppFn)
                appMgr_vt[kVtAppMgr_LaunchApp];
            uint64_t gameId = (uint64_t)(appId & 0xFFFFFFu);

            typedef void* (LUDASHI_THISCALL *GetIfaceFn2)(void* self, int hUser, int hPipe);
            void* retryApps = ((GetIfaceFn2) engine_vt[kVtEngine_GetIClientApps])
                                  (s.engine, s.hUser, s.pipe);
            void* requestAppInfoP = retryApps
                ? (*(void***) retryApps)[kVtApps_RequestAppInfoUpdate] : NULL;

            const int kMaxLaunchAttempts = 5;
            const int kSecureAppearSeconds = 120;
            const int kEAppUpdateErrorLaunchOptionMissing = 22;
            int launchOptions[8];
            int launchOptionCount = 0;
            probeOnly = run_iface_probe(cfg.gameRootDir, appId);
            if (probeOnly) {
                log_line("[ludashi-launcher] iface-probe ran and is now registered with Steam as "
                         "appId %u, so LaunchApp would be refused with \"Application running\" — "
                         "skipping the launch entirely. Delete C:\\ludashi-iface-probe.on for a normal "
                         "launch.", appId);
                launchFailureReason = "iface-probe mode (probe holds the app registration)";
            }

            void* blockUser = ((GetIfaceFn2) engine_vt[kVtEngine_GetIClientUser])
                                  (s.engine, s.hUser, s.pipe);
            {
                uint32_t blockingPid = 0;
                int runningCount = 0;
                uint32_t blockingAppId =
                    query_running_game(blockUser, &blockingPid, &runningCount);
                uint32_t otherAppId = 0;
                if (runningCount > 0) {
                    write_blocked_request("running", blockingAppId, appId, blockingPid);
                    if (wait_blocked_answer(kBlockedAnswerWaitMs, s.bGetCallback,
                                            s.freeLastCallback, s.pipe)) {
                        if (!clear_running_game(s.engine, blockUser, appMgr, blockingAppId,
                                                s.bGetCallback, s.freeLastCallback, s.pipe)) {
                            launchFailureReason =
                                "Steam kept the previous game registered";
                        }
                    } else {
                        launchFailureReason = "user declined to stop the running game";
                        blockedAbort = true;
                    }
                } else if (query_other_session(blockUser, &otherAppId)) {
                    write_blocked_request("othersession", otherAppId, appId, 0);
                    if (wait_blocked_answer(kBlockedAnswerWaitMs, s.bGetCallback,
                                            s.freeLastCallback, s.pipe)) {
                        if (!clear_other_session(blockUser, s.bGetCallback,
                                                 s.freeLastCallback, s.pipe)) {
                            launchFailureReason = "the other Steam session kept playing";
                        }
                    } else {
                        launchFailureReason = "user declined to stop the other Steam session";
                        blockedAbort = true;
                    }
                }
            }

            const int preferredOption = env_int_signed("LUDASHI_STEAM_LAUNCH_OPTION", 0);
            launchOptions[launchOptionCount++] = preferredOption < 0 ? 0 : preferredOption;
            for (int cand = 0; cand <= 6 && launchOptionCount < 8; ++cand) {
                bool dup = false;
                for (int k = 0; k < launchOptionCount; ++k) {
                    if (launchOptions[k] == cand) { dup = true; break; }
                }
                if (!dup) launchOptions[launchOptionCount++] = cand;
            }
            int launchOptionIndex = 0;
            log_line("[ludashi-launcher] LaunchApp: preferred launch option %d (from %s)",
                     launchOptions[0],
                     getenv("LUDASHI_STEAM_LAUNCH_OPTION") ? "LUDASHI_STEAM_LAUNCH_OPTION" : "default");
            const int kErrorAppearSeconds = 30;
            for (int attempt = 1;
                 attempt <= kMaxLaunchAttempts && !launchedViaApp && !blockedAbort
                     && !probeOnly;
                 ++attempt) {
                const int launchOption = launchOptions[launchOptionIndex];
                const char* userArgsEnv = getenv("LUDASHI_STEAM_USER_ARGS");
                const char* userArgs = (userArgsEnv && *userArgsEnv) ? userArgsEnv : "";
#ifdef __i386__
                uint64_t apiCall = launchApp(appMgr, gameId, (uint32_t) launchOption, 300, userArgs);
#else
                uint64_t apiCall = launchApp(appMgr, &gameId, (uint32_t) launchOption, 300, userArgs);
#endif
                log_line("[ludashi-launcher] IClientAppManager.LaunchApp(appId=%u launchOption=%d "
                         "userArgs=\"%s\") attempt=%d/%d -> HSteamAPICall=0x%llx",
                         appId, launchOption, userArgs,
                         attempt, kMaxLaunchAttempts,
                         (unsigned long long) apiCall);

                int eAppError = -1;  // -1 = not polled / unknown
                if (apiCall != 0) {
                    typedef void* (LUDASHI_THISCALL *GetIClientUtilsFn)(void* self, int hPipe);
                    GetIClientUtilsFn getUtils = (GetIClientUtilsFn)
                        engine_vt[kVtEngine_GetIClientUtils];
                    void* utils = getUtils(s.engine, s.pipe);
                    log_line("[ludashi-launcher] IClientEngine.GetIClientUtils -> %p", utils);
                    if (utils) {
                        void** utils_vt = *(void***) utils;
                        void* isCompletedP = utils_vt[kVtUtils_IsAPICallCompleted];
                        void* getResultP   = utils_vt[kVtUtils_GetAPICallResult];
                        void* getReasonP   = utils_vt[kVtUtils_GetAPICallFailureReason];
                        log_line("[ludashi-launcher] utils vt IsAPICallCompleted=%p "
                                 "GetAPICallFailureReason=%p GetAPICallResult=%p",
                                 isCompletedP, getReasonP, getResultP);
                        if (is_exec_ptr(isCompletedP) && is_exec_ptr(getResultP)) {
                            typedef bool (LUDASHI_THISCALL *IsAPICallCompletedFn)(void* self,
                                                                                  uint64_t apiCall, bool* pbFailed);
                            typedef int  (LUDASHI_THISCALL *GetFailureReasonFn)(void* self,
                                                                                uint64_t apiCall);
                            typedef bool (LUDASHI_THISCALL *GetAPICallResultFn)(void* self,
                                                                                uint64_t apiCall, void* pCb,
                                                                                int cubCb, int iCbExpected,
                                                                                bool* pbFailed);
                            IsAPICallCompletedFn isCompleted = (IsAPICallCompletedFn) isCompletedP;
                            GetFailureReasonFn   getReason   = (GetFailureReasonFn) getReasonP;
                            GetAPICallResultFn   getResult   = (GetAPICallResultFn) getResultP;

                            const int kPollMaxMs = 10000;
                            int  waited = 0;
                            bool failed = false;
                            bool completed = false;
                            while (waited < kPollMaxMs) {
                                failed = false;
                                completed = isCompleted(utils, apiCall, &failed);
                                if (completed) break;
                                if (s.bGetCallback && s.freeLastCallback) {
                                    char cb[64];
                                    while (s.bGetCallback(s.pipe, cb)) {
                                        launcher_agent_on_callback(cb);
                                        s.freeLastCallback(s.pipe);
                                    }
                                }
                                Sleep(100);
                                waited += 100;
                            }
                            if (!completed) {
                                log_line("[ludashi-launcher] LaunchApp poll: TIMED OUT "
                                         "after %dms — job still pending", waited);
                            } else if (failed) {
                                int reason = is_exec_ptr(getReasonP) ? getReason(utils, apiCall) : -99;
                                log_line("[ludashi-launcher] LaunchApp poll: API CALL FAILED "
                                         "after %dms, reason=%d "
                                         "(-1=NoFailure 0=SteamGone 1=NetworkFailure "
                                         "2=InvalidHandle 3=MismatchedCallback)",
                                         waited, reason);
                            } else {
                                unsigned char buf[kLaunchAppResultSize];
                                memset(buf, 0, sizeof(buf));
                                bool resFailed = false;
                                bool got = getResult(utils, apiCall, buf,
                                                     kLaunchAppResultSize,
                                                     kLaunchAppResultCallbackId,
                                                     &resFailed);
                                eAppError = *(int*)(buf + kLaunchResultErrorOffset);
                                log_line("[ludashi-launcher] LaunchApp poll: COMPLETED in %dms "
                                         "got=%d resFailed=%d EAppUpdateError=%d (%s)",
                                         waited, got ? 1 : 0, resFailed ? 1 : 0, eAppError,
                                         eapp_update_error_name(eAppError));
                                char hex[3 * 32 + 1];
                                int hp = 0;
                                for (int i = 0; i < 32; ++i) {
                                    hp += snprintf(hex + hp, sizeof(hex) - hp, "%02x ", buf[i]);
                                }
                                log_line("[ludashi-launcher] LaunchApp result hex+0..32: %s", hex);
                            }
                        } else {
                            log_line("[ludashi-launcher] LaunchApp poll: IClientUtils vtable "
                                     "slots not executable — skipping poll");
                        }
                    }
                }

                if (apiCall == 0) {
                    if (attempt < kMaxLaunchAttempts) {
                        log_line("[ludashi-launcher] LaunchApp attempt %d/%d: \"%s\" never "
                                 "appeared — null call handle, retrying LaunchApp",
                                 attempt, kMaxLaunchAttempts, exeName);
                        Sleep(500);
                    } else {
                        log_line("[ludashi-launcher] LaunchApp returned a null call handle "
                                 "after %d attempts — waiting %ds in case the request "
                                 "still landed", kMaxLaunchAttempts, kErrorAppearSeconds);
                        launchFailureReason = "LaunchApp returned a null call handle";
                        launchedViaApp = wait_for_game_process(
                            exeName, kErrorAppearSeconds, "null-handle grace",
                            s.bGetCallback, s.freeLastCallback, s.pipe, blockUser);
                    }
                    continue;
                }

                if (eAppError == 9 /* MissingConfig */) {
                    // appinfo not landed — re-prime, settle, retry fast (nothing launched).
                    // "never appeared … retrying" wording disarms the Android watchdog.
                    const bool cmLandedLate = !s.offlineLogonOk && s.bLoggedOn
                        && s.bLoggedOn(s.pipe, s.hUser);
                    if (s.noSteamNetwork && !cmLandedLate) {
                        log_line("[ludashi-launcher] LaunchApp: \"%s\" never appeared — MissingConfig, and "
                                 "appinfo cannot be refreshed with no Steam connection; starting the "
                                 "game directly instead of retrying", exeName);
                        launchFailureReason = "appinfo unavailable offline";
                        break;
                    }
                    if (s.noSteamNetwork && cmLandedLate) {
                        log_line("[ludashi-launcher] LaunchApp: MissingConfig, and the sign-in landed after "
                                 "the poll budget expired — the client does have a Steam connection "
                                 "after all, so refreshing appinfo and retrying");
                    }
                    if (retryApps && is_exec_ptr(requestAppInfoP)) {
                        typedef bool (LUDASHI_THISCALL *RequestAppInfoUpdateFn)(void* self,
                                                                                uint32_t* appIds, int count);
                        uint32_t retryIds[1] = { appId };
                        bool retryRc = ((RequestAppInfoUpdateFn) requestAppInfoP)
                                           (retryApps, retryIds, 1);
                        log_line("[ludashi-launcher] MissingConfig: RequestAppInfoUpdate(appId=%u) -> %d",
                                 appId, retryRc ? 1 : 0);
                    }
                    log_line("[ludashi-launcher] LaunchApp attempt %d/%d: \"%s\" never "
                             "appeared — MissingConfig (appinfo not ready); refreshed "
                             "appinfo, retrying LaunchApp", attempt,
                             kMaxLaunchAttempts, exeName);
                    for (int w = 0; w < 30; ++w) {  // ~3s of callback pumping
                        if (s.bGetCallback && s.freeLastCallback) {
                            char cb[64];
                            while (s.bGetCallback(s.pipe, cb)) {
                                launcher_agent_on_callback(cb);
                                s.freeLastCallback(s.pipe);
                            }
                        }
                        Sleep(100);
                    }
                } else if (eAppError == kEAppUpdateErrorLaunchOptionMissing
                           && launchOptionIndex + 1 < launchOptionCount) {
                    launchOptionIndex++;
                    log_line("[ludashi-launcher] LaunchApp attempt %d/%d: \"%s\" never appeared — "
                             "Steam has no entry for launch option %d; retrying LaunchApp with "
                             "launch option %d", attempt, kMaxLaunchAttempts, exeName,
                             launchOptions[launchOptionIndex - 1], launchOptions[launchOptionIndex]);
                    Sleep(300);
                } else if (eAppError == kEAppUpdateErrorApplicationRunning
                           || eAppError == kEAppUpdateErrorOtherSessionPlaying) {
                    const bool other = (eAppError == kEAppUpdateErrorOtherSessionPlaying);
                    uint32_t blockingPid = 0;
                    int runningCount = 0;
                    uint32_t blockingAppId = 0;
                    if (other) {
                        query_other_session(blockUser, &blockingAppId);
                    } else {
                        blockingAppId = query_running_game(blockUser, &blockingPid, &runningCount);
                    }
                    log_line("[ludashi-launcher] LaunchApp attempt %d/%d: \"%s\" refused with "
                             "EAppUpdateError=%d (%s) — blocking appId=%u; asking the user",
                             attempt, kMaxLaunchAttempts, exeName, eAppError,
                             other ? "Other session playing" : "Application running",
                             blockingAppId);
                    write_blocked_request(other ? "othersession" : "running",
                                          blockingAppId, appId, blockingPid);
                    if (!wait_blocked_answer(kBlockedAnswerWaitMs, s.bGetCallback,
                                             s.freeLastCallback, s.pipe)) {
                        launchFailureReason = other
                            ? "user declined to stop the other Steam session"
                            : "user declined to stop the running game";
                        blockedAbort = true;
                        break;
                    }
                    const bool cleared = other
                        ? clear_other_session(blockUser, s.bGetCallback, s.freeLastCallback, s.pipe)
                        : clear_running_game(s.engine, blockUser, appMgr, blockingAppId,
                                             s.bGetCallback, s.freeLastCallback, s.pipe);
                    if (!cleared) {
                        launchFailureReason = other
                            ? "the other Steam session kept playing"
                            : "Steam kept the previous game registered";
                        blockedAbort = true;
                        break;
                    }
                    log_line("[ludashi-launcher] BLOCKED: cleared — retrying LaunchApp");
                    continue;
                } else if (eAppError > 0) {
                    log_line("[ludashi-launcher] LaunchApp attempt %d/%d: \"%s\" reported "
                             "EAppUpdateError=%d (%s); not retryable in-process — waiting "
                             "%ds to see whether Steam started it anyway",
                             attempt, kMaxLaunchAttempts, exeName, eAppError,
                             eapp_update_error_name(eAppError), kErrorAppearSeconds);
                    launchFailureReason = "LaunchApp returned a non-NoError EAppUpdateError";
                    launchedViaApp = wait_for_game_process(
                        exeName, kErrorAppearSeconds, "post-error grace",
                        s.bGetCallback, s.freeLastCallback, s.pipe, blockUser);
                    break;
                } else {
                    log_line("[ludashi-launcher] LaunchApp dispatched (attempt %d/%d, "
                             "EAppUpdateError=%d); waiting up to %ds for \"%s\" to "
                             "appear (committed — no re-dispatch)",
                             attempt, kMaxLaunchAttempts, eAppError,
                             kSecureAppearSeconds, exeName);
                    launchedViaApp = wait_for_game_process(
                        exeName, kSecureAppearSeconds, "secure launch",
                        s.bGetCallback, s.freeLastCallback, s.pipe, blockUser);
                    if (!launchedViaApp) {
                        log_line("[ludashi-launcher] LaunchApp attempt %d/%d: \"%s\" "
                                 "accepted (EAppUpdateError=%d) but never became a live "
                                 "process — not re-dispatching (would cancel the pending "
                                 "launch) — falling back", attempt, kMaxLaunchAttempts,
                                 exeName, eAppError);
                        launchFailureReason =
                            "LaunchApp accepted but the game never spawned";
                        break;
                    }
                }
            }
        } else {
            launchFailureReason = "IClientAppManager was null";
        }
    } else {
        launchFailureReason = s.engine ? "appId was 0" : "IClientEngine was null";
    }

    if (!launchedViaApp && !directExe && ludashi_launcher_count_game_processes() > 0) {
        launchedViaApp = true;
        log_line("[ludashi-launcher] \"%s\" appeared after the wait window — Steam owns "
                 "this launch; skipping the insecure CreateProcess fallback", exeName);
    }

    if (blockedAbort && !launchedViaApp) {
        log_line("[ludashi-launcher] BLOCKED: not starting \"%s\" insecurely — Steam still has a "
                 "game registered and the launch was not unblocked (%s)",
                 exeName, launchFailureReason);
    }

    // LaunchApp didn't bring the game up — start it directly; the
    // "dispatched/never appeared/falling back" log markers disarm
    // LudashiLauncherStatusTailer's post-dispatch watchdog.
    if (!launchedViaApp && !blockedAbort && !probeOnly) {
        if (directExe) {
            log_line("[ludashi-launcher] direct-exe mode: launching user-selected \"%s\" via "
                     "CreateProcess (Steam LaunchApp skipped)", exeName);
        } else {
            log_line("[ludashi-launcher] LaunchApp dispatched but \"%s\" never appeared "
                     "— falling back to CreateProcess (%s)",
                     exeName, launchFailureReason);
        }
        launchedViaFallback = create_process_game(gameExe, exeName);
    }
}

int watch_game_and_shutdown(const LauncherConfig& cfg, const SteamClientSession& s,
                            bool launchedViaApp) {
    const char* path = launchedViaApp ? "LaunchApp path"
                                      : "CreateProcess fallback";
    log_line("[ludashi-launcher] watching \"%s\" for exit (%s)", cfg.exeName, path);

    ludashi_launcher_ready_for_shutdown();
    bool friendsStarted = false;
    int socialTicks = 0;
    log_active_process_registry("post-launch");
    for (int i = 0; i < 20; ++i) {
        if (ludashi_launcher_shutdown_started()) {
            ludashi_launcher_wait_clean_shutdown(90000);
            return 0;
        }
        if (s.bGetCallback && s.freeLastCallback) {
            char cb[64];
            while (s.bGetCallback(s.pipe, cb)) {
                launcher_social_callback(cb, cfg.appId);
                s.freeLastCallback(s.pipe);
            }
        }
        Sleep(500);
    }
    log_game_process_modules(ludashi_launcher_first_game_pid());
    // Declare exit after 2 consecutive absent polls (~2s) — tolerates a brief gap.
    int absent = 0;
    while (absent < 2) {
        Sleep(1000);
        if (ludashi_launcher_shutdown_started()) {
            ludashi_launcher_wait_clean_shutdown(90000);
            return 0;
        }
        if (!friendsStarted && ++socialTicks >= 5) {
            friendsStarted = true;
            launcher_friends_init(s.createInterface, s.hUser, s.pipe, "Ludashi game");
        }
        launcher_friends_tick();
        if (s.bGetCallback && s.freeLastCallback) {
            char cb[64];
            while (s.bGetCallback(s.pipe, cb)) {
                launcher_social_callback(cb, cfg.appId);
                s.freeLastCallback(s.pipe);
            }
        }
        absent = (ludashi_launcher_count_game_processes() != 0) ? 0 : absent + 1;
    }
    log_line("[ludashi-launcher] game \"%s\" exited (%s)", cfg.exeName, path);
    if (s.cleanShutdownArmed) {
        ludashi_launcher_clean_shutdown_now("game-exit");
        // Block until teardown finishes so returning from main() doesn't kill
        // the process mid-reap (cutting the logoff flush → AlreadyRunning).
        ludashi_launcher_wait_clean_shutdown(90000);
    }
    log_line("[ludashi-launcher] Steam Launcher shutdown");
    return 0;
}
