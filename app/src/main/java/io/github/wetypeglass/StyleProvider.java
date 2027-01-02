package io.github.wetypeglass;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * 主题配置存储与实时推送：
 * - 激活后使用 LSPosed 托管的 MODE_WORLD_READABLE 写入，供微信输入法通过 XSharedPreferences 零授权读取；
 * - 串行落盘成功后才向微信输入法发送签名权限受限的刷新通知广播，实现不收起键盘的实时热换肤；
 * - 首次升级时自动从 2.5.x 的 theme-v2 一次性迁移浅深配置与本机退格图标开关；
 * - ContentProvider 保留只读查询回退与 4 个有界运行状态数字上报。
 */
public final class StyleProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://" + ModuleIdentity.AUTHORITY + "/theme");
    static final String TARGET = "com.tencent.wetype";
    static final String FILE = "theme-json-v2";
    static final String COL_JSON = "json";
    static final String KEY_JSON = "payload";
    // 本机实验开关，不写入可分享的 ThemeSettings 与 .wtg 文件。
    static final String BACKSPACE_ICON = "backspace_icon";
    static final String KEY_CAT = "key_cat";
    // 旧版偏好、输入法的独立缓存和 35 列兼容查询共用的可选扩展。
    static final String RAMPS = "ramps_v1";
    private static final String LEGACY_FILE = "theme-v2";
    private static final String PROBE_FILE = "lsposed-probe";
    private static final String REPORT = "status-v1";
    private static final String[] LEGACY_KEYS = {
            "mode", "transparency", "blur", "roundness", "shine", "accent", "gradient", "strength", "hue1", "hue2",
            "dark_transparency", "dark_blur", "dark_roundness", "dark_shine", "dark_accent",
            "dark_gradient", "dark_strength", "dark_hue1", "dark_hue2", "press",
            "gravity", "dark_gravity", "optics_version",
            "light_x", "light_y", "pose", "shape", "finish", "cycle",
            "dark_light_x", "dark_light_y", "dark_pose", "dark_shape", "dark_finish", "dark_cycle"
    };

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "StylePersistence");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    @SuppressWarnings("deprecation")
    private static final int WORLD_READABLE = Context.MODE_WORLD_READABLE;
    private static volatile Boolean activated;
    private static boolean migrated;

    /**
     * 通过独立探针文件检测 LSPosed MODE_WORLD_READABLE 托管机制是否生效。
     * 不与 themePrefs 共用文件名，避免 ContextImpl 缓存 MODE_PRIVATE 实例导致未激活误报。
     */
    static boolean isModuleActivated(Context context) {
        Boolean cached = activated;
        if (cached != null) return cached;
        boolean result;
        try {
            context.getApplicationContext().getSharedPreferences(PROBE_FILE, WORLD_READABLE);
            result = true;
        } catch (SecurityException ignored) {
            result = false;
        }
        activated = result;
        return result;
    }

    static SharedPreferences themePrefs(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = isModuleActivated(app)
                ? app.getSharedPreferences(FILE, WORLD_READABLE)
                : app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        ensureMigrated(app, prefs);
        return prefs;
    }

    private static synchronized void ensureMigrated(Context app, SharedPreferences target) {
        if (migrated) return;
        if (target.contains(KEY_JSON) || target.contains(BACKSPACE_ICON) || target.contains(KEY_CAT)) {
            migrated = true;
            return;
        }
        try {
            File privateDir = new File(app.getDataDir(), "shared_prefs");
            // 1. 若先在未激活状态下写入了私有目录的 v2 配置，启用 LSPosed 后自动迁入托管目录。
            if (isModuleActivated(app)) {
                Map<String, Object> prevV2 = LegacyPrefsXml.read(new File(privateDir, FILE + ".xml"));
                if (prevV2 != null && (prevV2.containsKey(KEY_JSON) || prevV2.get(BACKSPACE_ICON) instanceof Boolean
                        || prevV2.get(KEY_CAT) instanceof Boolean)) {
                    Object payload = prevV2.get(KEY_JSON);
                    ThemeSettings decoded = payload == null || payload instanceof String
                            ? ThemeSettings.fromStoredPayload((String) payload) : null;
                    if (decoded != null) {
                        boolean icon = Boolean.TRUE.equals(prevV2.get(BACKSPACE_ICON));
                        if (target.edit().putString(KEY_JSON, decoded.toJson())
                                .putBoolean(KEY_CAT, Boolean.TRUE.equals(prevV2.get(KEY_CAT)))
                                .putBoolean(BACKSPACE_ICON, icon).commit()) {
                            migrated = true;
                        }
                        return;
                    }
                }
            }
            // 2. 尝试从当前偏好目录读取 2.5.x 的 theme-v2。
            SharedPreferences legacy = app.getSharedPreferences(LEGACY_FILE, Context.MODE_PRIVATE);
            if (legacy.contains("mode") || legacy.contains(BACKSPACE_ICON)) {
                ThemeSettings theme = legacy.contains("mode") ? read(legacy) : ThemeSettings.DEFAULT;
                boolean icon = legacy.getBoolean(BACKSPACE_ICON, false);
                if (target.edit().putString(KEY_JSON, theme.toJson()).putBoolean(BACKSPACE_ICON, icon).commit()) {
                    migrated = true;
                }
                return;
            }
            // 3. 启用 xposedsharedprefs 后，直接读取旧版留存在 getDataDir()/shared_prefs/theme-v2.xml 的配置。
            Map<String, Object> legacyXml = LegacyPrefsXml.read(new File(privateDir, LEGACY_FILE + ".xml"));
            if (legacyXml != null && (legacyXml.containsKey("mode") || legacyXml.containsKey(BACKSPACE_ICON))) {
                ThemeSettings theme = legacyXml.containsKey("mode")
                        ? readLegacyMap(legacyXml) : ThemeSettings.DEFAULT;
                boolean icon = Boolean.TRUE.equals(legacyXml.get(BACKSPACE_ICON));
                if (target.edit().putString(KEY_JSON, theme.toJson()).putBoolean(BACKSPACE_ICON, icon).commit()) {
                    migrated = true;
                }
                return;
            }
        } catch (RuntimeException ignored) {
        }
        migrated = true;
    }

    /** 读取 2.5.x 格式的 SharedPreferences（供模块升级迁移与输入法旧缓存迁移共用）。 */
    static ThemeSettings readBase(SharedPreferences prefs) {
        int count = prefs.contains(LEGACY_KEYS[ThemeSettings.DARK_OFFSET])
                ? LEGACY_KEYS.length : ThemeSettings.DARK_OFFSET;
        int[] values = ThemeSettings.DEFAULT.encode();
        for (int i = 0; i < count; i++) values[i] = prefs.getInt(LEGACY_KEYS[i], values[i]);
        return ThemeSettings.decode(count == values.length ? values : Arrays.copyOf(values, count));
    }

    private static ThemeSettings readLegacyMap(Map<String, Object> map) {
        int count = map.containsKey(LEGACY_KEYS[ThemeSettings.DARK_OFFSET])
                ? LEGACY_KEYS.length : ThemeSettings.DARK_OFFSET;
        int[] values = ThemeSettings.DEFAULT.encode();
        for (int i = 0; i < count; i++) {
            Object raw = map.get(LEGACY_KEYS[i]);
            if (raw instanceof Integer n) values[i] = n;
        }
        ThemeSettings base = ThemeSettings.decode(count == values.length ? values : Arrays.copyOf(values, count));
        if (count == values.length && map.get(RAMPS) instanceof String encoded) {
            try {
                return ThemeRamps.attach(base, encoded);
            } catch (IllegalArgumentException ignored) {
                // 扩展损坏时仍保留旧主题可用的两个色相。
            }
        }
        return base;
    }

    /** 仅用于允许微信输入法通过 ContentProvider 回退读取和回传诊断状态数字。 */
    static boolean grant(Context context) {
        try {
            context.getPackageManager().getApplicationInfo(TARGET, PackageManager.ApplicationInfoFlags.of(0));
            context.grantUriPermission(TARGET, URI,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return false;
        }
    }

    /**
     * True once the IME has read the theme and kept the grant. Until then a
     * force stop of either app silently drops it, so the page must say so.
     */
    static boolean linked(Context context) {
        try {
            for (UriPermission p : context.getContentResolver().getOutgoingPersistedUriPermissions())
                if (URI.equals(p.getUri()) && p.isReadPermission()) return true;
        } catch (RuntimeException ignored) { /* treat as not linked */ }
        return false;
    }

    static ThemeSettings read(Context context) {
        return read(themePrefs(context));
    }

    static ThemeSettings read(SharedPreferences prefs) {
        if (prefs.contains(KEY_JSON)) {
            // 现有 JSON 已包含扩展，绝不把陈旧的旁路色点附到当前主题。
            if (prefs.contains(RAMPS)) prefs.edit().remove(RAMPS).apply();
            return ThemeSettings.fromJson(prefs.getString(KEY_JSON, null));
        }
        if (!prefs.contains("mode")) return ThemeSettings.DEFAULT;
        ThemeSettings base = readBase(prefs);
        if (!prefs.contains(RAMPS)) return base;
        try {
            if (prefs.contains(LEGACY_KEYS[ThemeSettings.DARK_OFFSET]))
                return ThemeRamps.attach(base, prefs.getString(RAMPS, null));
        } catch (IllegalArgumentException | ClassCastException ignored) {
        }
        prefs.edit().remove(RAMPS).apply();
        return base;
    }

    /** 输入法缓存延续原来的按授权地址隔离的格式，旧进程也能读取两端色相。 */
    static SharedPreferences.Editor editTheme(SharedPreferences prefs, ThemeSettings settings) {
        int[] values = settings.encode();
        SharedPreferences.Editor edit = prefs.edit();
        for (int i=0;i<LEGACY_KEYS.length;i++) edit.putInt(LEGACY_KEYS[i],values[i]);
        String ramps = ThemeRamps.encode(settings);
        return ramps == null ? edit.remove(RAMPS) : edit.putString(RAMPS,ramps);
    }

    static boolean backspaceIcon(Context context) {
        return themePrefs(context).getBoolean(BACKSPACE_ICON, false);
    }

    static boolean keyCat(Context context) {
        return themePrefs(context).getBoolean(KEY_CAT, false);
    }

    static void save(Context context, ThemeSettings settings, Consumer<Boolean> callback) {
        Context app = context.getApplicationContext();
        String json = settings.toJson();
        IO.execute(() -> {
            boolean ok = false;
            try {
                ok = themePrefs(app).edit().putString(KEY_JSON, json).commit();
            } catch (RuntimeException ignored) {
            }
            if (ok) notifyHost(app);
            if (callback != null) {
                boolean committed = ok;
                MAIN.post(() -> callback.accept(committed));
            }
        });
    }

    static void saveBackspaceIcon(Context context, boolean enabled, Consumer<Boolean> callback) {
        saveLocalFlag(context, BACKSPACE_ICON, enabled, callback);
    }

    static void saveKeyCat(Context context, boolean enabled, Consumer<Boolean> callback) {
        saveLocalFlag(context, KEY_CAT, enabled, callback);
    }

    private static void saveLocalFlag(Context context, String key, boolean enabled, Consumer<Boolean> callback) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            boolean ok = false;
            try {
                ok = themePrefs(app).edit().putBoolean(key, enabled).commit();
            } catch (RuntimeException ignored) {
            }
            if (ok) notifyHost(app);
            if (callback != null) {
                boolean committed = ok;
                MAIN.post(() -> callback.accept(committed));
            }
        });
    }

    private static void notifyHost(Context app) {
        try {
            app.getContentResolver().notifyChange(URI, null, 0);
        } catch (RuntimeException ignored) {
        }
        try {
            // 仅发送无载荷刷新信号，由输入法从可信 XSharedPreferences/Provider 重读。
            Intent broadcast = new Intent(ModuleIdentity.ACTION_THEME_CHANGED).setPackage(TARGET);
            app.sendBroadcast(broadcast);
        } catch (RuntimeException ignored) {
        }
    }

    static SharedPreferences reports(Context context) {
        return context.getSharedPreferences(REPORT, Context.MODE_PRIVATE);
    }

    static GlassStatus status(Context context) {
        SharedPreferences p = reports(context);
        if (!p.contains("width")) return null;
        return new GlassStatus(
                p.getInt("width", 0),
                p.getInt("sheet", 0),
                p.getInt("backdrop", 0),
                p.getInt("module", 0));
    }

    static long statusTime(Context context) {
        return reports(context).getLong("time", 0);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        if (!URI.equals(uri) || !TARGET.equals(getCallingPackage())) {
            throw new SecurityException();
        }
        if (GlassStatus.SELECTION.equals(selection)) {
            GlassStatus s = GlassStatus.decode(args);
            if (s != null) {
                reports(getContext()).edit()
                        .putInt("width", s.width)
                        .putInt("sheet", s.sheet)
                        .putInt("backdrop", s.backdrop)
                        .putInt("module", s.module)
                        .putLong("time", System.currentTimeMillis())
                        .apply();
            }
            return null;
        }
        SharedPreferences prefs = themePrefs(getContext());
        ThemeSettings settings = ThemeSettings.fromStoredPayload(prefs.getString(KEY_JSON, null));
        // 输入法会缓存查询结果，解码失败时保留它上次成功读取的外观。
        if (settings == null) return null;
        Bundle extras = new Bundle();
        MatrixCursor row;
        if (projection != null && projection.length == 1 && COL_JSON.equals(projection[0])) {
            row = new MatrixCursor(new String[]{COL_JSON}, 1);
            row.addRow(new Object[]{settings.toJson()});
        } else {
            // 已在运行的旧输入法不传 projection，仍按位置读取全部 35 列。
            row = new MatrixCursor(LEGACY_KEYS, 1);
            int[] values = settings.encode();
            Object[] cells = new Object[values.length];
            for (int i = 0; i < cells.length; i++) cells[i] = values[i];
            row.addRow(cells);
            String ramps = ThemeRamps.encode(settings);
            if (ramps != null) extras.putString(RAMPS, ramps);
        }
        extras.putBoolean(BACKSPACE_ICON, prefs.getBoolean(BACKSPACE_ICON, false));
        extras.putBoolean(KEY_CAT, prefs.getBoolean(KEY_CAT, false));
        row.setExtras(extras);
        return row;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues v, String s, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String s, String[] args) {
        throw new UnsupportedOperationException();
    }
}
