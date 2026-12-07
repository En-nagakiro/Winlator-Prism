package com.winlator.cmod.runtime

import com.winlator.cmod.core.EnvironmentManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SubreaperSessionLauncherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class RecordingSignaler : ProcessSignaler {
        val events = CopyOnWriteArrayList<String>()

        override fun sendSignal(pid: Int, signal: Int) {
            events.add("signal:$pid:$signal")
        }

        override fun pauseWineProcessTree(rootPid: Int) {
            events.add("pause:$rootPid")
        }

        override fun resumeWineProcessTree(rootPid: Int) {
            events.add("resume:$rootPid")
        }
    }

    private class FakeProcess(
        val fakePid: Int,
        stdoutText: String = "",
        stderrText: String = "",
        private val ignoreGracefulDestroy: Boolean = false,
        private val exitOnComplete: Int = 0,
    ) : Process() {
        // Reflection-compatible pid field for extractPid fallback testing.
        @Suppress("unused")
        private val pid: Int = fakePid
        private val finished = CountDownLatch(1)
        private val alive = AtomicBoolean(true)
        private val finalCode = AtomicInteger(exitOnComplete)
        private val stdout = ByteArrayInputStream(stdoutText.toByteArray())
        private val stderr = ByteArrayInputStream(stderrText.toByteArray())
        private val stdin = ByteArrayOutputStream()

        fun completeWith(code: Int) {
            finalCode.set(code)
            alive.set(false)
            finished.countDown()
        }

        override fun getOutputStream(): OutputStream = stdin
        override fun getInputStream(): InputStream = stdout
        override fun getErrorStream(): InputStream = stderr

        override fun waitFor(): Int {
            finished.await()
            return finalCode.get()
        }

        override fun exitValue(): Int {
            if (alive.get()) throw IllegalThreadStateException("still running")
            return finalCode.get()
        }

        override fun isAlive(): Boolean = alive.get()

        override fun destroy() {
            if (!ignoreGracefulDestroy) {
                completeWith(143)
            }
        }

        override fun destroyForcibly(): Process {
            completeWith(137)
            return this
        }
    }

    private fun testSpec(argv: List<String>, env: Map<String, String> = emptyMap()): RuntimeLaunchSpec {
        val dir = tempFolder.root
        return RuntimeLaunchSpec(
            workingDir = dir,
            argv = argv,
            subreaperPath = null,
            env = env,
            registryOps = emptyList(),
            preloadStaging = emptyList(),
            runtimeArchives = emptyList(),
            staleLockDir = dir,
            neutralEventFile = File(dir, "event0"),
            userRegFile = File(dir, "user.reg"),
            bindingPaths = emptyList(),
        )
    }

    @Test
    fun realSubprocessPassesStructuredArgvAndIsolatedEnvWithoutMutatingEnvironmentManager() {
        val javaHome = System.getProperty("java.home")
        val exeName = if (File.separatorChar == '\\') "java.exe" else "java"
        val javaBin = File(File(javaHome, "bin"), exeName).absolutePath
        assertTrue("Expected JVM binary at $javaBin", File(javaBin).isFile)

        // Seed EnvironmentManager with sentinel to prove launcher never mutates global static state.
        EnvironmentManager.setEnvVars(arrayOf("GLOBAL_SENTINEL=unchanged"))

        val capturedLines = CopyOnWriteArrayList<String>()
        val launcher = SubreaperSessionLauncher(
            signaler = RecordingSignaler(),
            outputListener = { line -> capturedLines.add(line) },
        )

        val exitCallbackCode = AtomicInteger(-999)
        val callbackLatch = CountDownLatch(1)
        val spec = testSpec(
            argv = listOf(javaBin, "-version"),
            env = mapOf("PRISM_SESSION_ISOLATED_VAR" to "session_only_value"),
        )

        val handle = launcher.launch(spec) { code ->
            exitCallbackCode.set(code)
            callbackLatch.countDown()
        }

        handle.use { session ->
            assertTrue("Expected positive OS PID, got ${session.pid}", session.pid > 0)
            val exitCode = session.awaitExit(10_000L)
            assertEquals(0, exitCode)
            assertEquals(0, session.exitCode)
            assertTrue(callbackLatch.await(5, TimeUnit.SECONDS))
            assertEquals(0, exitCallbackCode.get())
            assertFalse(session.isAlive)
        }

        // Output was captured cleanly and EnvironmentManager was never touched.
        assertTrue("Expected java -version output", capturedLines.isNotEmpty())
        assertEquals("unchanged", EnvironmentManager.getEnvVars()["GLOBAL_SENTINEL"])
        assertFalse(EnvironmentManager.getEnvVars().containsKey("PRISM_SESSION_ISOLATED_VAR"))

        // Verify zero leaked prism-session-* threads remain alive after close().
        val leaked = Thread.getAllStackTraces().keys.filter {
            it.isAlive && it.name.startsWith("prism-session-")
        }
        assertTrue("Leaked session threads found: $leaked", leaked.isEmpty())
    }

    @Test
    fun concurrentSessionsAreInstanceScopedWithIndependentPidsAndSignals() {
        val signaler = RecordingSignaler()
        val fake1 = FakeProcess(fakePid = 1001, stdoutText = "s1-line\n")
        val fake2 = FakeProcess(fakePid = 2002, stdoutText = "s2-line\n", ignoreGracefulDestroy = true)
        val queue = ArrayDeque(listOf(fake1, fake2))
        val lines = CopyOnWriteArrayList<String>()

        val launcher = SubreaperSessionLauncher(
            signaler = signaler,
            outputListener = { lines.add(it) },
            processFactory = { queue.removeFirst() },
        )

        val h1 = launcher.launch(testSpec(listOf("/usr/bin/wine", "game 1.exe")))
        val h2 = launcher.launch(testSpec(listOf("/usr/bin/wine", "game 2.exe")))

        assertEquals(1001, h1.pid)
        assertEquals(2002, h2.pid)
        assertNotEquals(h1.pid, h2.pid)
        assertTrue(h1.isAlive)
        assertTrue(h2.isAlive)

        h1.suspend()
        h1.resume()
        assertEquals(listOf("pause:1001", "resume:1001"), signaler.events.toList())

        // Graceful exit on h1 via SIGTERM
        val code1 = h1.terminateGracefully(500L)
        assertEquals(143, code1)
        assertFalse(h1.isAlive)
        assertTrue("h2 must stay unaffected when h1 terminates", h2.isAlive)

        // Late exit listener on already-exited handle fires immediately.
        val lateCode = AtomicInteger(-1)
        h1.addExitListener { lateCode.set(it) }
        assertEquals(143, lateCode.get())

        // h2 ignores SIGTERM and must escalate to SIGKILL.
        val code2 = h2.terminateGracefully(80L)
        assertNotNull(code2)
        assertEquals(137, code2)
        assertTrue(signaler.events.contains("signal:2002:${ProcessSignaler.SIGTERM}"))
        assertTrue(signaler.events.contains("signal:2002:${ProcessSignaler.SIGKILL}"))

        h1.close()
        h2.close()
        assertTrue(lines.contains("s1-line"))
        assertTrue(lines.contains("s2-line"))
    }

    @Test
    fun addExitListenerFiresExactlyOnceUnderConcurrentExitRace() {
        val iterations = 150
        val listenersPerRound = 6
        for (round in 0 until iterations) {
            val fake = FakeProcess(fakePid = 5000 + round)
            val launcher = SubreaperSessionLauncher(
                signaler = RecordingSignaler(),
                outputListener = null,
                processFactory = { fake },
            )
            val handle = launcher.launch(testSpec(listOf("/usr/bin/wine", "race.exe")))

            val startGate = CountDownLatch(1)
            val allDelivered = CountDownLatch(listenersPerRound)
            val counts = Array(listenersPerRound) { AtomicInteger(0) }
            val receivedCodes = Array(listenersPerRound) { AtomicInteger(-1) }
            val threads = ArrayList<Thread>(listenersPerRound + 1)

            for (i in 0 until listenersPerRound) {
                val t = Thread({
                    startGate.await()
                    handle.addExitListener { code ->
                        counts[i].incrementAndGet()
                        receivedCodes[i].set(code)
                        allDelivered.countDown()
                    }
                }, "test-race-reg-$round-$i")
                threads.add(t)
                t.start()
            }

            val completer = Thread({
                startGate.await()
                fake.completeWith(42)
            }, "test-race-exit-$round")
            threads.add(completer)
            completer.start()

            startGate.countDown()
            for (t in threads) t.join(5_000L)
            assertTrue("All listeners should deliver in round $round", allDelivered.await(5, TimeUnit.SECONDS))
            assertEquals(42, handle.awaitExit(5_000L))
            handle.close()

            for (i in 0 until listenersPerRound) {
                assertEquals("Listener $i in round $round must fire exactly once", 1, counts[i].get())
                assertEquals(42, receivedCodes[i].get())
            }
        }
    }
}
