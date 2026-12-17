package com.winlator.cmod.runtime

import com.winlator.cmod.core.ProcessHelper
import java.io.File
import java.util.concurrent.CompletableFuture

/**
 * Instance-scoped handle for a launched guest Wine/Box64/FEXCore session.
 * Replaces global static `GuestProgramLauncherComponent.pid` with per-session
 * lifecycle, signal control, exit status observation, and clean thread teardown.
 */
interface SubreaperSessionHandle : AutoCloseable {
    val pid: Int
    val isAlive: Boolean
    val exitCode: Int?
    val exitFuture: CompletableFuture<Int>

    fun addExitListener(listener: (Int) -> Unit)
    fun awaitExit(timeoutMs: Long): Int?
    fun suspend()
    fun resume()
    fun terminateGracefully(timeoutMs: Long = 2500L): Int?
    fun killNow()
    override fun close()
}

/**
 * Process signal abstraction so session suspend/resume/termination ordering can be
 * verified deterministically on JVM without Android /proc or POSIX signals.
 */
interface ProcessSignaler {
    fun sendSignal(pid: Int, signal: Int)
    fun pauseWineProcessTree(rootPid: Int)
    fun resumeWineProcessTree(rootPid: Int)

    companion object {
        const val SIGKILL = 9
        const val SIGTERM = 15
        const val SIGCONT = 18
        const val SIGSTOP = 19
    }
}

/**
 * Default Android implementation delegating to [android.os.Process.sendSignal] and
 * `/proc` Wine process partitioning (pauses Wine clients before `wineserver`, resumes
 * `wineserver` before clients, and always keeps `libsubreaper` awake).
 */
object AndroidProcessSignaler : ProcessSignaler {
    override fun sendSignal(pid: Int, signal: Int) {
        if (pid <= 0) return
        android.os.Process.sendSignal(pid, signal)
    }

    override fun pauseWineProcessTree(rootPid: Int) {
        val (clients, servers) = partitionWinePids(rootPid)
        for (pid in clients) sendSignal(pid, ProcessSignaler.SIGSTOP)
        for (pid in servers) sendSignal(pid, ProcessSignaler.SIGSTOP)
    }

    override fun resumeWineProcessTree(rootPid: Int) {
        val (clients, servers) = partitionWinePids(rootPid)
        for (pid in servers) sendSignal(pid, ProcessSignaler.SIGCONT)
        for (pid in clients) sendSignal(pid, ProcessSignaler.SIGCONT)
    }

    private fun partitionWinePids(rootPid: Int): Pair<List<Int>, List<Int>> {
        val clients = ArrayList<Int>()
        val servers = ArrayList<Int>()
        val proc = File("/proc")
        for (pidStr in ProcessHelper.listRunningWineProcesses()) {
            val pid = pidStr.toIntOrNull() ?: continue
            val cmd = runCatching {
                File(proc, "$pid/cmdline").readBytes()
                    .map { b -> if (b.toInt() == 0) ' ' else b.toInt().toChar() }
                    .joinToString("")
            }.getOrDefault("")
            val stat = runCatching { File(proc, "$pid/stat").readText() }.getOrDefault("")
            val haystack = "$stat $cmd".lowercase(java.util.Locale.ROOT)
            if (haystack.contains("libsubreaper")) continue
            if (haystack.contains("wineserver")) servers.add(pid) else clients.add(pid)
        }
        if (clients.isEmpty() && servers.isEmpty() && rootPid > 0) {
            clients.add(rootPid)
        }
        return clients to servers
    }
}
