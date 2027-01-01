package io.github.wetypeglass;

import java.util.List;

/** 六套内置浅深成对主题。 */
final class CuratedThemes {
    private CuratedThemes() {}

    record Theme(String id, String name, String caption, ThemeSettings settings) {}

    static final List<Theme> ALL = List.of(
            theme("moon", "月白", "清冷留白的月色",
                    style(52, 27, 10, 42, 0xff245a72, 0, 0, 0, 1),
                    style(29, 25, 10, 24, 0xffa6d5eb, 0, 0, 0, 1)),
            theme("obsidian", "黑曜", "低调黑曜余光",
                    style(37, 25, 9, 24, 0xff404c58, 0, 0, 0, 5),
                    style(20, 18, 9, 16, 0xffbdc8d2, 0, 0, 0, 5)),
            theme("polar", "极昼", "冰蓝水晶晨光",
                    style(61, 10, 11, 80, 0xff09548b, 6, 72, 2, 2),
                    style(48, 12, 11, 68, 0xff99ddff, 6, 76, 2, 2)),
            theme("sunset", "晚霞", "暖霞映进珍珠",
                    style(36, 25, 10, 75, 0xffa13835, 5, 78, 3, 4),
                    style(27, 23, 10, 64, 0xffffcea0, 5, 83, 3, 4)),
            theme("ocean", "深海", "墨蓝深海微光",
                    style(53, 15, 9, 67, 0xff005c65, GlassStyle.CUSTOM, 88, 4, 3, 164, 212),
                    style(38, 17, 9, 57, 0xff98f6eb, GlassStyle.CUSTOM, 92, 4, 3, 164, 212)),
            theme("amber", "琥珀", "琥珀烟雾电影感",
                    style(29, 20, 10, 39, 0xff753904, GlassStyle.CUSTOM, 79, 5, 5, 42, 19),
                    style(19, 18, 10, 31, 0xffffce86, GlassStyle.CUSTOM, 94, 5, 5, 42, 19))
    );

    static Theme match(ThemeSettings pair) {
        if (pair == null) return null;
        for (Theme theme : ALL) {
            if (theme.settings().matchesLook(pair)) return theme;
        }
        return null;
    }

    static String title(ThemeSettings pair) {
        Theme matched = match(pair);
        return matched != null ? matched.name() : "我的雾光";
    }

    private static Theme theme(String id, String name, String caption, GlassStyle light, GlassStyle dark) {
        return new Theme(id, name, caption, new ThemeSettings(GlassStyle.AUTO, light, dark, true));
    }

    private static GlassStyle style(int transparency, int blur, int roundness, int shine, int accent,
                                    int gradient, int strength, int shape, int finish) {
        return style(transparency, blur, roundness, shine, accent, gradient, strength, shape, finish,
                GlassStyle.DEFAULT_HUE1, GlassStyle.DEFAULT_HUE2);
    }

    private static GlassStyle style(int transparency, int blur, int roundness, int shine, int accent,
                                    int gradient, int strength, int shape, int finish, int hue1, int hue2) {
        return new GlassStyle(GlassStyle.AUTO, transparency, blur, roundness, shine, accent,
                gradient, strength, hue1, hue2, false,
                new Optics(0, 0, Optics.DEFAULT_POSE, shape, finish, DayCycle.OFF));
    }
}
