package com.winlator.cmod.runtime

import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Instance-scoped guest process launcher executing structured [RuntimeLaunchSpec] commands.
 *
 * Eliminates legacy [com.winlator.cmod.core.ProcessHelper] hazards:
 * - Zero global static `EnvironmentManager` mutation (env is applied directly to each [ProcessBuilder]).
 * - Zero global static `pid` (each launch returns an isolated [SubreaperSessionHandle]).
 * - Structured `List<String>` argv (no fragile `splitCommand(String)` round-trip).
 * - Clean named daemon threads drained on EOF/close (zero leaked `Executors.newSingleThreadExecutor()`).
 */
class SubreaperSessionLauncher @JvmOverloads constructor(
    private val signaler: ProcessSignaler = AndroidProcessSignaler,
    private val outputListener: ((String) -> Unit)? = null,
    private val processFactory: (RuntimeLaunchSpec) -> Process = { spec -> startProcess(spec, outputListener != null) },
) {

    fun launch(
        spec: RuntimeLaunchSpec,
        onExit: ((Int) -> Unit)? = null,
    ): SubreaperSessionHandle {
        require(spec.argv.isNotEmpty()) { "RuntimeLaunchSpec.argv must not be empty" }
        val process = processFactory(spec)
        val pid = extractPid(process)
        val handle = ManagedSessionHandle(
            pid = pid,
            process = process,
            signaler = signaler,
            outputListener = outputListener,
        )
        if (onExit != null) {
            handle.addExitListener(onExit)
        }
        handle.startWatchers()
        return handle
    }

    private class ManagedSessionHandle(
        override val pid: Int,
        private val process: Process,
        private val signaler: ProcessSignaler,
        private val outputListener: ((String) -> Unit)?,
    ) : SubreaperSessionHandle {

        private val exitLock = Any()
        @Volatile
        private var exitCodeValue: Int? = null
        private val closed = AtomicBoolean(false)
        private val listeners = ArrayList<(Int) -> Unit>()
        private val drainThreads = CopyOnWriteArrayList<Thread>()
        private val workerThreads = CopyOnWriteArrayList<Thread>()

        override val exitFuture: CompletableFuture<Int> = CompletableFuture()

        override val isAlive: Boolean
            get() = exitCodeValue == null && runCatching { process.isAlive }.getOrDefault(false)

        override val exitCode: Int?
            get() = exitCodeValue

        fun startWatchers() {
            val listener = outputListener
            if (listener != null) {
                val stdoutThread = spawnDrainThread("prism-session-stdout-$pid", process.inputStream, listener)
                val stderrThread = spawnDrainThread("prism-session-stderr-$pid", process.errorStream, listener)
                drainThreads.add(stdoutThread)
                drainThreads.add(stderrThread)
                workerThreads.add(stdoutThread)
                workerThreads.add(stderrThread)
            }
            val waitThread = Thread({
                val code = try {
                    process.waitFor()
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    if (runCatching { process.isAlive }.getOrDefault(false)) -1 else runCatching { process.exitValue() }.getOrDefault(-1)
                }
                // Give stdout/stderr drain threads a short bounded grace window to flush final
                // crash lines before exit listeners snapshot PrismGuestOutputTail.
                val deadlineMs = System.currentTimeMillis() + 80L
                for (t in drainThreads) {
                    val remaining = deadlineMs - System.currentTimeMillis()
                    if (remaining <= 0L) break
                    if (t.isAlive && t !== Thread.currentThread()) {
                        runCatching { t.join(remaining) }
                    }
                }
                publishExit(code)
            }, "prism-session-wait-$pid").apply {
                isDaemon = true
            }
            workerThreads.add(waitThread)
            waitThread.start()
        }

        private fun spawnDrainThread(
            name: String,
            stream: InputStream,
            listener: (String) -> Unit,
        ): Thread {
            val thread = Thread({
                try {
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                        var line = reader.readLine()
                        while (line != null && !closed.get()) {
                            runCatching { listener(line) }
                            line = reader.readLine()
                        }
                    }
                } catch (_: Exception) {
                    // Stream closed on process exit or handle teardown.
                }
            }, name).apply {
                isDaemon = true
            }
            thread.start()
            return thread
        }

        private fun publishExit(code: Int) {
            val toNotify: List<(Int) -> Unit>
            synchronized(exitLock) {
                if (exitCodeValue != null) return
                exitCodeValue = code
                toNotify = ArrayList(listeners)
                listeners.clear()
            }
            exitFuture.complete(code)
            for (listener in toNotify) {
                runCatching { listener(code) }
            }
        }

        override fun addExitListener(listener: (Int) -> Unit) {
            val alreadyExited: Int?
            synchronized(exitLock) {
                alreadyExited = exitCodeValue
                if (alreadyExited == null) {
                    listeners.add(listener)
                }
            }
            if (alreadyExited != null) {
                runCatching { listener(alreadyExited) }
            }
        }

        override fun awaitExit(timeoutMs: Long): Int? {
            if (timeoutMs <= 0L) return exitCodeValue
            return try {
                exitFuture.get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                null
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                exitCodeValue
            } catch (_: Exception) {
                exitCodeValue
            }
        }

        override fun suspend() {
            if (isAlive) {
                signaler.pauseWineProcessTree(pid)
            }
        }

        override fun resume() {
            if (isAlive) {
                signaler.resumeWineProcessTree(pid)
            }
        }

        override fun terminateGracefully(timeoutMs: Long): Int? {
            if (!isAlive) return exitCodeValue
            if (pid > 0) {
                runCatching { signaler.sendSignal(pid, ProcessSignaler.SIGTERM) }
            }
            runCatching { process.destroy() }
            val exited = awaitExit(timeoutMs.coerceAtLeast(1L))
            if (exited != null) return exited
            killNow()
            return awaitExit(500L)
        }

        override fun killNow() {
            if (pid > 0) {
                runCatching { signaler.sendSignal(pid, ProcessSignaler.SIGKILL) }
            }
            runCatching { process.destroyForcibly() }
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            runCatching { process.outputStream.close() }
            for (thread in workerThreads) {
                if (thread.isAlive && thread !== Thread.currentThread()) {
                    runCatching { thread.join(250L) }
                    if (thread.isAlive) {
                        thread.interrupt()
                    }
                }
            }
            workerThreads.clear()
        }
    }

    companion object {
        @JvmStatic
        internal fun startProcess(spec: RuntimeLaunchSpec, captureOutput: Boolean): Process {
            val pb = ProcessBuilder(spec.argv)
            if (spec.workingDir.isDirectory) {
                pb.directory(spec.workingDir)
            }
            pb.environment().putAll(spec.env)
            if (!captureOutput) {
                val devNull = File(if (File.separatorChar == '\\') "NUL" else "/dev/null")
                pb.redirectOutput(devNull)
                pb.redirectError(devNull)
            }
            return pb.start()
        }

        @JvmStatic
        internal fun extractPid(process: Process): Int {
            // Prefer Java 9+ Process.pid() (supported on Android 14+ and modern JVMs),
            // falling back to reflection on older ART UNIXProcess implementations.
            runCatching {
                val pidMethod = Process::class.java.getMethod("pid")
                val value = (pidMethod.invoke(process) as? Number)?.toInt()
                if (value != null && value > 0) return value
            }
            return runCatching {
                val field = process.javaClass.getDeclaredField("pid")
                field.isAccessible = true
                val value = field.getInt(process)
                field.isAccessible = false
                value
            }.getOrDefault(-1)
        }
    }
}
