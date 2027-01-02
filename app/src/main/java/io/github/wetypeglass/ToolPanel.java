package io.github.wetypeglass;

import android.inputmethodservice.InputMethodService;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/** Project a verified three-layer handoff. Keep version-specific hooks on WeType 60201. */
final class ToolPanel implements ViewTreeObserver.OnPreDrawListener, ViewTreeObserver.OnGlobalLayoutListener {
    private final TryoutPanel.Watcher tryout = new TryoutPanel.Watcher(() -> outgoingHeader(true));
    private final PanelMotion motion = new PanelMotion();
    private static final String KEYBOARD_PREFIX = "com.tencent.wetype.plugin.hld.keyboard.";
    private boolean verified;
    private final RecorderIcon recorder = new RecorderIcon();
    private final Runnable onSwitch;
    private View frame, lastGrid, lastScrim, lastKeys;
    private FrameLayout pages;
    private ViewGroup toolbar;
    private int toolbarId, alignedEditorWidth;
    private boolean sawToolsHeader;
    private ViewTreeObserver observer;

    ToolPanel(Runnable onSwitch) { this.onSwitch = onSwitch; }

    // Called on layout and style updates. Reuse the page container
    // when possible. No keyboard text, key objects or list items are needed.
    float rowExtra(View sheet, int visibleHeight, int left, int top, int[] location) {
        int width = sheet.getWidth();
        if (width <= 0 || !KeyboardRows.adjustable(visibleHeight*1272f/width)
                || !KeyBubbles.knownHost(sheet)) return 0f;
        try {
            FrameLayout group = pages;
            if (group == null || frame != sheet || !group.isAttachedToWindow()) {
                int id = sheet.getResources().getIdentifier("rl","id","com.tencent.wetype");
                if (id == 0 || !(sheet.findViewById(id) instanceof FrameLayout found)) return 0f;
                group = found;
            }
            if (!group.isShown() || group.getWidth() != width) return 0f;
            group.getLocationInWindow(location);
            if (location[0] != left) return 0f;
            return KeyboardRows.extra(width,visibleHeight,location[1]-top,group.getHeight());
        } catch (RuntimeException unsupported) { return 0f; }
    }

    void start(View frame) {
        if (observer != null) return;
        try {
            FrameLayout group = findPagesContainer(frame);
            if (group == null) return;
            verified = KeyBubbles.knownHost(frame);
            this.frame = frame;
            pages = group;
            observer = frame.getViewTreeObserver();
            toolbarId = verified ? frame.getResources().getIdentifier("lg", "id", "com.tencent.wetype") : 0;
            if (toolbarId != 0) {
                observer.addOnGlobalLayoutListener(this);
                onGlobalLayout();
            }
            observer.addOnPreDrawListener(this);
            if (verified) recorder.start(group);
        } catch (Throwable e) {
            GlassHook.warn("tool transition unavailable",e);
            stop();
        }
    }

    // The candidate strip can be inflated or replaced independently of #rl.
    // Recheck only on a host layout when the last verified row is missing.
    @Override public void onGlobalLayout() {
        if (toolbarId == 0 || (toolbar != null && toolbar.isAttachedToWindow()
                && toolbar.getParent() != null)) return;
        toolbar = null;
        alignedEditorWidth = 0;
        sawToolsHeader = false;
        try {
            if (frame.findViewById(toolbarId) instanceof ViewGroup row && row.isAttachedToWindow()
                    && row.getClass().getName().equals("androidx.recyclerview.widget.RecyclerView")
                    && row.getParent() instanceof View parent && parent.getClass().getName().equals(
                            "com.tencent.wetype.plugin.hld.candidate.ImeCandidateView")) toolbar = row;
        } catch (RuntimeException ignored) { /* keep the host's header unchanged */ }
    }

    private static FrameLayout findPagesContainer(View frame) {
        int id = frame.getResources().getIdentifier("rl", "id", "com.tencent.wetype");
        if (id != 0 && frame.findViewById(id) instanceof FrameLayout known) {
            return known;
        }
        return findByStructure(frame, 0);
    }

