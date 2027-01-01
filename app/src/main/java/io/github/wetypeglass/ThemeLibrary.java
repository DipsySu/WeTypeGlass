package io.github.wetypeglass;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 本机主题收藏库，按具名 JSON 序列化存储。 */
final class ThemeLibrary {
    static final int MAX_NAME = 24;
    private static final String FILE = "theme-library-v2";
    private static final String KEY = "entries";
    private static final String NAME = "name";
    private static final String THEME = "theme";

    static final class Entry {
        final String name;
        final ThemeSettings settings;

        Entry(String name, ThemeSettings settings) {
            this.name = name;
            this.settings = settings;
        }
    }

    private final SharedPreferences preferences;

    ThemeLibrary(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    List<Entry> entries() {
        return Collections.unmodifiableList(read());
    }

    boolean put(String name, ThemeSettings settings) {
        String clean = cleanName(name);
        if (clean == null || settings == null) return false;
        List<Entry> next = read();
        removeNamed(next, clean);
        next.add(0, new Entry(clean, settings));
        preferences.edit().putString(KEY, encode(next)).apply();
        return true;
    }

    boolean rename(String original, String name) {
        String clean = cleanName(name);
        if (clean == null) return false;
        List<Entry> next = read();
        int position = -1;
        for (int i = 0; i < next.size(); i++) {
            Entry entry = next.get(i);
            if (entry.name.equals(original)) position = i;
            else if (entry.name.equals(clean)) return false;
        }
        if (position < 0) return false;
        next.set(position, new Entry(clean, next.get(position).settings));
        preferences.edit().putString(KEY, encode(next)).apply();
        return true;
    }

    boolean move(String name, int direction) {
        if (direction != -1 && direction != 1) return false;
        List<Entry> next = read();
        for (int i = 0; i < next.size(); i++) {
            if (!next.get(i).name.equals(name)) continue;
            int target = i + direction;
            if (target < 0 || target >= next.size()) return false;
            Collections.swap(next, i, target);
            preferences.edit().putString(KEY, encode(next)).apply();
            return true;
        }
        return false;
    }

    boolean remove(String name) {
        String clean = cleanName(name);
        if (clean == null) return false;
        List<Entry> next = read();
        if (!removeNamed(next, clean)) return false;
        preferences.edit().putString(KEY, encode(next)).apply();
        return true;
    }

    private List<Entry> read() {
        String saved;
        try {
            saved = preferences.getString(KEY, "[]");
        } catch (RuntimeException ignored) {
            return new ArrayList<>();
        }
        if (saved == null) return new ArrayList<>();
        ArrayList<Entry> entries = new ArrayList<>();
        Set<String> names = new HashSet<>();
        try {
            JSONArray list = new JSONArray(saved);
            for (int i = 0; i < list.length(); i++) {
                try {
                    JSONObject item = list.getJSONObject(i);
                    String name = cleanName(item.optString(NAME, null));
                    String payload = item.optString(THEME, null);
                    if (name == null || payload == null || payload.isEmpty()) continue;
                    ThemeSettings decoded = ThemeSettings.fromJson(payload);
                    if (names.add(name)) entries.add(new Entry(name, decoded));
                } catch (JSONException | RuntimeException ignored) {
                    // 单条损坏记录不影响其余收藏加载
                }
            }
        } catch (JSONException | RuntimeException ignored) {
            // 整体损坏时视为空列表
        }
        return entries;
    }

    private static boolean removeNamed(List<Entry> entries, String name) {
        boolean removed = false;
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (name.equals(entries.get(i).name)) {
                entries.remove(i);
                removed = true;
            }
        }
        return removed;
    }

    private static String cleanName(String name) {
        if (name == null) return null;
        String clean = name.trim();
        return clean.isEmpty() || clean.length() > MAX_NAME ? null : clean;
    }

    private static String encode(List<Entry> entries) {
        JSONArray list = new JSONArray();
        for (Entry entry : entries) {
            JSONObject item = new JSONObject();
            try {
                item.put(NAME, entry.name);
                item.put(THEME, entry.settings.toJson());
                list.put(item);
            } catch (JSONException impossible) {
                throw new AssertionError(impossible);
            }
        }
        return list.toString();
    }
}
