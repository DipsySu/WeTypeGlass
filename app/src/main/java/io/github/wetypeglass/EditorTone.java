package io.github.wetypeglass;

import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.TextAppearanceInfo;

/** 单次聚焦的输入框明暗探测器，通过系统文本外观回调识别前景文字亮度。 */
final class EditorTone {
    private int identity;
    private int tone;
    private boolean enabled, checked, pending;

    void enable() { enabled = true; }

    void clear() {
        identity = tone = 0;
        checked = pending = false;
    }

    static boolean allowTextEffects(int inputType, int imeOptions, boolean studioTrial) {
        if ((inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        if (!studioTrial && (imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        int variation = inputType & InputType.TYPE_MASK_VARIATION;
        return variation != InputType.TYPE_TEXT_VARIATION_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    }

    private static boolean eligible(EditorInfo e) {
        if (e == null || e.inputType == InputType.TYPE_NULL
                || "com.heytap.quicksearchbox".equals(e.packageName)
                || (e.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        int type = e.inputType & InputType.TYPE_MASK_CLASS;
        int variation = e.inputType & InputType.TYPE_MASK_VARIATION;
        if (type == InputType.TYPE_CLASS_NUMBER)
            return variation != InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return allowTextEffects(e.inputType, e.imeOptions, false);
    }

    private void request(InputMethodService service, EditorInfo editor) {
        clear();
        identity = System.identityHashCode(editor);
        checked = true;
        if (!eligible(editor)) return;
        // Some editors only support the combined-flags overload. Ask once,
        // filtered to appearance. No monitoring, unfiltered retry or polling.
        try {
            InputConnection connection = service.getCurrentInputConnection();
            pending = connection != null && connection.requestCursorUpdates(
                    InputConnection.CURSOR_UPDATE_IMMEDIATE |
                    InputConnection.CURSOR_UPDATE_FILTER_TEXT_APPEARANCE);
        } catch (RuntimeException ignored) { pending = false; }
    }

    boolean accept(InputMethodService service, CursorAnchorInfo update) {
        if (!pending || update == null ||
                identity != System.identityHashCode(service.getCurrentInputEditorInfo())) return false;
        TextAppearanceInfo appearance = update.getTextAppearanceInfo();
        if (appearance == null) return false;
        pending = false;
        int color = appearance.getTextColor();
        tone = classify(color);
        return tone != 0;
    }

    // Ignore transparent, coloured and mid-grey glyphs. They are weak
    // evidence of the background, especially in rich-text editors.
    static int classify(int argb) {
        int r = (argb >>> 16) & 255, g = (argb >>> 8) & 255, b = argb & 255;
        int lo = Math.min(r,Math.min(g,b)), hi = Math.max(r,Math.max(g,b));
        if ((argb >>> 24) < 144 || hi-lo > 48) return 0;
        int y = (54*r+183*g+19*b) >> 8;
        return y >= 174 ? -1 : y <= 92 ? 1 : 0;
    }

    boolean daylight(InputMethodService service, EditorInfo editor, boolean fallback) {
        if (!enabled) return fallback;
        if (!checked || identity != System.identityHashCode(editor)) request(service,editor);
        return tone == 0 ? fallback : tone > 0;
    }
}
