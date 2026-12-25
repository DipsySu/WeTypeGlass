package io.github.wetypeglass;

/**
 * What the keyboard last drew, for the settings page. Four bounded numbers
 * travel from WeType to the module. Nothing about the editor or the text.
 */
final class GlassStatus {
    static final int SOLID = 0, CLEAR = 1, BLURRED = 2;
    /** A keyboard came up and was left as the host drew it: floating, full screen or too short. */
    static final int SKIPPED = 3;
    /** A keyboard came up and the glass could not be drawn on it at all. */
    static final int FAILED = 4;
    /** The sheet heights, in the 1272-wide design space, on which caps are drawn. Mirrors portrait() in GlassMaterial. */
    static final float MIN_TALL = 960f, MAX_TALL = 1060f;
    static final String SELECTION = "status";
    /**
     * A keyboard that had glass can pass through an odd size while the host
     * puts it away. Only one that stayed without glass for this many
     * milliseconds is reported as skipped.
     */
    static final long SETTLED = 1000;
    private static final int MAX_SIDE = 16384;
    final int width, sheet, backdrop, module;

    GlassStatus(int width, int sheet, int backdrop, int module) {
        this.width = clamp(width, 1, MAX_SIDE);
        this.sheet = clamp(sheet, 1, MAX_SIDE);
        this.backdrop = backdrop >= SOLID && backdrop <= FAILED ? backdrop : SOLID;
        this.module = Math.max(0, module);
    }

    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(high, value));
    }

    /**
     * What a session still has to say when its keyboard goes away: FAILED,
     * SKIPPED, or -1 when the glass it last drew has already reported itself.
     *
     * @param without milliseconds since the keyboard was last left as the host drew it
     */
    static int atEnd(boolean failed, boolean declined, boolean drew, long without) {
        if (failed) return FAILED;
        return declined && (!drew || without >= SETTLED) ? SKIPPED : -1;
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
