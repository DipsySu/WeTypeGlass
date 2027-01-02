package io.github.wetypeglass;

/** Two independent treatments of the same thumbnail. Only the chosen pair is applied. */
final class ImageDraft {
    private ThemeSettings classic, originalTone;
    private boolean light, preserve;

    ImageDraft(ThemeSettings original, ImagePalette colors, boolean light) {
        this.light = light;
        GlassStyle day = classic(original.light,colors.lightStart,colors.lightEnd);
        GlassStyle night = classic(original.dark,colors.darkStart,colors.darkEnd);
        classic = new ThemeSettings(original.mode,day,night,original.press);
        originalTone = new ThemeSettings(original.mode,day.withPhoto(colors.lightTone),
                night.withPhoto(colors.darkTone),original.press);
    }

    static ImageDraft fromPhoto(ThemeSettings original, ImagePalette colors, boolean light) {
        ImageDraft draft = new ImageDraft(original,colors,light);
        draft.preserve(true);
        return draft;
    }

    private static GlassStyle classic(GlassStyle s,int start,int end) {
        // Offer a visible preview even if the previous gradient was disabled.
        int strength = s.strength == 0 ? GlassStyle.DEFAULT_GRADIENT_STRENGTH : s.strength;
        return new GlassStyle(s.mode,s.transparency,s.blur,s.roundness,s.shine,s.accent,
                GlassStyle.CUSTOM,strength,start,end,s.gravity,s.optics);
    }

    void select(boolean light) { this.light = light; }
    boolean light() { return light; }
    void preserve(boolean value) { preserve = value; }
    boolean preserving() { return preserve; }
    GlassStyle current() { return result().forLight(light); }
    ThemeSettings result() { return preserve ? originalTone : classic; }

    void adjust(int start, int end, int strength) {
        GlassStyle next = current().editPair(start,end,strength);
        if (preserve) originalTone = originalTone.withStyle(light,next);
        else classic = classic.withStyle(light,next);
    }
}
