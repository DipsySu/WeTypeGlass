package io.github.wetypeglass;

public final class PanelMotionTest {
    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    private static int tick(PanelMotion motion, float progress) {
        float keys = 1f-progress;
        return motion.sample(progress,keys,keys,-73f*keys,740);
    }

    public static void main(String[] args) {
        PanelMotion m = new PanelMotion();
        check(tick(m,0) == 1, "show the grid on the first measured frame");
        float y = m.offset();
        check(y > -25f && y < -24f && m.originalY() == -73f, "first grid position and restore point");
        check(m.sample(1,0,0,y,740) == 0 && m.originalGrid() == 0 && m.direction() == 1,
                "repeat traversal must not restart feedback");
        check(tick(m,0) == 1 && m.offset() == y, "host repeated the opening start");
        for (float p : new float[]{.00545714f,.01234286f,.02272857f,.159657f,.662886f,.99998f}) {
            check(tick(m,p) == 1, "opening");
            check(m.offset() > y && m.offset() < 0, "first row clear and moving down");
            y = m.offset();
            check(m.owns(1,0,0,y) && m.sample(1,0,0,y,740) == 0, "repeat traversal");
            check(m.originalGrid() == p && m.originalY() == -73f*(1-p), "interrupt snapshot");
        }
        check(!m.owns(1,0,0,0) && tick(m,1) == 0, "host owns settled grid");
        check(tick(m,1) == 0, "a repeated endpoint must not start another transition");
        m.reset();
        check(tick(m,1) == -1, "show the keyboard on the first measured frame");
        check(m.owns(0,1,1,0) && m.originalGrid() == 1 && m.originalY() == 0, "closing restore point");
        check(tick(m,1) == -1, "host repeated the closing start");
        for (float p : new float[]{.9988f,.91f,.1f,.0001f}) {
            check(tick(m,p) == -1, "closing");
            check(m.sample(0,1,1,m.offset(),740) == 0, "repeat closing frame");
        }
        check(tick(m,0) == 0, "host owns settled keyboard");
        check(tick(m,0) == 0, "keyboard endpoint stays settled");
        check(tick(m,.4f) == 1 && tick(m,.2f) == -1 && tick(m,.3f) == 1, "reverse in flight");
        check(tick(m,1) == 0 && tick(m,.998f) == -1, "reverse after skipped tail");
        m.reset();
        check(!m.owns(0,1,1,m.offset()) && tick(m,.4f) == 0, "no stale direction after detach");
        check(tick(m,.5f) == 1, "mid-animation attach waits for a direction");
        m.reset();
        check(tick(m,0) == 1 && tick(m,1) == 0, "single-frame opening");
        m.reset();
        check(tick(m,1) == -1 && tick(m,0) == 0, "single-frame closing");
        m.reset();
        check(m.sample(.5f,.4f,.5f,-36f,740) == 0, "other scrim");
        check(tick(m,1) == 0 && m.direction() == 0, "invalid transition ending is not a new close");
        check(m.sample(.5f,.4f,.4f,-36f,740) == 0, "unrelated alpha");
        check(m.sample(.5f,.5f,.5f,0,740) == 0, "other fade");
        check(m.sample(.5f,.5f,.5f,-36f,0) == 0, "unmeasured page");
        check(m.sample(Float.NaN,1f,1f,0,740) == 0, "invalid progress");
        System.out.println("Passed: panel opening, closing, repeat draws, interruption, rapid reversal and fallback");
    }
}
