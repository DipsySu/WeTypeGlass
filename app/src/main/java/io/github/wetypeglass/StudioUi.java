package io.github.wetypeglass;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** 设置页与底部弹窗共用的基础控件与主题色板，支持就地状态更新。 */
final class StudioUi {
    final Activity host;
    final boolean light;
    final boolean dense;
    final boolean largeType;
    final int ink;
    final int muted;
    final int paper;
    final int raised;
    final int track;
    final int line;
    final int sea;
    final int soft;
    final int danger;
    private final float density;
    private final Pickers pickers;

    StudioUi(Activity host, boolean light, boolean dense, Pickers pickers) {
        this.host = host;
        this.light = light;
        this.dense = dense;
        this.pickers = pickers;
        largeType = host.getResources().getConfiguration().fontScale > 1.3f;
        density = host.getResources().getDisplayMetrics().density;
        ink = light ? 0xff182d37 : 0xffeff4fc;
        muted = light ? 0xff5d707d : 0xffa9b7c6;
        paper = light ? 0xfffcfdfe : 0xff151d29;
        raised = light ? Color.WHITE : 0xff273449;
        soft = light ? 0xfff0f4f7 : 0xff1e2939;
        line = light ? 0xffe6ecf0 : 0xff293240;
        track = light ? 0xffdee6ea : 0xff3a485a;
        sea = light ? 0xff087768 : 0xff7de2c9;
        danger = light ? 0xffba3446 : 0xffff9aa6;
    }

    int dp(float n) {
        return Math.round(n * density);
    }

    LinearLayout.LayoutParams size(int width, int height) {
        return new LinearLayout.LayoutParams(width < 0 ? width : dp(width), height < 0 ? height : dp(height));
    }

    LinearLayout.LayoutParams full(int height) {
        return size(MATCH_PARENT, height);
    }

    LinearLayout.LayoutParams flex(int height) {
        LinearLayout.LayoutParams lp = size(0, height);
        lp.weight = 1;
        return lp;
    }

    void pad(View v, int l, int t, int r, int b) {
        v.setPadding(dp(l), dp(t), dp(r), dp(b));
    }

    LinearLayout row() {
        LinearLayout box = new LinearLayout(host);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBaselineAligned(false);
        return box;
    }

    LinearLayout column() {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    TextView text(String label, int sp, int color) {
        TextView v = new TextView(host);
        v.setTextColor(color);
        v.setTextSize(sp);
        v.setText(label);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setIncludeFontPadding(false);
        v.setLineSpacing(dp(2), 1f);
        return v;
    }

    TextView bold(String label, int size, int color) {
        TextView v = text(label, size, color);
        v.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        return v;
    }

    TextView action(String name, int sp, int color, Runnable click) {
        TextView v = text(name, sp, color);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER);
        v.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
        wire(v, click);
        return v;
    }

