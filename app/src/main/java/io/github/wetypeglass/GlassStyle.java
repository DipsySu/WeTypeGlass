package io.github.wetypeglass;

import java.util.Objects;

/** All values are presentation choices. No app/editor state is persisted. */
final class GlassStyle {
    static final int AUTO = 0, LIGHT = 1, DARK = 2;
    static final int MAX_GRADIENT = 7;
    static final int DEFAULT_GRADIENT_STRENGTH = 75;
    static final GlassStyle DEFAULT = new GlassStyle(AUTO, 44, 23, 8, 50, 0xff07c160,
            0, DEFAULT_GRADIENT_STRENGTH);
    final int mode, transparency, blur, roundness, shine, accent, gradient, strength;

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent) {
        this(mode,transparency,blur,roundness,shine,accent,0,DEFAULT_GRADIENT_STRENGTH);
    }

    GlassStyle(int mode, int transparency, int blur, int roundness, int shine, int accent,
               int gradient, int strength) {
        this.mode = mode == LIGHT || mode == DARK ? mode : AUTO;
        this.transparency = clamp(transparency, 0, 80);
        this.blur = clamp(blur, 0, 34);
        this.roundness = clamp(roundness, 3, 14);
        this.shine = clamp(shine, 0, 100);
        this.accent = accent | 0xff000000;
        this.gradient = gradient >= 0 && gradient <= MAX_GRADIENT ? gradient : 0;
        this.strength = clamp(strength, 0, 100);
    }

    private static int clamp(int value, int low, int high) {
        return Math.min(high, Math.max(low, value));
    }

    float transmission() {
        // A pinned dark board can sit on a pure white page. Leave room for
        // white legends even there, without probing the editor in manual mode.
        // At the maximum this lets 0.435 * 80 / 110 of the backdrop through.
        return transparency / (mode == DARK ? 110f : 44f);
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof GlassStyle s)) return false;
        return mode == s.mode && transparency == s.transparency && blur == s.blur
                && roundness == s.roundness && shine == s.shine && accent == s.accent
                && gradient == s.gradient && strength == s.strength;
    }

    @Override public int hashCode() {
        return Objects.hash(mode, transparency, blur, roundness, shine, accent, gradient, strength);
    }
}
