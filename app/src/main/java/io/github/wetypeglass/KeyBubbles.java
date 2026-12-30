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
    static final long HOST_VERSION = 60201;
    private static Boolean known;
    private final GlassPrograms programs;
    private final ArrayMap<View, RenderEffect> attached = new ArrayMap<>();
    private final Material single = new Material(), symbols = new Material();
    private ViewGroup decor;
    private PressPulse pulse;
    private GravityFlow flow;
    private View floated;
    private float appliedDepth = -1f;
    private GlassStyle style;
    private boolean light;
    private float tiltX, tiltY;
    private final int[] pos = new int[2];
    private int sheetLeft, sheetTop, sheetWidth, sheetHeight;

    KeyBubbles(GlassPrograms programs) {
        this.programs = programs;
    }

    // Views are short-lived. Reuse the compiled effect across successive taps.
    private final class Material {
        int width, height, x, y;
        KeyBubbleMaterial shader;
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
            if (shader == null || width != v.getWidth() || height != v.getHeight() || x != nx || y != ny) {
                width = v.getWidth();
                height = v.getHeight();
                x = nx;
                y = ny;
                if (shader == null) shader = programs.bubble(this == single,light,style);
                shader.layout(width,height,x,y,sheetWidth,sheetHeight);
                effect = null;
            }
            if (effect == null) effect = shader.effect(0,tiltX,tiltY);
            return effect;
        }
    }

    /** frame is the glass sheet's view. Its top inset rows are not part of the sheet. */
    void start(View root, View frame, int inset, boolean light, GlassStyle style, PressPulse feedback,
               GravityFlow gravity, float tiltX, float tiltY) {
        if (!(root instanceof ViewGroup group) || !knownHost(root)) return;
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
        float tall = sheetHeight * 1272f / sheetWidth;
        pulse = tall >= GlassStatus.MIN_TALL && tall <= GlassStatus.MAX_TALL ? feedback : null;
        flow = gravity;
        decor.getViewTreeObserver().addOnGlobalLayoutListener(this);
        onGlobalLayout();
    }

    // All callers are on the host UI thread. The host cannot update while it runs.
    static boolean knownHost(View root) {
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
            View visible = null;
            for (int i = 0; i < decor.getChildCount(); i++) {
                View v = decor.getChildAt(i);
                String name = v.getClass().getName();
                Material material;
                if (SINGLE.equals(name) && SYMBOLS.equals(v.getClass().getSuperclass().getName()))
                    material = single;
                else if (SYMBOLS.equals(name)) material = symbols;
                else continue;
                if (v.getWidth() <= 0 || v.getHeight() <= 0 || !v.isHardwareAccelerated()) continue;
                if (material == single && v.isShown()) visible = v;
                RenderEffect effect = material.get(v);
                if (attached.get(v) == effect) continue;
                v.setRenderEffect(effect);
                if (v == floated) appliedDepth = -1f;
                if (attached.put(v,effect) == null) v.addOnAttachStateChangeListener(this);
            }
            if (pulse != null || flow != null) follow(visible);
        } catch (Throwable e) {
            GlassHook.warn("key bubble rendering disabled",e);
            stop();
        }
    }

    // Follow the foot of the stock preview. Keep the host's input dispatch,
    // long-press selection and key hit boxes entirely out of the animation.
    private void follow(View bubble) {
        if (bubble == null && floated == null) return;
        if (floated != bubble) {
            if (flow != null) flow.typing();
            if (floated != null && pulse != null) deform(0);
            appliedDepth = -1f;
        }
        floated = bubble;
        if (pulse == null) return;
        if (bubble == null) { pulse.up(); return; }
        bubble.getLocationInWindow(pos);
        float scale = 1272f / sheetWidth;
        float x = (pos[0]-sheetLeft+bubble.getWidth()*0.5f)*scale;
        float y = (pos[1]-sheetTop+bubble.getHeight())*scale-74f;
        pulse.down(x,y);
    }

    void tilt(float x, float y) {
        if (decor == null) return;
        tiltX = x;
        tiltY = y;
        appliedDepth = -1f;
        single.effect = symbols.effect = null;
        // Only already recognised bubbles are revisited. The common case has none.
        for (int i = 0; i < attached.size(); i++) {
            View v = attached.keyAt(i);
            Material material = SINGLE.equals(v.getClass().getName()) ? single : symbols;
            RenderEffect base = material.get(v);
            attached.setValueAt(i,base);
            if (v != floated || pulse == null) v.setRenderEffect(base);
        }
    }

    void deform(float depth) {
        // The previous key can still be fading after this bubble has settled.
        if (floated == null || pulse == null || depth == appliedDepth) return;
        RenderEffect base = attached.get(floated);
        if (base == null) return;
        floated.setRenderEffect(depth <= 0 ? base : single.shader.effect(depth,tiltX,tiltY));
        appliedDepth = depth;
    }

    @Override public void onViewAttachedToWindow(View v) {}
    @Override public void onViewDetachedFromWindow(View v) {
        if (floated == v) {
            floated = null;
            if (flow != null) flow.typing();
            if (pulse != null) pulse.up();
        }
        attached.remove(v);
        v.removeOnAttachStateChangeListener(this);
        v.setRenderEffect(null);
    }

    void cancelPress() {
        if (pulse == null) return;
        try { deform(0); } catch (Throwable ignored) {}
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
        for (int i = attached.size() - 1; i >= 0; i--) onViewDetachedFromWindow(attached.keyAt(i));
        single.effect = symbols.effect = null;
        single.shader = symbols.shader = null;
        tiltX = tiltY = 0f;
    }
}
