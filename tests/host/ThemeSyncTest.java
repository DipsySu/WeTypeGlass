package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Handler;
import de.robv.android.xposed.XSharedPreferences;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Exercise real migration, the named JSON cursor, and the two live refresh paths. */
public final class ThemeSyncTest {
    private static final String AUTHORITY = "io.github.dipsysu.wetypeglass.style";
    private static final ThemeSettings DARK = ThemeSettings.DEFAULT.withMode(GlassStyle.DARK);
    private static final String ICON = StyleProvider.BACKSPACE_ICON;
    private static final String PAYLOAD = StyleProvider.KEY_JSON;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void load(StyleReader reader, ThemeSettings theme, boolean icon) throws Exception {
        reader.load();
        var field = StyleReader.class.getDeclaredField("IO");
        field.setAccessible(true);
        ((ExecutorService) field.get(null)).submit(() -> {}).get(3, TimeUnit.SECONDS);
        Handler.drain();
        check(reader.value().equals(theme) && reader.backspaceIcon() == icon, "wrong live theme or icon");
    }

    private static void migration(Path dir) throws Exception {
        Context app = new Context(new ContentResolver());
        app.activated = true;
        app.dataDir = dir.toFile();
        Path xml = Files.createDirectory(dir.resolve("shared_prefs"));
        Path prefs = xml.resolve("theme-json-v2.xml");
        Path library = xml.resolve("theme-library-v2.xml");
        try {
            Files.writeString(prefs, "<map><boolean name=\"backspace_icon\" value=\"true\"/></map>");
            app.getSharedPreferences("theme-v2", 0).edit().putInt("mode", GlassStyle.DARK).apply();
            check(StyleProvider.read(app).equals(ThemeSettings.DEFAULT) && StyleProvider.backspaceIcon(app),
                    "icon-only private file must take precedence over older settings");

            String old = "[{\"name\":\"Old\",\"settings\":" + Arrays.toString(DARK.encode()) + "}]";
            app.getSharedPreferences("theme-library-v1", 0).edit().putString("entries", old).apply();
            Files.writeString(library, "<map><string name=\"entries\">[]</string></map>");
            check(new ThemeLibrary(app).entries().isEmpty()
                    && "[]".equals(app.getSharedPreferences("theme-library-v2", 0).getString("entries", null)),
                    "deleted favourites must not return on activation");
        } finally {
            Files.deleteIfExists(prefs);
            Files.deleteIfExists(library);
            Files.delete(xml);
            Files.delete(dir);
        }
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("test.authority", AUTHORITY);
        migration(Files.createTempDirectory(Files.createDirectories(Path.of(".build")), "prefs-"));

        ContentResolver bus = new ContentResolver();
        Context app = new Context(bus), host = new Context(bus);
        app.activated = true;
        bus.provider = new StyleProvider();
        bus.provider.context = app;
        check(StyleProvider.grant(app), "read grant");
        SharedPreferences module = StyleProvider.themePrefs(app);
        SharedPreferences cache = host.getSharedPreferences("wetypeglass-style-" + AUTHORITY, 0);
        StyleReader reader = new StyleReader(host, t -> {});
        ThemeWrites.save(app, DARK);
        ThemeWrites.icon(app, true);
        check(ModuleIdentity.ACTION_THEME_CHANGED.equals(app.broadcast.action)
                && StyleProvider.TARGET.equals(app.broadcast.target), "directed refresh");
        try (Cursor c = bus.query(StyleProvider.URI, new String[]{StyleProvider.COL_JSON}, null, null, null)) {
            check(c.moveToFirst() && c.getColumnIndex(StyleProvider.COL_JSON) == 0
                    && DARK.equals(ThemeSettings.tryFromJson(c.getString(0))), "named JSON projection");
        }
        XSharedPreferences.source = module;
        bus.fail = true;
        load(reader, DARK, true);
        check(bus.takes == 0, "valid XPrefs should not require a provider grant");
        bus.fail = false;
        int writes = cache.applies;
        for (String bad : new String[]{"{broken", DARK.toJson().replace("\"v\":2", "\"v\":99")}) {
            module.edit().putString(PAYLOAD, bad).putBoolean(ICON, false).apply();
            load(reader, DARK, true);
            check(cache.applies == writes, "bad prefs reset the IME cache");
        }
        ThemeWrites.save(app, ThemeSettings.DEFAULT);
        load(reader, ThemeSettings.DEFAULT, false);
        module.edit().remove(PAYLOAD).putBoolean(ICON, true).apply();
        bus.fail = true;
        load(reader, ThemeSettings.DEFAULT, true);
        bus.fail = false;
        XSharedPreferences.source = null;
        load(reader, ThemeSettings.DEFAULT, true);
        check(bus.takes == 1, "missing XPrefs must fall back to the provider");
        reader.stop();
    }
}
