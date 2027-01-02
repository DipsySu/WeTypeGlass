package android.view;

import android.content.res.Resources;

/** Mutable values for the host's layout and pre-draw callbacks. */
public class View {
    public static final int VISIBLE = 0, GONE = 8, LAYOUT_DIRECTION_LTR = 0;
    public boolean attached = true, shown = true;
    public int w = 1272, h = 820, x, y;
    public int visibility = VISIBLE;
    public View pages, strip, parent;
    public Runnable pending;
    public final ViewTreeObserver tree = new ViewTreeObserver();
    private float alpha = 1f, translationX, translationY;
    private android.graphics.drawable.Drawable background;

    public android.graphics.drawable.Drawable getBackground() { return background; }
    public void setBackground(android.graphics.drawable.Drawable value) { background = value; }
    public View findViewById(int id) { return id == Resources.PAGES ? pages : strip; }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public int getLeft() { return x; }
    public int getVisibility() { return visibility; }
    public int getWindowVisibility() { return VISIBLE; }
    public int getLayoutDirection() { return LAYOUT_DIRECTION_LTR; }
    public float getAlpha() { return alpha; }
    public void setAlpha(float value) { alpha = value; }
    public float getTranslationX() { return translationX; }
    public void setTranslationX(float value) { translationX = value; }
    public float getTranslationY() { return translationY; }
    public void setTranslationY(float value) { translationY = value; }
    public boolean isShown() {
        return attached && shown && visibility == VISIBLE && (parent == null || parent.isShown());
    }
    public ViewTreeObserver getViewTreeObserver() { return tree; }
    public boolean isSelected() { return false; }
    public boolean isAttachedToWindow() { return attached; }
    public View getRootView() { return this; }
    public Object getParent() { return parent; }
    public int getId() { return 0; }
    public android.content.Context getContext() { return new android.content.Context(null); }
    public Resources getResources() { return new Resources(); }
    public void getLocationInWindow(int[] pos) { pos[0] = x; pos[1] = y; }
    public void postOnAnimation(Runnable r) { pending = r; }
    public void postOnAnimationDelayed(Runnable r, long delay) { pending = r; }
    public boolean removeCallbacks(Runnable r) { if (pending == r) pending = null; return true; }
}
