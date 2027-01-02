package android.content;

import android.net.Uri;
import android.content.pm.PackageManager;
import java.util.HashMap;
import java.util.Map;

public class Context {
    public static final int MODE_PRIVATE = 0, MODE_WORLD_READABLE = 1;
    public boolean activated;
    public java.io.File dataDir = new java.io.File(".build/unconfigured-test-app");
    public java.io.File getDataDir() { return dataDir; }
    public Intent broadcast;
    public void sendBroadcast(Intent intent) { broadcast = intent; }
    private final ContentResolver resolver;
    private final Map<String,SharedPreferences> prefs = new HashMap<>();

    public Context(ContentResolver resolver) { this.resolver = resolver; }
    public Context getApplicationContext() { return this; }
    public ClassLoader getClassLoader() { return getClass().getClassLoader(); }
    public ContentResolver getContentResolver() { return resolver; }
    public PackageManager getPackageManager() { return new PackageManager(); }
    public SharedPreferences getSharedPreferences(String name, int mode) {
        if (mode == MODE_WORLD_READABLE && !activated && !prefs.containsKey(name))
            throw new SecurityException();
        return prefs.computeIfAbsent(name,k -> new SharedPreferences());
    }
    public void grantUriPermission(String target, Uri uri, int flags) {
        resolver.target = target;
        resolver.uri = uri;
        resolver.flags = flags;
    }
}
