package io.github.wetypeglass;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioIcon.Kind;
import static io.github.wetypeglass.StudioState.Dial;

/** 「玻璃」标签页：材质预设、透光度与玻璃细调（模糊、边缘高光、对比背景、还原）。 */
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
    private final List<BackdropTile> backdropTiles = new ArrayList<>();
    private final View autoBgImage;

    private record BackdropTile(int index, LinearLayout item, FrameLayout frame, ImageView check, TextView name) {}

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
        ui.divider(advancedBox);

        LinearLayout label = ui.row();
        label.addView(ui.text("预览背景", 15, ui.ink), ui.flex(WRAP_CONTENT));
        label.addView(ui.text("仅影响预览对比", 12, ui.muted));
        label.setMinimumHeight(ui.dp(ui.largeType ? 52 : 38));
        advancedBox.addView(label, ui.full(WRAP_CONTENT));

        LinearLayout options = ui.row();
        View[] autoRef = new View[1];
        for (int i = 0; i < BACKGROUNDS.length; i++) {
            int index = i;
            Drawable bg = switch (i) {
                case 1 -> ui.shape(Color.WHITE, 14);
                case 2 -> ui.shape(Color.BLACK, 14);
                case 3 -> wallpaperDrawable(ui);
                default -> MistArtwork.swatch(init.gradient, init, ui.dp(14));
            };
            BackdropTile tile = buildBackdropTile(options, index, BACKGROUNDS[i], bg, autoRef);
            backdropTiles.add(tile);
        }
        autoBgImage = autoRef[0];
        advancedBox.addView(options, ui.full(WRAP_CONTENT));

        TextView reset = ui.action("还原玻璃参数", 13, ui.muted, () -> {
            host.state().resetGlass();
            host.onStyleMutated(false, false);
            host.onCommit();
        });
        ui.glyph(reset, Kind.RESET, 16, false);
        LinearLayout.LayoutParams p = ui.size(WRAP_CONTENT, 50);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        p.topMargin = ui.dp(13);
        advancedBox.addView(reset, p);
        root.addView(advancedBox, ui.full(WRAP_CONTENT));
    }

    private BackdropTile buildBackdropTile(LinearLayout row, int index, String label, Drawable art, View[] autoRef) {
        StudioUi ui = host.ui();
        LinearLayout item = ui.column();
        ui.wire(item, () -> host.onBackdropChanged(index));
        item.setContentDescription(label);
        FrameLayout frame = new FrameLayout(host.context());
        View image = new View(host.context());
        image.setBackground(art);
        if (index == 0) autoRef[0] = image;
        GradientDrawable rim = ui.shape(Color.TRANSPARENT, 14);
        rim.setStroke(ui.dp(.65f), 0x18233849);
        image.setForeground(rim);
        ui.pad(frame, 4, 4, 4, 4);
        frame.addView(image, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));

        ImageView check = new ImageView(host.context());
        check.setImageDrawable(ui.icon(Kind.CHECK, ui.sea, 13));
        check.setScaleType(ImageView.ScaleType.CENTER);
        check.setBackground(ui.shape(ui.raised, 11));
        check.setElevation(ui.dp(1));
        FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(
                ui.dp(18), ui.dp(18), Gravity.END | Gravity.BOTTOM);
        pos.rightMargin = pos.bottomMargin = ui.dp(5);
        frame.addView(check, pos);

        item.addView(frame, ui.full(ui.dense ? 55 : 65));
        TextView name = ui.text(label, 13, ui.muted);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(1);
        item.addView(name, ui.full(ui.largeType ? 34 : 24));
        LinearLayout.LayoutParams cell = ui.flex(WRAP_CONTENT);
        if (index > 0) cell.leftMargin = ui.dp(host.narrow() ? 2 : 6);
        row.addView(item, cell);
        return new BackdropTile(index, item, frame, check, name);
    }

    private static Drawable wallpaperDrawable(StudioUi ui) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xff385d86, 0xffa275b9, 0xffe9a57e, 0xff1d6e82});
        g.setCornerRadius(ui.dp(14));
        return g;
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
        if (autoBgImage != null) {
            autoBgImage.setBackground(MistArtwork.swatch(s.gradient, s, ui.dp(14)));
        }
        for (BackdropTile t : backdropTiles) {
            boolean active = state.backdrop == t.index;
            t.item.setSelected(active);
            if (active) {
                GradientDrawable outline = ui.shape(Color.TRANSPARENT, 18);
                outline.setStroke(ui.dp(1.8f), ui.sea);
                t.frame.setBackground(outline);
            } else {
                t.frame.setBackground(null);
            }
            t.check.setVisibility(active ? View.VISIBLE : View.GONE);
            t.name.setTextColor(active ? ui.sea : ui.muted);
            t.name.setTypeface(active ? Typeface.create(Typeface.DEFAULT, 600, false) : Typeface.DEFAULT);
        }
    }
}
