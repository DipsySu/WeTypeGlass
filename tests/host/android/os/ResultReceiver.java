package android.os;

import java.util.ArrayList;
import java.util.List;

/** A framework proxy routes the one-bit reply to the original receiver. */
public class ResultReceiver {
    public static final Creator CREATOR = new Creator();
    public static final class Creator {
        public ResultReceiver createFromParcel(Parcel source) {
            ResultReceiver proxy = new ResultReceiver(null);
            proxy.target = source.peer;
            return proxy;
        }
    }

    private ResultReceiver target;
    public final List<Integer> replies = new ArrayList<>();

    public ResultReceiver(Handler handler) {}
    public void writeToParcel(Parcel parcel, int flags) { parcel.peer = this; }
    public void send(int code, Bundle data) {
        if (target != null) { target.send(code,data); return; }
        if ((code != 0 && code != 1) || data != null) throw new AssertionError("unexpected trial payload");
        replies.add(code);
        onReceiveResult(code,data);
    }
    protected void onReceiveResult(int code, Bundle data) {}
}
