package io.github.wetypeglass;

import android.content.res.Configuration;
import android.graphics.RenderEffect;
import android.inputmethodservice.InputMethodService;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;

import java.util.function.Consumer;

/** One visible keyboard. All callbacks are on the host UI thread. */
final class GlassSession implements Runnable, View.OnLayoutChangeListener, View.OnAttachStateChangeListener {
    final InputMethodService service;
    final View frame;
    private final EditorTone tone;
    private final StyleReader styles;
    private GlassStyle appliedStyle;
    private final WindowManager wm;
    private final int[] pos = new int[2];
    private final Consumer<Boolean> changed = enabled -> schedule();
    private boolean closed, pending, listening, applied, supportsBlur, daylight;
    private boolean blurFailed;
    private int visibleTop = -1;
    private int width, height, top, left, frameTop;
    private Backdrop backdrop;
    private final KeyBubbles bubbles = new KeyBubbles();

    GlassSession(InputMethodService ime, View view, EditorTone hint) {
        service = ime;
        frame = view;
        tone = hint;
        styles = new StyleReader(ime, style -> schedule());
        wm = ime.getSystemService(WindowManager.class);
    }

    void start() {
        styles.load();
        frame.addOnAttachStateChangeListener(this);
        frame.addOnLayoutChangeListener(this);
        try {
            if (wm != null) {
                wm.addCrossWindowBlurEnabledListener(service.getMainExecutor(), changed);
                listening = true;
            }
        } catch (Throwable e) { GlassHook.warn("blur listener unavailable", e); }
        schedule();
    }

    void schedule() {
        if (pending || closed || !frame.isAttachedToWindow()) return;
        pending = frame.post(this);
    }

    boolean isClosed() { return closed; }

    private void onBlurFailure() {
        blurFailed = true;
        schedule();
    }

    private boolean useDaylight(GlassStyle style) {
        if (style.mode != GlassStyle.AUTO) return style.mode == GlassStyle.LIGHT;
        int mode = frame.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        // ColorOS global search floats over the wallpaper even in day mode.
        // Compare only this identifier. Never retain the editor or the name.
        EditorInfo editor = service.getCurrentInputEditorInfo();
        if (editor == null || "com.heytap.quicksearchbox".equals(editor.packageName)) return false;
        return tone.daylight(service, editor, mode == Configuration.UI_MODE_NIGHT_NO);
    }

    void insetsChanged(int value) {
        if (value == visibleTop) return;
        visibleTop = value;
        schedule();
    }

    @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
        schedule();
    }
    @Override public void onViewAttachedToWindow(View v) { schedule(); }
    @Override public void onViewDetachedFromWindow(View v) { stop(); }

    @Override public void run() {
        pending = false;
        if (closed) return;
        try {
            if (!frame.isAttachedToWindow() || !frame.isShown() || !frame.isHardwareAccelerated()
                    || service.isFullscreenMode()) { releaseMaterial(); return; }
            View root = frame.getRootView();
            int w = frame.getWidth(), h = frame.getHeight();
            frame.getLocationInWindow(pos);
            int inset = Math.max(0, visibleTop - pos[1]);
            int sheet = h - inset;
            float density = frame.getResources().getDisplayMetrics().density;
            // Never frost an entire screen, a floating mini-keyboard or a one-line strip.
            if (w < root.getWidth() * 0.84f || sheet < 95f * density
                    || sheet > root.getHeight() * 0.81f
                    || pos[1] + h < root.getHeight() * 0.78f) {
                releaseMaterial();
                return;
            }
            boolean enabled = false;
            try { enabled = !blurFailed && listening && wm.isCrossWindowBlurEnabled(); }
            catch (Throwable ignored) { /* solid fallback */ }
            GlassStyle style = styles.value();
            boolean light = useDaylight(style);
            if (applied && width == w && height == h && top == inset && supportsBlur == enabled
                    && daylight == light && style.equals(appliedStyle)
                    && left == frame.getLeft() && frameTop == frame.getTop()) return;
            releaseMaterial();
            width = w; height = h; top = inset; left = frame.getLeft(); frameTop = frame.getTop();
            supportsBlur = enabled;
            daylight = light;
            appliedStyle = style;
            // Pinyin starts close to both top corners, outside the key grid.
            // Give the compositor and the material the same safe radius, in
            // every row. At 36 px on a 1272 px panel it starts to cut a
            // leading apostrophe.
            float radius = Math.min(10f * density, Math.min(w * 0.0275f, sheet * 0.11f));
            if (enabled && style.blur > 0 && style.transparency > 0) {
                backdrop = Backdrop.attach(frame, inset, radius, Math.min(120, Math.round(style.blur*density)),
                        this::onBlurFailure);
            }
            // An opaque sheet needs no backdrop. Keep its colour independent of
            // the blur slider and identical to the settings preview.
            boolean transmit = enabled
                    && (style.blur == 0 || style.transparency == 0 || backdrop != null);
            RenderEffect effect = GlassMaterial.create(w,h,inset,radius,transmit,daylight,style);
            frame.setRenderEffect(effect);
            applied = true;
            bubbles.start(root, frame, inset, daylight, style);
            styles.report(new GlassStatus(w, sheet, backdrop != null ? GlassStatus.BLURRED
                    : transmit ? GlassStatus.CLEAR : GlassStatus.SOLID, ModuleIdentity.VERSION_CODE));
            Log.i(GlassHook.TAG, "glass " + w + "x" + sheet + " inset=" + inset
                    + (backdrop != null ? " system blur" : transmit ? " transparent" : " solid"));
        } catch (Throwable e) {
            GlassHook.warn("render disabled", e);
            stop();
        }
    }

    private void releaseMaterial() {
        bubbles.stop();
        if (applied) {
            applied = false;
            try { frame.setRenderEffect(null); } catch (Throwable ignored) {}
        }
        if (backdrop != null) { backdrop.remove(); backdrop = null; }
    }

    void stop() {
        if (closed) return;
        closed = true;
        styles.stop();
        frame.removeCallbacks(this);
        frame.removeOnAttachStateChangeListener(this);
        frame.removeOnLayoutChangeListener(this);
        try { if (listening) wm.removeCrossWindowBlurEnabledListener(changed); }
        catch (Throwable ignored) {}
        releaseMaterial();
    }
}
