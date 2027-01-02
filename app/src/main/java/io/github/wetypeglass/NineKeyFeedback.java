package io.github.wetypeglass;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewTreeObserver;

import java.lang.reflect.Method;
import java.util.Arrays;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * WeType 60201 paints its nine large caps without showing letter bubbles.
 * Follow only the skin of those nine verified rectangles. Never inspect the
 * setter arguments, key labels, candidate rail, input events or editor text.
 */
final class NineKeyFeedback implements ViewTreeObserver.OnGlobalLayoutListener {
    interface Target { void paint(View page, int index, boolean pressed); }

    private static final String DRAW = "com.tencent.wetype.plugin.hld.keyboard.selfdraw.";
    private static final String[] IDS = {"S1_key_1", "S1_key_2", "S1_key_3",
            "S1_key_4", "S1_key_5", "S1_key_6", "S1_key_7", "S1_key_8", "S1_key_9"};
    private final Object[] faces = new Object[9];
    private final int[] pos = new int[2];
    private final Target target;
    private View keyboard;
    private ViewTreeObserver tree;
    private Method lookup, bounds, skin;
    private XC_MethodHook.Unhook hook;
    private int attempts, held = -1, pressedMask;
    private boolean bound;

    NineKeyFeedback(Target target) { this.target = target; }

    @Override public void onGlobalLayout() { attempts = 2; }

    /** Run on existing pre-draw passes. Give a new grid two tries to finish layout. */
    boolean update(View keys, View frame, int inset, float extra) {
        if (keys != keyboard) {
            stop();
            if (keys == null) return false;
            keyboard = keys;
            if (!KeyboardRows.pinyinNine(keys.getClass().getName()) || !KeyBubbles.knownHost(keys)) return false;
            try {
                lookup = keys.getClass().getMethod("u1",String.class,boolean.class);
                Class<?> type = lookup.getReturnType();
                if (!type.getName().equals(DRAW+"j")) return false;
                bounds = type.getMethod("t");
                skin = type.getMethod("c0");
                if (bounds.getReturnType()!=Rect.class || skin.getReturnType()!=String.class) return false;
                tree = keys.getViewTreeObserver();
                tree.addOnGlobalLayoutListener(this);
                attempts = 2;
            } catch (Throwable unsupported) { disable(); }
        }
        if (tree == null) return false;
        try {
            if (attempts > 0) {
                --attempts;
                if (!verify(frame,inset,extra)) {
                    unbind();
                    return false;
                }
                attempts = 0;
                if (!bound) watchPaint();
                bound = true;
            }
            if (bound && hook == null) {
                for (int i=0; i<faces.length; i++) sample(i);
            } else if (held >= 0) sample(held);
            return bound;
        } catch (Throwable unsupported) {
            disable();
            return false;
        }
    }

    private boolean verify(View frame, int inset, float extra) throws ReflectiveOperationException {
        if (keyboard.getWidth() != frame.getWidth() || frame.getWidth() <= 0
                || !keyboard.isShown() || !Float.isFinite(extra) || extra < -21f || extra > 33f) return false;
        float scale = 1272f/frame.getWidth();
        frame.getLocationInWindow(pos);
        int left = pos[0], top = pos[1]+inset;
        keyboard.getLocationInWindow(pos);
        if (pos[0]!=left) return false;
        for (int i=0; i<faces.length; i++) {
            Object face = lookup.invoke(keyboard,IDS[i],false);
            if (face == null || face.getClass()!=lookup.getReturnType()
                    || !(bounds.invoke(face) instanceof Rect box)) return false;
            if (box.exactCenterY() < box.height()*.5f
                    || box.exactCenterY()+box.height()*.5f > keyboard.getHeight()) return false;
            float x = box.exactCenterX()*scale;
            float y = (pos[1]-top+box.exactCenterY())*scale;
            if (Math.abs(x-CatLayout.T9.centerX(i/3,i%3)) > 8f
                    || Math.abs(y-CatLayout.T9.centerY(i/3,extra)) > 8f
                    || Math.abs(box.width()*scale-247f) > 12f
                    || Math.abs(box.height()*scale-164f-extra) > 12f) return false;
            if (face != faces[i]) released(i);
            faces[i] = face;
        }
        return true;
    }

    private void watchPaint() {
        // A short tap can change the paint twice between consecutive frames.
        try {
            Method setter = lookup.getReturnType().getDeclaredMethod("t1",String.class);
            if (setter.getReturnType()!=void.class) return;
            hook = XposedBridge.hookMethod(setter,new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam call) {
                    if (!bound || call.hasThrowable()) return;
                    for (int i=0; i<faces.length; i++) {
                        if (call.thisObject != faces[i]) continue;
                        try { sample(i); } catch (Throwable unavailable) { disable(); }
                        break;
                    }
                }
            });
        } catch (Throwable ignored) { /* Visible paint is still usable. */ }
    }

    private void sample(int i) throws ReflectiveOperationException {
        if (!"press".equals(skin.invoke(faces[i]))) {
            released(i);
            return;
        }
        // Both thumbs can still be down during a repaint. React only when
        // a cap enters its pressed state, never when iterating held caps.
        int bit = 1 << i;
        if ((pressedMask & bit) != 0) return;
        pressedMask |= bit;
        held = i;
        target.paint(keyboard,i,true);
    }

    private void released(int i) {
        pressedMask &= ~(1 << i);
        if (held != i) return;
        target.paint(keyboard,i,false);
        held = -1;
    }

    private void unbind() {
        bound = false;
        if (held >= 0) released(held);
        pressedMask = 0;
        Arrays.fill(faces,null);
        if (hook != null) {
            try { hook.unhook(); } catch (Throwable ignored) { /* No live binding. */ }
            hook = null;
        }
    }

    private void disable() {
        unbind();
        if (tree != null && tree.isAlive()) tree.removeOnGlobalLayoutListener(this);
        tree = null;
        lookup = bounds = skin = null;
        attempts = 0;
    }

    void stop() {
        disable();
        keyboard = null;
    }
}
