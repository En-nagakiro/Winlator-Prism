package com.winlator.cmod.core;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class PathSafetyTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void assertRejected(ThrowingRunnable action) {
        try {
            action.run();
            fail("Unsafe path was accepted");
        } catch (IOException expected) {
            // Expected rejection.
        } catch (Exception other) {
            fail("Unexpected exception: " + other);
        }
    }

    @Test
    public void rejectsUnsafeSegmentsAndRelativePaths() {
        for (String name : new String[]{null, "", ".", "..", "../x", "a/b", "a\\b", "foo..bar", "bad\0name"}) {
            assertFalse("Should reject segment: " + name, PathSafety.isSafeSegment(name));
        }
        assertTrue(PathSafety.isSafeSegment("3.2.1"));
        assertTrue(PathSafety.isSafeSegment("libvulkan.so"));
        assertTrue(PathSafety.isSafeSegment("stage-sample"));

        assertFalse(PathSafety.isSafeRelativePath(null));
        assertFalse(PathSafety.isSafeRelativePath(""));
        assertFalse(PathSafety.isSafeRelativePath("../escape"));
        assertFalse(PathSafety.isSafeRelativePath("dir/../../escape"));
        assertFalse(PathSafety.isSafeRelativePath("/absolute"));
        assertFalse(PathSafety.isSafeRelativePath("dir\\file"));
        assertTrue(PathSafety.isSafeRelativePath("dir/file.txt"));
        assertTrue(PathSafety.isSafeRelativePath("dir/"));
        assertTrue(PathSafety.isSafeRelativePath("./"));
        assertTrue(PathSafety.isSafeRelativePath("./dir/file.txt"));
    }

    @Test
    public void resolveChildAndInsideUseCanonicalBoundary() throws Exception {
        File root = temp.newFolder("root");
        File sibling = temp.newFolder("root2");
        File child = new File(root, "ok.txt");
        assertTrue(child.createNewFile());
        assertEquals(child.getCanonicalFile(), PathSafety.resolveChild(root, "ok.txt").getCanonicalFile());
        assertTrue(PathSafety.isInside(root, child));
        assertTrue(PathSafety.isInside(root, root));
        assertFalse(PathSafety.isInside(root, sibling));

        for (String name : new String[]{"..", "../outside", "a/b", "a\\b", ""}) {
            assertRejected(() -> PathSafety.resolveChild(root, name));
        }
        assertRejected(() -> PathSafety.resolveInside(root, "../outside"));
        assertRejected(() -> PathSafety.resolveInside(root, "sub/../../outside"));
        assertRejected(() -> PathSafety.resolveInside(root, "./../../outside"));
        assertRejected(() -> PathSafety.resolveDocId(root, new File(root, "../escape").getPath()));
        assertEquals(root.getCanonicalFile(), PathSafety.resolveDocId(root, root.getCanonicalPath()).getCanonicalFile());
        assertEquals(root.getCanonicalFile(), PathSafety.resolveInside(root, "./").getCanonicalFile());
        assertEquals(child.getCanonicalFile(), PathSafety.resolveInside(root, "./ok.txt").getCanonicalFile());
    }

    @Test
    public void rejectsEscapingSymlinkParentsAndTargets() throws Exception {
        File root = temp.newFolder("root");
        File outside = temp.newFolder("outside");
        File outsideFile = new File(outside, "target.txt");
        assertTrue(outsideFile.createNewFile());
        File link = new File(root, "escape");
        Files.createSymbolicLink(link.toPath(), outside.toPath());

        assertRejected(() -> PathSafety.resolveChild(root, "escape"));
        assertRejected(() -> PathSafety.resolveInside(root, "escape/target.txt"));
        assertRejected(() -> PathSafety.resolveInside(root, "escape/new.txt"));
        assertRejected(() -> PathSafety.resolveSymlinkTarget(root, new File(root, "new-link"), "../outside/target.txt"));
        assertRejected(() -> PathSafety.resolveSymlinkTarget(root, new File(root, "new-link"), outsideFile.getAbsolutePath()));
    }

    @Test
    public void trustedRuntimeTemplatesMayUseAbsoluteSymlinkTargets() throws Exception {
        File root = temp.newFolder("root");
        File outside = temp.newFolder("outside");
        File outsideFile = new File(outside, "target.txt");
        assertTrue(outsideFile.createNewFile());
        File resolved = PathSafety.resolveSymlinkTarget(root, new File(root, "new-link"),
                outsideFile.getAbsolutePath(), true);
        assertEquals(outsideFile.getCanonicalFile(), resolved.getCanonicalFile());
    }

    @Test
    public void allowsContainedRelativeSymlinkTargets() throws Exception {
        File root = temp.newFolder("root");
        File dir = new File(root, "dir");
        assertTrue(dir.mkdirs());
        File target = new File(root, "target.txt");
        assertTrue(target.createNewFile());
        File resolved = PathSafety.resolveSymlinkTarget(root, new File(dir, "link"), "../target.txt");
        assertEquals(target.getCanonicalFile(), resolved.getCanonicalFile());
    }
}
