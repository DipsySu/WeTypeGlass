package io.github.wetypeglass;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 校验六套内置精选主题的完整性、互异性和 JSON 往返一致性。 */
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
            check(ThemeSettings.fromJson(settings.toJson()).equals(settings), "JSON round trip " + theme.id());
            check(CuratedThemes.match(settings.withMode(GlassStyle.DARK)) == theme, "match ignores fixed mode");
            looks.add(settings);
        }
        check(looks.size() == ids.length, "distinct pairs");
        System.out.println("Passed: six curated theme snapshots are stable and complete");
    }
}
