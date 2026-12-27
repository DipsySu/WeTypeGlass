package io.github.wetypeglass;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * Use a small compositor blur region, not FLAG_BLUR_BEHIND. On ColorOS the
 * keyboard window itself extends to the status bar. Using a blur on that
 * entire window would also blur the app above the keys.
 *
 * The Android internal drawable is optional. Unsupported ROMs use the solid
 * shader. Never request special permissions or change system blur settings.
 */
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
        return frame.getParent() instanceof View host && host.getBackground() == null;
    }

    static Backdrop attach(View frame, int inset, float radius, int blurPx, Runnable failed) {
        if (!available(frame)) return null;
        View host = (View) frame.getParent();
        Drawable blur = null;
        try {
            Object root = View.class.getMethod("getViewRootImpl").invoke(frame);
            if (root == null) return null;
            blur = (Drawable) root.getClass().getMethod("createBackgroundBlurDrawable").invoke(root);
            if (blur == null) return null;
            blur.setVisible(false, false);
            Class<?> cl = blur.getClass();
            cl.getMethod("setCornerRadius",float.class,float.class,float.class,float.class)
                    .invoke(blur, radius, radius, 0f, 0f);
            cl.getMethod("setBlurRadius",int.class).invoke(blur,blurPx);
            Backdrop layer = new Backdrop(host,blur,failed);
            host.setBackground(layer);
            blur.setVisible(true, false);
            layer.place(frame,inset);
            return layer;
        } catch (Throwable e) {
            if (blur != null) blur.setVisible(false,false);
            if (host.getBackground() instanceof Backdrop) host.setBackground(null);
            GlassHook.warn("regional blur unavailable", e);
            return null;
        }
    }

    boolean installedOn(View frame) {
        return !disabled && frame.getParent() == host && host.getBackground() == this;
    }

    /** Keep the compositor region live when a tool page changes the sheet height. */
    void place(View frame, int inset) {
        region.setBounds(frame.getLeft(), frame.getTop()+inset, frame.getRight(), frame.getBottom());
        host.invalidate();
    }

    @Override public void draw(Canvas canvas) {
        if (disabled || !canvas.isHardwareAccelerated() || !isVisible()) return;
        try {
            region.draw(canvas);
        } catch (Throwable e) {
            disabled = true;
            GlassHook.warn("falling back from system blur", e);
            failed.run();
        }
    }
    @Override public void setAlpha(int value) { region.setAlpha(value); }
    @Override public void setColorFilter(ColorFilter ignored) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    void remove() {
        try { region.setVisible(false,false); } catch (Throwable ignored) {}
        try { if (host.getBackground() == this) host.setBackground(null); }
        catch (Throwable ignored) {}
    }
}
