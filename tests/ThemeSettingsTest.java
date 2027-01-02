package io.github.wetypeglass;

import java.util.Arrays;

/** 纯 JVM 测试：具名 JSON 主题配置编解码、失败区分、旧版 int[] 兼容与精选外观匹配。 */
public final class ThemeSettingsTest {
    private static GlassStyle style(int mode, int transparency, int gradient, int hue1, int hue2) {
        return new GlassStyle(mode, transparency, 19, 7, 63, 0xff4589ff, gradient, 58, hue1, hue2);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        GlassStyle light = style(GlassStyle.DARK, 31, 2, 16, 190).withGravity(true);
        GlassStyle dark = style(GlassStyle.LIGHT, 69, GlassStyle.CUSTOM, 300, 40);
        ThemeSettings pair = new ThemeSettings(GlassStyle.AUTO, light, dark, false);
        check(pair.light.mode == GlassStyle.AUTO && pair.dark.mode == GlassStyle.AUTO,
                "styles inherit automatic mode");
        check(pair.forLight(true).transparency == 31 && pair.forLight(false).transparency == 69,
                "independent boards");
        check(!pair.press, "press choice");

        String json = pair.toJson();
        ThemeSettings restored = ThemeSettings.fromJson(json);
        check(pair.equals(restored) && pair.hashCode() == restored.hashCode(), "JSON round trip");
        check(restored.dark.gradient == GlassStyle.CUSTOM && restored.dark.hue1 == 300
                && restored.dark.hue2 == 40, "custom gradient id and hues");

        // 2.5.x 旧版 int[] 编解码兼容校验
        int[] legacy = pair.encode();
        check(legacy.length == ThemeSettings.SIZE, "legacy int[] size");
        check(pair.equals(ThemeSettings.decode(legacy)), "legacy int[] round trip");
        check(Arrays.equals(legacy, ThemeSettings.decode(legacy).encode()), "legacy int[] canonical");

        for (int preset = 9; preset <= 18; preset++) {
            ThemeSettings named = new ThemeSettings(GlassStyle.AUTO,
                    style(GlassStyle.AUTO, 30, preset, 11, 211),
                    style(GlassStyle.AUTO, 70, preset, 289, 71), true);
            ThemeSettings decoded = ThemeSettings.fromJson(named.toJson());
            check(decoded.equals(named), "named palette round trip " + preset);
            check(ThemeSettings.decode(named.encode()).equals(named), "named palette legacy round trip " + preset);
        }

        GlassStyle placed = light.place(.18f, -.12f);
        check(!placed.gravityActive() && placed.optics.placed() && placed.center().equals(light), "freeze motion");
        check(placed.place(-.22f, .17f).center().equals(light), "refreeze remembers motion");
        check(!dark.place(.22f, .15f).center().gravity, "restore stationary look");

        Optics full = new Optics(-400, 500, 1, 4, 3, 5);
        check(full.x() == -245 && full.y() == 235 && full.horizontal(-.22f) > -.25f, "offset bounds");
        ThemeSettings both = new ThemeSettings(0, placed, dark.withOptics(full), true);
        check(ThemeSettings.fromJson(both.toJson()).equals(both), "optics JSON round trip");
        check(ThemeSettings.decode(both.encode()).equals(both), "optics legacy round trip");
        check(both.withMode(2).dark.optics.equals(full), "optics survive mode changes");
        check(both.matchesLook(both.withMode(GlassStyle.DARK)), "matchesLook ignores mode");
        check(!both.matchesLook(both.withPress(false)), "matchesLook checks press");

        ThemeSettings fixed = pair.withMode(GlassStyle.DARK);
        check(fixed.mode == GlassStyle.DARK && fixed.light.mode == GlassStyle.DARK
                && fixed.dark.mode == GlassStyle.DARK, "fixed mode applies to both boards");
        check(fixed.light.gravity && !fixed.dark.gravity, "mode preserves gravity");

        // 区分「用户主动选择 DEFAULT」与「解码失败 / 更高版本」
        ThemeSettings explicitDefault = ThemeSettings.tryFromJson(ThemeSettings.DEFAULT.toJson());
        check(ThemeSettings.DEFAULT.equals(explicitDefault), "explicit DEFAULT returns non-null DEFAULT");
        check(ThemeSettings.tryFromJson(null) == null, "null returns null");
        check(ThemeSettings.tryFromJson("") == null, "blank returns null");
        check(ThemeSettings.tryFromJson("{broken") == null, "corrupt JSON returns null");
        check(ThemeSettings.tryFromJson("{}") == null, "empty object returns null");
        check(ThemeSettings.tryFromJson(json.replace("\"v\":2", "\"v\":99")) == null, "future version returns null");

        check(ThemeSettings.DEFAULT.equals(ThemeSettings.fromStoredPayload(null)), "fresh or icon-only prefs");
        check(ThemeSettings.DEFAULT.equals(ThemeSettings.fromStoredPayload(ThemeSettings.DEFAULT.toJson())),
                "explicit default may replace a cached theme");
        check(pair.equals(ThemeSettings.fromStoredPayload(json)), "stored custom theme");
        check(ThemeSettings.fromStoredPayload("") == null && ThemeSettings.fromStoredPayload("{broken") == null,
                "bad stored JSON must not reset the cache");
        check(ThemeSettings.fromStoredPayload(json.replace("\"v\":2", "\"v\":99")) == null,
                "unknown stored schema must not reset the cache");

        check(ThemeSettings.fromJson(null).equals(ThemeSettings.DEFAULT), "null JSON defaults");
        check(ThemeSettings.fromJson("{broken").equals(ThemeSettings.DEFAULT), "broken JSON defaults");
        check(ThemeSettings.fromJson("{\"v\":99}").equals(ThemeSettings.DEFAULT), "future version fallback");

        String clampedJson = json.replace("\"transparency\":31", "\"transparency\":120")
                .replace("\"mode\":0", "\"mode\":99");
        ThemeSettings clamped = ThemeSettings.fromJson(clampedJson);
        check(clamped.mode == GlassStyle.AUTO && clamped.light.transparency == 80, "out of range clamps");

        System.out.println("Passed: ThemeSettings JSON codec, error distinction, legacy decode and look matching");
    }
}
