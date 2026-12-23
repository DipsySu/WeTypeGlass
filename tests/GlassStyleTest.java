package io.github.wetypeglass;

/** No Android process or editor needed. */
public final class GlassStyleTest {
    public static void main(String[] args) {
        GlassStyle defaults = GlassStyle.DEFAULT;
        GlassStyle restored = new GlassStyle(0,44,23,8,50,0x07c160);
        if (!defaults.equals(restored) || defaults.hashCode() != restored.hashCode()
                || defaults.transmission() != 1f) throw new AssertionError("defaults");
        GlassStyle clamp = new GlassStyle(19,96,-9,40,-7,0);
        if (!clamp.equals(new GlassStyle(GlassStyle.AUTO,80,0,14,0,0xff000000)))
            throw new AssertionError("out-of-range preferences");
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
        System.out.println("Passed: settings defaults, bounds and manual dark transmission");
    }
}
