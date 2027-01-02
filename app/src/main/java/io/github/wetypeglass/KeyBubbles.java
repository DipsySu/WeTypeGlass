package io.github.wetypeglass;

import android.content.Context;
import android.graphics.RenderEffect;
import android.util.ArrayMap;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/**
 * 为微信输入法挂载在 decor 上的按键气泡应用一致的玻璃材质与按压彩光。
 * 优先匹配已验证的 4.0.2 类名；若宿主升级导致混淆类名变化，则按包名前缀与几何特征自动适配。
 */
final class KeyBubbles implements ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener {
    private static final String FLOAT_PACKAGE = "com.tencent.wetype.plugin.hld.floatview.";
    private static final String SINGLE_402 = FLOAT_PACKAGE + "A";
    private static final String SYMBOLS_402 = FLOAT_PACKAGE + "D";
    static final long VERIFIED_HOST_VERSION = 60201;

    private static Boolean exactVersion;
    private final GlassPrograms programs;
    private final ArrayMap<View, RenderEffect> attached = new ArrayMap<>();
    private final ArrayMap<View, Boolean> isSingle = new ArrayMap<>();
    private final Material single = new Material();
    private final Material symbols = new Material();

    private ViewGroup decor;
    private PressPulse pulse;
    private CatOverlay cat;
    private GravityFlow flow;
    private View floated;
    private float appliedDepth = -1f;
    private GlassStyle style;
    private boolean light;
    private float tiltX;
    private float tiltY;
    private float rowExtra;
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
               PressPulse feedback, GravityFlow gravity, float tiltX, float tiltY, float extra, CatOverlay cat) {
        if (!(root instanceof ViewGroup group)) return;
        if (decor != null && decor != group) stop();
        boolean bind = decor == null;
        if (!bind) {
            // Reconfigure the pooled shaders without lifting the held key or
            // registering another listener on the same decor.
            single.effect = symbols.effect = null;
            single.shader = symbols.shader = null;
            appliedDepth = -1f;
        }
        decor = group;
        this.light = light;
        this.style = style;
        this.tiltX = tiltX;
        this.tiltY = tiltY;
        frame.getLocationInWindow(pos);
        sheetLeft = pos[0];
        sheetTop = pos[1] + inset;
        sheetWidth = frame.getWidth();
        sheetHeight = frame.getHeight() - inset;
        rowExtra = extra;
        // GlassSession has validated the stock or adjusted row geometry.
        pulse = feedback;
        this.cat = cat;
        flow = gravity;
        if (bind) decor.getViewTreeObserver().addOnGlobalLayoutListener(this);
        onGlobalLayout();
    }

    static boolean knownHost(View root) {
        return root != null && isVerifiedHost(root.getContext());
    }

    static boolean isVerifiedHost(Context context) {
        if (exactVersion == null) {
            try {
                exactVersion = context.getPackageManager()
                        .getPackageInfo(context.getPackageName(), 0)
                        .getLongVersionCode() == VERIFIED_HOST_VERSION;
            } catch (Throwable ignored) {
                exactVersion = false;
            }
        }
        return exactVersion;
    }

    /**
     * 识别浮层是否为按键气泡：
     * 返回 1 = 单键气泡，2 = 多符选词气泡，0 = 其他无关浮层（剪贴板、提示条等）。
     */
    private int classify(View v) {
        String name = v.getClass().getName();
        if (!name.startsWith(FLOAT_PACKAGE)) return 0;
        if (isVerifiedHost(v.getContext())) {
            Class<?> sup = v.getClass().getSuperclass();
            if (SINGLE_402.equals(name) && sup != null && SYMBOLS_402.equals(sup.getName())) return 1;
            if (SYMBOLS_402.equals(name)) return 2;
            return 0;
        }
        // 跨版本兜底：仅匹配无子控件的自绘浮层，并按尺寸比例区分单键气泡与多符条。
        if (v instanceof ViewGroup) return 0;
        int w = v.getWidth();
        int h = v.getHeight();
        if (sheetWidth <= 0 || sheetHeight <= 0 || w <= 0 || h <= 0) return 0;
        float wr = w / (float) sheetWidth;
        float hr = h / (float) sheetHeight;
        if (hr < 0.14f || hr > 0.55f) return 0;
        if (wr >= 0.06f && wr <= 0.24f && h > w * 1.05f) return 1;
        if (wr > 0.18f && wr <= 0.96f) return 2;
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
                Material material = kind == 1 ? single : symbols;
                if (kind == 1 && v.isShown()) visible = v;
                RenderEffect effect = material.get(v);
                if (attached.get(v) == effect) continue;
                v.setRenderEffect(effect);
                if (v == floated) appliedDepth = -1f;
                isSingle.put(v, kind == 1);
                if (attached.put(v, effect) == null) v.addOnAttachStateChangeListener(this);
            }
            if (pulse != null || flow != null || cat != null) follow(visible);
        } catch (Throwable e) {
            GlassHook.warn("key bubble rendering disabled", e);
            stop();
        }
    }

    private void follow(View bubble) {
        if (bubble == null && floated == null) return;
        if (floated != bubble) {
            if (flow != null) flow.typing();
            if (floated != null && cat != null) cat.up();
            if (floated != null && pulse != null) deform(0);
            appliedDepth = -1f;
        }
        floated = bubble;
        if (pulse == null && cat == null) return;
        if (bubble == null) {
            if (pulse != null) pulse.up();
            return;
        }
        bubble.getLocationInWindow(pos);
        float scale = 1272f / sheetWidth;
        float x = (pos[0] - sheetLeft + bubble.getWidth() * 0.5f) * scale;
        float y = (pos[1] - sheetTop + bubble.getHeight()) * scale - 74f - rowExtra * 0.5f;
        if (pulse != null) pulse.down(x, y);
        if (cat != null) cat.down(x, y);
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
            if (cat != null) cat.up();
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
        cat = null;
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
