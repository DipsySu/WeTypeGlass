package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.util.ArrayMap;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/**
 * 为微信输入法挂载在 decor 上的按键气泡应用一致的玻璃材质与按压彩光。
 * 完全基于浮层包名前缀、非容器自绘特征与相对几何比例自动识别，不依赖任何宿主版本号或混淆类名。
 */
final class KeyBubbles implements ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener {
    private static final String FLOAT_PACKAGE = "com.tencent.wetype.plugin.hld.floatview.";

    private final GlassPrograms programs;
    private final ArrayMap<View, RenderEffect> attached = new ArrayMap<>();
    private final ArrayMap<View, Boolean> isSingle = new ArrayMap<>();
    private final Material single = new Material();
    private final Material symbols = new Material();

    private ViewGroup decor;
    private PressPulse pulse;
    private GravityFlow flow;
    private View floated;
    private boolean seenAnyBubble;
    private boolean useSheetPixels;
    private float appliedDepth = -1f;
    private GlassStyle style;
    private boolean light;
    private float tiltX;
    private float tiltY;
    private final int[] pos = new int[2];
    private int sheetLeft;
    private int sheetTop;
    private int sheetWidth;
    private int sheetHeight;

    KeyBubbles(GlassPrograms programs) {
        this.programs = programs;
    }

    private final class Material {
        int width;
        int height;
        int x;
        int y;
        KeyBubbleMaterial shader;
        RenderEffect effect;

        RenderEffect get(View v) {
            int nx = 0;
            int ny = 0;
            if (style.gradient != 0 && style.strength > 0) {
                v.getLocationInWindow(pos);
                nx = pos[0] - sheetLeft;
                ny = pos[1] - sheetTop;
            }
            if (shader == null || width != v.getWidth() || height != v.getHeight() || x != nx || y != ny) {
                width = v.getWidth();
                height = v.getHeight();
                x = nx;
                y = ny;
                if (shader == null) shader = programs.bubble(this == single, light, style);
                shader.layout(width, height, x, y, sheetWidth, sheetHeight);
                effect = null;
            }
            if (effect == null) effect = shader.effect(0, tiltX, tiltY);
            return effect;
        }
    }

    void start(View root, View frame, int inset, boolean light, GlassStyle style,
               PressPulse feedback, GravityFlow gravity, float tiltX, float tiltY, boolean useSheetPixels) {
        if (!(root instanceof ViewGroup group)) return;
        decor = group;
        this.light = light;
        this.style = style;
        this.tiltX = tiltX;
        this.tiltY = tiltY;
        this.useSheetPixels = useSheetPixels;
        frame.getLocationInWindow(pos);
        sheetLeft = pos[0];
        sheetTop = pos[1] + inset;
        sheetWidth = frame.getWidth();
        sheetHeight = frame.getHeight() - inset;
        pulse = feedback;
        flow = gravity;
        decor.getViewTreeObserver().addOnGlobalLayoutListener(this);
        onGlobalLayout();
    }

    boolean seenBubble() {
        return seenAnyBubble;
    }

    /**
     * 识别浮层是否为按键气泡：
     * 返回 1 = 单键气泡，2 = 多符选词气泡，0 = 其他无关浮层（剪贴板、长按提示框等）。
     */
    private int classify(View v) {
        String name = v.getClass().getName();
        if (!name.startsWith(FLOAT_PACKAGE)) return 0;
        if (v instanceof ViewGroup) return 0;
        int w = v.getWidth();
        int h = v.getHeight();
        if (sheetWidth <= 0 || sheetHeight <= 0 || w <= 0 || h <= 0) return 0;
        float wr = w / (float) sheetWidth;
        float hr = h / (float) sheetHeight;
        if (hr < 0.12f || hr > 0.60f) return 0;
        if (wr >= 0.05f && wr <= 0.25f && h > w * 1.04f) return 1;
        if (wr > 0.16f && wr <= 0.98f) return 2;
        return 0;
    }

