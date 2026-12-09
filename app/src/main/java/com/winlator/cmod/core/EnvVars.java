package com.winlator.cmod.core;

import androidx.annotation.NonNull;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class EnvVars implements Iterable<String> {
    private final LinkedHashMap<String, String> data = new LinkedHashMap<>();

    public EnvVars() {}

    public EnvVars(String values) {
        putAll(values);
    }

    public void put(String name, Object value) {
        data.put(name, String.valueOf(value));
    }

    public void putAll(String values) {
        if (values == null || values.isEmpty()) return;
        String[] parts = values.split(" ");
        for (String part : parts) {
            if (part == null || part.isEmpty()) continue;
            int index = part.indexOf("=");
            if (index <= 0) continue;
            String name = part.substring(0, index);
            String value = part.substring(index + 1);
            data.put(name, value);
        }
    }

    public void putAll(EnvVars envVars) {
        if (envVars == null) return;
        data.putAll(envVars.data);
    }

    public void putAllMergingCompositeKeys(String values) {
        if (values == null || values.isEmpty()) return;
        putAllMergingCompositeKeys(new EnvVars(values));
    }

    public void putAllMergingCompositeKeys(EnvVars incoming) {
        if (incoming == null) return;
        for (Map.Entry<String, String> entry : incoming.data.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if ("DXVK_CONFIG".equals(key) || "WINEDLLOVERRIDES".equals(key)) {
                mergeKeyValue(key, value, ";");
            } else if ("MESA_VK_WSI_DEBUG".equals(key)
                    || "VKD3D_CONFIG".equals(key)
                    || "TU_DEBUG".equals(key)) {
                mergeTokens(key, value, ",");
            } else {
                data.put(key, value);
            }
        }
    }

    public void mergeKeyValue(String name, String override, String delimiter) {
        String merged = mergeKeyValueList(get(name), override, delimiter);
        if (!merged.isEmpty()) {
            data.put(name, merged);
        }
    }

    public void mergeTokens(String name, String override, String delimiter) {
        String merged = mergeTokenList(get(name), override, delimiter);
        if (!merged.isEmpty()) {
            data.put(name, merged);
        }
    }

    public static String mergeKeyValueList(String base, String override, String delimiter) {
        LinkedHashMap<String, String> merged = new LinkedHashMap<>();
        parseKeyValueEntries(base, delimiter, merged);
        parseKeyValueEntries(override, delimiter, merged);
        if (merged.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : merged.entrySet()) {
            if (sb.length() > 0) sb.append(delimiter);
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }

    private static void parseKeyValueEntries(String raw, String delimiter, LinkedHashMap<String, String> out) {
        if (raw == null || raw.trim().isEmpty()) return;
        String[] entries = raw.split(Pattern.quote(delimiter));
        for (String entry : entries) {
            if (entry == null) continue;
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) continue;
            int eq = trimmed.indexOf('=');
            if (eq <= 0) continue;
            String key = trimmed.substring(0, eq).trim();
            String val = trimmed.substring(eq + 1).trim();
            if (!key.isEmpty() && !val.isEmpty()) {
                out.put(key, val);
            }
        }
    }

    public static String mergeTokenList(String base, String override, String delimiter) {
        LinkedHashMap<String, String> tokens = new LinkedHashMap<>();
        collectTokens(base, delimiter, tokens);
        collectTokens(override, delimiter, tokens);
        if (tokens.isEmpty()) return "";
        return String.join(delimiter, tokens.values());
    }

    public static String stripTokens(String raw, String delimiter, String... tokensToRemove) {
        if (raw == null || raw.trim().isEmpty()) return "";
        Set<String> remove = new HashSet<>();
        if (tokensToRemove != null) {
            for (String token : tokensToRemove) {
                if (token != null && !token.trim().isEmpty()) {
                    remove.add(token.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        LinkedHashMap<String, String> tokens = new LinkedHashMap<>();
        collectTokens(raw, delimiter, tokens);
        for (String key : remove) {
            tokens.remove(key);
        }
        if (tokens.isEmpty()) return "";
        return String.join(delimiter, tokens.values());
    }

    private static void collectTokens(String raw, String delimiter, LinkedHashMap<String, String> out) {
        if (raw == null || raw.trim().isEmpty()) return;
        String[] parts = raw.split(Pattern.quote(delimiter));
        for (String part : parts) {
            if (part == null) continue;
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if (!out.containsKey(lower)) {
                out.put(lower, trimmed);
            }
        }
    }

    public String get(String name) {
        return data.getOrDefault(name, "");
    }

    public void remove(String name) {
        data.remove(name);
    }

    public boolean has(String name) {
        return data.containsKey(name);
    }

    public void clear() {
        data.clear();
    }

    public boolean isEmpty() {
        return data.isEmpty();
    }

    @NonNull
    @Override
    public String toString() {
        return String.join(" ", toStringArray());
    }

    public String toEscapedString() {
        String result = "";
        for (String key : data.keySet()) {
            if (!result.isEmpty()) result += " ";
            String value = data.get(key);
            result += key+"="+value.replace(" ", "\\ ");
        }
        return result;
    }

    public String[] toStringArray() {
        String[] stringArray = new String[data.size()];
        int index = 0;
        for (String key : data.keySet()) stringArray[index++] = key+"="+data.get(key);
        return stringArray;
    }

    @NonNull
    @Override
    public Iterator<String> iterator() {
        return data.keySet().iterator();
    }
}
