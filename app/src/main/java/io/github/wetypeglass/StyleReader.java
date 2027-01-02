package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import io.github.libxposed.api.XposedInterface;

/**
 * 运行于微信输入法进程的配置读取器（纯 libxposed API 102）：
 * - 直接挂载 XposedInterface.getRemotePreferences() 与 OnSharedPreferenceChangeListener，实现毫秒级免重载实时换肤；
 * - 进程本地缓存最近一次有效主题，确保首帧零闪烁；
 * - 通过 StyleProvider 单向回传有界运行状态快照。
 */
final class StyleReader {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "GlassPreferences");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String KEPT = "wetypeglass-style-v2-" + ModuleIdentity.AUTHORITY;

    private record Appearance(ThemeSettings theme, boolean backspaceIcon) {}

    private static volatile Appearance cached;

    private final Context app;
    private final ContentResolver resolver;
    private final XposedInterface xposed;
    private final Consumer<ThemeSettings> changed;
    private volatile boolean closed;
    private boolean reading;
    private boolean refresh;
    private boolean persisted;
    private GlassStatus reported;
    private SharedPreferences remotePrefs;
    private Appearance value = cached != null ? cached : new Appearance(ThemeSettings.DEFAULT, false);
    private final SharedPreferences.OnSharedPreferenceChangeListener remoteListener =
            (prefs, key) -> MAIN.post(this::load);

    StyleReader(Context context, XposedInterface xposed, Consumer<ThemeSettings> changed) {
        this.app = context.getApplicationContext();
        this.resolver = app.getContentResolver();
        this.xposed = xposed;
        this.changed = changed;
    }

    ThemeSettings value() {
        return value.theme();
    }

    boolean backspaceIcon() {
        return value.backspaceIcon();
    }

    void load() {
        if (closed) return;
        if (reading) {
            refresh = true;
            return;
        }
        reading = true;
        boolean cold = cached == null;
        IO.execute(() -> {
            if (closed) return;
            Appearance read = fetchFromRemotePreferences();
            if (read != null) keep(read);
            // 仅在进程首次未读到远端配置时回退本地缓存；后续单次读取失败保留当前有效外观。
            else if (cold) read = kept();
            Appearance result = read;
            MAIN.post(() -> {
                if (closed) return;
                reading = false;
                if (result != null) {
                    cached = result;
                    if (!value.equals(result)) {
                        value = result;
                        changed.accept(result.theme());
                    }
                }
                if (refresh) {
                    refresh = false;
                    load();
                }
            });
        });
    }

    private Appearance fetchFromRemotePreferences() {
        try {
            if (remotePrefs == null && xposed != null
                    && (xposed.getFrameworkProperties() & XposedInterface.PROP_CAP_REMOTE) != 0) {
                SharedPreferences prefs = xposed.getRemotePreferences(StyleProvider.FILE);
                if (prefs != null) {
                    prefs.registerOnSharedPreferenceChangeListener(remoteListener);
                    remotePrefs = prefs;
                }
            }
            SharedPreferences prefs = remotePrefs;
            if (prefs == null) return null;
            String payload = prefs.getString(StyleProvider.KEY_JSON, null);
            if (payload == null && !prefs.contains(StyleProvider.BACKSPACE_ICON)) return null;
            ThemeSettings decoded = ThemeSettings.fromStoredPayload(payload);
            if (decoded != null) {
                boolean icon = prefs.getBoolean(StyleProvider.BACKSPACE_ICON, false);
                return new Appearance(decoded, icon);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // The fast XPrefs path can read a theme without ever querying the provider.
    // The status endpoint still needs its read grant after the temporary grant expires.
    private void keepGrant() {
        if (persisted) return;
        try {
            resolver.takePersistableUriPermission(StyleProvider.URI, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            persisted = true;
        } catch (RuntimeException ignored) {
            // A later visit to settings can grant persistable access.
        }
    }

    void report(GlassStatus status) {
        if (closed) return;
        IO.execute(() -> {
            if (status.equals(reported) && persisted) return;
            try (Cursor ignored = resolver.query(
                    StyleProvider.URI, null, GlassStatus.SELECTION, status.encode(), null)) {
                keepGrant();
                reported = status;
            } catch (RuntimeException ignored) {
            }
        });
    }

    private void keep(Appearance settings) {
        try {
            if (settings.equals(kept())) return;
            app.getSharedPreferences(KEPT, Context.MODE_PRIVATE).edit()
                    .putString(StyleProvider.KEY_JSON, settings.theme().toJson())
                    .putBoolean(StyleProvider.BACKSPACE_ICON, settings.backspaceIcon())
                    .apply();
        } catch (RuntimeException ignored) {
        }
    }

    private Appearance kept() {
        try {
            SharedPreferences p = app.getSharedPreferences(KEPT, Context.MODE_PRIVATE);
            ThemeSettings decoded = ThemeSettings.tryFromJson(p.getString(StyleProvider.KEY_JSON, null));
            if (decoded != null) {
                return new Appearance(decoded, p.getBoolean(StyleProvider.BACKSPACE_ICON, false));
            }
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    void stop() {
        closed = true;
        IO.execute(() -> {
            SharedPreferences prefs = remotePrefs;
            if (prefs != null) {
                try {
                    prefs.unregisterOnSharedPreferenceChangeListener(remoteListener);
                } catch (Throwable ignored) {
                }
                remotePrefs = null;
            }
        });
    }
}
