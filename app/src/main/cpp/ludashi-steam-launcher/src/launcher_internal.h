#pragma once

#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>

#include <stddef.h>
#include <stdint.h>
#include <string>
#include <thread>
#include <vector>

#ifndef LOAD_LIBRARY_SEARCH_SYSTEM32
#define LOAD_LIBRARY_SEARCH_SYSTEM32 0x00000800
#endif
#ifndef LOAD_LIBRARY_SEARCH_DEFAULT_DIRS
#define LOAD_LIBRARY_SEARCH_DEFAULT_DIRS 0x00001000
#endif
#ifndef LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR
#define LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR 0x00000100
#endif
#ifndef LOAD_IGNORE_CODE_AUTHZ_LEVEL
#define LOAD_IGNORE_CODE_AUTHZ_LEVEL 0x00000010
#endif

#ifdef __i386__
#define LUDASHI_THISCALL __thiscall
#define LUDASHI_AGENT_ARCH "x86"
static const char* const kSteamClientDll = "steamclient.dll";
#else
#define LUDASHI_THISCALL
#define LUDASHI_AGENT_ARCH "x86_64"
static const char* const kSteamClientDll = "steamclient64.dll";
#endif

// Steam IClientEngine / IClientUser / IClientAppManager / IClientApps / IClientUtils vtable slots.
static const int kVtEngine_GetIClientUser   = 8;  // IClientEngine slot 8
static const int kVtUser_LogOn              = 1;  // slot  1: EResult LogOn(uint64 steamID)
static const int kVtUser_BLoggedOn          = 4;  // slot  4: bool BLoggedOn()
static const int kVtUser_GetSteamID         = 10; // slot 10: CSteamID& GetSteamID(CSteamID& out)
static const int kVtUser_BHasCachedCreds    = 49; // slot 49: bool BHasCachedCredentials(const char*)
static const int kVtUser_SetLoginToken      = 56; // slot 56: EResult SetLoginToken(const char* token, const char* account)
static const int kVtUser_BIsSubscribedApp   = 181; // bool BIsSubscribedApp(AppId_t)
static const int kVtUser_BGameConnectTokensAvailable = 130;
static const int kVtUser_BUpdateAppOwnershipTicket   = 69;  // bool(AppId_t, bool bOnlyIfStale, bool bIsDepot)
static const int kVtUser_GetAppOwnershipTicketLength = 103; // uint32(AppId_t)

static const char* const kOfflineEResultLegend =
    "(1=OK 2=Fail 3=NoConnection 15=AccessDenied/parental-signature "
    "18=AccountNotFound/no-cached-settings 19=InvalidSteamID/no-licence-cache "
    "55=RemoteCallFailed)";
static const int kOfflineLogonWaitMsDefault = 15000;
static const int kNetDownLogonWaitMsDefault = 15000;

static const int kOwnershipWaitMsDefault = 20000;
static const int kTicketWaitMsDefault    = 15000;
static const int kAppInfoWaitMsDefault   = 8000;
static const int kAppInfoWaitMsAfterMiss = 400;

static const int kVtUser_NumGamesRunning          = 131;
static const int kVtUser_GetRunningGameID         = 132;
static const int kVtUser_GetRunningGamePID        = 133;
static const int kVtUtils_SetAppIDForCurrentPipe  = 18;
static const int kVtUtils_GetAppID                = 19;
static const int kVtUser_RequestEncryptedAppTicket = 120;
static const int kVtUser_GetEncryptedAppTicket     = 121;
static const int kVtUser_CanLogonOffline           = 214;
static const int kVtUser_LogOnOffline              = 215;
static const int kVtUser_ValidateOfflineLogonTicket = 216;
static const int kVtUser_SetAccountNameForCachedCredentialLogin = 50;
static const int kVtUser_GetLogonState             = 5;
static const int kVtUtils_SetOfflineMode           = 16;
static const int kVtUser_BIsOtherSessionPlaying    = 220;
static const int kVtUser_BKickOtherPlayingSession  = 221;

