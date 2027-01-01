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
final class BackspaceFeedback implements ViewTreeObserver.OnPreDrawListener {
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
    private int left, top, inset;
    private float scale;
    private boolean held;

    BackspaceFeedback(View frame, BackspacePulse pulse) {
        this.frame = frame;
        this.pulse = pulse;
    }

    void start(int inset) {
        if (!(frame.getRootView() instanceof ViewGroup root) || !KeyBubbles.knownHost(root)) return;
        try {
            int id = frame.getResources().getIdentifier("rl","id","com.tencent.wetype");
            if (id == 0 || !(frame.findViewById(id) instanceof ViewGroup group)
                    || !group.isAttachedToWindow()) return;
            pages = group;
            decor = root;
            this.inset = inset;
            frame.getLocationInWindow(pos);
            left = pos[0];
            top = pos[1]+inset;
            scale = 1272f/frame.getWidth();
            tree = frame.getViewTreeObserver();
            tree.addOnPreDrawListener(this);
            onPreDraw();
        } catch (Throwable ignored) { stop(); }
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

    private void bind(View keys) throws ReflectiveOperationException {
        cancel();
        face = null;
        keyboard = keys;
        if (keys == null) return;
        Method lookup = keys.getClass().getMethod("u1",String.class,boolean.class);
        if (!lookup.getReturnType().getName().equals(DRAW+"j")) return;
        Object target = lookup.invoke(keys,"delete",false);
        if (target == null || target.getClass()!=lookup.getReturnType()) return;
        Class<?> type = target.getClass();
        if (!(type.getMethod("t").invoke(target) instanceof Rect box)) return;
        keys.getLocationInWindow(pos);
        if (Math.abs((pos[0]-left+box.exactCenterX())*scale-1181.5f)>8f
                || Math.abs((pos[1]-top+box.exactCenterY())*scale-651f)>8f
                || !near(box.width(),153) || !near(box.height(),153)) return;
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

    private boolean near(int pixels,int reference) {
        return Math.abs(pixels*scale-reference) < reference*.075f;
    }

    private void hint() {
        for (int i = decor.getChildCount()-1; i >= 0; --i) {
            View child = decor.getChildAt(i);
            if (!HINT.equals(child.getClass().getName()) || !(child instanceof ViewGroup box)
                    || !box.isShown() || box.getChildCount()!=1
                    || !(box.getChildAt(0) instanceof LinearLayout row) || row.getChildCount()!=1) continue;
            View item = row.getChildAt(0);
            box.getLocationInWindow(pos);
            if (Math.abs((pos[0]-left+box.getWidth())*scale-1244f)<32f
                    && Math.abs((pos[1]-top+box.getHeight())*scale-727f)<36f
                    && near(box.getWidth(),360) && near(box.getHeight(),344)
                    && near(row.getWidth(),360) && near(row.getHeight(),171)
                    && near(item.getWidth(),312) && near(item.getHeight(),123) && item.isShown())
                pulse.selected(item.isSelected());
            return;
        }
    }

    @Override public boolean onPreDraw() {
        try {
            if (pages == null) return true;
            if (!pages.isAttachedToWindow()) {
                // The IME can replace its page container without resizing
                // the sheet. Retire the old face and locate the new one.
                stop();
                if (frame.isAttachedToWindow()) start(inset);
                return true;
            }
            View keys = keyboard();
            if (keys != keyboard) bind(keys);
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
        if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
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
