package io.github.wetypeglass;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioIcon.Kind;
import static io.github.wetypeglass.StudioState.Dial;

/** 「玻璃」标签页：材质预设、透光度与玻璃细调（模糊半径、边缘高光与还原）。 */
final class GlassTab {
    private static final GlassStyle.Finish[] FINISHES = GlassStyle.Finish.values();
    private static final String[] FINISH_NAMES = Arrays.stream(FINISHES).map(f -> f.title).toArray(String[]::new);
    static final String[] BACKGROUNDS = {"自动", "纯白", "纯黑", "壁纸"};

    private final StudioHost host;
    private final LinearLayout root;
    private final StudioUi.SegmentHandle finishSeg;
    private final StudioUi.SliderHandle transparencySlider;
    private final TextView advancedToggle;
    private final LinearLayout advancedBox;
    private final StudioUi.SliderHandle blurSlider;
    private final StudioUi.SliderHandle shineSlider;

    GlassTab(StudioHost host) {
        this.host = host;
        StudioUi ui = host.ui();
        root = ui.column();
        int margin = host.narrow() ? 15 : 21;
        ui.pad(root, margin, 0, margin, 8);
        ui.divider(root);

        GlassStyle init = host.state().current();
        finishSeg = ui.choices(root, "玻璃材质", FINISH_NAMES, init.optics.finish(), id -> {
            host.state().update(host.state().current().finish(FINISHES[id]));
            host.onStyleMutated(false, false);
            host.onCommit();
        });
        ui.divider(root);

        transparencySlider = ui.slider(root, "透光度", 0, 80, init.transparency, "%", true,
                v -> host.onDialChanged(Dial.TRANSPARENCY, v, false), host::onCommit);
        ui.divider(root);

        advancedToggle = ui.action("玻璃细调", 15, ui.ink, () -> {
            boolean next = !host.fineGlass();
            host.setFineGlass(next);
            bind(host.state(), host.ui());
            if (next) host.onScrollHint(160);
        });
        advancedToggle.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(advancedToggle, ui.full(52));

        advancedBox = ui.column();
        blurSlider = ui.slider(advancedBox, "模糊半径", 0, 34, init.blur, " dp", true,
                v -> host.onDialChanged(Dial.BLUR, v, false), host::onCommit);
        ui.divider(advancedBox);
        shineSlider = ui.slider(advancedBox, "边缘高光", 0, 100, init.shine, "%", true,
                v -> host.onDialChanged(Dial.SHINE, v, false), host::onCommit);

        TextView reset = ui.action("还原玻璃参数", 13, ui.muted, () -> {
            host.state().resetGlass();
            host.onStyleMutated(false, false);
            host.onCommit();
        });
        ui.glyph(reset, Kind.RESET, 16, false);
        LinearLayout.LayoutParams p = ui.size(WRAP_CONTENT, 50);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        p.topMargin = ui.dp(8);
        advancedBox.addView(reset, p);
        root.addView(advancedBox, ui.full(WRAP_CONTENT));
    }

    View view() {
        return root;
    }

    void bind(StudioState state, StudioUi ui) {
        GlassStyle s = state.current();
        finishSeg.setSelected(s.optics.finish());
        transparencySlider.bind(s.transparency, true);

        boolean open = host.fineGlass();
        advancedToggle.setContentDescription("玻璃细调" + (open ? "，已展开" : "，已收起"));
        ui.glyph(advancedToggle, open ? Kind.UP : Kind.DOWN, 18, true);
        advancedBox.setVisibility(open ? View.VISIBLE : View.GONE);
        if (!open) return;

        blurSlider.bind(s.blur, true);
        shineSlider.bind(s.shine, true);
    }
}
