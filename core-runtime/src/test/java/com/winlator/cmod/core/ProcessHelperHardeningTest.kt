package com.winlator.cmod.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessHelperHardeningTest {

    @After
    fun tearDown() {
        ProcessHelper.removeAllDebugCallbacks()
    }

    @Test
    fun printDebugDefaultsToFalse() {
        assertFalse(ProcessHelper.PRINT_DEBUG)
    }

    @Test
    fun debugCallbackDispatchUsesSnapshotSafeAgainstSelfRemoval() {
        val seen = ArrayList<String>()
        lateinit var selfRemoving: Callback<String>
        selfRemoving = Callback { line ->
            seen.add(line)
            ProcessHelper.removeDebugCallback(selfRemoving)
        }
        assertFalse(ProcessHelper.hasDebugCallbacks())
        ProcessHelper.addDebugCallback(selfRemoving)
        assertTrue(ProcessHelper.hasDebugCallbacks())

        ProcessHelper.dispatchDebugLine("hello-1")
        ProcessHelper.dispatchDebugLine("hello-2")

        assertEquals(listOf("hello-1"), seen)
        assertFalse(ProcessHelper.hasDebugCallbacks())
    }
}
