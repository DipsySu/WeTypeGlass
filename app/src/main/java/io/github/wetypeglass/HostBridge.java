package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 统一的动态宿主桥接层（零版本锁、零混淆名硬编码）：
 * 1. 动态发现可见自绘键盘的键集合与精确绘制 Rect，以及顶栏工具按钮 Rect，供着色器查找图与退格图标定位；
 * 2. 观察键对象的绘制状态切换（normal <-> press），驱动全布局（竖屏/横屏/悬浮/九宫格/数字/符号/数字顶行）
 *    的按压下沉回弹、彩光余晖与退格吃豆人动效；
 * 3. 绝不拦截触摸分发、绝不读取或修改输入文字与按键事件。
 */
final class HostBridge implements ViewTreeObserver.OnPreDrawListener {
    static final int PROBE_KEY_MAP = GlassStatus.PROBE_KEY_MAP;
    static final int PROBE_PRESS_HOOK = GlassStatus.PROBE_PRESS_HOOK;
    static final int PROBE_DELETE_KEY = GlassStatus.PROBE_DELETE_KEY;
    static final int PROBE_TOOLBAR = GlassStatus.PROBE_TOOLBAR;
    static final int PROBE_BUBBLE = GlassStatus.PROBE_BUBBLE;
    static final int PROBE_ADAPTIVE_SKIN = GlassStatus.PROBE_ADAPTIVE_SKIN;

    record Snapshot(List<KeySpec> keys, KeySpec deleteKey, long hash, int probeFlags,
                    boolean hasKeyboardKeys, boolean hasToolbarKeys) {
        static final Snapshot EMPTY = new Snapshot(Collections.emptyList(), null, 0L, 0, false, false);
    }

    private static final Map<Class<?>, SelfDrawSchema> SCHEMAS = new ConcurrentHashMap<>();
    private static final Set<Class<?>> HOOKED_KEY_CLASSES = ConcurrentHashMap.newKeySet();
    private static volatile HostBridge active;

    private final View frame;
    private final int[] framePos = new int[2];
    private final int[] viewPos = new int[2];
    private final Runnable onSnapshotChanged;

    private ViewGroup decor;
    private ViewTreeObserver tree;
    private PressPulse pulse;
    private BackspacePulse bite;
    private GravityFlow flow;
    private boolean backspaceIconEnabled;
    private boolean useSheetPixels;
    private int inset;

    private View currentKeyboard;
    private SelfDrawSchema currentSchema;
    private Object deleteKeyObject;
    private Object anchorKeyObject;
    private Object pressedKeyObject;
    private ViewGroup toolbarScroller;
    private boolean deleteHeld;
    private boolean lastHeaderCandidateMode;
    private boolean lastToolbarScrollerShown;
    private int lastToolbarChildCount;
    private int lastToolbarFirstLeft;
    private int lastToolbarLastLeft;
    private int lastSheetW;
    private int lastSheetH;
    private int lastKbW;
    private int lastKbH;
    private int lastKbDy;
    private int lastAnchorBottom;
    private int lastAnchorRight;
    private Snapshot snapshot = Snapshot.EMPTY;

    HostBridge(View frame, Runnable onSnapshotChanged) {
        this.frame = frame;
        this.onSnapshotChanged = onSnapshotChanged;
    }

    Snapshot snapshot() {
        return snapshot;
    }

    void start(View root, int inset, PressPulse pulse, BackspacePulse bite, GravityFlow flow,
               boolean backspaceIconEnabled, boolean useSheetPixels) {
        stop();
        if (!(root instanceof ViewGroup group)) return;
        this.decor = group;
        this.inset = inset;
        this.pulse = pulse;
        this.bite = bite;
        this.flow = flow;
        this.backspaceIconEnabled = backspaceIconEnabled;
        this.useSheetPixels = useSheetPixels;
        active = this;
        tree = frame.getViewTreeObserver();
        tree.addOnPreDrawListener(this);
        refreshSnapshot(false);
    }

