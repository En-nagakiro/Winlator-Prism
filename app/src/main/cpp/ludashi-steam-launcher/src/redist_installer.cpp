#include "launcher_internal.h"

#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <filesystem>
#include <string>
#include <vector>

static const char* kRedistsMarkerPath = "C:\\ludashi-installed-redists.txt";

enum class RedistInstallResult {
    SKIPPED = 0,
    INSTALLED = 1,
    FAILED = 2,
    TIMED_OUT = 3,
};

static bool is_known_redist_installer(const std::filesystem::path& p) {
    if (!std::filesystem::is_regular_file(p)) return false;
    std::string name = p.filename().string();
    std::string ext  = p.extension().string();
    for (char& c : name) c = (char) std::tolower((unsigned char) c);
    for (char& c : ext)  c = (char) std::tolower((unsigned char) c);
    if (ext != ".exe" && ext != ".msi") return false;
    return name.find("vcredist") != std::string::npos ||
           name.find("vc_redist") != std::string::npos ||
           name.find("dxsetup") != std::string::npos ||
           name.find("directx") != std::string::npos ||
           name.find("physx") != std::string::npos ||
           name.find("oalinst") != std::string::npos ||
           name.find("openal") != std::string::npos ||
           name.find("dotnet") != std::string::npos ||
           name.find("ndp") != std::string::npos ||
           name.find("xna") != std::string::npos ||
           name.find("ue4prereq") != std::string::npos ||
           name.find("prereq") != std::string::npos ||
           name.find("redist") != std::string::npos;
}

static bool is_redisty_dir_name(const std::string& nameRaw) {
    std::string n = nameRaw;
    for (char& c : n) c = (char) tolower((unsigned char) c);
    static const char* const kNeedles[] = {
        "redist", "redists", "_redist", "redistributables", "installer",
        "installers", "support", "prereq", "prereqs", "commonredist",
    };
    for (const char* needle : kNeedles) {
        if (n.find(needle) != std::string::npos) return true;
    }
    return false;
}

static void collect_redist_installers_at(const std::filesystem::path& dir,
                                         std::vector<std::filesystem::path>& out,
                                         int depth, bool insideRedist) {
    if (depth > 5) return;
    std::error_code ec;
    std::filesystem::directory_iterator it(dir,
            std::filesystem::directory_options::skip_permission_denied, ec);
    if (ec) return;
    for (const auto& e : it) {
        std::error_code isDirEc;
        if (e.is_directory(isDirEc)) {
            bool redisty = insideRedist || is_redisty_dir_name(e.path().filename().string());
            if (depth == 0 || redisty) {
                collect_redist_installers_at(e.path(), out, depth + 1, redisty);
            }
            continue;
        }
        if (is_known_redist_installer(e.path())) out.push_back(e.path());
    }
}

static std::vector<std::filesystem::path> collect_redist_installers(const std::filesystem::path& root) {
    std::vector<std::filesystem::path> out;
    if (root.empty()) return out;
    collect_redist_installers_at(root, out, 0, false);
    return out;
}

static bool marker_has_path(const std::string& line) {
    DWORD attr = GetFileAttributesA(line.c_str());
    return attr != INVALID_FILE_ATTRIBUTES;
}

static bool load_installed_redists(std::vector<std::string>& lines) {
    FILE* f = fopen(kRedistsMarkerPath, "r");
    if (!f) return false;
    char buf[MAX_PATH * 4];
    while (fgets(buf, sizeof(buf), f)) {
        size_t n = strlen(buf);
        while (n && (buf[n - 1] == '\n' || buf[n - 1] == '\r')) buf[--n] = '\0';
        if (n) lines.emplace_back(buf);
    }
    fclose(f);
    return true;
}

static bool save_installed_redists(const std::vector<std::string>& lines) {
    FILE* f = fopen(kRedistsMarkerPath, "w");
    if (!f) return false;
    for (const auto& line : lines) fprintf(f, "%s\n", line.c_str());
    fclose(f);
    return true;
}

