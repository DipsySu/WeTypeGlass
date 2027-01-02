package de.robv.android.xposed;

import android.content.SharedPreferences;

/** The module's readable prefs. Leave null to model a disabled or missing framework. */
public class XSharedPreferences {
    public static SharedPreferences source;
    public XSharedPreferences(String pkg, String file) {}
    public void reload() {}
    public String getString(String key, String fallback) {
        return source == null ? fallback : source.getString(key, fallback);
    }
    public boolean getBoolean(String key, boolean fallback) {
        return source == null ? fallback : source.getBoolean(key, fallback);
    }
    public boolean contains(String key) { return source != null && source.contains(key); }
}
