package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Handler;
import de.robv.android.xposed.XSharedPreferences;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CatPreferenceTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void drain(Class<?> type) throws Exception {
        var io = type.getDeclaredField("IO");
        io.setAccessible(true);
        ((ExecutorService)io.get(null)).submit(() -> {}).get(3, TimeUnit.SECONDS);
        Handler.drain();
    }

    public static void main(String[] args) throws Exception {
        String authority = "io.github.dipsysu.wetypeglass.backspacepreview.style";
        System.setProperty("test.authority", authority);
        ContentResolver bus = new ContentResolver();
        Context app = new Context(bus), host = new Context(bus);
        bus.provider = new StyleProvider();
        bus.provider.context = app;
        app.activated = true;
        check(StyleProvider.grant(app), "no grant");
        SharedPreferences prefs = StyleProvider.themePrefs(app);
        check(!StyleProvider.keyCat(app), "fresh install must opt in");
        XSharedPreferences.source = prefs;
        StyleReader reader = new StyleReader(host,t -> {});
        AtomicBoolean saved = new AtomicBoolean();
        StyleProvider.saveKeyCat(app, true, saved::set);
        drain(StyleProvider.class);
        check(saved.get() && StyleProvider.keyCat(app), "failed to save");
        check(!prefs.contains(StyleProvider.KEY_JSON), "switch rewrote theme");
        bus.fail = true;
        reader.load();
        drain(StyleReader.class);
        check(reader.keyCat() && reader.value().equals(ThemeSettings.DEFAULT), "cat-only XPrefs");
        bus.fail = false;
        XSharedPreferences.source = null;
        ThemeWrites.save(app, ThemeSettings.DEFAULT);
        ThemeWrites.icon(app,true);
        check(StyleProvider.keyCat(app) && !ThemeSettings.DEFAULT.toJson().contains(StyleProvider.KEY_CAT),
                "local preference coupled to theme");
        try (Cursor c = bus.query(StyleProvider.URI, null, null, null, null)) {
            check(c.getColumnCount()==35 && c.getExtras().getBoolean(StyleProvider.KEY_CAT,false),
                    "legacy ABI changed");
        }
        reader.load();
        drain(StyleReader.class);
        check(reader.backspaceIcon() && reader.keyCat(), "provider read");
        check(host.getSharedPreferences("wetypeglass-style-"+authority,0).getBoolean(StyleProvider.KEY_CAT,false),
                "per-module cache omitted cat");
        StyleProvider.saveKeyCat(app,false,null);
        drain(StyleProvider.class);
        reader.load();
        drain(StyleReader.class);
        check(!reader.keyCat() && reader.backspaceIcon(), "disable not isolated");
        check(!host.getSharedPreferences("wetypeglass-style-"+authority,0).getBoolean(StyleProvider.KEY_CAT,true),
                "stale cached switch");
        reader.stop();
    }
}
