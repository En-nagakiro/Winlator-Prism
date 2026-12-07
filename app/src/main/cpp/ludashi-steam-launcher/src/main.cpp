#include "launcher_internal.h"
#include "clean_shutdown.h"

#include <stdio.h>
#include <string>
#include <thread>
#include <vector>

int main(int argc, char** argv) {
    launcher_agent_init();
    setbuf(stderr, NULL);
    setbuf(stdout, NULL);
    open_log();
    ludashi_launcher_set_log_sink(clean_shutdown_log_sink);
    log_line("[ludashi-launcher] build stamp: " __DATE__ " " __TIME__
             " (" LUDASHI_AGENT_ARCH ")");
    log_line("[ludashi-launcher] Steam Launcher in-process Steam launcher starting (pid=%lu tid=%lu)",
             (unsigned long) GetCurrentProcessId(),
             (unsigned long) GetCurrentThreadId());

    LauncherConfig cfg;
    if (!parse_launcher_config(argc, argv, cfg)) {
        return 1;
    }

    std::thread steamApiScanThread;
    {
        static char scanRoot[MAX_PATH];
        snprintf(scanRoot, sizeof(scanRoot), "%s", cfg.gameRootDir);
        log_line("[ludashi-launcher] steam_api: scan started on background thread "
                 "(overlaps steamclient load + logon)");
        steamApiScanThread = std::thread([]() { verify_game_steam_api(scanRoot); });
    }

    SteamClientSession session;
    const int loadRc = preload_and_load_steamclient(cfg, session);
    if (loadRc != 0) {
        if (steamApiScanThread.joinable()) steamApiScanThread.join();
        return loadRc;
    }

    perform_steam_logon(cfg, session);
    refresh_appinfo_and_check_readiness(cfg, session);

    std::vector<std::string> installScriptDirs;
    run_install_scripts(cfg.gameRootDir, installScriptDirs);
    scan_and_install_redists(cfg.gameRootDir, installScriptDirs);

    const bool svcRunning = start_steam_client_service();
    log_line("[ludashi-launcher] steamservice running: %d", svcRunning ? 1 : 0);

    if (!run_prelaunch_cloud_sync(cfg, session, steamApiScanThread)) {
        return 1;
    }

    bool launchedViaApp = false;
    bool launchedViaFallback = false;
    const char* launchFailureReason = "LaunchApp path unavailable";
    dispatch_game_launch(cfg, session, launchedViaApp, launchedViaFallback, launchFailureReason);

    if (launchedViaApp || launchedViaFallback) {
        return watch_game_and_shutdown(cfg, session, launchedViaApp);
    }

    log_line("[ludashi-launcher] could not start \"%s\" via LaunchApp or CreateProcess "
             "(%s)", cfg.exeName, launchFailureReason);
    if (session.cleanShutdownArmed) ludashi_launcher_clean_shutdown_now("launch-failed");
    return 9;
}