static const int kEAppUpdateErrorApplicationRunning  = 16;
static const int kEAppUpdateErrorOtherSessionPlaying = 35;
static const int kBlockedAnswerWaitMs = 120000;

static const int kVtEngine_GetIClientAppManager = 43; // IClientEngine slot 43
static const int kVtAppMgr_LaunchApp            = 2;  // IClientAppManager slot 2
static const int kVtAppMgr_ShutdownApp          = 3;
static const int kVtAppMgr_BIsAppUpToDate       = 21;
static const int kVtAppMgr_GetAppInstallState   = 4;  // int GetAppInstallState(AppId_t)

static const int kVtEngine_GetIClientApps     = 17; // slot 17: IClientApps*(hUser, hPipe)
static const int kVtApps_RequestAppInfoUpdate = 7;  // slot 7:  bool(AppId_t* ids, int n)

static const int kVtEngine_GetIClientUtils        = 14; // slot 14: IClientUtils*(HSteamPipe)
static const int kVtUtils_IsAPICallCompleted      = 22; // slot 22: bool(apiCall, *pbFailed)
static const int kVtUtils_GetAPICallFailureReason = 23; // slot 23: int(apiCall) ESteamAPICallFailure
static const int kVtUtils_GetAPICallResult        = 24; // slot 24: bool(apiCall, pCb, cubCb, iCbExpected, *pbFailed)

static const int kLaunchAppResultCallbackId = 0x13610B;
static const int kLaunchAppResultSize       = 0x20C;
static const int kLaunchResultErrorOffset   = 0x8; // int32 EAppUpdateError

typedef void* (*CreateInterfaceFn)(const char* version, int* returnCode);
typedef int   (*Steam_CreateGlobalUser_fn)(int* pipe_out);
typedef bool  (*Steam_BLoggedOn_fn)(int pipe, int user);
typedef bool  (*Steam_BGetCallback_fn)(int pipe, void* cb);
typedef void  (*Steam_FreeLastCallback_fn)(int pipe);
typedef void  (*Breakpad_SteamSetAppID_fn)(unsigned app_id);

struct LauncherConfig {
    const char* appIdStr = nullptr;
    const char* user     = nullptr;
    const char* token    = nullptr;
    uint64_t    steamId  = 0;
    uint32_t    appId    = 0;
    const char* gameExe  = nullptr;
    const char* exeName  = nullptr;
    char        gameExeBuf[1024] = {0};
    char        specAppBuf[64]   = {0};
    char        gameRootDir[MAX_PATH] = {0};
    bool        netDown     = false;
    bool        offlineMode = false;
};

struct SteamClientSession {
    HMODULE                   lsc              = nullptr;
    CreateInterfaceFn         createInterface  = nullptr;
    Steam_CreateGlobalUser_fn createGlobalUser = nullptr;
    Steam_BLoggedOn_fn        bLoggedOn        = nullptr;
    Steam_BGetCallback_fn     bGetCallback     = nullptr;
    Steam_FreeLastCallback_fn freeLastCallback = nullptr;
    Breakpad_SteamSetAppID_fn breakpadSetAppId = nullptr;
    void*                     engine           = nullptr;
    int                       pipe             = 0;
    int                       hUser            = 0;
    bool                      loggedOn         = false;
    bool                      offlineLogonOk   = false;
    bool                      sawConnected     = false;
    bool                      noSteamNetwork   = false;
    bool                      cleanShutdownArmed = false;
};

// launcher_common.cpp (sole owner of agent_channel.h / agent_friends.h static state)
void open_log(void);
void log_line(const char* fmt, ...) __attribute__((format(gnu_printf, 1, 2)));
void clean_shutdown_log_sink(const char* line);
uint64_t env_u64(const char* name);
int env_int_signed(const char* name, int fallback);
int env_int(const char* name, int fallback);
bool is_exec_ptr(void* p);
void log_iface_vtable(const char* name, void* iface);
bool interface_looks_valid(void* iface, int probeSlot);
void dump_engine_vtable(void* engine, int count);
const char* eapp_update_error_name(int e);
void launcher_agent_init(void);
void launcher_agent_on_callback(const char* cb);
void launcher_social_callback(void* buffer, unsigned int appId);
void launcher_friends_init(CreateInterfaceFn ci, int hUser, int pipe, const char* gameName);
void launcher_friends_tick(void);

