package io.github.wetypeglass;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/** One transient visual deformation. No work while held or at rest. */
final class PressPulse {
    interface Frame { void draw(float x, float y, float depth); }

    private final Frame frame;
    private final ValueAnimator animator = new ValueAnimator();
    private final DecelerateInterpolator sink = new DecelerateInterpolator();
    private final OvershootInterpolator rebound = new OvershootInterpolator(2.1f);
    // The popup conceals the cap until release. Give the first exposed
    // frames time to show the depressed key before it springs back.
    private final TimeInterpolator release = t -> rebound.getInterpolation(t*t);
    private boolean held;
    private float x, y, depth;

    PressPulse(Frame frame) {
        this.frame = frame;
        animator.addUpdateListener(a -> {
            depth = (float)a.getAnimatedValue();
            if (!held && depth == 0f) x = y = 0f;
            frame.draw(x,y,depth);
        });
    }

    void down(float x, float y) {
        if (!ValueAnimator.areAnimatorsEnabled()) { cancel(); return; }
        if (held && this.x == x && this.y == y) return;
        animator.cancel();
        this.x = x;
        this.y = y;
        held = true;
        // Even a tap shorter than one frame gets a visible release.
        depth = 0.62f;
        frame.draw(x,y,depth);
        if (!held) return; // The effect may have failed and cancelled feedback.
        animator.setFloatValues(depth,1f);
        animator.setInterpolator(sink);
        animator.setDuration(82);
        animator.start();
    }

    void up() {
        if (!held) return;
        if (!ValueAnimator.areAnimatorsEnabled()) { cancel(); return; }
        held = false;
        animator.cancel();
        animator.setFloatValues(depth,0f);
        animator.setInterpolator(release);
        animator.setDuration(252);
        animator.start();
    }

    void cancel() {
        animator.cancel();
        held = false;
        x = y = 0f;
        if (depth != 0f) {
            depth = 0f;
            frame.draw(0f,0f,0f);
        }
    }
}
