package de.robv.android.xposed;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public class XposedBridge {
    public static boolean available;
    public static XC_MethodHook listener;
    public static Constructor<?> constructor;
    private static XC_MethodHook constructorListener;

    public static XC_MethodHook.Unhook hookMethod(Constructor<?> c, XC_MethodHook handler) {
        if (!available) return null;
        if (constructor != null) throw new AssertionError("duplicate constructor hook");
        constructor = c;
        constructorListener = handler;
        return new XC_MethodHook.Unhook() {
            @Override public void unhook() {
                constructor = null;
                constructorListener = null;
            }
        };
    }

    public static void afterConstructor(Class<?> type, boolean failed, Object... args) {
        if (constructor == null || constructor.getDeclaringClass() != type) return;
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.args = args;
        p.failed = failed;
        constructorListener.afterHookedMethod(p);
    }

    public static XC_MethodHook.Unhook hookMethod(Method m, XC_MethodHook handler) {
        if (!available) return null;
        if (listener != null) throw new AssertionError("duplicate hook");
        listener = handler;
        return new XC_MethodHook.Unhook() {
            @Override public void unhook() { listener = null; }
        };
    }

    public static void afterPaint(Object key) {
        if (listener == null) return;
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.thisObject = key;
        listener.afterHookedMethod(p);
    }
}
