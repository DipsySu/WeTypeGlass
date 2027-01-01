package io.github.wetypeglass;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * 主题配置存储与实时推送：
 * - 激活后使用 LSPosed 托管的 MODE_WORLD_READABLE 写入，供微信输入法通过 XSharedPreferences 零授权读取；
 * - 保存时同步向微信输入法发送定向广播，实现不收起键盘的实时热换肤；
 * - ContentProvider 仅保留只读查询与 4 个有界运行状态数字上报。
 */
public final class StyleProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://" + ModuleIdentity.AUTHORITY + "/theme");
    static final String TARGET = "com.tencent.wetype";
    static final String FILE = "theme-json-v2";
    static final String COL_JSON = "json";
    static final String KEY_JSON = "payload";
    private static final String REPORT = "status-v1";
    @SuppressWarnings("deprecation")
    private static final int WORLD_READABLE = Context.MODE_WORLD_READABLE;

    /** 通过 LSPosed 的 MODE_WORLD_READABLE 托管机制判断模块是否已激活。 */
    static boolean isModuleActivated(Context context) {
        try {
            context.getSharedPreferences(FILE, WORLD_READABLE);
            return true;
        } catch (SecurityException ignored) {
            return false;
        }
    }

    static SharedPreferences themePrefs(Context context) {
        try {
            return context.getSharedPreferences(FILE, WORLD_READABLE);
        } catch (SecurityException ignored) {
            return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        }
    }

    /** 仅用于允许微信输入法将诊断状态数字回传至「运行状态」，不再阻塞主题配置读取。 */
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

    static ThemeSettings read(Context context) {
        return read(themePrefs(context));
    }

    static ThemeSettings read(SharedPreferences prefs) {
        return ThemeSettings.fromJson(prefs.getString(KEY_JSON, null));
    }

    static void write(SharedPreferences prefs, ThemeSettings settings) {
        prefs.edit().putString(KEY_JSON, settings.toJson()).apply();
    }

    static void save(Context context, ThemeSettings settings) {
        String json = settings.toJson();
        themePrefs(context).edit().putString(KEY_JSON, json).commit();
        try {
            context.getContentResolver().notifyChange(URI, null, 0);
        } catch (RuntimeException ignored) {
        }
        try {
            Intent broadcast = new Intent(ModuleIdentity.ACTION_THEME_CHANGED)
                    .setPackage(TARGET)
                    .putExtra(COL_JSON, json);
            context.sendBroadcast(broadcast);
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
        ThemeSettings settings = read(getContext());
        MatrixCursor row = new MatrixCursor(new String[]{COL_JSON}, 1);
        row.addRow(new Object[]{settings.toJson()});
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
