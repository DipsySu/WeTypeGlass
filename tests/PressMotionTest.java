package io.github.wetypeglass;

public final class PressMotionTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        PressMotion m = new PressMotion();
        check(!m.active() && !m.up(), "no initial pulse");
        check(m.down(256,651) && m.depth > .6f && !m.down(256,651), "same bubble laid out twice");
        m.advance(m.duration());
        check(m.depth == 1 && m.glow == 0 && m.up() && !m.up(), "single release");
        m.advance(65);
        check(m.depth > .6f && m.depth < 1, "visible spring on release");
        check(m.down(383,651) && m.glowX == 256 && m.glowY == 651 && m.glow > 0, "handoff");
        float light = m.glow;
        m.advance(38);
        check(m.depth > .62f && m.glow > 0 && m.glow < light, "simultaneous fall and rise");
        light = m.glow;
        check(m.up(), "tap up during handoff");
        m.advance(0);
        check(m.glow == light, "release must not restart fading light");
        m.advance(40);
        check(m.glow < light && m.glow > 0, "continued fade");
        check(m.down(511,651) && m.glowX == 383 && m.x == 511, "no third light");
        m.advance(88);
        check(m.depth == 1 && m.glow > 0, "glow survives initial sink");
        m.advance(m.duration());
        check(m.glow == 0 && m.glowX == 0 && m.glowY == 0, "fade clears position");
        m.up();
        m.advance(36);
        float depth = m.depth;
        check(m.down(511,651) && m.glow == 0 && m.depth == depth, "repeat does not flash");
        m.up();
        m.advance(190);
        check(m.depth < 0 && m.depth >= -.16f, "original rebound");
        m.advance(m.duration());
        check(!m.active() && m.x == 0 && m.y == 0, "settled");
        m.down(69,280);
        m.down(195,280);
        m.clear();
        check(!m.active() && !m.up() && m.x == 0 && m.glowX == 0, "cancel both");
        System.out.println("Passed: press continuity, bounded afterglow, release, same-key repeat and cancellation");
    }
}
