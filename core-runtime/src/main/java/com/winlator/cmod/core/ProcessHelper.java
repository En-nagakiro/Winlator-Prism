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
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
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
            terminateProcess(Integer.parseInt(process));
        }
    }

    public static void killAllWineProcesses() {
        for (String process : listRunningWineProcesses()) {
            killProcess(Integer.parseInt(process));
        }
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
                String haystack = stat + " " + cmd;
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

    public static ArrayList<String> listRunningWineProcesses(){
        File proc = new File("/proc");
        String[] filters = {"wine", "exe"};
        String[] allPids;
        ArrayList<String> filteredPids = new ArrayList<String>();
        List<String> filterList = Arrays.asList(filters);
        allPids = proc.list(new FilenameFilter(){
            public boolean accept(File proc, String filename){
                return new File(proc, filename).isDirectory() && Character.isDigit(filename.charAt(0));
            }
        });
        if (allPids == null) return filteredPids;

        for (int index = 0; index < allPids.length; index++){
            String data = readStatLine(proc, allPids[index]);
            String cmdline = readCmdline(proc, allPids[index]);
            String haystack = data + " " + cmdline;
            for (String filter : filterList) {
                if (haystack.contains(filter)) {
                    filteredPids.add(allPids[index]);
                    break;
                }
            }
        }
        return filteredPids;
    }

    private static String readStatLine(File proc, String pid) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(new File(proc, pid + "/stat"))))) {
            String line = br.readLine();
            return line != null ? line : "";
        }
        catch (IOException e) {
            return "";
        }
    }

    private static String readCmdline(File proc, String pid) {
        try (FileInputStream stream =
                     new FileInputStream(new File(proc, pid + "/cmdline"))) {
            byte[] buffer = new byte[512];
            int count = stream.read(buffer);
            if (count <= 0) return "";

            StringBuilder commandLine = new StringBuilder(count);
            for (int i = 0; i < count; i++)
                commandLine.append(buffer[i] == 0 ? ' ' : (char)buffer[i]);
            return commandLine.toString();
        }
        catch (Exception e) {
            return "";
        }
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
