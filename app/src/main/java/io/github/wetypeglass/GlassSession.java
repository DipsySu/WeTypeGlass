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

import io.github.libxposed.api.XposedInterface;

/**
 * 单次可见键盘会话（支持贴底竖屏/横屏键盘与悬浮小键盘）：
 * - 按键面板：整板应用键帽玻璃着色器（GlassMaterial）+ 气泡/自绘按压彩光 + 可选退格反馈 + 功能区双区同步；
 * - 表情/贴纸/剪贴板等富媒体面板：下沉挂载纯底板氛围毛玻璃（PlateMaterial），上层表情包 100% 原色输出；
 * - 悬浮模式自动启用四边全圆角毛玻璃，随拖动实时跟随。
 */
final class GlassSession implements Runnable, View.OnLayoutChangeListener,
        View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener,
        ViewTreeObserver.OnGlobalLayoutListener {
    final InputMethodService service;
    final View frame;
    private final boolean floating;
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
    private final PressPulse pulse = new PressPulse(() -> drawFrame(false));
    private final BackspacePulse bite;
    private final HostBridge hostBridge;
    private final GravityFlow flow;
    private float tiltX;
    private float tiltY;
    private float toolTransition;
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
    private int seenProbes;
    private int visibleTop = -1;
    private int width;
    private int height;
    private int top;
    private int left;
    private int frameTop;
    private int blurPx;
    private float appliedDensity;
    private boolean beforeDraw;
    private ViewTreeObserver layoutTree;
    private Backdrop backdrop;
    private final GlassPrograms programs;
    private final KeyBubbles bubbles;
    private final ToolPanel tools = new ToolPanel(this::onPanelSwitch, this::onToolTransition);
    private final boolean insets;

    GlassSession(InputMethodService ime, View view, EditorTone hint, boolean measured,
                 GlassPrograms programs, boolean floating,
                 XposedInterface xposed, Consumer<XposedInterface.HookHandle> onKeyHook) {
        service = ime;
        frame = view;
        this.floating = floating;
        this.programs = programs;
        bite = new BackspacePulse(frame, () -> drawFrame(false));
        hostBridge = new HostBridge(frame, xposed, onKeyHook, this::onHostSnapshotChanged);
        bubbles = new KeyBubbles(programs);
        flow = new GravityFlow(frame, this::tiltFrame);
        tone = hint;
        insets = measured;
        styles = new StyleReader(ime, xposed, style -> schedule());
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
        int hostSurfaceTone = ImeSurface.detectHostSurfaceTone(frame);
        if (editor == null) {
            return hostSurfaceTone != 0 ? hostSurfaceTone > 0 : systemLight;
        }
        if ("com.heytap.quicksearchbox".equals(editor.packageName)) return false;
        if (editor.privateImeOptions != null && ModuleIdentity.AUTHORITY.equals(editor.packageName + ".style")) {
            if ("wetypeglass.test.light".equals(editor.privateImeOptions)) return true;
            if ("wetypeglass.test.dark".equals(editor.privateImeOptions)) return false;
        }
        return tone.daylight(service, editor, hostSurfaceTone, systemLight);
    }

    void insetsChanged(int value) {
        if (floating || value == visibleTop) return;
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
        ImeSurface.Inspection next = surface.inspect(frame);
        if (next.mode() != appliedMode) {
            geometryChanged();
        } else if (next.mode() == ImeSurface.Mode.RICH_ISOLATED) {
            if (next.backgroundLayer() != plateTarget || next.richOverlay() != appliedRichOverlay) {
                geometryChanged();
            } else {
                surface.refreshRichContent(appliedRichOverlay);
            }
        }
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
            int inset = floating ? 0 : Math.max(0, visibleTop - pos[1]);
            int sheet = h - inset;
            seenWidth = w;
            seenSheet = sheet;
            if (!frame.isHardwareAccelerated()) {
                failed = true;
                releaseMaterial();
                return;
            }
            if (!floating && service.isFullscreenMode()) {
                decline();
                return;
            }
            float density = frame.getResources().getDisplayMetrics().density;
            if (floating) {
                // 悬浮窗口必须包含 ImeRootView 且具备键盘最小尺寸，避免误伤候选胶囊/提示浮窗。
                if (w < 180f * density || sheet < 120f * density
                        || ImeSurface.findImeRoot(frame, 0) == null) {
                    releaseMaterial();
                    return;
                }
            } else if (w < root.getWidth() * 0.84f || sheet < 95f * density
                    || sheet > root.getHeight() * 0.81f
                    || pos[1] + h < root.getHeight() * 0.78f) {
                if (insets && visibleTop < 0 && h > root.getHeight() * 0.81f) releaseMaterial();
                else decline();
                return;
            }

            // 探测当前是否处于表情/贴纸/剪贴板/跨设备截图预览等富媒体面板。
            ImeSurface.Inspection inspection = surface.inspect(frame);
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
            boolean icon = styles.backspaceIcon();
            GlassStyle selected = theme.forLight(light);
            boolean monetChanged = selected.gradient == GlassStyle.WALLPAPER
                    && GradientPalette.refreshMonet(service);
            if (selected != sourceStyle) {
                if (selected.optics.cycle() == DayCycle.AUTO && openedAt < 0) openedAt = DayCycle.localHour();
                sessionStyle = selected.atHour(openedAt);
                sourceStyle = selected;
            }
            GlassStyle style = sessionStyle;
            int blur = enabled && style.transparency > 0 ? Math.min(120, Math.round(style.blur * density)) : 0;
            boolean richIsolated = inspection.mode() == ImeSurface.Mode.RICH_ISOLATED;

            boolean sameSurface = applied && width == w && appliedDensity == density
                    && supportsBlur == enabled && blurPx == blur
                    && appliedMode == inspection.mode()
                    && (!richIsolated || (plateTarget == inspection.backgroundLayer()
                            && appliedRichOverlay == inspection.richOverlay()))
                    && (backdrop == null || backdrop.installedOn(frame));
            boolean sameBounds = height == h && top == inset && left == frame.getLeft() && frameTop == frame.getTop();
            boolean retryBlur = waitingForBackdrop && Backdrop.available(frame, floating);
            if (sameSurface && sameBounds && !retryBlur && !monetChanged && daylight == light
                    && style.equals(appliedStyle)
                    && pressEnabled == theme.press && backspaceIcon == icon) {
                if (richIsolated) surface.refreshRichContent(appliedRichOverlay);
                else tools.bindTrial(service);
                if (style.gravityActive() && (material != null || plateMaterial != null)) flow.start();
                return;
            }

            boolean reflow = sameSurface && (material != null || plateMaterial != null);
            float baseX = style.optics.horizontal(0);
            float baseY = style.optics.vertical(0);
            if (reflow) {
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
            if (!reflow || style.gravityActive() != appliedStyle.gravityActive()
                    || baseX != appliedStyle.optics.horizontal(0)
                    || baseY != appliedStyle.optics.vertical(0)) {
                if (reflow) flow.stop();
                tiltX = baseX;
                tiltY = baseY;
            }

            width = w;
            height = h;
            top = inset;
            left = frame.getLeft();
            frameTop = frame.getTop();
            appliedDensity = density;
            appliedMode = inspection.mode();
            supportsBlur = enabled;
            blurPx = blur;
            daylight = light;
            appliedStyle = style;
            pressEnabled = theme.press;
            backspaceIcon = icon;

            float radius = floating
                    ? Math.min(18f * density, Math.min(w * 0.055f, sheet * 0.11f))
                    : Math.min(10f * density, Math.min(w * 0.0275f, sheet * 0.11f));
            if ((!reflow || retryBlur) && blur > 0) {
                waitingForBackdrop = !Backdrop.available(frame, floating);
                if (!waitingForBackdrop) {
                    backdrop = Backdrop.attach(frame, inset, radius, blur, floating, this::onBlurFailure);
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
                hostBridge.stop();
                bubbles.stop();
                material = null;
                surface.restore();
                plateTarget = inspection.backgroundLayer();
                appliedRichOverlay = inspection.richOverlay();
                surface.isolateRichOverlay(appliedRichOverlay, plateTarget);
                plateMaterial = programs.plate();
                int bgW = plateTarget.getWidth();
                int bgH = plateTarget.getHeight();
                resting = plateMaterial.resting(bgW, bgH, 0, radius, transmit, daylight, style, floating);
                plateTarget.setRenderEffect(tiltX == baseX && tiltY == baseY
                        ? resting : plateMaterial.effect(tiltX, tiltY));
            } else {
                // 标准按键模式：恢复背景层与富媒体原背景，整板应用键帽玻璃着色器。
                clearPlateTarget();
                appliedRichOverlay = null;
                surface.restore();
                plateMaterial = null;
                material = programs.sheet();
                toolTransition = 0f;
                bubbles.start(root, frame, inset, daylight, style, pressEnabled ? pulse : null,
                        style.gravityActive() ? flow : null, tiltX, tiltY);
                if (!floating) {
                    tools.start(frame);
                    tools.bindTrial(service);
                } else {
                    tools.stop();
                }
                hostBridge.start(root, inset, pressEnabled ? pulse : null,
                        icon && pressEnabled ? bite : null,
                        style.gravityActive() ? flow : null, icon);
                HostBridge.Snapshot snap = hostBridge.snapshot();
                material.setKeyLayout(snap.keys(), w, sheet, snap.toolClipLeft(), snap.toolClipRight(), snap.hash());
                resting = material.resting(w, h, inset, radius, transmit, daylight, style, icon, floating);
                frame.setRenderEffect(tiltX == baseX && tiltY == baseY
                        ? resting : material.effect(null, tiltX, tiltY));
            }

            applied = true;
            drew = true;
            declined = false;
            failed = false;
            if (style.gravityActive()) flow.start();
            if (!floating) {
                reportCurrentStatus(w, sheet, transmit);
            }
            Log.i(GlassHook.TAG, (floating ? "floating " : "glass ") + w + "x" + sheet + " mode=" + appliedMode
                    + " keys=" + hostBridge.snapshot().keys().size()
                    + " probes=0x" + Integer.toHexString(hostBridge.snapshot().probeFlags())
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
        hostBridge.cancel();
        if (pulse.motion.active()) pulse.cancel();
    }

    private void onHostSnapshotChanged() {
        if (closed || !applied || appliedMode != ImeSurface.Mode.KEYS || material == null) return;
        HostBridge.Snapshot snap = hostBridge.snapshot();
        int sheet = height - top;
        boolean layoutChanged = material.setKeyLayout(
                snap.keys(), width, sheet, snap.toolClipLeft(), snap.toolClipRight(), snap.hash());
        if (layoutChanged) {
            RenderEffect updated = material.refreshResting();
            if (updated != null) resting = updated;
            drawFrame(false);
        }
        if (!floating) {
            boolean transmit = supportsBlur && (appliedStyle.blur == 0 || appliedStyle.transparency == 0 || backdrop != null);
            reportCurrentStatus(width, sheet, transmit);
        }
    }

    private void reportCurrentStatus(int w, int sheet, boolean transmit) {
        HostBridge.Snapshot snap = hostBridge.snapshot();
        seenProbes |= snap.probeFlags();
        if (snap.hasKeyboardKeys()) seenProbes |= GlassStatus.PROBE_ADAPTIVE_SKIN;
        if (bubbles.seenBubble()) seenProbes |= GlassStatus.PROBE_BUBBLE;
        styles.report(new GlassStatus(
                w, sheet,
                backdrop != null ? GlassStatus.BLURRED : transmit ? GlassStatus.CLEAR : GlassStatus.SOLID,
                ModuleIdentity.VERSION_CODE, seenProbes));
    }

    private void onToolTransition(int state) {
        float next = state;
        if (toolTransition == next) return;
        toolTransition = next;
        if (material != null && !closed && appliedMode == ImeSurface.Mode.KEYS) {
            material.setToolTransition(next);
            drawFrame(false);
        }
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
            if (!pulse.motion.active() && !bite.motion.visible() && toolTransition == 0f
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
            hostBridge.stop();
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
        toolTransition = 0f;
        hostBridge.stop();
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
        waitingForBackdrop = false;
        if (applied) {
            applied = false;
            try {
                frame.setRenderEffect(null);
            } catch (Throwable ignored) {
            }
        }
        if (backdrop != null) {
            backdrop.remove();
            backdrop = null;
        }
    }

    void stop() {
        if (closed) return;
        closed = true;
        if (!floating) {
            int left = GlassStatus.atEnd(failed, declined, drew, SystemClock.elapsedRealtime() - declinedAt);
            if (left >= 0) {
                styles.report(new GlassStatus(seenWidth, seenSheet, left, ModuleIdentity.VERSION_CODE));
            }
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
