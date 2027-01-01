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

/** Private preferences. Only the granted read URI exposes bounded theme values. */
public final class StyleProvider extends ContentProvider {
    // In the hooked process getPackageName() would return the IME's ID.
    static final Uri URI = Uri.parse("content://" + ModuleIdentity.AUTHORITY + "/theme");
    static final String TARGET = "com.tencent.wetype";
    private static final String FILE = "theme-v2";
    private static final String REPORT = "status-v1";
    // Local to this device. Keep the preference out of the frozen theme row and .wtg files.
    static final String BACKSPACE_ICON = "backspace_icon";
    private static final String[] KEYS = {
            "mode","transparency","blur","roundness","shine","accent","gradient","strength","hue1","hue2",
            "dark_transparency","dark_blur","dark_roundness","dark_shine","dark_accent",
            "dark_gradient","dark_strength","dark_hue1","dark_hue2","press",
            "gravity","dark_gravity","optics_version",
            "light_x","light_y","pose","shape","finish","cycle",
            "dark_light_x","dark_light_y","dark_pose","dark_shape","dark_finish","dark_cycle"
    };

    static boolean grant(Context context) {
        try {
            // grantUriPermission may silently do nothing for a missing package.
            context.getPackageManager().getApplicationInfo(TARGET, PackageManager.ApplicationInfoFlags.of(0));
            context.grantUriPermission(TARGET, URI, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) { return false; }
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
        return read(context.getSharedPreferences(FILE, Context.MODE_PRIVATE));
    }

    // Both the module and the IME cache use the same column order. With an
    // older file, decode just the first profile and copy it to both modes.
    static ThemeSettings read(SharedPreferences prefs) {
        int count = prefs.contains(KEYS[ThemeSettings.DARK_OFFSET]) ? KEYS.length : ThemeSettings.DARK_OFFSET;
        int[] values = ThemeSettings.DEFAULT.encode();
        for (int i=0;i<count;i++) values[i] = prefs.getInt(KEYS[i],values[i]);
        return ThemeSettings.decode(count == values.length ? values : java.util.Arrays.copyOf(values,count));
    }

    static SharedPreferences.Editor editTheme(SharedPreferences prefs, ThemeSettings settings) {
        int[] values = settings.encode();
        SharedPreferences.Editor edit = prefs.edit();
        for (int i=0;i<KEYS.length;i++) edit.putInt(KEYS[i],values[i]);
        return edit;
    }

    static void save(Context context, ThemeSettings settings) {
        editTheme(context.getSharedPreferences(FILE, Context.MODE_PRIVATE),settings).apply();
        context.getContentResolver().notifyChange(URI,null,0);
    }

    static boolean backspaceIcon(Context context) {
        return context.getSharedPreferences(FILE,Context.MODE_PRIVATE).getBoolean(BACKSPACE_ICON,false);
    }

    static void saveBackspaceIcon(Context context,boolean enabled) {
        if (backspaceIcon(context) == enabled) return;
        context.getSharedPreferences(FILE,Context.MODE_PRIVATE).edit().putBoolean(BACKSPACE_ICON,enabled).apply();
        context.getContentResolver().notifyChange(URI,null,0);
    }

    /** Where the keyboard's reports land. The settings page listens to it while it is visible. */
    static SharedPreferences reports(Context context) {
        return context.getSharedPreferences(REPORT, Context.MODE_PRIVATE);
    }

    /** The keyboard's last report, or null. */
    static GlassStatus status(Context context) {
        SharedPreferences p = reports(context);
        if (!p.contains("width")) return null;
        return new GlassStatus(p.getInt("width",0),p.getInt("sheet",0),p.getInt("backdrop",0),p.getInt("module",0));
    }

    static long statusTime(Context context) {
        return reports(context).getLong("time",0);
    }

    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order) {
        if (!URI.equals(uri) || !TARGET.equals(getCallingPackage())) throw new SecurityException();
        if (GlassStatus.SELECTION.equals(selection)) {
            // The one thing the keyboard may tell the module: four bounded numbers.
            GlassStatus s = GlassStatus.decode(args);
            // Every keyboard session reports once, so the time is the last time a keyboard came up.
            if (s != null) reports(getContext()).edit()
                    .putInt("width",s.width).putInt("sheet",s.sheet).putInt("backdrop",s.backdrop)
                    .putInt("module",s.module).putLong("time",System.currentTimeMillis()).apply();
            return null;
        }
        ThemeSettings settings = read(getContext());
        int[] values = settings.encode();
        MatrixCursor row = new MatrixCursor(KEYS,1);
        Object[] cells = new Object[KEYS.length];
        for (int i=0;i<cells.length;i++) cells[i] = values[i];
        row.addRow(cells);
        Bundle extras = new Bundle();
        extras.putBoolean(BACKSPACE_ICON,backspaceIcon(getContext()));
        row.setExtras(extras);
        return row;
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri,ContentValues v,String s,String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri,String s,String[] args) { throw new UnsupportedOperationException(); }
}
