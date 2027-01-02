package io.github.wetypeglass;

import static android.view.MotionEvent.*;

/** MotionEvent action constants are inlined. No Android runtime is required. */
public final class PreviewGestureTest {
    private final PreviewGesture gesture = new PreviewGesture();

    private void event(int action, int count, int expected) {
        if (gesture.action(action,count) != expected)
            throw new AssertionError("unexpected action " + action + " with " + count + " fingers");
    }

    private void run() {
        event(ACTION_DOWN,1,ACTION_DOWN);
        event(ACTION_MOVE,1,ACTION_MOVE);
        event(ACTION_POINTER_DOWN,2,ACTION_CANCEL);
        event(ACTION_POINTER_UP,2,PreviewGesture.IGNORE);
        event(ACTION_MOVE,1,PreviewGesture.IGNORE);
        event(ACTION_UP,1,PreviewGesture.IGNORE);
        event(ACTION_DOWN,1,ACTION_DOWN);
        event(ACTION_UP,1,ACTION_UP);
        event(ACTION_DOWN,1,ACTION_DOWN);
        event(ACTION_POINTER_UP,2,ACTION_CANCEL);
        event(ACTION_DOWN,1,ACTION_DOWN);
        event(ACTION_MOVE,2,ACTION_CANCEL);
        event(ACTION_MOVE,1,PreviewGesture.IGNORE);
        event(ACTION_DOWN,1,ACTION_DOWN);
        event(ACTION_CANCEL,1,ACTION_CANCEL);
        event(ACTION_UP,1,PreviewGesture.IGNORE);
    }

    public static void main(String[] args) { new PreviewGestureTest().run(); }
}
