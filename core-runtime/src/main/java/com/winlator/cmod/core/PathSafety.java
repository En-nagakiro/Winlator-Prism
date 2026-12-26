package com.winlator.cmod.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Shared canonical path containment checks for archives and file providers. */
public final class PathSafety {
    private PathSafety() {}

    /** A single path segment: no separators, NUL, ".", "..", or embedded "..". */
    public static boolean isSafeSegment(String name) {
        return name != null
                && !name.isEmpty()
                && !name.equals(".")
                && !name.equals("..")
                && name.indexOf('/') < 0
                && name.indexOf('\\') < 0
                && name.indexOf('\0') < 0
                && !name.contains("..");
    }

    /** A relative archive path: no absolute path, backslashes, NUL, empty segments, or "..". */
    public static boolean isSafeRelativePath(String relativePath) {
        if (relativePath == null
                || relativePath.isEmpty()
                || relativePath.indexOf('\0') >= 0
                || relativePath.indexOf('\\') >= 0) {
            return false;
        }
        if (relativePath.startsWith("/") || new File(relativePath).isAbsolute()) return false;
        String trimmed = relativePath;
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        if (trimmed.isEmpty()) return false;
        for (String part : trimmed.split("/", -1)) {
            if (part.isEmpty() || part.equals("..")) return false;
        }
        return true;
    }

    /** Resolve a single safe child name under root and reject escaping symlinks. */
    public static File resolveChild(File root, String name) throws IOException {
        if (root == null || !isSafeSegment(name)) throw new IOException("Unsafe path segment");
        return resolveContained(root, new File(root.getCanonicalFile(), name));
    }

    /**
     * Resolve a relative path under root and reject traversal or escaping symlinks.
     * A root entry such as "./" from tar archives resolves to root itself.
     */
    public static File resolveInside(File root, String relativePath) throws IOException {
        if (root == null || !isSafeRelativePath(relativePath)) throw new IOException("Unsafe relative path");
        File canonicalRoot = root.getCanonicalFile();
        return resolveContained(canonicalRoot, new File(canonicalRoot, relativePath), true);
    }

    /** Re-check a path produced by a listener or caller and keep it inside root. */
    public static File requireInside(File root, File file) throws IOException {
        if (root == null || file == null || file.getPath().isEmpty() || file.getPath().indexOf('\0') >= 0) {
            throw new IOException("Unsafe path");
        }
        File canonicalRoot = root.getCanonicalFile();
        File candidate = file.isAbsolute() ? file : new File(canonicalRoot, file.getPath());
        return resolveContained(canonicalRoot, candidate);
    }

    /** Resolve an absolute document ID inside root, rejecting ".." segments and escaping symlinks. */
    public static File resolveDocId(File root, String docId) throws IOException {
        if (root == null
                || docId == null
                || docId.isEmpty()
                || docId.indexOf('\0') >= 0
                || !new File(docId).isAbsolute()
                || hasParentSegment(docId)) {
            throw new IOException("Unsafe document path");
        }
        File canonicalRoot = root.getCanonicalFile();
        return resolveContained(canonicalRoot, new File(docId), true);
    }

    /** Canonical containment with component boundary (root itself is contained). */
    public static boolean isInside(File root, File file) {
        if (root == null || file == null) return false;
        try {
            Path rootPath = root.getCanonicalFile().toPath();
            Path targetPath = file.getCanonicalFile().toPath();
            return targetPath.startsWith(rootPath);
        } catch (IOException e) {
            return false;
        }
    }

    /** Validate a relative symlink target (or absolute target) so it cannot escape root. */
    public static File resolveSymlinkTarget(File root, File linkFile, String linkName) throws IOException {
        return resolveSymlinkTarget(root, linkFile, linkName, false);
    }

    /**
     * Validate a symlink target. Only trusted bundled assets and vetted runtime
     * templates may opt in to pre-existing absolute links (e.g. /system/lib64/libdl.so
     * or Wine dosdevices drive targets).
     */
    public static File resolveSymlinkTarget(File root, File linkFile, String linkName,
                                            boolean allowAbsoluteEscapes) throws IOException {
        if (root == null || linkFile == null || linkName == null || linkName.isEmpty()
                || linkName.indexOf('\0') >= 0) {
            throw new IOException("Unsafe symlink");
        }
        File canonicalRoot = root.getCanonicalFile();
        File linkCandidate = linkFile.isAbsolute() ? linkFile : new File(canonicalRoot, linkFile.getPath());
        resolveContained(canonicalRoot, linkCandidate);
        File linkParent = linkCandidate.getParentFile();
        if (linkParent == null) throw new IOException("Symlink has no parent");
        File canonicalParent = linkParent.getCanonicalFile();
        if (!isInside(canonicalRoot, canonicalParent)) throw new IOException("Symlink parent escapes root");

        File targetSpec = new File(linkName);
        File resolved = targetSpec.isAbsolute()
                ? targetSpec.getCanonicalFile()
                : new File(canonicalParent, linkName).getCanonicalFile();
        if (targetSpec.isAbsolute() && allowAbsoluteEscapes) return resolved;
        if (!isInside(canonicalRoot, resolved)) throw new IOException("Symlink target escapes root");
        return resolved;
    }

    private static File resolveContained(File canonicalRoot, File candidate) throws IOException {
        return resolveContained(canonicalRoot, candidate, false);
    }

    private static File resolveContained(File canonicalRoot, File candidate, boolean allowRoot) throws IOException {
        ensureParentSymlinksInside(canonicalRoot, candidate);
        File canonicalTarget = candidate.getCanonicalFile();
        if ((!allowRoot && canonicalTarget.equals(canonicalRoot)) || !isInside(canonicalRoot, canonicalTarget)) {
            throw new IOException("Path escapes root");
        }
        return candidate.toPath().normalize().toFile();
    }

    private static boolean hasParentSegment(String path) {
        for (String part : path.split("[/\\\\]")) {
            if (part.equals("..")) return true;
        }
        return false;
    }

    private static void ensureParentSymlinksInside(File canonicalRoot, File candidate) throws IOException {
        Path rootPath = canonicalRoot.toPath();
        Path candidatePath = candidate.toPath().normalize();
        if (!candidatePath.isAbsolute() || !candidatePath.startsWith(rootPath)) {
            throw new IOException("Path escapes root");
        }
        Path current = rootPath;
        for (Path part : rootPath.relativize(candidatePath)) {
            String name = part.toString();
            if (name.isEmpty()) continue;
            current = current.resolve(part);
            if (!Files.exists(current, LinkOption.NOFOLLOW_LINKS)) continue;
            Path real = current.toRealPath();
            if (!real.startsWith(rootPath)) throw new IOException("Symlink escapes root");
            current = real;
        }
    }
}
