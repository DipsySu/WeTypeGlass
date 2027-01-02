package io.github.wetypeglass;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** The editor stays attached while the live palette and controls change. */
final class StudioTryout {
    private final Activity host;
    private final StudioUi ui;
    private final StudioState state;
    private final EditText field;
    private final TryoutPanel panel = new TryoutPanel();
    private final LinearLayout choices, sliders;
    private final HorizontalScrollView strip;
    private final Runnable publish, commit;
    private final Handler main = new Handler(Looper.getMainLooper());

    private StudioTryout(Activity host, StudioUi ui, StudioState state, Runnable publish, Runnable commit) {
        this.host = host;
        this.ui = ui;
        this.state = state;
        this.publish = publish;
        this.commit = commit;
        field = new EditText(host);
        choices = ui.row();
        sliders = ui.column();
        strip = new HorizontalScrollView(host);
    }

    static void show(Activity host, StudioUi ui, StudioState state, GlassStyle custom, Runnable publish,
                     Runnable commit, Runnable closed) {
        new StudioTryout(host,ui,state,publish,commit).open(custom,closed);
    }

    private void open(GlassStyle custom, Runnable closed) {
        StudioUi.Picker picker = ui.new Picker("键盘试打");
        LinearLayout label = ui.row();
        label.addView(ui.text((ui.light ? "浅色" : "深色")+" · 关闭后清空文字",13,ui.muted),ui.flex(WRAP_CONTENT));
        TextView clear = ui.action("清空文字",13,ui.sea,this::clear);
        ui.glyph(clear,StudioIcon.Kind.RESET,16,false);
        label.addView(clear,ui.size(WRAP_CONTENT,44));
        picker.body.addView(label,ui.full(WRAP_CONTENT));

        field.setHint("在这里试试手感…");
        field.setTextSize(17);
        field.setTextColor(ui.light ? 0xff172126 : 0xffedf4fa);
        field.setHintTextColor(ui.muted);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setSingleLine(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setPrivateImeOptions(ui.light ? "wetypeglass.test.light" : "wetypeglass.test.dark");
        if (knownIme(host.getSystemService(InputMethodManager.class))) panel.connect(field);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setSaveEnabled(false);
        field.setFreezesText(false);
        field.setForceDarkAllowed(false);
        GradientDrawable surface = ui.shape(ui.soft,16);
        surface.setStroke(Math.max(1,ui.dp(.7f)),ui.line);
        field.setBackground(surface);
        ui.pad(field,14,10,14,10);
        picker.body.addView(field,ui.full(ui.largeType ? 102 : 84));

        strip.setHorizontalScrollBarEnabled(false);
        strip.setFillViewport(false);
        strip.addView(choices);
        ui.pad(strip,0,9,0,0);
        picker.body.addView(strip,ui.full(WRAP_CONTENT));
        picker.body.addView(sliders,ui.full(WRAP_CONTENT));
        populate(custom);

        picker.setOnShowListener(ignored -> {
            picker.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            field.requestFocus();
            main.post(this::showKeyboard);
            main.post(this::revealColor);
        });
        picker.onRelease(() -> {
            main.removeCallbacksAndMessages(null);
            field.setText("");
            field.clearFocus();
        });
        picker.setOnDismissListener(ignored -> {
            commit.run();
            closed.run();
        });
        picker.show();
    }

    private void populate(GlassStyle draft) {
        GlassStyle s = state.current();
        RecentColors.Pick custom = RecentColors.Pick.from(draft);
        for (int i=0;i<=GlassStyle.MAX_GRADIENT;i++) {
            int id = i;
            LinearLayout item = ui.column();
            ui.pad(item,4,4,4,2);
            String label = id == GlassStyle.CUSTOM ? GradientPalette.label(draft) : GradientPalette.NAMES[id];
            item.setContentDescription(label);
            View sample = new View(host);
            GlassStyle swatch = id==GlassStyle.CUSTOM ? draft : s;
            sample.setBackground(MistArtwork.swatch(id,swatch,ui.dp(10)));
            item.addView(sample,ui.full(33));
            TextView name = ui.text(label,12,ui.muted);
            name.setGravity(Gravity.CENTER);
            item.addView(name,ui.full(ui.largeType ? 32 : 24));
            ui.wire(item,() -> {
                if (id == state.current().gradient) return;
                GlassStyle current = state.current();
                if (id==GlassStyle.CUSTOM) custom.select(state);
                else state.gradient(id,current.hue1,current.hue2);
                StudioPalette.remember(host,state);
                finishEdit();
                refreshControls();
                revealColor();
            });
            choices.addView(item,ui.size(ui.largeType ? 78 : 60,WRAP_CONTENT));
        }
        refreshControls();
    }

    private void refreshControls() {
        GlassStyle s = state.current();
        for (int i=0;i<choices.getChildCount();i++) {
            LinearLayout item = (LinearLayout) choices.getChildAt(i);
            boolean active = i == s.gradient;
            item.setSelected(active);
            TextView name = (TextView) item.getChildAt(1);
            name.setTextColor(active ? ui.sea : ui.muted);
            GradientDrawable edge = ui.shape(Color.TRANSPARENT,14);
            if (active) edge.setStroke(ui.dp(1.5f),ui.sea);
            item.setBackground(edge);
        }
        sliders.removeAllViews();
        ui.slider(sliders,"渐变强度",0,100,s.strength,"%",s.gradient!=0,StudioPalette.ramp(ui,s),
                value -> adjust(StudioState.Dial.STRENGTH,value),this::finishEdit);
        ui.slider(sliders,"透光度",0,80,s.transparency,"%",true,
                value -> adjust(StudioState.Dial.TRANSPARENCY,value),this::finishEdit);
    }

    private void revealColor() {
        View current = choices.getChildAt(state.current().gradient);
        strip.scrollTo(Math.max(0,current.getLeft()-(strip.getWidth()-current.getWidth())/2),0);
    }

    private void adjust(StudioState.Dial kind,int value) {
        state.adjust(kind,value);
        // Coalesce writes without waiting for the finger to stop moving.
        // Only a finished gesture enters StudioHistory.
        if (!main.hasCallbacks(publish)) main.postDelayed(publish,48);
    }

    private void finishEdit() {
        main.removeCallbacks(publish);
        commit.run();
    }

    private void clear() {
        field.getText().clear();
        field.requestFocus();
        InputMethodManager input = host.getSystemService(InputMethodManager.class);
        WindowInsets insets = field.getRootWindowInsets();
        if (insets == null || !insets.isVisible(WindowInsets.Type.ime())) {
            main.post(this::showKeyboard);
        } else if (panel.canReset() && knownIme(input) && input.isActive(field)) {
            // WeType 4.0.2 keeps preedit across a plain restartInput. A
            // change of text variation discards it. Never insert a marker,
            // hide the keyboard or leave the temporary mode on the editor.
            int previous = field.getInputType();
            try {
                field.setRawInputType(previous | InputType.TYPE_TEXT_VARIATION_FILTER);
                input.restartInput(field);
            } finally {
                field.setRawInputType(previous);
                input.restartInput(field);
            }
        }
    }

    private boolean knownIme(InputMethodManager input) {
        if (Build.VERSION.SDK_INT < 34 || input == null) return false;
        try {
            InputMethodInfo ime = input.getCurrentInputMethodInfo();
            return ime != null && StyleProvider.TARGET.equals(ime.getPackageName())
                    && host.getPackageManager().getPackageInfo(StyleProvider.TARGET,0).getLongVersionCode()
                    == KeyBubbles.VERIFIED_HOST_VERSION;
        } catch (PackageManager.NameNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    private void showKeyboard() {
        if (!field.isAttachedToWindow() || !field.hasFocus()) return;
        InputMethodManager input = host.getSystemService(InputMethodManager.class);
        if (input != null) input.showSoftInput(field,InputMethodManager.SHOW_IMPLICIT);
    }
}
