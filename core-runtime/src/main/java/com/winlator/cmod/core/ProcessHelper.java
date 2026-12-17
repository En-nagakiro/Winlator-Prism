package com.winlator.cmod.core;

import android.os.Process;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public abstract class ProcessHelper {
    public static volatile boolean PRINT_DEBUG = false;
    private static final ArrayList<Callback<String>> debugCallbacks = new ArrayList<>();
    private static volatile String nativeLibDir = null;
    private static final byte SIGCONT = 18;
    private static final byte SIGSTOP = 19;
    private static final byte SIGTERM = 15;
    private static final byte SIGKILL = 9;

    public static void initNativeLibDir(String dir) {
        if (dir != null && !dir.isEmpty()) {
            nativeLibDir = dir;
        }
    }

    public static String getSubreaperPath() {
        String dir = nativeLibDir;
        if (dir == null || dir.isEmpty()) return null;
        File subreaper = new File(dir, "libsubreaper.so");
        return (subreaper.isFile() && subreaper.canExecute()) ? subreaper.getAbsolutePath() : null;
    }

    public static boolean isSubreaperAvailable() {
        return getSubreaperPath() != null;
    }

    private static String[] wrapWithSubreaper(String[] command) {
        if (command == null || command.length == 0) return command;
        String target = command[0];
        if (target == null || !target.startsWith("/")) return command;
        String subreaperPath = getSubreaperPath();
        if (subreaperPath == null || subreaperPath.equals(target)) return command;
        String[] wrapped = new String[command.length + 1];
        wrapped[0] = subreaperPath;
        System.arraycopy(command, 0, wrapped, 1, command.length);
        Log.i("ProcessHelper", "Using Android 15/16 subreaper wrapper: " + subreaperPath);
        return wrapped;
    }

    public static void suspendProcess(int pid) {
        Process.sendSignal(pid, SIGSTOP);
        Log.d("ProcessHelper", "Process suspended with pid: " + pid);
    }

    public static void resumeProcess(int pid) {
        Process.sendSignal(pid, SIGCONT);
        Log.d("ProcessHelper", "Process resumed with pid: " + pid);
    }

    public static void terminateProcess(int pid) {
        Process.sendSignal(pid, SIGTERM);
        Log.d("ProcessHelper", "Process terminated with pid: " + pid);
    }

    public static void killProcess(int pid) {
        Process.sendSignal(pid, SIGKILL);
        Log.d("ProcessHelper", "Process killed with pid: " + pid);
    }

    public static void terminateAllWineProcesses() {
        for (String process : listRunningWineProcesses()) {
            try {
                terminateProcess(Integer.parseInt(process));
            } catch (NumberFormatException ignored) {}
        }
    }

    public static void killAllWineProcesses() {
        for (String process : listRunningWineProcesses()) {
            try {
                killProcess(Integer.parseInt(process));
            } catch (NumberFormatException ignored) {}
        }
    }

    /**
     * Gracefully terminates and reaps running Wine guest processes (and optionally support
     * daemons such as libpulseaudio.so and libsubreaper.so). Always sends SIGKILL to guest
     * processes before any lingering subreaper wrapper so grandchildren are never orphaned
     * to PID 1, and waits a bounded reap window after SIGKILL for socket/FD release.
     *
     * @return true if no matching processes remain alive when the method returns.
     */
    public static boolean terminateAndReapGuestProcesses(
            boolean includeSupportDaemons,
            long graceMs,
            long postKillWaitMs) {
        return terminateAndReapGuestProcesses(
                new File("/proc"),
                safeMyPid(),
                includeSupportDaemons,
                graceMs,
                postKillWaitMs,
                ProcessHelper::terminateProcess,
                ProcessHelper::killProcess);
    }

    static boolean terminateAndReapGuestProcesses(
            File procDir,
            int selfPid,
            boolean includeSupportDaemons,
            long graceMs,
            long postKillWaitMs,
            Callback<Integer> termSender,
            Callback<Integer> killSender) {
        List<ProcEntry> entries = scanGuestProcesses(procDir, selfPid, includeSupportDaemons);
        if (entries.isEmpty()) return true;

        // Signal subreapers first so each wrapper can cleanly SIGTERM/reap its process group,
        // then signal guest processes directly in case any detached via setsid().
        for (ProcEntry entry : entries) {
            if (entry.isSubreaper) termSender.call(entry.pid);
        }
        for (ProcEntry entry : entries) {
            if (!entry.isSubreaper) termSender.call(entry.pid);
        }

        if (waitUntilGone(procDir, selfPid, includeSupportDaemons, graceMs)) {
            return true;
        }

        List<ProcEntry> remaining = scanGuestProcesses(procDir, selfPid, includeSupportDaemons);
        if (remaining.isEmpty()) return true;

        // Kill non-subreaper processes first so subreaper stays alive long enough to reap them.
        boolean killedAnyGuest = false;
        for (ProcEntry entry : remaining) {
            if (!entry.isSubreaper) {
                killSender.call(entry.pid);
                killedAnyGuest = true;
            }
        }

        long firstReapWait = killedAnyGuest ? Math.min(200L, Math.max(0L, postKillWaitMs)) : 0L;
        if (firstReapWait > 0L && waitUntilGone(procDir, selfPid, includeSupportDaemons, firstReapWait)) {
            return true;
        }

        List<ProcEntry> survivors = scanGuestProcesses(procDir, selfPid, includeSupportDaemons);
        if (survivors.isEmpty()) return true;

        for (ProcEntry entry : survivors) {
            if (!entry.isSubreaper) killSender.call(entry.pid);
        }
        for (ProcEntry entry : survivors) {
            if (entry.isSubreaper) killSender.call(entry.pid);
        }

        long remainingWait = Math.max(0L, postKillWaitMs - firstReapWait);
        return waitUntilGone(procDir, selfPid, includeSupportDaemons, remainingWait);
    }

    private static boolean waitUntilGone(
            File procDir,
            int selfPid,
            boolean includeSupportDaemons,
            long timeoutMs) {
        if (scanGuestProcesses(procDir, selfPid, includeSupportDaemons).isEmpty()) {
            return true;
        }
        if (timeoutMs <= 0L) return false;
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        while (System.nanoTime() < deadline) {
            try {
                Thread.sleep(40L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            if (scanGuestProcesses(procDir, selfPid, includeSupportDaemons).isEmpty()) {
                return true;
            }
        }
        return scanGuestProcesses(procDir, selfPid, includeSupportDaemons).isEmpty();
    }

    public static boolean isProcessAlive(int pid) {
        return isProcessAlive(new File("/proc"), pid);
    }

    static boolean isProcessAlive(File procDir, int pid) {
        if (pid <= 0 || procDir == null) return false;
        String pidStr = String.valueOf(pid);
        File pidDir = new File(procDir, pidStr);
        if (!pidDir.isDirectory()) return false;
        String stat = readStatLine(procDir, pidStr);
        if (stat.isEmpty()) return false;
        return !isDeadOrZombieState(parseStatState(stat));
    }

    public static void pauseAllWineProcesses() {
        ArrayList<Integer> clients = new ArrayList<>();
        ArrayList<Integer> servers = new ArrayList<>();
        partitionWineProcessesForSignal(clients, servers);
        // Pause Wine client processes before wineserver so clients do not deadlock mid-IPC.
        for (int pid : clients) suspendProcess(pid);
        for (int pid : servers) suspendProcess(pid);
    }

    public static void resumeAllWineProcesses() {
        ArrayList<Integer> clients = new ArrayList<>();
        ArrayList<Integer> servers = new ArrayList<>();
        partitionWineProcessesForSignal(clients, servers);
        // Resume wineserver before clients so IPC endpoints are awake immediately.
        for (int pid : servers) resumeProcess(pid);
        for (int pid : clients) resumeProcess(pid);
    }

    private static void partitionWineProcessesForSignal(ArrayList<Integer> clients, ArrayList<Integer> servers) {
        File proc = new File("/proc");
        for (String pidStr : listRunningWineProcesses()) {
            try {
                int pid = Integer.parseInt(pidStr);
                String cmd = readCmdline(proc, pidStr);
                String stat = readStatLine(proc, pidStr);
                String haystack = (stat + " " + cmd).toLowerCase(Locale.ROOT);
                // Keep our subreaper wrapper awake to reap children cleanly.
                if (haystack.contains("libsubreaper")) continue;
                if (haystack.contains("wineserver")) servers.add(pid);
                else clients.add(pid);
            } catch (NumberFormatException ignored) {}
        }
    }

    public static int exec(String command) {
        return exec(command, null);
    }

    public static int exec(String command, String[] envp) {
        return exec(command, envp, null);
    }

    public static int exec(String command, String[] envp, File workingDir) {
        return exec(command, envp, workingDir, null);
    }

    public static int exec(String command, String[] envp, File workingDir, Callback<Integer> terminationCallback) {
        logD("cmd: " + command);

        int pid = -1;
        boolean waitThreadStarted = false;
        try {
            String[] splitCommand = wrapWithSubreaper(splitCommand(command));
            ProcessBuilder pb = new ProcessBuilder(splitCommand);
            if (workingDir != null) pb.directory(workingDir);
            if (envp != null && envp.length > 0) {
                Map<String, String> localEnv = new LinkedHashMap<>(envp.length);
                for (String entry : envp) {
                    if (entry == null) continue;
                    int eq = entry.indexOf('=');
                    if (eq > 0) {
                        localEnv.put(entry.substring(0, eq), entry.substring(eq + 1));
                    }
                }
                pb.environment().putAll(localEnv);
            }
            boolean captureDebug = hasDebugCallbacks();
            if (!captureDebug) {
                File nullFile = new File(File.separatorChar == '\\' ? "NUL" : "/dev/null");
                pb.redirectError(nullFile);
                pb.redirectOutput(nullFile);
            }
            java.lang.Process process = pb.start();
            pid = extractProcessPid(process);
            logD("Process started with pid: " + pid);

            if (captureDebug) {
                createDebugThread(pid, "stdout", process.getInputStream());
                createDebugThread(pid, "stderr", process.getErrorStream());
            }

            if (terminationCallback != null) {
                createWaitForThread(pid, process, terminationCallback);
                waitThreadStarted = true;
            }
        }
        catch (Exception e) {
            logE("Error executing command: " + command, e);
            if (terminationCallback != null && !waitThreadStarted) {
                terminationCallback.call(-1);
            }
        }
        return pid;
    }

    private static int extractProcessPid(java.lang.Process process) {
        try {
            Method pidMethod = java.lang.Process.class.getMethod("pid");
            Object value = pidMethod.invoke(process);
            if (value instanceof Number) {
                int p = ((Number) value).intValue();
                if (p > 0) return p;
            }
        } catch (Throwable ignored) {}
        try {
            Field pidField = process.getClass().getDeclaredField("pid");
            pidField.setAccessible(true);
            int p = pidField.getInt(process);
            pidField.setAccessible(false);
            return p;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static void createDebugThread(int pid, String streamName, final InputStream inputStream) {
        Thread thread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    dispatchDebugLine(line);
                }
            }
            catch (IOException e) {
                logE("Error in debug thread", e);
            }
        }, "prism-proc-" + streamName + "-" + pid);
        thread.setDaemon(true);
        thread.start();
    }

    private static void createWaitForThread(int pid, java.lang.Process process, final Callback<Integer> terminationCallback) {
        Thread thread = new Thread(() -> {
            try {
                int status = process.waitFor();
                terminationCallback.call(status);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                logE("Error waiting for process termination", e);
            }
        }, "prism-proc-wait-" + pid);
        thread.setDaemon(true);
        thread.start();
    }

    public static boolean hasDebugCallbacks() {
        synchronized (debugCallbacks) {
            return !debugCallbacks.isEmpty();
        }
    }

    public static void dispatchDebugLine(String line) {
        if (PRINT_DEBUG) System.out.println(line);
        ArrayList<Callback<String>> snapshot;
        synchronized (debugCallbacks) {
            if (debugCallbacks.isEmpty()) return;
            snapshot = new ArrayList<>(debugCallbacks);
        }
        for (Callback<String> callback : snapshot) {
            callback.call(line);
        }
    }

    private static void logD(String message) {
        try { Log.d("ProcessHelper", message); }
        catch (RuntimeException ignored) {}
    }

    private static void logE(String message, Throwable error) {
        try { Log.e("ProcessHelper", message, error); }
        catch (RuntimeException ignored) {}
    }

    public static void removeAllDebugCallbacks() {
        synchronized (debugCallbacks) {
            debugCallbacks.clear();
            logD("All debug callbacks removed");
        }
    }

    public static void addDebugCallback(Callback<String> callback) {
        synchronized (debugCallbacks) {
            if (!debugCallbacks.contains(callback)) debugCallbacks.add(callback);
            logD("Added debug callback: " + callback.toString());
        }
    }

    public static void removeDebugCallback(Callback<String> callback) {
        synchronized (debugCallbacks) {
            debugCallbacks.remove(callback);
            logD("Removed debug callback: " + callback.toString());
        }
    }

    public static String[] splitCommand(String command) {
        ArrayList<String> result = new ArrayList<>();
        boolean startedQuotes = false;
        String value = "";
        char currChar, nextChar;
        for (int i = 0, count = command.length(); i < count; i++) {
            currChar = command.charAt(i);

            if (startedQuotes) {
                if (currChar == '"') {
                    startedQuotes = false;
                    if (!value.isEmpty()) {
                        value += '"';
                        result.add(value);
                        value = "";
                    }
                }
                else value += currChar;
            }
            else if (currChar == '"') {
                startedQuotes = true;
                value += '"';
            }
            else {
                nextChar = i < count-1 ? command.charAt(i+1) : '\0';
                if (currChar == ' ' || (currChar == '\\' && nextChar == ' ')) {
                    if (currChar == '\\') {
                        value += ' ';
                        i++;
                    }
                    else if (!value.isEmpty()) {
                        result.add(value);
                        value = "";
                    }
                }
                else {
                    value += currChar;
                    if (i == count-1) {
                        result.add(value);
                        value = "";
                    }
                }
            }
        }

        return result.toArray(new String[0]);
    }

    public static String getAffinityMaskAsHexString(String cpuList) {
        String[] values = cpuList.split(",");
        int affinityMask = 0;
        for (String value : values) {
            byte index = Byte.parseByte(value);
            affinityMask |= (int)Math.pow(2, index);
        }
        return Integer.toHexString(affinityMask);
    }

    public static int getAffinityMask(String cpuList) {
        if (cpuList == null || cpuList.isEmpty()) return 0;
        String[] values = cpuList.split(",");
        int affinityMask = 0;
        for (String value : values) {
            byte index = Byte.parseByte(value);
            affinityMask |= (int)Math.pow(2, index);
        }
        return affinityMask;
    }

    public static int getAffinityMask(boolean[] cpuList) {
        int affinityMask = 0;
        for (int i = 0; i < cpuList.length; i++) {
            if (cpuList[i]) affinityMask |= (int)Math.pow(2, i);
        }
        return affinityMask;
    }

    public static int getAffinityMask(int from, int to) {
        int affinityMask = 0;
        for (int i = from; i < to; i++) affinityMask |= (int)Math.pow(2, i);
        return affinityMask;
    }

    static final class ProcEntry {
        final int pid;
        final boolean isSubreaper;
        final boolean isPulseAudio;

        ProcEntry(int pid, boolean isSubreaper, boolean isPulseAudio) {
            this.pid = pid;
            this.isSubreaper = isSubreaper;
            this.isPulseAudio = isPulseAudio;
        }
    }

    private static int safeMyPid() {
        try {
            return Process.myPid();
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public static ArrayList<String> listRunningWineProcesses() {
        return listRunningWineProcesses(new File("/proc"), safeMyPid());
    }

    public static ArrayList<String> listRunningGuestSupportProcesses() {
        return listRunningGuestSupportProcesses(new File("/proc"), safeMyPid());
    }

    static ArrayList<String> listRunningWineProcesses(File procDir, int selfPid) {
        ArrayList<String> result = new ArrayList<>();
        for (ProcEntry entry : scanGuestProcesses(procDir, selfPid, false)) {
            result.add(String.valueOf(entry.pid));
        }
        return result;
    }

    static ArrayList<String> listRunningGuestSupportProcesses(File procDir, int selfPid) {
        ArrayList<String> result = new ArrayList<>();
        for (ProcEntry entry : scanGuestProcesses(procDir, selfPid, true)) {
            result.add(String.valueOf(entry.pid));
        }
        return result;
    }

    static List<ProcEntry> scanGuestProcesses(File procDir, int selfPid, boolean includeSupportDaemons) {
        ArrayList<ProcEntry> matched = new ArrayList<>();
        if (procDir == null || !procDir.isDirectory()) return matched;

        String[] allPids = procDir.list(new FilenameFilter() {
            public boolean accept(File dir, String filename) {
                if (filename == null || filename.isEmpty() || !Character.isDigit(filename.charAt(0))) {
                    return false;
                }
                for (int i = 1; i < filename.length(); i++) {
                    if (!Character.isDigit(filename.charAt(i))) return false;
                }
                return new File(dir, filename).isDirectory();
            }
        });
        if (allPids == null) return matched;

        for (String pidStr : allPids) {
            int pid;
            try {
                pid = Integer.parseInt(pidStr);
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (pid <= 0 || pid == selfPid) continue;

            String stat = readStatLine(procDir, pidStr);
            if (!stat.isEmpty() && isDeadOrZombieState(parseStatState(stat))) {
                continue;
            }

            String commLower = parseStatComm(stat).toLowerCase(Locale.ROOT);
            String rawCmdline = readRawCmdline(procDir, pidStr);
            String argv0Lower = extractArgv0(rawCmdline).toLowerCase(Locale.ROOT);
            String cmdlineLower = rawCmdline.replace('\0', ' ').toLowerCase(Locale.ROOT);
            if (commLower.isEmpty() && cmdlineLower.isEmpty()) continue;

            boolean isSubreaper = commLower.startsWith("libsubreaper")
                    || argv0Lower.equals("libsubreaper.so")
                    || argv0Lower.endsWith("/libsubreaper.so");
            boolean isPulseAudio = !isSubreaper && (commLower.contains("pulseaudio")
                    || argv0Lower.equals("libpulseaudio.so")
                    || argv0Lower.endsWith("/libpulseaudio.so"));

            if (isSubreaper || isPulseAudio) {
                if (includeSupportDaemons) {
                    matched.add(new ProcEntry(pid, isSubreaper, isPulseAudio));
                }
                continue;
            }

            if (isWineGuestMatch(commLower, argv0Lower, cmdlineLower)) {
                matched.add(new ProcEntry(pid, false, false));
            }
        }
        return matched;
    }

    static char parseStatState(String statLine) {
        if (statLine == null || statLine.isEmpty()) return '\0';
        int closeParen = statLine.lastIndexOf(')');
        if (closeParen < 0) return '\0';
        for (int i = closeParen + 1; i < statLine.length(); i++) {
            char c = statLine.charAt(i);
            if (!Character.isWhitespace(c)) return c;
        }
        return '\0';
    }

    static String parseStatComm(String statLine) {
        if (statLine == null || statLine.isEmpty()) return "";
        int openParen = statLine.indexOf('(');
        int closeParen = statLine.lastIndexOf(')');
        if (openParen < 0 || closeParen <= openParen) return "";
        return statLine.substring(openParen + 1, closeParen);
    }

    static boolean isDeadOrZombieState(char state) {
        return state == 'Z' || state == 'X' || state == 'x';
    }

    private static String extractArgv0(String rawCmdline) {
        if (rawCmdline == null || rawCmdline.isEmpty()) return "";
        int nul = rawCmdline.indexOf('\0');
        return nul >= 0 ? rawCmdline.substring(0, nul) : rawCmdline.trim();
    }

    private static boolean isWineGuestMatch(String commLower, String argv0Lower, String cmdlineLower) {
        if (commLower.contains("wine") || commLower.contains("exe")) return true;
        if (cmdlineLower.contains("wine") || cmdlineLower.contains("exe")) return true;
        if (commLower.equals("box64") || argv0Lower.equals("box64") || argv0Lower.endsWith("/box64")) return true;
        return commLower.startsWith("fexinterpreter")
                || commLower.startsWith("fexloader")
                || argv0Lower.endsWith("/fexinterpreter")
                || argv0Lower.endsWith("/fexloader");
    }

    private static String readStatLine(File proc, String pid) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(new File(proc, pid + "/stat")), StandardCharsets.UTF_8))) {
            String line = br.readLine();
            return line != null ? line : "";
        }
        catch (IOException e) {
            return "";
        }
    }

    private static String readRawCmdline(File proc, String pid) {
        try (FileInputStream stream = new FileInputStream(new File(proc, pid + "/cmdline"))) {
            byte[] buffer = new byte[4096];
            int total = 0;
            while (total < buffer.length) {
                int count = stream.read(buffer, total, buffer.length - total);
                if (count <= 0) break;
                total += count;
            }
            if (total <= 0) return "";
            return new String(buffer, 0, total, StandardCharsets.UTF_8);
        }
        catch (Exception e) {
            return "";
        }
    }

    private static String readCmdline(File proc, String pid) {
        return readRawCmdline(proc, pid).replace('\0', ' ');
    }

    public static int getProcessAffinityMask(int pid) {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream("/proc/" + pid + "/status")))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("Cpus_allowed:")) {
                    String hex = line.substring("Cpus_allowed:".length()).trim();
                    return (int) Long.parseLong(hex, 16);
                }
            }
        } catch (Exception e) {}
        return 0;
    }

}
