package io.github.wetypeglass;

import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.util.ArrayMap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;

import java.lang.reflect.Method;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** 挂载微信输入法窗口生命周期（含悬浮键盘 PopupWindow）、光标文本外观回调与签名受限实时换肤广播接收器。 */
public final class GlassHook implements IXposedHookLoadPackage {
    static final String TAG = "WeTypeGlass";
    private static final String PKG = "com.tencent.wetype";
    private static final String SERVICE = "com.tencent.wetype.plugin.hld.WxHldService";
    private InputMethodService activeService;
    private GlassSession current;
    private final ArrayMap<View, GlassSession> floatingSessions = new ArrayMap<>();
    private final GlassPrograms programs = new GlassPrograms();
    private final EditorTone tone = new EditorTone();
    private boolean insetsRegistered;
    private boolean receiverRegistered;
    private boolean floatingHooked;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam app) {
        if (Build.VERSION.SDK_INT < 33 || !PKG.equals(app.packageName)
                || !(PKG + ":hld").equals(app.processName)) return;
        listen("setInputView", View.class);
        listen("showWindow", boolean.class);
        listen("onWindowShown");
        listen("onConfigurationChanged", Configuration.class);
        listen("hideWindow");
        listen("onDestroy");
        if (Build.VERSION.SDK_INT >= 34) listenForAppearance();
        listenForFloatingWindows();
        Log.i(TAG, "IME display hooks registered, build " + ModuleIdentity.VERSION_CODE);
    }

    private void listenForAppearance() {
        try {
            Method method = InputMethodService.InputMethodSessionImpl.class.getMethod(
                    "updateCursorAnchorInfo", CursorAnchorInfo.class);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam call) {
                    if (call.hasThrowable()) return;
                    try {
                        InputMethodService.InputMethodSessionImpl session =
                                (InputMethodService.InputMethodSessionImpl) call.thisObject;
                        InputMethodService ime = current != null ? current.service : activeService;
                        if (ime != null && session.isEnabled() && !session.isRevoked()
                                && tone.accept(ime, (CursorAnchorInfo) call.args[0])) {
                            if (current != null && !current.isClosed()) current.schedule();
                            scheduleFloating();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            tone.enable();
            listen("onStartInputView", EditorInfo.class, boolean.class);
        } catch (Throwable e) {
            warn("editor appearance unavailable", e);
        }
    }

    /** 监听微信输入法通过 PopupWindow 挂载的悬浮键盘窗口，为内含 ImeRootView 的浮窗启用四边全圆角毛玻璃。 */
    private void listenForFloatingWindows() {
        if (floatingHooked) return;
        try {
            Class<?> wmi = Class.forName("android.view.WindowManagerImpl");
            Method addView = wmi.getDeclaredMethod("addView", View.class, ViewGroup.LayoutParams.class);
            XposedBridge.hookMethod(addView, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    if (!(param.args[0] instanceof View view)) return;
                    if (!(param.args[1] instanceof WindowManager.LayoutParams lp)) return;
                    if (lp.type != WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG) return;
                    view.post(() -> tryAttachFloating(view));
                }
            });
            for (String removeName : new String[]{"removeView", "removeViewImmediate"}) {
                Method remove = wmi.getDeclaredMethod(removeName, View.class);
                XposedBridge.hookMethod(remove, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args[0] instanceof View view) detachFloating(view);
                    }
                });
            }
            floatingHooked = true;
        } catch (Throwable e) {
            warn("floating window hooks unavailable", e);
        }
    }

    private void tryAttachFloating(View popupRoot) {
        if (activeService == null || popupRoot == null || !popupRoot.isAttachedToWindow()) return;
        ViewGroup imeRoot = ImeSurface.findImeRoot(popupRoot, 0);
        if (imeRoot == null) return;
        // 挂载在悬浮卡片外层容器（包含顶部拖拽条与 ImeRootView），使整张浮窗呈一体化四边全圆角毛玻璃，
        // 同时让 Backdrop 挂载在 popupRoot 上提供覆盖整张浮窗的实时系统模糊。
        View target = popupRoot;
        if (popupRoot instanceof ViewGroup group && group.getChildCount() == 1) {
            target = group.getChildAt(0);
        }
        GlassSession existing = floatingSessions.get(popupRoot);
        if (existing != null && !existing.isClosed() && existing.frame == target) {
            existing.reloadStyle();
            existing.schedule();
            return;
        }
        detachFloating(popupRoot);
        GlassSession session = new GlassSession(activeService, target, tone, false, programs, true);
        floatingSessions.put(popupRoot, session);
        session.start();
    }

    private void detachFloating(View popupRoot) {
        GlassSession session = floatingSessions.remove(popupRoot);
        if (session != null) session.stop();
    }

    private void closeFloating() {
        for (int i = floatingSessions.size() - 1; i >= 0; i--) {
            floatingSessions.valueAt(i).stop();
        }
        floatingSessions.clear();
    }

    private void scheduleFloating() {
        for (int i = floatingSessions.size() - 1; i >= 0; i--) {
            GlassSession s = floatingSessions.valueAt(i);
            if (s.isClosed()) floatingSessions.removeAt(i);
            else s.schedule();
        }
    }

    private void reloadFloating() {
        for (int i = floatingSessions.size() - 1; i >= 0; i--) {
            GlassSession s = floatingSessions.valueAt(i);
            if (s.isClosed()) floatingSessions.removeAt(i);
            else s.reloadStyle();
        }
    }

    private void listen(String name, Class<?>... types) {
        try {
            Method method = InputMethodService.class.getDeclaredMethod(name, types);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (p.hasThrowable() || !SERVICE.equals(p.thisObject.getClass().getName())) return;
                    try {
                        if (p.thisObject instanceof InputMethodService ime) {
                            activeService = ime;
                        }
                        if (name.equals("onConfigurationChanged")) {
                            if (current != null) current.schedule();
                            scheduleFloating();
                        } else if (name.equals("onStartInputView")) {
                            if (current != null) {
                                current.reloadStyle();
                                current.schedule();
                            }
                            reloadFloating();
                            scheduleFloating();
                        } else if (name.equals("hideWindow") || name.equals("onDestroy")) {
                            close();
                            if (name.equals("onDestroy")) {
                                closeFloating();
                                activeService = null;
                                programs.clear();
                            }
                        } else {
                            attach((InputMethodService) p.thisObject);
                        }
                    } catch (Throwable e) {
                        programs.clear();
                        close();
                        closeFloating();
                        warn("attach", e);
                    }
                }
            });
        } catch (Throwable e) {
            warn(name, e);
        }
    }

    private void ensureThemeReceiver(InputMethodService service) {
        if (receiverRegistered) return;
        try {
            Context app = service.getApplicationContext();
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || !ModuleIdentity.ACTION_THEME_CHANGED.equals(intent.getAction())) return;
                    GlassSession session = current;
                    if (session != null && !session.isClosed()) session.reloadStyle();
                    reloadFloating();
                }
            };
            IntentFilter filter = new IntentFilter(ModuleIdentity.ACTION_THEME_CHANGED);
            app.registerReceiver(receiver, filter, ModuleIdentity.PERMISSION_THEME_SYNC, null, Context.RECEIVER_EXPORTED);
            receiverRegistered = true;
        } catch (Throwable e) {
            warn("theme broadcast receiver unavailable", e);
        }
    }

    private void attach(InputMethodService service) {
        activeService = service;
        ensureThemeReceiver(service);
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null || window.getAttributes().type != WindowManager.LayoutParams.TYPE_INPUT_METHOD) return;
        View frame = window.findViewById(android.R.id.inputArea);
        if (frame == null) return;
        if (current != null && current.frame == frame && !current.isClosed()) {
            current.reloadStyle();
            current.schedule();
            return;
        }
        close();
        if (!insetsRegistered) {
            try {
                Method m = service.getClass().getMethod("onComputeInsets", InputMethodService.Insets.class);
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.hasThrowable() || current == null || current.service != param.thisObject) return;
                        InputMethodService.Insets box = (InputMethodService.Insets) param.args[0];
                        if (box != null) current.insetsChanged(box.visibleTopInsets);
                    }
                });
                insetsRegistered = true;
            } catch (Throwable e) {
                warn("using frame bounds", e);
            }
        }
        current = new GlassSession(service, frame, tone, insetsRegistered, programs, false);
        current.start();
    }

    private void close() {
        GlassSession previous = current;
        current = null;
        tone.clear();
        if (previous != null) previous.stop();
    }

    static void warn(String where, Throwable e) {
        Log.w(TAG, where + ": " + e.getClass().getSimpleName());
    }
}
