package com.winlator.cmod.xenvironment

import org.junit.Assert.assertEquals
import org.junit.Test

class XEnvironmentLifoTest {

    @Test
    fun stopEnvironmentComponentsRunsInStrictLifoOrderEvenIfOneThrows() {
        val log = ArrayList<String>()
        val env = XEnvironment(null, null)

        fun component(name: String, failOnStop: Boolean = false) = object : EnvironmentComponent() {
            override fun start() {
                log.add("start:$name")
            }

            override fun stop() {
                log.add("stop:$name")
                if (failOnStop) throw RuntimeException("simulated teardown error")
            }
        }

        env.addComponent(component("SysVSHM"))
        env.addComponent(component("NativeX11"))
        env.addComponent(component("PulseAudio", failOnStop = true))
        env.addComponent(component("Guest"))

        env.stopEnvironmentComponents()

        assertEquals(
            listOf("stop:Guest", "stop:PulseAudio", "stop:NativeX11", "stop:SysVSHM"),
            log,
        )
    }
}
