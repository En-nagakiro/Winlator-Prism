#include "launcher_internal.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <filesystem>
#include <string>
#include <vector>

void seed_active_process_registry(uint32_t our_pid, uint32_t steam_account_id) {
    HKEY h = NULL;
    LONG rc = RegCreateKeyExA(HKEY_CURRENT_USER,
            "Software\\Valve\\Steam\\ActiveProcess",
            0, NULL, REG_OPTION_NON_VOLATILE, KEY_WRITE, NULL, &h, NULL);
    if (rc != ERROR_SUCCESS) {
        log_line("[ludashi-launcher] RegCreateKeyEx(ActiveProcess) failed rc=%ld", rc);
        return;
    }
    const char* clientDll   = "C:\\Program Files (x86)\\Steam\\steamclient.dll";
    const char* clientDll64 = "C:\\Program Files (x86)\\Steam\\steamclient64.dll";
    const char* installPath = "C:\\Program Files (x86)\\Steam";
    DWORD universe = 1;  // k_EUniversePublic
    DWORD pid_dw = (DWORD) our_pid;
    DWORD active_user = (DWORD) steam_account_id;
    RegSetValueExA(h, "SteamClientDll",   0, REG_SZ, (const BYTE*) clientDll,   (DWORD) strlen(clientDll)   + 1);
    RegSetValueExA(h, "SteamClientDll64", 0, REG_SZ, (const BYTE*) clientDll64, (DWORD) strlen(clientDll64) + 1);
    RegSetValueExA(h, "Universe",         0, REG_DWORD, (const BYTE*) &universe, sizeof(universe));
    RegSetValueExA(h, "pid",              0, REG_DWORD, (const BYTE*) &pid_dw,   sizeof(pid_dw));
    RegSetValueExA(h, "ActiveUser",       0, REG_DWORD, (const BYTE*) &active_user, sizeof(active_user));
    RegCloseKey(h);

    const char* appIdStr = getenv("LUDASHI_STEAM_APPID");
    if (appIdStr && *appIdStr) {
        char keyPath[256];
        snprintf(keyPath, sizeof(keyPath),
                 "Software\\Valve\\Steam\\Apps\\%s", appIdStr);
        HKEY h2 = NULL;
        if (RegCreateKeyExA(HKEY_CURRENT_USER, keyPath, 0, NULL,
                            REG_OPTION_NON_VOLATILE, KEY_WRITE, NULL, &h2, NULL) == ERROR_SUCCESS) {
            DWORD one = 1;
            DWORD zero = 0;
            RegSetValueExA(h2, "Installed", 0, REG_DWORD, (const BYTE*) &one,  sizeof(one));
            RegSetValueExA(h2, "Running",   0, REG_DWORD, (const BYTE*) &one,  sizeof(one));
            RegSetValueExA(h2, "Updating",  0, REG_DWORD, (const BYTE*) &zero, sizeof(zero));
            RegCloseKey(h2);
        }
    }
    {
        const char* steamFwd  = "c:/program files (x86)/steam";
        const char* steamExe  = "c:/program files (x86)/steam/steam.exe";
        const char* steamBack = "C:\\Program Files (x86)\\Steam";
        HKEY hk = NULL;
        if (RegCreateKeyExA(HKEY_CURRENT_USER, "Software\\Valve\\Steam", 0, NULL,
                REG_OPTION_NON_VOLATILE, KEY_WRITE, NULL, &hk, NULL) == ERROR_SUCCESS) {
            RegSetValueExA(hk, "SteamPath", 0, REG_SZ,
                           (const BYTE*) steamFwd, (DWORD) strlen(steamFwd) + 1);
            RegSetValueExA(hk, "SteamExe",  0, REG_SZ,
                           (const BYTE*) steamExe, (DWORD) strlen(steamExe) + 1);
            RegCloseKey(hk);
        }
        HKEY hm = NULL;
        if (RegCreateKeyExA(HKEY_LOCAL_MACHINE, "Software\\Valve\\Steam", 0, NULL,
                REG_OPTION_NON_VOLATILE, KEY_WRITE, NULL, &hm, NULL) == ERROR_SUCCESS) {
            RegSetValueExA(hm, "InstallPath", 0, REG_SZ,
                           (const BYTE*) steamBack, (DWORD) strlen(steamBack) + 1);
            RegSetValueExA(hm, "SteamPath",   0, REG_SZ,
                           (const BYTE*) steamFwd,  (DWORD) strlen(steamFwd) + 1);
            RegCloseKey(hm);
        }
        SetEnvironmentVariableA("SteamPath", steamBack);
    }

    log_line("[ludashi-launcher] HKCU ActiveProcess + Steam install registry seeded "
             "(pid=%u, activeUser=%u, SteamPath set)",
             our_pid, steam_account_id);
}

