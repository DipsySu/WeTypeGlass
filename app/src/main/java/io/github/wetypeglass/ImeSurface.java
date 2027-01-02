package io.github.wetypeglass;

import android.graphics.drawable.Drawable;
import android.util.ArrayMap;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Locale;

/**
 * 分离微信输入法的「背景层」与「前景内容层」，并识别表情/贴纸/剪贴板等富媒体面板。
 * - 按键面板：整板挂载键帽玻璃着色器（KEYS）。
 * - 富媒体面板且成功分离背景层：仅背景层挂载氛围毛玻璃底板，临时透明化富媒体容器背景并隐去下方重叠的主键盘兄弟层，
 *   让表情包 100% 原色悬浮于通透的主题毛玻璃氛围底板之上（RICH_ISOLATED）。
 * - 富媒体面板但无法安全分离背景层：跳过着色原样显示，绝不污染图片（RICH_SKIP）。
 */
final class ImeSurface {
    enum Mode {
        KEYS,
        RICH_ISOLATED,
        RICH_SKIP
    }

    record Inspection(Mode mode, View backgroundLayer, View richOverlay) {}

    private final ArrayMap<View, Drawable> clearedBackgrounds = new ArrayMap<>();
    private final ArrayMap<View, Float> hiddenSiblings = new ArrayMap<>();
    private final ArrayList<View> faded = new ArrayList<>();
    private View foreground;

    Inspection inspect(View inputArea, boolean verifiedHost) {
        clearWatch();
        if (!(inputArea instanceof ViewGroup root)) {
            return new Inspection(Mode.KEYS, null, null);
        }
        ViewGroup imeRoot = findImeRoot(root, 0);
        View bgLayer = findBackgroundLayer(imeRoot);
        View richOverlay = findVisibleRichMedia(imeRoot != null ? imeRoot : root, 0, verifiedHost);
        if (richOverlay == null) {
            return new Inspection(Mode.KEYS, bgLayer, null);
        }
        foreground = richOverlay;
        if (bgLayer != null && bgLayer.isShown() && bgLayer.getWidth() > 0 && bgLayer.getHeight() > 0) {
            return new Inspection(Mode.RICH_ISOLATED, bgLayer, richOverlay);
        }
        return new Inspection(Mode.RICH_SKIP, null, richOverlay);
    }

    /**
     * 准备富媒体隔离层：
     * 1. 临时透明化富媒体覆盖层及全宽子容器的背景，透出底层系统模糊与氛围渐变底板；
     * 2. 将内容容器（#t1）中位于覆盖层下方的同级主键盘层 alpha 置 0，防止 26 键透出与表情重叠。
     */
    void isolateRichOverlay(View richOverlay, View backgroundLayer) {
        if (richOverlay == null) return;
        clearContainerBg(richOverlay);
        View overlaySlot = richOverlay;
        if (richOverlay.getParent() instanceof View parent && parent.getHeight() == richOverlay.getHeight()) {
            clearContainerBg(parent);
            overlaySlot = parent;
        }
        refreshRichContent(richOverlay);
        // 隐藏同级位于富媒体覆盖层下方的主键盘视图（如 #t1 内的主键盘 LinearLayout）。
        if (overlaySlot.getParent() instanceof ViewGroup container) {
            int overlayIndex = container.indexOfChild(overlaySlot);
            for (int i = 0; i < overlayIndex; i++) {
                View sibling = container.getChildAt(i);
                if (sibling == backgroundLayer || sibling.getVisibility() != View.VISIBLE
                        || sibling.getAlpha() <= 0f) continue;
                if (!hiddenSiblings.containsKey(sibling)) {
                    hiddenSiblings.put(sibling, sibling.getAlpha());
                }
                sibling.setAlpha(0f);
            }
        }
    }

