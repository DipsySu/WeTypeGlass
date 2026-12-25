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
        GlassStyle last = new GlassStyle(0,44,23,8,50,0x07c160,GlassStyle.MAX_GRADIENT,0);
        if (last.gradient != GlassStyle.MAX_GRADIENT || last.strength != 0)
            throw new AssertionError("last gradient");
        GlassStyle changedGradient = new GlassStyle(0,44,23,8,50,0x07c160,1,75);
        GlassStyle changedStrength = new GlassStyle(0,44,23,8,50,0x07c160,0,74);
        if (defaults.equals(changedGradient) || defaults.equals(changedStrength))
            throw new AssertionError("gradient equality");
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
        GlassStyle own = new GlassStyle(0,44,23,8,50,0x07c160,GlassStyle.CUSTOM,75,0,120);
        int[] stops = own.customStops();
        if (stops.length != 4 || stops[0] != 0xffffffff || stops[1] != 0xfff7adad
                || stops[2] != 0xfffafaa5 || stops[3] != 0xff85ff85)
            throw new AssertionError("custom stops " + Integer.toHexString(stops[1]) + " "
                    + Integer.toHexString(stops[2]) + " " + Integer.toHexString(stops[3]));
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
        System.out.println("Passed: settings defaults, gradient bounds, equality and manual dark transmission");
    }
}
