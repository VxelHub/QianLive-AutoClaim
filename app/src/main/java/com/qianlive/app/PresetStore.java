package com.qianlive.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class PresetStore {
    static final String[] NAMES = {
            "Chest Plot 1", "Chest Plot 2", "Chest Plot 3",
            "Scan Timer", "Tap After Timer", "Close UI"
    };

    static final class Area {
        final String name;
        float x, y, width, height;

        Area(String name, float x, float y, float width, float height) {
            this.name = name;
            this.x = clamp(x, 0f, 0.95f);
            this.y = clamp(y, 0f, 0.95f);
            this.width = clamp(width, 0.06f, 1f);
            this.height = clamp(height, 0.04f, 1f);
        }

        Area copy() {
            return new Area(name, x, y, width, height);
        }
    }

    private static final String PREFS = "qianlive_prefs";
    private static final String KEY_AREAS = "areas_v1";
    private static final String KEY_STATUS = "last_status";

    private PresetStore() { }

    static List<Area> defaults() {
        return new ArrayList<>(Arrays.asList(
                new Area(NAMES[0], 0.04f, 0.43f, 0.34f, 0.085f),
                new Area(NAMES[1], 0.04f, 0.54f, 0.34f, 0.085f),
                new Area(NAMES[2], 0.04f, 0.65f, 0.34f, 0.085f),
                new Area(NAMES[3], 0.60f, 0.75f, 0.34f, 0.09f),
                new Area(NAMES[4], 0.60f, 0.62f, 0.34f, 0.09f),
                new Area(NAMES[5], 0.60f, 0.49f, 0.34f, 0.09f)
        ));
    }

    static List<Area> load(Context context) {
        String raw = prefs(context).getString(KEY_AREAS, null);
        if (raw == null) return defaults();
        try {
            return fromJson(new JSONObject(raw));
        } catch (Exception ignored) {
            return defaults();
        }
    }

    static void save(Context context, List<Area> areas) {
        try {
            prefs(context).edit().putString(KEY_AREAS, toJson(areas).toString()).apply();
        } catch (JSONException ignored) { }
    }

    static JSONObject toJson(List<Area> areas) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("app", "QianLive");
        root.put("presetVersion", 1);
        JSONArray list = new JSONArray();
        for (Area area : areas) {
            JSONObject item = new JSONObject();
            item.put("name", area.name);
            item.put("x", area.x);
            item.put("y", area.y);
            item.put("width", area.width);
            item.put("height", area.height);
            list.put(item);
        }
        root.put("areas", list);
        return root;
    }

    static List<Area> fromJson(JSONObject root) throws JSONException {
        JSONArray list = root.getJSONArray("areas");
        List<Area> output = defaults();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null) continue;
            String name = item.optString("name", "");
            for (Area area : output) {
                if (area.name.equals(name)) {
                    area.x = clamp((float) item.optDouble("x", area.x), 0f, 0.95f);
                    area.y = clamp((float) item.optDouble("y", area.y), 0f, 0.95f);
                    area.width = clamp((float) item.optDouble("width", area.width), 0.06f, 1f);
                    area.height = clamp((float) item.optDouble("height", area.height), 0.04f, 1f);
                }
            }
        }
        return output;
    }

    static void saveStatus(Context context, String status) {
        prefs(context).edit().putString(KEY_STATUS, status).apply();
    }

    static String loadStatus(Context context) {
        return prefs(context).getString(KEY_STATUS, "Siap. Berikan izin untuk memulai.");
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
