package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.Display;
import android.view.View;
import android.view.ViewTreeObserver;

import java.util.function.Supplier;

/** Draw-only overlay. No window, input listener, touch target or always-running animation. */
final class CatOverlay extends Drawable implements ViewTreeObserver.OnPreDrawListener {
    private final KeyCat art = new KeyCat();
    private final CatMotion motion = new CatMotion();
    private final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
    private final ValueAnimator posture = ValueAnimator.ofFloat(0f, 1f);
    private final Runnable hop = this::jump;
    private final int[] position = new int[2];
    private View owner;
    private ViewTreeObserver tree;
    private Supplier<CatMotion.Posture> page;
    private boolean shown, light, tucked;
    private float extra, tuck, fromTuck;

    CatOverlay() {
        animator.setInterpolator(null);
        animator.addUpdateListener(a -> {
            motion.advance(Math.round(a.getAnimatedFraction() * a.getDuration()));
            invalidateSelf();
        });
        posture.addUpdateListener(a -> {
            tuck = fromTuck + ((tucked ? 1f : 0f)-fromTuck)*a.getAnimatedFraction();
            invalidateSelf();
        });
    }

    void start(View frame, int inset, float extra, boolean light, Supplier<CatMotion.Posture> page) {
        // The IME root sits outside the shader. Studio has its own local preview.
        View host = page == null ? frame : frame.getRootView();
        if (owner != host) stop();
        try {
            int x = 0, y = inset;
            if (host != frame) {
                frame.getLocationInWindow(position);
                x += position[0];
                y += position[1];
                host.getLocationInWindow(position);
                x -= position[0];
                y -= position[1];
            }
            this.extra = extra;
            this.light = light;
            this.page = page;
            setBounds(x, y, x + frame.getWidth(), y + frame.getHeight() - inset);
            float height = getBounds().height()*1272f / Math.max(1,frame.getWidth());
            motion.setRows(CatMotion.visibleRows(height,extra));
            if (owner == null) {
                owner = host;
                owner.getOverlay().add(this);
                tree = owner.getViewTreeObserver();
                tree.addOnPreDrawListener(this);
            }
            onPreDraw();
            invalidateSelf();
        } catch (RuntimeException unsupported) {
            stop();
        }
    }

    @Override public boolean onPreDraw() {
        try {
            CatMotion.Posture state = !ready() ? CatMotion.Posture.HIDDEN
                    : page == null ? CatMotion.Posture.PERCHED : page.get();
            boolean visible = state != CatMotion.Posture.HIDDEN;
            if (visible != shown) {
                shown = visible;
                tucked = state == CatMotion.Posture.TUCKED;
                cancel();
            } else if (tucked != (state == CatMotion.Posture.TUCKED)) {
                posture.cancel();
                fromTuck = tuck;
                tucked = state == CatMotion.Posture.TUCKED;
                posture.setDuration(tucked ? 90 : 180);
                posture.start();
            }
        } catch (RuntimeException unsupported) {
            stop();
        }
        return true;
    }

    private boolean ready() {
        if (owner == null || !owner.isShown() || owner.getWindowVisibility() != View.VISIBLE
                || !ValueAnimator.areAnimatorsEnabled()) return false;
        Display display = owner.getDisplay();
        if (display == null || display.getState() != Display.STATE_ON) return false;
        return page != null || owner.hasWindowFocus();
    }

    void down(float x, float y) {
        // A new editor can reuse the visible IME between two traversals.
        onPreDraw();
        if (!shown || !motion.down(x, y, extra)) return;
        play(motion.tapDuration());
    }

    void up() { motion.up(); }

    private void jump() {
        onPreDraw();
        if (!shown) return;
        if (animator.isRunning() || !motion.jump()) {
            owner.postDelayed(hop, motion.idleDelay());
            return;
        }
        play(motion.route.duration());
    }

    private void play(int duration) {
        owner.removeCallbacks(hop);
        animator.cancel();
        animator.setDuration(duration);
        animator.start();
        owner.postDelayed(hop, motion.idleDelay() + duration);
    }

    void cancel() {
        if (owner != null) owner.removeCallbacks(hop);
        animator.cancel();
        posture.cancel();
        tuck = tucked ? 1f : 0f;
        motion.clear();
        if (owner != null) {
            if (shown) owner.postDelayed(hop, motion.idleDelay());
            invalidateSelf();
        }
    }

    void stop() {
        shown = false;
        cancel();
        if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
        if (owner != null) owner.getOverlay().remove(this);
        tree = null;
        owner = null;
        page = null;
    }

    @Override public void draw(Canvas canvas) {
        if (!shown) return;
        Rect bounds = getBounds();
        float scale = bounds.width() / 1272f;
        int save = canvas.save();
        canvas.clipRect(bounds);
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(scale, scale);
        art.draw(canvas, motion, light, tuck, extra);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
