package io.github.wetypeglass;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;

/** 键盘区域的系统跨窗口模糊背景层，支持贴底双圆角与悬浮四边全圆角，不支持的 ROM 自动回退为纯色着色。 */
final class Backdrop extends Drawable {
    private final View host;
    private final Drawable region;
    private final Runnable failed;
    private boolean disabled;

    private Backdrop(View host, Drawable region, Runnable failed) {
        this.host = host;
        this.region = region;
        this.failed = failed;
    }

    static boolean available(View frame) {
        return available(frame, false);
    }

    static boolean available(View frame, boolean floating) {
        View host = resolveHost(frame, floating);
        return host != null && host.getBackground() == null;
    }

    private static View resolveHost(View frame, boolean floating) {
        if (floating) {
            if (frame.getParent() instanceof View parent && parent.getBackground() == null) {
                return parent;
            }
            return frame.getBackground() == null ? frame : null;
        }
        return frame.getParent() instanceof View host ? host : null;
    }

    static Backdrop attach(View frame, int inset, float radius, int blurPx, Runnable failed) {
        return attach(frame, inset, radius, blurPx, false, failed);
    }

    static Backdrop attach(View frame, int inset, float radius, int blurPx, boolean floating, Runnable failed) {
        View host = resolveHost(frame, floating);
        if (host == null || host.getBackground() != null) return null;
        Drawable blur = null;
        try {
            Object root = View.class.getMethod("getViewRootImpl").invoke(frame);
            if (root == null) return null;
            blur = (Drawable) root.getClass().getMethod("createBackgroundBlurDrawable").invoke(root);
            if (blur == null) return null;
            blur.setVisible(false, false);
            Class<?> cl = blur.getClass();
            float bottom = floating ? radius : 0f;
            cl.getMethod("setCornerRadius", float.class, float.class, float.class, float.class)
                    .invoke(blur, radius, radius, bottom, bottom);
            cl.getMethod("setBlurRadius", int.class).invoke(blur, blurPx);
            Backdrop layer = new Backdrop(host, blur, failed);
            host.setBackground(layer);
            blur.setVisible(true, false);
            layer.place(frame, inset);
            return layer;
        } catch (Throwable e) {
            if (blur != null) blur.setVisible(false, false);
            if (host.getBackground() instanceof Backdrop) host.setBackground(null);
            GlassHook.warn("regional blur unavailable", e);
            return null;
        }
    }

    boolean installedOn(View frame) {
        return !disabled && (frame.getParent() == host || frame == host) && host.getBackground() == this;
    }

    /** 面板高度或悬浮框尺寸变化时实时更新模糊区域边界。 */
    void place(View frame, int inset) {
        if (host == frame) {
            region.setBounds(0, inset, frame.getWidth(), frame.getHeight());
        } else {
            region.setBounds(frame.getLeft(), frame.getTop() + inset, frame.getRight(), frame.getBottom());
        }
        host.invalidate();
    }

    @Override
    public void draw(Canvas canvas) {
        if (disabled || !canvas.isHardwareAccelerated() || !isVisible()) return;
        try {
            region.draw(canvas);
        } catch (Throwable e) {
            disabled = true;
            GlassHook.warn("falling back from system blur", e);
            failed.run();
        }
    }

    @Override
    public void setAlpha(int value) {
        region.setAlpha(value);
    }

    @Override
    public void setColorFilter(ColorFilter ignored) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    void remove() {
        try {
            region.setVisible(false, false);
        } catch (Throwable ignored) {
        }
        try {
            if (host.getBackground() == this) host.setBackground(null);
        } catch (Throwable ignored) {
        }
    }
}
