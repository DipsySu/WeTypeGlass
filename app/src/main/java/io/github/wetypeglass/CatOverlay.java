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

/** Draw-only overlay. No window, input listener, touch target or always-running animation. */
final class CatOverlay extends Drawable implements ViewTreeObserver.OnPreDrawListener {
    /** Only a live keyboard supplies a page. Studio has no host hooks. */
    interface Page {
        CatLayout update(boolean ready);
        boolean tucked();
        void stop();
    }

    private final KeyCat art = new KeyCat();
    private final CatMotion motion = new CatMotion();
    private final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
    private final ValueAnimator posture = ValueAnimator.ofFloat(0f, 1f);
    private final Runnable hop = this::jump;
    private final int[] position = new int[2];
    private View owner;
    private ViewTreeObserver tree;
    private Page page;
    private CatLayout preview = CatLayout.QWERTY;
    private float height;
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

    void setPreviewLayout(CatLayout layout) {
        preview = layout;
        if (owner != null && page == null) onPreDraw();
    }

    void setLight(boolean light) {
        if (this.light == light) return;
        this.light = light;
        invalidateSelf();
    }

    void start(View frame, int inset, float extra, boolean light, Page page) {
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
            height = getBounds().height()*1272f / Math.max(1,frame.getWidth());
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
            boolean visible = ready();
            CatLayout layout = page == null ? preview : page.update(visible);
            visible = visible && layout != null;
            boolean nextTuck = visible && page != null && page.tucked();
            boolean resized = visible && motion.setLayout(layout,layout.visibleRows(height,extra));
            if (visible != shown || resized) {
                shown = visible;
                tucked = nextTuck;
                if (!resized) motion.clear();
                resetAnimations();
            } else if (tucked != nextTuck) {
                posture.cancel();
                fromTuck = tuck;
                tucked = nextTuck;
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
        if (!shown || (page != null && motion.layout == CatLayout.T9) || !motion.down(x, y, extra)) return;
        play(motion.tapDuration());
    }

    void up() { if (page == null || motion.layout != CatLayout.T9) motion.up(); }

    void ninePaint(int index, boolean pressed) {
        if (!shown || page == null || motion.layout != CatLayout.T9) return;
        if (!pressed) {
            motion.up();
            return;
        }
        if (ready() && motion.down(CatLayout.T9.centerX(index/3,index%3),
                CatLayout.T9.centerY(index/3,extra),extra))
            play(motion.tapDuration());
    }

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
        motion.clear();
        resetAnimations();
    }

    private void resetAnimations() {
        if (owner != null) owner.removeCallbacks(hop);
        animator.cancel();
        posture.cancel();
        tuck = tucked ? 1f : 0f;
        if (owner != null) {
            if (shown) owner.postDelayed(hop, motion.idleDelay());
            invalidateSelf();
        }
    }

    void stop() {
        shown = false;
        if (page != null) page.stop();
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
