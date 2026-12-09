package com.winlator.cmod.core.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class DriverRepoConfig {
    public static final String PREF_CUSTOM_DRIVER_REPOS = "custom_driver_repos";

    private DriverRepoConfig() {}

    public static DriverRepo getStevenMxzRepo() {
        return new DriverRepo(
                "StevenMXZ Turnip Drivers",
                "https://api.github.com/repos/StevenMXZ/freedreno_turnip-CI/releases"
        );
    }

    public static List<DriverRepo> parseDriverReposJson(String jsonStr, int limit) {
        return parseDriverReposJson(jsonStr, limit, null);
    }

    public static List<DriverRepo> parseDriverReposJson(String jsonStr, int limit, List<DriverRepo> defaultRepos) {
        ArrayList<DriverRepo> result = new ArrayList<>();
        if (jsonStr == null || jsonStr.isEmpty()) {
            if (defaultRepos != null && !defaultRepos.isEmpty()) {
                result.addAll(defaultRepos);
            } else {
                result.add(getStevenMxzRepo());
                result.add(new DriverRepo(
                        "Whitebelyash Drivers",
                        "https://api.github.com/repos/whitebelyash/AdrenoToolsDrivers/releases"
                ));
            }
        } else {
            try {
                JsonElement root = JsonParser.parseString(jsonStr);
                if (root.isJsonArray()) {
                    JsonArray array = root.getAsJsonArray();
                    for (JsonElement element : array) {
                        if (!element.isJsonObject()) continue;
                        JsonObject obj = element.getAsJsonObject();
                        String name = obj.has("name") && !obj.get("name").isJsonNull()
                                ? obj.get("name").getAsString() : "Unknown Repo";
                        String url = obj.has("url") && !obj.get("url").isJsonNull()
                                ? obj.get("url").getAsString() : "";
                        result.add(new DriverRepo(name, url));
                    }
                }
            } catch (Exception ignored) {
            }
        }
        for (int i = result.size() - 1; i >= 0; i--) {
            DriverRepo repo = result.get(i);
            String lowerName = repo.name != null ? repo.name.toLowerCase(Locale.ROOT) : "";
            String lowerUrl = repo.apiUrl != null ? repo.apiUrl.toLowerCase(Locale.ROOT) : "";
            if (lowerName.contains("kimchi") || lowerUrl.contains("k11mch1")
                    || lowerName.contains("weab-chan") || lowerUrl.contains("weab-chan")) {
                result.remove(i);
            }
        }
        if (limit > 0 && result.size() > limit) {
            return new ArrayList<>(result.subList(0, limit));
        }
        return result;
    }
}
