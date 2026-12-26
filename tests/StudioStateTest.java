package io.github.wetypeglass;

/** Pure JVM checks for the settings editor's transient state boundaries. */
public final class StudioStateTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static GlassStyle style(int mode, int gradient, int transparency, int blur,
                                    int shine, int radius, int accent, boolean gravity) {
        return new GlassStyle(mode, transparency, blur, radius, shine, accent,
                gradient, 67, 23, 311, gravity);
    }

    public static void main(String[] args) {
        GlassStyle light = style(GlassStyle.AUTO, 7, 31, 9, 44, 6, 0xff139b79, true);
        GlassStyle dark = style(GlassStyle.AUTO, 4, 68, 17, 72, 11, 0xffd46b54, false);
        ThemeSettings pair = new ThemeSettings(GlassStyle.AUTO, light, dark, false);
        StudioState state = new StudioState(pair, true);

        check(state.current().equals(light), "initial light profile");
        check(!state.canCompare(pair), "unchanged profile hides comparison");
        check(!state.canCompare(pair.withPress(true)), "press behaviour alone has no before image");
        check(!state.canCompare(pair.withStyle(false,light)), "other profile is outside the comparison");
        check(!state.canCompare(pair.withMode(GlassStyle.LIGHT)), "mode alone has no before image");
        state.select(false);
        check(state.current().equals(dark), "dark profile selection");
        state.select(true);
        check(state.current().equals(light), "light profile selection");

        state.tab = StudioState.GLASS;
        state.backdrop = 3;
        check(state.previewBackdrop() == 3, "glass preview backdrop");
        state.tab = StudioState.GRADIENT;
        check(state.previewBackdrop() == 0, "gradient preview does not persist backdrop");

        StudioState browser = new StudioState(pair,true);
        browser.paintings = true;
        check(browser.theme.equals(pair), "browsing paintings leaves both profiles untouched");
        browser.gradient(18, light.hue1, light.hue2);
        ThemeSettings painted = browser.theme;
        check(browser.paintings && painted.dark.equals(dark), "painting selection edits only light");
        browser.select(false);
        check(!browser.paintings, "classic dark profile opens its own collection");
        browser.select(true);
        check(browser.paintings, "reopening the light profile shows its painting");
        browser.apply(pair);
        check(!browser.paintings, "undo restores the classic collection");
        browser.apply(painted);
        check(browser.paintings, "import or redo restores the painting collection");
        browser.gradient(GlassStyle.CUSTOM, 12, 51);
        check(!browser.paintings, "custom stays separate from the painting series");

        state.light = true;
        int darkTransparency = state.theme.dark.transparency;
        state.adjust(StudioState.Dial.TRANSPARENCY, 55);
        check(state.canCompare(pair), "edited profile shows comparison");
        check(state.current().transparency == 55 && state.theme.dark.transparency == darkTransparency,
                "light adjustment isolated");
        state.adjust(StudioState.Dial.BLUR, 3);
        state.adjust(StudioState.Dial.SHINE, 88);
        state.adjust(StudioState.Dial.RADIUS, 12);
        state.adjust(StudioState.Dial.STRENGTH, 42);
        check(state.current().blur == 3 && state.current().shine == 88
                        && state.current().roundness == 12 && state.current().strength == 42,
                "dial updates");

        state.gradient(GlassStyle.CUSTOM, 41, 280);
        check(state.current().gradient == GlassStyle.CUSTOM && state.current().hue1 == 41
                        && state.current().hue2 == 280 && state.current().gravity,
                "custom hues and gravity preserved");
        state.accent(0xff5079e8);
        check(state.current().accent == 0xff5079e8, "accent update");

        state.update(state.current().withOptics(state.current().optics.withShape(3)));
        state.gradient(4,13,230);
        check(state.current().optics.shape()==3 && state.theme.dark.optics.shape()==0,
                "changing palette retains shape in this profile only");
        int savedGradient = state.current().gradient;
        int savedRadius = state.current().roundness;
        for (GlassStyle.Finish preset : GlassStyle.Finish.values()) {
            GlassStyle changed = state.current().finish(preset);
            check(changed.optics.finish()==preset.ordinal() && changed.shine==preset.shine
                    && changed.blur==preset.blur && changed.transparency==preset.transmission
                    && changed.optics.shape()==3 && changed.gravity && changed.gradient==savedGradient,
                    "finish changes glass only");
            state.update(changed);
        }
        state.resetGlass();
        check(state.current().optics.finish()==0, "reset finish");
        check(state.current().transparency == GlassStyle.DEFAULT.transparency
                        && state.current().blur == GlassStyle.DEFAULT.blur
                        && state.current().shine == GlassStyle.DEFAULT.shine,
                "glass reset restores glass controls");
        check(state.current().gradient == savedGradient && state.current().roundness == savedRadius
                        && state.current().accent == 0xff5079e8 && state.current().gravity,
                "glass reset keeps other controls");

        state.update(state.current().place(.16f,-.09f));
        GlassStyle source = state.current();
        GlassStyle donor = dark.finish(GlassStyle.Finish.ICE);
        GlassStyle colors = source.borrowColors(donor), glass = source.borrowGlass(donor);
        check(colors.gradient == donor.gradient && colors.hue1==donor.hue1 && colors.hue2==donor.hue2
                && colors.accent==donor.accent && colors.strength==donor.strength
                && colors.optics.equals(source.optics) && colors.blur==source.blur, "borrow only palette");
        check(glass.blur==donor.blur && glass.transparency==donor.transparency
                && glass.shine==donor.shine && glass.optics.finish()==donor.optics.finish()
                && glass.roundness==source.roundness && glass.gradient==source.gradient
                && glass.optics.x()==source.optics.x() && glass.optics.shape()==source.optics.shape()
                && glass.accent==source.accent && glass.gravity==source.gravity, "borrow only glass");
        state.copyToOther();
        check(source.equals(state.current()) && source.equals(state.theme.dark)
                && !state.theme.press && state.light, "exact light copy, keeps mode and press");
        state.apply(pair.withMode(GlassStyle.DARK));
        check(!state.light && state.theme.mode == GlassStyle.DARK, "fixed dark mode");
        check(!state.canCompare(pair), "fixed mode compares only the same profile");
        state.select(true);
        check(!state.light, "fixed mode blocks profile selection");
        state.copyToOther();
        check(state.theme.dark.equals(state.theme.light) && state.theme.mode==GlassStyle.DARK
                && state.current().gradient==4, "copy dark in fixed mode");
        state.apply(pair.withMode(GlassStyle.LIGHT));
        check(state.light && state.theme.mode == GlassStyle.LIGHT, "fixed light mode");
        state.apply(pair.withMode(GlassStyle.AUTO));
        state.select(false);
        check(!state.light && state.current().equals(pair.dark), "mode switch returns to auto profiles");

        System.out.println("Passed: studio profile isolation, transient preview, controls and reset boundaries");
    }
}
