package io.github.wetypeglass;

/**
 * What the keyboard last drew, for the settings page. Four bounded numbers
 * travel from WeType to the module. Nothing about the editor or the text.
 */
final class GlassStatus {
    static final int SOLID = 0, CLEAR = 1, BLURRED = 2;
    /** The sheet heights, in the 1272-wide design space, on which caps are drawn. Mirrors portrait() in GlassMaterial. */
    static final float MIN_TALL = 960f, MAX_TALL = 1060f;
    static final String SELECTION = "status";
    private static final int MAX_SIDE = 16384;
    final int width, sheet, backdrop, module;

    GlassStatus(int width, int sheet, int backdrop, int module) {
        this.width = clamp(width, 1, MAX_SIDE);
        this.sheet = clamp(sheet, 1, MAX_SIDE);
        this.backdrop = backdrop == BLURRED || backdrop == CLEAR ? backdrop : SOLID;
        this.module = Math.max(0, module);
    }

    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(high, value));
    }

    /** The sheet height in design units. */
    float tall() { return sheet * 1272f / width; }

    /** False when the keys fall back to the host's silhouettes. The paint probes can still reject a skin. */
    boolean fits() {
        float tall = tall();
        return tall >= MIN_TALL && tall <= MAX_TALL;
    }

    String[] encode() {
        return new String[] {
                Integer.toString(width), Integer.toString(sheet),
                Integer.toString(backdrop), Integer.toString(module)
        };
    }

    /** Null unless the caller sent exactly four plain numbers. */
    static GlassStatus decode(String[] args) {
        if (args == null || args.length != 4) return null;
        int[] v = new int[4];
        for (int i = 0; i < 4; i++) {
            String s = args[i];
            if (s == null || s.isEmpty() || s.length() > 9) return null;
            for (int j = 0; j < s.length(); j++) if (s.charAt(j) < '0' || s.charAt(j) > '9') return null;
            v[i] = Integer.parseInt(s);
        }
        if (v[0] == 0 || v[1] == 0) return null;
        return new GlassStatus(v[0], v[1], v[2], v[3]);
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof GlassStatus)) return false;
        GlassStatus s = (GlassStatus) o;
        return width == s.width && sheet == s.sheet && backdrop == s.backdrop && module == s.module;
    }

    @Override public int hashCode() {
        return ((width * 31 + sheet) * 31 + backdrop) * 31 + module;
    }
}
