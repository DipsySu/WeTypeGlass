package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.StringJoiner;

/** Run the real private-XML migration with Android's redirected preferences represented in memory. */
public final class ThemeLibraryMigrationTest {
    private static final int SETTINGS_LIMIT = 512 * 1024;
    private static final int COUNT = 4102;
    private static final String V1 = "theme-library-v1";
    private static final String V2 = "theme-library-v2";
    private static final String KEY = "entries";
    private static final String UNKNOWN = "{\"name\":\"future\",\"theme\":\"{\\\"v\\\":99}\"}";

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Context app(Path dir) {
        Context app = new Context(new ContentResolver());
        app.activated = true;
        app.dataDir = dir.toFile();
        return app;
    }

    private static String legacy(int count) {
        String values = Arrays.toString(ThemeSettings.DEFAULT.encode());
        StringJoiner rows = new StringJoiner(",", "[", "]");
        for (int i = 0; i < count; i++) {
            rows.add("{\"name\":\"春风 & " + i + "\",\"settings\":" + values + "}");
        }
        return rows.toString();
    }

    private static String xml(String raw) {
        return "<map><string name=\"entries\">" + raw.replace("&", "&amp;") + "</string></map>";
    }

    private static String padded(String raw, int size) {
        String document = xml(raw);
        return document + " ".repeat(size - document.getBytes(StandardCharsets.UTF_8).length);
    }

    private static void checkLargeLibrary(ThemeLibrary library) {
        List<ThemeLibrary.Entry> entries = library.entries();
        check(entries.size() == COUNT, "large collection partially migrated");
        for (int i = 0; i < COUNT; i++) {
            check(entries.get(i).name.equals("春风 & " + i)
                    && entries.get(i).settings.equals(ThemeSettings.DEFAULT), "wrong entry " + i);
        }
    }

    private static void checkBlocked(Context app, ThemeLibrary.Migration reason) {
        ThemeLibrary library = new ThemeLibrary(app);
        check(library.migration == reason && library.entries().isEmpty(), "stale v1 resurfaced");
        check(!library.put("new", ThemeSettings.DEFAULT), "cannot write over a failed migration");
        check(!app.getSharedPreferences(V2, 0).contains(KEY), "write permanently masked the source");
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory(Files.createDirectories(Path.of(".build")), "library-");
        Path prefs = Files.createDirectory(dir.resolve("shared_prefs"));
        Path v1 = prefs.resolve(V1 + ".xml");
        Path v2 = prefs.resolve(V2 + ".xml");
        try {
            String old = legacy(1);
            for (int size : new int[]{SETTINGS_LIMIT - 1, SETTINGS_LIMIT, SETTINGS_LIMIT + 1}) {
                Files.writeString(v1, padded(old, size));
                check((LegacyPrefsXml.read(v1.toFile()) != null) == (size <= SETTINGS_LIMIT),
                        "ordinary preference limit changed");
                check(new ThemeLibrary(app(dir)).entries().size() == 1, "v1 limit " + size);
            }

            Files.writeString(v1, xml(legacy(COUNT)));
            Context large = app(dir);
            checkLargeLibrary(new ThemeLibrary(large));
            String migrated = large.getSharedPreferences(V2, 0).getString(KEY, null);
            String mixed = "[" + UNKNOWN + "," + migrated.substring(1);
            Files.writeString(v2, xml(mixed));
            check(Files.size(v1) > SETTINGS_LIMIT && Files.size(v2) > SETTINGS_LIMIT, "small fixtures");
            Files.writeString(v1, xml(old));
            Context redirected = app(dir);
            ThemeLibrary library = new ThemeLibrary(redirected);
            checkLargeLibrary(library);
            SharedPreferences target = redirected.getSharedPreferences(V2, 0);
            check(mixed.equals(target.getString(KEY, null)), "v2 source was rewritten");
            check(library.put("new", ThemeSettings.DEFAULT)
                    && new ThemeLibrary(redirected).entries().size() == COUNT + 1
                    && target.getString(KEY, "").contains(UNKNOWN), "lost records after adding a favourite");

            Context retry = app(dir);
            retry.getSharedPreferences(V1, 0).edit().putString(KEY, old).apply();
            int limit = LegacyPrefsXml.LIBRARY_MAX_BYTES;
            Files.writeString(v2, padded("[]", limit + 1));
            checkBlocked(retry, ThemeLibrary.Migration.TOO_LARGE);
            check(Files.size(v2) == limit + 1, "source changed");
            Files.writeString(v2, "<map><string name=\"entries\">[]</string>");
            checkBlocked(retry, ThemeLibrary.Migration.FAILED);
            Files.writeString(v2, "<broken/>");
            checkBlocked(retry, ThemeLibrary.Migration.FAILED);
            Files.delete(v2);
            Files.createDirectory(v2);
            checkBlocked(retry, ThemeLibrary.Migration.FAILED);
            Files.delete(v2);
            Files.writeString(v2, xml(mixed));
            checkLargeLibrary(new ThemeLibrary(retry));

            Files.writeString(v2, padded("[]", limit));
            Context cleared = app(dir);
            check(new ThemeLibrary(cleared).entries().isEmpty()
                    && "[]".equals(cleared.getSharedPreferences(V2, 0).getString(KEY, null)),
                    "a private [] at the library limit must preserve an intentional clear");
            Files.writeString(v2, xml("[broken"));
            check(new ThemeLibrary(app(dir)).entries().size() == 1, "readable invalid JSON permits v1 fallback");
            check(new ThemeLibrary(cleared).entries().isEmpty(), "target [] must take precedence");

            Files.delete(v2);
            Files.writeString(v1, padded(old, limit + 1));
            Context retryOld = app(dir);
            checkBlocked(retryOld, ThemeLibrary.Migration.TOO_LARGE);
            Files.writeString(v1, xml(old));
            ThemeLibrary recovered = new ThemeLibrary(retryOld);
            check(recovered.put("new", ThemeSettings.DEFAULT)
                    && new ThemeLibrary(retryOld).entries().size() == 2, "v1 retry did not recover both entries");
        } finally {
            Files.deleteIfExists(v2);
            Files.deleteIfExists(v1);
            Files.delete(prefs);
            Files.delete(dir);
        }
    }
}
