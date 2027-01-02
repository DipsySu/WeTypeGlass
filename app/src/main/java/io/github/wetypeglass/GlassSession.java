package io.github.wetypeglass;

import android.content.res.Configuration;
import android.graphics.RenderEffect;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;

import java.util.function.Consumer;

/**
 * 单次可见键盘会话：
 * - 按键面板：整板应用键帽玻璃着色器（GlassMaterial）+ 按键气泡 + 按压彩光 + 可选退格反馈；
 * - 表情/贴纸/剪贴板等富媒体面板：下沉挂载纯底板氛围毛玻璃（PlateMaterial），上层表情包 100% 原色输出；
 * - 无法安全分离背景与内容层时自动降级跳过着色，绝不污染图片。
 */
final class GlassSession implements Runnable, View.OnLayoutChangeListener,
        View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener,
        ViewTreeObserver.OnGlobalLayoutListener {
    final InputMethodService service;
    final View frame;
    private final EditorTone tone;
    private final StyleReader styles;
    private final ImeSurface surface = new ImeSurface();
    private GlassStyle appliedStyle;
    private int openedAt = -1;
    private GlassStyle sourceStyle;
    private GlassStyle sessionStyle;
    private GlassMaterial material;
    private PlateMaterial plateMaterial;
    private View plateTarget;
    private View appliedRichOverlay;
    private ImeSurface.Mode appliedMode = ImeSurface.Mode.KEYS;
    private RenderEffect resting;
    private boolean pressEnabled;
    private boolean backspaceIcon;
    private CatOverlay cat;
    private final PressPulse pulse = new PressPulse(() -> drawFrame(false));
    private final BackspacePulse bite;
    private final BackspaceFeedback backspace;
    private final GravityFlow flow;
    private float tiltX;
    private float tiltY;
    private final WindowManager wm;
    private final int[] pos = new int[2];
    private final Consumer<Boolean> changed = enabled -> schedule();
    private boolean closed;
    private boolean pending;
    private boolean listening;
    private boolean applied;
    private boolean supportsBlur;
    private boolean daylight;
    private boolean blurFailed;
    private boolean waitingForBackdrop;
    private boolean drew;
    private boolean declined;
    private boolean failed;
    private long declinedAt;
    private int seenWidth;
    private int seenSheet;
    private int visibleTop = -1;
    private int width;
    private int height;
    private int top;
    private int left;
    private int frameTop;
    private int blurPx;
    private float appliedDensity;
    private float appliedPanelHint;
    private float rowExtra;
    private boolean beforeDraw;
    private ViewTreeObserver layoutTree;
    private Backdrop backdrop;
    private final GlassPrograms programs;
    private final KeyBubbles bubbles;
    private final ToolPanel tools = new ToolPanel(this::onPanelSwitch);
    private final boolean insets;

    GlassSession(InputMethodService ime, View view, EditorTone hint, boolean measured, GlassPrograms programs) {
        service = ime;
        frame = view;
        this.programs = programs;
        bite = new BackspacePulse(frame, () -> drawFrame(false));
        backspace = new BackspaceFeedback(frame, bite);
        bubbles = new KeyBubbles(programs);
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
        layoutTree = frame.getViewTreeObserver();
        layoutTree.addOnGlobalLayoutListener(this);
        layoutTree.addOnPreDrawListener(this);
        try {
            if (wm != null) {
                wm.addCrossWindowBlurEnabledListener(service.getMainExecutor(), changed);
                listening = true;
            }
        } catch (Throwable e) {
            GlassHook.warn("blur listener unavailable", e);
        }
        schedule();
    }

    void reloadStyle() {
        if (!closed) styles.load();
    }

    void schedule() {
        if (pending || closed || !frame.isAttachedToWindow()) return;
        pending = frame.post(this);
    }

    boolean isClosed() {
        return closed;
    }

    private void onBlurFailure() {
        blurFailed = true;
        schedule();
    }

    private boolean useDaylight(int preference) {
        if (preference != GlassStyle.AUTO) return preference == GlassStyle.LIGHT;
        int mode = frame.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean systemLight = mode == Configuration.UI_MODE_NIGHT_NO;
        EditorInfo editor = service.getCurrentInputEditorInfo();
        if (editor == null) return systemLight;
        if ("com.heytap.quicksearchbox".equals(editor.packageName)) return false;
        if (editor.privateImeOptions != null && ModuleIdentity.AUTHORITY.equals(editor.packageName + ".style")) {
            if ("wetypeglass.test.light".equals(editor.privateImeOptions)) return true;
            if ("wetypeglass.test.dark".equals(editor.privateImeOptions)) return false;
        }
        return tone.daylight(service, editor, systemLight);
    }

    private boolean allowCat() {
        EditorInfo editor = service.getCurrentInputEditorInfo();
        if (editor == null) return false;
        boolean trial = ModuleIdentity.PACKAGE.equals(editor.packageName)
                && ("wetypeglass.test.light".equals(editor.privateImeOptions)
                || "wetypeglass.test.dark".equals(editor.privateImeOptions));
        return EditorTone.allowTextEffects(editor.inputType, editor.imeOptions, trial);
    }

    /** Host-specific page and paint checks stay outside the standalone preview. */
    private final class CatPage implements CatOverlay.Page {
        private final NineKeyFeedback nine = new NineKeyFeedback(this::paint);
        private View active;

        @Override public CatLayout update(boolean ready) {
            View keys = ready && allowCat() ? tools.catKeyboard() : null;
            if (active != null && keys != null && active != keys) cat.cancel();
            active = keys;
            boolean t9 = keys != null && KeyboardRows.pinyinNine(keys.getClass().getName());
            boolean verified = nine.update(t9 ? keys : null,frame,top,rowExtra);
            if (t9) return verified ? CatLayout.T9 : null;
            return keys == null ? null : CatLayout.QWERTY;
        }

        private void paint(View keys, int index, boolean pressed) {
            // A short tap can arrive between traversals, including after an editor switch.
            if (keys != active || (pressed && (!allowCat() || tools.nineKeyPage() != keys))) return;
            cat.ninePaint(index,pressed);
        }

        @Override public boolean tucked() { return tools.catTucked(); }

        @Override public void stop() {
            active = null;
            nine.stop();
        }
    }

    private float detectPanelHint(View root, int depth) {
        if (depth > 5 || !root.isShown()) return 0f;
        String name = root.getClass().getName();
        if (name.contains("QwertyKeyboard")) return 1f;
        if (KeyboardRows.pinyinNine(name) || name.contains("NumberKeyboard") || name.contains("NumKeyboard")) return 2f;
        if (name.contains("SymbolKeyboard")) return 3f;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                float hit = detectPanelHint(group.getChildAt(i), depth + 1);
                if (hit > 0f) return hit;
            }
        }
        return 0f;
    }

    void insetsChanged(int value) {
        if (value == visibleTop) return;
        visibleTop = value;
        geometryChanged();
    }

    @Override
    public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
        geometryChanged();
    }

    /** 子页面就绪、切换或调整高度时，外框和可见区域都可能没有变化。 */
    @Override
    public void onGlobalLayout() {
        if (closed || beforeDraw || !frame.isShown()) return;
        ImeSurface.Inspection next = surface.inspect(frame, KeyBubbles.knownHost(frame));
        if (next.mode() != appliedMode) {
            geometryChanged();
        } else if (next.mode() == ImeSurface.Mode.RICH_ISOLATED) {
            if (next.backgroundLayer() != plateTarget || next.richOverlay() != appliedRichOverlay) {
                geometryChanged();
            } else {
                surface.refreshRichContent(appliedRichOverlay);
            }
        } else if (next.mode() == ImeSurface.Mode.KEYS) {
            if (detectPanelHint(frame, 0) != appliedPanelHint || (applied && rowsChanged())) {
                geometryChanged();
            }
        }
    }

    private boolean rowsChanged() {
        frame.getLocationInWindow(pos);
        int inset = Math.max(0, visibleTop - pos[1]);
        return rowExtra != tools.rowExtra(frame, frame.getHeight() - inset, pos[0], pos[1] + inset, pos);
    }

    private void geometryChanged() {
        if (closed || beforeDraw || !frame.isAttachedToWindow()) return;
        if (!frame.isShown()) {
            schedule();
            return;
        }
        // Coalesce changes through this traversal, including the exit from RICH_SKIP.
        // A plain post would run after the first draw of the new page.
        if (pending) frame.removeCallbacks(this);
        beforeDraw = true;
        pending = frame.postDelayed(this, 64);
    }

    @Override
    public boolean onPreDraw() {
        if (closed || (!beforeDraw && !surface.alphaChanged())) return true;
        frame.removeCallbacks(this);
        run();
        return true;
    }

    @Override
    public void onViewAttachedToWindow(View v) {
        // Android merges the floating observer into the window on attach.
        layoutTree = frame.getViewTreeObserver();
        schedule();
    }

    @Override
    public void onViewDetachedFromWindow(View v) {
        stop();
    }

    @Override
    public void run() {
        beforeDraw = false;
        pending = false;
        if (closed) return;
        surface.clearWatch();
        try {
            int w = frame.getWidth();
            int h = frame.getHeight();
            if (!frame.isAttachedToWindow() || !frame.isShown() || w <= 0 || h <= 0) {
                releaseMaterial();
                return;
            }
            View root = frame.getRootView();
            frame.getLocationInWindow(pos);
            int inset = Math.max(0, visibleTop - pos[1]);
            int sheet = h - inset;
            seenWidth = w;
            seenSheet = sheet;
            if (!frame.isHardwareAccelerated()) {
                failed = true;
                releaseMaterial();
                return;
            }
            if (service.isFullscreenMode()) {
                decline();
                return;
            }
            float density = frame.getResources().getDisplayMetrics().density;
            if (w < root.getWidth() * 0.84f || sheet < 95f * density
                    || sheet > root.getHeight() * 0.81f
                    || pos[1] + h < root.getHeight() * 0.78f) {
                if (insets && visibleTop < 0 && h > root.getHeight() * 0.81f) releaseMaterial();
                else decline();
                return;
            }

            // 探测当前是否处于表情/贴纸/剪贴板等富媒体面板。
            ImeSurface.Inspection inspection = surface.inspect(frame, KeyBubbles.knownHost(frame));
            if (inspection.mode() == ImeSurface.Mode.RICH_SKIP) {
                appliedMode = ImeSurface.Mode.RICH_SKIP;
                releaseMaterial();
                return;
            }

            boolean enabled = false;
            try {
                enabled = !blurFailed && listening && wm.isCrossWindowBlurEnabled();
            } catch (Throwable ignored) {
            }
            ThemeSettings theme = styles.value();
            boolean light = useDaylight(theme.mode);
            boolean portrait = frame.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
            boolean icon = styles.backspaceIcon() && portrait && KeyBubbles.knownHost(root);
            GlassStyle selected = theme.forLight(light);
            if (selected != sourceStyle) {
                if (selected.optics.cycle() == DayCycle.AUTO && openedAt < 0) openedAt = DayCycle.localHour();
                sessionStyle = selected.atHour(openedAt);
                sourceStyle = selected;
            }
            GlassStyle style = sessionStyle;
            int blur = enabled && style.transparency > 0 ? Math.min(120, Math.round(style.blur * density)) : 0;
            boolean richIsolated = inspection.mode() == ImeSurface.Mode.RICH_ISOLATED;
            float panelHint = richIsolated ? 0f : detectPanelHint(frame, 0);
            float extra = richIsolated ? 0f : tools.rowExtra(frame, sheet, pos[0], pos[1] + inset, pos);

            float tall = sheet * 1272f / w;
            boolean ordinary = extra != 0f || (tall >= GlassStatus.MIN_TALL && tall <= GlassStatus.MAX_TALL);
            boolean showCat = styles.keyCat() && portrait && ordinary && !richIsolated
                    && KeyBubbles.knownHost(root) && allowCat();
            boolean sameFrame = applied && width == w && appliedDensity == density
                    && appliedMode == inspection.mode();
            boolean sameSurface = sameFrame && supportsBlur == enabled && blurPx == blur
                    && (!richIsolated || (plateTarget == inspection.backgroundLayer()
                            && appliedRichOverlay == inspection.richOverlay()))
                    && (backdrop == null || backdrop.installedOn(frame));
            boolean sameBounds = height == h && top == inset && left == frame.getLeft()
                    && frameTop == frame.getTop() && rowExtra == extra;
            boolean sameInput = sameFrame && sameBounds && appliedPanelHint == panelHint
                    && pressEnabled == theme.press && backspaceIcon == icon && showCat == (cat != null);
            boolean retryBlur = waitingForBackdrop && Backdrop.available(frame);
            if (sameSurface && sameInput && !retryBlur && daylight == light && style.equals(appliedStyle)) {
                if (richIsolated) surface.refreshRichContent(appliedRichOverlay);
                else tools.bindTrial(service);
                if (style.gravityActive() && (material != null || plateMaterial != null)) flow.start();
                return;
            }

            boolean reflow = sameSurface && (material != null || plateMaterial != null);
            // Theme changes can replace even the blur layer. The keyboard, held
            // keys, paint hooks and cat's current flight still belong to this frame.
            boolean keepKeys = sameInput && !richIsolated && material != null;
            float baseX = style.optics.horizontal(0);
            float baseY = style.optics.vertical(0);
            if (keepKeys) {
                if (!sameSurface) removeBackdrop();
            } else if (reflow) {
                resetPress();
                if (backdrop != null && !sameBounds) {
                    try {
                        backdrop.place(frame, inset);
                    } catch (Throwable e) {
                        GlassHook.warn("regional blur resize unavailable", e);
                        backdrop.remove();
                        backdrop = null;
                    }
                }
            } else {
                releaseMaterial();
            }
            if ((!reflow && !keepKeys) || style.gravityActive() != appliedStyle.gravityActive()
                    || baseX != appliedStyle.optics.horizontal(0)
                    || baseY != appliedStyle.optics.vertical(0)) {
                if (reflow || keepKeys) flow.stop();
                tiltX = baseX;
                tiltY = baseY;
            }

            width = w;
            height = h;
            top = inset;
            left = frame.getLeft();
            frameTop = frame.getTop();
            appliedDensity = density;
            appliedPanelHint = panelHint;
            rowExtra = extra;
            appliedMode = inspection.mode();
            supportsBlur = enabled;
            blurPx = blur;
            daylight = light;
            appliedStyle = style;
            pressEnabled = theme.press;
            backspaceIcon = icon;

            float radius = Math.min(10f * density, Math.min(w * 0.0275f, sheet * 0.11f));
            if ((!reflow || retryBlur) && blur > 0) {
                waitingForBackdrop = !Backdrop.available(frame);
                if (!waitingForBackdrop) {
                    backdrop = Backdrop.attach(frame, inset, radius, blur, this::onBlurFailure);
                }
            }
            boolean transmit = enabled && (style.blur == 0 || style.transparency == 0 || backdrop != null);

            if (richIsolated) {
                // 富媒体隔离模式：先还原上一层隐藏状态，再隔离新覆盖层并仅对底层背景层挂氛围毛玻璃。
                try {
                    frame.setRenderEffect(null);
                } catch (Throwable ignored) {
                }
                tools.stop();
                backspace.stop();
                bubbles.stop();
                material = null;
                surface.restore();
                plateTarget = inspection.backgroundLayer();
                appliedRichOverlay = inspection.richOverlay();
                surface.isolateRichOverlay(appliedRichOverlay, plateTarget);
                plateMaterial = programs.plate();
                int bgW = plateTarget.getWidth();
                int bgH = plateTarget.getHeight();
                resting = plateMaterial.resting(bgW, bgH, 0, radius, transmit, daylight, style);
                plateTarget.setRenderEffect(tiltX == baseX && tiltY == baseY
                        ? resting : plateMaterial.effect(tiltX, tiltY));
            } else {
                // 标准按键模式：恢复背景层与富媒体原背景，整板应用键帽玻璃着色器。
                clearPlateTarget();
                appliedRichOverlay = null;
                surface.restore();
                plateMaterial = null;
                material = programs.sheet();
                resting = material.resting(w, h, inset, radius, transmit, daylight, style, icon, extra, panelHint, -1f);
                frame.setRenderEffect(tiltX == baseX && tiltY == baseY
                        ? resting : material.effect(null, tiltX, tiltY));
                if (ordinary || PanelMotion.handwritingHeight(tall)) {
                    tools.start(frame);
                    tools.bindTrial(service);
                } else {
                    tools.stop();
                }
                if (cat != null) {
                    cat.setLight(daylight);
                } else if (showCat) {
                    cat = new CatOverlay();
                    cat.start(frame, inset, extra, daylight, new CatPage());
                }
                bubbles.start(root, frame, inset, daylight, style, ordinary && pressEnabled ? pulse : null,
                        style.gravityActive() ? flow : null, tiltX, tiltY, extra, cat);
                if (keepKeys) {
                    if (pulse.motion.active() || bite.motion.visible()) drawFrame(false);
                } else if (ordinary && icon && pressEnabled) {
                    backspace.start(inset, extra);
                } else {
                    backspace.stop();
                }
            }

            applied = true;
            drew = true;
            declined = false;
            failed = false;
            if (style.gravityActive()) flow.start();
            styles.report(new GlassStatus(
                    w, sheet,
                    backdrop != null ? GlassStatus.BLURRED : transmit ? GlassStatus.CLEAR : GlassStatus.SOLID,
                    ModuleIdentity.VERSION_CODE));
            Log.i(GlassHook.TAG, "glass " + w + "x" + sheet + " mode=" + appliedMode
                    + (backdrop != null ? " blur" : transmit ? " clear" : " solid"));
        } catch (Throwable e) {
            GlassHook.warn("render disabled", e);
            failed = true;
            programs.clear();
            stop();
        }
    }

    private void clearPlateTarget() {
        if (plateTarget != null) {
            try {
                plateTarget.setRenderEffect(null);
            } catch (Throwable ignored) {
            }
            plateTarget = null;
        }
    }

    private void decline() {
        if (!declined) declinedAt = SystemClock.elapsedRealtime();
        declined = true;
        failed = false;
        releaseMaterial();
    }

    private void onPanelSwitch() {
        flow.typing();
        backspace.cancel();
        if (cat != null) cat.cancel();
        if (pulse.motion.active()) pulse.cancel();
    }

    private void tiltFrame(float x, float y) {
        tiltX = appliedStyle.optics.horizontal(x);
        tiltY = appliedStyle.optics.vertical(y);
        drawFrame(true);
    }

    private void drawFrame(boolean moved) {
        if (closed) return;
        try {
            if (appliedMode == ImeSurface.Mode.RICH_ISOLATED) {
                if (plateMaterial == null || plateTarget == null) return;
                if (tiltX == appliedStyle.optics.horizontal(0)
                        && tiltY == appliedStyle.optics.vertical(0)) {
                    plateTarget.setRenderEffect(resting);
                } else {
                    plateTarget.setRenderEffect(plateMaterial.effect(tiltX, tiltY));
                }
                return;
            }
            if (material == null) return;
            if (!pulse.motion.active() && !bite.motion.visible()
                    && tiltX == appliedStyle.optics.horizontal(0)
                    && tiltY == appliedStyle.optics.vertical(0)) {
                material.setPress(null);
                material.setPose(null);
                frame.setRenderEffect(resting);
            } else {
                frame.setRenderEffect(material.effect(pulse.motion, tiltX, tiltY, bite.motion));
            }
            if (moved) bubbles.tilt(tiltX, tiltY);
            bubbles.deform(pulse.motion.depth);
        } catch (Throwable e) {
            GlassHook.warn("glass animation unavailable", e);
            flow.stop();
            material = null;
            plateMaterial = null;
            backspace.stop();
            programs.clear();
            bubbles.cancelPress();
            try {
                if (appliedMode == ImeSurface.Mode.RICH_ISOLATED && plateTarget != null) {
                    plateTarget.setRenderEffect(resting);
                } else {
                    frame.setRenderEffect(resting);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void resetPress() {
        material = null;
        plateMaterial = null;
        if (cat != null) {
            cat.stop();
            cat = null;
        }
        backspace.stop();
        try {
            bubbles.stop();
        } finally {
            if (applied) programs.resetMotion();
        }
    }

    private void releaseMaterial() {
        tools.stop();
        flow.stop();
        resetPress();
        clearPlateTarget();
        appliedRichOverlay = null;
        surface.restore();
        tiltX = tiltY = 0f;
        resting = null;
        if (applied) {
            applied = false;
            try {
                frame.setRenderEffect(null);
            } catch (Throwable ignored) {
            }
        }
        removeBackdrop();
    }

    private void removeBackdrop() {
        waitingForBackdrop = false;
        if (backdrop != null) {
            backdrop.remove();
            backdrop = null;
        }
    }

    void stop() {
        if (closed) return;
        closed = true;
        int left = GlassStatus.atEnd(failed, declined, drew, SystemClock.elapsedRealtime() - declinedAt);
        if (left >= 0) {
            styles.report(new GlassStatus(seenWidth, seenSheet, left, ModuleIdentity.VERSION_CODE));
        }
        styles.stop();
        frame.removeCallbacks(this);
        surface.clearWatch();
        if (layoutTree != null && layoutTree.isAlive()) {
            layoutTree.removeOnGlobalLayoutListener(this);
            layoutTree.removeOnPreDrawListener(this);
        }
        layoutTree = null;
        frame.removeOnAttachStateChangeListener(this);
        frame.removeOnLayoutChangeListener(this);
        try {
            if (listening) wm.removeCrossWindowBlurEnabledListener(changed);
        } catch (Throwable ignored) {
        }
        releaseMaterial();
    }
}