static bool marker_contains(const std::vector<std::string>& lines, const std::string& path) {
    for (const auto& line : lines) {
        if (_stricmp(line.c_str(), path.c_str()) == 0) return true;
    }
    return false;
}

static std::string redist_silent_args(const std::filesystem::path& installer) {
    std::string name = installer.filename().string();
    std::string ext  = installer.extension().string();
    for (char& c : name) c = (char) std::tolower((unsigned char) c);
    for (char& c : ext)  c = (char) std::tolower((unsigned char) c);
    if (ext == ".msi") return " /qn /norestart";
    if (name.find("dxsetup") != std::string::npos) return " /silent";
    if (name.find("ue4prereq") != std::string::npos) return " /quiet /norestart";
    if (name.find("physx") != std::string::npos) return " /quiet /norestart";
    if (name.find("vcredist") != std::string::npos) return " /q";
    return " /quiet /norestart";
}

static RedistInstallResult run_redist_installer(const std::filesystem::path& installer,
                                                DWORD* outExitCode) {
    std::string ext = installer.extension().string();
    for (char& c : ext) c = (char) std::tolower((unsigned char) c);
    std::string cmd = (ext == ".msi" ? "msiexec.exe /i " : "") +
        std::string("\"") + installer.string() + "\"" + redist_silent_args(installer);
    std::vector<char> cmdVec(cmd.begin(), cmd.end());
    cmdVec.push_back('\0');

    STARTUPINFOA si = {};
    si.cb = sizeof(si);
    si.dwFlags = STARTF_USESHOWWINDOW;
    si.wShowWindow = SW_HIDE;
    PROCESS_INFORMATION pi = {};
    std::string cwdStr = installer.parent_path().string();
    if (!CreateProcessA(
            installer.string().c_str(),
            cmdVec.data(),
            nullptr, nullptr, FALSE,
            CREATE_NO_WINDOW,
            nullptr,
            cwdStr.empty() ? nullptr : cwdStr.c_str(),
            &si, &pi)) {
        log_line("[ludashi-launcher] redist install: CreateProcess failed for %s "
                  "(GLE=%lu)",
                  installer.string().c_str(), GetLastError());
        if (outExitCode) *outExitCode = 0xFFFFFFFFu;
        return RedistInstallResult::FAILED;
    }

    constexpr DWORD kPerInstallerTimeoutMs = 90 * 1000;
    DWORD waitResult = WaitForSingleObject(pi.hProcess, kPerInstallerTimeoutMs);
    DWORD exitCode = ~0u;
    bool timedOut = false;
    if (waitResult == WAIT_OBJECT_0) {
        GetExitCodeProcess(pi.hProcess, &exitCode);
    } else {
        log_line("[ludashi-launcher] redist install: %s — 90s timeout (silent "
                 "installer hung?)",
                 installer.filename().string().c_str());
        TerminateProcess(pi.hProcess, 1);
        WaitForSingleObject(pi.hProcess, 5000);
        timedOut = true;
        exitCode = 0xFFFFFFFEu;
    }
    CloseHandle(pi.hProcess);
    CloseHandle(pi.hThread);
    if (outExitCode) *outExitCode = exitCode;
    if (timedOut) return RedistInstallResult::TIMED_OUT;
    return (exitCode == 0 || exitCode == 3010) ? RedistInstallResult::INSTALLED
                                               : RedistInstallResult::FAILED;
}

struct VdfNode {
    std::string value;
    bool isBlock = false;
    std::vector<std::pair<std::string, VdfNode>> children;

    const VdfNode* find(const char* key) const {
        for (const auto& kv : children) {
            if (_stricmp(kv.first.c_str(), key) == 0) return &kv.second;
        }
        return NULL;
    }
};

