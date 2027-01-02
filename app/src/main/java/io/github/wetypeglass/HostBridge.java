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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import io.github.libxposed.api.XposedInterface;

/** 宿主自绘键盘与顶栏按钮的动态几何采集器及按压状态桥接。 */
final class HostBridge implements ViewTreeObserver.OnPreDrawListener {
    static final int PROBE_KEY_MAP = GlassStatus.PROBE_KEY_MAP;
    static final int PROBE_PRESS_HOOK = GlassStatus.PROBE_PRESS_HOOK;
    static final int PROBE_DELETE_KEY = GlassStatus.PROBE_DELETE_KEY;
    static final int PROBE_TOOLBAR = GlassStatus.PROBE_TOOLBAR;
    static final int PROBE_BUBBLE = GlassStatus.PROBE_BUBBLE;
    static final int PROBE_ADAPTIVE_SKIN = GlassStatus.PROBE_ADAPTIVE_SKIN;

    record Snapshot(List<KeySpec> keys, KeySpec deleteKey, long hash, int probeFlags,
                    boolean hasKeyboardKeys, boolean hasToolbarKeys, int toolClipLeft, int toolClipRight) {
        static final Snapshot EMPTY = new Snapshot(Collections.emptyList(), null, 0L, 0, false, false, 0, 0);
    }

    private static final Map<Class<?>, SelfDrawSchema> SCHEMAS = new ConcurrentHashMap<>();
    private static final Set<Class<?>> NON_KEYBOARD_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> HOOKED_KEY_CLASSES = ConcurrentHashMap.newKeySet();
    private static final CopyOnWriteArrayList<HostBridge> ACTIVE = new CopyOnWriteArrayList<>();

    private final View frame;
    private final XposedInterface xposed;
    private final Consumer<XposedInterface.HookHandle> onKeyHook;
    private final Runnable onSnapshotChanged;
    private final int[] framePos = new int[2];
    private final int[] viewPos = new int[2];

    private ViewGroup decor;
    private ViewTreeObserver tree;
    private PressPulse pulse;
    private BackspacePulse bite;
    private GravityFlow flow;
    private boolean backspaceIconEnabled;
    private int inset;

    private View currentKeyboard;
    private SelfDrawSchema currentSchema;
    private Object deleteKeyObject;
    private Object anchorKeyObject;
    private Object pressedKeyObject;
    private ViewGroup toolbarScroller;
    private boolean deleteHeld;
    private boolean lastHeaderCandidateMode;
    private int lastHeaderPhotoHash;
    private boolean lastToolbarScrollerShown;
    private int lastToolbarChildCount;
    private int lastToolbarFirstLeft;
    private int lastToolbarLastLeft;
    private int lastToolbarScrollX;
    private int lastSheetW;
    private int lastSheetH;
    private int lastKbW;
    private int lastKbH;
    private int lastKbDy;
    private float lastKbScaleX = 1f;
    private float lastKbScaleY = 1f;
    private int lastAnchorBottom;
    private int lastAnchorRight;
    private Snapshot snapshot = Snapshot.EMPTY;

    HostBridge(View frame, XposedInterface xposed,
               Consumer<XposedInterface.HookHandle> onKeyHook, Runnable onSnapshotChanged) {
        this.frame = frame;
        this.xposed = xposed;
        this.onKeyHook = onKeyHook;
        this.onSnapshotChanged = onSnapshotChanged;
    }

    static void clearStaticHooks() {
        HOOKED_KEY_CLASSES.clear();
        ACTIVE.clear();
    }

    Snapshot snapshot() {
        return snapshot;
    }

