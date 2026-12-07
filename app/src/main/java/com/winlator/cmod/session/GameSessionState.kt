package com.winlator.cmod.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

enum class BootStage {
    PREPARE_ENV,
    LOAD_DRIVER,
    START_WINDOW,
}

enum class ExitReason {
    USER_EXIT,
    CANCELLED,
    GUEST_EXITED,
    LAUNCH_FAILURE,
    CRASH_RESCUE,
    ABNORMAL_DESTROY,
}

sealed interface GameSessionState {
    data object Initializing : GameSessionState
    data class ExtractingAssets(val stage: BootStage) : GameSessionState
    data object Booting : GameSessionState
    data class Running(val firstFrameMapped: Boolean = false) : GameSessionState
    data object Paused : GameSessionState
    data class Stopping(val reason: ExitReason, val exitCode: Int? = null) : GameSessionState
    data class Crashed(val message: String, val recoverable: Boolean) : GameSessionState
}

/**
 * Thread-safe unidirectional state machine for a single XServerDisplayActivity game session.
 * Guarantees idempotent exit transitions via an atomic CAS guard so concurrent exit/crash/destroy
 * paths can never double-teardown native resources or leases.
 */
class GameSessionStateMachine {
    private val lock = Any()
    private val stoppingGuard = AtomicBoolean(false)
    private val _state = MutableStateFlow<GameSessionState>(GameSessionState.Initializing)
    @Volatile
    private var firstFrameMapped = false

    val state: StateFlow<GameSessionState> = _state.asStateFlow()

    val current: GameSessionState
        get() = _state.value

    fun isStopping(): Boolean = stoppingGuard.get()

    fun isFirstFrameMapped(): Boolean = firstFrameMapped

    fun onStage(stage: BootStage) {
        synchronized(lock) {
            if (isTerminalLocked()) return
            _state.value = when (stage) {
                BootStage.START_WINDOW -> GameSessionState.Booting
                BootStage.PREPARE_ENV, BootStage.LOAD_DRIVER -> GameSessionState.ExtractingAssets(stage)
            }
        }
    }

    fun onBooting() {
        synchronized(lock) {
            if (isTerminalLocked()) return
            _state.value = GameSessionState.Booting
        }
    }

    @JvmOverloads
    fun onRunning(mapped: Boolean = false) {
        synchronized(lock) {
            if (isTerminalLocked()) return
            if (mapped) firstFrameMapped = true
            _state.value = GameSessionState.Running(firstFrameMapped)
        }
    }

    fun onFirstFrameMapped() {
        synchronized(lock) {
            firstFrameMapped = true
            if (isTerminalLocked()) return
            if (_state.value !is GameSessionState.Paused) {
                _state.value = GameSessionState.Running(firstFrameMapped = true)
            }
        }
    }

    fun onPaused() {
        synchronized(lock) {
            if (isTerminalLocked()) return
            _state.value = GameSessionState.Paused
        }
    }

    fun onResumed() {
        synchronized(lock) {
            if (isTerminalLocked()) return
            if (_state.value is GameSessionState.Paused) {
                _state.value = GameSessionState.Running(firstFrameMapped)
            }
        }
    }

    fun onCrash(message: String, recoverable: Boolean) {
        synchronized(lock) {
            if (stoppingGuard.get()) return
            _state.value = GameSessionState.Crashed(message, recoverable)
        }
    }

    @JvmOverloads
    fun tryBeginStop(reason: ExitReason, exitCode: Int? = null): Boolean {
        if (!stoppingGuard.compareAndSet(false, true)) return false
        synchronized(lock) {
            _state.value = GameSessionState.Stopping(reason, exitCode)
        }
        return true
    }

    private fun isTerminalLocked(): Boolean {
        return stoppingGuard.get() || _state.value is GameSessionState.Stopping
    }
}
