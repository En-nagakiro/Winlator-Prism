package com.winlator.cmod.core;

import android.content.Context;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Stack;
import java.util.UUID;
import java.util.concurrent.Executors;

public abstract class FileUtils {

    private static final String TAG = "FileUtils";

    public static byte[] read(Context context, String assetFile) {
        try (InputStream inStream = context.getAssets().open(assetFile)) {
            return StreamUtils.copyToByteArray(inStream);
        }
        catch (IOException e) {
            return null;
        }
    }

    public static byte[] read(File file) {
        try (InputStream inStream = new BufferedInputStream(new FileInputStream(file))) {
            return StreamUtils.copyToByteArray(inStream);
        }
        catch (IOException e) {
            return null;
        }
    }

    public static String readString(Context context, String assetFile) {
        byte[] data = read(context, assetFile);
        return data != null ? new String(data, StandardCharsets.UTF_8) : "";
    }

    public static String readString(File file) {
        byte[] data = read(file);
        return data != null ? new String(data, StandardCharsets.UTF_8) : "";
    }

    public static String readString(Context context, Uri uri) {
        StringBuilder sb = new StringBuilder();
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            return sb.toString();
        }
        catch (IOException e) {
            return null;
        }
    }

    public static boolean write(File file, byte[] data) {
        try (OutputStream os = new FileOutputStream(file)) {
            os.write(data, 0, data.length);
            return true;
        }
        catch (IOException e) {
            e.printStackTrace();
        }
        return false;
    }

    public static boolean writeString(File file, String data) {
        if (file == null) return false;
        String safeData = data != null ? data : "";
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) return false;

        File tmp = new File(parent != null ? parent : new File("."),
                "." + file.getName() + "." + UUID.randomUUID().toString() + ".tmp");
        try {
            byte[] bytes = safeData.getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(bytes);
                fos.flush();
                try {
                    fos.getFD().sync();
                } catch (IOException ignored) {}
            }

            try {
                Files.move(tmp.toPath(), file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
                return true;
            } catch (IOException atomicEx) {
                try {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    return true;
                } catch (IOException moveEx) {
                    if (tmp.renameTo(file)) return true;
                    if (file.exists() && file.delete() && tmp.renameTo(file)) return true;
                    throw moveEx;
                }
            }
        }
        catch (IOException e) {
            e.printStackTrace();
            tmp.delete();
        }
        return false;
    }

    public static void symlink(File linkTarget, File linkFile) {
        symlink(linkTarget.getAbsolutePath(), linkFile.getAbsolutePath());
    }

    public static void symlink(String linkTarget, String linkFile) {
        try {
            (new File(linkFile)).delete();
            Os.symlink(linkTarget, linkFile);
        }
        catch (ErrnoException e) {}
    }

    public static boolean isSymlink(File file) {
        return file != null && Files.isSymbolicLink(file.toPath());
    }

    public static boolean delete(File targetFile) {
        if (targetFile == null) return false;
        if (targetFile.isDirectory()) {
            if (!isSymlink(targetFile)) if (!clear(targetFile)) return false;
        }
        return targetFile.delete();
    }

    public static boolean clear(File targetFile) {
        if (targetFile == null) return false;
        if (targetFile.isDirectory()) {
            File[] files = targetFile.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (!delete(file)) return false;
                }
            }
        }
        return true;
    }

    public static boolean isEmpty(File targetFile) {
        if (targetFile == null) return true;
        if (targetFile.isDirectory()) {
            String[] files = targetFile.list();
            return files == null || files.length == 0;
        }
        else return targetFile.length() == 0;
    }

    public static boolean copy(File srcFile, File dstFile) {
        return copy(srcFile, dstFile, null);
    }

    private static boolean copyFileFully(File srcFile, File dstFile) {
        File parent = dstFile.getParentFile();
        if (!srcFile.exists() || (parent != null && !parent.exists() && !parent.mkdirs())) return false;

        long copiedTotal = 0;
        try (FileInputStream fis = new FileInputStream(srcFile);
             FileOutputStream fos = new FileOutputStream(dstFile);
             FileChannel inChannel = fis.getChannel();
             FileChannel outChannel = fos.getChannel()) {
            long size = inChannel.size();
            while (copiedTotal < size) {
                long transferred = inChannel.transferTo(copiedTotal, size - copiedTotal, outChannel);
                if (transferred <= 0) {
                    inChannel.position(copiedTotal);
                    outChannel.position(copiedTotal);
                    byte[] buffer = new byte[65536];
                    int read;
                    while ((read = fis.read(buffer)) != -1) {
                        fos.write(buffer, 0, read);
                        copiedTotal += read;
                    }
                    break;
                }
                copiedTotal += transferred;
            }
            fos.flush();
            return dstFile.exists() && copiedTotal == size && dstFile.length() == size;
        } catch (IOException e) {
            e.printStackTrace();
            Log.e(TAG, "Failed to copy file: " + srcFile.getAbsolutePath() + " to " + dstFile.getAbsolutePath(), e);
            dstFile.delete();
            return false;
        }
    }

    public static boolean copy(File srcFile, File dstFile, Callback<File> callback) {
        if (srcFile == null || dstFile == null) return false;
        if (isSymlink(srcFile)) return true;
        if (srcFile.isDirectory()) {
            if (!dstFile.exists() && !dstFile.mkdirs()) return false;
            if (callback != null) callback.call(dstFile);

            String[] filenames = srcFile.list();
            if (filenames == null) return false;
            for (String filename : filenames) {
                if (!copy(new File(srcFile, filename), new File(dstFile, filename), callback)) {
                    Log.e(TAG, "Failed to copy entry: " + new File(srcFile, filename).getAbsolutePath());
                    return false;
                }
            }
            return true;
        } else {
            if (!copyFileFully(srcFile, dstFile)) return false;
            if (callback != null) callback.call(dstFile);
            return true;
        }
    }

    public static boolean copy(Context context, Object src, File dstFile, Callback<File> callback) {
        if (src instanceof File) {
            return copy((File) src, dstFile, callback);
        } else if (src instanceof Uri) {
            if (context == null) {
                throw new IllegalArgumentException("Context is required for Uri to File copying");
            }
            Uri srcUri = (Uri) src;
            try (InputStream inputStream = context.getContentResolver().openInputStream(srcUri);
                 OutputStream outputStream = new FileOutputStream(dstFile)) {
                if (inputStream == null) return false;
                byte[] buffer = new byte[1024];
                int length;

                while ((length = inputStream.read(buffer)) > 0) {
                    outputStream.write(buffer, 0, length);
                }

                if (callback != null) callback.call(dstFile);
                return true;
            } catch (Exception e) {
                e.printStackTrace();
                return false;
            }
        }

        return false;
    }

    public static void copy(Context context, String assetFile, File dstFile) {
        if (isDirectory(context, assetFile)) {
            if (!dstFile.isDirectory()) dstFile.mkdirs();
            try {
                String[] filenames = context.getAssets().list(assetFile);
                for (String filename : filenames) {
                    String relativePath = StringUtils.addEndSlash(assetFile)+filename;
                    if (isDirectory(context, relativePath)) {
                        copy(context, relativePath, new File(dstFile, filename));
                    }
                    else copy(context, relativePath, dstFile);
                }
            }
            catch (IOException e) {}
        }
        else {
            if (dstFile.isDirectory()) dstFile = new File(dstFile, FileUtils.getName(assetFile));
            File parent = dstFile.getParentFile();
            if (!parent.isDirectory()) parent.mkdirs();
            try (InputStream inStream = context.getAssets().open(assetFile);
                 BufferedOutputStream outStream = new BufferedOutputStream(new FileOutputStream(dstFile), StreamUtils.BUFFER_SIZE)) {
                StreamUtils.copy(inStream, outStream);
            }
            catch (IOException e) {}
        }
    }

    public static boolean copy(Context context, Uri uri, File dest) {
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             OutputStream outputStream = new FileOutputStream(dest)) {
            byte[] buffer = new byte[1024];
            int length;

            while ((length = inputStream.read(buffer)) > 0)
                outputStream.write(buffer, 0, length);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

    public static ArrayList<String> readLines(File file) {
        ArrayList<String> lines = new ArrayList<>();
        try (FileInputStream fis = new FileInputStream(file)) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(fis));
            String line;
            while ((line = reader.readLine()) != null) lines.add(line);
        }
        catch (IOException e) {
            e.printStackTrace();
        }
        return lines;
    }

    public static String getName(String path) {
        if (path == null) return "";
        path = StringUtils.removeEndSlash(path);
        int index = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return path.substring(index + 1);
    }

    public static String getBasename(String path) {
        return getName(path).replaceFirst("\\.[^\\.]+$", "");
    }

    public static String getDirname(String path) {
        if (path == null) return "";
        path = StringUtils.removeEndSlash(path);
        int index = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return path.substring(0, index);
    }

    public static void chmod(File file, int mode) {
        try {
            Os.chmod(file.getAbsolutePath(), mode);
        }
        catch (ErrnoException e) {}
    }

    public static File createTempFile(File parent, String prefix) {
        File tempFile = null;
        boolean exists = true;
        while (exists) {
            tempFile = new File(parent, prefix+"-"+ UUID.randomUUID().toString().replace("-", "")+".tmp");
            exists = tempFile.exists();
        }
        return tempFile;
    }

    public interface PathAccessChecker {
        boolean isReadable(File file);
    }

    private static final PathAccessChecker DEFAULT_READABLE_CHECKER =
            file -> file != null && file.exists() && file.canRead();

    private static final Set<String> PROTECTED_NOMEDIA_NAMES = new HashSet<>(Arrays.asList(
            "dcim", "pictures", "download", "downloads", "movies", "music",
            "documents", "alarms", "notifications", "ringtones", "podcasts",
            "audiobooks", "recordings", "android"
    ));

    public static String extractSafDocumentId(Context context, Uri uri) {
        if (uri == null) return null;
        try {
            if (context != null && DocumentsContract.isDocumentUri(context, uri)) {
                return DocumentsContract.getDocumentId(uri);
            }
        } catch (IllegalArgumentException | UnsupportedOperationException ignored) {}

        try {
            return DocumentsContract.getDocumentId(uri);
        } catch (IllegalArgumentException | UnsupportedOperationException ignored) {}

        try {
            return DocumentsContract.getTreeDocumentId(uri);
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            Log.e(TAG, "Invalid SAF URI: " + uri, e);
            return null;
        }
    }

    public static String decodePercentEscapesSafely(String raw) {
        if (raw == null || raw.indexOf('%') < 0) return raw == null ? "" : raw;
        ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length());
        int len = raw.length();
        for (int i = 0; i < len; i++) {
            char c = raw.charAt(i);
            if (c == '%' && i + 2 < len) {
                int hi = Character.digit(raw.charAt(i + 1), 16);
                int lo = Character.digit(raw.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    out.write((hi << 4) | lo);
                    i += 2;
                    continue;
                }
            }
            byte[] utf8 = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
            out.write(utf8, 0, utf8.length);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String normalizeRelativeSafPath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) return "";
        String decoded = decodePercentEscapesSafely(rawPath).replace('\\', '/');
        while (decoded.startsWith("/")) decoded = decoded.substring(1);
        while (decoded.endsWith("/")) decoded = decoded.substring(0, decoded.length() - 1);
        return decoded;
    }

    private static String joinStoragePath(File root, String relativePath) {
        if (root == null) return null;
        if (relativePath == null || relativePath.isEmpty()) return root.getAbsolutePath();
        return new File(root, relativePath).getAbsolutePath();
    }

    public static String resolveExternalVolumePath(
            String volumeId,
            String relativePath,
            List<File> matchedVolumeDirs,
            File storageFallbackRoot,
            File mediaRwFallbackRoot,
            PathAccessChecker accessChecker
    ) {
        if (volumeId == null || volumeId.trim().isEmpty()) return null;
        String cleanRel = normalizeRelativeSafPath(relativePath);
        PathAccessChecker checker = accessChecker != null ? accessChecker : DEFAULT_READABLE_CHECKER;

        LinkedHashSet<File> candidates = new LinkedHashSet<>();
        if (matchedVolumeDirs != null) {
            for (File dir : matchedVolumeDirs) {
                if (dir != null) candidates.add(dir);
            }
        }
        if (storageFallbackRoot != null) candidates.add(storageFallbackRoot);
        if (mediaRwFallbackRoot != null) candidates.add(mediaRwFallbackRoot);

        for (File root : candidates) {
            File target = cleanRel.isEmpty() ? root : new File(root, cleanRel);
            if (checker.isReadable(target)) {
                return target.getAbsolutePath();
            }
        }
        return null;
    }

    public static String resolveSafDocumentId(
            String documentId,
            List<File> matchedVolumeDirs,
            File primaryRoot,
            PathAccessChecker accessChecker
    ) {
        if (documentId == null || documentId.trim().isEmpty()) return null;
        PathAccessChecker checker = accessChecker != null ? accessChecker : DEFAULT_READABLE_CHECKER;

        if (documentId.regionMatches(true, 0, "raw:", 0, 4)) {
            String rawPath = decodePercentEscapesSafely(documentId.substring(4)).trim();
            if (rawPath.isEmpty()) return null;
            File rawFile = new File(rawPath);
            if (rawPath.startsWith("/mnt/media_rw/") && !checker.isReadable(rawFile)) {
                return null;
            }
            return rawFile.getAbsolutePath();
        }

        int colonIndex = documentId.indexOf(':');
        String type = colonIndex >= 0 ? documentId.substring(0, colonIndex).trim() : documentId.trim();
        String rawRel = colonIndex >= 0 ? documentId.substring(colonIndex + 1) : "";
        String relativePath = normalizeRelativeSafPath(rawRel);

        if (type.isEmpty()) return null;

        if ("primary".equalsIgnoreCase(type)) {
            return joinStoragePath(primaryRoot, relativePath);
        }

        if ("home".equalsIgnoreCase(type)) {
            if (primaryRoot == null) return null;
            return joinStoragePath(new File(primaryRoot, "Documents"), relativePath);
        }

        return resolveExternalVolumePath(
                type,
                relativePath,
                matchedVolumeDirs,
                new File("/storage", type),
                new File("/mnt/media_rw", type),
                checker
        );
    }

    private static List<File> findMatchingStorageVolumeDirs(Context context, String volumeId) {
        if (context == null || volumeId == null || volumeId.isEmpty()) {
            return Collections.emptyList();
        }
        LinkedHashSet<File> matched = new LinkedHashSet<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                StorageManager storageManager =
                        (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
                if (storageManager != null) {
                    for (StorageVolume volume : storageManager.getStorageVolumes()) {
                        if (volume == null || volume.isPrimary()) continue;
                        File dir = volume.getDirectory();
                        if (dir == null) continue;
                        String uuid = volume.getUuid();
                        if ((uuid != null && volumeId.equalsIgnoreCase(uuid))
                                || volumeId.equalsIgnoreCase(dir.getName())) {
                            matched.add(dir);
                        }
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "StorageManager volume lookup failed for " + volumeId, e);
            }
        }

        try {
            File[] appExternalDirs = context.getExternalFilesDirs(null);
            if (appExternalDirs != null) {
                for (File appDir : appExternalDirs) {
                    File cursor = appDir;
                    while (cursor != null && cursor.getParentFile() != null) {
                        File parent = cursor.getParentFile();
                        if ("/storage".equals(parent.getAbsolutePath())) {
                            if (volumeId.equalsIgnoreCase(cursor.getName())) {
                                matched.add(cursor);
                            }
                            break;
                        }
                        cursor = parent;
                    }
                }
            }
        } catch (Exception ignored) {}

        return new ArrayList<>(matched);
    }

    public static String getFilePathFromUriUsingSAF(Context context, Uri uri) {
        if (uri == null) return null;
        Log.d(TAG, "getFilePathFromUriUsingSAF called with URI: " + uri);

        if ("file".equalsIgnoreCase(uri.getScheme())) {
            return uri.getPath();
        }

        String documentId = extractSafDocumentId(context, uri);
        if (documentId == null || documentId.isEmpty()) {
            return null;
        }

        Log.d(TAG, "Document ID: " + documentId);
        int colonIndex = documentId.indexOf(':');
        String type = colonIndex >= 0 ? documentId.substring(0, colonIndex).trim() : documentId.trim();
        List<File> matchedVolumeDirs = ("primary".equalsIgnoreCase(type) || "home".equalsIgnoreCase(type) || "raw".equalsIgnoreCase(type))
                ? Collections.emptyList()
                : findMatchingStorageVolumeDirs(context, type);

        String resolved = resolveSafDocumentId(
                documentId,
                matchedVolumeDirs,
                Environment.getExternalStorageDirectory(),
                DEFAULT_READABLE_CHECKER
        );
        if (resolved == null) {
            Log.w(TAG, "SAF volume path is inaccessible for documentId=" + documentId);
        }
        return resolved;
    }

    public static String getFilePathFromUri(Context context, Uri uri) {
        if (uri == null) return null;
        Log.d(TAG, "getFilePathFromUri called with URI: " + uri);
        String filePath = getFilePathFromUriUsingSAF(context, uri);
        Log.d(TAG, "File path obtained: " + filePath);
        return filePath;
    }

    private static String normalizePathForCompare(File file) {
        String path;
        try {
            path = file.getCanonicalPath();
        } catch (IOException e) {
            path = file.getAbsolutePath();
        }
        path = path.replace('\\', '/');
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path.toLowerCase(Locale.ENGLISH);
    }

    public static boolean isProtectedNomediaDirectory(File dir) {
        if (dir == null) return true;
        String lowerPath = normalizePathForCompare(dir);
        if (lowerPath.isEmpty() || "/".equals(lowerPath)
                || (lowerPath.length() == 2 && lowerPath.charAt(1) == ':')) {
            return true;
        }

        // Strip Windows drive prefix (e.g. "a:/storage/emulated/0" -> "/storage/emulated/0")
        // so Android storage root guards behave identically on Windows host JVM tests.
        String posixPath = (lowerPath.length() >= 3 && lowerPath.charAt(1) == ':' && lowerPath.charAt(2) == '/')
                ? lowerPath.substring(2)
                : lowerPath;

        if (posixPath.equals("/storage")
                || posixPath.equals("/storage/emulated")
                || posixPath.equals("/storage/self")
                || posixPath.equals("/sdcard")
                || posixPath.equals("/mnt")
                || posixPath.equals("/mnt/sdcard")
                || posixPath.equals("/mnt/media_rw")
                || posixPath.matches("^/storage/emulated/[0-9]+$")
                || posixPath.matches("^/storage/[^/]+$")
                || posixPath.matches("^/mnt/media_rw/[^/]+$")) {
            return true;
        }

        try {
            File extRoot = Environment.getExternalStorageDirectory();
            if (extRoot != null && lowerPath.equals(normalizePathForCompare(extRoot))) {
                return true;
            }
            String[] publicDirs = new String[] {
                    Environment.DIRECTORY_DCIM,
                    Environment.DIRECTORY_PICTURES,
                    Environment.DIRECTORY_DOWNLOADS,
                    Environment.DIRECTORY_MOVIES,
                    Environment.DIRECTORY_MUSIC,
                    Environment.DIRECTORY_DOCUMENTS,
                    Environment.DIRECTORY_ALARMS,
                    Environment.DIRECTORY_NOTIFICATIONS,
                    Environment.DIRECTORY_RINGTONES,
                    Environment.DIRECTORY_PODCASTS
            };
            for (String type : publicDirs) {
                File pub = Environment.getExternalStoragePublicDirectory(type);
                if (pub != null) {
                    String pubPath = normalizePathForCompare(pub);
                    if (lowerPath.equals(pubPath)) return true;
                    if ((Environment.DIRECTORY_DCIM.equals(type) || Environment.DIRECTORY_PICTURES.equals(type))
                            && lowerPath.startsWith(pubPath + "/")) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}

        String name = dir.getName().toLowerCase(Locale.ENGLISH);
        if (PROTECTED_NOMEDIA_NAMES.contains(name)) return true;
        if (lowerPath.contains("/dcim/") || lowerPath.contains("/pictures/")) return true;

        return false;
    }

    public static boolean ensureNomedia(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || !dir.canWrite()) {
            return false;
        }
        if (isProtectedNomediaDirectory(dir)) {
            return false;
        }
        File nomedia = new File(dir, ".nomedia");
        if (nomedia.exists()) {
            return true;
        }
        try {
            return nomedia.createNewFile();
        } catch (IOException | SecurityException e) {
            Log.w(TAG, "Unable to create .nomedia in " + dir.getAbsolutePath(), e);
            return false;
        }
    }

    public static boolean contentEquals(File origin, File target) {
        if (origin.length() != target.length()) return false;

        try (InputStream inStream1 = new BufferedInputStream(new FileInputStream(origin));
             InputStream inStream2 = new BufferedInputStream(new FileInputStream(target))) {
            int data;
            while ((data = inStream1.read()) != -1) {
                if (data != inStream2.read()) return false;
            }
            return true;
        }
        catch (IOException e) {
            return false;
        }
    }

    public static void getSizeAsync(File file, Callback<Long> callback) {
        Executors.newSingleThreadExecutor().execute(() -> getSize(file, callback));
    }

    private static void getSize(File file, Callback<Long> callback) {
        if (file == null) return;
        if (file.isFile()) {
            callback.call(file.length());
            return;
        }

        Stack<File> stack = new Stack<>();
        stack.push(file);

        while (!stack.isEmpty()) {
            File current = stack.pop();
            File[] files = current.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isDirectory()) {
                    stack.push(f);
                }
                else {
                    long length = f.length();
                    if (length > 0) callback.call(length);
                }
            }
        }
    }

    public static long getSize(Context context, String assetFile) {
        try (InputStream inStream = context.getAssets().open(assetFile)) {
            return inStream.available();
        }
        catch (IOException e) {
            return 0;
        }
    }

    public static long getInternalStorageSize() {
        File dataDir = Environment.getDataDirectory();
        StatFs stat = new StatFs(dataDir.getPath());
        long blockSize = stat.getBlockSizeLong();
        long totalBlocks = stat.getBlockCountLong();
        return totalBlocks * blockSize;
    }

    public static boolean isDirectory(Context context, String assetFile) {
        try {
            String[] files = context.getAssets().list(assetFile);
            return files != null && files.length > 0;
        }
        catch (IOException e) {
            return false;
        }
    }

    public static String toRelativePath(String basePath, String fullPath) {
        return StringUtils.removeEndSlash((fullPath.startsWith("/") ? "/" : "")+(new File(basePath).toURI().relativize(new File(fullPath).toURI()).getPath()));
    }

    public static int readInt(String path) {
        int result = 0;
        try {
            try (RandomAccessFile reader = new RandomAccessFile(path, "r")) {
                String line = reader.readLine();
                result = !line.isEmpty() ? Integer.parseInt(line) : 0;
            }
        }
        catch (Exception e) {}
        return result;
    }

    public static String readSymlink(File file) {
        try {
            return Files.readSymbolicLink(file.toPath()).toString();
        }
        catch (IOException e) {
            return "";
        }
    }

    public static String readAssetsFile(Context context, String fileName) {
        try {
            String l;
            AssetManager assetManager = context.getAssets();
            InputStream is = assetManager.open(fileName);

            BufferedReader reader = new BufferedReader(new InputStreamReader(is));
            StringBuilder sb = new StringBuilder();

            while ((l = reader.readLine()) != null) {
                sb.append(l);
            }

            reader.close();
            return sb.toString();
        } catch (IOException e) {
            return null;
        }
    }

    public static String getFileSuffix(File file) {
        return getFileSuffix(file.getAbsolutePath());
    }

    public static String getFileSuffix(String path) {
        try {
            int lastDotIndex = path.lastIndexOf('.');
            return path.substring(lastDotIndex + 1);
        } catch (Exception e) {
            return "";
        }
    }

    public static File getFileFromUri(Context context, Uri uri) {
        Log.d(TAG, "getFileFromUri called with URI: " + uri.toString());

        String filePath = getFilePathFromUriUsingSAF(context, uri);
        if (filePath != null) {
            File file = new File(filePath);
            if (file.exists()) {
                return file;
            }
        }

        try {
            InputStream inputStream = context.getContentResolver().openInputStream(uri);
            if (inputStream != null) {
                File tempFile = File.createTempFile("restore_", ".tmp", context.getCacheDir());
                try (FileOutputStream outputStream = new FileOutputStream(tempFile)) {
                    StreamUtils.copy(inputStream, outputStream);
                }
                return tempFile;
            }
        } catch (IOException e) {
            Log.e(TAG, "Failed to open URI: " + uri.toString(), e);
        }

        return null;
    }

    public static String getUriFileName(Context context, Uri uri) {
        String fileName = null;
        Cursor cursor = context.getContentResolver().query(uri, null, null, null, null);

        if (cursor != null && cursor.moveToFirst()) {
            int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
            if (nameIndex != -1)
                fileName = cursor.getString(nameIndex);
            cursor.close();
        }

        return fileName;
    }

    public static boolean saveBitmapToFile(Bitmap bitmap, File file) {
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.flush();
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Error saving bitmap to file: " + file.getAbsolutePath(), e);
            return false;
        }
    }

    public static boolean writeToBinaryFile(String filename, int position, int data) {
        try (RandomAccessFile file = new RandomAccessFile(filename, "rw")) {
           file.seek(position);
           file.write(data);
           return true;
        } catch (IOException e) {
            Log.e(TAG, "Failed to write data " + data + " at " + position + " to " + filename);
            return false;
        }
    }
}
