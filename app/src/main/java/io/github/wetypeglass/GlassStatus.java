package io.github.wetypeglass;

/** 键盘最近一次绘制的尺寸、模糊方式、模块版本与动态探测命中快照。 */
final class GlassStatus {
    static final int SOLID = 0, CLEAR = 1, BLURRED = 2;
    /** 键盘弹出但未套用玻璃（全屏或过矮布局保持原样）。 */
    static final int SKIPPED = 3;
    /** 键盘弹出但玻璃渲染初始化失败。 */
    static final int FAILED = 4;
    static final float MIN_TALL = 960f, MAX_TALL = 1060f;
    static final String SELECTION = "status";
    static final long SETTLED = 1000;
    /** 运行时动态探测命中位掩码。 */
    static final int PROBE_KEY_MAP = 1 << 0;
    static final int PROBE_PRESS_HOOK = 1 << 1;
    static final int PROBE_DELETE_KEY = 1 << 2;
    static final int PROBE_TOOLBAR = 1 << 3;
    static final int PROBE_BUBBLE = 1 << 4;
    static final int PROBE_ADAPTIVE_SKIN = 1 << 5;
    private static final int MAX_SIDE = 16384;
    private static final int MAX_PROBES = 0x3F;

    final int width, sheet, backdrop, module, probes;

    GlassStatus(int width, int sheet, int backdrop, int module) {
        this(width, sheet, backdrop, module, 0);
    }

    GlassStatus(int width, int sheet, int backdrop, int module, int probes) {
        this.width = clamp(width, 1, MAX_SIDE);
        this.sheet = clamp(sheet, 1, MAX_SIDE);
        this.backdrop = backdrop >= SOLID && backdrop <= FAILED ? backdrop : SOLID;
        this.module = Math.max(0, module);
        this.probes = probes & MAX_PROBES;
    }

    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(high, value));
    }

    static int atEnd(boolean failed, boolean declined, boolean drew, long without) {
        if (failed) return FAILED;
        return declined && (!drew || without >= SETTLED) ? SKIPPED : -1;
    }

    boolean hasProbe(int bit) {
        return (probes & bit) != 0;
    }

    float tall() {
        return sheet * 1272f / width;
    }

    boolean fits() {
        float tall = tall();
        return tall >= MIN_TALL && tall <= MAX_TALL;
    }

    String[] encode() {
        return new String[] {
                Integer.toString(width), Integer.toString(sheet),
                Integer.toString(backdrop), Integer.toString(module),
                Integer.toString(probes)
        };
    }

    /** 仅接受 4 或 5 个纯非负整数参数。 */
    static GlassStatus decode(String[] args) {
        if (args == null || (args.length != 4 && args.length != 5)) return null;
        int[] v = new int[5];
        for (int i = 0; i < args.length; i++) {
            String s = args[i];
            if (s == null || s.isEmpty() || s.length() > 9) return null;
            for (int j = 0; j < s.length(); j++) {
                if (s.charAt(j) < '0' || s.charAt(j) > '9') return null;
            }
            v[i] = Integer.parseInt(s);
        }
        if (v[0] == 0 || v[1] == 0) return null;
        return new GlassStatus(v[0], v[1], v[2], v[3], args.length == 5 ? v[4] : 0);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof GlassStatus s)) return false;
        return width == s.width && sheet == s.sheet && backdrop == s.backdrop
                && module == s.module && probes == s.probes;
    }

    @Override
    public int hashCode() {
        return (((width * 31 + sheet) * 31 + backdrop) * 31 + module) * 31 + probes;
    }
}