// steam_staging.cpp
bool read_text_file(const char* path, std::string& out);
void seed_active_process_registry(uint32_t our_pid, uint32_t steam_account_id);
void stage_steam_config(const char* account, uint64_t steamId);
bool is_windows_path(const char* s);
void stage_app_manifest(uint32_t appId, const char* gameExe);
void log_active_process_registry(const char* when);

// steam_auth_ownership.cpp
void verify_game_steam_api(const char* gameRootDir);
void query_running_game_quiet(void* user, int* countOut);
uint32_t query_running_game(void* user, uint32_t* pidOut, int* countOut);
bool query_other_session(void* user, uint32_t* appIdOut);
void write_blocked_request(const char* kind, uint32_t blockingAppId,
                           uint32_t wantedAppId, uint32_t blockingPid);
bool wait_blocked_answer(int timeoutMs, Steam_BGetCallback_fn bGetCallback,
                         Steam_FreeLastCallback_fn freeLastCallback, int pipe);
bool clear_running_game(void* engine, void* user, void* appMgr, uint32_t blockingAppId,
                        Steam_BGetCallback_fn bGetCallback,
                        Steam_FreeLastCallback_fn freeLastCallback, int pipe);
bool clear_other_session(void* user, Steam_BGetCallback_fn bGetCallback,
                         Steam_FreeLastCallback_fn freeLastCallback, int pipe);
bool run_iface_probe(const char* gameRootDir, uint32_t appId);
void sync_app_ownership(void* engine, int hUser, int pipe, uint32_t appId,
                        Steam_BGetCallback_fn bGetCallback,
                        Steam_FreeLastCallback_fn freeLastCallback);
void prewarm_encrypted_app_ticket(void* engine, int hUser, int pipe, uint32_t appId,
                                  Steam_BGetCallback_fn bGetCallback,
                                  Steam_FreeLastCallback_fn freeLastCallback);
void log_offline_readiness(void* engine, int hUser, int pipe, const char* account,
                           uint64_t steamId);

// game_process_monitor.cpp
void log_game_process_modules(unsigned long pid);
void resolve_game_root_dir(const char* gameExe, char* out, size_t outSize);
bool wait_for_game_process(const char* exeName, int maxSeconds, const char* context,
                           Steam_BGetCallback_fn bGetCallback,
                           Steam_FreeLastCallback_fn freeLastCallback, int pipe,
                           void* iuser = nullptr);
bool create_process_game(const char* gameExe, const char* exeName);
void dump_loaded_modules(const char* when);
LONG WINAPI launcher_unhandled_filter(EXCEPTION_POINTERS* info);
void log_steam_named_pipes(const char* when);
bool start_steam_client_service(void);

// redist_installer.cpp
void run_install_scripts(const char* gameRootDir, std::vector<std::string>& handledDirs);
void scan_and_install_redists(const char* gameRootDir,
                              const std::vector<std::string>& handledDirs);

// launch_orchestrator.cpp
bool parse_launcher_config(int argc, char** argv, LauncherConfig& cfg);
int preload_and_load_steamclient(const LauncherConfig& cfg, SteamClientSession& session);
void perform_steam_logon(const LauncherConfig& cfg, SteamClientSession& session);
void refresh_appinfo_and_check_readiness(const LauncherConfig& cfg,
                                         const SteamClientSession& session);
bool run_prelaunch_cloud_sync(const LauncherConfig& cfg, const SteamClientSession& session,
                              std::thread& steamApiScanThread);
void dispatch_game_launch(const LauncherConfig& cfg, const SteamClientSession& session,
                          bool& launchedViaApp, bool& launchedViaFallback,
                          const char*& launchFailureReason);
int watch_game_and_shutdown(const LauncherConfig& cfg, const SteamClientSession& session,
                            bool launchedViaApp);
