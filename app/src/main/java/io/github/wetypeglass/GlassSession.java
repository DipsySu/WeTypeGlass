package io.github.wetypeglass;

import android.content.res.Configuration;
import android.graphics.RenderEffect;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;

import java.util.function.Consumer;

/** One visible keyboard. All callbacks are on the host UI thread. */
final class GlassSession implements Runnable, View.OnLayoutChangeListener, View.OnAttachStateChangeListener,
        ViewTreeObserver.OnPreDrawListener {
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
    private boolean blurFailed, waitingForBackdrop;
    // How the keyboard stood the last time this session looked at it. One
    // with glass reports as it draws. One that ends without says so then.
    private boolean drew, declined, failed;
    private long declinedAt;
    private int seenWidth, seenSheet;
    private int visibleTop = -1;
    private int width, height, top, left, frameTop;
    private float appliedDensity;
    private ViewTreeObserver beforeDraw;
    private Backdrop backdrop;
    private final KeyBubbles bubbles = new KeyBubbles();
    private final ToolPanel tools = new ToolPanel();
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
        geometryChanged();
    }

    @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
        geometryChanged();
    }

    // Layout and IME insets can change during the same traversal. Apply their
    // final geometry before that frame is drawn. A normal post can run
    // between the new inset and the matching layout.
    private void geometryChanged() {
        if (!applied || !frame.isShown()) { schedule(); return; }
        if (closed || beforeDraw != null || !frame.isAttachedToWindow()) return;
        if (pending) frame.removeCallbacks(this);
        beforeDraw = frame.getViewTreeObserver();
        beforeDraw.addOnPreDrawListener(this);
        // One fallback for a cancelled traversal. A drawn frame never waits.
        pending = frame.postDelayed(this, 64);
    }

    @Override public boolean onPreDraw() {
        frame.removeCallbacks(this);
        run();
        return true;
    }

    private void removePreDraw() {
        if (beforeDraw != null && beforeDraw.isAlive()) beforeDraw.removeOnPreDrawListener(this);
        beforeDraw = null;
    }

    @Override public void onViewAttachedToWindow(View v) { schedule(); }
    @Override public void onViewDetachedFromWindow(View v) { stop(); }

    @Override public void run() {
        removePreDraw();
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
            boolean sameSurface = applied && width == w && appliedDensity == density
                    && supportsBlur == enabled && daylight == light && style.equals(appliedStyle)
                    && pressEnabled == theme.press && (backdrop == null || backdrop.installedOn(frame));
            // A theme may temporarily own the background while a page opens.
            // Retry when it lets go, not on every layout of an unsupported ROM.
            boolean retryBlur = waitingForBackdrop && Backdrop.available(frame);
            if (sameSurface && !retryBlur && height == h && top == inset
                    && left == frame.getLeft() && frameTop == frame.getTop()) {
                if (style.gravityActive() && material != null) flow.start();
                return;
            }
            // Changing pages can resize the input area. Keep its blur and
            // gravity baseline, replacing the effect without a blank frame.
            // Above the 95dp minimum the corner is bounded by width and density.
            boolean reflow = sameSurface && material != null;
            GlassMaterial next = reflow ? material : new GlassMaterial();
            if (reflow) {
                resetPress();
                if (backdrop != null) {
                    try { backdrop.place(frame,inset); }
                    catch (Throwable e) {
                        GlassHook.warn("regional blur resize unavailable", e);
                        backdrop.remove();
                        backdrop = null;
                    }
                }
            } else {
                releaseMaterial();
                tiltX = style.optics.horizontal(0);
                tiltY = style.optics.vertical(0);
            }
            width = w; height = h; top = inset; left = frame.getLeft(); frameTop = frame.getTop();
            appliedDensity = density;
            supportsBlur = enabled;
            daylight = light;
            appliedStyle = style;
            pressEnabled = theme.press;
            // Pinyin starts close to both top corners, outside the key grid.
            // Give the compositor and the material the same safe radius, in
            // every row. At 36 px on a 1272 px panel it starts to cut a
            // leading apostrophe.
            float radius = Math.min(10f * density, Math.min(w * 0.0275f, sheet * 0.11f));
            if ((!reflow || retryBlur) && enabled && style.blur > 0 && style.transparency > 0) {
                waitingForBackdrop = !Backdrop.available(frame);
                if (!waitingForBackdrop)
                    backdrop = Backdrop.attach(frame, inset, radius, Math.min(120, Math.round(style.blur*density)),
                            this::onBlurFailure);
            }
            // An opaque sheet needs no backdrop. Keep its colour independent of
            // the blur slider and identical to the settings preview.
            boolean transmit = enabled
                    && (style.blur == 0 || style.transparency == 0 || backdrop != null);
            material = next;
            material.configure(w,h,inset,radius,transmit,daylight,style);
            float baseX = style.optics.horizontal(0), baseY = style.optics.vertical(0);
            resting = material.effect(0,0,0,baseX,baseY);
            frame.setRenderEffect(tiltX == baseX && tiltY == baseY ? resting
                    : material.effect(0,0,0,tiltX,tiltY));
            applied = true;
            drew = true;
            declined = false;
            failed = false;
            bubbles.start(root, frame, inset, daylight, style, pressEnabled ? pulse : null, tiltX, tiltY);
            float tall = sheet * 1272f / w;
            if (tall >= GlassStatus.MIN_TALL && tall <= GlassStatus.MAX_TALL) tools.start(frame);
            else tools.stop();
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

    private void resetPress() {
        // Cancelling the old bubble can synchronously finish its press.
        material = null;
        bubbles.stop();
        pressX = pressY = pressDepth = 0f;
    }

    private void releaseMaterial() {
        tools.stop();
        flow.stop();
        resetPress();
        tiltX = tiltY = 0f;
        resting = null;
        waitingForBackdrop = false;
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
        removePreDraw();
        frame.removeOnAttachStateChangeListener(this);
        frame.removeOnLayoutChangeListener(this);
        try { if (listening) wm.removeCrossWindowBlurEnabledListener(changed); }
        catch (Throwable ignored) {}
        releaseMaterial();
    }
}
