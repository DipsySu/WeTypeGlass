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
                null, {}, {"1272", "1008", "2"}, {"1272", "1008", "2", "9", "1", "0"},
                {"1272", "1008", "2", "-9"}, {"1272", "", "2", "9"}, {"1272", "1e3", "2", "9"},
                {"0", "1008", "2", "9"}, {"1272", "0", "2", "9"}, {"1272", "1008", "2", "1234567890"},
                {"1272", null, "2", "9"}, {"1272", " 1008", "2", "9"}
        };
        for (String[] bad : refused)
            if (GlassStatus.decode(bad) != null) throw new AssertionError("accepted a malformed report");
        GlassStatus probed = new GlassStatus(1080, 720, GlassStatus.BLURRED, 9,
                GlassStatus.PROBE_KEY_MAP | GlassStatus.PROBE_PRESS_HOOK | GlassStatus.PROBE_TOOLBAR);
        if (!probed.fits() || !probed.hasProbe(GlassStatus.PROBE_KEY_MAP)
                || probed.hasProbe(GlassStatus.PROBE_DELETE_KEY)) {
            throw new AssertionError("probe bitmask");
        }
        GlassStatus probedBack = GlassStatus.decode(probed.encode());
        if (!probed.equals(probedBack) || probed.hashCode() != probedBack.hashCode()) {
            throw new AssertionError("probed round trip");
        }
        GlassStatus wild = GlassStatus.decode(new String[] {"999999999", "999999999", "7", "9"});
        if (wild == null || wild.width != 16384 || wild.sheet != 16384 || wild.backdrop != GlassStatus.SOLID)
            throw new AssertionError("out-of-range report");
        // A keyboard that was left alone is a report of its own, and survives the trip.
        GlassStatus floating = new GlassStatus(900, 760, GlassStatus.SKIPPED, 9);
        GlassStatus landed = GlassStatus.decode(floating.encode());
        if (landed == null || landed.backdrop != GlassStatus.SKIPPED || !floating.equals(landed)
                || floating.equals(new GlassStatus(900, 760, GlassStatus.SOLID, 9)))
            throw new AssertionError("skipped keyboard");
        // So is one on which the glass failed. The two are told apart.
        GlassStatus broken = GlassStatus.decode(new GlassStatus(1272, 1008, GlassStatus.FAILED, 9).encode());
        if (broken == null || broken.backdrop != GlassStatus.FAILED || broken.equals(
                new GlassStatus(1272, 1008, GlassStatus.SKIPPED, 9))) throw new AssertionError("failed keyboard");
        if (new GlassStatus(1272, 1008, GlassStatus.FAILED + 1, 9).backdrop != GlassStatus.SOLID
                || new GlassStatus(1272, 1008, -1, 9).backdrop != GlassStatus.SOLID)
            throw new AssertionError("unknown backdrop");
        // What a session says when its keyboard goes away. Glass that was drawn
        // has reported itself. A keyboard that never had any is told at once.
        // One that lost its glass is told only once it stayed that way.
        if (GlassStatus.atEnd(false, false, true, 0) != -1 || GlassStatus.atEnd(false, false, false, 0) != -1)
            throw new AssertionError("nothing left to say");
        if (GlassStatus.atEnd(false, true, false, 0) != GlassStatus.SKIPPED)
            throw new AssertionError("never had glass");
        if (GlassStatus.atEnd(false, true, true, GlassStatus.SETTLED - 1) != -1
                || GlassStatus.atEnd(false, true, true, GlassStatus.SETTLED) != GlassStatus.SKIPPED)
            throw new AssertionError("lost its glass");
        if (GlassStatus.atEnd(true, true, true, 0) != GlassStatus.FAILED
                || GlassStatus.atEnd(true, false, false, 0) != GlassStatus.FAILED)
            throw new AssertionError("failed last");
        // The visible area starts below the frame, so the sheet is not positive:
        // clamped to one, and still a report the module accepts.
        GlassStatus buried = GlassStatus.decode(new GlassStatus(1272, -5, GlassStatus.SKIPPED, 9).encode());
        if (buried == null || buried.width != 1272 || buried.sheet != 1) throw new AssertionError("buried keyboard");
        if (home.equals(new GlassStatus(1272, 1008, GlassStatus.CLEAR, 9))
                || home.equals(new GlassStatus(1272, 1008, GlassStatus.BLURRED, 8)))
            throw new AssertionError("equality");
        System.out.println("Passed: sheet range, report round trip, skipped and failed keyboards, what a session says at its end, malformed and out-of-range reports");
    }
}
