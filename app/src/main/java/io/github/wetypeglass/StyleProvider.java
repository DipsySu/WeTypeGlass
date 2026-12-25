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

/** Private preferences. Only the granted read URI exposes bounded theme values. */
public final class StyleProvider extends ContentProvider {
    // In the hooked process getPackageName() would return the IME's ID.
    static final Uri URI = Uri.parse("content://" + ModuleIdentity.AUTHORITY + "/theme");
    static final String TARGET = "com.tencent.wetype";
    private static final String FILE = "theme-v2";
    private static final String REPORT = "status-v1";
    private static final String[] KEYS = {
            "mode","transparency","blur","roundness","shine","accent","gradient","strength","hue1","hue2"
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

    static GlassStyle read(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        GlassStyle d = GlassStyle.DEFAULT;
        return new GlassStyle(prefs.getInt(KEYS[0],d.mode),prefs.getInt(KEYS[1],d.transparency),
                prefs.getInt(KEYS[2],d.blur),prefs.getInt(KEYS[3],d.roundness),
                prefs.getInt(KEYS[4],d.shine),prefs.getInt(KEYS[5],d.accent),
                prefs.getInt(KEYS[6],d.gradient),prefs.getInt(KEYS[7],d.strength),
                prefs.getInt(KEYS[8],d.hue1),prefs.getInt(KEYS[9],d.hue2));
    }

    static void save(Context context, GlassStyle style) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putInt(KEYS[0],style.mode).putInt(KEYS[1],style.transparency)
                .putInt(KEYS[2],style.blur).putInt(KEYS[3],style.roundness)
                .putInt(KEYS[4],style.shine).putInt(KEYS[5],style.accent)
                .putInt(KEYS[6],style.gradient).putInt(KEYS[7],style.strength)
                .putInt(KEYS[8],style.hue1).putInt(KEYS[9],style.hue2).apply();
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
        GlassStyle s = read(getContext());
        MatrixCursor row = new MatrixCursor(KEYS,1);
        row.addRow(new Object[]{s.mode,s.transparency,s.blur,s.roundness,s.shine,s.accent,
                s.gradient,s.strength,s.hue1,s.hue2});
        return row;
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri,ContentValues v,String s,String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri,String s,String[] args) { throw new UnsupportedOperationException(); }
}
