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
    private static final String LEGACY = "wetypeglass-style";
    private static final String KEPT = LEGACY + "-" + ModuleIdentity.AUTHORITY;

    private record Appearance(ThemeSettings theme, boolean backspaceIcon, boolean keyCat) {}

    // xprefs 只在 IO 线程访问。只有主线程将结果交给仍可见的会话后才更新缓存。
    private static XSharedPreferences xprefs;
    private static Appearance cached;

    private final Context app;
    private final ContentResolver resolver;
    private final Consumer<ThemeSettings> changed;
    private volatile boolean closed;
    private boolean watching;
    private boolean reading;
    private boolean refresh;
    private boolean persisted;
    private GlassStatus reported;
    private Appearance value = cached != null ? cached : new Appearance(ThemeSettings.DEFAULT, false, false);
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

    boolean keyCat() { return value.keyCat(); }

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
            Appearance read = fetchFromXPrefs();
            if (read == null) read = fetchFromProvider();
            if (read != null) keep(read);
            // 仅在进程首次未读到可信来源时回退本地缓存；后续单次读取失败保留当前有效外观。
            else if (cold) read = fallback();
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
            if (payload == null && !xprefs.contains(StyleProvider.BACKSPACE_ICON)
                    && !xprefs.contains(StyleProvider.KEY_CAT)) return null;
            ThemeSettings decoded = ThemeSettings.fromStoredPayload(payload);
            if (decoded != null) {
                boolean icon = xprefs.getBoolean(StyleProvider.BACKSPACE_ICON, false);
                return new Appearance(decoded, icon, xprefs.getBoolean(StyleProvider.KEY_CAT, false));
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
        String[] projection = {StyleProvider.COL_JSON};
        try (Cursor c = resolver.query(StyleProvider.URI, projection, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                keepGrant();
                Bundle extras = c.getExtras();
                boolean icon = extras != null && extras.getBoolean(StyleProvider.BACKSPACE_ICON, false);
                boolean cat = extras != null && extras.getBoolean(StyleProvider.KEY_CAT, false);
                int idx = c.getColumnIndex(StyleProvider.COL_JSON);
                if (idx >= 0) {
                    ThemeSettings decoded = ThemeSettings.tryFromJson(c.getString(idx));
                    return decoded == null ? null : new Appearance(decoded, icon, cat);
                }
                // 更新过程中，旧版 Provider 会忽略 projection 并返回原来的整数列。
                int count = c.getColumnCount();
                if (count < 6 || count > ThemeSettings.SIZE) return null;
                int[] values = new int[count];
                for (int i = 0; i < count; i++) values[i] = c.getInt(i);
                ThemeSettings theme = ThemeSettings.decode(values);
                if (extras != null && count == ThemeSettings.SIZE) {
                    String ramps = extras.getString(StyleProvider.RAMPS);
                    if (ramps != null) {
                        try { theme = ThemeRamps.attach(theme, ramps); }
                        catch (IllegalArgumentException ignored) { /* 保留两个端点 */ }
                    }
                }
                return new Appearance(theme, icon, cat);
            }
        } catch (RuntimeException ignored) {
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
            StyleProvider.editTheme(app.getSharedPreferences(KEPT,Context.MODE_PRIVATE),settings.theme())
                    .putBoolean(StyleProvider.BACKSPACE_ICON,settings.backspaceIcon())
                    .putBoolean(StyleProvider.KEY_CAT,settings.keyCat()).apply();
        } catch (RuntimeException ignored) { /* the next read asks the module again */ }
    }

    private Appearance fallback() {
        Appearance own = kept();
        if (own != null || !"io.github.dipsysu.wetypeglass.style".equals(ModuleIdentity.AUTHORITY))
            return own;
        // 2.5.0 stored only a theme. A shared file with an experimental
        // flag may instead belong to a preview. Never import that file.
        try {
            SharedPreferences v2 = app.getSharedPreferences("wetypeglass-style-v2", Context.MODE_PRIVATE);
            if (!v2.contains(StyleProvider.BACKSPACE_ICON) && !v2.contains(StyleProvider.KEY_CAT)) {
                ThemeSettings theme = ThemeSettings.tryFromJson(v2.getString(StyleProvider.KEY_JSON, null));
                if (theme != null) return new Appearance(theme, false, false);
            }
            SharedPreferences p = app.getSharedPreferences(LEGACY, Context.MODE_PRIVATE);
            return p.contains("mode") && !p.contains(StyleProvider.BACKSPACE_ICON) && !p.contains(StyleProvider.KEY_CAT)
                    ? new Appearance(StyleProvider.readBase(p),false,false) : null;
        } catch (RuntimeException e) { return null; }
    }

    private Appearance kept() {
        try {
            SharedPreferences p = app.getSharedPreferences(KEPT,Context.MODE_PRIVATE);
            return p.contains("mode") ? new Appearance(StyleProvider.read(p),
                    p.getBoolean(StyleProvider.BACKSPACE_ICON,false), p.getBoolean(StyleProvider.KEY_CAT,false)) : null;
        } catch (RuntimeException e) { return null; }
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