static void vdf_skip_ws(const std::string& s, size_t& i) {
    while (i < s.size()) {
        if (isspace((unsigned char) s[i])) { ++i; continue; }
        if (s[i] == '/' && i + 1 < s.size() && s[i + 1] == '/') {
            while (i < s.size() && s[i] != '\n') ++i;
            continue;
        }
        break;
    }
}

static bool vdf_read_token(const std::string& s, size_t& i, std::string& out) {
    vdf_skip_ws(s, i);
    if (i >= s.size()) return false;
    if (s[i] == '{' || s[i] == '}') { out.assign(1, s[i]); ++i; return true; }
    if (s[i] != '"') return false;
    ++i;
    out.clear();
    while (i < s.size() && s[i] != '"') {
        if (s[i] == '\\' && i + 1 < s.size()) {
            char c = s[i + 1];
            out.push_back(c == 'n' ? '\n' : c == 't' ? '\t' : c);
            i += 2;
            continue;
        }
        out.push_back(s[i]);
        ++i;
    }
    if (i < s.size()) ++i;
    return true;
}

static bool vdf_parse_block(const std::string& s, size_t& i, VdfNode& out) {
    out.isBlock = true;
    for (;;) {
        std::string key;
        size_t save = i;
        if (!vdf_read_token(s, i, key)) return true;
        if (key == "}") return true;
        if (key == "{") { i = save; return false; }

        std::string tok;
        if (!vdf_read_token(s, i, tok)) return true;
        VdfNode child;
        if (tok == "{") {
            if (!vdf_parse_block(s, i, child)) return false;
        } else {
            child.value = tok;
        }
        out.children.emplace_back(key, child);
    }
}

static bool vdf_parse_file(const std::filesystem::path& path, VdfNode& root) {
    FILE* f = fopen(path.string().c_str(), "rb");
    if (!f) return false;
    std::string text;
    char buf[8192];
    size_t n;
    while ((n = fread(buf, 1, sizeof(buf), f)) > 0) text.append(buf, n);
    fclose(f);
    size_t i = 0;
    root = VdfNode();
    root.isBlock = true;
    for (;;) {
        std::string key;
        if (!vdf_read_token(text, i, key)) break;
        if (key == "{" || key == "}") continue;
        std::string tok;
        if (!vdf_read_token(text, i, tok)) break;
        VdfNode child;
        if (tok == "{") {
            if (!vdf_parse_block(text, i, child)) break;
        } else {
            child.value = tok;
        }
        root.children.emplace_back(key, child);
    }
    return !root.children.empty();
}

static bool split_hasrunkey(const std::string& full, HKEY& hive, std::string& subKey) {
    size_t slash = full.find('\\');
    if (slash == std::string::npos) return false;
    std::string hiveName = full.substr(0, slash);
    subKey = full.substr(slash + 1);
    if (_stricmp(hiveName.c_str(), "HKEY_LOCAL_MACHINE") == 0 || _stricmp(hiveName.c_str(), "HKLM") == 0) {
        hive = HKEY_LOCAL_MACHINE;
        return true;
    }
    if (_stricmp(hiveName.c_str(), "HKEY_CURRENT_USER") == 0 || _stricmp(hiveName.c_str(), "HKCU") == 0) {
        hive = HKEY_CURRENT_USER;
        return true;
    }
    return false;
}

static bool hasrunkey_is_set(const std::string& full, const std::string& entryName) {
    HKEY hive;
    std::string sub;
    if (!split_hasrunkey(full, hive, sub)) return false;
    const REGSAM views[] = { KEY_WOW64_64KEY, KEY_WOW64_32KEY };
    for (REGSAM view : views) {
        HKEY h;
        if (RegOpenKeyExA(hive, sub.c_str(), 0, KEY_READ | view, &h) != ERROR_SUCCESS) continue;
        LONG rc = RegQueryValueExA(h, entryName.c_str(), NULL, NULL, NULL, NULL);
        RegCloseKey(h);
        if (rc == ERROR_SUCCESS) return true;
    }
    return false;
}

