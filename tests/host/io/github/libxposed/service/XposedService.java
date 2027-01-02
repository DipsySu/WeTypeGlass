package io.github.libxposed.service;

import android.content.SharedPreferences;
import java.util.List;

public class XposedService {
    public static final long PROP_CAP_REMOTE = 1L << 1;

    public long properties = PROP_CAP_REMOTE;
    public SharedPreferences remote = new SharedPreferences();
    public List<String> scope = List.of("com.tencent.wetype");

    public long getFrameworkProperties() { return properties; }
    public SharedPreferences getRemotePreferences(String group) { return remote; }
    public List<String> getScope() { return scope; }
    public String getFrameworkName() { return "LSPosed"; }
    public String getFrameworkVersion() { return "2.2.3"; }
    public int getApiVersion() { return 102; }
}
