package io.github.wetypeglass;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * 主题配置存储与 libxposed API 102 服务桥接：
 * - 绑定 XposedService 后通过 RemotePreferences 实现免重载实时同步，并镜像备份到本机私有目录；
 * - ContentProvider 仅接收微信输入法回传的有界运行状态快照（status-v1）。
 */
public final class StyleProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://" + ModuleIdentity.AUTHORITY + "/theme");
    static final String TARGET = "com.tencent.wetype";
    static final String FILE = "theme-json-v2";
    static final String KEY_JSON = "payload";
    // 本机实验开关，不写入可分享的 ThemeSettings 与 .wtg 文件。
    static final String BACKSPACE_ICON = "backspace_icon";
    private static final String REPORT = "status-v1";

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "StylePersistence");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArraySet<Runnable> SERVICE_LISTENERS = new CopyOnWriteArraySet<>();

    private static volatile XposedService xposedService;
    private static volatile Context appContext;
    private static boolean listenerRegistered;

    /** 在 Application.onCreate() 尽早注册 XposedService 监听，接管 RemotePreferences 与激活探测。 */
    static synchronized void initService(Context context) {
        if (context != null) appContext = context.getApplicationContext();
        if (listenerRegistered) return;
        listenerRegistered = true;
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override
            public void onServiceBind(XposedService service) {
                xposedService = service;
                Context app = appContext;
                if (app != null) {
                    IO.execute(() -> {
                        syncLocalToRemoteIfNeeded(app, service);
                        notifyServiceListeners();
                    });
                } else {
                    notifyServiceListeners();
                }
            }

            @Override
            public void onServiceDied(XposedService service) {
                if (xposedService == service) {
                    xposedService = null;
                    notifyServiceListeners();
                }
            }
        });
    }

    static void addServiceListener(Runnable listener) {
        if (listener != null) SERVICE_LISTENERS.add(listener);
    }

    static void removeServiceListener(Runnable listener) {
        if (listener != null) SERVICE_LISTENERS.remove(listener);
    }

    private static void notifyServiceListeners() {
        MAIN.post(() -> {
            for (Runnable listener : SERVICE_LISTENERS) {
                try {
                    listener.run();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    static boolean isModuleActivated(Context context) {
        if (context != null && appContext == null) initService(context);
        return xposedService != null;
    }

    static boolean hasRemotePreferences() {
        XposedService service = xposedService;
        return service != null && (service.getFrameworkProperties() & XposedService.PROP_CAP_REMOTE) != 0;
    }

    static boolean isScopeActive() {
        XposedService service = xposedService;
        if (service == null) return false;
        try {
            List<String> scope = service.getScope();
            return scope != null && scope.contains(TARGET);
        } catch (Throwable ignored) {
            return true;
        }
    }

    static String frameworkLabel() {
        XposedService service = xposedService;
        if (service == null) return null;
        try {
            return service.getFrameworkName() + " " + service.getFrameworkVersion()
                    + " · API " + service.getApiVersion();
        } catch (Throwable ignored) {
            return "libxposed API 102";
        }
    }

    private static SharedPreferences localPrefs(Context app) {
        return app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static SharedPreferences remotePrefs(XposedService service) {
        if (service == null || (service.getFrameworkProperties() & XposedService.PROP_CAP_REMOTE) == 0) {
            return null;
        }
        try {
            return service.getRemotePreferences(FILE);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void syncLocalToRemoteIfNeeded(Context app, XposedService service) {
        SharedPreferences remote = remotePrefs(service);
        if (remote == null) return;
        try {
            SharedPreferences local = localPrefs(app);
            boolean remoteHasData = remote.contains(KEY_JSON) || remote.contains(BACKSPACE_ICON);
            boolean localHasData = local.contains(KEY_JSON) || local.contains(BACKSPACE_ICON);
            if (!remoteHasData && localHasData) {
                SharedPreferences.Editor editor = remote.edit();
                if (local.contains(KEY_JSON)) editor.putString(KEY_JSON, local.getString(KEY_JSON, null));
                if (local.contains(BACKSPACE_ICON)) editor.putBoolean(BACKSPACE_ICON, local.getBoolean(BACKSPACE_ICON, false));
                editor.commit();
            } else if (remoteHasData && !localHasData) {
                SharedPreferences.Editor editor = local.edit();
                if (remote.contains(KEY_JSON)) editor.putString(KEY_JSON, remote.getString(KEY_JSON, null));
                if (remote.contains(BACKSPACE_ICON)) editor.putBoolean(BACKSPACE_ICON, remote.getBoolean(BACKSPACE_ICON, false));
                editor.apply();
            }
        } catch (Throwable ignored) {
        }
    }

    static SharedPreferences themePrefs(Context context) {
        Context app = context.getApplicationContext();
        XposedService service = xposedService;
        SharedPreferences remote = remotePrefs(service);
        if (remote != null) {
            if (!remote.contains(KEY_JSON) && !remote.contains(BACKSPACE_ICON)
                    && (localPrefs(app).contains(KEY_JSON) || localPrefs(app).contains(BACKSPACE_ICON))) {
                IO.execute(() -> syncLocalToRemoteIfNeeded(app, service));
                return localPrefs(app);
            }
            return remote;
        }
        return localPrefs(app);
    }

    /** 仅用于允许微信输入法通过 ContentProvider 回传诊断状态数字。 */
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
        return ThemeSettings.fromJson(themePrefs(context).getString(KEY_JSON, null));
    }

    /** 仅在已绑定 RemotePreferences 且远端存有有效配置时返回，供设置页异步绑定后同步远端状态。 */
    static ThemeSettings readRemoteIfPresent() {
        SharedPreferences remote = remotePrefs(xposedService);
        if (remote == null || !remote.contains(KEY_JSON)) return null;
        return ThemeSettings.fromStoredPayload(remote.getString(KEY_JSON, null));
    }

    static boolean backspaceIcon(Context context) {
        return themePrefs(context).getBoolean(BACKSPACE_ICON, false);
    }

    static void save(Context context, ThemeSettings settings, Consumer<Boolean> callback) {
        Context app = context.getApplicationContext();
        String json = settings.toJson();
        IO.execute(() -> {
            boolean ok = false;
            try {
                SharedPreferences local = localPrefs(app);
                boolean localOk = local.edit().putString(KEY_JSON, json).commit();
                SharedPreferences remote = remotePrefs(xposedService);
                ok = remote != null
                        ? remote.edit().putString(KEY_JSON, json).commit()
                        : localOk;
            } catch (Throwable ignored) {
            }
            if (callback != null) {
                boolean committed = ok;
                MAIN.post(() -> callback.accept(committed));
            }
        });
    }

    static void saveBackspaceIcon(Context context, boolean enabled, Consumer<Boolean> callback) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            boolean ok = false;
            try {
                SharedPreferences local = localPrefs(app);
                boolean localOk = local.edit().putBoolean(BACKSPACE_ICON, enabled).commit();
                SharedPreferences remote = remotePrefs(xposedService);
                ok = remote != null
                        ? remote.edit().putBoolean(BACKSPACE_ICON, enabled).commit()
                        : localOk;
            } catch (Throwable ignored) {
            }
            if (callback != null) {
                boolean committed = ok;
                MAIN.post(() -> callback.accept(committed));
            }
        });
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
                p.getInt("module", 0),
                p.getInt("probes", 0));
    }

    static long statusTime(Context context) {
        return reports(context).getLong("time", 0);
    }

    @Override
    public boolean onCreate() {
        if (getContext() != null) initService(getContext());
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
                        .putInt("probes", s.probes)
                        .putLong("time", System.currentTimeMillis())
                        .apply();
            }
        }
        return null;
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
