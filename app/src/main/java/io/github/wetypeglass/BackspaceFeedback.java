package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * WeType 60201 only. Follow one legend's skin and the clear hint's selection.
 * Never intercept touch dispatch, deletion, the editor or a key event.
 */
final class BackspaceFeedback implements ViewTreeObserver.OnPreDrawListener,
        ViewTreeObserver.OnGlobalLayoutListener {
    // Spend this budget only on traversals the host already requested.
    private static final int PROBES = 3;
    private static final String DRAW = "com.tencent.wetype.plugin.hld.keyboard.selfdraw.";
    private static final String HINT = "com.tencent.wetype.plugin.hld.floatview.g";
    private final View frame;
    private final BackspacePulse pulse;
    private final int[] pos = new int[2];
    private ViewGroup decor, pages;
    private ViewTreeObserver tree;
    private View keyboard;
    private Object face;
    private Method skin;
    private XC_MethodHook.Unhook hook;
    private int left, top, inset, pagesId, probes;
    private float scale, rowExtra;
    private boolean held;

    BackspaceFeedback(View frame, BackspacePulse pulse) {
        this.frame = frame;
        this.pulse = pulse;
    }

    void start(int inset) { start(inset,0f); }

    void start(int inset, float extra) {
        rowExtra = extra;
        if (!(frame.getRootView() instanceof ViewGroup root) || !KeyBubbles.knownHost(root)) return;
        try {
            pagesId = frame.getResources().getIdentifier("rl","id","com.tencent.wetype");
            if (pagesId == 0) return;
            decor = root;
            this.inset = inset;
            tree = frame.getViewTreeObserver();
            tree.addOnGlobalLayoutListener(this);
            tree.addOnPreDrawListener(this);
            probes = PROBES;
            onPreDraw();
        } catch (Throwable ignored) { stop(); }
    }

    @Override public void onGlobalLayout() {
        // A layout can replace the key objects without replacing the keyboard View.
        probes = PROBES;
    }

    private View keyboard() {
        if (!pages.isShown()) return null;
        for (int i = pages.getChildCount()-1; i >= 0; --i) {
            if (!(pages.getChildAt(i) instanceof ViewGroup page) || page.getChildCount()!=1
                    || page.getVisibility()!=View.VISIBLE || page.getAlpha()!=1f) continue;
            View keys = page.getChildAt(0);
            String name = keys.getClass().getName();
            if ((name.equals(DRAW+"S2ChineseQwertyKeyboard") || name.equals(DRAW+"S3EnglishQwertyKeyboard")
                    || name.equals(DRAW+"S9DoublePinQwertyKeyboard") || name.equals(DRAW+"S17WuBiQwertyKeyboard"))
                    && keys.isShown() && keys.getWidth()==frame.getWidth() && keys.getHeight()>0) return keys;
        }
        return null;
    }

    private Object findFace(View keys) throws ReflectiveOperationException {
        Method lookup = keys.getClass().getMethod("u1",String.class,boolean.class);
        if (!lookup.getReturnType().getName().equals(DRAW+"j")) return null;
        Object target = lookup.invoke(keys,"delete",false);
        if (target == null || target.getClass()!=lookup.getReturnType()) return null;
        if (!(target.getClass().getMethod("t").invoke(target) instanceof Rect box)) return null;
        frame.getLocationInWindow(pos);
        left = pos[0];
        top = pos[1]+inset;
        scale = 1272f/frame.getWidth();
        keys.getLocationInWindow(pos);
        if (Math.abs((pos[0]-left+box.exactCenterX())*scale-1181.5f)>8f
                || Math.abs((pos[1]-top+box.exactCenterY())*scale-(651f+2.5f*rowExtra))>8f
                || !near(box.width(),153) || !near(box.height(),153f+rowExtra)) return null;
        return target;
    }

    private void bind(Object target) throws ReflectiveOperationException {
        if (target == face) return;
        face = null;
        cancel();
        if (target == null) return;
        Class<?> type = target.getClass();
        skin = type.getMethod("c0");
        if (skin.getReturnType()!=String.class) return;
        face = target;
        if (hook == null) {
            // A sub-frame tap can change the drawn style twice between two
            // traversals. Observe the paint setter *after* it runs. Do not
            // inspect its arguments or look up the currently active button.
            try {
                Method paint = type.getDeclaredMethod("t1",String.class);
                if (paint.getReturnType()==void.class)
                    hook = XposedBridge.hookMethod(paint,new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam call) {
                            if (call.thisObject != face || call.hasThrowable()) return;
                            try { sample(); } catch (Throwable ignored) { stop(); }
                        }
                    });
            } catch (Throwable ignored) { /* drawn frames alone are still usable */ }
        }
        sample();
    }

    private void sample() throws ReflectiveOperationException {
        boolean next = "press".equals(skin.invoke(face));
        if (held == next) return;
        held = next;
        pulse.pressed(held);
    }

    private boolean near(int pixels,float reference) {
        return Math.abs(pixels*scale-reference) < reference*.075f;
    }

    private void hint() {
        for (int i = decor.getChildCount()-1; i >= 0; --i) {
            View child = decor.getChildAt(i);
            if (!HINT.equals(child.getClass().getName()) || !(child instanceof ViewGroup box)
                    || !box.isShown() || box.getAlpha() <= 0f || box.getChildCount()!=1
                    || !(box.getChildAt(0) instanceof LinearLayout row) || row.getChildCount()!=1
                    || row.getAlpha() <= 0f) continue;
            View item = row.getChildAt(0);
            if (!item.isShown() || item.getAlpha() <= 0f) continue;
            box.getLocationInWindow(pos);
            // The clear item is one sixth of the page. Its padding stays
            // fixed and its container reserves room for two items.
            float itemExtra = rowExtra*(2f/3f);
            float hintScale = Math.min(1f,1f+rowExtra/185f);
            if (Math.abs((pos[0]-left+box.getWidth())*scale-1244f)<32f
                    && Math.abs((pos[1]-top+box.getHeight())*scale-(727f+3f*rowExtra))<36f
                    && near(box.getWidth(),360f*hintScale) && near(box.getHeight(),344f+2f*itemExtra)
                    && near(row.getWidth(),360f*hintScale) && near(row.getHeight(),171f+itemExtra)
                    && near(item.getWidth(),312f*hintScale) && near(item.getHeight(),123f+itemExtra))
                pulse.selected(item.isSelected());
            return;
        }
        // A slide back can remove the whole hint before the key is released.
        // Keep the last pose only while the visible hint is being remeasured.
        pulse.selected(false);
    }

    @Override public boolean onPreDraw() {
        try {
            if (tree == null) return true;
            if (pages != null && !pages.isAttachedToWindow()) {
                bind(null);
                pages = null;
                keyboard = null;
                probes = PROBES;
            }
            if (pages == null) {
                if (probes == 0) return true;
                --probes;
                if (!(frame.findViewById(pagesId) instanceof ViewGroup group)
                        || !group.isAttachedToWindow()) return true;
                pages = group;
            }
            View keys = keyboard();
            if (keys != keyboard) {
                keyboard = keys;
                probes = PROBES;
                if (keys == null) bind(null);
            }
            if (keys != null && probes > 0) {
                --probes;
                Object previous = face;
                bind(findFace(keys));
                // Confirm a newly found face once. Later layouts revalidate
                // the geometry without interrupting an unchanged held key.
                if (face != null) probes = face == previous ? 0 : Math.min(probes,1);
            }
            if (face != null) {
                if (held || hook == null) sample();
                if (!ValueAnimator.areAnimatorsEnabled()) cancel();
                else if (held) hint();
            }
        } catch (Throwable ignored) { stop(); }
        return true;
    }

    void cancel() {
        held = false;
        pulse.cancel();
    }

    void stop() {
        face = null;
        if (tree != null && tree.isAlive()) {
            tree.removeOnPreDrawListener(this);
            tree.removeOnGlobalLayoutListener(this);
        }
        if (hook != null) {
            try { hook.unhook(); } catch (Throwable ignored) { /* no target remains */ }
        }
        tree = null;
        hook = null;
        skin = null;
        pages = decor = null;
        keyboard = null;
        cancel();
    }
}
