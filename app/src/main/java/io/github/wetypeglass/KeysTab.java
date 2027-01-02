package io.github.wetypeglass;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioIcon.Kind;
import static io.github.wetypeglass.StudioState.Dial;

/** 「按键」标签页：当前套外观（圆角、首选词颜色）与全局按压/本机退格反馈分区清晰排列。 */
final class KeysTab {
    private static final int[] COLORS = {0xff07c160, 0xff168dd8, 0xff546fee, 0xff9e61de, 0xffe05687, 0xffe87926};
    private static final String[] NAMES = {"微信绿", "湖蓝", "靛蓝", "鸢尾紫", "玫瑰粉", "琥珀橙"};

    private final LinearLayout root;
    private final StudioUi.SliderHandle radiusSlider;
    private final TextView chosenLabel;
    private final List<Swatch> swatches = new ArrayList<>();
    private final StudioUi.ToggleHandle pressToggle;
    private final StudioUi.ToggleHandle backspaceToggle;
    private final StudioUi.ToggleHandle catToggle;
    private final StudioUi.SegmentHandle previewChoice;

    private record Swatch(int color, String name, FrameLayout target, ImageView dot, View ring) {}

    KeysTab(StudioHost host) {
        StudioUi ui = host.ui();
        root = ui.column();
        int margin = host.narrow() ? 15 : 21;
        ui.pad(root, margin, 0, margin, 8);
        ui.divider(root);

        GlassStyle init = host.state().current();
        radiusSlider = ui.slider(root, "键帽圆角", 3, 14, init.roundness, " dp", true,
                v -> host.onDialChanged(Dial.RADIUS, v, false), host::onCommit);
        ui.divider(root);

        LinearLayout title = ui.row();
        title.addView(ui.text("首选词颜色", 15, ui.ink), ui.flex(WRAP_CONTENT));
        chosenLabel = ui.text("主题色", 13, ui.muted);
        title.addView(chosenLabel);
        root.addView(title, ui.full(53));

        LinearLayout palette = ui.row();
        int size = host.narrow() ? 29 : 33;
        for (int i = 0; i < COLORS.length; i++) {
            int color = COLORS[i];
            String name = NAMES[i];
            FrameLayout target = new FrameLayout(host.context());
            target.setContentDescription(name);
            ui.wire(target, () -> {
                host.state().accent(color);
                host.onStyleMutated(false, false);
                host.onCommit();
            });
            View ring = new View(host.context());
            GradientDrawable edge = ui.shape(Color.TRANSPARENT, 24);
            edge.setStroke(ui.dp(1.8f), ui.ink);
            ring.setBackground(edge);
            target.addView(ring, new FrameLayout.LayoutParams(
                    ui.dp(size + 9), ui.dp(size + 9), Gravity.CENTER));

            ImageView dot = new ImageView(host.context());
            dot.setScaleType(ImageView.ScaleType.CENTER);
            dot.setBackground(ui.shape(color, 20));
            dot.setImageDrawable(ui.icon(Kind.CHECK, Color.WHITE, 19));
            target.addView(dot, new FrameLayout.LayoutParams(ui.dp(size), ui.dp(size), Gravity.CENTER));
            palette.addView(target, ui.flex(48));
            swatches.add(new Swatch(color, name, target, dot, ring));
        }
        root.addView(palette, ui.full(48));
        ui.divider(root);

        // 全局共享行为单独置于底部，与上方浅深独立视觉项清晰区隔。
        pressToggle = ui.toggle(root, "液态玻璃按压反馈", "浅深色共用，连点全键盘字母可预览彩光余晖",
                host.state().theme.press, host::onPressToggled);
        ui.divider(root);
        catToggle = ui.toggle(root, "键帽小猫", "支持竖屏全宽 26 键和拼音九键，轻点试试伸爪",
                host.keyCat(), host::onKeyCatToggled);
        LinearLayout layouts = host.narrow() ? ui.column() : ui.row();
        ui.pad(layouts, 0, 2, 0, 12);
        TextView label = ui.text("预览键盘", 14, ui.muted);
        ui.pad(label, 0, 0, 18, host.narrow() ? 8 : 0);
        layouts.addView(label, ui.size(WRAP_CONTENT, WRAP_CONTENT));
        previewChoice = ui.segments(new String[]{"全键盘", "九宫格"}, 0,
                index -> host.onPreviewLayoutChanged(index == 0 ? CatLayout.QWERTY : CatLayout.T9));
        layouts.addView(previewChoice.view, host.narrow() ? ui.full(WRAP_CONTENT) : ui.flex(WRAP_CONTENT));
        root.addView(layouts, ui.full(WRAP_CONTENT));
        ui.divider(root);
        backspaceToggle = ui.toggle(root, "吃豆人退格键（实验）", "仅限竖屏 26 键，动效跟随按压反馈开关",
                host.backspaceIcon(), host::onBackspaceIconToggled);
    }

    View view() {
        return root;
    }

    void bind(StudioState state, StudioUi ui, boolean backspaceIcon, boolean keyCat, CatLayout preview) {
        GlassStyle s = state.current();
        radiusSlider.bind(s.roundness, true);
        String activeName = "主题色";
        for (Swatch sw : swatches) {
            boolean selected = s.accent == sw.color;
            if (selected) activeName = sw.name;
            sw.target.setSelected(selected);
            sw.ring.setVisibility(selected ? View.VISIBLE : View.GONE);
            sw.dot.setImageDrawable(selected ? ui.icon(Kind.CHECK, Color.WHITE, 19) : null);
        }
        chosenLabel.setText(activeName);
        pressToggle.setChecked(state.theme.press);
        backspaceToggle.setChecked(backspaceIcon);
        catToggle.setChecked(keyCat);
        previewChoice.setSelected(preview == CatLayout.T9 ? 1 : 0);
    }
}
