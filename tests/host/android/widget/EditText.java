package android.widget;

import android.os.Bundle;

public class EditText extends android.view.View {
    private Bundle extras;
    public Bundle getInputExtras(boolean create) {
        if (create && extras == null) extras = new Bundle();
        return extras;
    }
}
