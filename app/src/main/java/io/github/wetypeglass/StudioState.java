package io.github.wetypeglass;

/** One editor. Only the theme is persisted, never the tab, test backdrop or preview pose. */
final class StudioState {
    static final String[] MODES = {"跟随应用","固定浅色","固定深色"};
    static final int GRADIENT = 0, GLASS = 1, KEYS = 2, THEMES = 3;
    enum Dial { STRENGTH, TRANSPARENCY, BLUR, SHINE, RADIUS }
    ThemeSettings theme;
    boolean light;
    int tab, backdrop;
    boolean paintings; // Browsing either collection must not edit the selected preset.

    StudioState(ThemeSettings theme, boolean light) {
        this.light = light;
        apply(theme);
    }

    GlassStyle current() { return theme.forLight(light); }

    void apply(ThemeSettings value) {
        theme = value;
        if (theme.mode != GlassStyle.AUTO) light = theme.mode == GlassStyle.LIGHT;
        paintings = current().gradient >= GlassStyle.FIRST_PAINTING;
    }

    /** Compare the visible profile only. Switching the app policy has no visual of its own. */
    boolean canCompare(ThemeSettings original) {
        if (original.mode != theme.mode) original = original.withMode(theme.mode);
        return !current().equals(original.forLight(light));
    }

    void select(boolean light) {
        if (theme.mode == GlassStyle.AUTO) this.light = light;
        paintings = current().gradient >= GlassStyle.FIRST_PAINTING;
    }

    void copyToOther() { theme = theme.withStyle(!light,current()); }

    void update(GlassStyle value) { theme = theme.withStyle(light,value); }

    void gradient(int preset, int hue1, int hue2) {
        GlassStyle s = current();
        update(new GlassStyle(s.mode,s.transparency,s.blur,s.roundness,s.shine,s.accent,
                preset,s.strength,hue1,hue2,s.gravity,s.optics));
        paintings = current().gradient >= GlassStyle.FIRST_PAINTING;
    }

    void adjust(Dial dial, int value) {
        GlassStyle s = current();
        update(new GlassStyle(s.mode,
                dial == Dial.TRANSPARENCY ? value : s.transparency,
                dial == Dial.BLUR ? value : s.blur,
                dial == Dial.RADIUS ? value : s.roundness,
                dial == Dial.SHINE ? value : s.shine,
                s.accent,s.gradient,dial == Dial.STRENGTH ? value : s.strength,
                s.hue1,s.hue2,s.gravity,s.optics));
    }

    void resetGlass() {
        update(current().finish(GlassStyle.Finish.ORIGINAL));
    }

    void accent(int color) {
        GlassStyle s = current();
        update(new GlassStyle(s.mode,s.transparency,s.blur,s.roundness,s.shine,color,
                s.gradient,s.strength,s.hue1,s.hue2,s.gravity,s.optics));
    }

    int previewBackdrop() { return tab == GLASS ? backdrop : 0; }
}
