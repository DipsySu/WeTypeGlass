package io.github.wetypeglass;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 本机主题收藏库，按具名 JSON 序列化存储：
 * - 首次升级时自动从 2.5.x 的 theme-library-v1 迁移收藏名、参数与顺序；
 * - 遇到无法识别或更高版本的收藏条目时保留原文，不因编辑其他条目而覆盖或丢失。
 */
final class ThemeLibrary {
    static final int MAX_NAME = 24;
    private static final String FILE = "theme-library-v2";
    private static final String LEGACY_FILE = "theme-library-v1";
    private static final String KEY = "entries";
    private static final String NAME = "name";
    private static final String THEME = "theme";
    private static final String LEGACY_SETTINGS = "settings";

    static final class Entry {
        final String name;
        final ThemeSettings settings;

        Entry(String name, ThemeSettings settings) {
            this.name = name;
            this.settings = settings;
        }
    }

    /** 持久化记录：可识别条目保存 Entry，无法识别或更高版本条目原样保留 rawJson。 */
    static final class Stored {
        final Entry entry;
        final String rawJson;

        Stored(Entry entry, String rawJson) {
            this.entry = entry;
            this.rawJson = rawJson;
        }
    }

    enum Migration { READY, TOO_LARGE, FAILED }

    private final SharedPreferences preferences;
    final Migration migration;

    ThemeLibrary(Context context) {
        Context app = context.getApplicationContext();
        preferences = app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        migration = ensureMigrated(app);
    }

    private Migration ensureMigrated(Context app) {
        try {
            if (preferences.contains(KEY)) return Migration.READY;
            File privateDir = new File(app.getDataDir(), "shared_prefs");
            // 1. 若先在未激活状态下写入了私有目录的 v2 收藏，启用 LSPosed 后自动迁入。
            Map<String, Object> prevV2 = LegacyPrefsXml.readLibrary(new File(privateDir, FILE + ".xml"));
            if (prevV2 != null && prevV2.get(KEY) instanceof String rawV2 && isStoredArray(rawV2)) {
                // [] 表示用户已清空收藏。原样复制也能保留尚不认识的条目。
                return saveMigration(rawV2);
            }
            // 2. 尝试从当前偏好目录读取 2.5.x 的 theme-library-v1。
            SharedPreferences legacy = app.getSharedPreferences(LEGACY_FILE, Context.MODE_PRIVATE);
            String raw = legacy.getString(KEY, null);
            // 3. 启用 xposedsharedprefs 后，直接读取旧版留存在 getDataDir()/shared_prefs/theme-library-v1.xml 的收藏。
            if (raw == null || raw.isBlank()) {
                Map<String, Object> legacyXml = LegacyPrefsXml.readLibrary(new File(privateDir, LEGACY_FILE + ".xml"));
                if (legacyXml != null && legacyXml.get(KEY) instanceof String xmlRaw) {
                    raw = xmlRaw;
                }
            }
            if (raw == null || raw.isBlank()) return Migration.READY;
            List<Stored> migrated = parseLegacy(raw);
            return migrated.isEmpty() ? Migration.READY : saveMigration(encodeStored(migrated));
        } catch (LegacyPrefsXml.TooLarge error) {
            return Migration.TOO_LARGE;
        } catch (IOException | RuntimeException error) {
            return Migration.FAILED;
        }
    }

    private Migration saveMigration(String raw) {
        return preferences.edit().putString(KEY, raw).commit() ? Migration.READY : Migration.FAILED;
    }

    static boolean isStoredArray(String json) {
        try {
            ThemeCodec.splitJsonArrayElements(json);
            return true;
        } catch (ThemeFormatException ignored) {
            return false;
        }
    }

    List<Entry> entries() {
        List<Stored> stored = readStored();
        if (stored == null) return Collections.emptyList();
        List<Entry> visible = new ArrayList<>(stored.size());
        for (Stored item : stored) {
            if (item.entry != null) visible.add(item.entry);
        }
        return Collections.unmodifiableList(visible);
    }

    boolean put(String name, ThemeSettings settings) {
        String clean = cleanName(name);
        if (clean == null || settings == null) return false;
        List<Stored> next = readStored();
        if (next == null) return false;
        removeNamed(next, clean);
        next.add(0, new Stored(new Entry(clean, settings), null));
        preferences.edit().putString(KEY, encodeStored(next)).apply();
        return true;
    }

    boolean rename(String original, String name) {
        String clean = cleanName(name);
        if (clean == null) return false;
        List<Stored> next = readStored();
        if (next == null) return false;
        int position = -1;
        for (int i = 0; i < next.size(); i++) {
            Entry entry = next.get(i).entry;
            if (entry == null) continue;
            if (entry.name.equals(original)) position = i;
            else if (entry.name.equals(clean)) return false;
        }
        if (position < 0) return false;
        next.set(position, new Stored(new Entry(clean, next.get(position).entry.settings), null));
        preferences.edit().putString(KEY, encodeStored(next)).apply();
        return true;
    }

