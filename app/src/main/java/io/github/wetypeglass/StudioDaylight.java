package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** 晨昏离散时段滑轨：拖动实时预览，松手固定所选时段。 */
final class StudioDaylight {
    private static final String[] NAMES = {"关闭", "清晨", "白昼", "黄昏", "深夜"};
    private final StudioUi ui;
    private int hour;
    private final IntConsumer change;
    private final Runnable commit;
    private final SeekBar rail;
    private final TextView off;
    private final TextView auto;
    private final TextView hint;
    private final TextView[] points = new TextView[4];

    StudioDaylight(LinearLayout box, StudioUi ui, int hour, int value, IntConsumer change, Runnable commit) {
        this.ui = ui;
        this.hour = hour;
        this.change = change;
        this.commit = commit;
        Context context = box.getContext();
        LinearLayout header = ui.row();
        header.addView(ui.text("晨昏", 15, ui.ink), ui.flex(WRAP_CONTENT));
        off = ui.action("关闭", 13, ui.muted, () -> select(DayCycle.OFF));
        auto = ui.action("随时间", 13, ui.muted, () -> select(DayCycle.AUTO));
        for (TextView v : new TextView[]{off, auto}) {
            ui.pad(v, 12, 0, 12, 0);
            header.addView(v, ui.size(WRAP_CONTENT, 40));
        }
        box.addView(header, ui.full(56));
        hint = ui.text("", 12, ui.muted);
        box.addView(hint, ui.full(WRAP_CONTENT));

        rail = new SeekBar(context) {
            @Override
            protected synchronized void onMeasure(int widthSpec, int heightSpec) {
                int inset = MeasureSpec.getSize(widthSpec) / 8;
                if (getPaddingLeft() != inset) setPadding(inset, 0, inset, 0);
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        rail.setMin(1);
        rail.setMax(4);
        rail.setContentDescription("固定晨昏时段");
        GradientDrawable track = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xfff3bb97, 0xff79d6ea, 0xffe78674, 0xff604884});
        track.setCornerRadius(ui.dp(6));
        LayerDrawable layer = new LayerDrawable(new GradientDrawable[]{track});
        layer.setId(0, android.R.id.background);
        layer.setLayerHeight(0, ui.dp(10));
        layer.setLayerGravity(0, Gravity.FILL_HORIZONTAL | Gravity.CENTER_VERTICAL);
        rail.setProgressTintList(null);
        rail.setProgressBackgroundTintList(null);
        rail.setProgressDrawable(layer);
        GradientDrawable thumb = ui.shape(Color.WHITE, 13);
        thumb.setSize(ui.dp(22), ui.dp(22));
        thumb.setStroke(ui.dp(2), ui.sea);
        rail.setThumbTintList(null);
        rail.setThumb(thumb);
        rail.setThumbOffset(ui.dp(11));
        rail.setSplitTrack(false);
        rail.setBackground(null);
        box.addView(rail, ui.full(48));

        LinearLayout labels = ui.row();
        for (int i = 0; i < points.length; i++) {
            int phase = i + 1;
            points[i] = ui.action(NAMES[phase], 13, ui.muted, () -> select(phase));
            labels.addView(points[i], ui.flex(40));
        }
        box.addView(labels, ui.full(40));
        reflect(value);
        rail.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            boolean dragging;

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
            }

            @Override
            public void onProgressChanged(SeekBar bar, int phase, boolean user) {
                if (!user) return;
                bar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                reflect(phase);
                change.accept(phase);
                if (!dragging) commit.run();
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                select(bar.getProgress());
            }
        });
    }

    void sync(int hour, int value) {
        this.hour = hour;
        reflect(value);
    }

    private void select(int value) {
        reflect(value);
        change.accept(value);
        commit.run();
    }

    private void reflect(int value) {
        int phase = DayCycle.at(value, hour);
        String title = NAMES[phase];
        highlight(off, value == DayCycle.OFF);
        highlight(auto, value == DayCycle.AUTO);
        for (int i = 0; i < points.length; i++) highlight(points[i], phase == i + 1);
        rail.setAlpha(phase == 0 ? .5f : 1f);
        rail.setProgress(phase == 0 ? DayCycle.at(DayCycle.AUTO, hour) : phase);
        rail.setStateDescription(title);
        hint.setText(value == DayCycle.OFF ? "拖动色带，试试不同时段的光线"
                : value == DayCycle.AUTO ? "当前为" + title + "，每次调出键盘时更新"
                : "已固定为" + title + "，不随时间切换");
    }

    private void highlight(TextView label, boolean selected) {
        label.setSelected(selected);
        label.setTextColor(selected ? ui.sea : ui.muted);
        label.setBackground(selected ? ui.shape(ui.soft, 15) : null);
    }
}
