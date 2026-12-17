package com.winlator.cmod.core;

import com.winlator.cmod.math.Mathf;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;

public class WineRegistryEditor implements Closeable {
    private final File file;
    private File cloneFile = null;
    private boolean modified = false;
    private boolean createKeyIfNotExist = true;
    private int lastParentKeyPosition = 0;
    private String lastParentKey = "";

    public static class Location {
        public final int offset;
        public final int start;
        public final int end;

        public Location(int offset, int start, int end) {
            this.offset = offset;
            this.start = start;
            this.end = end;
        }

        public int length() {
            return end - start;
        }
    }

    public WineRegistryEditor(File file) {
        this.file = file;
    }

    private File getReadFile() {
        return cloneFile != null ? cloneFile : file;
    }

    private boolean ensureCloneFile() {
        if (cloneFile != null && cloneFile.isFile()) return true;
        File temp = FileUtils.createTempFile(file.getParentFile(), FileUtils.getBasename(file.getPath()));
        if (!file.isFile()) {
            try {
                temp.createNewFile();
                cloneFile = temp;
                return true;
            } catch (IOException e) {
                temp.delete();
                return false;
            }
        }
        if (FileUtils.copy(file, temp)) {
            cloneFile = temp;
            return true;
        }
        temp.delete();
        return false;
    }

