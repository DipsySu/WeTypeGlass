package io.github.wetypeglass;

import java.util.Objects;

/** All values are presentation choices. No app/editor state is persisted. */
final class GlassStyle {
    static final int AUTO = 0, LIGHT = 1, DARK = 2;
    // These IDs are stored in preferences, favorites and portable themes.
    static final int MAX_GRADIENT = 18, CUSTOM = 8;
    static final int FIRST_PAINTING = 9;
    static final int DEFAULT_HUE1 = 200, DEFAULT_HUE2 = 320;
    static final int DEFAULT_GRADIENT_STRENGTH = 75;
    static final GlassStyle DEFAULT = new GlassStyle(AUTO, 44, 23, 8, 50, 0xff07c160,
            0, DEFAULT_GRADIENT_STRENGTH);
    final int mode, transparency, blur, roundness, shine, accent, gradient, strength;
    /** The two hues, in degrees, of the gradient the user mixes. Used only when gradient is CUSTOM. */
    final int hue1, hue2;
    /** Moves an active gradient with the phone's filtered tilt. */
    final boolean gravity;
    final Optics optics;
    /** Optional multi-stop CUSTOM field. The two endpoint hues stay readable by older versions. */
    final ColorRamp ramp;
    final PhotoTone photo;

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent) {
        this(mode,transparency,blur,roundness,shine,accent,0,DEFAULT_GRADIENT_STRENGTH);
    }

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent,
               int gradient, int strength) {
        this(mode,transparency,blur,roundness,shine,accent,gradient,strength,DEFAULT_HUE1,DEFAULT_HUE2);
    }

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent,
               int gradient, int strength, int hue1, int hue2) {
        this(mode,transparency,blur,roundness,shine,accent,gradient,strength,hue1,hue2,false);
    }

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent,
               int gradient, int strength, int hue1, int hue2, boolean gravity) {
        this(mode,transparency,blur,roundness,shine,accent,gradient,strength,hue1,hue2,gravity,Optics.DEFAULT);
    }

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent,
               int gradient, int strength, int hue1, int hue2, boolean gravity, Optics optics) {
        this(mode,transparency,blur,roundness,shine,accent,gradient,strength,hue1,hue2,gravity,optics,null);
    }

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent,
               int gradient, int strength, int hue1, int hue2, boolean gravity, Optics optics, ColorRamp ramp) {
        this(mode,transparency,blur,roundness,shine,accent,gradient,strength,hue1,hue2,gravity,optics,ramp,null);
    }

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent,
               int gradient, int strength, int hue1, int hue2, boolean gravity, Optics optics,
               ColorRamp ramp, PhotoTone photo) {
        if (photo!=null && (gradient!=CUSTOM || ramp!=null || hue1!=photo.startHue() || hue2!=photo.endHue()))
            throw new IllegalArgumentException("photo endpoints");
        this.photo = photo;
        if (ramp != null && (gradient != CUSTOM || hue1 != ramp.hue(0) || hue2 != ramp.hue(ramp.size()-1)))
            throw new IllegalArgumentException("ramp endpoints");
        this.ramp = ramp;
        this.optics = optics;
        this.mode = mode == LIGHT || mode == DARK ? mode : AUTO;
        this.transparency = clamp(transparency, 0, 80);
        this.blur = clamp(blur, 0, 34);
        this.roundness = clamp(roundness, 3, 14);
        this.shine = clamp(shine, 0, 100);
        this.accent = accent | 0xff000000;
        this.gradient = gradient >= 0 && gradient <= MAX_GRADIENT ? gradient : 0;
        this.strength = clamp(strength, 0, 100);
        this.hue1 = clamp(hue1, 0, 359);
        this.hue2 = clamp(hue2, 0, 359);
        this.gravity = gravity;
    }

    enum Finish {
        ORIGINAL("原样",44,23,50), FROST("磨砂",29,33,30), CRYSTAL("水晶",59,8,85),
        ICE("冰透",70,14,63), PEARL("珍珠",34,26,74), SMOKE("烟熏",24,19,38);

        final String title;
        final int transmission, blur, shine;
        Finish(String title,int transmission,int blur,int shine) {
            this.title = title;
            this.transmission = transmission;
            this.blur = blur;
            this.shine = shine;
        }
    }

    GlassStyle finish(Finish preset) {
        return new GlassStyle(mode,preset.transmission,preset.blur,roundness,preset.shine,accent,
                gradient,strength,hue1,hue2,gravity,optics.withFinish(preset.ordinal()),ramp,photo);
    }

    GlassStyle atHour(int hour) {
        if (optics.cycle()!=DayCycle.AUTO) return this;
        return withOptics(optics.withCycle(DayCycle.at(DayCycle.AUTO,hour)));
    }

    float tintStrength() { return Math.min(1f,strength/100f*DayCycle.tint(optics.cycle())); }
    float edgeLight() { return Math.min(2f,shine/50f*DayCycle.shine(optics.cycle())); }

    GlassStyle withRamp(ColorRamp value) {
        return new GlassStyle(mode,transparency,blur,roundness,shine,accent,CUSTOM,strength,
                value.hue(0),value.hue(value.size()-1),gravity,optics,value);
    }

    GlassStyle withPhoto(PhotoTone value) {
        return new GlassStyle(mode,transparency,blur,roundness,shine,accent,CUSTOM,strength,
                value.startHue(),value.endHue(),gravity,optics,null,value);
    }

    // Preserve lightness and saturation when the hue sliders edit a photo pigment.
    GlassStyle editPair(int first,int last,int intensity) {
        PhotoTone next = photo==null ? null : photo.withHues(first,last);
        return new GlassStyle(mode,transparency,blur,roundness,shine,accent,CUSTOM,intensity,
                next==null ? first : next.startHue(),next==null ? last : next.endHue(),gravity,optics,null,next);
    }

    GlassStyle withGravity(boolean gravity) {
        return new GlassStyle(mode,transparency,blur,roundness,shine,accent,gradient,strength,
                hue1,hue2,gravity,optics,ramp,photo);
    }

    GlassStyle borrowColors(GlassStyle source) {
        return new GlassStyle(mode,transparency,blur,roundness,shine,source.accent,
                source.gradient,source.strength,source.hue1,source.hue2,gravity,optics,source.ramp,source.photo);
    }

    GlassStyle borrowGlass(GlassStyle source) {
        return new GlassStyle(mode,source.transparency,source.blur,roundness,source.shine,accent,
                gradient,strength,hue1,hue2,gravity,optics.withFinish(source.optics.finish()),ramp,photo);
    }

    GlassStyle withOptics(Optics next) {
        return new GlassStyle(mode,transparency,blur,roundness,shine,accent,gradient,strength,
                hue1,hue2,gravity,next,ramp,photo);
    }

    GlassStyle place(float x,float y) {
        return withOptics(optics.place(x,y,gravity)).withGravity(false);
    }

    GlassStyle center() {
        return withOptics(optics.center()).withGravity(gravity || optics.pose()==Optics.RESTORE_MOTION);
    }

    boolean gravityActive() { return gravity && ((gradient != 0 && strength > 0) || (optics.placed() && shine > 0)); }

    private static int clamp(int value, int low, int high) {
        return Math.min(high, Math.max(low, value));
    }

    /**
     * Preserve the original white highlight. Photo gradients use saved RGB
     * pigments and their perceptual midpoint. Legacy pairs keep their HSV arc.
     */
    int[] customStops() {
        if (photo!=null) return photo.stops();
        int arc = ((hue2 - hue1 + 540) % 360) - 180;
        int middle = (hue1 + arc / 2 + 360) % 360;
        return new int[] {0xffffffff, hsv(hue1, 0.30f, 0.97f), hsv(middle, 0.34f, 0.98f), hsv(hue2, 0.48f, 1f)};
    }

    static int hsv(int hue, float s, float v) {
        float h = hue / 60f, c = v * s, x = c * (1f - Math.abs(h % 2f - 1f)), m = v - c;
        float r, g, b;
        switch ((int) h) {
            case 0: r = c; g = x; b = 0; break;
            case 1: r = x; g = c; b = 0; break;
            case 2: r = 0; g = c; b = x; break;
            case 3: r = 0; g = x; b = c; break;
            case 4: r = x; g = 0; b = c; break;
            default: r = c; g = 0; b = x;
        }
        return 0xff000000 | Math.round((r + m) * 255f) << 16 | Math.round((g + m) * 255f) << 8
                | Math.round((b + m) * 255f);
    }

    float transmission() {
        // A pinned dark board can sit on a pure white page. Leave room for
        // white legends even there, without probing the editor in manual mode.
        // At the maximum this lets 0.435 * 80 / 110 of the backdrop through.
        return transparency / (mode == DARK ? 110f : 44f);
    }

    @Override public boolean equals(Object other) {
        return other instanceof GlassStyle s && matches(s,true);
    }

    boolean sameAppearance(GlassStyle other) { return matches(other,false); }

    private boolean matches(GlassStyle s, boolean includeDraft) {
        return mode == s.mode && transparency == s.transparency && blur == s.blur
                && roundness == s.roundness && shine == s.shine && accent == s.accent
                && gradient == s.gradient && strength == s.strength
                && ((!includeDraft && gradient != CUSTOM) || (hue1 == s.hue1 && hue2 == s.hue2))
                && gravity == s.gravity && optics.equals(s.optics) && Objects.equals(ramp,s.ramp)
                && Objects.equals(photo,s.photo);
    }

    @Override public int hashCode() {
        return Objects.hash(mode, transparency, blur, roundness, shine, accent, gradient, strength, hue1, hue2,
                gravity,optics,ramp,photo);
    }
}
