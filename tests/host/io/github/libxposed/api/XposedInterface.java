package io.github.libxposed.api;

import android.content.SharedPreferences;

public interface XposedInterface {
    long PROP_CAP_REMOTE = 1L << 1;

    long getFrameworkProperties();

    SharedPreferences getRemotePreferences(String group);
}
