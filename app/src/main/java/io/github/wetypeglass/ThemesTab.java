package io.github.wetypeglass;

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioIcon.Kind;

/** 「主题」标签页：六套精选主题卡片与导入/分享入口，支持就地更新选中状态。 */
final class ThemesTab {
    private final LinearLayout root;
    private final List<Card> cards = new ArrayList<>();

    private record Card(CuratedThemes.Theme item, LinearLayout container, ThemeSwatch swatch, TextView name) {}

    ThemesTab(StudioHost host) {
        StudioUi ui = host.ui();
        root = ui.column();
        int padH = host.narrow() ? 15 : 20;
        ui.pad(root, padH, ui.dense ? 16 : 20, padH, 8);
        int columns = ui.largeType ? 2 : 3;
        LinearLayout row = null;
        for (int i = 0; i < CuratedThemes.ALL.size(); i++) {
            CuratedThemes.Theme item = CuratedThemes.ALL.get(i);
            if (i % columns == 0) {
                row = ui.row();
                row.setGravity(Gravity.TOP);
                root.addView(row, ui.full(WRAP_CONTENT));
            }
            LinearLayout card = ui.column();
            card.setContentDescription(item.name() + "，" + item.caption() + "，应用浅色和深色两套外观");
            ui.wire(card, () -> host.onApplyCurated(item));
            ThemeSwatch swatch = new ThemeSwatch(
                    host.context(), item.settings(), host.state().light, false, ui.sea);
            card.addView(swatch, ui.full(ui.largeType ? 88 : ui.dense ? 78 : 88));
            TextView name = ui.bold(item.name(), 14, ui.ink);
            name.setGravity(Gravity.CENTER);
            card.addView(name, ui.full(ui.largeType ? 39 : 34));
            LinearLayout.LayoutParams slot = ui.flex(WRAP_CONTENT);
            slot.bottomMargin = ui.dp(ui.dense ? 9 : 13);
            if (i % columns != 0) slot.leftMargin = ui.dp(12);
            row.addView(card, slot);
            cards.add(new Card(item, card, swatch, name));
        }
        ui.divider(root);
        LinearLayout actions = ui.largeType ? ui.column() : ui.row();
        actions.addView(themeAction(host, "导入主题", Kind.IMPORT, host::onImportTheme),
                ui.largeType ? ui.full(50) : ui.flex(54));
        actions.addView(themeAction(host, "分享主题", Kind.SHARE, host::onShareCurrent),
                ui.largeType ? ui.full(50) : ui.flex(54));
        root.addView(actions, ui.full(WRAP_CONTENT));
    }

    View view() {
        return root;
    }

    void bind(StudioState state, StudioUi ui) {
        for (Card c : cards) {
            boolean selected = c.item.settings().matchesLook(state.theme);
            c.container.setSelected(selected);
            c.swatch.update(state.light, selected, ui.sea);
            c.name.setTextColor(selected ? ui.sea : ui.ink);
        }
    }

    private static View themeAction(StudioHost host, String name, Kind glyph, Runnable click) {
        StudioUi ui = host.ui();
        LinearLayout pair = ui.row();
        pair.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(host.context());
        icon.setImageDrawable(ui.icon(glyph, ui.muted, 18));
        pair.addView(icon, ui.size(18, 18));
        TextView label = ui.text(name, 14, ui.muted);
        ui.pad(label, 7, 0, 0, 0);
        pair.addView(label);
        pair.setContentDescription(name);
        ui.wire(pair, click);
        return pair;
    }
}
