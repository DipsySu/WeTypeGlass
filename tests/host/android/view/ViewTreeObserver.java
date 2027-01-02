package android.view;

public class ViewTreeObserver {
    public interface OnPreDrawListener { boolean onPreDraw(); }
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
    public OnPreDrawListener draw;
    public OnGlobalLayoutListener layout;

    public void addOnPreDrawListener(OnPreDrawListener o) {
        if (draw != null) throw new AssertionError("duplicate draw listener");
        draw = o;
    }
    public void removeOnPreDrawListener(OnPreDrawListener o) { if (draw == o) draw = null; }
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener o) {
        if (layout != null) throw new AssertionError("duplicate layout listener");
        layout = o;
    }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener o) { if (layout == o) layout = null; }
    public boolean isAlive() { return true; }
}
