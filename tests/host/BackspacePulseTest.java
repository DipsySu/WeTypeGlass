package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.View;

/** The host keeps drawing for other reasons. Check the icon's own callbacks. */
public final class BackspacePulseTest {
    private static final class Host extends View {
        int window = VISIBLE, draws;
        long delay;

        @Override public int getWindowVisibility() { return window; }
        @Override public void postOnAnimation(Runnable r) {
            assert pending == null : "duplicate active frame";
            delay = 0;
            super.postOnAnimation(r);
        }
        @Override public void postOnAnimationDelayed(Runnable r, long ms) {
            assert pending == null && ms >= 21 : "unbounded frame rate";
            delay = ms;
            super.postOnAnimationDelayed(r,ms);
        }
        void advance(int ms) {
            assert pending != null && ms >= delay;
            SystemClock.now += ms;
            Runnable callback = pending;
            pending = null;
            callback.run();
        }
    }

    private final Host host = new Host();
    private final BackspacePulse icon = new BackspacePulse(host,() -> host.draws++);

    private void idle() {
        assert host.pending == null && !icon.motion.visible();
        int settled = host.draws;
        icon.cancel();
        assert host.pending == null && settled == host.draws;
    }

    private void hold() {
        icon.pressed(true);
        host.advance(100);
        assert icon.motion.visible();
        host.advance(130);
        assert !icon.motion.visible() && host.delay == BackspaceMotion.HOLD-230;
        host.advance(250);
        assert host.pending != null && icon.motion.visible();
    }

    private void check() {
        hold();
        icon.pressed(false);
        host.advance(35);
        host.advance(80);
        idle();
        hold();
        icon.cancel();
        idle();
        hold();
        host.window = View.GONE;
        host.advance(30);
        idle();
        host.window = View.VISIBLE;
        hold();
        host.attached = false;
        host.advance(30);
        idle();
        host.attached = true;
        hold();
        icon.selected(true);
        host.advance(300);
        assert host.pending == null && icon.motion.turn == 1f;
        icon.pressed(false);
        host.advance(130);
        idle();
        hold();
        ValueAnimator.enabled = false;
        host.advance(30);
        idle();
        int previous = host.draws;
        icon.pressed(true);
        icon.selected(true);
        icon.pressed(false);
        assert host.draws == previous;
        idle();
    }

    public static void main(String[] args) {
        try { new BackspacePulseTest().check(); }
        finally { ValueAnimator.enabled = true; }
    }
}