    private static String escape(String str) {
        return str.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String unescape(String str) {
        return str.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static boolean lineHasName(String line) {
        int index;
        return (index = line.indexOf('"')) != -1 &&
                (index = line.indexOf('"', index)) != -1 &&
                (index = line.indexOf('=', index)) != -1;
    }

    private static boolean replaceFile(File src, File dst) {
        if (src.renameTo(dst)) return true;
        try {
            java.nio.file.Files.move(src.toPath(), dst.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public void close() {
        if (cloneFile != null) {
            if (modified && cloneFile.exists()) {
                if (!replaceFile(cloneFile, file)) {
                    cloneFile.delete();
                }
            } else {
                cloneFile.delete();
            }
        }
    }

    private void resetLastParentKeyPositionIfNeed(String newKey) {
        int lastIndex = newKey.lastIndexOf("\\");
        if (lastIndex == -1) {
            lastParentKeyPosition = 0;
            lastParentKey = "";
            return;
        }

        String parentKey = newKey.substring(0, lastIndex);
        if (!parentKey.equals(lastParentKey)) lastParentKeyPosition = 0;
        lastParentKey = parentKey;
    }

    public void setCreateKeyIfNotExist(boolean createKeyIfNotExist) {
        this.createKeyIfNotExist = createKeyIfNotExist;
    }

    private static void skipFully(BufferedReader reader, long count) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            long skipped = reader.skip(remaining);
            if (skipped <= 0) {
                if (reader.read() == -1) break;
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }

    private Location createKey(String key) {
        if (!ensureCloneFile()) return null;
        lastParentKeyPosition = 0;
        Location location = getParentKeyLocation(key);
        boolean success = false;
        int offset = 0;
        int totalLength = 0;

        char[] buffer = new char[StreamUtils.BUFFER_SIZE];
        File tempFile = FileUtils.createTempFile(file.getParentFile(), FileUtils.getBasename(file.getPath()));

        try (BufferedReader reader = new BufferedReader(new FileReader(cloneFile), StreamUtils.BUFFER_SIZE);
             BufferedWriter writer = new BufferedWriter(new FileWriter(tempFile), StreamUtils.BUFFER_SIZE)) {

            int length;
            if (location != null) {
                int end = location.end + 1;
                for (int i = 0; i < end; ) {
                    int toRead = Math.min(buffer.length, end - i);
                    length = reader.read(buffer, 0, toRead);
                    if (length <= 0) break;
                    writer.write(buffer, 0, length);
                    totalLength += length;
                    i += length;
                }
            } else {
                while ((length = reader.read(buffer)) != -1) {
                    writer.write(buffer, 0, length);
                    totalLength += length;
                }
            }

            offset = totalLength;
            long ticks1601To1970 = 86400L * (369 * 365 + 89) * 10000000;
            long currentTime = System.currentTimeMillis() + ticks1601To1970;
            String content = "\n[" + escape(key) + "] " + ((currentTime - ticks1601To1970) / 1000) +
                    String.format(Locale.ENGLISH, "\n#time=%x%08x", currentTime >> 32, (int) currentTime) + "\n";
            writer.write(content);
            totalLength += content.length() - 1;

            while ((length = reader.read(buffer)) != -1) writer.write(buffer, 0, length);
            success = true;
        } catch (IOException e) {
        }

        if (success && replaceFile(tempFile, cloneFile)) {
            modified = true;
            return new Location(offset, totalLength, totalLength);
        } else {
            tempFile.delete();
            return null;
        }
    }

    public String getStringValue(String key, String name) {
        return getStringValue(key, name, null);
    }

    public String getStringValue(String key, String name, String fallback) {
        String value = getRawValue(key, name);
        return value != null ? value.substring(1, value.length() - 1) : fallback;
    }

    public void setStringValue(String key, String name, String value) {
        setRawValue(key, name, value != null ? "\"" + escape(value) + "\"" : "\"\"");
    }

    public Integer getDwordValue(String key, String name) {
        return getDwordValue(key, name, null);
    }

    public Integer getDwordValue(String key, String name, Integer fallback) {
        String value = getRawValue(key, name);
        return value != null ? Integer.decode("0x" + value.substring(6)) : fallback;
    }

    public void setDwordValue(String key, String name, int value) {
        setRawValue(key, name, "dword:" + String.format("%08x", value));
    }

    public void setHexValue(String key, String name, String value) {
        int start = (int) Mathf.roundTo(name.length(), 2) + 7;
        StringBuilder lines = new StringBuilder();
        for (int i = 0, j = start; i < value.length(); i++) {
            if (i > 0 && (i % 2) == 0) lines.append(",");
            if (j++ > 56) {
                lines.append("\\\n  ");
                j = 8;
            }
            lines.append(value.charAt(i));
        }
        setRawValue(key, name, "hex:" + lines);
    }

    public void setHexValue(String key, String name, byte[] bytes) {
        StringBuilder data = new StringBuilder();
        for (byte b : bytes)
            data.append(String.format(Locale.ENGLISH, "%02x", Byte.toUnsignedInt(b)));
        setHexValue(key, name, data.toString());
    }

    private String getRawValue(String key, String name) {
        lastParentKeyPosition = 0;
        Location keyLocation = getKeyLocation(key);
        if (keyLocation == null) return null;

        Location valueLocation = getValueLocation(keyLocation, name);
        if (valueLocation == null) return null;
        boolean success = false;
        char[] buffer = new char[valueLocation.length()];
        File readFile = getReadFile();
        if (!readFile.isFile()) return null;

        try (BufferedReader reader = new BufferedReader(new FileReader(readFile), StreamUtils.BUFFER_SIZE)) {
            skipFully(reader, valueLocation.start);
            int totalRead = 0;
            while (totalRead < buffer.length) {
                int read = reader.read(buffer, totalRead, buffer.length - totalRead);
                if (read <= 0) break;
                totalRead += read;
            }
            success = totalRead == buffer.length;
        } catch (IOException e) {
        }
        return success ? unescape(new String(buffer)) : null;
    }

    private boolean rawValueMatches(Location valueLocation, String expectedRawValue) {
        if (valueLocation == null || expectedRawValue == null) return false;
        if (valueLocation.length() != expectedRawValue.length()) return false;
        File readFile = getReadFile();
        if (!readFile.isFile()) return false;
        char[] buffer = new char[valueLocation.length()];
        try (BufferedReader reader = new BufferedReader(new FileReader(readFile), StreamUtils.BUFFER_SIZE)) {
            skipFully(reader, valueLocation.start);
            int totalRead = 0;
            while (totalRead < buffer.length) {
                int read = reader.read(buffer, totalRead, buffer.length - totalRead);
                if (read <= 0) break;
                totalRead += read;
            }
            if (totalRead != buffer.length) return false;
            for (int i = 0; i < buffer.length; i++) {
                if (buffer[i] != expectedRawValue.charAt(i)) return false;
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void setRawValue(String key, String name, String value) {
        resetLastParentKeyPositionIfNeed(key);

        Location keyLocation = getKeyLocation(key);
        if (keyLocation == null) {
            if (createKeyIfNotExist) {
                keyLocation = createKey(key);
            } else return;
        }
        if (keyLocation == null) return;

        Location valueLocation = getValueLocation(keyLocation, name);
        if (valueLocation != null && rawValueMatches(valueLocation, value)) {
            return;
        }
        if (!ensureCloneFile()) return;
        char[] buffer = new char[StreamUtils.BUFFER_SIZE];
        boolean success = false;

        File tempFile = FileUtils.createTempFile(file.getParentFile(), FileUtils.getBasename(file.getPath()));

        try (BufferedReader reader = new BufferedReader(new FileReader(cloneFile), StreamUtils.BUFFER_SIZE);
             BufferedWriter writer = new BufferedWriter(new FileWriter(tempFile), StreamUtils.BUFFER_SIZE)) {

            int length;
            int end = valueLocation != null ? valueLocation.start : keyLocation.end;
            for (int i = 0; i < end; ) {
                int toRead = Math.min(buffer.length, end - i);
                length = reader.read(buffer, 0, toRead);
                if (length <= 0) break;
                writer.write(buffer, 0, length);
                i += length;
            }

            if (valueLocation == null) {
                writer.write("\n" + (name != null ? "\"" + escape(name) + "\"" : "@") + "=" + value);
            } else {
                writer.write(value);
                skipFully(reader, valueLocation.length());
            }

            while ((length = reader.read(buffer)) != -1) writer.write(buffer, 0, length);
            success = true;
        } catch (IOException e) {
        }

        if (success && replaceFile(tempFile, cloneFile)) {
            modified = true;
        } else tempFile.delete();
    }

    public void removeValue(String key, String name) {
        lastParentKeyPosition = 0;
        Location keyLocation = getKeyLocation(key);
        if (keyLocation == null) return;

        Location valueLocation = getValueLocation(keyLocation, name);
        if (valueLocation == null) return;
        removeRegion(valueLocation);
    }

    public boolean removeKey(String key) {
        return removeKey(key, false);
    }

    public boolean removeKey(String key, boolean removeTree) {
        lastParentKeyPosition = 0;
        boolean removed = false;
        if (removeTree) {
            Location location;
            while ((location = getKeyLocation(key, true)) != null) {
                if (removeRegion(location)) removed = true;
            }
        } else {
            Location location = getKeyLocation(key, false);
            if (location != null && removeRegion(location)) removed = true;
        }
        return removed;
    }

    private boolean removeRegion(Location location) {
        if (!ensureCloneFile()) return false;
        char[] buffer = new char[StreamUtils.BUFFER_SIZE];
        boolean success = false;

        File tempFile = FileUtils.createTempFile(file.getParentFile(), FileUtils.getBasename(file.getPath()));

        try (BufferedReader reader = new BufferedReader(new FileReader(cloneFile), StreamUtils.BUFFER_SIZE);
             BufferedWriter writer = new BufferedWriter(new FileWriter(tempFile), StreamUtils.BUFFER_SIZE)) {

            int totalWritten = 0;
            char lastChar = 0;
            int length;
            for (int i = 0; i < location.offset; ) {
                int toRead = Math.min(buffer.length, location.offset - i);
                length = reader.read(buffer, 0, toRead);
                if (length <= 0) break;
                writer.write(buffer, 0, length);
                lastChar = buffer[length - 1];
                totalWritten += length;
                i += length;
            }

            boolean skipLine = totalWritten > 1 && lastChar == '\n';
            skipFully(reader, location.end - location.offset + (skipLine ? 1 : 0));
            while ((length = reader.read(buffer)) != -1) writer.write(buffer, 0, length);
            success = true;
        } catch (IOException e) {
        }

        if (success && replaceFile(tempFile, cloneFile)) {
            modified = true;
            return true;
        } else {
            tempFile.delete();
            return false;
        }
    }

    private Location getKeyLocation(String key) {
        return getKeyLocation(key, false);
    }

    private Location getKeyLocation(String key, boolean keyAsPrefix) {
        File readFile = getReadFile();
        if (!readFile.isFile()) return null;
        try (BufferedReader reader = new BufferedReader(new FileReader(readFile), StreamUtils.BUFFER_SIZE)) {
            int lastIndex = key.lastIndexOf("\\");
            String parentKey = lastParentKeyPosition == 0 && lastIndex != -1 ? "[" + escape(key.substring(0, lastIndex)) : null;

            if (lastParentKeyPosition > 0) skipFully(reader, lastParentKeyPosition);
            key = "[" + escape(key) + (!keyAsPrefix ? "]" : "");
            int totalLength = lastParentKeyPosition;
            int start = -1;
            int end = -1;
            int emptyLines = 0;
            int offset = 0;

            String line;
            while ((line = reader.readLine()) != null) {
                if (start == -1) {
                    if (parentKey != null && line.startsWith(parentKey)) {
                        lastParentKeyPosition = totalLength;
                        parentKey = null;
                    }

                    if (parentKey == null && line.startsWith(key)) {
                        offset = totalLength - 1;
                        start = totalLength + line.length() + 1;
                    }
                } else {
                    if (line.startsWith("[")) {
                        end = Math.max(-1, totalLength - emptyLines - 1);
                        break;
                    } else emptyLines = line.isEmpty() ? emptyLines + 1 : 0;
                }
                totalLength += line.length() + 1;
            }

            if (end == -1) end = totalLength - 1;
            return start != -1 ? new Location(offset, start, end) : null;
        } catch (IOException e) {
            return null;
        }
    }

    private Location getParentKeyLocation(String key) {
        String[] parts = key.split("\\\\");
        ArrayList<String> stack = new ArrayList<>(Arrays.asList(parts).subList(0, parts.length - 1));

        while (!stack.isEmpty()) {
            String currentKey = String.join("\\", stack);
            Location location = getKeyLocation(currentKey, true);
            if (location != null) return location;
            stack.remove(stack.size() - 1);
        }

        return null;
    }

    private Location getValueLocation(Location keyLocation, String name) {
        if (keyLocation.start == keyLocation.end) return null;
        File readFile = getReadFile();
        if (!readFile.isFile()) return null;
        try (BufferedReader reader = new BufferedReader(new FileReader(readFile), StreamUtils.BUFFER_SIZE)) {
            skipFully(reader, keyLocation.start);
            name = name != null ? "\"" + escape(name) + "\"=" : "@=";
            int totalLength = 0;
            int start = -1;
            int end = -1;
            int offset = 0;

            String line;
            while ((line = reader.readLine()) != null && totalLength < keyLocation.length()) {
                if (start == -1) {
                    if (line.startsWith(name)) {
                        offset = totalLength - 1;
                        start = totalLength + name.length();
                    }
                } else {
                    if (line.isEmpty() || lineHasName(line)) {
                        end = totalLength - 1;
                        break;
                    }
                }
                totalLength += line.length() + 1;
            }

            if (end == -1) end = totalLength - 1;
            return start != -1 ? new Location(keyLocation.start + offset, keyLocation.start + start, keyLocation.start + end) : null;
        } catch (IOException e) {
            return null;
        }
    }

    public void importReg(String regFile) {
        try {
            JSONObject jobj = new JSONObject(regFile);
            Iterator<String> iterator = jobj.keys();
            while (iterator.hasNext()) {
                String key = iterator.next();
                JSONArray entries = jobj.getJSONArray(key);
                for (int i = 0; i < entries.length(); i++) {
                    JSONObject entry = entries.getJSONObject(i);
                    String type = entry.getString("type");
                    String name = (entry.getString("name").isEmpty()) ? null : entry.getString("name");
                    String value = entry.getString("value");
                    switch (type) {
                        case "String":
                            setStringValue(key, name, value);
                            break;
                        case "Dword":
                            setDwordValue(key, name, Integer.parseInt(value));
                            break;
                        default:
                            break;
                    }
                }
            }
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
    }
}
