package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Each scenario starts a fresh IME process. Read and write through the real provider. */
public final class StyleReaderTest {
    private static final String LEGACY = "wetypeglass-style";
    private static final String RELEASE = "io.github.dipsysu.wetypeglass.style";
    private static final String PREVIEW = "io.github.dipsysu.wetypeglass.preview.style";
    private static final ThemeSettings LIGHT = ThemeSettings.DEFAULT.withMode(GlassStyle.LIGHT);
    private static final ThemeSettings DARK = ThemeSettings.DEFAULT.withMode(GlassStyle.DARK);

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void awaitIO() throws Exception {
        Field f = StyleReader.class.getDeclaredField("IO");
        f.setAccessible(true);
        ((ExecutorService) f.get(null)).submit(() -> {}).get(3,TimeUnit.SECONDS);
    }

    private static void drain() throws Exception {
        awaitIO();
        Handler.drain();
    }

    private static void load(StyleReader reader, ThemeSettings expected, boolean icon) throws Exception {
        reader.load();
        drain();
        check(reader.backspaceIcon() == icon, "wrong icon for " + ModuleIdentity.AUTHORITY);
        check(reader.value().equals(expected), "wrong fallback theme for " + ModuleIdentity.AUTHORITY);
    }

    public static void main(String[] args) throws Exception {
        String scenario = args[0];
        boolean preview = scenario.equals("preview");
        String authority = preview ? PREVIEW : RELEASE;
        System.setProperty("test.authority", authority);
        ContentResolver bus = new ContentResolver();
        Context host = new Context(bus), app = new Context(bus);
        StyleProvider provider = new StyleProvider();
        provider.context = app;
        bus.provider = provider;
        check(StyleProvider.grant(app), "grant failed");
        check("com.tencent.wetype".equals(bus.target), "grant target");
        SharedPreferences legacy = host.getSharedPreferences(LEGACY,0);
        SharedPreferences own = host.getSharedPreferences(LEGACY + "-" + authority,0);
        SharedPreferences other = host.getSharedPreferences(LEGACY + "-" + (preview ? RELEASE : PREVIEW),0);
        StyleProvider.editTheme(other,DARK).putBoolean(StyleProvider.BACKSPACE_ICON,true).apply();
        StyleProvider.editTheme(legacy,LIGHT).apply();
        if (scenario.equals("ambiguous"))
            legacy.edit().putBoolean(StyleProvider.BACKSPACE_ICON,true).apply();
        if (scenario.equals("own"))
            StyleProvider.editTheme(own,DARK).putBoolean(StyleProvider.BACKSPACE_ICON,true).apply();
        var oldLegacy = new HashMap<>(legacy.memory);
        var oldOther = new HashMap<>(other.memory);
        int writes = own.applies;
        bus.fail = true;
        if (scenario.equals("stopped")) {
            StyleReader stopped = new StyleReader(host,t -> { throw new AssertionError("closed callback"); });
            stopped.load();
            // Let I/O finish but dispose of the reader before the main-thread delivery.
            awaitIO();
            stopped.stop();
            drain();
        }
        StyleReader reader = new StyleReader(host,t -> {});
        switch (scenario) {
            case "legacy", "stopped" -> load(reader,LIGHT,false);
            case "own" -> load(reader,DARK,true);
            case "ambiguous", "preview" -> load(reader,ThemeSettings.DEFAULT,false);
            default -> throw new AssertionError(scenario);
        }
        check(own.applies == writes && bus.takes == 0, "unavailable provider wrote or persisted");
        bus.fail = false;
        ThemeWrites.save(app,LIGHT);
        load(reader,LIGHT,false);
        check(own.contains("mode") && own.contains(StyleProvider.BACKSPACE_ICON)
                && !own.getBoolean(StyleProvider.BACKSPACE_ICON,true), "own cache not populated");
        writes = own.applies;
        load(reader,LIGHT,false);
        check(own.applies == writes, "unchanged appearance rewritten");
        ThemeWrites.icon(app,true);
        load(reader,LIGHT,true);
        check(own.applies == writes+1 && own.getBoolean(StyleProvider.BACKSPACE_ICON,false),
                "icon-only change not cached");
        bus.fail = true;
        load(reader,LIGHT,true);
        check(bus.takes == 1 && StyleProvider.linked(app), "permission was not persisted once");
        check(legacy.memory.equals(oldLegacy) && other.memory.equals(oldOther), "cross-channel write");
        reader.stop();
        drain();
    }
}
