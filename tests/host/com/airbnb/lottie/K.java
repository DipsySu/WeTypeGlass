package com.airbnb.lottie;

import android.graphics.drawable.Drawable;

public class K extends Drawable {
    public j composition;
    public int writes;

    @Override public int getIntrinsicWidth() { return composition == null ? -1 : 48; }
    @Override public int getIntrinsicHeight() { return composition == null ? -1 : 48; }
    public boolean s0(j value) {
        writes++;
        composition = value;
        return true;
    }
}
