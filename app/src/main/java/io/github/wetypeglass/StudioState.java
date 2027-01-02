package io.github.wetypeglass;

/** 主题工作室的界面编辑态，仅 theme 本身持久化，不保存标签页与预览背景。 */
final class StudioState {
    static final String[] MODES = {"跟随应用", "固定浅色", "固定深色"};
    static final int GRADIENT = 0;
    static final int GLASS = 1;
    static final int KEYS = 2;
    static final int THEMES = 3;

    enum Dial { STRENGTH, TRANSPARENCY, BLUR, SHINE, RADIUS }

    ThemeSettings theme;
    boolean light;
    int tab, backdrop;
    boolean paintings;
    private boolean customGroup;
    static final int CLASSIC = 0, PAINTINGS = 1, CUSTOM = 2;

    int collection() { return paintings ? PAINTINGS : (customGroup ? CUSTOM : CLASSIC); }

    // Browsing never edits a palette or records an undo step.
    void browse(int group) {
        paintings = group == PAINTINGS;
        customGroup = group == CUSTOM;
    }

    void revealSelection() {
        int id = current().gradient;
        browse(id == GlassStyle.CUSTOM ? CUSTOM : isPainting(id) ? PAINTINGS : CLASSIC);
    }

    private static boolean isPainting(int gradient) {
        return gradient >= GlassStyle.FIRST_PAINTING && gradient < GlassStyle.WALLPAPER;
    }

    StudioState(ThemeSettings theme, boolean light) {
        this.light = light;
        apply(theme);
    }

    GlassStyle current() {
        return theme.forLight(light);
    }

    void apply(ThemeSettings value) {
        theme = value;
        if (theme.mode != GlassStyle.AUTO) light = theme.mode == GlassStyle.LIGHT;
        revealSelection();
    }

    /** 应用精选主题的浅深外观与动效，同时保留用户当前的跟随/固定模式。 */
    void applyCurated(ThemeSettings curated) {
        apply(curated.withMode(theme.mode));
    }

    boolean canCompare(ThemeSettings original) {
        if (original.mode != theme.mode) original = original.withMode(theme.mode);
        return !current().sameAppearance(original.forLight(light));
    }

    void select(boolean light) {
        if (theme.mode == GlassStyle.AUTO) this.light = light;
        revealSelection();
    }

    void copyToOther() {
        theme = theme.withStyle(!light, current());
    }

    void update(GlassStyle value) {
        theme = theme.withStyle(light, value);
    }

    void gradient(int preset, int hue1, int hue2) {
        GlassStyle s = current();
        update(new GlassStyle(s.mode, s.transparency, s.blur, s.roundness, s.shine, s.accent,
                preset, s.strength, hue1, hue2, s.gravity, s.optics));
        if (preset != GlassStyle.WALLPAPER) revealSelection();
    }

    void adjust(Dial dial, int value) {
        GlassStyle s = current();
        update(new GlassStyle(
                s.mode,
                dial == Dial.TRANSPARENCY ? value : s.transparency,
                dial == Dial.BLUR ? value : s.blur,
                dial == Dial.RADIUS ? value : s.roundness,
                dial == Dial.SHINE ? value : s.shine,
                s.accent,s.gradient,dial == Dial.STRENGTH ? value : s.strength,
                s.hue1,s.hue2,s.gravity,s.optics,s.ramp,s.photo));
    }

    void resetGlass() {
        update(current().finish(GlassStyle.Finish.ORIGINAL));
    }

    void accent(int color) {
        GlassStyle s = current();
        update(new GlassStyle(s.mode,s.transparency,s.blur,s.roundness,s.shine,color,
                s.gradient,s.strength,s.hue1,s.hue2,s.gravity,s.optics,s.ramp,s.photo));
    }

    /** 对比背景在各标签页保持生效，便于随时检查可读性。 */
    int previewBackdrop() {
        return backdrop;
    }
}