    void wire(View v, Runnable click) {
        v.setFocusable(true);
        v.setForeground(new RippleDrawable(
                ColorStateList.valueOf(light ? 0x18087768 : 0x287de2c9),
                null,
                shape(Color.WHITE, 15)));
        v.setOnClickListener(ignored -> click.run());
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(
                    View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
    }

    StudioIcon icon(StudioIcon.Kind kind, int color, int size) {
        return new StudioIcon(kind, color, dp(size));
    }

    void glyph(TextView text, StudioIcon.Kind kind, int size, boolean after) {
        StudioIcon image = icon(kind, text.getCurrentTextColor(), size);
        text.setCompoundDrawablesWithIntrinsicBounds(after ? null : image, null, after ? image : null, null);
        text.setCompoundDrawablePadding(text.length() == 0 ? 0 : dp(5));
    }

    TextView iconButton(StudioIcon.Kind kind, String desc, int size, Runnable action) {
        TextView v = action("", 1, ink, action);
        v.setContentDescription(desc);
        v.setBackground(icon(kind, ink, size));
        v.setTooltipText(desc);
        return v;
    }

    GradientDrawable shape(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    GradientDrawable sheet() {
        GradientDrawable g = shape(paper, 0);
        float r = dp(28);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    View divider(LinearLayout box) {
        View rule = new View(host);
        rule.setBackgroundColor(line);
        box.addView(rule, new LinearLayout.LayoutParams(MATCH_PARENT, Math.max(1, dp(0.65f))));
        return rule;
    }

    LinearLayout caption(String title, String hint) {
        LinearLayout stack = column();
        stack.addView(text(title, 15, ink), full(WRAP_CONTENT));
        if (hint != null) {
            TextView t = text(hint, 12, muted);
            pad(t, 0, 4, 5, 0);
            stack.addView(t, full(WRAP_CONTENT));
        }
        return stack;
    }

    /** 支持就地更新开关状态与提示文案的句柄。 */
    static final class ToggleHandle {
        final Switch control;
        final TextView hint;
        private boolean suppress;

        ToggleHandle(Switch control, TextView hint) {
            this.control = control;
            this.hint = hint;
        }

        void setChecked(boolean checked) {
            if (control.isChecked() == checked) return;
            suppress = true;
            control.setChecked(checked);
            suppress = false;
        }
    }

    ToggleHandle toggle(LinearLayout box, String title, String hint, boolean enabled, Consumer<Boolean> change) {
        LinearLayout section = row();
        section.setMinimumHeight(dp(dense ? 64 : 76));
        pad(section, 0, 8, 0, 8);
        LinearLayout copy = caption(title, hint);
        section.addView(copy, flex(WRAP_CONTENT));
        Switch control = new Switch(host);
        control.setShowText(false);
        control.setContentDescription(title);
        control.setMinHeight(dp(48));
        control.setSwitchMinWidth(dp(46));
        GradientDrawable rail = shape(track, 16);
        rail.setSize(dp(46), dp(28));
        control.setTrackDrawable(rail);
        control.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{sea, track}));
        GradientDrawable knob = shape(Color.WHITE, 13);
        knob.setSize(dp(22), dp(22));
        knob.setStroke(Math.max(1, dp(.45f)), 0x16000000);
        control.setThumbDrawable(new InsetDrawable(knob, dp(3)) {
            @Override
            public boolean getPadding(Rect out) {
                out.setEmpty();
                return false;
            }

            @Override
            public Insets getOpticalInsets() {
                return Insets.NONE;
            }
        });
        control.setThumbTintList(null);
        control.setSplitTrack(false);
        control.setBackground(null);
        control.setChecked(enabled);
        ToggleHandle handle = new ToggleHandle(control, (TextView) copy.getChildAt(1));
        control.setOnCheckedChangeListener((b, on) -> {
            if (!handle.suppress) change.accept(on);
        });
        section.addView(control, size(WRAP_CONTENT, 48));
        section.setOnClickListener(v -> control.toggle());
        box.addView(section, full(WRAP_CONTENT));
        return handle;
    }

    /** 支持就地更新选中项的分段选择器句柄，点击时不销毁重建 View。 */
    final class SegmentHandle {
        final LinearLayout view;
        private final List<TextView> items;
        private int selected;

        SegmentHandle(LinearLayout view, List<TextView> items, int selected) {
            this.view = view;
            this.items = items;
            this.selected = selected;
            render();
        }

        void setSelected(int index) {
            if (selected == index) return;
            selected = index;
            render();
        }

        private void render() {
            for (int i = 0; i < items.size(); i++) {
                TextView item = items.get(i);
                boolean active = i == selected;
                item.setSelected(active);
                item.setTextColor(active ? sea : muted);
                item.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.create(Typeface.DEFAULT, 500, false));
                if (active) {
                    item.setBackground(shape(raised, 13));
                    item.setElevation(dp(1));
                } else {
                    item.setBackground(null);
                    item.setElevation(0);
                }
            }
        }
    }

