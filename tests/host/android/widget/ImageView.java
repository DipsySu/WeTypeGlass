package android.widget;

import android.graphics.drawable.Drawable;
import android.view.View;

public class ImageView extends View implements Drawable.Callback {
    private Drawable drawable;
    public Drawable getDrawable() { return drawable; }
    public void setImageDrawable(Drawable value) {
        if (drawable != null) drawable.setCallback(null);
        drawable = value;
        if (value != null) value.setCallback(this);
    }
}
