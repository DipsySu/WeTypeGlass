package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.util.ArrayMap;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/** WeType attaches symbol previews directly to the IME decor, outside inputArea. */
final class KeyBubbles implements ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener {
    // WeType 4.0.2 (60201): SingleSymbolFloatView extends SymbolFloatView.
    // Fail closed on other overlays (clipboard, candidates, tooltips) or a renamed class.
    private static final String SINGLE = "com.tencent.wetype.plugin.hld.floatview.A";
    private static final String SYMBOLS = "com.tencent.wetype.plugin.hld.floatview.D";
    private final ArrayMap<View, RenderEffect> attached = new ArrayMap<>();
    private final Material single = new Material(), symbols = new Material();
    private ViewGroup decor;
    private GlassStyle style;
    private boolean light;

    // Views are short-lived. Reuse the compiled effect across successive taps.
    private static final class Material {
        int width, height;
        RenderEffect effect;

        RenderEffect get(View v, boolean light, GlassStyle style) {
            if (effect == null || width != v.getWidth() || height != v.getHeight()) {
                width = v.getWidth();
                height = v.getHeight();
                effect = KeyBubbleMaterial.create(width,height,light,style);
            }
            return effect;
        }
    }

    void start(View root, boolean light, GlassStyle style) {
        if (!(root instanceof ViewGroup group)) return;
        decor = group;
        this.light = light;
        this.style = style;
        decor.getViewTreeObserver().addOnGlobalLayoutListener(this);
        onGlobalLayout();
    }

    @Override public void onGlobalLayout() {
        if (decor == null) return;
        try {
            for (int i = 0; i < decor.getChildCount(); i++) {
                View v = decor.getChildAt(i);
                String name = v.getClass().getName();
                Material material;
                if (SINGLE.equals(name) && SYMBOLS.equals(v.getClass().getSuperclass().getName()))
                    material = single;
                else if (SYMBOLS.equals(name)) material = symbols;
                else continue;
                if (v.getWidth() <= 0 || v.getHeight() <= 0 || !v.isHardwareAccelerated()) continue;
                RenderEffect effect = material.get(v,light,style);
                if (attached.get(v) == effect) continue;
                v.setRenderEffect(effect);
                if (attached.put(v,effect) == null) v.addOnAttachStateChangeListener(this);
            }
        } catch (Throwable e) {
            GlassHook.warn("key bubble rendering disabled",e);
            stop();
        }
    }

    @Override public void onViewAttachedToWindow(View v) {}
    @Override public void onViewDetachedFromWindow(View v) {
        attached.remove(v);
        v.removeOnAttachStateChangeListener(this);
        v.setRenderEffect(null);
    }

    void stop() {
        if (decor == null) return;
        ViewTreeObserver tree = decor.getViewTreeObserver();
        if (tree.isAlive()) tree.removeOnGlobalLayoutListener(this);
        decor = null;
        for (int i = attached.size() - 1; i >= 0; i--) onViewDetachedFromWindow(attached.keyAt(i));
        single.effect = symbols.effect = null;
    }
}
