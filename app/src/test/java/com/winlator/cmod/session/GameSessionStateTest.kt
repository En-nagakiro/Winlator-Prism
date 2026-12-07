package com.winlator.cmod.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class GameSessionStateTest {

    @Test
    fun followsExpectedLifecycleTransitionsAndPreservesFirstFrameAcrossPause() {
        val fsm = GameSessionStateMachine()
        assertEquals(GameSessionState.Initializing, fsm.current)
        assertFalse(fsm.isStopping())
        assertFalse(fsm.isFirstFrameMapped())

        fsm.onStage(BootStage.PREPARE_ENV)
        assertEquals(GameSessionState.ExtractingAssets(BootStage.PREPARE_ENV), fsm.current)

        fsm.onStage(BootStage.LOAD_DRIVER)
        assertEquals(GameSessionState.ExtractingAssets(BootStage.LOAD_DRIVER), fsm.current)

        fsm.onStage(BootStage.START_WINDOW)
        assertEquals(GameSessionState.Booting, fsm.current)

        fsm.onRunning()
        assertEquals(GameSessionState.Running(firstFrameMapped = false), fsm.current)

        fsm.onFirstFrameMapped()
        assertTrue(fsm.isFirstFrameMapped())
        assertEquals(GameSessionState.Running(firstFrameMapped = true), fsm.current)

        fsm.onPaused()
        assertEquals(GameSessionState.Paused, fsm.current)

        fsm.onResumed()
        assertEquals(GameSessionState.Running(firstFrameMapped = true), fsm.current)

        assertTrue(fsm.tryBeginStop(ExitReason.USER_EXIT, 0))
        assertTrue(fsm.isStopping())
        assertEquals(GameSessionState.Stopping(ExitReason.USER_EXIT, 0), fsm.current)

        // Post-stop transitions must be ignored.
        fsm.onRunning(mapped = true)
        fsm.onPaused()
        fsm.onCrash("late error", recoverable = false)
        assertEquals(GameSessionState.Stopping(ExitReason.USER_EXIT, 0), fsm.current)
        assertFalse(fsm.tryBeginStop(ExitReason.ABNORMAL_DESTROY))
    }

    @Test
    fun crashBeforeStopRecordsCrashedStateThenAllowsSingleStop() {
        val fsm = GameSessionStateMachine()
        fsm.onBooting()
        fsm.onCrash("Vulkan init failed", recoverable = true)
        assertEquals(GameSessionState.Crashed("Vulkan init failed", recoverable = true), fsm.current)
        assertFalse(fsm.isStopping())

        assertTrue(fsm.tryBeginStop(ExitReason.LAUNCH_FAILURE, -1))
        assertEquals(GameSessionState.Stopping(ExitReason.LAUNCH_FAILURE, -1), fsm.current)
    }

    @Test
    fun concurrentTryBeginStopAllowsStrictlyOneWinner() {
        val fsm = GameSessionStateMachine()
        val threads = 8
        val executor = Executors.newFixedThreadPool(threads)
        val startGate = CountDownLatch(1)
        val doneGate = CountDownLatch(threads)
        val winners = AtomicInteger(0)

        try {
            val reasons = ExitReason.values()
            for (i in 0 until threads) {
                val reason = reasons[i % reasons.size]
                executor.execute {
                    try {
                        startGate.await(5, TimeUnit.SECONDS)
                        if (fsm.tryBeginStop(reason, i)) {
                            winners.incrementAndGet()
                        }
                    } finally {
                        doneGate.countDown()
                    }
                }
            }
            startGate.countDown()
            assertTrue(doneGate.await(5, TimeUnit.SECONDS))
            assertEquals(1, winners.get())
            assertTrue(fsm.isStopping())
            assertTrue(fsm.current is GameSessionState.Stopping)
        } finally {
            executor.shutdownNow()
        }
    }
}
