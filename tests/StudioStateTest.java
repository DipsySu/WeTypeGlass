package io.github.wetypeglass;

/** 纯 JVM 测试：工作室状态隔离、精选主题保留固定模式、跨标签对比背景。 */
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
        check(!state.canCompare(pair.withPress(true)), "press alone has no before image");
        check(!state.canCompare(pair.withStyle(false, light)), "other profile outside comparison");
        state.select(false);
        check(state.current().equals(dark), "dark profile selection");
        state.select(true);

        // 对比背景在切换标签页后保持生效。
        state.tab = StudioState.GLASS;
        state.backdrop = 3;
        check(state.previewBackdrop() == 3, "glass preview backdrop");
        state.tab = StudioState.GRADIENT;
        check(state.previewBackdrop() == 3, "backdrop persists across tabs");

        // 固定深色模式下应用精选主题，必须保留固定深色模式。
        state.apply(pair.withMode(GlassStyle.DARK));
        check(!state.light && state.theme.mode == GlassStyle.DARK, "fixed dark mode");
        ThemeSettings sunset = CuratedThemes.ALL.get(3).settings();
        state.applyCurated(sunset);
        check(state.theme.mode == GlassStyle.DARK && !state.light, "curated theme preserves fixed dark mode");
        check(sunset.matchesLook(state.theme), "curated visual styles applied");

        state.apply(pair);
        state.select(true);
        state.adjust(StudioState.Dial.TRANSPARENCY, 55);
        check(state.canCompare(pair), "edited profile shows comparison");
        check(state.current().transparency == 55 && state.theme.dark.transparency == dark.transparency,
                "light adjustment isolated");
        state.gradient(GlassStyle.CUSTOM, 41, 280);
        check(state.current().gradient == GlassStyle.CUSTOM && state.current().hue1 == 41
                && state.current().hue2 == 280 && state.current().gravity, "custom hues preserved");
        state.accent(0xff5079e8);
        check(state.current().accent == 0xff5079e8, "accent update");
        state.resetGlass();
        check(state.current().optics.finish() == 0
                && state.current().transparency == GlassStyle.DEFAULT.transparency, "glass reset");

        state.copyToOther();
        check(state.theme.light.equals(state.theme.dark), "copy to other");
        System.out.println("Passed: StudioState isolation, curated mode preservation and backdrop persistence");
    }
}