static void hasrunkey_mark(const std::string& full, const std::string& entryName) {
    HKEY hive;
    std::string sub;
    if (!split_hasrunkey(full, hive, sub)) return;
    const REGSAM views[] = { KEY_WOW64_64KEY, KEY_WOW64_32KEY };
    for (REGSAM view : views) {
        HKEY h;
        DWORD disp = 0;
        if (RegCreateKeyExA(hive, sub.c_str(), 0, NULL, 0,
                            KEY_WRITE | view, NULL, &h, &disp) != ERROR_SUCCESS) continue;
        DWORD one = 1;
        RegSetValueExA(h, entryName.c_str(), 0, REG_DWORD,
                       (const BYTE*) &one, sizeof(one));
        RegCloseKey(h);
    }
}

typedef BOOL (WINAPI *Wow64DisableFsRedirFn)(PVOID*);
typedef BOOL (WINAPI *Wow64RevertFsRedirFn)(PVOID);

static bool file_exists_plain(const std::string& path) {
    DWORD attrs = GetFileAttributesA(path.c_str());
    return attrs != INVALID_FILE_ATTRIBUTES && !(attrs & FILE_ATTRIBUTE_DIRECTORY);
}

static bool file_exists_unredirected(const std::string& path) {
    HMODULE k32 = GetModuleHandleA("kernel32.dll");
    Wow64DisableFsRedirFn disable = k32
        ? (Wow64DisableFsRedirFn) GetProcAddress(k32, "Wow64DisableWow64FsRedirection") : NULL;
    Wow64RevertFsRedirFn revert = k32
        ? (Wow64RevertFsRedirFn) GetProcAddress(k32, "Wow64RevertWow64FsRedirection") : NULL;
    PVOID old = NULL;
    bool disabled = disable && revert && disable(&old);
    bool exists = file_exists_plain(path);
    if (disabled) revert(old);
    return exists;
}

static int vc_redist_year(const std::string& text) {
    std::string t = text;
    for (char& c : t) c = (char) tolower((unsigned char) c);
    size_t at = t.find("vcredist");
    if (at == std::string::npos) at = t.find("vc_redist");
    if (at == std::string::npos) return 0;
    for (size_t i = at; i + 4 <= t.size(); ++i) {
        if (t[i] == '2' && t[i + 1] == '0' &&
            isdigit((unsigned char) t[i + 2]) && isdigit((unsigned char) t[i + 3])) {
            int year = atoi(t.substr(i, 4).c_str());
            if (year >= 2005 && year <= 2035) return year;
        }
    }
    return 0;
}

static bool vc_runtime_present(int year, const std::string& archHint, std::string& whereOut) {
    std::vector<const char*> dlls;
    if (year >= 2015)      dlls = { "msvcp140.dll", "vcruntime140.dll" };
    else if (year == 2013) dlls = { "msvcr120.dll", "msvcp120.dll" };
    else if (year == 2012) dlls = { "msvcr110.dll", "msvcp110.dll" };
    else if (year == 2010) dlls = { "msvcr100.dll", "msvcp100.dll" };
    else if (year == 2008) dlls = { "msvcr90.dll", "msvcp90.dll" };
    else if (year == 2005) dlls = { "msvcr80.dll", "msvcp80.dll" };
    else return false;

    std::string hint = archHint;
    for (char& c : hint) c = (char) tolower((unsigned char) c);
    const bool want32 = hint.find("x86") != std::string::npos &&
                        hint.find("x64") == std::string::npos &&
                        hint.find("amd64") == std::string::npos &&
                        hint.find("arm64") == std::string::npos;

    char winDir[MAX_PATH];
    if (!GetWindowsDirectoryA(winDir, MAX_PATH)) return false;
    std::string system32 = std::string(winDir) + "\\system32";

    if (want32) {
        char wow[MAX_PATH];
        wow[0] = 0;
        if (GetSystemWow64DirectoryA(wow, MAX_PATH) && wow[0]) {
            bool all = true;
            for (const char* dll : dlls) {
                if (!file_exists_plain(std::string(wow) + "\\" + dll)) { all = false; break; }
            }
            if (all) { whereOut = wow; return true; }
            return false;
        }
        bool all = true;
        for (const char* dll : dlls) {
            if (!file_exists_plain(system32 + "\\" + dll)) { all = false; break; }
        }
        if (all) { whereOut = system32; return true; }
        return false;
    }

    bool all = true;
    for (const char* dll : dlls) {
        if (!file_exists_unredirected(system32 + "\\" + dll)) { all = false; break; }
    }
    if (all) { whereOut = system32; return true; }
    std::string sysnative = std::string(winDir) + "\\sysnative";
    all = true;
    for (const char* dll : dlls) {
        if (!file_exists_plain(sysnative + "\\" + dll)) { all = false; break; }
    }
    if (all) { whereOut = sysnative; return true; }
    return false;
}

