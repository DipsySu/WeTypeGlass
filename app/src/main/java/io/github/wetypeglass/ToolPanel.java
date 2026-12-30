package io.github.wetypeglass;

import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/** WeType 4.0.2 draws a moving grid, a scrim and the keyboard in that order. */
final class ToolPanel implements ViewTreeObserver.OnPreDrawListener {
    private static final String KEYBOARD = "com.tencent.wetype.plugin.hld.keyboard.";
    private final PanelMotion motion = new PanelMotion();
    private final ToolIcons icons = new ToolIcons();
    private final Runnable onSwitch;
    private View frame, lastGrid, lastScrim, lastKeys;
    private FrameLayout pages;
    private ViewTreeObserver observer;

    ToolPanel(Runnable onSwitch) { this.onSwitch = onSwitch; }

    void start(View frame) {
        if (observer != null || !KeyBubbles.knownHost(frame)) return;
        try {
            // Resolve the host ID once per sheet. Never walk the keyboard on each draw.
            int id = frame.getResources().getIdentifier("rl", "id", "com.tencent.wetype");
            if (id == 0 || !(frame.findViewById(id) instanceof FrameLayout group)) return;
            this.frame = frame;
            pages = group;
            observer = frame.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
        } catch (Throwable e) {
            GlassHook.warn("tool transition unavailable",e);
            stop();
        }
    }

    private boolean matches(FrameLayout grid, FrameLayout keys) {
        if (grid.getChildCount() != 1 || keys.getChildCount() != 1
                || !(KEYBOARD+"S10SettingsKeyboard").equals(grid.getChildAt(0).getClass().getName()))
            return false;
        String name = keys.getChildAt(0).getClass().getName();
        return (KEYBOARD+"selfdraw.S2ChineseQwertyKeyboard").equals(name)
                || (KEYBOARD+"selfdraw.S3EnglishQwertyKeyboard").equals(name);
    }

    @Override public boolean onPreDraw() {
        try {
            if (pages == null) return true;
            if (!pages.isAttachedToWindow()) {
                View root = frame;
                stop();
                if (root.isAttachedToWindow()) start(root);
                return true;
            }
            if (pages.getChildCount() != 3
                    || pages.getChildAt(1).getVisibility() != View.VISIBLE
                    || pages.getChildAt(1).getClass() != View.class
                    || !(pages.getChildAt(0) instanceof FrameLayout grid)
                    || !(pages.getChildAt(2) instanceof FrameLayout keys)
                    || grid.getVisibility() != View.VISIBLE || keys.getVisibility() != View.VISIBLE
                    || !matches(grid,keys)) {
                // The grid is now on its own. Remember its settled icons off
                // the opening and closing input frames, once per transition.
                if (lastGrid != null && lastGrid.isShown() && !lastKeys.isShown()
                        && lastGrid.getAlpha() == 1f) icons.remember(lastGrid);
                clear();
                return true;
            }
            View scrim = pages.getChildAt(1);
            if (grid != lastGrid || keys != lastKeys || scrim != lastScrim) {
                clear();
                // The first traversal can see an inflated but unmeasured
                // settings grid. Keep the outgoing surface until both pages
                // have content to draw, without scheduling another frame.
                if (!ready(grid) || !ready(keys)) return true;
                lastGrid = grid;
                lastScrim = scrim;
                lastKeys = keys;
            }
            // The shader sees the composited pixels. Blending two pages and a
            // scrim before shading turns faded lettering into bright key faces.
            // Project only the validated three-layer transition.
            int previous = motion.direction();
            int direction = motion.sample(grid.getAlpha(),scrim.getAlpha(),keys.getAlpha(),
                    grid.getTranslationY(),pages.getHeight());
            if (previous > 0 && direction >= 0) icons.follow(grid);
            if (direction != 0) {
                boolean opening = direction > 0;
                if (direction != previous) {
                    onSwitch.run();
                    if (opening) icons.opening();
                    else icons.endTransition();
                }
                if (opening) grid.setTranslationY(motion.offset());
                grid.setAlpha(opening ? 1f : 0f);
                scrim.setAlpha(opening ? 0f : 1f);
                keys.setAlpha(opening ? 0f : 1f);
            }
        } catch (Throwable e) {
            GlassHook.warn("tool transition disabled",e);
            stop();
        }
        return true;
    }

    private static boolean ready(FrameLayout page) {
        View child = page.getChildAt(0);
        return page.getWidth() > 0 && page.getHeight() > 0
                && child.getWidth() > 0 && child.getHeight() > 0 && child.getVisibility() == View.VISIBLE;
    }

    // Restore an interrupted frame only if the same host views still carry
    // exactly our output. Never overwrite a finished or replaced animation.
    private void clear() {
        icons.endTransition();
        if (lastGrid == null) return;
        if (lastGrid.isShown() && lastScrim.isShown() && lastKeys.isShown()
                && motion.owns(lastGrid.getAlpha(),lastScrim.getAlpha(),lastKeys.getAlpha(),
                        lastGrid.getTranslationY())) {
            lastGrid.setTranslationY(motion.originalY());
            lastGrid.setAlpha(motion.originalGrid());
            lastScrim.setAlpha(1f-motion.originalGrid());
            lastKeys.setAlpha(1f-motion.originalGrid());
        }
        lastGrid = lastKeys = lastScrim = null;
        motion.reset();
    }

    void stop() {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = null;
        frame = null;
        pages = null;
        icons.clear();
        clear();
    }
}
