package com.winlator.cmod.core.config;

import java.util.HashMap;
import java.util.Map;

public final class GraphicsDriverConfigParser {
    private GraphicsDriverConfigParser() {}

    public static HashMap<String, String> parseGraphicsDriverConfig(String graphicsDriverConfig) {
        HashMap<String, String> mappedConfig = new HashMap<>();
        if (graphicsDriverConfig == null || graphicsDriverConfig.isEmpty()) {
            return mappedConfig;
        }
        String[] configElements = graphicsDriverConfig.split(";");
        for (String element : configElements) {
            if (element.isEmpty()) continue;
            String[] splittedElement = element.split("=", 2);
            String key = splittedElement[0];
            String value = splittedElement.length > 1 ? splittedElement[1] : "";
            mappedConfig.put(key, value);
        }
        return mappedConfig;
    }

    public static String toGraphicsDriverConfig(Map<String, String> config) {
        if (config == null || config.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : config.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(entry.getKey()).append('=').append(entry.getValue() != null ? entry.getValue() : "");
        }
        return sb.toString();
    }

    public static String getVersion(String graphicsDriverConfig) {
        HashMap<String, String> config = parseGraphicsDriverConfig(graphicsDriverConfig);
        return config.get("version");
    }

    public static String getExtensionsBlacklist(String graphicsDriverConfig) {
        HashMap<String, String> config = parseGraphicsDriverConfig(graphicsDriverConfig);
        return config.get("blacklistedExtensions");
    }
}
