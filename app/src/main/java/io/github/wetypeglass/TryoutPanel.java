package io.github.wetypeglass;

import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Parcel;
import android.os.ResultReceiver;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;

import java.lang.ref.WeakReference;
import java.util.function.BooleanSupplier;

/** One bit for the disposable studio editor only. No text, panel ID or input events. */
final class TryoutPanel extends ResultReceiver {
    private static final String EXTRA = "io.github.wetypeglass.tryout.canReset";
    private volatile boolean enabled;

    TryoutPanel() { super(null); }

    void connect(EditText field) {
        // The host and Android can only unmarshal framework classes.
        Parcel copy = Parcel.obtain();
        try {
            writeToParcel(copy,0);
            copy.setDataPosition(0);
            field.getInputExtras(true).putParcelable(EXTRA,ResultReceiver.CREATOR.createFromParcel(copy));
        } finally { copy.recycle(); }
    }

    boolean canReset() { return enabled; }

    @Override protected void onReceiveResult(int code,Bundle ignored) { enabled = code == 1; }

    static final class Watcher {
        private final BooleanSupplier ordinaryToolbar;
        private InputMethodService trial;
        private WeakReference<ResultReceiver> connection;
        private boolean previous;
        private boolean synchronizedOnce;

        Watcher(BooleanSupplier ordinaryToolbar) { this.ordinaryToolbar = ordinaryToolbar; }

        private static ResultReceiver receiver(InputMethodService service) {
            EditorInfo editor = service.getCurrentInputEditorInfo();
            if (editor == null || editor.extras == null
                    || !("wetypeglass.test.light".equals(editor.privateImeOptions)
                    || "wetypeglass.test.dark".equals(editor.privateImeOptions))
                    || !ModuleIdentity.AUTHORITY.equals(editor.packageName+".style")) return null;
            return editor.extras.getParcelable(EXTRA,ResultReceiver.class);
        }

        void bind(InputMethodService service) {
            try {
                ResultReceiver target = receiver(service);
                if (target == null) { stop(); return; }
                // The same IME service can outlive several identical trial
                // sheets. Each new field needs its own initial capability.
                if (trial == service && connection != null && connection.get() == target) return;
                trial = service;
                connection = new WeakReference<>(target);
                previous = synchronizedOnce = false;
            } catch (RuntimeException unavailable) { stop(); }
        }

        // Only inspect the two structural children, never the list items.
        private static boolean hasPinyinRail(View keyboard) {
            if (!(keyboard instanceof ViewGroup group)
                    || !group.getClass().getName().equals("com.tencent.wetype.plugin.hld.keyboard.S6AlternativeWordsKeyboard")
                    || !(group.getChildAt(0) instanceof ViewGroup layout)) return false;
            View rail = layout.getChildAt(0);
            return rail != null && rail.isShown() && rail.getWidth() > 0
                    && rail.getClass().getName().equals("com.tencent.wetype.plugin.hld.alternative.ImeAlternativePyScrollView");
        }

        void update(ViewGroup pages) {
            if (trial == null) return;
            try {
                View keyboard = null;
                for (int i=pages.getChildCount()-1;i>=0;i--) {
                    if (!(pages.getChildAt(i) instanceof ViewGroup page) || page.getChildCount()!=1
                            || page.getAlpha()!=1f || !page.isShown()) continue;
                    View keys = page.getChildAt(0);
                    if (keys.isShown() && keys.getHeight()>0) {
                        keyboard = keys;
                        break;
                    }
                }
                String name = keyboard == null ? null : keyboard.getClass().getName();
                // Restarting an idle editor can undo a temporary globe-key
                // layout. A verified ordinary toolbar excludes preedit. Do
                // not infer anything from the candidate text or its length.
                boolean rail = hasPinyinRail(keyboard);
                boolean enable = PanelMotion.resetPinyin(name,rail) && (rail || !ordinaryToolbar.getAsBoolean());
                if (synchronizedOnce && enable == previous) return;
                // Recheck ownership before sending. The weak identity check
                // never keeps the editor or its receiver alive.
                ResultReceiver target = receiver(trial);
                if (target == null || target != connection.get()) { stop(); return; }
                target.send(enable ? 1 : 0,null);
                previous = enable;
                synchronizedOnce = true;
            } catch (RuntimeException unavailable) { stop(); }
        }

        void stop() {
            if (trial != null && previous) {
                try {
                    ResultReceiver target = receiver(trial);
                    if (target != null && target == connection.get()) target.send(0,null);
                } catch (RuntimeException disconnected) { /* Already gone. */ }
            }
            trial = null;
            connection = null;
            previous = synchronizedOnce = false;
        }
    }
}
