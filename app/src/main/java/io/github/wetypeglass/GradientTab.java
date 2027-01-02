package io.github.wetypeglass;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioIcon.Kind;
import static io.github.wetypeglass.StudioState.Dial;

/** 「渐变」标签页：经典/名画色卡、内联实时自定义双色、形态、强度、重力流动与晨昏。 */
final class GradientTab {
    private static final String[] COLLECTIONS = {"经典配色", "名画渐变"};
    private static final String[] SHAPES = {"原样", "柔雾", "极光", "地平线", "弥散", "光带"};

    private final StudioHost host;
    private final LinearLayout root;
    private final StudioUi.SegmentHandle collectionSeg;
    private final LinearLayout classicGrid;
    private final LinearLayout paintingGrid;
    private final List<Tile> tiles = new ArrayList<>();

    private final LinearLayout wallpaperRow;
    private final View wallpaperDot;
    private final TextView wallpaperTitle;
    private final View wallpaperMix;
    private final ImageView wallpaperCheck;

    private final LinearLayout customRow;
    private final TextView customTitle;
    private final View customMix;
    private final ImageView customArrow;
    private final LinearLayout customEditor;
    private final StudioUi.SliderHandle hue1Slider;
    private final StudioUi.SliderHandle hue2Slider;
    private boolean customExpanded;

    private final LinearLayout shapeSection;
    private final StudioUi.SegmentHandle shapeSeg;
    private final StudioUi.SliderHandle strengthSlider;
    private final StudioUi.ToggleHandle gravityToggle;
    private final LinearLayout lightTools;
    private final TextView advancedToggle;
    private final LinearLayout advancedBox;
    private StudioDaylight daylight;

    private record Tile(int id, LinearLayout item, FrameLayout frame, ImageView check, TextView name) {}

