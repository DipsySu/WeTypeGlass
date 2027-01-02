package io.github.wetypeglass;

/** 运行状态模型（编码、位掩码、越界裁剪与会话结束上报判定）纯 JVM 测试。 */
public final class GlassStatusTest {
    public static void main(String[] args) {
        GlassStatus home = new GlassStatus(1080, 788, GlassStatus.BLURRED, 16);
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
        GlassStatus probed = new GlassStatus(1080, 720, GlassStatus.BLURRED, 16,
                GlassStatus.PROBE_KEY_MAP | GlassStatus.PROBE_PRESS_HOOK | GlassStatus.PROBE_TOOLBAR);
        if (!probed.hasProbe(GlassStatus.PROBE_KEY_MAP)
                || probed.hasProbe(GlassStatus.PROBE_DELETE_KEY)) {
            throw new AssertionError("probe bitmask");
        }
        GlassStatus probedBack = GlassStatus.decode(probed.encode());
        if (!probed.equals(probedBack) || probed.hashCode() != probedBack.hashCode()) {
            throw new AssertionError("probed round trip");
        }
        GlassStatus wild = GlassStatus.decode(new String[] {"999999999", "999999999", "7", "16"});
        if (wild == null || wild.width != 16384 || wild.sheet != 16384 || wild.backdrop != GlassStatus.SOLID)
            throw new AssertionError("out-of-range report");
        GlassStatus skipped = new GlassStatus(900, 760, GlassStatus.SKIPPED, 16);
        GlassStatus landed = GlassStatus.decode(skipped.encode());
        if (landed == null || landed.backdrop != GlassStatus.SKIPPED || !skipped.equals(landed)
                || skipped.equals(new GlassStatus(900, 760, GlassStatus.SOLID, 16)))
            throw new AssertionError("skipped keyboard");
        GlassStatus broken = GlassStatus.decode(new GlassStatus(1272, 1008, GlassStatus.FAILED, 16).encode());
        if (broken == null || broken.backdrop != GlassStatus.FAILED || broken.equals(
                new GlassStatus(1272, 1008, GlassStatus.SKIPPED, 16))) throw new AssertionError("failed keyboard");
        if (new GlassStatus(1272, 1008, GlassStatus.FAILED + 1, 16).backdrop != GlassStatus.SOLID
                || new GlassStatus(1272, 1008, -1, 16).backdrop != GlassStatus.SOLID)
            throw new AssertionError("unknown backdrop");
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
        GlassStatus buried = GlassStatus.decode(new GlassStatus(1272, -5, GlassStatus.SKIPPED, 16).encode());
        if (buried == null || buried.width != 1272 || buried.sheet != 1) throw new AssertionError("buried keyboard");
        if (home.equals(new GlassStatus(1080, 788, GlassStatus.CLEAR, 16))
                || home.equals(new GlassStatus(1080, 788, GlassStatus.BLURRED, 15)))
            throw new AssertionError("equality");
        System.out.println("Passed: GlassStatus probe bitmask, report round trip, skipped/failed keyboards, and bounds");
    }
}
