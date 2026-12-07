package com.winlator.cmod.core;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public class KeyValueSet implements Iterable<String[]> {
    private final LinkedHashMap<String, String> entries = new LinkedHashMap<>();
    private final char delimiter;

    public KeyValueSet() {
        this("", ',');
    }

    public KeyValueSet(String data) {
        this(data, ',');
    }

    public KeyValueSet(String data, char delimiter) {
        this.delimiter = delimiter;
        parseInto(data);
    }

    private void parseInto(String data) {
        if (data == null || data.isEmpty()) return;
        int start = 0;
        int len = data.length();
        while (start < len) {
            int end = data.indexOf(delimiter, start);
            if (end == -1) end = len;
            if (start < end) {
                int eq = data.indexOf('=', start);
                if (eq == -1 || eq >= end) {
                    String key = data.substring(start, end);
                    if (!key.isEmpty()) entries.put(key, "");
                } else {
                    String key = data.substring(start, eq);
                    String value = data.substring(eq + 1, end);
                    if (!key.isEmpty()) entries.put(key, value);
                }
            }
            start = end + 1;
        }
    }

    public String get(String key) {
        if (key == null) return "";
        String value = entries.get(key);
        return value != null ? value : "";
    }

    public String get(String key, String fallback) {
        if (key == null) return fallback;
        return entries.containsKey(key) ? entries.get(key) : fallback;
    }

    public boolean has(String key) {
        return key != null && entries.containsKey(key);
    }

    public boolean getBoolean(String key, boolean fallback) {
        String value = get(key);
        if (value.isEmpty()) return fallback;
        return value.equals("1") || value.equals("t") || value.equalsIgnoreCase("true");
    }

    public int getInt(String key, int fallback) {
        String value = get(key);
        if (value.isEmpty()) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public float getFloat(String key, float fallback) {
        String value = get(key);
        try {
            if (!value.isEmpty()) return Float.parseFloat(value);
        } catch (NumberFormatException e) {
            // Ignore exception and return fallback
        }
        return fallback;
    }

    public void put(String key, Object value) {
        if (key == null || key.isEmpty()) return;
        entries.put(key, String.valueOf(value));
    }

    public void put(String key, float value) {
        put(key, String.valueOf(value));
    }

    public void remove(String key) {
        if (key != null) entries.remove(key);
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public Map<String, String> toMap() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }

    @NonNull
    @Override
    public Iterator<String[]> iterator() {
        final Iterator<Map.Entry<String, String>> it = entries.entrySet().iterator();
        return new Iterator<String[]>() {
            @Override
            public boolean hasNext() {
                return it.hasNext();
            }

            @Override
            public String[] next() {
                Map.Entry<String, String> entry = it.next();
                return new String[]{entry.getKey(), entry.getValue()};
            }
        };
    }

    @NonNull
    @Override
    public String toString() {
        if (entries.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            if (sb.length() > 0) sb.append(delimiter);
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }
}
