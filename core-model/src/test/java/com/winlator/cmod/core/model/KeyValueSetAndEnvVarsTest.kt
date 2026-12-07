package com.winlator.cmod.core.model

import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.KeyValueSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyValueSetAndEnvVarsTest {

    @Test
    fun keyValueSetReturnsFreshPairsPerIterationAndPreservesOrder() {
        val kvs = KeyValueSet("a=1,b=two=2,c=3")
        val collected = kvs.toList()
        assertEquals(3, collected.size)
        assertNotSame(collected[0], collected[1])
        assertEquals("a", collected[0][0])
        assertEquals("1", collected[0][1])
        assertEquals("b", collected[1][0])
        assertEquals("two=2", collected[1][1])
        assertEquals("c", collected[2][0])
        assertEquals("3", collected[2][1])

        // In-place update preserves original key order.
        kvs.put("b", "updated")
        assertEquals("a=1,b=updated,c=3", kvs.toString())
        assertTrue(kvs.has("b"))
        kvs.remove("b")
        assertFalse(kvs.has("b"))
        assertEquals("a=1,c=3", kvs.toString())
    }

    @Test
    fun keyValueSetSupportsCustomDelimiterAndEmptyValues() {
        val kvs = KeyValueSet("vulkanVersion=1.3;version=turnip27.0.0;blacklistedExtensions=;maxDeviceMemory=4096", ';')
        assertEquals("1.3", kvs.get("vulkanVersion"))
        assertEquals("turnip27.0.0", kvs.get("version"))
        assertEquals("", kvs.get("blacklistedExtensions"))
        assertEquals(4096, kvs.getInt("maxDeviceMemory", 0))
        assertEquals(
            "vulkanVersion=1.3;version=turnip27.0.0;blacklistedExtensions=;maxDeviceMemory=4096",
            kvs.toString(),
        )
    }

    @Test
    fun envVarsHandlesQuotedAndEscapedSpaceValuesSafely() {
        val original = EnvVars()
        original.put("WINEESYNC", "1")
        original.put("GAME_DIR", "/storage/emulated/0/My Games/Nine Sols")
        original.put("TU_DEBUG", "noconform,sysmem")

        val escaped = original.toEscapedString()
        val roundTripped = EnvVars(escaped)
        assertEquals("1", roundTripped.get("WINEESYNC"))
        assertEquals("/storage/emulated/0/My Games/Nine Sols", roundTripped.get("GAME_DIR"))
        assertEquals("noconform,sysmem", roundTripped.get("TU_DEBUG"))

        val quoted = EnvVars("""FOO="hello world" BAR='single space' =MALFORMED BARE_TOKEN Z=9""")
        assertEquals("hello world", quoted.get("FOO"))
        assertEquals("single space", quoted.get("BAR"))
        assertEquals("9", quoted.get("Z"))
        assertFalse(quoted.has("BARE_TOKEN"))
        assertFalse(quoted.has(""))
    }

    @Test
    fun envVarsHasEnvVarFixesLegacyCommaSplitBug() {
        val raw = "WINEESYNC=1 TU_DEBUG=noconform,sysmem MESA_GL_VERSION_OVERRIDE=3.3"
        assertTrue(EnvVars.hasEnvVar(raw, "WINEESYNC"))
        assertTrue(EnvVars.hasEnvVar(raw, "wineesync=1"))
        assertTrue(EnvVars.hasEnvVar(raw, "TU_DEBUG=noconform,sysmem"))
        assertFalse(EnvVars.hasEnvVar(raw, "sysmem"))
        assertFalse(EnvVars.hasEnvVar(raw, "WINEESYNC=0"))
    }
}