    // Stickers and emoji can exchange full-width children in the same slot.
    // Release removed children immediately in case the host reuses them.
    void refreshRichContent(View overlay) {
        if (!(overlay instanceof ViewGroup group) || overlay.getWidth() <= 0) return;
        float minWidth = overlay.getWidth() * .85f;
        for (int i = clearedBackgrounds.size() - 1; i >= 0; i--) {
            View view = clearedBackgrounds.keyAt(i);
            if (view == overlay || view == overlay.getParent()) continue;
            if (view.getParent() != overlay || view.getWidth() < minWidth) {
                restoreBackground(view, clearedBackgrounds.remove(view));
            }
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getWidth() >= minWidth) clearContainerBg(child);
        }
    }

    private static void restoreBackground(View view, Drawable original) {
        try {
            if (view.getBackground() == null) view.setBackground(original);
        } catch (Throwable ignored) {
        }
    }

    private void clearContainerBg(View view) {
        if (clearedBackgrounds.containsKey(view)) return;
        try {
            Drawable bg = view.getBackground();
            if (bg != null) {
                clearedBackgrounds.put(view, bg);
                view.setBackground(null);
            }
        } catch (RuntimeException ignored) {
            // A custom child can reject background changes during layout.
        }
    }

    void restore() {
        for (int i = clearedBackgrounds.size() - 1; i >= 0; i--) {
            restoreBackground(clearedBackgrounds.keyAt(i), clearedBackgrounds.valueAt(i));
        }
        clearedBackgrounds.clear();
        for (int i = hiddenSiblings.size() - 1; i >= 0; i--) {
            View v = hiddenSiblings.keyAt(i);
            float originalAlpha = hiddenSiblings.valueAt(i);
            try {
                if (v.getAlpha() == 0f) v.setAlpha(originalAlpha);
            } catch (Throwable ignored) {
            }
        }
        hiddenSiblings.clear();
    }

    private static ViewGroup findImeRoot(View view, int depth) {
        if (depth > 4 || !(view instanceof ViewGroup group)) return null;
        String name = view.getClass().getName();
        if (name.endsWith(".ImeRootView")) return group;
        for (int i = 0; i < group.getChildCount(); i++) {
            ViewGroup hit = findImeRoot(group.getChildAt(i), depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    private static View findBackgroundLayer(ViewGroup imeRoot) {
        if (imeRoot == null || imeRoot.getChildCount() < 2) return null;
        View first = imeRoot.getChildAt(0);
        if (!(first instanceof LinearLayout bg) || bg.getChildCount() == 0) return null;
        for (int i = 0; i < bg.getChildCount(); i++) {
            if (bg.getChildAt(i).getClass() != View.class) return null;
        }
        return bg;
    }

    void clearWatch() {
        foreground = null;
        faded.clear();
    }

    // Alpha animations do not require a layout pass. On a normal key frame
    // there are no rich candidates, so this never walks the keyboard tree.
    boolean alphaChanged() {
        if (foreground != null && (!foreground.isShown() || transparent(foreground))) return true;
        for (int i = 0; i < faded.size(); i++) {
            View view = faded.get(i);
            if (view.isShown() && !transparent(view)) return true;
        }
        return false;
    }

    private boolean transparent(View view) {
        while (true) {
            // A lower page that we hid will be restored when the top page exits.
            if (view.getAlpha() <= 0f && !hiddenSiblings.containsKey(view)) return true;
            if (!(view.getParent() instanceof View parent)) return false;
            view = parent;
        }
    }

    private View findVisibleRichMedia(View view, int depth, boolean verifiedHost) {
        if (depth > 6 || !view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0) return null;
        String name = view.getClass().getName();
        if (isRichMediaClass(name, verifiedHost)) {
            if (!transparent(view)) return view;
            faded.add(view);
            return null;
        }
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                if (child.getClass().getName().endsWith(".ImeCandidateView")) continue;
                View hit = findVisibleRichMedia(child, depth + 1, verifiedHost);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    static boolean isRichMediaClass(String className) {
        return isRichMediaClass(className, false);
    }

    static boolean isRichMediaClass(String className, boolean verifiedHost) {
        if (className == null || !className.startsWith("com.tencent.wetype.")) return false;
        // Only these measured 60201 keyboards have a matching hand-drawn key mask.
        // Unknown handwriting panels still require isolated foreground rendering.
        if (verifiedHost && switch (className) {
            case "com.tencent.wetype.plugin.hld.keyboard.selfdraw.HandWriteKeyboard",
                 "com.tencent.wetype.plugin.hld.keyboard.selfdraw.HandWriteFullScreenKeyboard",
                 "com.tencent.wetype.plugin.hld.keyboard.selfdraw.S28HandwriteT26Keyboard",
                 "com.tencent.wetype.plugin.hld.keyboard.S28HandwriteT26Keyboard" -> true;
            default -> false;
        }) return false;
        String lower = className.toLowerCase(Locale.ROOT);
        return lower.contains("emoji") || lower.contains("sticker") || lower.contains("emoticon")
                || lower.contains("emotion") || lower.contains("clipboard") || lower.contains("handwrite")
                || lower.contains("gif") || lower.contains("meme") || lower.contains("pic");
    }
}
