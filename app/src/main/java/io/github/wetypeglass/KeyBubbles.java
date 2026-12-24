package io.github.wetypeglass;

import android.content.Context;
import android.graphics.RenderEffect;
import android.util.ArrayMap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/** WeType attaches symbol previews directly to the IME decor, outside inputArea. */
final class KeyBubbles implements ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener {
    // WeType 4.0.2 (60201): SingleSymbolFloatView extends SymbolFloatView.
    // Fail closed on other overlays (clipboard, candidates, tooltips) or a renamed class.
    private static final String SINGLE = "com.tencent.wetype.plugin.hld.floatview.A";
    private static final String SYMBOLS = "com.tencent.wetype.plugin.hld.floatview.D";
    // The names above are obfuscated. In another build they can be any overlay.
    private static final long HOST_VERSION = 60201;
    private static Boolean known;
    private final ArrayMap<View, RenderEffect> attached = new ArrayMap<>();
    private final Material single = new Material(), symbols = new Material();
    private ViewGroup decor;
    private GlassStyle style;
    private boolean light;
    private final int[] pos = new int[2];
    private int sheetLeft, sheetTop, sheetWidth, sheetHeight;

    // Views are short-lived. Reuse the compiled effect across successive taps.
    private final class Material {
        int width, height, x, y;
        RenderEffect effect;

        RenderEffect get(View v) {
            // The gradient is continuous across the sheet, so a tinted bubble
            // also depends on where it stands. Neighbouring keys differ little.
            int nx = 0, ny = 0;
            if (style.gradient != 0 && style.strength > 0) {
                v.getLocationInWindow(pos);
                nx = pos[0] - sheetLeft;
                ny = pos[1] - sheetTop;
            }
            if (effect == null || width != v.getWidth() || height != v.getHeight() || x != nx || y != ny) {
                width = v.getWidth();
                height = v.getHeight();
                x = nx;
                y = ny;
                effect = KeyBubbleMaterial.create(width,height,x,y,sheetWidth,sheetHeight,light,style);
            }
            return effect;
        }
    }

    /** frame is the glass sheet's view. Its top inset rows are not part of the sheet. */
    void start(View root, View frame, int inset, boolean light, GlassStyle style) {
        if (!(root instanceof ViewGroup group) || !knownHost(root)) return;
        decor = group;
        this.light = light;
        this.style = style;
        frame.getLocationInWindow(pos);
        sheetLeft = pos[0];
        sheetTop = pos[1] + inset;
        sheetWidth = frame.getWidth();
        sheetHeight = frame.getHeight() - inset;
        decor.getViewTreeObserver().addOnGlobalLayoutListener(this);
        onGlobalLayout();
    }

    // All callers are on the host UI thread. The host cannot update while it runs.
    private static boolean knownHost(View root) {
        if (known == null) {
            try {
                Context context = root.getContext();
                known = context.getPackageManager().getPackageInfo(context.getPackageName(),0)
                        .getLongVersionCode() == HOST_VERSION;
                if (!known) Log.i(GlassHook.TAG,"key bubbles left to the host: untested version");
            } catch (Throwable e) {
                GlassHook.warn("key bubbles left to the host",e);
                known = false;
            }
        }
        return known;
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
                RenderEffect effect = material.get(v);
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
