package io.github.wetypeglass;

import android.content.res.Configuration;
import android.graphics.RenderEffect;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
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
    private int openedAt = -1;
    private GlassStyle sourceStyle, sessionStyle;
    private GlassMaterial material;
    private RenderEffect resting;
    private boolean pressEnabled;
    private final PressPulse pulse = new PressPulse(this::pressFrame);
    private final GravityFlow flow;
    private float tiltX, tiltY, pressX, pressY, pressDepth;
    private final WindowManager wm;
    private final int[] pos = new int[2];
    private final Consumer<Boolean> changed = enabled -> schedule();
    private boolean closed, pending, listening, applied, supportsBlur, daylight;
    private boolean blurFailed;
    // How the keyboard stood the last time this session looked at it. One
    // with glass reports as it draws. One that ends without says so then.
    private boolean drew, declined, failed;
    private long declinedAt;
    private int seenWidth, seenSheet;
    private int visibleTop = -1;
    private int width, height, top, left, frameTop;
    private Backdrop backdrop;
    private final KeyBubbles bubbles = new KeyBubbles();
    private final boolean insets;

    /** @param measured whether this keyboard's insets will reach {@link #insetsChanged}. */
    GlassSession(InputMethodService ime, View view, EditorTone hint, boolean measured) {
        service = ime;
        frame = view;
        flow = new GravityFlow(frame, this::tiltFrame);
        tone = hint;
        insets = measured;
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

    private boolean useDaylight(int preference) {
        if (preference != GlassStyle.AUTO) return preference == GlassStyle.LIGHT;
        int mode = frame.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        // ColorOS global search floats over the wallpaper even in day mode.
        // Compare only this identifier. Never retain the editor or the name.
        EditorInfo editor = service.getCurrentInputEditorInfo();
        if (editor == null || "com.heytap.quicksearchbox".equals(editor.packageName)) return false;
        // The studio's disposable editor explicitly declares its tone. Keep
        // NO_PERSONALIZED_LEARNING and avoid requesting any cursor updates.
        if (editor.privateImeOptions != null && ModuleIdentity.AUTHORITY.equals(editor.packageName+".style")) {
            if ("wetypeglass.test.light".equals(editor.privateImeOptions)) return true;
            if ("wetypeglass.test.dark".equals(editor.privateImeOptions)) return false;
        }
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
            int w = frame.getWidth(), h = frame.getHeight();
            // Not on screen, or not laid out yet: nothing to draw and nothing to report.
            if (!frame.isAttachedToWindow() || !frame.isShown() || w <= 0 || h <= 0) { releaseMaterial(); return; }
            View root = frame.getRootView();
            frame.getLocationInWindow(pos);
            int inset = Math.max(0, visibleTop - pos[1]);
            int sheet = h - inset;
            // What a report describes is the keyboard, not the window it sits in.
            seenWidth = w;
            seenSheet = sheet;
            // A render effect needs a hardware layer.
            if (!frame.isHardwareAccelerated()) { failed = true; releaseMaterial(); return; }
            if (service.isFullscreenMode()) { decline(); return; }
            float density = frame.getResources().getDisplayMetrics().density;
            // Never frost an entire screen, a floating mini-keyboard or a one-line strip.
            if (w < root.getWidth() * 0.84f || sheet < 95f * density
                    || sheet > root.getHeight() * 0.81f
                    || pos[1] + h < root.getHeight() * 0.78f) {
                // A full-height IME window measures as the whole screen until
                // its first insets arrive. That is not a verdict yet.
                if (insets && visibleTop < 0 && h > root.getHeight() * 0.81f) releaseMaterial();
                else decline();
                return;
            }
            boolean enabled = false;
            try { enabled = !blurFailed && listening && wm.isCrossWindowBlurEnabled(); }
            catch (Throwable ignored) { /* solid fallback */ }
            ThemeSettings theme = styles.value();
            boolean light = useDaylight(theme.mode);
            GlassStyle selected = theme.forLight(light);
            if (selected != sourceStyle) {
                if (selected.optics.cycle()==DayCycle.AUTO && openedAt < 0) openedAt = DayCycle.localHour();
                sessionStyle = selected.atHour(openedAt);
                sourceStyle = selected;
            }
            GlassStyle style = sessionStyle;
            if (applied && width == w && height == h && top == inset && supportsBlur == enabled
                    && daylight == light && style.equals(appliedStyle) && pressEnabled == theme.press
                    && left == frame.getLeft() && frameTop == frame.getTop()) {
                if (style.gravityActive() && material != null) flow.start();
                return;
            }
            releaseMaterial();
            width = w; height = h; top = inset; left = frame.getLeft(); frameTop = frame.getTop();
            supportsBlur = enabled;
            daylight = light;
            appliedStyle = style;
            pressEnabled = theme.press;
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
            material = GlassMaterial.prepare(w,h,inset,radius,transmit,daylight,style);
            tiltX = style.optics.horizontal(0);
            tiltY = style.optics.vertical(0);
            resting = material.effect(0,0,0,tiltX,tiltY);
            frame.setRenderEffect(resting);
            applied = true;
            drew = true;
            declined = false;
            failed = false;
            bubbles.start(root, frame, inset, daylight, style, pressEnabled ? pulse : null);
            if (style.gravityActive()) flow.start();
            styles.report(new GlassStatus(w, sheet, backdrop != null ? GlassStatus.BLURRED
                    : transmit ? GlassStatus.CLEAR : GlassStatus.SOLID, ModuleIdentity.VERSION_CODE));
            Log.i(GlassHook.TAG, "glass " + w + "x" + sheet + " inset=" + inset
                    + (backdrop != null ? " system blur" : transmit ? " transparent" : " solid"));
        } catch (Throwable e) {
            GlassHook.warn("render disabled", e);
            // The material itself failed. Whatever was reported before no longer holds.
            failed = true;
            stop();
        }
    }

    /**
     * The keyboard is on screen and stays as the host drew it. Layouts pass
     * through sizes like this while they settle, so it is only reported if
     * that is how the session ends.
     */
    private void decline() {
        if (!declined) declinedAt = SystemClock.elapsedRealtime();
        declined = true;
        failed = false;
        releaseMaterial();
    }

    private void pressFrame(float x, float y, float depth) {
        pressX = x;
        pressY = y;
        pressDepth = depth;
        drawFrame(false);
    }

    private void tiltFrame(float x, float y) {
        tiltX = appliedStyle.optics.horizontal(x);
        tiltY = appliedStyle.optics.vertical(y);
        drawFrame(true);
    }

    private void drawFrame(boolean moved) {
        if (material == null || closed) return;
        try {
            frame.setRenderEffect(pressDepth == 0 && tiltX == appliedStyle.optics.horizontal(0)
                    && tiltY == appliedStyle.optics.vertical(0) ? resting
                    : material.effect(pressX,pressY,pressDepth,tiltX,tiltY));
            if (moved) bubbles.tilt(tiltX,tiltY);
            bubbles.deform(pressDepth);
        } catch (Throwable e) {
            // A failed animation must not interfere with the host's keyboard.
            GlassHook.warn("glass animation unavailable",e);
            flow.stop();
            material = null;
            bubbles.cancelPress();
            try { frame.setRenderEffect(resting); } catch (Throwable ignored) {}
        }
    }

    private void releaseMaterial() {
        flow.stop();
        tiltX = tiltY = pressX = pressY = pressDepth = 0f;
        material = null;
        resting = null;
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
        int left = GlassStatus.atEnd(failed, declined, drew, SystemClock.elapsedRealtime() - declinedAt);
        if (left >= 0) styles.report(new GlassStatus(seenWidth, seenSheet, left, ModuleIdentity.VERSION_CODE));
        styles.stop();
        frame.removeCallbacks(this);
        frame.removeOnAttachStateChangeListener(this);
        frame.removeOnLayoutChangeListener(this);
        try { if (listening) wm.removeCrossWindowBlurEnabledListener(changed); }
        catch (Throwable ignored) {}
        releaseMaterial();
    }
}