    SegmentHandle choices(LinearLayout box, String label, String[] labels, int selected, IntConsumer choose) {
        TextView title = text(label, 14, muted);
        pad(title, 0, 13, 0, 8);
        box.addView(title, full(WRAP_CONTENT));
        SegmentHandle handle = segments(labels, selected, choose);
        LinearLayout.LayoutParams lp = full(WRAP_CONTENT);
        lp.bottomMargin = dp(13);
        box.addView(handle.view, lp);
        return handle;
    }

    SegmentHandle segments(String[] labels, int selected, IntConsumer choose) {
        LinearLayout group = column();
        group.setBackground(shape(soft, 16));
        pad(group, 3, 3, 3, 3);
        int columns = host.getResources().getConfiguration().fontScale > 1.15f
                || host.getResources().getConfiguration().screenWidthDp < 345
                ? 3 : labels.length;
        List<TextView> items = new ArrayList<>(labels.length);
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % columns == 0) {
                row = row();
                group.addView(row, full(largeType ? 48 : 40));
            }
            int index = i;
            TextView item = action(labels[i], 13, muted, () -> choose.accept(index));
            items.add(item);
            row.addView(item, flex(MATCH_PARENT));
        }
        return new SegmentHandle(group, items, selected);
    }

    /** 支持就地更新进度与启用态的滑块句柄。 */
    static final class SliderHandle {
        final SeekBar bar;
        final TextView number;
        private final String unit;

        SliderHandle(SeekBar bar, TextView number, String unit) {
            this.bar = bar;
            this.number = number;
            this.unit = unit;
        }

        void tint(int[] colors, int fallback) {
            LayerDrawable rail = (LayerDrawable) bar.getProgressDrawable();
            GradientDrawable track = (GradientDrawable) rail.getDrawable(0);
            track.setColors(colors == null ? new int[]{fallback, fallback} : colors);
        }

        void bind(int value, boolean enabled) {
            if (bar.getProgress() != value) bar.setProgress(value);
            bar.setEnabled(enabled);
            bar.setAlpha(enabled ? 1f : .4f);
            number.setText(enabled ? value + unit : "关闭");
        }
    }

    SliderHandle slider(LinearLayout box, String label, int min, int max, int value, String unit,
                        boolean enabled, IntConsumer update, Runnable commit) {
        return slider(box, label, min, max, value, unit, enabled, null, update, commit);
    }

    SliderHandle slider(LinearLayout box, String label, int min, int max, int value, String unit,
                        boolean enabled, int[] colors, IntConsumer update, Runnable commit) {
        return slider(box, label, min, max, value, unit, enabled, colors, "关闭", update, commit);
    }

    SliderHandle slider(LinearLayout box, String label, int min, int max, int value, String unit,
                        boolean enabled, int[] colors, String inactive, IntConsumer update, Runnable commit) {
        LinearLayout row = row();
        row.setMinimumHeight(dp(dense ? 54 : 63));
        TextView name = text(label, 15, ink);
        row.addView(name, size(WRAP_CONTENT, WRAP_CONTENT));
        SeekBar bar = new SeekBar(host);
        bar.setMin(min);
        bar.setMax(max);
        bar.setContentDescription(label);
        bar.setSplitTrack(false);
        boolean hue = max==359 && colors==null;
        GradientDrawable base = shape(track,6);
        if (hue) {
            colors = new int[13];
            for (int i=0;i<colors.length;i++)
                colors[i] = Color.HSVToColor(new float[]{i*30f%360f,0.48f,0.98f});
        }
        boolean tinted = colors != null;
        if (tinted) {
            base = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,colors);
            base.setCornerRadius(dp(6));
        }
        ClipDrawable progress = new ClipDrawable(shape(sea,6),Gravity.LEFT,ClipDrawable.HORIZONTAL);
        LayerDrawable rail = new LayerDrawable(tinted ? new Drawable[]{base} : new Drawable[]{base,progress});
        rail.setId(0,android.R.id.background);
        if (!tinted) rail.setId(1,android.R.id.progress);
        for (int i=0;i<rail.getNumberOfLayers();i++) {
            rail.setLayerHeight(i,dp(tinted ? 9 : 6));
            rail.setLayerGravity(i,Gravity.FILL_HORIZONTAL|Gravity.CENTER_VERTICAL);
        }
        bar.setProgressTintList(null);
        bar.setProgressBackgroundTintList(null);
        bar.setProgressDrawable(rail);
        bar.setBackground(null);
        GradientDrawable thumb = shape(Color.WHITE, 13);
        thumb.setStroke(Math.max(1, dp(.8f)), 0xffcdd8de);
        thumb.setSize(dp(21), dp(21));
        bar.setThumbTintList(null);
        bar.setThumb(thumb);
        bar.setThumbOffset(dp(10.5f));
        pad(bar, 16, 0, 16, 0);
        bar.setProgress(value);
        bar.setEnabled(enabled);
        bar.setAlpha(enabled ? 1 : .4f);
        row.addView(largeType ? new View(host) : bar, flex(48));
        TextView number = text(enabled ? value + unit : inactive, 14, muted);
        number.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        number.setFontFeatureSettings("tnum");
        number.setMinWidth(dp(38));
        row.addView(number, size(WRAP_CONTENT, WRAP_CONTENT));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean tracking;

            @Override
            public void onProgressChanged(SeekBar v, int progress, boolean fromUser) {
                if (!fromUser) return;
                number.setText(progress + unit);
                update.accept(progress);
                if (!tracking) commit.run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar v) {
                tracking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar v) {
                tracking = false;
                commit.run();
            }
        });
        box.addView(row, full(WRAP_CONTENT));
        if (largeType) box.addView(bar, full(48));
        return new SliderHandle(bar, number, unit);
    }

    /** 同一 Activity 的深浅色板共用一份窗口清单。 */
    static final class Pickers {
        private final List<Picker> open = new ArrayList<>();
        private boolean closed;

        void close() {
            closed = true;
            for (Picker picker : List.copyOf(open)) picker.dismiss();
        }
    }

    /** 底部抽屉弹窗，顶部手柄与标题栏支持真实下拉关闭手势。 */
    final class Picker extends Dialog {
        final LinearLayout body = column();
        private final ScrollView area;
        private final LinearLayout bar = row();
        private LinearLayout actions = body;
        private int maxWidth = 520;
        private Runnable release;

        Picker(String title) {
            super(host, light ? android.R.style.Theme_Material_Light_Dialog : android.R.style.Theme_Material_Dialog);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            setTitle(title);
            setCanceledOnTouchOutside(true);
            Window window = getWindow();
            window.setGravity(Gravity.BOTTOM);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(.34f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

            area = new ScrollView(host);
            area.setVerticalScrollBarEnabled(false);
            area.setBackground(sheet());
            area.setForceDarkAllowed(false);
            area.setClipToOutline(true);
            area.addView(body);
            pad(body, 22, 10, 22, 24);

            LinearLayout headerDrag = column();
            View handle = new View(host);
            handle.setBackground(shape(track, 3));
            LinearLayout.LayoutParams grip = size(38, 4);
            grip.gravity = Gravity.CENTER_HORIZONTAL;
            grip.bottomMargin = dp(5);
            headerDrag.addView(handle, grip);
            bar.addView(bold(title, 19, ink), flex(WRAP_CONTENT));
            bar.addView(iconButton(StudioIcon.Kind.CLOSE, "关闭", 18, this::dismiss), size(44, 44));
            bar.setMinimumHeight(dp(52));
            headerDrag.addView(bar, full(WRAP_CONTENT));
            installPullToDismiss(headerDrag);
            body.addView(headerDrag, full(WRAP_CONTENT));
            setContentView(area);
        }

        private void installPullToDismiss(View dragZone) {
            float dismissDistance = dp(56);
            dragZone.setOnTouchListener(new View.OnTouchListener() {
                float startY;

                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN -> {
                            startY = e.getRawY();
                            return true;
                        }
                        case MotionEvent.ACTION_MOVE -> {
                            float dy = Math.max(0f, e.getRawY() - startY);
                            area.setTranslationY(dy);
                            return true;
                        }
                        case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            float dy = e.getRawY() - startY;
                            if (e.getActionMasked() == MotionEvent.ACTION_UP && dy > dismissDistance) {
                                dismiss();
                            } else {
                                area.animate().translationY(0f).setDuration(140).start();
                            }
                            return true;
                        }
                        default -> {
                            return false;
                        }
                    }
                }
            });
        }

        // Keep the preview, explanation and Apply button together on a short,
        // wide screen. The same scroll view handles font scaling in either layout.
        void editor(KeyboardPreview sample, LinearLayout edits) {
            android.content.res.Configuration config = host.getResources().getConfiguration();
            // After the two side paddings and the 22 dp gutter, 600 dp
            // leaves 267 dp for each column, including on three-button phones.
            if (config.screenWidthDp >= 600 && config.screenWidthDp > config.screenHeightDp) {
                maxWidth = Math.min(760,config.screenWidthDp);
                LinearLayout columns = row();
                columns.setGravity(Gravity.TOP);
                actions = column();
                sample.setCompact(true);
                actions.addView(sample,full(WRAP_CONTENT));
                columns.addView(actions,flex(WRAP_CONTENT));
                LinearLayout.LayoutParams right = flex(WRAP_CONTENT);
                right.setMarginStart(dp(22));
                columns.addView(edits,right);
                body.addView(columns,full(WRAP_CONTENT));
            } else {
                if (config.screenHeightDp < 620) sample.setCompact(true);
                body.addView(sample,full(WRAP_CONTENT));
                pad(edits,0,12,0,0);
                body.addView(edits,full(WRAP_CONTENT));
            }
        }

        // In landscape the gradient editor needs room for its last slider.
        // Keep the mode by the heading and the stop actions by the preview.
        boolean placeWideControls(View mode, View buttons) {
            if (actions == body) return false;
            LinearLayout.LayoutParams slot = size(218,WRAP_CONTENT);
            slot.setMarginEnd(dp(14));
            bar.addView(mode,bar.getChildCount()-1,slot);
            actions.addView(buttons,full(WRAP_CONTENT));
            return true;
        }

        void scrollToTop() { area.scrollTo(0, 0); }

        void note(String message) {
            TextView note = text(message,14,muted);
            note.setLineSpacing(dp(5),1);
            pad(note,0,6,0,actions == body ? 14 : 4);
            actions.addView(note,full(WRAP_CONTENT));
        }

        void primary(String label, Runnable onClick) {
            TextView v = action(label,15,paper,onClick);
            v.setBackground(shape(sea,16));
            LinearLayout.LayoutParams p = full(48);
            p.topMargin = dp(14);
            actions.addView(v,p);
        }

        // Dialog 的显示和关闭通知通过消息队列派发，旧窗口的通知可能迟于 onDestroy。
        @Override public void setOnShowListener(OnShowListener listener) {
            super.setOnShowListener(listener == null ? null : dialog -> {
                if (!pickers.closed && isShowing()) listener.onShow(dialog);
            });
        }

        @Override public void setOnDismissListener(OnDismissListener listener) {
            super.setOnDismissListener(listener == null ? null : dialog -> {
                if (!pickers.closed) listener.onDismiss(dialog);
            });
        }

        // 注销监听和取消延迟任务必须同步执行，即使是宿主主动销毁窗口。
        void onRelease(Runnable cleanup) {
            release = cleanup;
        }

        @Override protected void onStop() {
            pickers.open.remove(this);
            if (release != null) release.run();
            super.onStop();
        }

        @Override protected void onStart() {
            super.onStart();
            pickers.open.add(this);
            int available = host.getWindow().getDecorView().getWidth();
            // A result can arrive before the recreated activity's first layout.
            if (available <= 0) available = host.getWindowManager().getCurrentWindowMetrics().getBounds().width();
            getWindow().setLayout(Math.min(available,dp(maxWidth)),WRAP_CONTENT);
        }
    }
}
