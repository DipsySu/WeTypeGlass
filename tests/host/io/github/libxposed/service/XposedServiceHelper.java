package io.github.libxposed.service;

public final class XposedServiceHelper {
    public interface OnServiceListener {
        void onServiceBind(XposedService service);
        void onServiceDied(XposedService service);
    }

    public static OnServiceListener listener;

    public static void registerListener(OnServiceListener l) {
        listener = l;
    }

    public static void bind(XposedService service) {
        if (listener != null) listener.onServiceBind(service);
    }
}
