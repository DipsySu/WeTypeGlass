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

import de.robv.android.xposed.XSharedPreferences;

/**
 * 运行于微信输入法进程的配置读取器：
 * 优先通过 LSPosed 原生 XSharedPreferences 零授权读取（每次 reload 仅校验 mtime），
 * 并支持由实时广播直接注入最新配置实现免重载热换肤。
 */
final class StyleReader {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "GlassPreferences");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String KEPT = "wetypeglass-style-v2";

    // xprefs 与 settled 仅在 IO 线程访问；cached 为不可变对象，主线程安全读取。
    private static XSharedPreferences xprefs;
    private static boolean settled;
    private static volatile ThemeSettings cached = ThemeSettings.DEFAULT;

    private final Context app;
    private final ContentResolver resolver;
    private final Consumer<ThemeSettings> changed;
    private volatile boolean closed;
    private boolean reading;
    private boolean refresh;
    private boolean persisted;
    private GlassStatus reported;
    private ThemeSettings value = cached;

    StyleReader(Context context, Consumer<ThemeSettings> changed) {
        this.app = context.getApplicationContext();
        this.resolver = app.getContentResolver();
        this.changed = changed;
    }

    ThemeSettings value() {
        return value;
    }

    /** 收到设置页实时广播后在主线程直接应用最新主题并异步落盘缓存。 */
    void applyLive(ThemeSettings next) {
        if (closed || next == null) return;
        cached = next;
        if (!value.equals(next)) {
            value = next;
            changed.accept(next);
        }
        IO.execute(() -> keep(next));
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
            ThemeSettings read = fetchFromXPrefs();
            if (read == null) read = fetchFromProvider();
            if (read != null) keep(read);
            else if (!settled) read = kept();
            settled = true;
            ThemeSettings result = read;
            MAIN.post(() -> {
                if (closed) return;
                reading = false;
                if (result != null) {
                    cached = result;
                    if (!value.equals(result)) {
                        value = result;
                        changed.accept(result);
                    }
                }
                if (refresh) {
                    refresh = false;
                    load();
                }
            });
        });
    }

    private ThemeSettings fetchFromXPrefs() {
        try {
            if (xprefs == null) {
                xprefs = new XSharedPreferences(ModuleIdentity.PACKAGE, StyleProvider.FILE);
            } else {
                xprefs.reload();
            }
            String payload = xprefs.getString(StyleProvider.KEY_JSON, null);
            if (payload != null && !payload.isEmpty()) {
                return ThemeSettings.fromJson(payload);
            }
        } catch (Throwable ignored) {
            // 未激活或文件尚未写入时回退 Provider / 本地缓存
        }
        return null;
    }

    private ThemeSettings fetchFromProvider() {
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
                    String payload = c.getString(idx);
                    if (payload != null && !payload.isEmpty()) {
                        return ThemeSettings.fromJson(payload);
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

    private void keep(ThemeSettings settings) {
        try {
            if (settings.equals(kept())) return;
            StyleProvider.write(app.getSharedPreferences(KEPT, Context.MODE_PRIVATE), settings);
        } catch (RuntimeException ignored) {
        }
    }

    private ThemeSettings kept() {
        try {
            SharedPreferences p = app.getSharedPreferences(KEPT, Context.MODE_PRIVATE);
            return p.contains(StyleProvider.KEY_JSON) ? StyleProvider.read(p) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    void stop() {
        closed = true;
    }
}
