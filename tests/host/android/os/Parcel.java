package android.os;

/** ResultReceiver transport only. */
public class Parcel {
    ResultReceiver peer;
    public static Parcel obtain() { return new Parcel(); }
    public void setDataPosition(int position) {
        if (position != 0) throw new AssertionError("unexpected parcel offset");
    }
    public void recycle() { peer = null; }
}