    /** 立即同步采集一次宿主可见键帽与顶栏按钮快照。 */
    Snapshot refreshSnapshot(boolean notifyIfChanged) {
        int sheetW = frame.getWidth();
        int sheetH = frame.getHeight() - inset;
        if (sheetW <= 0 || sheetH <= 0 || !frame.isAttachedToWindow()) {
            return updateSnapshot(Snapshot.EMPTY, notifyIfChanged);
        }
        frame.getLocationInWindow(framePos);
        int originLeft = framePos[0];
        int originTop = framePos[1] + inset;

        View kb = findVisibleSelfDrawKeyboard(frame, sheetW, sheetH);
        SelfDrawSchema schema = null;
        if (kb != null) {
            schema = resolveSchema(kb);
            if (schema != null) ensureKeyClassHooked(schema);
        }
        currentKeyboard = kb;
        currentSchema = schema;
        deleteKeyObject = null;
        anchorKeyObject = null;
        lastSheetW = sheetW;
        lastSheetH = sheetH;
        lastKbW = kb == null ? 0 : kb.getWidth();
        lastKbH = kb == null ? 0 : kb.getHeight();
        lastKbDy = 0;
        lastAnchorBottom = 0;
        lastAnchorRight = 0;

        List<KeySpec> collected = new ArrayList<>(48);
        KeySpec deleteSpec = null;
        int flags = 0;
        boolean hasKbKeys = false;
        int kbTopInSheet = sheetH;

        if (kb != null && schema != null) {
            kb.getLocationInWindow(viewPos);
            int dx = viewPos[0] - originLeft;
            int dy = viewPos[1] - originTop;
            lastKbDy = dy;
            kbTopInSheet = dy;
            float scaleX = kb.getScaleX() > 0.1f ? kb.getScaleX() : 1f;
            float scaleY = kb.getScaleY() > 0.1f ? kb.getScaleY() : 1f;
            Object actionObj = schema.readActionButton(kb);
            Map<String, Object> visibleKeys = schema.readVisibleKeys(kb, kb.getWidth(), kb.getHeight());
            int maxBottomRaw = -1;
            for (Map.Entry<String, Object> entry : visibleKeys.entrySet()) {
                String id = entry.getKey();
                Object keyObj = entry.getValue();
                Rect r = schema.readDrawRect(keyObj);
                if (r == null) continue;
                int l = dx + Math.round(r.left * scaleX);
                int t = dy + Math.round(r.top * scaleY);
                int ri = dx + Math.round(r.right * scaleX);
                int b = dy + Math.round(r.bottom * scaleY);
                if (ri <= 0 || b <= 0 || l >= sheetW || t >= sheetH) continue;
                l = Math.max(0, l);
                t = Math.max(0, t);
                ri = Math.min(sheetW, ri);
                b = Math.min(sheetH, b);
                if (ri - l <= 4 || b - t <= 4) continue;
                boolean isAction = keyObj == actionObj;
                Integer dataType = schema.readKeyType(keyObj);
                int kind = KeySpec.classifyKey(id, dataType, isAction, ri - l, b - t, kb.getWidth());
                // 跳过跨三行的超长左侧标点滑动列表的按压动画，保留其玻璃键帽渲染。
                boolean pressable = (b - t) < sheetH * 0.36f;
                KeySpec spec = new KeySpec(l, t, ri, b, kind, id, pressable);
                collected.add(spec);
                if (r.bottom > maxBottomRaw) {
                    maxBottomRaw = r.bottom;
                    anchorKeyObject = keyObj;
                    lastAnchorBottom = r.bottom;
                    lastAnchorRight = r.right;
                }
                if (kind == KeySpec.KIND_DELETE) {
                    deleteSpec = spec;
                    deleteKeyObject = keyObj;
                }
            }
            if (collected.size() >= 6) {
                hasKbKeys = true;
                flags |= PROBE_KEY_MAP;
                if (HOOKED_KEY_CLASSES.contains(schema.keyClass)) flags |= PROBE_PRESS_HOOK;
                if (deleteSpec != null) flags |= PROBE_DELETE_KEY;
            }
        }

        boolean hasToolbarKeys = false;
        toolbarScroller = null;
        lastHeaderCandidateMode = false;
        lastToolbarScrollerShown = false;
        lastToolbarChildCount = 0;
        lastToolbarFirstLeft = Integer.MIN_VALUE;
        lastToolbarLastLeft = Integer.MIN_VALUE;

        // 仅在主键盘可见且顶栏非选词/文本态时采集工具按钮；选词态与展开候选页彻底跳过 KIND_TOOL，防止误采候选词变黑。
        if (hasKbKeys && kbTopInSheet > 24) {
            int maxHeaderY = Math.min(kbTopInSheet + 10, Math.round(frame.getHeight() * 0.30f));
            lastHeaderCandidateMode = isHeaderInCandidateMode(frame, originLeft, originTop, sheetW, maxHeaderY);
            if (!lastHeaderCandidateMode) {
                int before = collected.size();
                collectToolbarButtons(frame, originLeft, originTop, sheetW, maxHeaderY, collected);
                if (collected.size() > before) {
                    hasToolbarKeys = true;
                    flags |= PROBE_TOOLBAR;
                }
                captureToolbarScrollState();
            }
        }

        long hash = KeySpec.layoutHash(collected, sheetW, sheetH);
        Snapshot next = new Snapshot(
                Collections.unmodifiableList(collected), deleteSpec, hash, flags, hasKbKeys, hasToolbarKeys);
        return updateSnapshot(next, notifyIfChanged);
    }