    GradientTab(StudioHost host) {
        this.host = host;
        StudioUi ui = host.ui();
        root = ui.column();
        int margin = host.narrow() ? 15 : 21;
        ui.pad(root, margin, 0, margin, 8);
        ui.divider(root);

        LinearLayout swatches = ui.column();
        ui.pad(swatches, 0, ui.dense ? 9 : 12, 0, ui.dense ? 8 : 12);
        collectionSeg = ui.segments(COLLECTIONS, host.state().paintings ? 1 : 0, group -> {
            boolean wantPaintings = group == 1;
            if (host.state().paintings == wantPaintings) return;
            host.state().paintings = wantPaintings;
            bind(host.state(), host.ui());
        });
        swatches.addView(collectionSeg.view, ui.full(WRAP_CONTENT));
        classicGrid = buildGrid(0, GlassStyle.CUSTOM, 4);
        paintingGrid = buildGrid(GlassStyle.FIRST_PAINTING, GlassStyle.WALLPAPER, 5);
        swatches.addView(classicGrid, ui.full(WRAP_CONTENT));
        swatches.addView(paintingGrid, ui.full(WRAP_CONTENT));
        root.addView(swatches, ui.full(WRAP_CONTENT));
        ui.divider(root);

        // 随壁纸动态配色行：零权限读取系统 Monet 色板，换壁纸后自动跟随。
        wallpaperRow = ui.row();
        ui.wire(wallpaperRow, () -> {
            GlassStyle cur = host.state().current();
            host.onGradientSelected(GlassStyle.WALLPAPER, cur.hue1, cur.hue2, true);
        });
        wallpaperDot = new View(host.context());
        wallpaperRow.addView(wallpaperDot, ui.size(21, 21));
        wallpaperTitle = ui.text("随壁纸", 15, ui.ink);
        ui.pad(wallpaperTitle, 10, 0, 0, 0);
        wallpaperRow.addView(wallpaperTitle, ui.flex(WRAP_CONTENT));
        wallpaperMix = new View(host.context());
        wallpaperRow.addView(wallpaperMix, ui.size(50, 21));
        wallpaperCheck = new ImageView(host.context());
        wallpaperCheck.setScaleType(ImageView.ScaleType.CENTER);
        wallpaperRow.addView(wallpaperCheck, ui.size(26, 26));
        root.addView(wallpaperRow, ui.full(ui.dense ? 49 : 54));
        ui.divider(root);

        // 内联自定义双色入口：点按展开或选中后拖动滑块，上方键盘实时联动预览。
        customRow = ui.row();
        ui.wire(customRow, () -> {
            GlassStyle cur = host.state().current();
            if (cur.gradient != GlassStyle.CUSTOM) {
                customExpanded = true;
                host.onGradientSelected(GlassStyle.CUSTOM, cur.hue1, cur.hue2, true);
            } else {
                customExpanded = !customExpanded;
                bind(host.state(), host.ui());
            }
        });
        View wheel = new View(host.context());
        GradientDrawable spectrum = new GradientDrawable();
        spectrum.setShape(GradientDrawable.OVAL);
        spectrum.setGradientType(GradientDrawable.SWEEP_GRADIENT);
        spectrum.setColors(new int[]{0xffffc584, 0xffcde9a7, 0xff79dece, 0xff82b9fd, 0xffb897ee, 0xfff096bb, 0xffffc584});
        wheel.setBackground(spectrum);
        wheel.setForeground(new InsetDrawable(ui.shape(ui.paper, 6), ui.dp(6)));
        customRow.addView(wheel, ui.size(21, 21));
        customTitle = ui.text("自定义渐变", 15, ui.ink);
        ui.pad(customTitle, 10, 0, 0, 0);
        customRow.addView(customTitle, ui.flex(WRAP_CONTENT));
        customMix = new View(host.context());
        customRow.addView(customMix, ui.size(50, 21));
        customArrow = new ImageView(host.context());
        customArrow.setScaleType(ImageView.ScaleType.CENTER);
        customRow.addView(customArrow, ui.size(26, 26));
        root.addView(customRow, ui.full(ui.dense ? 49 : 54));

        customEditor = ui.column();
        ui.pad(customEditor, 0, 0, 0, 8);
        GlassStyle init = host.state().current();
        customExpanded = init.gradient == GlassStyle.CUSTOM;
        hue1Slider = ui.slider(customEditor, "起始色", 0, 359, init.hue1, "°", true,
                x -> host.onGradientSelected(GlassStyle.CUSTOM, x, host.state().current().hue2, false),
                host::onCommit);
        hue2Slider = ui.slider(customEditor, "结束色", 0, 359, init.hue2, "°", true,
                x -> host.onGradientSelected(GlassStyle.CUSTOM, host.state().current().hue1, x, false),
                host::onCommit);
        root.addView(customEditor, ui.full(WRAP_CONTENT));
        ui.divider(root);

        shapeSection = ui.column();
        shapeSeg = ui.choices(shapeSection, "渐变形态", SHAPES, init.optics.shape(), shape -> {
            GlassStyle cur = host.state().current();
            host.state().update(cur.withOptics(cur.optics.withShape(shape)));
            host.onStyleMutated(false, false);
            host.onCommit();
        });
        ui.divider(shapeSection);
        root.addView(shapeSection, ui.full(WRAP_CONTENT));

        strengthSlider = ui.slider(root, "渐变强度", 0, 100, init.strength, "%", init.gradient != 0,
                v -> host.onDialChanged(Dial.STRENGTH, v, true), host::onCommit);
        ui.divider(root);

        gravityToggle = ui.toggle(root, "重力流动", "", init.gravity, on -> {
            host.state().update(host.state().current().withGravity(on));
            host.onStyleMutated(false, false);
            host.onCommit();
        });
        lightTools = ui.row();
        lightTools.addView(ui.action("定格光影", 14, ui.sea, () -> host.onPlaceLight(false)), ui.flex(46));
        lightTools.addView(ui.action("复原光影", 14, ui.ink, () -> host.onPlaceLight(true)), ui.flex(46));
        root.addView(lightTools, ui.full(WRAP_CONTENT));
        ui.divider(root);

        advancedToggle = ui.action("更多光影设置", 15, ui.ink, () -> {
            boolean next = !host.fineColor();
            host.setFineColor(next);
            bind(host.state(), host.ui());
            if (next) host.onScrollHint(160);
        });
        advancedToggle.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(advancedToggle, ui.full(52));

        advancedBox = ui.column();
        root.addView(advancedBox, ui.full(WRAP_CONTENT));
    }

    private LinearLayout buildGrid(int first, int end, int columns) {
        StudioUi ui = host.ui();
        LinearLayout grid = ui.column();
        GlassStyle sampleStyle = host.state().current();
        for (int start = first; start < end; start += columns) {
            LinearLayout row = ui.row();
            ui.pad(row, 0, start == first ? 9 : ui.dense ? 5 : 8, 0, 0);
            for (int i = start; i < Math.min(end, start + columns); i++) {
                int preset = i;
                Tile tile = buildTile(row, i - start, GradientPalette.NAMES[i],
                        MistArtwork.swatch(i, sampleStyle, ui.dp(14)),
                        () -> {
                            customExpanded = false;
                            GlassStyle cur = host.state().current();
                            host.onGradientSelected(preset, cur.hue1, cur.hue2, true);
                        });
                tiles.add(tile);
            }
            grid.addView(row, ui.full(WRAP_CONTENT));
        }
        return grid;
    }

