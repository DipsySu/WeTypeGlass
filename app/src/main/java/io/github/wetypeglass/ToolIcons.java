package io.github.wetypeglass;

import android.content.res.ColorStateList;
import android.graphics.BlendMode;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Objects;

/** Keep Android's existing vector rasters through a 4.0.2 tool grid rebind. */
final class ToolIcons {
    private static final int VERIFIED_SDK = 37; // Android 17
    private static final int MAX_GRID_DEPTH = 11;
    private static final int MAX_SAVED_ICONS = 7;
    private static final int REBIND_TRAVERSALS = 4;

    // Static XML vectors verified in WeType 60201. Never match by position,
    // label or image size. The user can rearrange the tools.
    private static boolean supported(int res) {
        return switch (res) {
            case 0x7f080225, 0x7f080227, 0x7f080229, 0x7f080231, // phrases, clipboard, emoji, handwriting
                 0x7f080237, 0x7f08023c, 0x7f08023f -> true;    // QWERTY, voice, edit toolbar
            default -> false;
        };
    }

    private static final class Saved {
        final WeakReference<ImageView> view;
        final WeakReference<VectorDrawable> vector;
        final int id;
        final ColorStateList tint;
        final BlendMode mode;

        Saved(ImageView image, VectorDrawable icon, int resource) {
            view = new WeakReference<>(image);
            vector = new WeakReference<>(icon);
            id = resource;
            tint = image.getImageTintList();
            mode = image.getImageTintBlendMode();
        }

        boolean matches(ImageView image, VectorDrawable a, VectorDrawable b) {
            return fixed(a) && fixed(b) && Objects.equals(tint, image.getImageTintList())
                    && mode == image.getImageTintBlendMode() && a.getColorFilter().equals(b.getColorFilter())
                    && a.getLayoutDirection() == b.getLayoutDirection()
                    && a.getIntrinsicWidth() == b.getIntrinsicWidth() && a.getIntrinsicHeight() == b.getIntrinsicHeight()
                    && a.getBounds().equals(b.getBounds());
        }
    }

    private static boolean fixed(VectorDrawable d) {
        return !d.isStateful() && !d.isAutoMirrored() && d.getChangingConfigurations() == 0
                && d.getLevel() == 0 && d.getAlpha() == 255 && d.getColorFilter() instanceof PorterDuffColorFilter;
    }

    private final Saved[] saved = new Saved[MAX_SAVED_ICONS];
    private int count, remaining;
    private Field resource;
    private Method update;
    // The private ImageView binding is specific to the verified framework version.
    private boolean disabled = Build.VERSION.SDK_INT != VERIFIED_SDK;

    void remember(View grid) {
        if (disabled) return;
        clear();
        try {
            if (resource == null) {
                // setImageDrawable discards the resource ID. Use the binding
                // step of setImageResource without writing framework fields.
                resource = ImageView.class.getDeclaredField("mResource");
                resource.setAccessible(true);
                update = ImageView.class.getDeclaredMethod("updateDrawable", Drawable.class);
                update.setAccessible(true);
            }
            visit(grid, 0, false);
        } catch (Throwable e) {
            disable();
        }
    }

    // Walk just the validated grid once after settling, then at most once
    // when WeType replaces its rows. No hierarchy walks on animation ticks.
    private void visit(View v, int depth, boolean replacement) throws ReflectiveOperationException {
        if (depth > MAX_GRID_DEPTH || v.getVisibility() != View.VISIBLE) return;
        if (v.getClass() == ImageView.class) {
            ImageView image = (ImageView) v;
            if (!(image.getDrawable() instanceof VectorDrawable icon) || !fixed(icon)
                    || icon.getCallback() != image) return;
            int id = resource.getInt(image);
            if (!supported(id)) return;
            if (!replacement) {
                saved[count++] = new Saved(image, icon, id);
            } else {
                for (int i = 0; i < count; i++) {
                    if (saved[i].id == id) {
                        transfer(saved[i], image, icon);
                        break;
                    }
                }
            }
        } else if (v instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount() && (replacement || count < saved.length); i++) {
                visit(group.getChildAt(i), depth + 1, replacement);
            }
        }
    }

    // The incoming page must draw as usual on the input frame. Only a
    // subsequent row replacement can benefit from the retired vectors.
    void opening() {
        if (count > 0) remaining = REBIND_TRAVERSALS;
    }

    // A second set of rows can arrive one to three traversals later. Check
    // for detachment only during that handoff, without requesting any frames.
    void follow(View grid) {
        if (remaining == 0) return;
        try {
            for (int i = 0; i < count; i++) {
                ImageView image = saved[i].view.get();
                if (image != null && !image.isAttachedToWindow()) {
                    visit(grid, 0, true);
                    clear();
                    return;
                }
            }
            if (--remaining == 0) clear();
        } catch (Throwable e) {
            disable();
        }
    }

    private void transfer(Saved slot, ImageView next, VectorDrawable fresh) throws ReflectiveOperationException {
        ImageView old = slot.view.get();
        VectorDrawable icon = slot.vector.get();
        // Use only a resource the host already released. Neither the old
        // row nor any other owner may still be using this drawable.
        if (old == null || old == next || old.isAttachedToWindow() || icon == null
                || icon.getCallback() != null || !slot.matches(next, icon, fresh)) return;
        bind(next, slot.id, fresh, icon);
    }

    private void bind(ImageView image, int id, Drawable from, Drawable to) throws ReflectiveOperationException {
        boolean bound = false;
        try {
            update.invoke(image, to);
            bound = image.getDrawable() == to && to.getCallback() == image && resource.getInt(image) == id;
            if (!bound) throw new IllegalStateException("unexpected image binding");
        } finally {
            if (!bound && (image.getDrawable() != from || from.getCallback() != image || resource.getInt(image) != id)) {
                image.setImageDrawable(from);
                image.setImageResource(id);
            }
        }
    }

    void endTransition() {
        if (remaining > 0) clear();
    }

    private void disable() {
        disabled = true;
        clear();
    }

    void clear() {
        remaining = 0;
        while (count > 0) saved[--count] = null;
    }
}
