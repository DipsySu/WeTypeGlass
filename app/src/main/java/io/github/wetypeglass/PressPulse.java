package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.view.animation.LinearInterpolator;

/** A single finite animation for both the active key and its predecessor. */
final class PressPulse {
    final PressMotion motion = new PressMotion();
    private final Runnable draw;
    private final ValueAnimator animator = ValueAnimator.ofFloat(0f,1f);

    PressPulse(Runnable draw) {
        this.draw = draw;
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            motion.advance(Math.round(a.getAnimatedFraction()*motion.duration()));
            draw.run();
        });
    }

    void down(float x, float y) {
        if (!ValueAnimator.areAnimatorsEnabled()) { cancel(); return; }
        if (motion.down(x,y)) animate();
    }

    void up() {
        if (!ValueAnimator.areAnimatorsEnabled()) { cancel(); return; }
        if (motion.up()) animate();
    }

    private void animate() {
        animator.cancel();
        animator.setDuration(motion.duration());
        animator.start();
    }

    void cancel() {
        animator.cancel();
        boolean visible = motion.active();
        motion.clear();
        if (visible) draw.run();
    }
}