static bool is_vc_redist_installer_name(const std::string& nameRaw) {
    std::string n = nameRaw;
    for (char& c : n) c = (char) tolower((unsigned char) c);
    return n.find("vcredist") != std::string::npos || n.find("vc_redist") != std::string::npos;
}

static std::string expand_installdir(const std::string& in, const std::string& installDir) {
    std::string out;
    const char* token = "%INSTALLDIR%";
    size_t tokenLen = strlen(token);
    size_t pos = 0;
    for (;;) {
        size_t at = std::string::npos;
        for (size_t i = pos; i + tokenLen <= in.size(); ++i) {
            if (_strnicmp(in.c_str() + i, token, (int) tokenLen) == 0) { at = i; break; }
        }
        if (at == std::string::npos) { out.append(in, pos, std::string::npos); break; }
        out.append(in, pos, at - pos);
        out.append(installDir);
        pos = at + tokenLen;
    }
    return out;
}

static bool install_script_os_ok(const VdfNode& entry) {
    const VdfNode* req = entry.find("Requirement_OS");
    if (!req) return true;
    const VdfNode* win64 = req->find("Is64BitWindows");
    if (win64 && win64->value == "0") return false;
    return true;
}

static RedistInstallResult run_process_line(const std::string& exe, const std::string& args,
                                            DWORD* exitCodeOut) {
    std::string lower = exe;
    for (char& c : lower) c = (char) tolower((unsigned char) c);
    std::string cmd;
    if (lower.size() > 4 && lower.compare(lower.size() - 4, 4, ".cmd") == 0) {
        cmd = "cmd.exe /c \"\"" + exe + "\"";
        if (!args.empty()) cmd += " " + args;
        cmd += "\"";
    } else if (lower.size() > 4 && lower.compare(lower.size() - 4, 4, ".msi") == 0) {
        cmd = "msiexec.exe /i \"" + exe + "\" " + (args.empty() ? "/qn /norestart" : args);
    } else {
        cmd = "\"" + exe + "\"";
        if (!args.empty()) cmd += " " + args;
    }

    STARTUPINFOA si;
    PROCESS_INFORMATION pi;
    memset(&si, 0, sizeof(si));
    memset(&pi, 0, sizeof(pi));
    si.cb = sizeof(si);
    std::vector<char> mutableCmd(cmd.begin(), cmd.end());
    mutableCmd.push_back('\0');

    std::filesystem::path exePath(exe);
    std::string workDir = exePath.parent_path().string();

    if (!CreateProcessA(NULL, mutableCmd.data(), NULL, NULL, FALSE, 0, NULL,
                        workDir.empty() ? NULL : workDir.c_str(), &si, &pi)) {
        log_line("[ludashi-launcher] installscript: CreateProcess failed for %s (GLE=%lu)",
                 cmd.c_str(), GetLastError());
        return RedistInstallResult::FAILED;
    }
    DWORD wait = WaitForSingleObject(pi.hProcess, 180000);
    DWORD exitCode = 0;
    if (wait == WAIT_TIMEOUT) {
        TerminateProcess(pi.hProcess, 1);
        CloseHandle(pi.hThread);
        CloseHandle(pi.hProcess);
        return RedistInstallResult::TIMED_OUT;
    }
    GetExitCodeProcess(pi.hProcess, &exitCode);
    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);
    if (exitCodeOut) *exitCodeOut = exitCode;
    if (exitCode == 0 || exitCode == 1638 || exitCode == 3010 || exitCode == 5100) {
        return RedistInstallResult::INSTALLED;
    }
    return RedistInstallResult::FAILED;
}