    @Override
    public void onGlobalLayout() {
        if (decor == null) return;
        try {
            View visible = null;
            for (int i = 0; i < decor.getChildCount(); i++) {
                View v = decor.getChildAt(i);
                if (v.getWidth() <= 0 || v.getHeight() <= 0 || !v.isHardwareAccelerated()) continue;
                int kind = classify(v);
                if (kind == 0) continue;
                seenAnyBubble = true;
                Material material = kind == 1 ? single : symbols;
                if (kind == 1 && v.isShown()) visible = v;
                RenderEffect effect = material.get(v);
                if (attached.get(v) == effect) continue;
                v.setRenderEffect(effect);
                if (v == floated) appliedDepth = -1f;
                isSingle.put(v, kind == 1);
                if (attached.put(v, effect) == null) v.addOnAttachStateChangeListener(this);
            }
            if (pulse != null || flow != null) follow(visible);
        } catch (Throwable e) {
            GlassHook.warn("key bubble rendering disabled", e);
            stop();
        }
    }

    private void follow(View bubble) {
        if (bubble == null && floated == null) return;
        if (floated != bubble) {
            if (flow != null) flow.typing();
            if (floated != null && pulse != null) deform(0);
            appliedDepth = -1f;
        }
        floated = bubble;
        if (pulse == null) return;
        if (bubble == null) {
            pulse.up();
            return;
        }
        bubble.getLocationInWindow(pos);
        float px = pos[0] - sheetLeft + bubble.getWidth() * 0.5f;
        // 单键弹出气泡底边落在被按键帽底部附近，按键中心大约在气泡底边上方半个键高处。
        float keyOffset = bubble.getHeight() * 0.22f;
        float py = pos[1] - sheetTop + bubble.getHeight() - keyOffset;
        if (useSheetPixels) {
            pulse.down(px, py);
        } else {
            float scale = 1272f / Math.max(1, sheetWidth);
            pulse.down(px * scale, (pos[1] - sheetTop + bubble.getHeight()) * scale - 74f);
        }
    }

    void tilt(float x, float y) {
        if (decor == null) return;
        tiltX = x;
        tiltY = y;
        appliedDepth = -1f;
        single.effect = symbols.effect = null;
        for (int i = 0; i < attached.size(); i++) {
            View v = attached.keyAt(i);
            Material material = Boolean.TRUE.equals(isSingle.get(v)) ? single : symbols;
            RenderEffect base = material.get(v);
            attached.setValueAt(i, base);
            if (v != floated || pulse == null) v.setRenderEffect(base);
        }
    }

    void deform(float depth) {
        if (floated == null || pulse == null || depth == appliedDepth) return;
        RenderEffect base = attached.get(floated);
        if (base == null) return;
        floated.setRenderEffect(depth <= 0 ? base : single.shader.effect(depth, tiltX, tiltY));
        appliedDepth = depth;
    }

    @Override
    public void onViewAttachedToWindow(View v) {}

    @Override
    public void onViewDetachedFromWindow(View v) {
        if (floated == v) {
            floated = null;
            if (flow != null) flow.typing();
            if (pulse != null) pulse.up();
        }
        attached.remove(v);
        isSingle.remove(v);
        v.removeOnAttachStateChangeListener(this);
        v.setRenderEffect(null);
    }

    void cancelPress() {
        if (pulse == null) return;
        try {
            deform(0);
        } catch (Throwable ignored) {
        }
        floated = null;
        PressPulse active = pulse;
        pulse = null;
        active.cancel();
    }

    void stop() {
        if (decor == null) return;
        cancelPress();
        flow = null;
        floated = null;
        ViewTreeObserver tree = decor.getViewTreeObserver();
        if (tree.isAlive()) tree.removeOnGlobalLayoutListener(this);
        decor = null;
        for (int i = attached.size() - 1; i >= 0; i--) {
            onViewDetachedFromWindow(attached.keyAt(i));
        }
        isSingle.clear();
        single.effect = symbols.effect = null;
        single.shader = symbols.shader = null;
        tiltX = tiltY = 0f;
    }
}
