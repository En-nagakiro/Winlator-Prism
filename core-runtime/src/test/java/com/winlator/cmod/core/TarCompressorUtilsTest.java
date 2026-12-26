package com.winlator.cmod.core;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TarCompressorUtilsTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private interface ArchiveWriter {
        void write(TarArchiveOutputStream tar) throws IOException;
    }

    private void writeArchive(File archive, ArchiveWriter writer) throws IOException {
        try (FileOutputStream fileOut = new FileOutputStream(archive);
             BufferedOutputStream buffered = new BufferedOutputStream(fileOut);
             XZCompressorOutputStream xz = new XZCompressorOutputStream(buffered);
             TarArchiveOutputStream tar = new TarArchiveOutputStream(xz)) {
            writer.write(tar);
            tar.finish();
        }
    }

    private static void addFile(TarArchiveOutputStream tar, String name, String content) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        TarArchiveEntry entry = new TarArchiveEntry(name);
        entry.setSize(bytes.length);
        tar.putArchiveEntry(entry);
        tar.write(bytes);
        tar.closeArchiveEntry();
    }

    private static void addSymlink(TarArchiveOutputStream tar, String name, String target) throws IOException {
        TarArchiveEntry entry = new TarArchiveEntry(name, TarConstants.LF_SYMLINK);
        entry.setLinkName(target);
        tar.putArchiveEntry(entry);
        tar.closeArchiveEntry();
    }

    @Test
    public void extractsNormalRelativeEntry() throws Exception {
        File archive = temp.newFile("normal.tar.xz");
        writeArchive(archive, tar -> addFile(tar, "dir/file.txt", "ok"));
        File dest = temp.newFolder("dest");
        assertTrue(TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, archive, dest));
        assertEquals("ok", FileUtils.readString(new File(dest, "dir/file.txt")));
    }

    @Test
    public void extractsDotRootAndDotPrefixedEntriesLikeWcpArchives() throws Exception {
        File archive = temp.newFile("dot-root.tar.xz");
        writeArchive(archive, tar -> {
            TarArchiveEntry root = new TarArchiveEntry("./");
            tar.putArchiveEntry(root);
            tar.closeArchiveEntry();
            addFile(tar, "./profile.json", "{}");
            addFile(tar, "./system32/d3d11.dll", "dll");
        });
        File dest = temp.newFolder("dest");
        assertTrue(TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, archive, dest));
        assertEquals("{}", FileUtils.readString(new File(dest, "profile.json")));
        assertEquals("dll", FileUtils.readString(new File(dest, "system32/d3d11.dll")));
    }

    @Test
    public void rejectsParentTraversalEntryWithoutWritingOutsideRoot() throws Exception {
        File archive = temp.newFile("traversal.tar.xz");
        writeArchive(archive, tar -> addFile(tar, "../escaped.txt", "bad"));
        File dest = temp.newFolder("dest");
        File escaped = new File(dest.getParentFile(), "escaped.txt");
        assertFalse(escaped.exists());
        assertFalse(TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, archive, dest));
        assertFalse(escaped.exists());
    }

    @Test
    public void rejectsDotPrefixedParentTraversalWithoutWritingOutsideRoot() throws Exception {
        File archive = temp.newFile("dot-traversal.tar.xz");
        writeArchive(archive, tar -> addFile(tar, "./../escaped.txt", "bad"));
        File dest = temp.newFolder("dest");
        File escaped = new File(dest.getParentFile(), "escaped.txt");
        assertFalse(escaped.exists());
        assertFalse(TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, archive, dest));
        assertFalse(escaped.exists());
    }

    @Test
    public void rejectsSymlinkTargetsEscapingRoot() throws Exception {
        File dest = temp.newFolder("dest");
        File outside = temp.newFolder("outside");

        File relativeArchive = temp.newFile("relative-link.tar.xz");
        writeArchive(relativeArchive, tar -> addSymlink(tar, "escape-relative", "../outside"));
        assertFalse(TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, relativeArchive, dest));
        assertFalse(Files.isSymbolicLink(new File(dest, "escape-relative").toPath()));

        File absoluteArchive = temp.newFile("absolute-link.tar.xz");
        writeArchive(absoluteArchive, tar -> addSymlink(tar, "escape-absolute", new File(outside, "target").getAbsolutePath()));
        assertFalse(TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, absoluteArchive, dest));
        assertFalse(Files.isSymbolicLink(new File(dest, "escape-absolute").toPath()));
    }

    @Test
    public void trustedTemplateExtractionAllowsPrefixPackDriveLinks() throws Exception {
        File archive = temp.newFile("prefix-pack.tar.xz");
        writeArchive(archive, tar -> {
            TarArchiveEntry root = new TarArchiveEntry("./");
            tar.putArchiveEntry(root);
            tar.closeArchiveEntry();
            addFile(tar, "./.wine/drive_c/windows/system.ini", "ini");
            addSymlink(tar, "./.wine/dosdevices/drive-c", "../drive_c");
            addSymlink(tar, "./.wine/dosdevices/drive-d", "/storage/emulated/0/Download");
            addSymlink(tar, "./.wine/dosdevices/drive-z", "/data/user/0/com.winlator.prism/files/imagefs");
        });
        File dest = temp.newFolder("dest");
        assertTrue(TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, archive, dest, null, true));
        assertEquals("ini", FileUtils.readString(new File(dest, ".wine/drive_c/windows/system.ini")));
    }

    @Test
    public void rejectsEntryThroughEscapingParentSymlink() throws Exception {
        File dest = temp.newFolder("dest");
        File outside = temp.newFolder("outside");
        File link = new File(dest, "escape");
        Files.createSymbolicLink(link.toPath(), outside.toPath());

        File archive = temp.newFile("parent-link.tar.xz");
        writeArchive(archive, tar -> addFile(tar, "escape/pwned.txt", "bad"));
        assertFalse(TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, archive, dest));
        assertFalse(new File(outside, "pwned.txt").exists());
    }
}
