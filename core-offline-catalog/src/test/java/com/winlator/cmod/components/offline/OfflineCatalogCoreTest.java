package com.winlator.cmod.components.offline;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OfflineCatalogCoreTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void msiConditionsEvaluatesBooleanExpressions() {
        Map<String, String> props = new HashMap<>();
        props.put("VersionNT", "603");
        props.put("Installed", "");
        MsiConditions cond = new MsiConditions(props, k -> 0, k -> 0);

        assertTrue(cond.evaluate("", false));
        assertTrue(cond.evaluate("VersionNT >= 600 AND NOT Installed", false));
        assertFalse(cond.evaluate("VersionNT < 500 OR Installed", true));
    }

    @Test
    public void wineRegistryFileRoundTripsValuesAndEscaping() throws Exception {
        File reg = tmp.newFile("user.reg");
        Files.write(
                reg.toPath(),
                ("WINE REGISTRY Version 2\n"
                        + ";; All keys relative to \\\\User\\\\S-1-5-21\n\n"
                        + "[Software\\\\Wine\\\\DllOverrides] 1700000000\n"
                        + "\"d3d9\"=\"native,builtin\"\n").getBytes(StandardCharsets.ISO_8859_1)
        );

        WineRegistryFile file = new WineRegistryFile(reg);
        assertEquals("\"d3d9\"=\"native,builtin\"", file.get("Software\\Wine\\DllOverrides", "d3d9"));
        assertEquals("native,builtin", WineRegistryFile.stringOf("\"d3d9\"=\"native,builtin\""));
        assertEquals("[Software\\\\Test]", WineRegistryFile.keyLine("Software\\Test"));
        assertEquals("\"flag\"=dword:00000001", WineRegistryFile.valueLine("flag", "dword", 1));
        assertEquals(Collections.singletonList("a"), new RegValue("HKCU", "k", "n", "multi_sz", Collections.singletonList("a")).parts());
    }
}
