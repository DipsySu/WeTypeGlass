package io.github.wetypeglass;

/** No Android process needed for theme migration and the IPC value layout. */
public final class ThemeSettingsTest {
    private static GlassStyle style(int mode, int transparency, int gradient, int hue1, int hue2) {
        return new GlassStyle(mode,transparency,19,7,63,0xff4589ff,gradient,58,hue1,hue2);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        GlassStyle light = style(GlassStyle.DARK,31,2,16,190).withGravity(true);
        GlassStyle dark = style(GlassStyle.LIGHT,69,GlassStyle.CUSTOM,300,40);
        ThemeSettings pair = new ThemeSettings(GlassStyle.AUTO,light,dark,false);
        check(pair.light.mode == GlassStyle.AUTO && pair.dark.mode == GlassStyle.AUTO,
                "styles inherit automatic mode");
        check(pair.forLight(true).transparency == 31 && pair.forLight(false).transparency == 69,
                "independent boards");
        check(!pair.press, "press choice");

        ThemeSettings restored = ThemeSettings.decode(pair.encode());
        check(pair.equals(restored) && pair.hashCode() == restored.hashCode(), "round trip");
        check(restored.encode().length == 35, "value layout");
        check(restored.encode()[0] == GlassStyle.AUTO && restored.encode()[1] == 31
                        && restored.encode()[9] == 190 && restored.encode()[10] == 69
                        && restored.encode()[18] == 40 && restored.encode()[19] == 0
                        && restored.encode()[20] == 1 && restored.encode()[21] == 0,
                "old values lead the row");

        // Existing user-made files use ID 8 for custom hues. Keep that row
        // byte-stable while accepting the named palette appended at 9..18.
        ThemeSettings restoredCustom = ThemeSettings.decode(pair.encode());
        check(pair.dark.gradient == GlassStyle.CUSTOM && restoredCustom.dark.gradient == 8
                        && restoredCustom.dark.hue1 == 300 && restoredCustom.dark.hue2 == 40,
                "custom gradient id and hues stay stable");
        for (int preset = 9; preset <= 18; preset++) {
            ThemeSettings named = new ThemeSettings(GlassStyle.AUTO,
                    style(GlassStyle.AUTO,30,preset,11,211),
                    style(GlassStyle.AUTO,70,preset,289,71),true);
            ThemeSettings decoded = ThemeSettings.decode(named.encode());
            check(decoded.light.gradient == preset && decoded.dark.gradient == preset
                            && java.util.Arrays.equals(named.encode(),decoded.encode()),
                    "named palette round trip " + preset);
        }

        check(ThemeSettings.decode(java.util.Arrays.copyOf(pair.encode(),22)).equals(pair), "2.3 migration");
        GlassStyle placed = light.place(.18f,-.12f);
        check(!placed.gravityActive() && placed.optics.placed() && placed.center().equals(light), "freeze motion");
        check(placed.place(-.22f,.17f).center().equals(light), "refreeze remembers motion");
        check(!dark.place(.22f,.15f).center().gravity, "restore a stationary look");
        Optics full = new Optics(-400,500,1,4,3,5);
        check(full.x()==-245 && full.y()==235 && full.horizontal(-.22f)>-.25f, "offset bounds");
        ThemeSettings both = new ThemeSettings(0,placed,dark.withOptics(full),true);
        check(ThemeSettings.decode(both.encode()).equals(both), "optics round trip");
        check(both.withMode(2).dark.optics.equals(full), "optics survive mode changes");
        int[] unknown = both.encode();
        unknown[22] = 900;
        check(ThemeSettings.decode(unknown).light.optics.equals(Optics.DEFAULT), "unknown schema");
        check(new Optics(23,42,99,-1,7,9).equals(Optics.DEFAULT), "invalid optics");

        ThemeSettings fixed = pair.withMode(GlassStyle.DARK);
        check(fixed.mode == GlassStyle.DARK && fixed.light.mode == GlassStyle.DARK
                        && fixed.dark.mode == GlassStyle.DARK,
                "fixed mode applies to both boards");
        check(fixed.dark.transparency == 69 && !fixed.press, "mode preserves choices");
        check(fixed.light.gravity && !fixed.dark.gravity, "mode preserves independent gravity choices");

        ThemeSettings edited = pair.withStyle(false,style(GlassStyle.LIGHT,52,4,90,290));
        check(edited.light.equals(pair.light) && edited.dark.transparency == 52
                        && edited.dark.mode == GlassStyle.AUTO,
                "editing dark does not overwrite light");
        check(edited.withPress(true).press && !edited.press, "press copy");
        check(edited.light.gravity && !edited.dark.gravity, "editing dark preserves light gravity");

        int[] legacySix = {GlassStyle.LIGHT,55,12,5,40,0xff07c160};
        ThemeSettings oldSix = ThemeSettings.decode(legacySix);
        check(oldSix.mode == GlassStyle.LIGHT && oldSix.light.equals(oldSix.dark)
                        && oldSix.light.gradient == 0 && oldSix.light.strength == 75 && oldSix.press,
                "six columns migrate");
        int[] legacyEight = {GlassStyle.AUTO,55,12,5,40,0xff07c160,5,42};
        ThemeSettings oldEight = ThemeSettings.decode(legacyEight);
        check(oldEight.light.equals(oldEight.dark) && oldEight.dark.gradient == 5
                        && oldEight.light.strength == 42 && oldEight.dark.hue1 == GlassStyle.DEFAULT_HUE1,
                "eight columns migrate");
        ThemeSettings oldProfiles = ThemeSettings.decode(java.util.Arrays.copyOf(pair.encode(),19));
        check(oldProfiles.equals(new ThemeSettings(GlassStyle.AUTO,
                        light.withGravity(false),dark.withGravity(false),true)),
                "missing press and gravity flags default without discarding profiles");
        ThemeSettings oldSaved = ThemeSettings.decode(java.util.Arrays.copyOf(pair.encode(),20));
        check(!oldSaved.press && !oldSaved.light.gravity && !oldSaved.dark.gravity
                        && oldSaved.light.transparency == 31 && oldSaved.dark.transparency == 69,
                "legacy saved profile keeps press and defaults gravity off");
        int[] legacyTen = {GlassStyle.DARK,63,28,10,80,0xffe87926,6,37,11,251};
        ThemeSettings oldTen = ThemeSettings.decode(legacyTen);
        check(oldTen.light.equals(oldTen.dark) && oldTen.light.mode == GlassStyle.DARK
                        && oldTen.light.gradient == 6 && oldTen.light.hue1 == 11 && oldTen.light.hue2 == 251
                        && oldTen.press,
                "ten columns migrate");

        check(ThemeSettings.decode(null).equals(ThemeSettings.DEFAULT)
                        && ThemeSettings.decode(new int[] {19,96,-9}).equals(ThemeSettings.DEFAULT),
                "short row defaults");
        int[] broken = pair.encode();
        broken[0] = 99;
        broken[1] = 100;
        broken[10] = -2;
        broken[19] = -9;
        ThemeSettings clamped = ThemeSettings.decode(broken);
        check(clamped.mode == GlassStyle.AUTO && clamped.light.transparency == 80
                        && clamped.dark.transparency == 0 && clamped.press,
                "invalid values clamp");
        int[] invalidGradient = pair.encode();
        invalidGradient[1 + 5] = 19;
        invalidGradient[ThemeSettings.DARK_OFFSET + 5] = 19;
        ThemeSettings unknownGradient = ThemeSettings.decode(invalidGradient);
        check(unknownGradient.light.gradient == 0 && unknownGradient.dark.gradient == 0,
                "gradient 19 falls back without changing stored row layout");
        System.out.println("Passed: theme profiles, legacy migration and theme IPC values");
    }
}