static void collect_install_scripts_at(const std::filesystem::path& dir,
                                       std::vector<std::filesystem::path>& out,
                                       int depth, bool insideRedist) {
    if (depth > 5) return;
    std::error_code ec;
    std::filesystem::directory_iterator it(dir,
            std::filesystem::directory_options::skip_permission_denied, ec);
    if (ec) return;
    for (const auto& e : it) {
        std::error_code isDirEc;
        if (e.is_directory(isDirEc)) {
            bool redisty = insideRedist || is_redisty_dir_name(e.path().filename().string());
            if (depth == 0 || redisty) {
                collect_install_scripts_at(e.path(), out, depth + 1, redisty);
            }
            continue;
        }
        std::string name = e.path().filename().string();
        for (char& c : name) c = (char) tolower((unsigned char) c);
        if (name.rfind("installscript", 0) == 0 &&
            name.size() > 4 && name.compare(name.size() - 4, 4, ".vdf") == 0) {
            out.push_back(e.path());
        }
    }
}

static void collect_install_scripts(const std::filesystem::path& root,
                                    std::vector<std::filesystem::path>& out) {
    collect_install_scripts_at(root, out, 0, false);
}

static int claim_entry_dirs(const VdfNode& entry, const std::string& scriptInstallDir,
                            std::vector<std::string>& handledDirs) {
    int claimed = 0;
    for (int idx = 1; idx <= 8; ++idx) {
        char pkey[32];
        snprintf(pkey, sizeof(pkey), "process %d", idx);
        const VdfNode* pn = entry.find(pkey);
        if (!pn || pn->value.empty()) break;
        std::string exe = expand_installdir(pn->value, scriptInstallDir);
        std::string parent = std::filesystem::path(exe).parent_path().string();
        if (parent.empty()) continue;
        bool known = false;
        for (const auto& d : handledDirs) {
            if (_stricmp(d.c_str(), parent.c_str()) == 0) { known = true; break; }
        }
        if (!known) { handledDirs.push_back(parent); claimed++; }
    }
    return claimed;
}

