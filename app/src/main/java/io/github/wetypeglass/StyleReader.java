package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
    /** The IME's own copy of the last settings it read, for when the grant is gone after a module update. */
    private static final String KEPT = "wetypeglass-style";
    // Touched on the IO thread only.
    private static boolean settled;
    private static ThemeSettings cached = ThemeSettings.DEFAULT;
    private final Context app;
    private final ContentResolver resolver;
    private final Consumer<ThemeSettings> changed;
    private volatile boolean closed;
    private boolean watching, reading, refresh;
    // Both touched on the IO thread only, and both kept per keyboard session:
    // the module's side can be cleared or reinstalled under a living IME, so
    // a process-wide "already done" would outlast what it stands for.
    private boolean persisted;
    private GlassStatus reported;
    private ThemeSettings value = cached;
    private final ContentObserver observer = new ContentObserver(MAIN) {
        @Override public void onChange(boolean selfChange) { load(); }
    };

    StyleReader(Context context,Consumer<ThemeSettings> changed) {
        this.app = context.getApplicationContext();
        this.resolver = app.getContentResolver();
        this.changed = changed;
    }

    ThemeSettings value() { return value; }

    void load() {
        if (closed) return;
        if (reading) { refresh = true; return; }
        reading = true;
        IO.execute(() -> {
            if (closed) return;
            ThemeSettings read = fetch();
            if (read != null) keep(read);
            // Only until the first successful read in this process: a later failure keeps what is shown.
            else if (!settled) read = kept();
            settled = true;
            ThemeSettings result = read;
            MAIN.post(() -> {
                if (closed) return;
                reading = false;
                // A failed read keeps the last good style. Defaults apply only
                // when the module has never been read on this phone.
                if (result != null) {
                    cached = result;
                    if (!value.equals(result)) { value = result; changed.accept(result); }
                }
                if (refresh) { refresh = false; load(); }
            });
        });
    }

    private ThemeSettings fetch() {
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
                int count = c.getColumnCount();
                int[] values = new int[count];
                for (int i=0;i<count;i++) values[i] = c.getInt(i);
                return ThemeSettings.decode(values);
            }
        } catch (RuntimeException ignored) { /* before the first settings visit */ }
        return null;
    }

    /**
     * Tell the settings page what was drawn. The grant is read-only, so the
     * numbers ride in the arguments of a query that returns nothing.
     * Each keyboard session sends its first status and then only changes, so
     * the time on the page is the last time a keyboard came up. A session that
     * is closing still delivers its last word.
     */
    void report(GlassStatus status) {
        if (closed) return;
        IO.execute(() -> {
            if (status.equals(reported)) return;
            try (Cursor none = resolver.query(StyleProvider.URI,null,GlassStatus.SELECTION,status.encode(),null)) {
                reported = status;
            } catch (RuntimeException ignored) { /* before the first settings visit */ }
        });
    }

    private void keep(ThemeSettings settings) {
        try {
            if (settings.equals(kept())) return;
            StyleProvider.write(app.getSharedPreferences(KEPT,Context.MODE_PRIVATE),settings);
        } catch (RuntimeException ignored) { /* the next read asks the module again */ }
    }

    private ThemeSettings kept() {
        try {
            SharedPreferences p = app.getSharedPreferences(KEPT,Context.MODE_PRIVATE);
            return p.contains("mode") ? StyleProvider.read(p) : null;
        } catch (RuntimeException e) { return null; }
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
