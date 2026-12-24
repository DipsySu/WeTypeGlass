package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Runs in WeType. Defer IPC until the keyboard opens and never block typing. */
final class StyleReader {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r,"GlassPreferences");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean persisted;
    private static GlassStyle cached = GlassStyle.DEFAULT;
    private final ContentResolver resolver;
    private final Consumer<GlassStyle> changed;
    private volatile boolean closed;
    private boolean watching, reading, refresh;
    private GlassStyle value = cached;
    private final ContentObserver observer = new ContentObserver(MAIN) {
        @Override public void onChange(boolean selfChange) { load(); }
    };

    StyleReader(Context context,Consumer<GlassStyle> changed) {
        this.resolver = context.getApplicationContext().getContentResolver();
        this.changed = changed;
    }

    GlassStyle value() { return value; }

    void load() {
        if (closed) return;
        if (reading) { refresh = true; return; }
        reading = true;
        IO.execute(() -> {
            if (closed) return;
            GlassStyle result = fetch();
            MAIN.post(() -> {
                if (closed) return;
                reading = false;
                // A failed read keeps the last good style. Defaults apply only
                // until the first successful read in this process.
                if (result != null) {
                    cached = result;
                    if (!value.equals(result)) { value = result; changed.accept(result); }
                }
                if (refresh) { refresh = false; load(); }
            });
        });
    }

    private GlassStyle fetch() {
        if (!watching) {
            try {
                resolver.registerContentObserver(StyleProvider.URI,false,observer);
                watching = true;
            } catch (RuntimeException ignored) { /* still query on each keyboard open */ }
        }
        try (Cursor c = resolver.query(StyleProvider.URI,null,null,null,null)) {
            if (c != null && c.getColumnCount() >= 6 && c.moveToFirst()) {
                if (!persisted) {
                    try {
                        resolver.takePersistableUriPermission(StyleProvider.URI,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        persisted = true;
                    } catch (RuntimeException ignored) { /* the current grant is enough */ }
                }
                return new GlassStyle(c.getInt(0),c.getInt(1),c.getInt(2),c.getInt(3),c.getInt(4),c.getInt(5),
                        c.getColumnCount() >= 8 ? c.getInt(6) : GlassStyle.DEFAULT.gradient,
                        c.getColumnCount() >= 8 ? c.getInt(7) : GlassStyle.DEFAULT.strength);
            }
        } catch (RuntimeException ignored) { /* before the first settings visit */ }
        return null;
    }

    void stop() {
        closed = true;
        IO.execute(() -> {
            if (watching) {
                try { resolver.unregisterContentObserver(observer); }
                catch (RuntimeException ignored) { }
                watching = false;
            }
        });
    }
}