static bool account_name_is_plain(const char* account) {
    if (!account || !*account) return false;
    for (const char* p = account; *p; ++p) {
        unsigned char c = (unsigned char) *p;
        if (c < 0x20 || c == '"' || c == '\\' || c == 0x7f) return false;
    }
    return true;
}

bool read_text_file(const char* path, std::string& out) {
    HANDLE h = CreateFileA(path, GENERIC_READ, FILE_SHARE_READ, NULL,
                           OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, NULL);
    if (h == INVALID_HANDLE_VALUE) return false;
    out.clear();
    char buf[4096];
    DWORD got = 0;
    while (ReadFile(h, buf, (DWORD) sizeof(buf), &got, NULL) && got > 0) out.append(buf, got);
    CloseHandle(h);
    return true;
}

static bool write_text_file(const char* path, const char* data, size_t len) {
    HANDLE h = CreateFileA(path, GENERIC_WRITE, 0, NULL,
                           CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
    if (h == INVALID_HANDLE_VALUE) return false;
    DWORD written = 0;
    if (len > 0) WriteFile(h, data, (DWORD) len, &written, NULL);
    CloseHandle(h);
    return len == 0 || written == (DWORD) len;
}

static std::string steam_account_entry(const char* account, uint64_t steamId, const char* indent) {
    char buf[512];
    snprintf(buf, sizeof(buf),
             "%s\"%s\"\n%s{\n%s\t\"SteamID\"\t\t\"%llu\"\n%s}\n",
             indent, account, indent, indent, (unsigned long long) steamId, indent);
    return std::string(buf);
}

static std::string steam_config_seed(const char* account, uint64_t steamId) {
    std::string entry = steam_account_entry(account, steamId, "\t\t\t\t\t");
    std::string out =
        "\"InstallConfigStore\"\n"
        "{\n"
        "\t\"Software\"\n"
        "\t{\n"
        "\t\t\"Valve\"\n"
        "\t\t{\n"
        "\t\t\t\"Steam\"\n"
        "\t\t\t{\n"
        "\t\t\t\t\"Accounts\"\n"
        "\t\t\t\t{\n";
    out += entry;
    out +=
        "\t\t\t\t}\n"
        "\t\t\t}\n"
        "\t\t}\n"
        "\t}\n"
        "}\n";
    return out;
}

void stage_steam_config(const char* account, uint64_t steamId) {
    const char* cfgDir = "C:\\Program Files (x86)\\Steam\\config";
    CreateDirectoryA(cfgDir, NULL);
    const char* configVdf = "C:\\Program Files (x86)\\Steam\\config\\config.vdf";
    const char* localVdf  = "C:\\Program Files (x86)\\Steam\\config\\local.vdf";

    const bool haveSeed = account_name_is_plain(account) && steamId != 0;
    std::string existing;
    const bool present = read_text_file(configVdf, existing);
    const bool blank = !present || existing.find_first_not_of(" \t\r\n") == std::string::npos;

    if (blank) {
        std::string seed = haveSeed ? steam_config_seed(account, steamId) : std::string();
        if (write_text_file(configVdf, seed.c_str(), seed.size())) {
            log_line("[ludashi-launcher] staged %s (%s) — IClientUser.Accounts\\<name>\\SteamID is "
                     "what SetAccountNameForCachedCredentialLogin resolves for an offline "
                     "sign-in", configVdf,
                     haveSeed ? "seeded with the signed-in account" : "empty, no creds published");
        }
    } else if (haveSeed) {
        const std::string quoted = std::string("\"") + account + "\"";
        if (existing.find(quoted) != std::string::npos) {
            log_line("[ludashi-launcher] %s already carries an Accounts entry for %s", configVdf, account);
        } else {
            size_t at = existing.find("\"Accounts\"");
            size_t brace = at == std::string::npos ? std::string::npos : existing.find('{', at);
            if (brace != std::string::npos) {
                std::string merged = existing;
                merged.insert(brace + 1, "\n" + steam_account_entry(account, steamId, "\t\t\t\t\t"));
                if (write_text_file(configVdf, merged.c_str(), merged.size())) {
                    log_line("[ludashi-launcher] injected Accounts\\%s\\SteamID into the existing %s",
                             account, configVdf);
                }
            } else {
                log_line("[ludashi-launcher] %s has no Accounts block and is not empty — left untouched, "
                         "offline sign-in may not resolve a SteamID", configVdf);
            }
        }
    }

    if (GetFileAttributesA(localVdf) == INVALID_FILE_ATTRIBUTES) {
        HANDLE h = CreateFileA(localVdf, GENERIC_WRITE, 0, NULL,
                               CREATE_NEW, FILE_ATTRIBUTE_NORMAL, NULL);
        if (h != INVALID_HANDLE_VALUE) {
            CloseHandle(h);
            log_line("[ludashi-launcher] staged empty %s", localVdf);
        }
    }
}

// Escape a free-text value for a VDF/ACF quoted field: double backslashes, then
// escape quotes and newlines. Mirrors the Kotlin escapeString() so the C++ and
// Kotlin manifest paths produce identical, well-formed output.
static std::string vdf_escape(const char* s) {
    std::string out;
    if (!s) return out;
    for (const char* p = s; *p; ++p) {
        switch (*p) {
            case '\\': out += "\\\\"; break;
            case '"':  out += "\\\""; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            default:   out += *p; break;
        }
    }
    return out;
}

bool is_windows_path(const char* s) {
    if (!s || !*s) return false;
    if (s[0] == '\\' && s[1] == '\\') return true;
    bool drive = (s[0] >= 'A' && s[0] <= 'Z') || (s[0] >= 'a' && s[0] <= 'z');
    return drive && s[1] == ':' && (s[2] == '\\' || s[2] == '/');
}

void stage_app_manifest(uint32_t appId, const char* gameExe) {
    if (appId == 0 || !gameExe) return;
    const char* marker = "\\steamapps\\common\\";
    size_t mlen = strlen(marker);
    const char* hit = NULL;
    for (const char* s = gameExe; *s; ++s) {
        if (_strnicmp(s, marker, mlen) == 0) { hit = s; break; }
    }
    if (!hit) {
        log_line("[ludashi-launcher] app manifest: game not under steamapps\\common "
                 "— skipping (LaunchApp may report not-installed)");
        return;
    }
    const char* dirStart = hit + mlen;
    const char* dirEnd = strchr(dirStart, '\\');
    if (!dirEnd || dirEnd == dirStart) return;
    char installdir[260];
    size_t n = (size_t)(dirEnd - dirStart);
    if (n >= sizeof(installdir)) return;
    memcpy(installdir, dirStart, n);
    installdir[n] = '\0';

    CreateDirectoryA("C:\\Program Files (x86)\\Steam\\steamapps", NULL);
    char acf[MAX_PATH];
    snprintf(acf, sizeof(acf),
             "C:\\Program Files (x86)\\Steam\\steamapps\\appmanifest_%u.acf",
             appId);
    const char* owner = getenv("LUDASHI_STEAM_STEAMID");
    const char* depotsEnv = getenv("LUDASHI_STEAM_DEPOTS");
    const char* sharedEnv = getenv("LUDASHI_STEAM_SHARED_DEPOTS");
    const char* appName = getenv("LUDASHI_STEAM_APP_NAME");
    const char* installScriptsEnv = getenv("LUDASHI_STEAM_INSTALL_SCRIPTS");
    const char* language = getenv("LUDASHI_STEAM_LANGUAGE");
    const char* buildIdStr = getenv("LUDASHI_STEAM_BUILD_ID");
    const char* sizeOnDiskStr = getenv("LUDASHI_STEAM_SIZE_ON_DISK");
    const char* bytesToDownloadStr = getenv("LUDASHI_STEAM_BYTES_TO_DOWNLOAD");
    const char* bytesToStageStr = getenv("LUDASHI_STEAM_BYTES_TO_STAGE");
    if (!appName || !*appName) appName = installdir;
    if (!language || !*language) language = "english";
    unsigned long long buildId = (buildIdStr && *buildIdStr) ? strtoull(buildIdStr, NULL, 10) : 0ULL;
    unsigned long long sizeOnDisk = (sizeOnDiskStr && *sizeOnDiskStr) ? strtoull(sizeOnDiskStr, NULL, 10) : 0ULL;
    unsigned long long bytesToDownload = (bytesToDownloadStr && *bytesToDownloadStr) ? strtoull(bytesToDownloadStr, NULL, 10) : 0ULL;
    unsigned long long bytesToStage = (bytesToStageStr && *bytesToStageStr) ? strtoull(bytesToStageStr, NULL, 10) : 0ULL;
    FILE* f = fopen(acf, "w");
    if (!f) {
        log_line("[ludashi-launcher] app manifest: fopen(%s) failed", acf);
        return;
    }
    std::string nameEsc = vdf_escape(appName);
    std::string installdirEsc = vdf_escape(installdir);
    std::string languageEsc = vdf_escape(language);
    const bool minimalAcf =
        GetFileAttributesA("C:\\ludashi-minimal-acf.on") != INVALID_FILE_ATTRIBUTES;
    if (minimalAcf) {
        log_line("[ludashi-launcher] app manifest: minimal shape (SteamLudashi parity) — "
                 "no buildid, empty InstalledDepots");
        fprintf(f,
                "\"AppState\"\n"
                "{\n"
                "\t\"appid\"\t\t\"%u\"\n"
                "\t\"universe\"\t\t\"1\"\n"
                "\t\"LauncherPath\"\t\t\"C:\\\\Program Files (x86)\\\\Steam\\\\steam.exe\"\n"
                "\t\"name\"\t\t\"%s\"\n"
                "\t\"StateFlags\"\t\t\"4\"\n"
                "\t\"installdir\"\t\t\"%s\"\n"
                "\t\"LastOwner\"\t\t\"%s\"\n"
                "\t\"InstalledDepots\"\n\t{\n\t}\n"
                "\t\"UserConfig\"\n\t{\n\t\t\"language\"\t\t\"%s\"\n\t}\n"
                "\t\"MountedConfig\"\n\t{\n\t\t\"language\"\t\t\"%s\"\n\t}\n"
                "}\n",
                appId, nameEsc.c_str(), installdirEsc.c_str(),
                (owner && *owner) ? owner : "0",
                languageEsc.c_str(), languageEsc.c_str());
        fclose(f);
        log_line("[ludashi-launcher] app manifest staged (minimal): %s (installdir=\"%s\")",
                 acf, installdirEsc.c_str());
        return;
    }
    fprintf(f,
            "\"AppState\"\n"
            "{\n"
            "\t\"appid\"\t\t\"%u\"\n"
            "\t\"universe\"\t\t\"1\"\n"
            "\t\"LauncherPath\"\t\t\"C:\\\\Program Files (x86)\\\\Steam\\\\steam.exe\"\n"
            "\t\"name\"\t\t\"%s\"\n"
            "\t\"StateFlags\"\t\t\"4\"\n"
            "\t\"installdir\"\t\t\"%s\"\n"
            "\t\"LastUpdated\"\t\t\"%llu\"\n"
            "\t\"LastPlayed\"\t\t\"0\"\n"
            "\t\"SizeOnDisk\"\t\t\"%llu\"\n"
            "\t\"StagingSize\"\t\t\"0\"\n"
            "\t\"buildid\"\t\t\"%llu\"\n"
            "\t\"LastOwner\"\t\t\"%s\"\n"
            "\t\"DownloadType\"\t\t\"1\"\n"
            "\t\"UpdateResult\"\t\t\"0\"\n"
            "\t\"BytesToDownload\"\t\t\"%llu\"\n"
            "\t\"BytesDownloaded\"\t\t\"%llu\"\n"
            "\t\"BytesToStage\"\t\t\"%llu\"\n"
            "\t\"BytesStaged\"\t\t\"%llu\"\n"
            "\t\"TargetBuildID\"\t\t\"%llu\"\n"
            "\t\"AutoUpdateBehavior\"\t\t\"0\"\n"
            "\t\"AllowOtherDownloadsWhileRunning\"\t\t\"0\"\n"
            "\t\"ScheduledAutoUpdate\"\t\t\"0\"\n",
            appId, nameEsc.c_str(), installdirEsc.c_str(),
            (unsigned long long)time(NULL),
            sizeOnDisk, buildId,
            (owner && *owner) ? owner : "0",
            bytesToDownload, bytesToDownload,
            bytesToStage, bytesToStage, buildId);
    // Write InstalledDepots with depot data from LUDASHI_STEAM_DEPOTS env var.
    // Format: depotId:manifestGid:size[:dlcAppId],...
    if (depotsEnv && *depotsEnv) {
        fprintf(f, "\t\"InstalledDepots\"\n\t{\n");
        std::vector<char> buf(strlen(depotsEnv) + 1);
        memcpy(buf.data(), depotsEnv, buf.size());
        char* token = strtok(buf.data(), ",");
        while (token) {
            // Parse depotId:manifestGid:size[:dlcAppId]
            char* colon1 = strchr(token, ':');
            if (!colon1) { token = strtok(NULL, ","); continue; }
            *colon1 = '\0';
            const char* depotIdStr = token;
            char* manifestStart = colon1 + 1;
            char* colon2 = strchr(manifestStart, ':');
            if (!colon2) { token = strtok(NULL, ","); continue; }
            *colon2 = '\0';
            const char* manifestStr = manifestStart;
            char* sizeStart = colon2 + 1;
            char* colon3 = strchr(sizeStart, ':');
            const char* sizeStr, *dlcAppIdStr;
            if (colon3) {
                *colon3 = '\0';
                sizeStr = sizeStart;
                dlcAppIdStr = colon3 + 1;
            } else {
                sizeStr = sizeStart;
                dlcAppIdStr = NULL;
            }
            fprintf(f, "\t\t\"%s\"\n\t\t{\n"
                       "\t\t\t\"manifest\"\t\t\"%s\"\n"
                       "\t\t\t\"size\"\t\t\"%s\"\n",
                    depotIdStr, manifestStr, sizeStr);
            if (dlcAppIdStr && *dlcAppIdStr) {
                fprintf(f, "\t\t\t\"dlcappid\"\t\t\"%s\"\n", dlcAppIdStr);
            }
            fprintf(f, "\t\t}\n");
            token = strtok(NULL, ",");
        }
        fprintf(f, "\t}\n");
    } else {
        fprintf(f, "\t\"InstalledDepots\"\n\t{\n\t}\n");
    }
    // Write InstallScripts from LUDASHI_STEAM_INSTALL_SCRIPTS env var.
    // Format: depotId:scriptFilename,...
    if (installScriptsEnv && *installScriptsEnv) {
        fprintf(f, "\t\"InstallScripts\"\n\t{\n");
        std::vector<char> isbuf(strlen(installScriptsEnv) + 1);
        memcpy(isbuf.data(), installScriptsEnv, isbuf.size());
        char* istoken = strtok(isbuf.data(), ",");
        while (istoken) {
            char* iscolon = strchr(istoken, ':');
            if (!iscolon) { istoken = strtok(NULL, ","); continue; }
            *iscolon = '\0';
            std::string scriptEsc = vdf_escape(iscolon + 1);
            fprintf(f, "\t\t\"%s\"\t\t\"%s\"\n", istoken, scriptEsc.c_str());
            istoken = strtok(NULL, ",");
        }
        fprintf(f, "\t}\n");
    }
    // Write SharedDepots from LUDASHI_STEAM_SHARED_DEPOTS env var.
    // Format: sourceDepotId:targetAppId,...
    if (sharedEnv && *sharedEnv) {
        fprintf(f, "\t\"SharedDepots\"\n\t{\n");
        std::vector<char> sbuf(strlen(sharedEnv) + 1);
        memcpy(sbuf.data(), sharedEnv, sbuf.size());
        char* stoken = strtok(sbuf.data(), ",");
        while (stoken) {
            char* scolon = strchr(stoken, ':');
            if (!scolon) { stoken = strtok(NULL, ","); continue; }
            *scolon = '\0';
            fprintf(f, "\t\t\"%s\"\t\t\"%s\"\n", stoken, scolon + 1);
            stoken = strtok(NULL, ",");
        }
        fprintf(f, "\t}\n");
    }
    fprintf(f,
            "\t\"UserConfig\"\n"
            "\t{\n"
            "\t\t\"language\"\t\t\"%s\"\n"
            "\t}\n"
            "\t\"MountedConfig\"\n"
            "\t{\n"
            "\t\t\"language\"\t\t\"%s\"\n"
            "\t}\n"
            "}\n",
            languageEsc.c_str(), languageEsc.c_str());
    fclose(f);
    log_line("[ludashi-launcher] app manifest staged: %s (installdir=\"%s\", "
             "depots=%s shared=%s scripts=%s)",
             acf, installdir,
             depotsEnv && *depotsEnv ? depotsEnv : "(none)",
             sharedEnv && *sharedEnv ? sharedEnv : "(none)",
             installScriptsEnv && *installScriptsEnv ? installScriptsEnv : "(none)");
}


void log_active_process_registry(const char* when) {
    HKEY h = NULL;
    if (RegOpenKeyExA(HKEY_CURRENT_USER, "Software\\Valve\\Steam\\ActiveProcess",
                      0, KEY_READ, &h) != ERROR_SUCCESS) {
        log_line("[ludashi-launcher] activeprocess(%s): key missing", when);
        return;
    }
    DWORD pid = 0, activeUser = 0, universe = 0, sz = sizeof(DWORD), type = 0;
    RegQueryValueExA(h, "pid", NULL, &type, (LPBYTE) &pid, &sz);
    sz = sizeof(DWORD);
    RegQueryValueExA(h, "ActiveUser", NULL, &type, (LPBYTE) &activeUser, &sz);
    sz = sizeof(DWORD);
    RegQueryValueExA(h, "Universe", NULL, &type, (LPBYTE) &universe, &sz);
    char dll64[MAX_PATH] = {0};
    sz = sizeof(dll64);
    RegQueryValueExA(h, "SteamClientDll64", NULL, &type, (LPBYTE) dll64, &sz);
    RegCloseKey(h);
    log_line("[ludashi-launcher] activeprocess(%s): pid=%lu ourPid=%lu ActiveUser=%lu "
             "Universe=%lu SteamClientDll64=%s", when,
             (unsigned long) pid, (unsigned long) GetCurrentProcessId(),
             (unsigned long) activeUser, (unsigned long) universe,
             dll64[0] ? dll64 : "(unset)");
}

