package io.github.wetypeglass;

import android.view.MotionEvent;

/** The studio sample has single-finger gestures only. Never transfer a drag or hold. */
final class PreviewGesture {
    static final int IGNORE = -1;
    private boolean active;

    int action(int action, int pointers) {
        if (action == MotionEvent.ACTION_DOWN) active = true;
        if (!active) return IGNORE;
        if (pointers != 1 || action == MotionEvent.ACTION_POINTER_DOWN
                || action == MotionEvent.ACTION_POINTER_UP) action = MotionEvent.ACTION_CANCEL;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) active = false;
        return action;
    }
}
