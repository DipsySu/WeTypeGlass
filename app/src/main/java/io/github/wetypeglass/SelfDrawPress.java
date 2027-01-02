package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 微信输入法 4.0.2（60201）九宫格（T9）与数字面板的液态玻璃按压反馈观察器。
 * 仅在 selfdraw.j#t1 绘制状态切换后读取其绘制矩形，不拦截触摸、不读取键值或输入内容；
 * 宿主版本不匹配或反射失效时静默退回原生按压，零侵入。
 */
final class SelfDrawPress {
    private static final String DRAW = "com.tencent.wetype.plugin.hld.keyboard.selfdraw.";
    private static final String KEY_CLASS = DRAW + "j";

    private static volatile SelfDrawPress active;
    private static boolean hookAttempted;
    private static Method skinMethod;
    private static Method rectMethod;

    private final View frame;
    private final int[] pos = new int[2];
    private ViewGroup pages;
    private PressPulse pulse;
    private GravityFlow flow;
    private Object pressedKey;
    private int left;
    private int top;
    private float scale;

    SelfDrawPress(View frame) {
        this.frame = frame;
    }

    void start(View root, int inset, PressPulse pulse, GravityFlow flow) {
        stop();
        if (pulse == null || !KeyBubbles.knownHost(root)) return;
        try {
            int id = frame.getResources().getIdentifier("rl", "id", StyleProvider.TARGET);
            if (id == 0 || !(frame.findViewById(id) instanceof ViewGroup group)
                    || !group.isAttachedToWindow()) return;
            if (!ensureHooked(root.getContext().getClassLoader())) return;
            pages = group;
            this.pulse = pulse;
            this.flow = flow;
            frame.getLocationInWindow(pos);
            left = pos[0];
            top = pos[1] + inset;
            scale = 1272f / Math.max(1, frame.getWidth());
            active = this;
        } catch (Throwable ignored) {
            stop();
        }
    }

    private static synchronized boolean ensureHooked(ClassLoader loader) {
        if (hookAttempted) return skinMethod != null && rectMethod != null;
        hookAttempted = true;
        try {
            Class<?> keyType = Class.forName(KEY_CLASS, false, loader);
            Method paint = keyType.getDeclaredMethod("t1", String.class);
            Method skin = keyType.getMethod("c0");
            Method rect = keyType.getMethod("t");
            if (paint.getReturnType() != void.class
                    || skin.getReturnType() != String.class
                    || rect.getReturnType() != Rect.class) {
                return false;
            }
            skinMethod = skin;
            rectMethod = rect;
            XposedBridge.hookMethod(paint, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam call) {
                    if (call.hasThrowable() || call.thisObject == null) return;
                    SelfDrawPress current = active;
                    if (current != null) current.onKeyPaintChanged(call.thisObject);
                }
            });
            return true;
        } catch (Throwable ignored) {
            skinMethod = null;
            rectMethod = null;
            return false;
        }
    }

    private View visibleFiveColumnKeyboard() {
        if (pages == null || !pages.isShown() || !pages.isAttachedToWindow()) return null;
        for (int i = pages.getChildCount() - 1; i >= 0; i--) {
            if (!(pages.getChildAt(i) instanceof ViewGroup page) || page.getChildCount() != 1
                    || page.getVisibility() != View.VISIBLE || page.getAlpha() != 1f) continue;
            View keys = page.getChildAt(0);
            String name = keys.getClass().getName();
            if (!name.startsWith(DRAW)) continue;
            boolean t9OrNum = name.contains("T9Keyboard") || name.contains("NumberKeyboard")
                    || name.contains("NumKeyboard");
            if (t9OrNum && keys.isShown() && keys.getWidth() == frame.getWidth() && keys.getHeight() > 0) {
                return keys;
            }
        }
        return null;
    }

    private void onKeyPaintChanged(Object key) {
        if (pulse == null || !frame.isShown() || !ValueAnimator.areAnimatorsEnabled()) return;
        try {
            View keys = visibleFiveColumnKeyboard();
            if (keys == null) {
                if (pressedKey != null) {
                    pressedKey = null;
                    pulse.up();
                }
                return;
            }
            boolean isPressed = "press".equals(skinMethod.invoke(key));
            if (isPressed) {
                if (!(rectMethod.invoke(key) instanceof Rect box)) return;
                if (box.isEmpty() || box.left < 0 || box.top < 0
                        || box.right > keys.getWidth() + 4 || box.bottom > keys.getHeight() + 4) {
                    return;
                }
                // 跳过跨三行的左侧标点长条，仅对单行键帽触发下压回弹。
                if (box.height() * scale > 240f) return;
                keys.getLocationInWindow(pos);
                float cx = (pos[0] - left + box.exactCenterX()) * scale;
                float cy = (pos[1] - top + box.exactCenterY()) * scale;
                if (cy < 196f || cy > 960f) return;
                pressedKey = key;
                if (flow != null) flow.typing();
                pulse.down(cx, cy);
            } else if (key == pressedKey) {
                pressedKey = null;
                if (flow != null) flow.typing();
                pulse.up();
            }
        } catch (Throwable ignored) {
            stop();
        }
    }

    void cancel() {
        pressedKey = null;
    }

    void stop() {
        if (active == this) active = null;
        pressedKey = null;
        pages = null;
        pulse = null;
        flow = null;
    }
}
