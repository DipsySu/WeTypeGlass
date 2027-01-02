package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import de.robv.android.xposed.XSharedPreferences;

/**
 * 运行于微信输入法进程的配置读取器：
 * 优先通过 LSPosed 原生 XSharedPreferences 读取（每次 reload 仅校验 mtime），
 * 读取或解码失败时自动回退至 ContentProvider 与本地缓存（含 2.5.x 旧缓存迁移）。
 */
final class StyleReader {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "GlassPreferences");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String KEPT = "wetypeglass-style-v2";
    private static final String LEGACY_KEPT = "wetypeglass-style";

    private record Appearance(ThemeSettings theme, boolean backspaceIcon) {}

    // xprefs 与 settled 仅在 IO 线程访问；cached 为不可变对象，主线程安全读取。
    private static XSharedPreferences xprefs;
    private static boolean settled;
    private static volatile Appearance cached = new Appearance(ThemeSettings.DEFAULT, false);

    private final Context app;
    private final ContentResolver resolver;
    private final Consumer<ThemeSettings> changed;
    private volatile boolean closed;
    private boolean watching;
    private boolean reading;
    private boolean refresh;
    private boolean persisted;
    private GlassStatus reported;
    private Appearance value = cached;
    private final ContentObserver observer = new ContentObserver(MAIN) {
        @Override
        public void onChange(boolean selfChange) {
            load();
        }
    };

    StyleReader(Context context, Consumer<ThemeSettings> changed) {
        this.app = context.getApplicationContext();
        this.resolver = app.getContentResolver();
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
        IO.execute(() -> {
            if (closed) return;
            Appearance read = fetchFromXPrefs();
            if (read == null) read = fetchFromProvider();
            if (read != null) keep(read);
            // 仅在进程首次未读到可信来源时回退本地缓存；后续单次读取失败保留当前有效外观。
            else if (!settled) read = kept();
            settled = true;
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

    private Appearance fetchFromXPrefs() {
        try {
            if (xprefs == null) {
                xprefs = new XSharedPreferences(ModuleIdentity.PACKAGE, StyleProvider.FILE);
            } else {
                xprefs.reload();
            }
            String payload = xprefs.getString(StyleProvider.KEY_JSON, null);
            // 空文件仍需查询 Provider 以触发首次迁移；只有开关的文件已经是有效配置。
            if (payload == null && !xprefs.contains(StyleProvider.BACKSPACE_ICON)) return null;
            ThemeSettings decoded = ThemeSettings.fromStoredPayload(payload);
            if (decoded != null) {
                boolean icon = xprefs.getBoolean(StyleProvider.BACKSPACE_ICON, false);
                return new Appearance(decoded, icon);
            }
        } catch (Throwable ignored) {
            // 未激活、文件未就绪或 JSON 损坏/版本过高时回退 Provider / 本地缓存
        }
        return null;
    }

    private Appearance fetchFromProvider() {
        if (!watching) {
            try {
                resolver.registerContentObserver(StyleProvider.URI, false, observer);
                watching = true;
            } catch (RuntimeException ignored) {
            }
        }
        try (Cursor c = resolver.query(StyleProvider.URI, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                if (!persisted) {
                    try {
                        resolver.takePersistableUriPermission(
                                StyleProvider.URI, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        persisted = true;
                    } catch (RuntimeException ignored) {
                    }
                }
                int idx = c.getColumnIndex(StyleProvider.COL_JSON);
                if (idx >= 0) {
                    ThemeSettings decoded = ThemeSettings.tryFromJson(c.getString(idx));
                    if (decoded != null) {
                        Bundle extras = c.getExtras();
                        boolean icon = extras != null && extras.getBoolean(StyleProvider.BACKSPACE_ICON, false);
                        return new Appearance(decoded, icon);
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    void report(GlassStatus status) {
        if (closed) return;
        IO.execute(() -> {
            if (status.equals(reported)) return;
            try (Cursor ignored = resolver.query(
                    StyleProvider.URI, null, GlassStatus.SELECTION, status.encode(), null)) {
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
            SharedPreferences legacy = app.getSharedPreferences(LEGACY_KEPT, Context.MODE_PRIVATE);
            if (legacy.contains("mode")) {
                return new Appearance(StyleProvider.readLegacy(legacy),
                        legacy.getBoolean(StyleProvider.BACKSPACE_ICON, false));
            }
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    void stop() {
        closed = true;
        IO.execute(() -> {
            if (watching) {
                try {
                    resolver.unregisterContentObserver(observer);
                } catch (RuntimeException ignored) {
                }
                watching = false;
            }
        });
    }
}
