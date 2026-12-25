package io.github.wetypeglass;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The hand-picked looks must remain complete, safe local snapshots. */
public final class CuratedThemesTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<CuratedThemes.Theme> all = CuratedThemes.ALL;
        String[] ids = {"moon", "obsidian", "polar", "sunset", "ocean", "amber"};
        String[] names = {"月白", "黑曜", "极昼", "晚霞", "深海", "琥珀"};
        check(all.size() == ids.length, "theme count");
        Set<ThemeSettings> looks = new HashSet<>();
        for (int i = 0; i < all.size(); i++) {
            CuratedThemes.Theme theme = all.get(i);
            check(ids[i].equals(theme.id()) && names[i].equals(theme.name()), "stable order " + i);
            check(theme.caption().length() >= 6 && theme.caption().length() <= 12, "caption " + theme.id());
            ThemeSettings settings = theme.settings();
            check(settings.mode == GlassStyle.AUTO && settings.press, "automatic press " + theme.id());
            check(!settings.light.gravity && !settings.dark.gravity, "static motion " + theme.id());
            check(settings.light.optics.cycle() == DayCycle.OFF && settings.dark.optics.cycle() == DayCycle.OFF,
                    "fixed daylight " + theme.id());
            check(settings.light.mode == GlassStyle.AUTO && settings.dark.mode == GlassStyle.AUTO,
                    "profile modes " + theme.id());
            check(ThemeSettings.decode(settings.encode()).equals(settings), "round trip " + theme.id());
            check(settings.light.accent != 0xff000000 && settings.dark.accent != 0xff000000,
                    "readable accent " + theme.id());
            looks.add(settings);
        }
        check(looks.size() == ids.length, "distinct pairs");
        boolean immutable = false;
        try {
            all.add(all.get(0));
        } catch (UnsupportedOperationException expected) {
            immutable = true;
        }
        check(immutable, "immutable catalogue");
        check(all.get(4).settings().light.gradient == GlassStyle.CUSTOM
                        && all.get(4).settings().light.hue1 == 164,
                "ocean custom hues");
        System.out.println("Passed: six curated theme snapshots are stable and complete");
    }
}
