package com.winlator.cmod.contents;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AdrenotoolsTempCleanupTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void deletesOnlyStalePatchedLibrariesAndIgnoresMissingTemp() throws Exception {
        File driverDir = temporary.newFolder("driver");
        File tempDir = new File(driverDir, "temp");
        assertTrue(tempDir.mkdirs());

        File patched0 = new File(tempDir, "0_patched.so");
        File patched12 = new File(tempDir, "12_patched.so");
        File keep = new File(tempDir, "keep.so");
        File nestedDir = new File(tempDir, "nested_patched.so");
        assertTrue(patched0.createNewFile());
        assertTrue(patched12.createNewFile());
        assertTrue(keep.createNewFile());
        assertTrue(nestedDir.mkdirs());

        AdrenotoolsManager.cleanupStalePatchedLibraries(driverDir);

        assertFalse(patched0.exists());
        assertFalse(patched12.exists());
        assertTrue(keep.exists());
        assertTrue(nestedDir.isDirectory());

        AdrenotoolsManager.cleanupStalePatchedLibraries(temporary.newFolder("no_temp"));
        AdrenotoolsManager.cleanupStalePatchedLibraries(null);
    }
}
