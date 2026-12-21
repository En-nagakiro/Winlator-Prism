package com.winlator.cmod.ui.settings

import com.winlator.cmod.contents.ContentProfile.ContentType
import com.winlator.cmod.ui.container.normalizeContainerEmulatorForEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class SettingsVersionOrderTest {
    @Test fun installedVersionsFirstAndNewestWithinEachGroup() {
        val versions = listOf("1.5.5", "1.10.3", "2.3.1", "2.6", "2.7.1", "3.1-a6xx", "3.1-arm64ec-gplasync")
        val installed = setOf("1.10.3", "2.7.1")
        assertEquals(
            listOf("2.7.1", "1.10.3", "3.1-a6xx", "3.1-arm64ec-gplasync", "2.6", "2.3.1", "1.5.5"),
            orderSettingsVersions(ContentType.CONTENT_TYPE_DXVK, versions, installed)
        )
    }

    @Test fun keepsVkd3dNoneAtTopAndPreservesSelectedCustomVersion() {
        val versions = listOf("None", "2.8", "2.14.1", "proton-3.0b-2763dd2", "2.13-custom")
        assertEquals(
            listOf("None", "2.14.1", "2.8", "proton-3.0b-2763dd2", "2.13-custom"),
            orderSettingsVersions(ContentType.CONTENT_TYPE_VKD3D, versions, setOf("None", "2.8", "2.14.1"))
        )
    }

    @Test fun handlesFexDatesAndBothBox64Variants() {
        assertEquals(
            listOf("2612.1", "2611", "2608", "241214"),
            orderSettingsVersions(ContentType.CONTENT_TYPE_FEXCORE, listOf("241214", "2608", "2611", "2612.1"), emptySet())
        )
        for (type in listOf(ContentType.CONTENT_TYPE_BOX64, ContentType.CONTENT_TYPE_WOWBOX64)) {
            assertEquals(
                listOf("0.4.4", "036fix", "0.3.5"),
                orderSettingsVersions(type, listOf("0.3.5", "036fix", "0.4.4"), emptySet())
            )
        }
    }

    @Test fun normalizesArm64EcBox64ToWowBox64InContainerEditor() {
        assertEquals("WOWBox64", normalizeContainerEmulatorForEditor("Box64", arm64 = true))
        assertEquals("WOWBox64", normalizeContainerEmulatorForEditor("box64", arm64 = true))
        assertEquals("WOWBox64", normalizeContainerEmulatorForEditor("WOWBox64", arm64 = true))
        assertEquals("WOWBox64", normalizeContainerEmulatorForEditor(null, arm64 = true))
        assertEquals("FEXCore", normalizeContainerEmulatorForEditor("FEXCore", arm64 = true))
        assertEquals("FEXCore", normalizeContainerEmulatorForEditor("fexcore", arm64 = true))
        assertEquals("Box64", normalizeContainerEmulatorForEditor("FEXCore", arm64 = false))
        assertEquals("Box64", normalizeContainerEmulatorForEditor("WOWBox64", arm64 = false))
        assertEquals("Box64", normalizeContainerEmulatorForEditor("Box64", arm64 = false))
    }

    @Test fun withSelectedValuesUpdatesCatalogInMemoryWithoutDroppingOrdering() {
        val base = SettingsCatalog(
            dxvk = VersionCatalog(listOf("2.6", "1.10.3"), setOf("2.6", "1.10.3")),
            vkd3d = VersionCatalog(listOf("None", "2.14.1"), setOf("None", "2.14.1")),
            fex = VersionCatalog(listOf("2608"), setOf("2608")),
            box = VersionCatalog(listOf("0.3.5"), setOf("0.3.5")),
            wow = VersionCatalog(listOf("0.3.5"), setOf("0.3.5")),
            drivers = listOf(DriverOption("System", "System", true)),
            rendererDrivers = mapOf("system" to "System")
        )
        val updated = base.withSelectedValues(
            selectedDxvk = "2.9.9-custom",
            selectedDriver = "turnip-custom-v1"
        )
        assertEquals(listOf("2.6", "1.10.3", "2.9.9-custom"), updated.dxvk.all)
        assertTrue(updated.drivers.any { it.id == "turnip-custom-v1" && it.installed })
    }

    @Test fun rejectsInvalidOrEmptyRemoteContentsPayloads() {
        assertFalse(isValidRemoteContentsJson(null))
        assertFalse(isValidRemoteContentsJson(""))
        assertFalse(isValidRemoteContentsJson("[]"))
        assertFalse(isValidRemoteContentsJson("<html>502 Bad Gateway</html>"))
        assertFalse(isValidRemoteContentsJson("{\"message\":\"API rate limit exceeded\"}"))
        assertTrue(isValidRemoteContentsJson("[{\"type\":\"DXVK\",\"verName\":\"2.7.1\",\"verCode\":1,\"remoteUrl\":\"https://example.com/a.wcp\"}]"))
    }
}
