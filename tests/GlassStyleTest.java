package io.github.wetypeglass;

/** No Android process or editor needed. */
public final class GlassStyleTest {
    public static void main(String[] args) {
        GlassStyle defaults = GlassStyle.DEFAULT;
        GlassStyle restored = new GlassStyle(0,44,23,8,50,0x07c160);
        if (!defaults.equals(restored) || defaults.hashCode() != restored.hashCode()
                || defaults.transmission() != 1f || defaults.gradient != 0
                || defaults.strength != GlassStyle.DEFAULT_GRADIENT_STRENGTH)
            throw new AssertionError("defaults");
        GlassStyle clamp = new GlassStyle(19,96,-9,40,-7,0,-1,101);
        if (!clamp.equals(new GlassStyle(GlassStyle.AUTO,80,0,14,0,0xff000000,0,100)))
            throw new AssertionError("out-of-range preferences");
        GlassStyle invalid = new GlassStyle(0,44,23,8,50,0x07c160,GlassStyle.MAX_GRADIENT+1,-1);
        if (invalid.gradient != 0 || invalid.strength != 0)
            throw new AssertionError("unknown preset or negative strength");
        if (GlassStyle.CUSTOM != 8 || GlassStyle.WALLPAPER != 19 || GlassStyle.MAX_GRADIENT != 19)
            throw new AssertionError("stable custom id and extended palette range");
        GlassStyle last = new GlassStyle(0,44,23,8,50,0x07c160,GlassStyle.MAX_GRADIENT,0);
        if (last.gradient != GlassStyle.MAX_GRADIENT || last.strength != 0)
            throw new AssertionError("last gradient");
        GlassStyle changedGradient = new GlassStyle(0,44,23,8,50,0x07c160,1,75);
        GlassStyle changedStrength = new GlassStyle(0,44,23,8,50,0x07c160,0,74);
        if (defaults.equals(changedGradient) || defaults.equals(changedStrength))
            throw new AssertionError("gradient equality");
        GlassStyle moving = changedGradient.withGravity(true);
        if (!moving.gravity || !moving.gravityActive() || moving.equals(changedGradient)
                || last.withGravity(true).gravityActive() || changedGradient.gravityActive()
                || !changedStrength.withGravity(true).gravity || changedStrength.withGravity(true).gravityActive())
            throw new AssertionError("gravity choice and active gradient guard");
        for (int mode : new int[] {GlassStyle.AUTO, GlassStyle.LIGHT, GlassStyle.DARK}) {
            float previous = -1;
            for (int i=0; i<=80; i++) {
                GlassStyle style = new GlassStyle(mode,i,23,8,50,defaults.accent);
                float t = style.transmission();
                if (t <= previous || i == 0 && t != 0) throw new AssertionError("transmission");
                if (mode == GlassStyle.DARK && t*0.435f > 0.32f)
                    throw new AssertionError("pinned dark on white");
                previous = t;
            }
        }
        // The user's own gradient: two hues, kept in range, mixed into four pale stops.
        // Each row is hue1, hue2 and their stops: a third of the wheel, the defaults,
        // across red, and an odd arc backwards whose half rounds towards zero.
        // material_test.py reads these rows to check its own port of the mixing.
        int[][] mixes = {
                {0, 120, 0xffffffff, 0xfff7adad, 0xfffafaa5, 0xff85ff85},
                {200, 320, 0xffffffff, 0xffaddff7, 0xffc1a5fa, 0xffff85d6},
                {350, 30, 0xffffffff, 0xfff7adba, 0xfffab3a5, 0xffffc285},
                {50, 275, 0xffffffff, 0xfff7ebad, 0xfffaa5bd, 0xffcc85ff}
        };
        for (int[] mix : mixes) {
            int[] stops = new GlassStyle(0,44,23,8,50,0,GlassStyle.CUSTOM,75,mix[0],mix[1]).customStops();
            if (stops.length != 4 || stops[0] != mix[2] || stops[1] != mix[3]
                    || stops[2] != mix[4] || stops[3] != mix[5])
                throw new AssertionError("custom stops for " + mix[0] + " and " + mix[1] + ": "
                        + Integer.toHexString(stops[1]) + " " + Integer.toHexString(stops[2]) + " "
                        + Integer.toHexString(stops[3]));
        }
        GlassStyle own = new GlassStyle(0,44,23,8,50,0x07c160,GlassStyle.CUSTOM,75,0,120);
        // The middle stop takes the shorter way round the wheel: 350 to 30 passes red, not cyan.
        int[] wrap = new GlassStyle(0,44,23,8,50,0,GlassStyle.CUSTOM,75,350,30).customStops();
        if ((wrap[2] >> 16 & 255) < 240 || (wrap[2] & 255) > (wrap[2] >> 16 & 255))
            throw new AssertionError("custom middle hue");
        GlassStyle wild = new GlassStyle(0,44,23,8,50,0,GlassStyle.CUSTOM,75,-40,900);
        if (wild.hue1 != 0 || wild.hue2 != 359 || defaults.hue1 != GlassStyle.DEFAULT_HUE1
                || own.equals(new GlassStyle(0,44,23,8,50,0x07c160,GlassStyle.CUSTOM,75,1,120)))
            throw new AssertionError("custom hue bounds or equality");
        for (int h = 0; h < 360; h++)
            for (int c : new GlassStyle(0,44,23,8,50,0,GlassStyle.CUSTOM,75,h,(h*7)%360).customStops())
                if (c >>> 24 != 255) throw new AssertionError("custom stop alpha");
        // ID 8 remains the user's own two-hue recipe. New named presets begin
        // at 9, so an existing local preference or .wtg file cannot change it.
        for (int preset = 9; preset <= 19; preset++) {
            GlassStyle value = new GlassStyle(0,44,23,8,50,0x07c160,preset,75,17,301);
            if (value.gradient != preset || value.hue1 != 17 || value.hue2 != 301)
                throw new AssertionError("named gradient " + preset);
        }
        GlassStyle overflow = new GlassStyle(0,44,23,8,50,0x07c160,20,75);
        if (overflow.gradient != 0) throw new AssertionError("gradient 20 falls back to original");
        System.out.println("Passed: settings defaults, gradient bounds, equality and manual dark transmission");
    }
}
