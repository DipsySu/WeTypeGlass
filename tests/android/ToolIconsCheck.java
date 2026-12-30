package io.github.wetypeglass;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.lang.reflect.Field;

/** Invoke on the UI thread of a diagnostic 60201 build. Only uses detached test views. */
final class ToolIconsCheck {
    private static final int PHRASES = 0x7f080225, CLIPBOARD = 0x7f080227;
    private enum Case { SAME, RESOURCE, FILTER, TINT, SIZE, BUSY, CLEAR, REPEAT, INTERRUPTED,
                        STILL_OWNED, NO_OPEN, ALPHA, HIDDEN }

    static String run(View grid) {
        try {
            Field resource = ImageView.class.getDeclaredField("mResource");
            resource.setAccessible(true);
            for (Case test : Case.values()) check(grid.getContext(),test,resource);
            return "PASS " + Case.values().length + " tool icon bindings";
        } catch (Throwable e) {
            return "FAIL " + e;
        }
    }

    private static ImageView make(Context context, int id) {
        ImageView image = new ImageView(context);
        image.setColorFilter(Color.BLACK,PorterDuff.Mode.SRC_ATOP);
        image.setImageResource(id);
        return image;
    }

    private static void check(Context context, Case test, Field resource) throws IllegalAccessException {
        FrameLayout page = new FrameLayout(context);
        ImageView row = make(context,PHRASES);
        page.addView(row);
        Drawable cached = row.getDrawable();
        ToolIcons icons = new ToolIcons();
        icons.remember(page);
        if (test != Case.STILL_OWNED) {
            row.setImageDrawable(null);
            row.setImageResource(PHRASES);
        }
        Drawable first = row.getDrawable();
        if (test != Case.NO_OPEN) icons.opening();
        if (row.getDrawable() != first || first.getCallback() != row || resource.getInt(row) != PHRASES)
            throw new AssertionError(test + " changed input frame");

        page.removeView(row);
        int id = test == Case.RESOURCE ? CLIPBOARD : PHRASES;
        ImageView next = make(context,id);
        page.addView(next);
        if (test == Case.FILTER) next.setColorFilter(Color.WHITE,PorterDuff.Mode.SRC_ATOP);
        if (test == Case.TINT) next.setImageTintList(ColorStateList.valueOf(Color.RED));
        if (test == Case.SIZE) next.getDrawable().setBounds(0,0,32,48);
        if (test == Case.ALPHA) next.setImageAlpha(80);
        if (test == Case.HIDDEN) next.setVisibility(View.GONE);
        if (test == Case.CLEAR) icons.clear();
        if (test == Case.INTERRUPTED) icons.endTransition();
        if (test == Case.REPEAT) icons.follow(new FrameLayout(context));
        ImageView owner = new ImageView(context);
        if (test == Case.BUSY) owner.setImageDrawable(cached);
        Drawable fresh = next.getDrawable();
        if (!(cached instanceof VectorDrawable) || !(fresh instanceof VectorDrawable) || cached == fresh)
            throw new AssertionError(test + " fixture");
        icons.follow(page);
        Drawable expected = test == Case.SAME ? cached : fresh;
        if (next.getDrawable() != expected || resource.getInt(next) != id || expected.getCallback() != next
                || row.getDrawable() != first || first.getCallback() != row || resource.getInt(row) != PHRASES)
            throw new AssertionError(test + " resource or binding");
        if (test == Case.SAME && fresh.getCallback() != null) throw new AssertionError("stale callback");
        if (test == Case.BUSY && cached.getCallback() != owner) throw new AssertionError("stolen callback");
    }
}
