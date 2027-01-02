package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;

import java.nio.file.Files;
import java.nio.file.Path;

/** Same package, separate Android private and LSPosed preferences directories. */
public final class StudioPreferencesTest {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) throws Exception {
        Context app = new Context(new ContentResolver());
        app.activated = true;
        Path dir = Files.createTempDirectory(Files.createDirectories(Path.of(".build")), "palette-");
        app.dataDir = dir.toFile();
        Path xml = Files.createDirectory(dir.resolve("shared_prefs"));
        Path colors = xml.resolve("studio-colors-v1.xml");
        Path ui = xml.resolve("studio-ui.xml");
        String ramp = "m:" + ThemeRamps.pack(new ColorRamp(45, new int[]{0,44,100}, new int[]{10,90,37}));
        String photo = "p:112233,445566,778899";
        String source = "<map><string name=\"light\">7/broken/11/" + ramp + "/4</string>"
                + "<string name=\"dark\">" + photo + "/8,45,120</string><string name=\"unknown\">7</string></map>";
        try {
            Files.writeString(colors, source);
            Files.writeString(ui, "<map><boolean name=\"expanded\" value=\"true\"/>"
                    + "<boolean name=\"dragHintSeen\" value=\"true\"/></map>");
            SharedPreferences prefs = StudioPreferences.colors(app);
            prefs.edit().putString("light", "11/2").apply();
            app.getSharedPreferences("studio-ui", 0).edit().putBoolean("expanded", false).apply();
            StudioPreferences.open(app, false);
            check(!prefs.contains("dark") && "11/2".equals(prefs.getString("light", "")), "unredirected store changed");
            SharedPreferences settings = StudioPreferences.open(app, true);
            check(!settings.getBoolean("expanded", true) && settings.getBoolean("dragHintSeen", false),
                    "new studio settings must win");
            check(("11/2/7/" + ramp).equals(prefs.getString("light", "")), "merge in order, deduplicate and cap");
            check((photo + "/8,45,120").equals(prefs.getString("dark", "")), "independent empty dark destination");
            check(!prefs.contains("unknown") && source.equals(Files.readString(colors)), "preserve private source");
            int writes = prefs.applies;
            StudioPreferences.open(app, true);
            check(prefs.applies == writes, "reopened studio rewrote recents");
            StudioPreferences.clearColors(app);
            StudioPreferences.open(app, true);
            check(!prefs.contains("light") && !prefs.contains("dark"), "cleared history returned");

            Context clean = new Context(new ContentResolver());
            clean.dataDir = dir.toFile();
            clean.activated = true;
            Files.writeString(colors, "<map><string name=\"light\">incomplete");
            StudioPreferences.open(clean, true);
            check(StudioPreferences.colors(clean).applies == 0, "broken XML was imported");
            Files.writeString(colors, source);
            StudioPreferences.open(clean, true);
            check(("7/11/" + ramp + "/4").equals(StudioPreferences.colors(clean).getString("light", "")),
                    "clean migration or retry after damaged XML");
            check(StudioPreferences.open(clean, true).getBoolean("expanded", false), "missing expanded preference");
        } finally {
            Files.deleteIfExists(colors);
            Files.deleteIfExists(ui);
            Files.delete(xml);
            Files.delete(dir);
        }
    }
}