    private Tile buildTile(LinearLayout row, int column, String label, Drawable art, Runnable select) {
        StudioUi ui = host.ui();
        LinearLayout item = ui.column();
        ui.wire(item, select);
        item.setContentDescription(label);
        FrameLayout frame = new FrameLayout(host.context());
        View image = new View(host.context());
        image.setBackground(art);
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
        if (ui.largeType) {
            name.setAutoSizeTextTypeUniformWithConfiguration(14, 23, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
        }
        item.addView(name, ui.full(ui.largeType ? 34 : 24));
        LinearLayout.LayoutParams cell = ui.flex(WRAP_CONTENT);
        if (column > 0) cell.leftMargin = ui.dp(host.narrow() ? 2 : 6);
        row.addView(item, cell);
        return new Tile(presetIdFor(label), item, frame, check, name);
    }

    private static int presetIdFor(String label) {
        for (int i = 0; i < GradientPalette.NAMES.length; i++) {
            if (GradientPalette.NAMES[i].equals(label)) return i;
        }
        return 0;
    }

    View view() {
        return root;
    }

    boolean isCustomExpanded() {
        return customExpanded;
    }

    void setCustomExpanded(boolean expanded) {
        customExpanded = expanded;
    }

    void bind(StudioState state, StudioUi ui) {
        GlassStyle s = state.current();
        collectionSeg.setSelected(state.paintings ? 1 : 0);
        classicGrid.setVisibility(state.paintings ? View.GONE : View.VISIBLE);
        paintingGrid.setVisibility(state.paintings ? View.VISIBLE : View.GONE);

        for (Tile t : tiles) {
            boolean active = s.gradient == t.id;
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

        boolean isWallpaper = s.gradient == GlassStyle.WALLPAPER;
        int[] monet = GradientPalette.monetStops();
        GradientDrawable dot = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{monet[1], monet[2]});
        dot.setShape(GradientDrawable.OVAL);
        wallpaperDot.setBackground(dot);
        wallpaperRow.setSelected(isWallpaper);
        wallpaperTitle.setTextColor(isWallpaper ? ui.sea : ui.ink);
        GradientDrawable monetBar = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{monet[0], monet[1], monet[2]});
        monetBar.setCornerRadius(ui.dp(12));
        monetBar.setStroke(ui.dp(.65f), 0x18233849);
        wallpaperMix.setBackground(monetBar);
        wallpaperCheck.setImageDrawable(isWallpaper ? ui.icon(Kind.CHECK, ui.sea, 18) : null);

        boolean isCustom = s.gradient == GlassStyle.CUSTOM;
        if (!isCustom) customExpanded = false;
        customRow.setSelected(isCustom);
        customTitle.setTextColor(isCustom ? ui.sea : ui.ink);
        int[] mixed = s.customStops();
        GradientDrawable ends = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{mixed[1], mixed[2], mixed[3]});
        ends.setCornerRadius(ui.dp(12));
        customMix.setBackground(ends);
        customArrow.setImageDrawable(ui.icon(
                isCustom ? (customExpanded ? Kind.UP : Kind.DOWN) : Kind.RIGHT,
                isCustom ? ui.sea : ui.muted, 17));
        customEditor.setVisibility(customExpanded ? View.VISIBLE : View.GONE);
        hue1Slider.bind(s.hue1, true);
        hue2Slider.bind(s.hue2, true);

        shapeSection.setVisibility(s.gradient != 0 ? View.VISIBLE : View.GONE);
        shapeSeg.setSelected(s.optics.shape());
        strengthSlider.bind(s.strength, s.gradient != 0);

        gravityToggle.setChecked(s.gravity);
        String hint = s.optics.placed() && !s.gravity ? "光影已定格，开启后可围绕当前位置流动"
                : s.optics.placed() && s.shine > 0 ? "围绕定格位置流动，放稳即停"
                : s.gradient == 0 ? "选一款渐变，或横拖预览并定格侧光"
                : s.strength == 0 ? "调高渐变强度后生效" : "倾斜手机时流动，连续打字时保持稳定";
        gravityToggle.hint.setText(hint);

        boolean moving = s.gravityActive();
        boolean placed = s.optics.placed();
        lightTools.setVisibility(!moving && !placed ? View.GONE
                : host.hasLightDraft() ? View.INVISIBLE : View.VISIBLE);
        lightTools.getChildAt(0).setVisibility(moving ? View.VISIBLE : View.GONE);
        lightTools.getChildAt(1).setVisibility(placed ? View.VISIBLE : View.GONE);

        boolean open = host.fineColor();
        advancedToggle.setContentDescription("更多光影设置" + (open ? "，已展开" : "，已收起"));
        ui.glyph(advancedToggle, open ? Kind.UP : Kind.DOWN, 18, true);
        if (open) {
            advancedBox.setVisibility(View.VISIBLE);
            if (daylight == null) {
                daylight = new StudioDaylight(advancedBox, ui, host.previewHour(), s.optics.cycle(), value -> {
                    host.discardDraft();
                    GlassStyle now = host.state().current();
                    host.state().update(now.withOptics(now.optics.withCycle(value)));
                    host.onStyleMutated(false, false);
                }, host::onCommit);
            } else {
                daylight.sync(host.previewHour(), s.optics.cycle());
            }
        } else {
            advancedBox.setVisibility(View.GONE);
        }
    }
}
