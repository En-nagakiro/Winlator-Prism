package com.winlator.cmod.core;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class EnvVars implements Iterable<String> {
    private final LinkedHashMap<String, String> data = new LinkedHashMap<>();

    public EnvVars() {}

    public EnvVars(String values) {
        putAll(values);
    }

    public EnvVars(Map<String, String> values) {
        putAll(values);
    }

    public void put(String name, Object value) {
        if (name == null || name.isEmpty()) return;
        data.put(name, String.valueOf(value));
    }

    public void putAll(String values) {
        if (values == null || values.isEmpty()) return;
        for (String token : tokenizeEnvString(values)) {
            int index = token.indexOf('=');
            if (index <= 0) continue;
            String name = token.substring(0, index);
            String value = token.substring(index + 1);
            data.put(name, value);
        }
    }

    public void putAll(EnvVars envVars) {
        if (envVars != null) data.putAll(envVars.data);
    }

    public void putAll(Map<String, String> values) {
        if (values == null) return;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (entry.getKey() != null && !entry.getKey().isEmpty() && entry.getValue() != null) {
                data.put(entry.getKey(), entry.getValue());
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

    public Map<String, String> toMap() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(data));
    }

    /**
     * Checks whether a space-delimited env string contains a key ("FOO") or exact key=value ("FOO=1"),
     * case-insensitively on the match. Replaces legacy comma-split Container.hasEnvVar().
     */
    public static boolean hasEnvVar(String rawEnvVars, String keyOrKeyValue) {
        if (rawEnvVars == null || rawEnvVars.isEmpty() || keyOrKeyValue == null) return false;
        String needle = keyOrKeyValue.trim();
        if (needle.isEmpty()) return false;
        EnvVars parsed = new EnvVars(rawEnvVars);
        int eq = needle.indexOf('=');
        if (eq > 0) {
            String targetKey = needle.substring(0, eq).trim();
            String targetVal = needle.substring(eq + 1).trim();
            for (Map.Entry<String, String> entry : parsed.data.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(targetKey)
                        && entry.getValue().trim().equalsIgnoreCase(targetVal)) {
                    return true;
                }
            }
            return false;
        }
        for (String key : parsed.data.keySet()) {
            if (key.equalsIgnoreCase(needle)) return true;
        }
        return false;
    }

    /**
     * Quote- and backslash-escape-aware tokenizer for space-delimited KEY=VALUE strings.
     * Supports escaped spaces (KEY=foo\ bar) as produced by toEscapedString() as well as
     * single/double quoted values (KEY="foo bar").
     */
    public static List<String> tokenizeEnvString(String values) {
        List<String> tokens = new ArrayList<>();
        if (values == null || values.isEmpty()) return tokens;
        StringBuilder current = new StringBuilder();
        char quote = 0;
        int len = values.length();
        for (int i = 0; i < len; i++) {
            char c = values.charAt(i);
            if (quote != 0) {
                if (c == '\\' && quote == '"' && i + 1 < len) {
                    char next = values.charAt(i + 1);
                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                        continue;
                    }
                }
                if (c == quote) {
                    quote = 0;
                } else {
                    current.append(c);
                }
            } else if (c == '\\' && i + 1 < len) {
                char next = values.charAt(i + 1);
                if (Character.isWhitespace(next) || next == '"' || next == '\'' || next == '\\') {
                    current.append(next);
                    i++;
                } else {
                    current.append(c);
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (Character.isWhitespace(c)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (current.length() > 0) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    @NonNull
    @Override
    public String toString() {
        return String.join(" ", toStringArray());
    }

    public String toEscapedString() {
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, String> entry : data.entrySet()) {
            if (result.length() > 0) result.append(' ');
            result.append(entry.getKey()).append('=').append(entry.getValue().replace(" ", "\\ "));
        }
        return result.toString();
    }

    public String[] toStringArray() {
        String[] stringArray = new String[data.size()];
        int index = 0;
        for (Map.Entry<String, String> entry : data.entrySet()) {
            stringArray[index++] = entry.getKey() + "=" + entry.getValue();
        }
        return stringArray;
    }

    @NonNull
    @Override
    public Iterator<String> iterator() {
        return data.keySet().iterator();
    }
}