    void start(View root, int inset, PressPulse pulse, BackspacePulse bite, GravityFlow flow,
               boolean backspaceIconEnabled) {
        stop();
        if (!(root instanceof ViewGroup group)) return;
        this.decor = group;
        this.inset = inset;
        this.pulse = pulse;
        this.bite = bite;
        this.flow = flow;
        this.backspaceIconEnabled = backspaceIconEnabled;
        ACTIVE.addIfAbsent(this);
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

        View kb = findVisibleSelfDrawKeyboard(frame, currentKeyboard, sheetW, sheetH);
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
        lastKbScaleX = 1f;
        lastKbScaleY = 1f;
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
            lastKbScaleX = scaleX;
            lastKbScaleY = scaleY;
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
        int toolClipLeft = 0;
        int toolClipRight = sheetW;
        toolbarScroller = null;
        lastHeaderCandidateMode = false;
        lastHeaderPhotoHash = 0;
        lastToolbarScrollerShown = false;
        lastToolbarChildCount = 0;
        lastToolbarFirstLeft = Integer.MIN_VALUE;
        lastToolbarLastLeft = Integer.MIN_VALUE;
        lastToolbarScrollX = Integer.MIN_VALUE;

        // 仅在主键盘可见且顶栏非选词/文本态时采集工具按钮；选词/剪贴板提示态改采集顶栏真实位图缩略图为原色直通区。
        if (hasKbKeys && kbTopInSheet > 24) {
            int maxHeaderY = Math.min(kbTopInSheet + 10, Math.round(frame.getHeight() * 0.30f));
            lastHeaderCandidateMode = isHeaderInCandidateMode(frame, originLeft, originTop, sheetW, maxHeaderY);
            if (!lastHeaderCandidateMode) {
                int before = collected.size();
                int[] scrollerClip = {0, sheetW};
                collectToolbarButtons(frame, originLeft, originTop, sheetW, maxHeaderY, scrollerClip, collected);
                toolClipLeft = scrollerClip[0];
                toolClipRight = scrollerClip[1];
                if (collected.size() > before) {
                    hasToolbarKeys = true;
                    flags |= PROBE_TOOLBAR;
                }
                captureToolbarScrollState();
            } else {
                lastHeaderPhotoHash = collectHeaderPhotoThumbnails(frame, originLeft, originTop, sheetW, maxHeaderY, collected);
            }
        }

        long hash = KeySpec.layoutHash(collected, sheetW, sheetH, toolClipLeft, toolClipRight);
        Snapshot next = new Snapshot(
                Collections.unmodifiableList(collected), deleteSpec, hash, flags,
                hasKbKeys, hasToolbarKeys, toolClipLeft, toolClipRight);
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
        if (NON_KEYBOARD_CLASSES.contains(cls)) return null;
        if (!SelfDrawSchema.hasMapField(cls)) {
            NON_KEYBOARD_CLASSES.add(cls);
            return null;
        }
        SelfDrawSchema discovered = SelfDrawSchema.discover(kb, kb.getWidth(), kb.getHeight());
        if (discovered != null) SCHEMAS.put(cls, discovered);
        return discovered;
    }

