package io.github.wetypeglass;

/** No Android process needed. */
public final class GlassStatusTest {
    public static void main(String[] args) {
        GlassStatus home = new GlassStatus(1272, 1008, GlassStatus.BLURRED, 9);
        if (!home.fits() || Math.abs(home.tall() - 1008f) > 0.01f) throw new AssertionError("reference sheet");
        // The simulated 1080 and 1440 wide screens, and one far outside.
        if (!new GlassStatus(1080, 868, 0, 9).fits() || !new GlassStatus(1440, 1131, 0, 9).fits())
            throw new AssertionError("other widths");
        if (new GlassStatus(1272, 1200, 0, 9).fits() || new GlassStatus(1272, 700, 0, 9).fits())
            throw new AssertionError("unrelated sheet");

        GlassStatus back = GlassStatus.decode(home.encode());
        if (!home.equals(back) || home.hashCode() != back.hashCode()) throw new AssertionError("round trip");
        String[][] refused = {
                null, {}, {"1272", "1008", "2"}, {"1272", "1008", "2", "9", "1"},
                {"1272", "1008", "2", "-9"}, {"1272", "", "2", "9"}, {"1272", "1e3", "2", "9"},
                {"0", "1008", "2", "9"}, {"1272", "0", "2", "9"}, {"1272", "1008", "2", "1234567890"},
                {"1272", null, "2", "9"}, {"1272", " 1008", "2", "9"}
        };
        for (String[] bad : refused)
            if (GlassStatus.decode(bad) != null) throw new AssertionError("accepted a malformed report");
        GlassStatus wild = GlassStatus.decode(new String[] {"999999999", "999999999", "7", "9"});
        if (wild == null || wild.width != 16384 || wild.sheet != 16384 || wild.backdrop != GlassStatus.SOLID)
            throw new AssertionError("out-of-range report");
        if (home.equals(new GlassStatus(1272, 1008, GlassStatus.CLEAR, 9))
                || home.equals(new GlassStatus(1272, 1008, GlassStatus.BLURRED, 8)))
            throw new AssertionError("equality");
        System.out.println("Passed: sheet range, report round trip, malformed and out-of-range reports");
    }
}
