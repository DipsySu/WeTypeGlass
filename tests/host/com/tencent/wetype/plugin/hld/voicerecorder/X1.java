package com.tencent.wetype.plugin.hld.voicerecorder;

import android.widget.ImageView;
import com.airbnb.lottie.K;
import de.robv.android.xposed.XposedBridge;
import kotlin.coroutines.d;

/** Only the request constructor and accessors seen by the recorder hook. */
public final class X1 {
    public ImageView view;
    public K drawable;
    public static K a(X1 target) { return target.drawable; }
    public static ImageView b(X1 target) { return target.view; }

    public static final class c {
        public c(X1 target, int resource, d continuation) {
            XposedBridge.afterConstructor(c.class, false, target, resource, continuation);
        }
    }
}