    private void ensureKeyClassHooked(SelfDrawSchema schema) {
        if (xposed == null || schema.stateField == null || schema.paintSetters.isEmpty()) return;
        if (!HOOKED_KEY_CLASSES.add(schema.keyClass)) return;
        boolean hookedAny = false;
        for (Method setter : schema.paintSetters) {
            try {
                String hookId = "key:" + schema.keyClass.getName() + "#" + setter.getName();
                XposedInterface.HookHandle handle = xposed.hook(setter)
                        .setId(hookId)
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            Object target = chain.getThisObject();
                            if (target != null) dispatchKeyStateUpdated(target);
                            return result;
                        });
                if (handle != null && onKeyHook != null) onKeyHook.accept(handle);
                hookedAny = true;
            } catch (Throwable ignored) {
            }
        }
        if (!hookedAny) HOOKED_KEY_CLASSES.remove(schema.keyClass);
    }

    private static void dispatchKeyStateUpdated(Object keyObj) {
        for (int i = 0; i < ACTIVE.size(); i++) {
            HostBridge bridge = ACTIVE.get(i);
            bridge.onKeyStateUpdated(keyObj);
        }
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
                float scaleX = kb.getScaleX() > 0.1f ? kb.getScaleX() : 1f;
                float scaleY = kb.getScaleY() > 0.1f ? kb.getScaleY() : 1f;
                // 跳过三行高的左侧标点滚动条，仅对单行/双行键帽触发下压回弹。
                if (box.height() * scaleY > sheetH * 0.36f) return;
                frame.getLocationInWindow(framePos);
                kb.getLocationInWindow(viewPos);
                float px = viewPos[0] - framePos[0] + box.exactCenterX() * scaleX;
                float py = viewPos[1] - (framePos[1] + inset) + box.exactCenterY() * scaleY;
                if (py < 0f || py > sheetH) return;
                pressedKeyObject = keyObj;
                if (flow != null) flow.typing();
                pulse.down(px, py);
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
                View kb = findVisibleSelfDrawKeyboard(frame, currentKeyboard, sheetW, sheetH);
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

    /** O(1) 布局、缩放与顶栏滚动脏检查。 */
    private boolean needsSnapshotRefresh(View kb, int sheetW, int sheetH) {
        if (kb != currentKeyboard || sheetW != lastSheetW || sheetH != lastSheetH) return true;
        if (kb == null) return false;
        if (snapshot.keys.isEmpty() || kb.getWidth() != lastKbW || kb.getHeight() != lastKbH) return true;
        float sx = kb.getScaleX() > 0.1f ? kb.getScaleX() : 1f;
        float sy = kb.getScaleY() > 0.1f ? kb.getScaleY() : 1f;
        if (sx != lastKbScaleX || sy != lastKbScaleY) return true;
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
            if (candNow) {
                if (hashHeaderPhotoThumbnails(frame, framePos[0], framePos[1] + inset, sheetW, maxHeaderY)
                        != lastHeaderPhotoHash) {
                    return true;
                }
            } else {
                if (toolbarScroller != null) {
                    boolean shown = toolbarScroller.isShown() && toolbarScroller.isAttachedToWindow();
                    if (shown != lastToolbarScrollerShown) return true;
                    if (shown) {
                        if (toolbarScroller.getScrollX() != lastToolbarScrollX) return true;
                        int count = toolbarScroller.getChildCount();
                        if (count != lastToolbarChildCount) return true;
                        if (count > 0) {
                            int firstL = toolbarScroller.getChildAt(0).getLeft();
                            int lastL = toolbarScroller.getChildAt(count - 1).getLeft();
                            if (firstL != lastToolbarFirstLeft || lastL != lastToolbarLastLeft) return true;
                        }
                    }
                } else if (!snapshot.hasToolbarKeys) {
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
            lastToolbarScrollX = Integer.MIN_VALUE;
            return;
        }
        lastToolbarScrollerShown = toolbarScroller.isShown() && toolbarScroller.isAttachedToWindow();
        lastToolbarScrollX = toolbarScroller.getScrollX();
        lastToolbarChildCount = toolbarScroller.getChildCount();
        if (lastToolbarChildCount > 0) {
            lastToolbarFirstLeft = toolbarScroller.getChildAt(0).getLeft();
            lastToolbarLastLeft = toolbarScroller.getChildAt(lastToolbarChildCount - 1).getLeft();
        } else {
            lastToolbarFirstLeft = Integer.MIN_VALUE;
            lastToolbarLastLeft = Integer.MIN_VALUE;
        }
    }

    /** 按浮层布局结构探测长按退格弹出的「滑动清空」提示选中态。 */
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

    /** 查找当前可见的自绘键盘 View（优先 O(1) 复用当前顶层可见键盘，失效时再做带负缓存的树扫描）。 */
    private static View findVisibleSelfDrawKeyboard(View root, View cached, int sheetW, int sheetH) {
        if (root == null || !root.isShown() || root.getAlpha() < 0.5f) return null;
        if (cached != null && cached.isAttachedToWindow() && cached.isShown()
                && cached.getVisibility() == View.VISIBLE && cached.getAlpha() >= 0.5f
                && cached.getWidth() >= sheetW * 0.55f && cached.getHeight() >= sheetH * 0.42f
                && SCHEMAS.containsKey(cached.getClass())
                && isTopVisibleUnder(cached, root)) {
            return cached;
        }
        return searchSelfDraw(root, sheetW, sheetH, 0);
    }

    private static boolean isTopVisibleUnder(View child, View ancestor) {
        View cur = child;
        for (android.view.ViewParent p = child.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ViewGroup g) {
                int idx = g.indexOfChild(cur);
                for (int i = idx + 1; i < g.getChildCount(); i++) {
                    View above = g.getChildAt(i);
                    if (above.isShown() && above.getVisibility() == View.VISIBLE
                            && above.getAlpha() >= 0.5f
                            && above.getWidth() >= cur.getWidth() * 0.8f
                            && above.getHeight() >= cur.getHeight() * 0.8f) {
                        return false;
                    }
                }
            }
            if (p == ancestor) return true;
            if (!(p instanceof View v)) return false;
            cur = v;
        }
        return false;
    }

    private static View searchSelfDraw(View v, int sheetW, int sheetH, int depth) {
        if (depth > 7 || !v.isShown() || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.5f) {
            return null;
        }
        int w = v.getWidth();
        int h = v.getHeight();
        if (w >= sheetW * 0.55f && h >= sheetH * 0.42f) {
            Class<?> cls = v.getClass();
            if (SCHEMAS.containsKey(cls)) return v;
            if (!NON_KEYBOARD_CLASSES.contains(cls)) {
                String name = cls.getName();
                if (!name.startsWith("android.") && !name.startsWith("androidx.")
                        && !(v instanceof ViewGroup g && g.getChildCount() > 2)) {
                    if (!SelfDrawSchema.hasMapField(cls)) {
                        NON_KEYBOARD_CLASSES.add(cls);
                    } else {
                        SelfDrawSchema probe = SelfDrawSchema.discover(v, w, h);
                        if (probe != null) {
                            SCHEMAS.put(cls, probe);
                            return v;
                        }
                    }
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
     * 只要顶栏内存在非空文本的裸 TextView（不在带独立背景的胶囊按钮内），即禁用顶栏 KIND_TOOL 采集。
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
            return text != null && text.length() > 0 && !insideButtonBg;
        }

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

    /** 仅在常规工具栏态下动态采集顶栏按钮，记录滚动视口边界以支持滑出半截按钮的无缝玻璃裁切。 */
    private void collectToolbarButtons(View root, int originLeft, int originTop,
                                       int sheetW, int maxHeaderY, int[] scrollerClip, List<KeySpec> out) {
        walkToolbar(root, originLeft, originTop, sheetW, maxHeaderY, 0, sheetW, false, scrollerClip, 0, out);
    }

    private void walkToolbar(View v, int originLeft, int originTop, int sheetW, int maxHeaderY,
                             int clipL, int clipR, boolean inScroller, int[] scrollerClip,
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
        if (t >= maxHeaderY || b <= 0 || r <= clipL || l >= clipR) return;

        if (v instanceof TextView) return;

        int nextClipL = clipL;
        int nextClipR = clipR;
        boolean nextInScroller = inScroller;
        if (v instanceof ViewGroup g && h <= maxHeaderY + 10 && isHorizontalScroller(g)) {
            if (toolbarScroller == null) {
                toolbarScroller = g;
                scrollerClip[0] = Math.max(0, l);
                scrollerClip[1] = Math.min(sheetW, r);
            }
            nextClipL = Math.max(clipL, l);
            nextClipR = Math.min(clipR, r);
            nextInScroller = true;
        }

        int minDim = Math.max(24, Math.round(maxHeaderY * 0.34f));
        int maxH = Math.round(maxHeaderY * 0.92f);
        int maxW = Math.min(Math.round(sheetW * 0.40f), Math.round(maxH * 3.2f));
        boolean buttonSize = w >= minDim && h >= minDim && h <= maxH && w <= maxW
                && b <= maxHeaderY + 6;

        if (v instanceof ViewGroup group && group.getChildCount() > 0) {
            if (buttonSize && v.getBackground() != null) {
                int cl = Math.max(nextClipL, l);
                int ct = Math.max(0, t);
                int cr = Math.min(nextClipR, r);
                int cb = Math.min(maxHeaderY, b);
                // 滚动区内的按钮保留真实未裁切圆角几何，由着色器按 toolClip 视口无缝裁切；非滚动按钮要求完整可见。
                float minVisible = nextInScroller ? Math.max(16f, w * 0.20f) : w * 0.70f;
                if (cr - cl >= minVisible && cb - ct >= minDim
                        && !overlapsExisting(out, cl, ct, cr, cb)) {
                    int specL = nextInScroller ? Math.max(0, l) : cl;
                    int specR = nextInScroller ? Math.min(4095, r) : cr;
                    out.add(new KeySpec(specL, ct, specR, cb, KeySpec.KIND_TOOL, "tool_capsule",
                            false, nextInScroller));
                }
                return;
            }
            for (int i = 0; i < group.getChildCount(); i++) {
                walkToolbar(group.getChildAt(i), originLeft, originTop, sheetW, maxHeaderY,
                        nextClipL, nextClipR, nextInScroller, scrollerClip, depth + 1, out);
            }
            return;
        }

        if (v instanceof ImageView && buttonSize && w >= h * 0.75f && w <= h * 1.35f) {
            int cl = Math.max(nextClipL, l);
            int ct = Math.max(0, t);
            int cr = Math.min(nextClipR, r);
            int cb = Math.min(maxHeaderY, b);
            if (cr - cl >= w * 0.75f && cb - ct >= minDim
                    && !overlapsExisting(out, cl, ct, cr, cb)) {
                out.add(new KeySpec(cl, ct, cr, cb, KeySpec.KIND_TOOL, "tool_logo", false, false));
            }
        }
    }

    /** 采集顶栏内真实照片/跨设备截图缩略图，标记为 KIND_PASSTHROUGH 以原色直通渲染。 */
    private int collectHeaderPhotoThumbnails(View root, int originLeft, int originTop,
                                             int sheetW, int maxHeaderY, List<KeySpec> out) {
        return walkHeaderPhotos(root, originLeft, originTop, sheetW, maxHeaderY, 0, out, 0);
    }

    private int hashHeaderPhotoThumbnails(View root, int originLeft, int originTop,
                                          int sheetW, int maxHeaderY) {
        return walkHeaderPhotos(root, originLeft, originTop, sheetW, maxHeaderY, 0, null, 0);
    }

    private int walkHeaderPhotos(View v, int originLeft, int originTop, int sheetW, int maxHeaderY,
                                 int depth, List<KeySpec> out, int hash) {
        if (depth > 12 || !v.isShown() || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.25f) {
            return hash;
        }
        int w = v.getWidth();
        int h = v.getHeight();
        if (w <= 0 || h <= 0) return hash;
        v.getLocationInWindow(viewPos);
        int l = viewPos[0] - originLeft;
        int t = viewPos[1] - originTop;
        int r = l + w;
        int b = t + h;
        if (t >= maxHeaderY || b <= 0 || r <= 0 || l >= sheetW) return hash;

        if (v instanceof ImageView iv && w >= 36 && h >= 36 && b <= maxHeaderY + 6
                && ImeSurface.isPhotoImageView(iv)) {
            int cl = Math.max(0, l);
            int ct = Math.max(0, t);
            int cr = Math.min(sheetW, r);
            int cb = Math.min(maxHeaderY, b);
            if (cr - cl >= 28 && cb - ct >= 28) {
                if (out != null && !overlapsExisting(out, cl, ct, cr, cb)) {
                    out.add(new KeySpec(cl, ct, cr, cb, KeySpec.KIND_PASSTHROUGH, "header_photo", false));
                }
                hash = 31 * hash + ((cl << 20) ^ (ct << 12) ^ (cr << 4) ^ cb);
            }
            return hash;
        }
        if (v instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                hash = walkHeaderPhotos(group.getChildAt(i), originLeft, originTop, sheetW, maxHeaderY,
                        depth + 1, out, hash);
            }
        }
        return hash;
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
        ACTIVE.remove(this);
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
        lastHeaderPhotoHash = 0;
        lastToolbarScrollerShown = false;
        lastToolbarChildCount = 0;
        lastToolbarFirstLeft = Integer.MIN_VALUE;
        lastToolbarLastLeft = Integer.MIN_VALUE;
        lastToolbarScrollX = Integer.MIN_VALUE;
        lastSheetW = lastSheetH = lastKbW = lastKbH = lastKbDy = lastAnchorBottom = lastAnchorRight = 0;
        lastKbScaleX = lastKbScaleY = 1f;
        pulse = null;
        if (bite != null) {
            bite.cancel();
            bite = null;
        }
        flow = null;
        snapshot = Snapshot.EMPTY;
    }
}