    private static FrameLayout findByStructure(View view, int depth) {
        if (depth > 5 || !(view instanceof ViewGroup group)) return null;
        if (view instanceof FrameLayout fl && fl.getChildCount() >= 1 && fl.getChildCount() <= 3) {
            View first = fl.getChildAt(0);
            if (first instanceof FrameLayout inner && inner.getChildCount() == 1
                    && inner.getChildAt(0).getClass().getName().startsWith(KEYBOARD_PREFIX)) {
                return fl;
            }
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            FrameLayout hit = findByStructure(group.getChildAt(i), depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    void bindTrial(InputMethodService service) {
        if (verified && pages != null) tryout.bind(service);
    }

    /** The two pages have different paint signals. A number pad is neither. */
    boolean fullLetterPage() {
        View keys = catKeyboard();
        return keys != null && KeyboardRows.qwerty(keys.getClass().getName());
    }

    View nineKeyPage() {
        View keys = catKeyboard();
        return keys != null && KeyboardRows.pinyinNine(keys.getClass().getName()) ? keys : null;
    }

    View catKeyboard() {
        if (!verified || pages == null || !pages.isShown() || pages.getAlpha() != 1f
                || pages.getWidth() != frame.getWidth() || selectionVisible()) return null;
        View found = null;
        for (int i = 0; i < pages.getChildCount(); i++) {
            View layer = pages.getChildAt(i);
            if (layer.getVisibility() != View.VISIBLE || layer.getAlpha() == 0f) continue;
            if (found != null || layer.getAlpha() != 1f || layer.getTranslationX() != 0f
                    || layer.getTranslationY() != 0f
                    || !(layer instanceof ViewGroup group) || group.getChildCount() != 1) return null;
            View keys = group.getChildAt(0);
            if (!keys.isShown() || keys.getWidth() != frame.getWidth() || keys.getHeight() <= 0
                    || keys.getAlpha() != 1f || keys.getTranslationX() != 0f
                    || keys.getTranslationY() != 0f) return null;
            String name = keys.getClass().getName();
            if (!KeyboardRows.qwerty(name) && !KeyboardRows.pinyinNine(name)) return null;
            found = keys;
        }
        return found;
    }

    // The overlay sits above decor children. Step aside while the user picks
    // a symbol or a delete action. A single-letter bubble (A extends D) is
    // deliberately allowed so ordinary presses still animate a paw.
    private boolean selectionVisible() {
        if (!(frame.getRootView() instanceof ViewGroup decor)) return false;
        for (int i = decor.getChildCount() - 1; i >= 0; --i) {
            View child = decor.getChildAt(i);
            String name = child.getClass().getName();
            if (("com.tencent.wetype.plugin.hld.floatview.D".equals(name)
                    || "com.tencent.wetype.plugin.hld.floatview.g".equals(name))
                    && child.isShown() && child.getAlpha() > 0f
                    && child.getWidth() > 0 && child.getHeight() > 0) return true;
        }
        return false;
    }

    boolean catTucked() { return !outgoingHeader(true); }

    private void finishToolbarEdit() {
        ViewGroup row = toolbar;
        if (row == null) return;
        int width = row.getWidth(), sheet = pages.getWidth();
        if (width > sheet*0.8f && sheet > 0) {
            alignedEditorWidth = row.isShown() && !row.canScrollHorizontally(-1) ? width : 0;
            return;
        }
        if (alignedEditorWidth == 0) return;
        int previous = alignedEditorWidth;
        alignedEditorWidth = 0;
        if (!row.isShown() || row.getLayoutDirection() != View.LAYOUT_DIRECTION_LTR
                || row.getChildCount() != 7 || !row.canScrollHorizontally(-1)) return;
        View first = row.getChildAt(6);
        int delta = PanelMotion.toolbarScroll(sheet,previous,width,row.getHeight(),
                row.getChildCount(),first.getWidth(),row.getPaddingLeft(),first.getLeft());
        // Move the actual list once, before it is drawn. Hit targets and
        // artwork stay together. Do not replace the host's scroll listener.
        if (delta != 0) row.scrollBy(delta,0);
    }

    private boolean outgoingHeader(boolean opening) {
        if (toolbar == null || !(toolbar.getParent() instanceof ViewGroup bar)
                || bar.getWidth()!=pages.getWidth() || !bar.isShown() || bar.getAlpha()!=1f) return false;
        ViewGroup visible = null;
        for (int i=0; i<bar.getChildCount(); i++) {
            if (!(bar.getChildAt(i) instanceof ViewGroup row) || row.getVisibility()!=View.VISIBLE
                    || !row.getClass().getName().equals("androidx.recyclerview.widget.RecyclerView")) continue;
            if (visible != null || row.getAlpha()!=1f) return false;
            visible = row;
        }
        if (visible == null || (visible==toolbar)!=opening || visible.getChildCount()<2) return false;
        return PanelMotion.outgoingHeader(opening,pages.getWidth(),visible.getWidth(),visible.getHeight(),
                visible.getChildCount(),visible.getChildAt(0).getWidth(),visible.getChildAt(1).getWidth());
    }

    private int referenceHeight(FrameLayout grid, FrameLayout keys) {
        if (grid.getChildCount() != 1 || keys.getChildCount() != 1) return 0;
        String gridName = grid.getChildAt(0).getClass().getName();
        String keysName = keys.getChildAt(0).getClass().getName();
        if (verified) {
            return PanelMotion.referenceHeight(gridName, keysName, pages.getWidth(), pages.getHeight());
        }
        return gridName.startsWith(KEYBOARD_PREFIX) && keysName.startsWith(KEYBOARD_PREFIX)
                && !gridName.equals(keysName) ? pages.getHeight() : 0;
    }

    @Override public boolean onPreDraw() {
        try {
            if (pages == null) return true;
            if (!pages.isAttachedToWindow()) {
                View root = frame;
                stop();
                if (root != null && root.isAttachedToWindow()) start(root);
                return true;
            }
            tryout.update(pages);
            finishToolbarEdit();
            int travelHeight;
            if (pages.getChildCount() != 3
                    || pages.getChildAt(1).getVisibility() != View.VISIBLE
                    || pages.getChildAt(1).getClass() != View.class
                    || !(pages.getChildAt(0) instanceof FrameLayout grid)
                    || !(pages.getChildAt(2) instanceof FrameLayout keys)
                    || grid.getVisibility() != View.VISIBLE || keys.getVisibility() != View.VISIBLE
                    || (travelHeight = referenceHeight(grid,keys)) == 0) {
                clear();
                return true;
            }
            View scrim = pages.getChildAt(1);
            if (grid != lastGrid || keys != lastKeys || scrim != lastScrim) {
                clear();
                // The first traversal can see an inflated but unmeasured
                // settings grid. Keep the outgoing surface until both pages
                // have content to draw, without scheduling another frame.
                if (!ready(grid) || !ready(keys)) return true;
                lastGrid = grid;
                lastScrim = scrim;
                lastKeys = keys;
            }
            // The shader sees the composited pixels. Blending two pages and a
            // scrim before shading turns faded lettering into bright key faces.
            // Project only the validated three-layer transition.
            // On a quick second tap the host can keep the same three views.
            // Only a proven tools -> keyboard header change at the host's
            // exact rest position distinguishes this from a repeated draw.
            if (sawToolsHeader && grid.getAlpha() == 1f && grid.getTranslationY() == 0f
                    && keys.getAlpha() == 0f && scrim.getAlpha() == 0f && outgoingHeader(true)) {
                motion.reset();
                sawToolsHeader = false;
            }
            int previous = motion.direction();
            int direction = motion.sample(grid.getAlpha(),scrim.getAlpha(),keys.getAlpha(),
                    grid.getTranslationY(),travelHeight,verified ? pages.getWidth() : 0);
            // A rejected blend also invalidates the previous header observation.
            if (motion.originalGrid() < 0f) sawToolsHeader = false;
            if (direction != 0) {
                boolean opening = direction > 0;
                if (direction != previous) onSwitch.run();
                // A single host frame can have multiple pre-draw passes.
                // Leave the native opaque endpoint in place while its header
                // is still visible. The first movement always releases it.
                if (grid.getAlpha() == (opening ? 0f : 1f) && outgoingHeader(opening)) return true;
                if (!opening) sawToolsHeader = false;
                else {
                    if (!sawToolsHeader) sawToolsHeader = outgoingHeader(false);
                    grid.setTranslationY(motion.offset());
                }
                grid.setAlpha(opening ? 1f : 0f);
                scrim.setAlpha(opening ? 0f : 1f);
                keys.setAlpha(opening ? 0f : 1f);
            }
        } catch (Throwable e) {
            GlassHook.warn("tool transition disabled",e);
            stop();
        }
        return true;
    }

    private static boolean ready(FrameLayout page) {
        View child = page.getChildAt(0);
        return page.getWidth() > 0 && page.getHeight() > 0
                && child.getWidth() > 0 && child.getHeight() > 0 && child.getVisibility() == View.VISIBLE;
    }

    // Restore an interrupted frame only if the same host views still carry
    // exactly our output. Never overwrite a finished or replaced animation.
    private void clear() {
        sawToolsHeader = false;
        if (lastGrid == null) return;
        if (lastGrid.isShown() && lastScrim.isShown() && lastKeys.isShown()
                && motion.owns(lastGrid.getAlpha(),lastScrim.getAlpha(),lastKeys.getAlpha(),
                        lastGrid.getTranslationY())) {
            lastGrid.setTranslationY(motion.originalY());
            lastGrid.setAlpha(motion.originalGrid());
            lastScrim.setAlpha(1f-motion.originalGrid());
            lastKeys.setAlpha(1f-motion.originalGrid());
        }
        lastGrid = lastKeys = lastScrim = null;
        motion.reset();
    }

    void stop() {
        recorder.stop();
        if (observer != null && observer.isAlive()) {
            observer.removeOnPreDrawListener(this);
            if (toolbarId != 0) observer.removeOnGlobalLayoutListener(this);
        }
        tryout.stop();
        observer = null;
        frame = null;
        pages = null;
        toolbar = null;
        toolbarId = 0;
        alignedEditorWidth = 0;
        verified = false;
        clear();
    }
}