void run_install_scripts(const char* gameRootDir, std::vector<std::string>& handledDirs) {
    if (!gameRootDir || !*gameRootDir) return;
    std::filesystem::path installDir(gameRootDir);
    if (installDir.empty()) return;

    std::vector<std::filesystem::path> scripts;
    collect_install_scripts(installDir, scripts);
    if (scripts.empty()) {
        log_line("[ludashi-launcher] installscript: none found under %s",
                 installDir.string().c_str());
        return;
    }
    log_line("[ludashi-launcher] installscript: %zu script(s) found", scripts.size());

    int ran = 0, already = 0, satisfied = 0, skippedOs = 0, failed = 0;
    for (const auto& scriptPath : scripts) {
        VdfNode root;
        if (!vdf_parse_file(scriptPath, root)) {
            log_line("[ludashi-launcher] installscript: could not parse %s",
                     scriptPath.string().c_str());
            continue;
        }
        const VdfNode* is = root.find("installscript");
        if (!is) continue;
        const VdfNode* rp = is->find("Run Process");
        if (!rp) continue;

        std::string scriptInstallDir = installDir.string();

        for (const auto& kv : rp->children) {
            const std::string& entryName = kv.first;
            const VdfNode& entry = kv.second;
            if (!entry.isBlock) continue;

            if (!install_script_os_ok(entry)) {
                skippedOs++;
                log_line("[ludashi-launcher] installscript: \"%s\" skipped (OS requirement)",
                         entryName.c_str());
                continue;
            }

            const VdfNode* hrk = entry.find("hasrunkey");
            std::string hasRunKey = hrk ? hrk->value : std::string();
            if (!hasRunKey.empty() && hasrunkey_is_set(hasRunKey, entryName)) {
                already++;
                int claimed = claim_entry_dirs(entry, scriptInstallDir, handledDirs);
                log_line("[ludashi-launcher] installscript: \"%s\" already recorded under %s — "
                         "skipping (claimed %d dir(s) so the redist scan will not rerun it)",
                         entryName.c_str(), hasRunKey.c_str(), claimed);
                continue;
            }

            const int vcYear = vc_redist_year(hasRunKey);
            std::string runtimeDir;
            if (vcYear && vc_runtime_present(vcYear, entryName, runtimeDir)) {
                satisfied++;
                int claimed = claim_entry_dirs(entry, scriptInstallDir, handledDirs);
                hasrunkey_mark(hasRunKey, entryName);
                log_line("[ludashi-launcher] installscript: \"%s\" satisfied — the prefix already "
                         "provides the Visual C++ %d runtime in %s; recorded under %s without "
                         "running the installer (claimed %d dir(s))",
                         entryName.c_str(), vcYear, runtimeDir.c_str(), hasRunKey.c_str(),
                         claimed);
                continue;
            }

            bool allOk = true;
            for (int idx = 1; idx <= 8; ++idx) {
                char pkey[32], ckey[32];
                snprintf(pkey, sizeof(pkey), "process %d", idx);
                snprintf(ckey, sizeof(ckey), "command %d", idx);
                const VdfNode* pn = entry.find(pkey);
                if (!pn || pn->value.empty()) break;
                const VdfNode* cn = entry.find(ckey);

                std::string exe = expand_installdir(pn->value, scriptInstallDir);
                std::string args = cn ? expand_installdir(cn->value, scriptInstallDir) : std::string();

                if (GetFileAttributesA(exe.c_str()) == INVALID_FILE_ATTRIBUTES) {
                    log_line("[ludashi-launcher] installscript: \"%s\" %s missing: %s",
                             entryName.c_str(), pkey, exe.c_str());
                    allOk = false;
                    break;
                }

                log_line("[ludashi-launcher] installscript: running \"%s\" %s -> %s %s",
                         entryName.c_str(), pkey, exe.c_str(), args.c_str());
                DWORD exitCode = 0;
                RedistInstallResult rc = run_process_line(exe, args, &exitCode);
                {
                    std::string parent = std::filesystem::path(exe).parent_path().string();
                    bool known = false;
                    for (const auto& d : handledDirs) {
                        if (_stricmp(d.c_str(), parent.c_str()) == 0) { known = true; break; }
                    }
                    if (!known) handledDirs.push_back(parent);
                }
                if (rc == RedistInstallResult::INSTALLED) {
                    log_line("[ludashi-launcher] installscript: \"%s\" %s OK exit=%lu",
                             entryName.c_str(), pkey, (unsigned long) exitCode);
                } else if (rc == RedistInstallResult::TIMED_OUT) {
                    log_line("[ludashi-launcher] installscript: \"%s\" %s timed out after 180s",
                             entryName.c_str(), pkey);
                    allOk = false;
                    break;
                } else {
                    log_line("[ludashi-launcher] installscript: \"%s\" %s FAILED exit=%lu",
                             entryName.c_str(), pkey, (unsigned long) exitCode);
                    allOk = false;
                    break;
                }
            }

            if (allOk) {
                ran++;
                if (!hasRunKey.empty()) {
                    hasrunkey_mark(hasRunKey, entryName);
                    log_line("[ludashi-launcher] installscript: \"%s\" recorded under %s",
                             entryName.c_str(), hasRunKey.c_str());
                }
            } else {
                failed++;
            }
        }
    }
    log_line("[ludashi-launcher] installscript done: ran %d, already-installed %d, "
             "satisfied-by-prefix %d, os-skipped %d, failed %d",
             ran, already, satisfied, skippedOs, failed);
}

