package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.View;

/** Drives the same short icon animation in the studio and on the real keyboard. */
final class BackspacePulse implements Runnable {
    final BackspaceMotion motion = new BackspaceMotion();
    private final View view;
    private final Runnable draw;
    private boolean pending;

    BackspacePulse(View view, Runnable draw) {
        this.view = view;
        this.draw = draw;
    }

    void pressed(boolean down) {
        if (!ValueAnimator.areAnimatorsEnabled()) { cancel(); return; }
        if (motion.pressed(down,SystemClock.uptimeMillis())) wake();
    }

    void selected(boolean up) {
        if (!ValueAnimator.areAnimatorsEnabled()) { cancel(); return; }
        if (motion.selected(up,SystemClock.uptimeMillis())) wake();
    }

    private void wake() {
        if (pending) view.removeCallbacks(this);
        pending = true;
        view.postOnAnimation(this);
    }

    @Override public void run() {
        pending = false;
        if (!view.isShown() || view.getWindowVisibility() != View.VISIBLE
                || !ValueAnimator.areAnimatorsEnabled()) { cancel(); return; }
        boolean visible = motion.visible();
        int delay = motion.advance(SystemClock.uptimeMillis());
        if (delay >= 0) {
            // Do not shade a full sheet at the display's peak refresh rate.
            pending = true;
            view.postOnAnimationDelayed(this,Math.max(21,delay));
        }
        if (visible || motion.visible()) draw.run();
    }

    void cancel() {
        if (pending) view.removeCallbacks(this);
        pending = false;
        boolean visible = motion.visible();
        motion.clear();
        if (visible) draw.run();
    }
}
