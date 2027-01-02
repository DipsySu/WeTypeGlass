package io.github.wetypeglass;

import android.app.Activity;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioIcon.Kind;
import static io.github.wetypeglass.StudioState.MODES;

/** 主题工作室的「键盘配色模式」与「更多设置」弹窗。 */
final class StudioMoreSheet {
    private StudioMoreSheet() {}

    static void showModes(Activity host, StudioUi ui, int currentMode, IntConsumer onSelect) {
        StudioUi.Picker picker = ui.new Picker("键盘配色");
        for (int i = 0; i < MODES.length; i++) {
            int option = i;
            boolean active = currentMode == i;
            LinearLayout line = ui.row();
            line.setSelected(active);
            String hint = i == 0 ? "根据输入框切换浅色和深色" : "始终使用" + MODES[i].substring(2) + "键盘";
            line.addView(ui.caption(MODES[i], hint), ui.flex(WRAP_CONTENT));
            if (active) {
                ImageView mark = new ImageView(host);
                mark.setImageDrawable(ui.icon(Kind.CHECK, ui.sea, 21));
                line.addView(mark, ui.size(22, 22));
            }
            ui.wire(line, () -> {
                picker.dismiss();
                onSelect.accept(option);
            });
            if (i > 0) ui.divider(picker.body);
            line.setMinimumHeight(ui.dp(66));
            ui.pad(line, 0, 9, 0, 9);
            picker.body.addView(line, ui.full(WRAP_CONTENT));
        }
        picker.show();
    }

    static void showMore(Activity host, StudioUi ui, boolean light, boolean granted, long installed,
                         Runnable onCopyToOther, Runnable onResetAll) {
        StudioUi.Picker picker = ui.new Picker("更多设置");
        String destination = light ? "深色" : "浅色";
        String source = light ? "浅色" : "深色";
        TextView copy = ui.action("将" + source + "外观复制到" + destination, 15, ui.ink, () -> {
            picker.dismiss();
            StudioUi.Picker confirm = ui.new Picker("覆盖" + destination + "外观？");
            confirm.note("用" + source + "的配色、光影、玻璃和按键设置替换" + destination + "外观。复制后可以撤销。");
            confirm.primary("确认复制", () -> {
                confirm.dismiss();
                onCopyToOther.run();
            });
            confirm.show();
        });
        copy.setGravity(Gravity.CENTER_VERTICAL);
        ui.glyph(copy, Kind.RIGHT, 18, true);
        picker.body.addView(copy, ui.full(56));
        ui.divider(picker.body);

        TextView runtime = ui.action("运行状态", 15, ui.ink, () -> {
            picker.dismiss();
            RuntimeStatusDialog.show(host, ui, granted, installed);
        });
        runtime.setGravity(Gravity.CENTER_VERTICAL);
        ui.glyph(runtime, Kind.RIGHT, 18, true);
        picker.body.addView(runtime, ui.full(56));
        ui.divider(picker.body);

        TextView reset = ui.action("恢复默认", 15, ui.danger, () -> {
            picker.dismiss();
            StudioUi.Picker confirm = ui.new Picker("恢复默认外观？");
            confirm.note("将还原两套外观、跟随应用、按压反馈和原生退格键。已收藏的主题会保留。");
            confirm.primary("恢复默认", () -> {
                confirm.dismiss();
                onResetAll.run();
            });
            confirm.show();
        });
        reset.setGravity(Gravity.CENTER_VERTICAL);
        ui.glyph(reset, Kind.RESET, 18, true);
        picker.body.addView(reset, ui.full(56));
        String version = "";
        try {
            version = host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        picker.note("雾光  " + version);
        picker.show();
    }
}