    private Snapshot updateSnapshot(Snapshot next, boolean notifyIfChanged) {
        boolean changed = snapshot.hash != next.hash || snapshot.probeFlags != next.probeFlags;
        snapshot = next;
        if (changed && notifyIfChanged && onSnapshotChanged != null) {
            onSnapshotChanged.run();
        }
        return next;
    }

    private static SelfDrawSchema resolveSchema(View kb) {
        Class<?> cls = kb.getClass();
        SelfDrawSchema cached = SCHEMAS.get(cls);
        if (cached != null) return cached;
        SelfDrawSchema discovered = SelfDrawSchema.discover(kb, kb.getWidth(), kb.getHeight());
        if (discovered != null) SCHEMAS.put(cls, discovered);
        return discovered;
    }

    private static void ensureKeyClassHooked(SelfDrawSchema schema) {
        if (schema.stateField == null || schema.paintSetters.isEmpty()) return;
        if (!HOOKED_KEY_CLASSES.add(schema.keyClass)) return;
        boolean hookedAny = false;
        for (Method setter : schema.paintSetters) {
            try {
                XposedBridge.hookMethod(setter, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.hasThrowable() || param.thisObject == null) return;
                        HostBridge current = active;
                        if (current != null) current.onKeyStateUpdated(param.thisObject);
                    }
                });
                hookedAny = true;
            } catch (Throwable ignored) {
            }
        }
        if (!hookedAny) HOOKED_KEY_CLASSES.remove(schema.keyClass);
    }

    private void onKeyStateUpdated(Object keyObj) {
        SelfDrawSchema schema = currentSchema;
        View kb = currentKeyboard;
        if (schema == null || kb == null || !schema.keyClass.isInstance(keyObj)) return;
        if (!frame.isShown() || !kb.isShown() || !ValueAnimator.areAnimatorsEnabled()) return;
        try {
            boolean pressed = schema.isPressed(keyObj);
            if (keyObj == deleteKeyObject && backspaceIconEnabled && bite != null) {
                if (deleteHeld != pressed) {
                    deleteHeld = pressed;
                    bite.pressed(deleteHeld);
                }
            }
            if (pulse == null) return;
            if (pressed) {
                Rect box = schema.readDrawRect(keyObj);
                if (!SelfDrawSchema.isValidKeyRect(box, kb.getWidth(), kb.getHeight())) return;
                int sheetW = frame.getWidth();
                int sheetH = frame.getHeight() - inset;
                if (sheetW <= 0 || sheetH <= 0) return;
                // 跳过三行高的左侧标点滚动条，仅对单行/双行键帽触发下压回弹。
                if (box.height() > sheetH * 0.36f) return;
                frame.getLocationInWindow(framePos);
                kb.getLocationInWindow(viewPos);
                float px = viewPos[0] - framePos[0] + box.exactCenterX();
                float py = viewPos[1] - (framePos[1] + inset) + box.exactCenterY();
                if (py < 0f || py > sheetH) return;
                pressedKeyObject = keyObj;
                if (flow != null) flow.typing();
                if (useSheetPixels) {
                    pulse.down(px, py);
                } else {
                    float scale = 1272f / sheetW;
                    pulse.down(px * scale, py * scale);
                }
            } else if (keyObj == pressedKeyObject) {
                pressedKeyObject = null;
                if (flow != null) flow.typing();
                pulse.up();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean onPreDraw() {
        try {
            if (!frame.isAttachedToWindow()) {
                stop();
                return true;
            }
            if (frame.isShown()) {
                int sheetW = frame.getWidth();
                int sheetH = frame.getHeight() - inset;
                View kb = findVisibleSelfDrawKeyboard(frame, sheetW, sheetH);
                if (needsSnapshotRefresh(kb, sheetW, sheetH)) {
                    refreshSnapshot(true);
                }
                if (deleteKeyObject != null && currentSchema != null && backspaceIconEnabled && bite != null) {
                    boolean nextHeld = currentSchema.isPressed(deleteKeyObject);
                    if (nextHeld != deleteHeld) {
                        deleteHeld = nextHeld;
                        bite.pressed(deleteHeld);
                    }
                    if (!ValueAnimator.areAnimatorsEnabled()) {
                        deleteHeld = false;
                        bite.cancel();
                    } else if (deleteHeld) {
                        probeClearAllHint();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    /** O(1) 布局与顶栏滚动脏检查：捕获高度变化、锚点键变更、选词态切换与工具栏横向滑动。 */
    private boolean needsSnapshotRefresh(View kb, int sheetW, int sheetH) {
        if (kb != currentKeyboard || sheetW != lastSheetW || sheetH != lastSheetH) return true;
        if (kb == null) return false;
        if (snapshot.keys.isEmpty() || kb.getWidth() != lastKbW || kb.getHeight() != lastKbH) return true;
        frame.getLocationInWindow(framePos);
        kb.getLocationInWindow(viewPos);
        int dy = viewPos[1] - (framePos[1] + inset);
        if (dy != lastKbDy) return true;
        if (anchorKeyObject != null && currentSchema != null) {
            Rect r = currentSchema.readDrawRect(anchorKeyObject);
            if (r == null || r.bottom != lastAnchorBottom || r.right != lastAnchorRight) return true;
        }
        if (dy > 24) {
            int maxHeaderY = Math.min(dy + 10, Math.round(frame.getHeight() * 0.30f));
            boolean candNow = isHeaderInCandidateMode(frame, framePos[0], framePos[1] + inset, sheetW, maxHeaderY);
            if (candNow != lastHeaderCandidateMode) return true;
            if (!candNow) {
                if (toolbarScroller != null) {
                    boolean shown = toolbarScroller.isShown() && toolbarScroller.isAttachedToWindow();
                    if (shown != lastToolbarScrollerShown) return true;
                    if (shown) {
                        int count = toolbarScroller.getChildCount();
                        if (count != lastToolbarChildCount) return true;
                        if (count > 0) {
                            int firstL = toolbarScroller.getChildAt(0).getLeft();
                            int lastL = toolbarScroller.getChildAt(count - 1).getLeft();
                            if (firstL != lastToolbarFirstLeft || lastL != lastToolbarLastLeft) return true;
                        }
                    }
                } else if (!snapshot.hasToolbarKeys) {
                    // 此前未找到工具栏滚动容器时，检测顶栏是否新出现了工具栏容器。
                    ViewGroup found = findToolbarScroller(frame, framePos[0], framePos[1] + inset, sheetW, maxHeaderY, 0);
                    if (found != null) return true;
                }
            }
        }
        return false;
    }

    private void captureToolbarScrollState() {
        if (toolbarScroller == null) {
            lastToolbarScrollerShown = false;
            lastToolbarChildCount = 0;
            lastToolbarFirstLeft = Integer.MIN_VALUE;
            lastToolbarLastLeft = Integer.MIN_VALUE;
            return;
        }
        lastToolbarScrollerShown = toolbarScroller.isShown() && toolbarScroller.isAttachedToWindow();
        lastToolbarChildCount = toolbarScroller.getChildCount();
        if (lastToolbarChildCount > 0) {
            lastToolbarFirstLeft = toolbarScroller.getChildAt(0).getLeft();
            lastToolbarLastLeft = toolbarScroller.getChildAt(lastToolbarChildCount - 1).getLeft();
        } else {
            lastToolbarFirstLeft = Integer.MIN_VALUE;
            lastToolbarLastLeft = Integer.MIN_VALUE;
        }
    }

    /**
     * 按浮层布局结构探测长按退格弹出的「滑动清空」提示选中态（不写死 floatview.g 类名和 1272 像素）。
     */
    private void probeClearAllHint() {
        if (decor == null || bite == null || snapshot.deleteKey == null) return;
        KeySpec del = snapshot.deleteKey;
        frame.getLocationInWindow(framePos);
        int delScreenRight = framePos[0] + del.right;
        int delScreenTop = framePos[1] + inset + del.top;
        for (int i = decor.getChildCount() - 1; i >= 0; i--) {
            View child = decor.getChildAt(i);
            if (child == frame || !(child instanceof ViewGroup box) || !box.isShown()) continue;
            if (box.getChildCount() != 1 || !(box.getChildAt(0) instanceof LinearLayout row)) continue;
            if (row.getChildCount() != 1) continue;
            View item = row.getChildAt(0);
            if (!item.isShown() || item.getWidth() <= 0 || item.getHeight() <= 0) continue;
            box.getLocationInWindow(viewPos);
            int boxRight = viewPos[0] + box.getWidth();
            int boxBottom = viewPos[1] + box.getHeight();
            int sheetW = Math.max(1, frame.getWidth());
            // 位于退格键右上方邻近区域且宽度在键盘宽度 15%~45% 之间的单行提示浮窗
            boolean nearDelete = Math.abs(boxRight - delScreenRight) < sheetW * 0.14f
                    && boxBottom >= delScreenTop - del.height() * 0.8f
                    && boxBottom <= delScreenTop + del.height() * 1.4f;
            boolean plausibleSize = box.getWidth() >= sheetW * 0.14f && box.getWidth() <= sheetW * 0.45f
                    && box.getHeight() >= del.height() * 0.9f && box.getHeight() <= del.height() * 3.4f;
            if (nearDelete && plausibleSize) {
                bite.selected(item.isSelected());
                return;
            }
        }
    }

    /** 查找当前可见的自绘键盘 View（无需硬编码 rl 容器 ID 或具体键盘子类名）。 */
    private static View findVisibleSelfDrawKeyboard(View root, int sheetW, int sheetH) {
        if (root == null || !root.isShown() || root.getAlpha() < 0.5f) return null;
        return searchSelfDraw(root, sheetW, sheetH, 0);
    }

    private static View searchSelfDraw(View v, int sheetW, int sheetH, int depth) {
        if (depth > 7 || !v.isShown() || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.5f) {
            return null;
        }
        int w = v.getWidth();
        int h = v.getHeight();
        if (w >= sheetW * 0.55f && h >= sheetH * 0.42f) {
            if (SCHEMAS.containsKey(v.getClass())) return v;
            String name = v.getClass().getName();
            if (!name.startsWith("android.") && !name.startsWith("androidx.")
                    && !(v instanceof ViewGroup g && g.getChildCount() > 2)) {
                SelfDrawSchema probe = SelfDrawSchema.discover(v, w, h);
                if (probe != null) {
                    SCHEMAS.put(v.getClass(), probe);
                    return v;
                }
            }
        }
        if (v instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View hit = searchSelfDraw(group.getChildAt(i), sheetW, sheetH, depth + 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /**
     * 判断顶栏当前是否处于选词/拼音/剪贴板文本态：
     * 只要顶栏内存在非空文本的裸 TextView（不在带独立背景的胶囊按钮内，如拼音串 ImeStrikeTextView 或候选词），
     * 即判定为选词/文本态，彻底禁用顶栏 KIND_TOOL 采集。
     */
    private boolean isHeaderInCandidateMode(View root, int originLeft, int originTop,
                                            int sheetW, int maxHeaderY) {
        return detectHeaderCandidateText(root, originLeft, originTop, sheetW, maxHeaderY, 0, false);
    }

    private boolean detectHeaderCandidateText(View v, int originLeft, int originTop,
                                              int sheetW, int maxHeaderY, int depth, boolean insideButtonBg) {
        if (depth > 12 || !v.isShown() || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.15f) {
            return false;
        }
        int w = v.getWidth();
        int h = v.getHeight();
        if (w <= 0 || h <= 0) return false;
        v.getLocationInWindow(viewPos);
        int t = viewPos[1] - originTop;
        int b = t + h;
        if (t >= maxHeaderY || b <= 0) return false;

        if (v instanceof TextView tv) {
            CharSequence text = tv.getText();
            if (text != null && text.length() > 0 && !insideButtonBg) {
                return true;
            }
            return false;
        }

        // 工具栏「语音输入」等带独立背景的胶囊按钮内部允许有按钮文字，不视为候选词态。
        boolean isButtonContainer = false;
        if (v instanceof ViewGroup g && g.getChildCount() > 0 && v.getBackground() != null) {
            int maxH = Math.round(maxHeaderY * 0.92f);
            int maxW = Math.min(Math.round(sheetW * 0.40f), Math.round(maxH * 3.2f));
            if (h >= maxHeaderY * 0.35f && h <= maxH && w >= h * 0.75f && w <= maxW) {
                isButtonContainer = true;
            }
        }
        if (v instanceof ViewGroup group) {
            boolean nextInside = insideButtonBg || isButtonContainer;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (detectHeaderCandidateText(group.getChildAt(i), originLeft, originTop,
                        sheetW, maxHeaderY, depth + 1, nextInside)) {
                    return true;
                }
            }
        }
        return false;
    }

    private ViewGroup findToolbarScroller(View v, int originLeft, int originTop,
                                          int sheetW, int maxHeaderY, int depth) {
        if (depth > 8 || !v.isShown() || v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof ViewGroup g && v.getHeight() > 0 && v.getHeight() <= maxHeaderY + 10) {
            v.getLocationInWindow(viewPos);
            int t = viewPos[1] - originTop;
            if (t >= -4 && t < maxHeaderY && g.getChildCount() > 0 && isHorizontalScroller(g)) {
                return g;
            }
        }
        if (v instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                ViewGroup hit = findToolbarScroller(group.getChildAt(i), originLeft, originTop,
                        sheetW, maxHeaderY, depth + 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static boolean isHorizontalScroller(ViewGroup g) {
        String name = g.getClass().getName();
        return name.contains("RecyclerView") || g.canScrollHorizontally(1) || g.canScrollHorizontally(-1);
    }

    /**
     * 仅在常规工具栏态下动态采集顶栏按钮：
     * 1. 带独立背景 Drawable 的圆形/胶囊按钮容器（严格按父级滚动容器可视边界裁剪，防止滑出半截鬼影）；
     * 2. 顶栏内独立的近似正方形图标 ImageView（如左侧微信绿 Logo）；
     * 绝不采集 TextView 或无背景候选词容器。
     */
    private void collectToolbarButtons(View root, int originLeft, int originTop,
                                       int sheetW, int maxHeaderY, List<KeySpec> out) {
        walkToolbar(root, originLeft, originTop, sheetW, maxHeaderY, 0, sheetW, 0, out);
    }

    private void walkToolbar(View v, int originLeft, int originTop, int sheetW, int maxHeaderY,
                             int clipL, int clipR, int depth, List<KeySpec> out) {
        if (depth > 12 || !v.isShown() || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.25f) {
            return;
        }
        int w = v.getWidth();
        int h = v.getHeight();
        if (w <= 0 || h <= 0) return;

        v.getLocationInWindow(viewPos);
        int l = viewPos[0] - originLeft;
        int t = viewPos[1] - originTop;
        int r = l + w;
        int b = t + h;
        if (t >= maxHeaderY || b <= 0 || r <= clipL || l >= clipR) return;

        // 绝不把纯文本控件（候选词、拼音串、剪贴板条）采集为工具按钮。
        if (v instanceof TextView) return;

        int nextClipL = clipL;
        int nextClipR = clipR;
        if (v instanceof ViewGroup g && h <= maxHeaderY + 10 && isHorizontalScroller(g)) {
            if (toolbarScroller == null) toolbarScroller = g;
            nextClipL = Math.max(clipL, l);
            nextClipR = Math.min(clipR, r);
        }

        int minDim = Math.max(24, Math.round(maxHeaderY * 0.34f));
        int maxH = Math.round(maxHeaderY * 0.92f);
        int maxW = Math.min(Math.round(sheetW * 0.40f), Math.round(maxH * 3.2f));
        boolean buttonSize = w >= minDim && h >= minDim && h <= maxH && w <= maxW
                && b <= maxHeaderY + 6;

        // 1. 带独立背景的图文复合胶囊按钮（如「语音输入」）或圆形图标按钮容器
        if (v instanceof ViewGroup group && group.getChildCount() > 0) {
            if (buttonSize && v.getBackground() != null) {
                int cl = Math.max(nextClipL, l);
                int ct = Math.max(0, t);
                int cr = Math.min(nextClipR, r);
                int cb = Math.min(maxHeaderY, b);
                // 仅当按钮大部分留在可视区内（>= 70% 宽）才作为独立按钮绘制，滚出边缘时不留残缺胶囊。
                if (cr - cl >= w * 0.70f && cb - ct >= minDim
                        && !overlapsExisting(out, cl, ct, cr, cb)) {
                    out.add(new KeySpec(cl, ct, cr, cb, KeySpec.KIND_TOOL, "tool_capsule", false));
                }
                return;
            }
            for (int i = 0; i < group.getChildCount(); i++) {
                walkToolbar(group.getChildAt(i), originLeft, originTop, sheetW, maxHeaderY,
                        nextClipL, nextClipR, depth + 1, out);
            }
            return;
        }

        // 2. 独立近似正方形图标 ImageView（如左上角绿色 Logo），过滤细长装饰图标或文字。
        if (v instanceof ImageView && buttonSize && w >= h * 0.75f && w <= h * 1.35f) {
            int cl = Math.max(nextClipL, l);
            int ct = Math.max(0, t);
            int cr = Math.min(nextClipR, r);
            int cb = Math.min(maxHeaderY, b);
            if (cr - cl >= w * 0.75f && cb - ct >= minDim
                    && !overlapsExisting(out, cl, ct, cr, cb)) {
                out.add(new KeySpec(cl, ct, cr, cb, KeySpec.KIND_TOOL, "tool_logo", false));
            }
        }
    }

    private static boolean overlapsExisting(List<KeySpec> existing, int l, int t, int r, int b) {
        int cx = (l + r) / 2;
        int cy = (t + b) / 2;
        for (int i = existing.size() - 1; i >= 0; i--) {
            KeySpec k = existing.get(i);
            if (cx >= k.left && cx <= k.right && cy >= k.top && cy <= k.bottom) return true;
        }
        return false;
    }

    void cancel() {
        pressedKeyObject = null;
        deleteHeld = false;
        if (bite != null) bite.cancel();
    }

    void stop() {
        if (active == this) active = null;
        if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
        tree = null;
        decor = null;
        currentKeyboard = null;
        currentSchema = null;
        deleteKeyObject = null;
        anchorKeyObject = null;
        pressedKeyObject = null;
        toolbarScroller = null;
        deleteHeld = false;
        lastHeaderCandidateMode = false;
        lastToolbarScrollerShown = false;
        lastToolbarChildCount = 0;
        lastToolbarFirstLeft = Integer.MIN_VALUE;
        lastToolbarLastLeft = Integer.MIN_VALUE;
        lastSheetW = lastSheetH = lastKbW = lastKbH = lastKbDy = lastAnchorBottom = lastAnchorRight = 0;
        pulse = null;
        if (bite != null) {
            bite.cancel();
            bite = null;
        }
        flow = null;
        snapshot = Snapshot.EMPTY;
    }
}
