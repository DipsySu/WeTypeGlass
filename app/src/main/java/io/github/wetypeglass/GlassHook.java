package io.github.wetypeglass;

import android.app.Dialog;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;

import java.lang.reflect.Method;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** IME lifecycle, geometry and text appearance. No text, key event or connection hooks. */
public final class GlassHook implements IXposedHookLoadPackage {
    static final String TAG = "WeTypeGlass";
    private static final String PKG = "com.tencent.wetype";
    private static final String SERVICE = "com.tencent.wetype.plugin.hld.WxHldService";
    private GlassSession current;
    private final GlassPrograms programs = new GlassPrograms();
    private final EditorTone tone = new EditorTone();
    private boolean insetsRegistered;

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam app) {
        if (Build.VERSION.SDK_INT < 33 || !PKG.equals(app.packageName)
                || !(PKG + ":hld").equals(app.processName)) return;
        // Deliberately independent of the app's private layout and key classes.
        listen("setInputView", View.class);
        listen("showWindow", boolean.class);
        listen("onWindowShown");
        listen("onConfigurationChanged", Configuration.class);
        listen("hideWindow");
        listen("onDestroy");
        if (Build.VERSION.SDK_INT >= 34) listenForAppearance();
        Log.i(TAG, "IME display hooks registered, build " + ModuleIdentity.VERSION_CODE);
    }

    private void listenForAppearance() {
        try {
            // The service's default onUpdateCursorAnchorInfo is empty and may
            // be inlined. Observe the public session callback after delivery.
            Method method = InputMethodService.InputMethodSessionImpl.class.getMethod(
                    "updateCursorAnchorInfo", CursorAnchorInfo.class);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam call) {
                    if (call.hasThrowable() || current == null || current.isClosed()) return;
                    try {
                        InputMethodService.InputMethodSessionImpl session =
                                (InputMethodService.InputMethodSessionImpl)call.thisObject;
                        if (session.isEnabled() && !session.isRevoked()
                                && tone.accept(current.service,(CursorAnchorInfo)call.args[0]))
                            current.schedule();
                    } catch (Throwable ignored) { /* keep system palette */ }
                }
            });
            tone.enable();
            listen("onStartInputView", EditorInfo.class, boolean.class);
        } catch (Throwable e) { warn("editor appearance unavailable", e); }
    }

    private void listen(String name, Class<?>... types) {
        try {
            Method method = InputMethodService.class.getDeclaredMethod(name, types);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (p.hasThrowable() || !SERVICE.equals(p.thisObject.getClass().getName())) return;
                    try {
                        if (name.equals("onConfigurationChanged") || name.equals("onStartInputView")) {
                            if (current != null) current.schedule();
                        } else if (name.equals("hideWindow") || name.equals("onDestroy")) {
                            close();
                            if (name.equals("onDestroy")) programs.clear();
                        } else {
                            attach((InputMethodService) p.thisObject);
                        }
                    } catch (Throwable e) {
                        programs.clear();
                        close();
                        warn("attach", e);
                    }
                }
            });
        } catch (Throwable e) {
            warn(name, e);
        }
    }

    private void attach(InputMethodService service) throws Exception {
        // A full-screen keyboard gets a session as well. It draws nothing and
        // reports that, instead of leaving the last portrait status on the page.
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null || window.getAttributes().type != WindowManager.LayoutParams.TYPE_INPUT_METHOD) return;
        View frame = window.findViewById(android.R.id.inputArea);
        if (frame == null) return;
        if (current != null && current.frame == frame && !current.isClosed()) {
            current.schedule();
            return;
        }
        close();
        if (!insetsRegistered) {
            try {
                // The keyboard can occupy only part of a full-height IME window.
                // This callback supplies window-local coordinates, not editor information.
                Method m = service.getClass().getMethod("onComputeInsets", InputMethodService.Insets.class);
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        if (param.hasThrowable() || current == null || current.service != param.thisObject) return;
                        InputMethodService.Insets box = (InputMethodService.Insets) param.args[0];
                        if (box != null) current.insetsChanged(box.visibleTopInsets);
                    }
                });
                insetsRegistered = true;
            } catch (Throwable e) { warn("using frame bounds", e); }
        }
        current = new GlassSession(service, frame, tone, insetsRegistered, programs);
        current.start();
    }

    private void close() {
        GlassSession previous = current;
        current = null;
        tone.clear();
        if (previous != null) previous.stop();
    }

    static void warn(String where, Throwable e) {
        // No host exception messages, text, app names or IME contents in logs.
        Log.w(TAG, where + ": " + e.getClass().getSimpleName());
    }
}
