package io.github.wetypeglass;

import android.app.Dialog;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.ArrayMap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 纯 libxposed API 102 模块入口：
 * - 挂载微信输入法窗口生命周期（自动适配任意 InputMethodService 子类与悬浮键盘 PopupWindow）与光标外观探测；
 * - 通过 XposedInterface.getRemotePreferences() 实现免重载实时换肤；
 * - 完整支持 API 102 autoHotReload：onHotReloading 清理旧渲染会话，onHotReloaded 原子替换全部 Hook 并立即重附着当前键盘。
 */
public final class GlassHook extends XposedModule {
    static final String TAG = "WeTypeGlass";
    private static final String PKG = "com.tencent.wetype";
    private static final String ID_INSETS = "ims:onComputeInsets";
    private static final String ID_CURSOR = "ims:updateCursorAnchorInfo";
    private static final String ID_WMI_ADD = "wmi:addView";
    private static final String ID_WMI_REMOVE = "wmi:removeView";
    private static final String ID_WMI_REMOVE_IMM = "wmi:removeViewImmediate";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private InputMethodService activeService;
    private GlassSession current;
    private final ArrayMap<View, GlassSession> floatingSessions = new ArrayMap<>();
    private final Map<String, XposedInterface.HookHandle> handles = new ConcurrentHashMap<>();
    private final GlassPrograms programs = new GlassPrograms();
    private final EditorTone tone = new EditorTone();
    private boolean insetsRegistered;
    private boolean floatingHooked;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        Log.i(TAG, "libxposed API " + getApiVersion() + " loaded in " + param.getProcessName()
                + ", build " + ModuleIdentity.VERSION_CODE);
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (Build.VERSION.SDK_INT < 33 || !param.isFirstPackage() || !PKG.equals(param.getPackageName())) return;
        registerAllHooks(null);
        Log.i(TAG, "IME display hooks registered (API 102), build " + ModuleIdentity.VERSION_CODE);
    }

    @Override
    public boolean onHotReloading(HotReloadingParam param) {
        InputMethodService saved = activeService;
        param.setSavedInstanceState(saved);
        runOnMainSync(() -> {
            close();
            closeFloating();
            programs.clear();
            HostBridge.clearStaticHooks();
        });
        Log.i(TAG, "hot-reloading prepared, activeService=" + (saved != null));
        return true;
    }

    @Override
    public void onHotReloaded(HotReloadedParam param) {
        Map<String, XposedInterface.HookHandle> oldById = new HashMap<>();
        List<XposedInterface.HookHandle> oldHandles = param.getOldHookHandles();
        if (oldHandles != null) {
            for (XposedInterface.HookHandle handle : oldHandles) {
                if (handle == null) continue;
                String id = handle.getId();
                if (id != null && !id.startsWith("key:")) {
                    oldById.put(id, handle);
                } else {
                    safeUnhook(handle);
                }
            }
        }
        registerAllHooks(oldById);
        if (oldById.containsKey(ID_WMI_ADD) || oldById.containsKey(ID_WMI_REMOVE)
                || oldById.containsKey(ID_WMI_REMOVE_IMM)) {
            listenForFloatingWindows(oldById);
        }
        XposedInterface.HookHandle oldInsets = oldById.remove(ID_INSETS);
        if (oldInsets != null) {
            try {
                XposedInterface.HookHandle replaced = oldInsets.replaceHook(createInsetsHooker());
                if (replaced != null) handles.put(ID_INSETS, replaced);
                insetsRegistered = true;
            } catch (Throwable e) {
                warn("replace insets hook", e);
                safeUnhook(oldInsets);
            }
        }
        for (XposedInterface.HookHandle leftover : oldById.values()) {
            safeUnhook(leftover);
        }
        Object saved = param.getSavedInstanceState();
        if (saved instanceof InputMethodService ime) {
            MAIN.post(() -> {
                try {
                    attach(ime);
                } catch (Throwable e) {
                    warn("reattach after hot-reload", e);
                }
            });
        }
        Log.i(TAG, "hot-reloaded build " + ModuleIdentity.VERSION_CODE + ", reattached=" + (saved instanceof InputMethodService));
    }

    private void registerAllHooks(Map<String, XposedInterface.HookHandle> oldById) {
        listen("setInputView", oldById, View.class);
        listen("showWindow", oldById, boolean.class);
        listen("onWindowShown", oldById);
        listen("onConfigurationChanged", oldById, Configuration.class);
        listen("hideWindow", oldById);
        listen("onDestroy", oldById);
        if (Build.VERSION.SDK_INT >= 34) listenForAppearance(oldById);
    }

    private void bindHook(String id, Method method, XposedInterface.Hooker hooker,
                          Map<String, XposedInterface.HookHandle> oldById) {
        XposedInterface.HookHandle old = oldById == null ? null : oldById.remove(id);
        XposedInterface.HookHandle next = old != null
                ? old.replaceHook(hooker)
                : hook(method).setId(id).intercept(hooker);
        if (next != null) handles.put(id, next);
    }

    private void listenForAppearance(Map<String, XposedInterface.HookHandle> oldById) {
        try {
            Method method = InputMethodService.InputMethodSessionImpl.class.getMethod(
                    "updateCursorAnchorInfo", CursorAnchorInfo.class);
            bindHook(ID_CURSOR, method, chain -> {
                Object result = chain.proceed();
                try {
                    InputMethodService.InputMethodSessionImpl session =
                            (InputMethodService.InputMethodSessionImpl) chain.getThisObject();
                    InputMethodService ime = current != null ? current.service : activeService;
                    if (ime != null && session != null && session.isEnabled() && !session.isRevoked()
                            && tone.accept(ime, (CursorAnchorInfo) chain.getArg(0))) {
                        if (current != null && !current.isClosed()) current.schedule();
                        scheduleFloating();
                    }
                } catch (Throwable ignored) {
                }
                return result;
            }, oldById);
            tone.enable();
            listen("onStartInputView", oldById, EditorInfo.class, boolean.class);
        } catch (Throwable e) {
            warn("editor appearance unavailable", e);
        }
    }

    /** 监听微信输入法通过 PopupWindow 挂载的悬浮键盘窗口，仅在输入法服务进程内懒加载注册。 */
    private void listenForFloatingWindows(Map<String, XposedInterface.HookHandle> oldById) {
        if (floatingHooked) return;
        try {
            Class<?> wmi = Class.forName("android.view.WindowManagerImpl");
            Method addView = wmi.getDeclaredMethod("addView", View.class, ViewGroup.LayoutParams.class);
            bindHook(ID_WMI_ADD, addView, chain -> {
                Object result = chain.proceed();
                try {
                    if (chain.getArg(0) instanceof View view
                            && chain.getArg(1) instanceof WindowManager.LayoutParams lp
                            && lp.type == WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG) {
                        view.post(() -> tryAttachFloating(view));
                    }
                } catch (Throwable ignored) {
                }
                return result;
            }, oldById);
            XposedInterface.Hooker removeHooker = chain -> {
                try {
                    if (chain.getArg(0) instanceof View view) detachFloating(view);
                } catch (Throwable ignored) {
                }
                return chain.proceed();
            };
            bindHook(ID_WMI_REMOVE, wmi.getDeclaredMethod("removeView", View.class), removeHooker, oldById);
            bindHook(ID_WMI_REMOVE_IMM, wmi.getDeclaredMethod("removeViewImmediate", View.class), removeHooker, oldById);
            floatingHooked = true;
        } catch (Throwable e) {
            warn("floating window hooks unavailable", e);
        }
    }

    private void tryAttachFloating(View popupRoot) {
        if (activeService == null || popupRoot == null || !popupRoot.isAttachedToWindow()) return;
        ViewGroup imeRoot = ImeSurface.findImeRoot(popupRoot, 0);
        if (imeRoot == null) return;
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
        GlassSession session = new GlassSession(
                activeService, target, tone, false, programs, true, this, this::recordDynamicHook);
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

    private void listen(String name, Map<String, XposedInterface.HookHandle> oldById, Class<?>... types) {
        try {
            Method method = InputMethodService.class.getDeclaredMethod(name, types);
            bindHook("ims:" + name, method, chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof InputMethodService ime) {
                    try {
                        activeService = ime;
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
                            attach(ime);
                        }
                    } catch (Throwable e) {
                        programs.clear();
                        close();
                        closeFloating();
                        warn("attach", e);
                    }
                }
                return result;
            }, oldById);
        } catch (Throwable e) {
            warn(name, e);
        }
    }

    private XposedInterface.Hooker createInsetsHooker() {
        return chain -> {
            Object result = chain.proceed();
            try {
                if (current != null && current.service == chain.getThisObject()
                        && chain.getArg(0) instanceof InputMethodService.Insets box) {
                    current.insetsChanged(box.visibleTopInsets);
                }
            } catch (Throwable ignored) {
            }
            return result;
        };
    }

    private void recordDynamicHook(XposedInterface.HookHandle handle) {
        if (handle != null && handle.getId() != null) {
            handles.put(handle.getId(), handle);
        }
    }

    private void attach(InputMethodService service) {
        activeService = service;
        listenForFloatingWindows(null);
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
                XposedInterface.HookHandle h = hook(m).setId(ID_INSETS).intercept(createInsetsHooker());
                if (h != null) handles.put(ID_INSETS, h);
                insetsRegistered = true;
            } catch (Throwable e) {
                warn("using frame bounds", e);
            }
        }
        current = new GlassSession(service, frame, tone, insetsRegistered, programs, false,
                this, this::recordDynamicHook);
        current.start();
    }

    private void close() {
        GlassSession previous = current;
        current = null;
        tone.clear();
        if (previous != null) previous.stop();
    }

    private static void safeUnhook(XposedInterface.HookHandle handle) {
        try {
            handle.unhook();
        } catch (Throwable ignored) {
        }
    }

    private static void runOnMainSync(Runnable task) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
            return;
        }
        CountDownLatch latch = new CountDownLatch(1);
        MAIN.post(() -> {
            try {
                task.run();
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(1500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    static void warn(String where, Throwable e) {
        Log.w(TAG, where + ": " + e.getClass().getSimpleName());
    }
}
