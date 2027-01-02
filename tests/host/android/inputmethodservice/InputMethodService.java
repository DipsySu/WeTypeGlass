package android.inputmethodservice;

import android.view.inputmethod.EditorInfo;

public class InputMethodService {
    public EditorInfo editor;
    public EditorInfo getCurrentInputEditorInfo() { return editor; }
}
