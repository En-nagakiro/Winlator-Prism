package com.winlator.cmod.core.config;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import org.json.JSONArray;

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

    public static List<DriverRepo> loadDriverRepos(Context context, int limit) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String jsonStr = prefs.getString(PREF_CUSTOM_DRIVER_REPOS, "");
        return parseDriverReposJson(jsonStr, limit);
    }

    public static List<DriverRepo> parseDriverReposJson(String jsonStr, int limit) {
        ArrayList<DriverRepo> result = new ArrayList<>();
        if (jsonStr == null || jsonStr.isEmpty()) {
            result.add(getStevenMxzRepo());
            result.add(new DriverRepo(
                    "Whitebelyash Drivers",
                    "https://api.github.com/repos/whitebelyash/AdrenoToolsDrivers/releases"
            ));
        } else {
            try {
                JSONArray array = new JSONArray(jsonStr);
                for (int i = 0; i < array.length(); i++) {
                    result.add(DriverRepo.fromJson(array.getJSONObject(i)));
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
