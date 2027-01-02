package android.graphics;

public final class Bitmap {
    public static final int DENSITY_NONE = 0;
    public enum Config { ARGB_8888 }
    public static Bitmap createBitmap(int w, int h, Config c) { return new Bitmap(); }
    public void setDensity(int d) {}
    public void setPixel(int x, int y, int color) {}
    public void setPixels(int[] pixels, int offset, int stride, int x, int y, int w, int h) {}
}
