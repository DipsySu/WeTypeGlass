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
    /** The IME's own copy of the last style it read, for when the grant is gone after a module update. */
    private static final String KEPT = "wetypeglass-style";
    private static final String[] KEYS = {
            "mode","transparency","blur","roundness","shine","accent","gradient","strength","hue1","hue2"
    };
    // Touched on the IO thread only.
    private static boolean settled;
    private static GlassStyle cached = GlassStyle.DEFAULT;
    private final Context app;
    private final ContentResolver resolver;
    private final Consumer<GlassStyle> changed;
    private volatile boolean closed;
    private boolean watching, reading, refresh;
    // Both touched on the IO thread only, and both kept per keyboard session:
    // the module's side can be cleared or reinstalled under a living IME, so
    // a process-wide "already done" would outlast what it stands for.
    private boolean persisted;
    private GlassStatus reported;
    private GlassStyle value = cached;
    private final ContentObserver observer = new ContentObserver(MAIN) {
        @Override public void onChange(boolean selfChange) { load(); }
    };

    StyleReader(Context context,Consumer<GlassStyle> changed) {
        this.app = context.getApplicationContext();
        this.resolver = app.getContentResolver();
        this.changed = changed;
    }

    GlassStyle value() { return value; }

    void load() {
        if (closed) return;
        if (reading) { refresh = true; return; }
        reading = true;
        IO.execute(() -> {
            if (closed) return;
            GlassStyle read = fetch();
            if (read != null) keep(read);
            // Only until the first successful read in this process: a later failure keeps what is shown.
            else if (!settled) read = kept();
            settled = true;
            GlassStyle result = read;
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
                        c.getColumnCount() >= 8 ? c.getInt(7) : GlassStyle.DEFAULT.strength,
                        c.getColumnCount() >= 10 ? c.getInt(8) : GlassStyle.DEFAULT.hue1,
                        c.getColumnCount() >= 10 ? c.getInt(9) : GlassStyle.DEFAULT.hue2);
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

    private void keep(GlassStyle s) {
        try {
            if (s.equals(kept())) return;
            int[] v = {s.mode,s.transparency,s.blur,s.roundness,s.shine,s.accent,s.gradient,s.strength,s.hue1,s.hue2};
            SharedPreferences.Editor edit = app.getSharedPreferences(KEPT,Context.MODE_PRIVATE).edit();
            for (int i=0;i<KEYS.length;i++) edit.putInt(KEYS[i],v[i]);
            edit.apply();
        } catch (RuntimeException ignored) { /* the next read asks the module again */ }
    }

    private GlassStyle kept() {
        try {
            SharedPreferences p = app.getSharedPreferences(KEPT,Context.MODE_PRIVATE);
            if (!p.contains(KEYS[0])) return null;
            GlassStyle d = GlassStyle.DEFAULT;
            return new GlassStyle(p.getInt(KEYS[0],d.mode),p.getInt(KEYS[1],d.transparency),
                    p.getInt(KEYS[2],d.blur),p.getInt(KEYS[3],d.roundness),p.getInt(KEYS[4],d.shine),
                    p.getInt(KEYS[5],d.accent),p.getInt(KEYS[6],d.gradient),p.getInt(KEYS[7],d.strength),
                    p.getInt(KEYS[8],d.hue1),p.getInt(KEYS[9],d.hue2));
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
