package android.widget;

import android.content.res.ColorStateList;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.view.View;

public class ImageView extends View implements Drawable.Callback {
    private Drawable drawable;
    public ColorFilter colorFilter;
    public ColorStateList tintList;
    public Drawable getDrawable() { return drawable; }
    public ColorFilter getColorFilter() { return colorFilter; }
    public ColorStateList getImageTintList() { return tintList; }
    public void setImageDrawable(Drawable value) {
        if (drawable != null) drawable.setCallback(null);
        drawable = value;
        if (value != null) value.setCallback(this);
    }
}
