package io.github.wetypeglass;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/**
 * 抑制微信输入法展开/收起功能区时字母与功能图标重叠引发的明暗闪动。
 * 按容器结构特征定位三层过渡视图，不锁定单一宿主版本号。
 */
final class ToolPanel implements ViewTreeObserver.OnPreDrawListener {
    private static final String KEYBOARD_PREFIX = "com.tencent.wetype.plugin.hld.keyboard.";
    private final PanelMotion motion = new PanelMotion();
    private final Runnable onSwitch;
    private View frame;
    private View lastGrid;
    private View lastScrim;
    private View lastKeys;
    private FrameLayout pages;
    private ViewTreeObserver observer;

    ToolPanel(Runnable onSwitch) {
        this.onSwitch = onSwitch;
    }

    void start(View frame) {
        if (observer != null) return;
        try {
            FrameLayout group = findPagesContainer(frame);
            if (group == null) return;
            this.frame = frame;
            pages = group;
            observer = frame.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
        } catch (Throwable e) {
            GlassHook.warn("tool transition unavailable", e);
            stop();
        }
    }

    private static FrameLayout findPagesContainer(View frame) {
        int id = frame.getResources().getIdentifier("rl", "id", StyleProvider.TARGET);
        if (id != 0 && frame.findViewById(id) instanceof FrameLayout known) {
            return known;
        }
        return findByStructure(frame, 0);
    }

    private static FrameLayout findByStructure(View view, int depth) {
        if (depth > 5 || !(view instanceof ViewGroup group)) return null;
        if (view instanceof FrameLayout fl && fl.getChildCount() >= 1 && fl.getChildCount() <= 3) {
            View first = fl.getChildAt(0);
            if (first instanceof FrameLayout inner && inner.getChildCount() == 1
                    && inner.getChildAt(0).getClass().getName().startsWith(KEYBOARD_PREFIX)) {
                return fl;
            }
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            FrameLayout hit = findByStructure(group.getChildAt(i), depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    private static boolean matches(FrameLayout grid, FrameLayout keys) {
        if (grid.getChildCount() != 1 || keys.getChildCount() != 1) return false;
        String gridName = grid.getChildAt(0).getClass().getName();
        String keysName = keys.getChildAt(0).getClass().getName();
        return gridName.startsWith(KEYBOARD_PREFIX)
                && keysName.startsWith(KEYBOARD_PREFIX)
                && !gridName.equals(keysName);
    }

    @Override
    public boolean onPreDraw() {
        try {
            if (pages == null) return true;
            if (!pages.isAttachedToWindow()) {
                View root = frame;
                stop();
                if (root != null && root.isAttachedToWindow()) start(root);
                return true;
            }
            if (pages.getChildCount() != 3
                    || pages.getChildAt(1).getVisibility() != View.VISIBLE
                    || pages.getChildAt(1).getClass() != View.class
                    || !(pages.getChildAt(0) instanceof FrameLayout grid)
                    || !(pages.getChildAt(2) instanceof FrameLayout keys)
                    || grid.getVisibility() != View.VISIBLE || keys.getVisibility() != View.VISIBLE
                    || !matches(grid, keys)) {
                clear();
                return true;
            }
            View scrim = pages.getChildAt(1);
            if (grid != lastGrid || keys != lastKeys || scrim != lastScrim) {
                clear();
                if (!ready(grid) || !ready(keys)) return true;
                lastGrid = grid;
                lastScrim = scrim;
                lastKeys = keys;
            }
            int previous = motion.direction();
            int direction = motion.sample(
                    grid.getAlpha(), scrim.getAlpha(), keys.getAlpha(),
                    grid.getTranslationY(), pages.getHeight());
            if (direction != 0) {
                boolean opening = direction > 0;
                if (direction != previous) onSwitch.run();
                if (opening) grid.setTranslationY(motion.offset());
                grid.setAlpha(opening ? 1f : 0f);
                scrim.setAlpha(opening ? 0f : 1f);
                keys.setAlpha(opening ? 0f : 1f);
            }
        } catch (Throwable e) {
            GlassHook.warn("tool transition disabled", e);
            stop();
        }
        return true;
    }

    private static boolean ready(FrameLayout page) {
        View child = page.getChildAt(0);
        return page.getWidth() > 0 && page.getHeight() > 0
                && child.getWidth() > 0 && child.getHeight() > 0
                && child.getVisibility() == View.VISIBLE;
    }

    private void clear() {
        if (lastGrid == null) return;
        if (lastGrid.isShown() && lastScrim.isShown() && lastKeys.isShown()
                && motion.owns(lastGrid.getAlpha(), lastScrim.getAlpha(), lastKeys.getAlpha(),
                lastGrid.getTranslationY())) {
            lastGrid.setTranslationY(motion.originalY());
            lastGrid.setAlpha(motion.originalGrid());
            lastScrim.setAlpha(1f - motion.originalGrid());
            lastKeys.setAlpha(1f - motion.originalGrid());
        }
        lastGrid = lastKeys = lastScrim = null;
        motion.reset();
    }

    void stop() {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = null;
        frame = null;
        pages = null;
        clear();
    }
}
