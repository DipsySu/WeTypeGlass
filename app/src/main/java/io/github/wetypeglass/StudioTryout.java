package io.github.wetypeglass;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** A disposable native text field for checking the active keyboard appearance. */
final class StudioTryout {
    private StudioTryout() {}

    static void show(Activity host, StudioUi ui) {
        StudioUi.Picker picker = ui.new Picker("键盘试打");
        picker.note((ui.light ? "浅色" : "深色")+"试打 · 使用当前输入法，关闭后清空。雾光不会保存试打内容。");

        LinearLayout label = ui.row();
        TextView title = ui.bold("试试输入", 15, ui.ink);
        label.addView(title, ui.flex(WRAP_CONTENT));
        EditText field = new EditText(host);
        TextView clear = ui.action("清空",13,ui.sea,() -> {
            field.setText("");
            field.requestFocus();
            showKeyboard(host,field);
        });
        ui.glyph(clear, StudioIcon.Kind.RESET, 16, false);
        label.addView(clear, ui.size(WRAP_CONTENT, 44));
        picker.body.addView(label, ui.full(44));

        field.setHint("在这里输入几句话…");
        field.setTextSize(17);
        field.setTextColor(ui.light ? 0xff172126 : 0xffedf4fa);
        field.setHintTextColor(ui.muted);
        field.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        field.setMinLines(ui.largeType ? 3 : 4);
        field.setMaxLines(ui.largeType ? 5 : 7);
        field.setSingleLine(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        // Never request an editor snapshot from this private field.
        field.setPrivateImeOptions(ui.light ? "wetypeglass.test.light" : "wetypeglass.test.dark");
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setSaveEnabled(false);
        field.setFreezesText(false);
        field.setForceDarkAllowed(false);
        GradientDrawable fieldSurface = ui.shape(ui.soft, 18);
        fieldSurface.setStroke(Math.max(1, ui.dp(.7f)), ui.line);
        field.setBackground(fieldSurface);
        ui.pad(field, 15, 12, 15, 12);
        picker.body.addView(field, ui.full(ui.largeType ? 150 : 174));

        picker.setOnShowListener(ignored -> {
            picker.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            field.requestFocus();
            field.post(() -> showKeyboard(host, field));
        });
        picker.setOnDismissListener(ignored -> {
            field.setText("");
            field.clearFocus();
        });
        picker.show();
    }

    private static void showKeyboard(Activity host, EditText field) {
        InputMethodManager input = host.getSystemService(InputMethodManager.class);
        if (input != null) input.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
    }
}