void scan_and_install_redists(const char* gameRootDir,
                                    const std::vector<std::string>& handledDirs) {
    if (!gameRootDir || !*gameRootDir) return;
    auto installers = collect_redist_installers(std::filesystem::path(gameRootDir));
    if (installers.empty()) {
        log_line("[ludashi-launcher] redist scan: none found");
        return;
    }

    std::vector<std::string> marker;
    load_installed_redists(marker);

    int installed = 0, skipped = 0, satisfied = 0, failedMarked = 0, timedOut = 0;
    for (const auto& installer : installers) {
        std::string abs = installer.string();
        if (marker_contains(marker, abs)) {
            skipped++;
            continue;
        }
        std::string parent = installer.parent_path().string();
        bool handledByScript = false;
        for (const auto& d : handledDirs) {
            if (_stricmp(d.c_str(), parent.c_str()) == 0) { handledByScript = true; break; }
        }
        if (handledByScript) {
            skipped++;
            log_line("[ludashi-launcher] redist scan: %s skipped — an installscript entry already "
                     "ran in %s", installer.filename().string().c_str(), parent.c_str());
            continue;
        }
        {
            const std::string fname = installer.filename().string();
            if (is_vc_redist_installer_name(fname)) {
                int year = vc_redist_year(abs);
                std::string lowerName = fname;
                for (char& c : lowerName) c = (char) tolower((unsigned char) c);
                if (!year && lowerName.find("vc_redist") != std::string::npos) year = 2015;
                std::string runtimeDir;
                if (year && vc_runtime_present(year, fname, runtimeDir)) {
                    marker.push_back(abs);
                    satisfied++;
                    log_line("[ludashi-launcher] redist scan: %s satisfied — the prefix already "
                             "provides the Visual C++ %d runtime in %s; marking done without "
                             "running it", fname.c_str(), year, runtimeDir.c_str());
                    continue;
                }
            }
        }
        DWORD exitCode = 0;
        log_line("[ludashi-launcher] redist install: %s%s",
                 installer.filename().string().c_str(),
                 redist_silent_args(installer).c_str());
        RedistInstallResult rc = run_redist_installer(installer, &exitCode);
        if (rc == RedistInstallResult::INSTALLED) {
            marker.push_back(abs);
            installed++;
            log_line("[ludashi-launcher] redist install: %s OK exit=%lu",
                     installer.filename().string().c_str(),
                     (unsigned long) exitCode);
        } else if (rc == RedistInstallResult::TIMED_OUT) {
            marker.push_back(abs);
            timedOut++;
            log_line("[ludashi-launcher] redist install: %s timed out — marking done "
                     "to avoid repeat hangs", installer.filename().string().c_str());
        } else {
            if (exitCode == 1638 || exitCode == 1603 || exitCode == 5100) {
                marker.push_back(abs);
                failedMarked++;
                log_line("[ludashi-launcher] redist install: %s exit=%lu — marking "
                         "done (already installed / not applicable)",
                         installer.filename().string().c_str(),
                         (unsigned long) exitCode);
            } else {
                log_line("[ludashi-launcher] redist install: %s FAILED exit=%lu",
                         installer.filename().string().c_str(),
                         (unsigned long) exitCode);
            }
        }
    }
    save_installed_redists(marker);
    log_line("[ludashi-launcher] redist scan done: installed %d, skipped %d, "
             "satisfied-by-prefix %d, failed-marked %d, timed-out-unmarked %d (of %zu total)",
             installed, skipped, satisfied, failedMarked, timedOut, installers.size());
}

