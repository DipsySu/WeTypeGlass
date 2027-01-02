package io.github.wetypeglass;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/** Fill only an empty recorder drawable while 60201 rebuilds the settings grid. */
final class RecorderIcon {
    private static final String HOST = "com.tencent.wetype";
    private static final String BINDING = HOST + ".plugin.hld.voicerecorder.X1";
    private static final String LOTTIE = "com.airbnb.lottie.";
    private ViewGroup pages;
    private XC_MethodHook.Unhook hook;
    private Method image, drawable, result, value, setComposition;
    private Object dayTask, nightTask;
    private int day, night, item;

    // Called only inside a recognised ToolPanel. A task reads a bundled
    // raw resource using the host's own asynchronous composition cache.
    void start(ViewGroup group) {
        if (pages != null) return;
        try {
            Resources res = group.getResources();
            item = res.getIdentifier("a4r","id",HOST);
            day = res.getIdentifier("icon_panel_recording_light","raw",HOST);
            night = res.getIdentifier("icon_panel_recording_dark","raw",HOST);
            if (item == 0 || day == 0 || night == 0 || day == night) return;
            Context app = group.getContext().getApplicationContext();
            ClassLoader loader = app.getClassLoader();
            Class<?> binding = loader.loadClass(BINDING);
            Class<?> icon = loader.loadClass(LOTTIE+"K");
            Class<?> composition = loader.loadClass(LOTTIE+"j");
            image = binding.getMethod("b",binding);
            drawable = binding.getMethod("a",binding);
            setComposition = icon.getMethod("s0",composition);
            if (image.getReturnType() != ImageView.class || drawable.getReturnType() != icon
                    || !Drawable.class.isAssignableFrom(icon) || setComposition.getReturnType() != boolean.class) return;
            Method load = loader.loadClass(LOTTIE+"t").getMethod("u",Context.class,int.class);
            result = load.getReturnType().getMethod("e");
            value = result.getReturnType().getMethod("b");
            // The image loader captures its target and the exact requested
            // resource before dispatch. Don't infer it from the glass theme.
            Constructor<?> request = loader.loadClass(BINDING+"$c").getDeclaredConstructor(
                    binding,int.class,loader.loadClass("kotlin.coroutines.d"));
            dayTask = load.invoke(null,app,day);
            nightTask = load.invoke(null,app,night);
            pages = group;
            hook = XposedBridge.hookMethod(request,new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (p.hasThrowable() || Looper.myLooper() != Looper.getMainLooper() || pages == null) return;
                    try { bind(p.args[0],(int)p.args[1]); }
                    catch (Throwable ignored) { stop(); }
                }
            });
            if (hook == null) stop();
        } catch (Throwable ignored) {
            stop();
        }
    }

    private void bind(Object target, int id) throws ReflectiveOperationException {
        // Ignore the toolbar, the in-progress animation and any future assets.
        if (id != day && id != night) return;
        Drawable icon = (Drawable)drawable.invoke(null,target);
        if (icon == null || icon.getIntrinsicWidth() != -1 || icon.getIntrinsicHeight() != -1) return;
        ImageView view = (ImageView)image.invoke(null,target);
        if (view == null || view.getClass() != ImageView.class || icon.getCallback() != view
                || view.getDrawable() != icon || !view.isAttachedToWindow()
                || !(view.getParent() instanceof ViewGroup row)
                || !(row.getParent() instanceof ViewGroup cell) || cell.getId() != item) return;
        View cursor = cell;
        while (cursor != pages) {
            if (!(cursor.getParent() instanceof ViewGroup parent)) return;
            cursor = parent;
        }
        // getResult is a nonblocking peek. Never wait for decoding, replace
        // the ImageView or cancel the host's own load and animation callbacks.
        Object ready = result.invoke(id == day ? dayTask : nightTask);
        Object data = ready == null ? null : value.invoke(ready);
        if (data != null) setComposition.invoke(icon,data);
    }

    void stop() {
        pages = null;
        dayTask = nightTask = null;
        if (hook == null) return;
        try { hook.unhook(); } catch (Throwable ignored) { /* no target remains */ }
        hook = null;
    }
}
