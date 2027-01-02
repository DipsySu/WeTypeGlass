package android.graphics.drawable;

public class Drawable {
    public interface Callback {}
    private Callback callback;
    public void setCallback(Callback owner) { callback = owner; }
    public Callback getCallback() { return callback; }
    public int getIntrinsicWidth() { return -1; }
    public int getIntrinsicHeight() { return -1; }
}
