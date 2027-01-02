package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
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
    private boolean deleteHeld;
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
        if (kbTopInSheet > 24) {
            int before = collected.size();
            collectToolbarButtons(frame, originLeft, originTop, sheetW, kbTopInSheet, collected);
            if (collected.size() > before) {
                hasToolbarKeys = true;
                flags |= PROBE_TOOLBAR;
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

    /** O(1) 布局脏检查：捕获二次测量高度变化、位置漂移或锚点键 Rect 变更。 */
    private boolean needsSnapshotRefresh(View kb, int sheetW, int sheetH) {
        if (kb != currentKeyboard || sheetW != lastSheetW || sheetH != lastSheetH) return true;
        if (kb == null) return false;
        if (snapshot.keys.isEmpty() || kb.getWidth() != lastKbW || kb.getHeight() != lastKbH) return true;
        frame.getLocationInWindow(framePos);
        kb.getLocationInWindow(viewPos);
        if (viewPos[1] - (framePos[1] + inset) != lastKbDy) return true;
        if (anchorKeyObject != null && currentSchema != null) {
            Rect r = currentSchema.readDrawRect(anchorKeyObject);
            if (r == null || r.bottom != lastAnchorBottom || r.right != lastAnchorRight) return true;
        }
        return false;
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
     * 动态采集位于主键盘上方的顶栏工具按钮（涵盖标准子 View 与 SelfDrawScrollView 内的自绘按钮）。
     */
    private void collectToolbarButtons(View root, int originLeft, int originTop,
                                       int sheetW, int headerBottom, List<KeySpec> out) {
        int maxHeaderY = Math.min(headerBottom + 10, Math.round(frame.getHeight() * 0.30f));
        walkToolbar(root, originLeft, originTop, sheetW, maxHeaderY, 0, out);
    }

    private void walkToolbar(View v, int originLeft, int originTop, int sheetW, int maxHeaderY,
                             int depth, List<KeySpec> out) {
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
        if (t >= maxHeaderY || b <= 0 || r <= 0 || l >= sheetW) return;

        // 优先尝试提取横向自绘滚动工具栏（如 SelfDrawScrollView）内的可见子项矩形。
        if (collectSelfDrawToolbarChildren(v, l, t, sheetW, maxHeaderY, out)) {
            return;
        }

        int minDim = Math.max(20, Math.round(maxHeaderY * 0.28f));
        int maxH = Math.round(maxHeaderY * 0.98f);
        int maxW = Math.min(Math.round(sheetW * 0.42f), Math.round(maxH * 3.2f));
        boolean buttonSize = w >= minDim && h >= minDim && h <= maxH && w <= maxW
                && b <= maxHeaderY + 8 && l >= -4 && r <= sheetW + 4;

        // 带独立背景的图文复合胶囊按钮（如「语音输入」）或圆形按钮容器：整块作为工具按钮收集，不拆碎内部文字/图标。
        if (v instanceof ViewGroup group && group.getChildCount() > 0) {
            if (buttonSize && v.getBackground() != null && !overlapsExisting(out, Math.max(0, l), Math.max(0, t),
                    Math.min(sheetW, r), Math.min(maxHeaderY, b))) {
                out.add(new KeySpec(Math.max(0, l), Math.max(0, t), Math.min(sheetW, r),
                        Math.min(maxHeaderY, b), KeySpec.KIND_TOOL, "tool_capsule", false));
                return;
            }
            for (int i = 0; i < group.getChildCount(); i++) {
                walkToolbar(group.getChildAt(i), originLeft, originTop, sheetW, maxHeaderY, depth + 1, out);
            }
            return;
        }

        if (buttonSize) {
            int cl = Math.max(0, l);
            int ct = Math.max(0, t);
            int cr = Math.min(sheetW, r);
            int cb = Math.min(maxHeaderY, b);
            if (!overlapsExisting(out, cl, ct, cr, cb)) {
                out.add(new KeySpec(cl, ct, cr, cb, KeySpec.KIND_TOOL, "tool_view", false));
            }
        }
    }

    private static boolean collectSelfDrawToolbarChildren(View container, int containerL, int containerT,
                                                          int sheetW, int maxHeaderY, List<KeySpec> out) {
        String name = container.getClass().getName();
        if (name.startsWith("android.") || name.startsWith("androidx.")) return false;
        List<?> children = findSelfDrawChildList(container);
        if (children == null || children.isEmpty()) return false;

        int scrollX = container.getScrollX();
        int containerR = Math.min(sheetW, containerL + container.getWidth());
        int containerVisL = Math.max(0, containerL);
        int added = 0;
        Method rectGetter = null;
        for (Object item : children) {
            if (item == null) continue;
            if (rectGetter == null) rectGetter = findZeroArgRectMethod(item.getClass());
            if (rectGetter == null) return false;
            try {
                if (!(rectGetter.invoke(item) instanceof Rect box)) continue;
                int bw = box.width();
                int bh = box.height();
                if (bw <= 16 || bh <= 16) continue;
                // 工具栏按钮涵盖圆形图标与「语音输入」等胶囊按钮，排除占宽过大的候选词条。
                if (bw > bh * 3.2f || bh > bw * 1.8f || bw > sheetW * 0.42f) continue;
                int l = containerL + box.left - scrollX;
                int t = containerT + box.top;
                int r = containerL + box.right - scrollX;
                int b = containerT + box.bottom;
                if (r <= containerVisL + 6 || l >= containerR - 6 || t < 0 || b > maxHeaderY + 6) continue;
                int cl = Math.max(containerVisL, l);
                int ct = Math.max(0, t);
                int cr = Math.min(containerR, r);
                int cb = Math.min(maxHeaderY, b);
                if (cr - cl > 16 && cb - ct > 16 && !overlapsExisting(out, cl, ct, cr, cb)) {
                    out.add(new KeySpec(cl, ct, cr, cb, KeySpec.KIND_TOOL, "tool_selfdraw", false));
                    added++;
                }
            } catch (Throwable ignored) {
            }
        }
        return added > 0;
    }

    private static List<?> findSelfDrawChildList(View container) {
        for (Class<?> c = container.getClass(); c != null && !c.getName().startsWith("android."); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!LinkedList.class.isAssignableFrom(f.getType()) && !List.class.isAssignableFrom(f.getType())) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    if (f.get(container) instanceof List<?> list && !list.isEmpty()) {
                        Object first = list.get(0);
                        if (first != null && !first.getClass().getName().startsWith("java.")
                                && findZeroArgRectMethod(first.getClass()) != null) {
                            return list;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static Method findZeroArgRectMethod(Class<?> cls) {
        for (Method m : cls.getMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0
                    && m.getReturnType() == Rect.class) {
                return m;
            }
        }
        return null;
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
        deleteHeld = false;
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