    boolean move(String name, int direction) {
        if (direction != -1 && direction != 1) return false;
        List<Stored> next = readStored();
        if (next == null) return false;
        int current = -1;
        for (int i = 0; i < next.size(); i++) {
            Entry entry = next.get(i).entry;
            if (entry != null && entry.name.equals(name)) {
                current = i;
                break;
            }
        }
        if (current < 0) return false;
        int target = current + direction;
        while (target >= 0 && target < next.size() && next.get(target).entry == null) {
            target += direction;
        }
        if (target < 0 || target >= next.size()) return false;
        Collections.swap(next, current, target);
        preferences.edit().putString(KEY, encodeStored(next)).apply();
        return true;
    }

    boolean remove(String name) {
        String clean = cleanName(name);
        if (clean == null) return false;
        List<Stored> next = readStored();
        if (next == null || !removeNamed(next, clean)) return false;
        preferences.edit().putString(KEY, encodeStored(next)).apply();
        return true;
    }

    private List<Stored> readStored() {
        // 阻止首笔编辑生成 entries 键，否则重新打开时会永久跳过尚未成功的迁移。
        if (migration != Migration.READY) return null;
        String saved;
        try {
            saved = preferences.getString(KEY, "[]");
        } catch (RuntimeException ignored) {
            return null;
        }
        return parseStored(saved);
    }

    /** 解析 v2 收藏 JSON 数组，可识别条目解码为 Entry，未来/异常条目保留 rawJson。 */
    static List<Stored> parseStored(String saved) {
        ArrayList<Stored> items = new ArrayList<>();
        if (saved == null || saved.isBlank()) return items;
        Set<String> names = new HashSet<>();
        try {
            List<String> elements = ThemeCodec.splitJsonArrayElements(saved);
            for (String raw : elements) {
                Stored parsed = parseStoredElement(raw, names);
                if (parsed != null) items.add(parsed);
            }
        } catch (ThemeFormatException | RuntimeException ignored) {
        }
        return items;
    }

    private static Stored parseStoredElement(String raw, Set<String> names) {
        try {
            Map<String, Object> item = ThemeCodec.parseObject(raw);
            Object nameObj = item.get(NAME);
            Object themeObj = item.get(THEME);
            if (nameObj instanceof String rawName && themeObj instanceof String payload) {
                String clean = cleanName(rawName);
                ThemeSettings decoded = clean == null ? null : ThemeSettings.tryFromJson(payload);
                if (decoded != null) {
                    if (names.add(clean)) {
                        return new Stored(new Entry(clean, decoded), null);
                    }
                    return null;
                }
            }
        } catch (ThemeFormatException | RuntimeException ignored) {
        }
        // 无法解码（如更高版本字段或未来结构）时原样保留，不覆写为 DEFAULT。
        return new Stored(null, raw);
    }

    /** 解析 2.5.x 的 theme-library-v1 收藏 JSON，按原顺序迁移。 */
    static List<Stored> parseLegacy(String saved) {
        ArrayList<Stored> items = new ArrayList<>();
        if (saved == null || saved.isBlank()) return items;
        Set<String> names = new HashSet<>();
        try {
            List<String> elements = ThemeCodec.splitJsonArrayElements(saved);
            for (String raw : elements) {
                try {
                    Map<String, Object> item = ThemeCodec.parseObject(raw);
                    Object nameObj = item.get(NAME);
                    Object listObj = item.get(LEGACY_SETTINGS);
                    if (!(nameObj instanceof String rawName) || !(listObj instanceof List<?> encoded)) continue;
                    String name = cleanName(rawName);
                    if (name == null) continue;
                    int size = encoded.size();
                    if (size != ThemeSettings.LEGACY_SIZE && size != ThemeSettings.V23_SIZE
                            && size != ThemeSettings.SIZE) {
                        continue;
                    }
                    int[] values = new int[size];
                    boolean ok = true;
                    for (int i = 0; i < size; i++) {
                        Object v = encoded.get(i);
                        if (v instanceof Integer n) values[i] = n;
                        else {
                            ok = false;
                            break;
                        }
                    }
                    if (ok && names.add(name)) {
                        ThemeSettings theme = ThemeSettings.decode(values);
                        if (size == ThemeSettings.SIZE && item.get("ramps_v1") instanceof String ramps) {
                            try {
                                theme = ThemeRamps.attach(theme, ramps);
                            } catch (IllegalArgumentException ignored) {
                                // 旧版将扩展和基础外观分开保存。扩展损坏时仍可恢复基础外观。
                            }
                        }
                        items.add(new Stored(new Entry(name, theme), null));
                    }
                } catch (ThemeFormatException | RuntimeException ignored) {
                }
            }
        } catch (ThemeFormatException | RuntimeException ignored) {
        }
        return items;
    }

    static String encodeStored(List<Stored> items) {
        StringBuilder out = new StringBuilder();
        out.append('[');
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) out.append(',');
            Stored item = items.get(i);
            if (item.entry != null) {
                out.append("{\"name\":");
                ThemeCodec.appendString(out, item.entry.name);
                out.append(",\"theme\":");
                ThemeCodec.appendString(out, item.entry.settings.toJson());
                out.append('}');
            } else {
                out.append(item.rawJson);
            }
        }
        out.append(']');
        return out.toString();
    }

    private static boolean removeNamed(List<Stored> entries, String name) {
        boolean removed = false;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry entry = entries.get(i).entry;
            if (entry != null && name.equals(entry.name)) {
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
}
