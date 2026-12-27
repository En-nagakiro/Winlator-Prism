package com.winlator.cmod.contents;

import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.core.FileUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class AdrenotoolsDriverRecoveryTest {
    @Test public void recreatesRemovedBundledDriverAndRejectsMissingLibraries() throws Exception {
        AdrenotoolsManager manager = new AdrenotoolsManager(RuntimeEnvironment.getApplication()) {
            @Override public boolean isFromResources(String id) {
                return "bundled-test".equals(id);
            }

            @Override public boolean extractDriverFromResources(String id) {
                File directory = new File(getDriverPath(id));
                if (!directory.mkdirs()) return false;
                FileUtils.writeString(new File(directory, "meta.json"), "{\"libraryName\":\"libvulkan.so\"}");
                try {
                    return new File(directory, "libvulkan.so").createNewFile();
                } catch (java.io.IOException error) {
                    return false;
                }
            }
        };
        assertEquals("", manager.ensureDriverLibrary("System"));
        assertEquals("", manager.ensureDriverLibrary(""));
        assertEquals("", manager.ensureDriverLibrary(null));
        assertEquals("", manager.ensureDriverLibrary("missing-import"));
        assertEquals("libvulkan.so", manager.ensureDriverLibrary("bundled-test"));
        File tempDir = new File(manager.getDriverPath("bundled-test"), "temp");
        assertTrue(tempDir.mkdirs());
        File stalePatched = new File(tempDir, "0_patched.so");
        assertTrue(stalePatched.createNewFile());
        assertEquals("libvulkan.so", manager.ensureDriverLibrary("bundled-test"));
        assertFalse(stalePatched.exists());
        File library = new File(manager.getDriverPath("bundled-test"), "libvulkan.so");
        assertTrue(library.delete());
        assertEquals("", manager.ensureDriverLibrary("bundled-test"));

        manager.removeDriver("bundled-test");
        assertFalse(new File(manager.getDriverPath("bundled-test")).exists());
        assertEquals("libvulkan.so", manager.ensureDriverLibrary("bundled-test"));
    }

    @Test public void guardsWrapperVulkanVersionAgainstUnknownAndShortStrings() throws Exception {
        java.lang.reflect.Method method = XServerDisplayActivity.class.getDeclaredMethod(
                "formatWrapperVulkanVersion", String.class, String.class);
        method.setAccessible(true);
        assertEquals("1.3.0", method.invoke(null, "1.3", "Unknown"));
        assertEquals("1.3.0", method.invoke(null, "1.3", ""));
        assertEquals("1.3.0", method.invoke(null, "1.3", null));
        assertEquals("1.3.0", method.invoke(null, "1.3", "1.3"));
        assertEquals("1.3.289", method.invoke(null, "1.3", "1.3.289"));
        assertEquals("1.2.0", method.invoke(null, "1.2", "1.2.3.4"));
    }
}
