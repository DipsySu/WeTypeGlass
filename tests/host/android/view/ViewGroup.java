package android.view;

public class ViewGroup extends View {
    private View[] children = {};
    public int paddingLeft, scroll;
    public boolean canScrollBack;

    public void children(View... views) {
        for (View old : children) old.parent = null;
        children = views;
        for (View child : views) child.parent = this;
    }

    public int getChildCount() { return children.length; }
    public int indexOfChild(View view) {
        for (int i = 0; i < children.length; i++) if (children[i] == view) return i;
        return -1;
    }
    public View getChildAt(int i) { return children[i]; }
    public int getPaddingLeft() { return paddingLeft; }
    public boolean canScrollHorizontally(int direction) { return direction == -1 && canScrollBack; }
    public void scrollBy(int x, int y) { scroll += x; }
}
