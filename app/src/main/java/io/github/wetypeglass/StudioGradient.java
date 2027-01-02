package io.github.wetypeglass;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Separate drafts for the original two-hue mix and an explicitly directed gradient. */
final class StudioGradient {
    private final StudioUi ui;
    private final StudioUi.Picker sheet;
    private final KeyboardPreview preview;
    private final LinearLayout controls, modes, stopActions;
    private final boolean wide;
    private final Consumer<RecentColors.Pick> apply;
    private GlassStyle pair;
    private ColorRamp ramp;
    private boolean multiple;
    private int selected;
    private LinearLayout stops;

    record Draft(GlassStyle pair, ColorRamp ramp, boolean multiple, int selected) {}

    StudioGradient(Activity host, StudioUi ui, GlassStyle style, boolean press, Consumer<RecentColors.Pick> apply) {
        this.ui = ui;
        this.apply = apply;
        pair = style.editPair(style.hue1,style.hue2,style.strength);
        ramp = style.ramp;
        multiple = ramp != null;
        sheet = ui.new Picker("自定义渐变");
        preview = new KeyboardPreview(host);
        preview.setPressEnabled(press);
        preview.setBackspaceIcon(StyleProvider.backspaceIcon(host));
        preview.setCompact(ui.dense);
        controls = ui.column();
        sheet.editor(preview,controls);
        modes = ui.column();
        stopActions = ui.row();
        wide = sheet.placeWideControls(modes,stopActions);
    }

    Draft draft() {
        return sheet.isShowing() ? new Draft(pair,ramp,multiple,selected) : null;
    }

    void close() { sheet.dismiss(); }

    void show(Draft previous, Runnable dismissed) {
        if (previous != null) {
            pair = previous.pair;
            ramp = previous.ramp;
            multiple = previous.multiple;
            selected = previous.selected;
        }
        sheet.setOnDismissListener(dialog -> dismissed.run());
        rebuild();
        if (pair.strength == 0) sheet.note("渐变强度为 0%。应用后调高强度即可看到配色。");
        sheet.primary("使用渐变",() -> {
            sheet.dismiss();
            apply.accept(RecentColors.Pick.from(current()));
        });
        sheet.show();
    }

    private GlassStyle current() { return multiple ? pair.withRamp(ramp) : pair; }

    private void rebuild() {
        controls.removeAllViews();
        modes.removeAllViews();
        stopActions.removeAllViews();
        if (!wide) controls.addView(modes,ui.full(WRAP_CONTENT));
        modes.addView(ui.segments(new String[]{pair.photo==null ? "双色" : "原调","多色"},multiple ? 1 : 0,mode -> {
            if (multiple == (mode == 1)) return;
            multiple = mode == 1;
            if (multiple && ramp == null) {
                ramp = new ColorRamp(30,new int[]{0,100},new int[]{pair.hue1,pair.hue2}).insert(50);
                selected = 1;
            }
            rebuild();
        }).view,ui.full(WRAP_CONTENT));
        if (multiple) nodes();
        else {
            ui.slider(controls,"起始色",0,359,pair.hue1,"°",true,pair.photo==null ? null : pair.photo.hueTrack(true),
                    x -> hues(x,pair.hue2),() -> {});
            ui.slider(controls,"结束色",0,359,pair.hue2,"°",true,pair.photo==null ? null : pair.photo.hueTrack(false),
                    x -> hues(pair.hue1,x),() -> {});
        }
        refresh();
    }

    private void hues(int a, int b) {
        pair = pair.editPair(a,b,pair.strength);
        refresh();
    }

    private void nodes() {
        stops = ui.row();
        ui.pad(stops,0,10,0,2);
        for (int i=0;i<ramp.size();i++) {
            int index = i;
            TextView button = ui.action("",12,selected == i ? ui.sea : ui.muted,() -> {
                if (index == selected) return;
                selected = index;
                rebuild();
            });
            button.setSelected(selected == i);
            if (button.isSelected()) button.setBackground(ui.shape(ui.soft,12));
            stops.addView(button,ui.flex(58));
        }
        controls.addView(stops,ui.full(WRAP_CONTENT));
        boolean interior = selected > 0 && selected < ramp.size()-1;
        TextView add = ui.action("添加色点",14,ui.sea,this::insert);
        TextView remove = ui.action("删除色点",14,ui.danger,() -> {
            ramp = ramp.remove(selected);
            selected--;
            rebuild();
        });
        enable(add,ramp.size()<ColorRamp.MAX);
        enable(remove,interior);
        stopActions.addView(add,ui.flex(44));
        stopActions.addView(remove,ui.flex(44));
        if (!wide) controls.addView(stopActions,ui.full(WRAP_CONTENT));
        ui.slider(controls,"色相",0,359,ramp.hue(selected),"°",true,hue -> {
            ramp = ramp.withHue(selected,hue);
            refresh();
        },() -> {});
        // Keep the dot row under the finger when switching between an
        // endpoint and a movable stop. Neither change resizes the sheet.
        int min = interior ? ramp.position(selected-1)+1 : 0;
        int max = interior ? ramp.position(selected+1)-1 : 100;
        boolean movable = interior && min < max;
        ui.slider(controls,"位置",movable ? min : 0,movable ? max : 100,
                ramp.position(selected),"%",movable,null,"固定",value -> {
            if (!movable) return;
            ramp = ramp.move(selected,value);
            refresh();
        },() -> {});
        ui.slider(controls,"方向",0,359,ramp.angle(),"°",true,new int[]{ui.track,ui.sea},value -> {
            ramp = ramp.withAngle(value);
            refresh();
        },() -> {});
    }

    private static void enable(View button, boolean enabled) {
        button.setEnabled(enabled);
        if (!enabled) button.setAlpha(.38f);
    }

    private void insert() {
        // Split the widest gap. This remains usable when two handles touch.
        int gap = 0;
        for (int i=1;i<ramp.size()-1;i++)
            if (ramp.position(i+1)-ramp.position(i)>ramp.position(gap+1)-ramp.position(gap)) gap = i;
        ramp = ramp.insert((ramp.position(gap)+ramp.position(gap+1))/2);
        selected = gap+1;
        rebuild();
    }

    private void refresh() {
        preview.discardDraft();
        preview.update(current().atHour(DayCycle.localHour()).withGravity(false),ui.light);
        if (!multiple) return;
        int[] colors = GradientPalette.nodeColors(ramp);
        for (int i=0;i<ramp.size();i++) {
            TextView choice = (TextView)stops.getChildAt(i);
            choice.setText(ramp.position(i)+"%");
            choice.setContentDescription("色点 "+(i+1)+"，位置 "+ramp.position(i)+"%，色相 "+ramp.hue(i)+" 度");
            GradientDrawable dot = ui.shape(colors[i],12);
            dot.setSize(ui.dp(23),ui.dp(23));
            dot.setStroke(ui.dp(1),choice.isSelected() ? ui.sea : ui.line);
            choice.setGravity(Gravity.CENTER);
            choice.setCompoundDrawablePadding(ui.dp(3));
            choice.setCompoundDrawablesWithIntrinsicBounds(null,dot,null,null);
        }
    }
}
