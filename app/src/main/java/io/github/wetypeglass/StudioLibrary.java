package io.github.wetypeglass;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioState.MODES;

/** 本机主题收藏管理弹窗，支持列表内就地排序与刷新，避免弹窗反复关闭重弹。 */
final class StudioLibrary {
    // Each entry owns a swatch and several controls. Keep the number of live
    // views bounded even when a legacy library contains thousands of themes.
    private static final int PAGE_SIZE = 32;
    private int page;
    private final Activity host;
    private final StudioUi ui;
    private final ThemeSettings current;
    private final boolean light;
    private final Consumer<ThemeSettings> apply;
    private ThemeLibrary library;
    private final BiConsumer<String, ThemeSettings> share;

    StudioLibrary(Activity host, StudioUi ui, ThemeSettings current, boolean light,
                  Consumer<ThemeSettings> apply, BiConsumer<String, ThemeSettings> share) {
        this.host = host;
        this.ui = ui;
        this.current = current;
        this.light = light;
        this.apply = apply;
        this.share = share;
        library = new ThemeLibrary(host);
    }

    void showFavorites() {
        if (showMigrationError(this::showFavorites)) return;
        StudioUi.Picker picker = ui.new Picker("主题收藏");
        LinearLayout listBox = ui.column();
        picker.body.addView(listBox, ui.full(WRAP_CONTENT));
        populate(picker, listBox, library.entries(), 0);
        picker.primary("收藏当前搭配", () -> nameTheme(() -> populate(picker, listBox, library.entries(), 0)));
        picker.show();
    }

    private boolean showMigrationError(Runnable retry) {
        if (library.migration == ThemeLibrary.Migration.READY) return false;
        StudioUi.Picker picker = ui.new Picker("暂时无法载入收藏");
        picker.note(library.migration == ThemeLibrary.Migration.TOO_LARGE
                ? "旧收藏文件超过 " + (LegacyPrefsXml.LIBRARY_MAX_BYTES / 1024 / 1024)
                        + " MiB。请先在原环境中备份并缩小收藏库，再重试。"
                : "未能迁移旧收藏。原文件已保留，暂时无法添加收藏。请检查可用存储空间后重试。");
        picker.primary("重新读取", () -> {
            picker.dismiss();
            library = new ThemeLibrary(host);
            retry.run();
        });
        picker.show();
        return true;
    }

    private void populate(StudioUi.Picker picker, LinearLayout listBox, List<ThemeLibrary.Entry> entries, int requested) {
        listBox.removeAllViews();
        int last = Math.max(0, (entries.size() - 1) / PAGE_SIZE);
        int next = Math.max(0, Math.min(requested, last));
        if (next != page) picker.scrollToTop();
        page = next;
        if (entries.isEmpty()) {
            TextView empty = ui.text("还没有收藏。把喜欢的浅色和深色搭配存到一起，下次可以一键切换。", 14, ui.muted);
            empty.setLineSpacing(ui.dp(5), 1f);
            ui.pad(empty, 0, 6, 0, 14);
            listBox.addView(empty, ui.full(WRAP_CONTENT));
            return;
        }
        Runnable refresh = () -> populate(picker, listBox, library.entries(), page);
        if (last > 0) navigation(picker, listBox, entries, last);
        int end = Math.min(entries.size(), (page + 1) * PAGE_SIZE);
        for (int i = page * PAGE_SIZE; i < end; i++) {
            addEntry(picker, listBox, entries.get(i), i, entries.size(), refresh);
        }
        if (last > 0) navigation(picker, listBox, entries, last);
    }

    private void navigation(StudioUi.Picker picker, LinearLayout box, List<ThemeLibrary.Entry> entries, int last) {
        LinearLayout row = ui.row();
        TextView previous = ui.action("上一页", 14, ui.sea, () -> populate(picker, box, entries, page - 1));
        TextView next = ui.action("下一页", 14, ui.sea, () -> populate(picker, box, entries, page + 1));
        if (page == 0) previous.setVisibility(View.INVISIBLE);
        if (page == last) next.setVisibility(View.INVISIBLE);
        row.addView(previous, ui.flex(48));
        row.addView(ui.text((page + 1) + " / " + (last + 1), 13, ui.muted), ui.size(WRAP_CONTENT, WRAP_CONTENT));
        row.addView(next, ui.flex(48));
        box.addView(row, ui.full(WRAP_CONTENT));
    }

    private void addEntry(StudioUi.Picker picker, LinearLayout listBox, ThemeLibrary.Entry entry,
                          int index, int count, Runnable refresh) {
        LinearLayout line = ui.row();
        line.setMinimumHeight(ui.dp(72));
        ThemeSettings target = entry.settings;
        boolean active = current.matchesLook(target);
        LinearLayout applyButton = ui.row();
        ui.wire(applyButton, () -> {
            picker.dismiss();
            apply.accept(target);
            toast("已应用「" + entry.name + "」");
        });
        applyButton.setContentDescription("应用主题 " + entry.name);
        ui.pad(applyButton, 0, 7, 4, 7);
        View tile = new ThemeSwatch(host, target, light, active, ui.sea);
        applyButton.addView(tile, ui.size(64, 46));
        LinearLayout copy = ui.column();
        ui.pad(copy, 11, 0, 5, 0);
        applyButton.setSelected(active);
        TextView title = ui.bold(entry.name, 16, active ? ui.sea : ui.ink);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(title, ui.full(WRAP_CONTENT));
        TextView caption = ui.text(description(target), 12, ui.muted);
        caption.setMaxLines(2);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        ui.pad(caption, 0, 4, 0, 0);
        copy.addView(caption, ui.full(WRAP_CONTENT));
        applyButton.addView(copy, ui.flex(WRAP_CONTENT));
        line.addView(applyButton, ui.flex(WRAP_CONTENT));

        // 列表内快捷排序，就地刷新不重弹弹窗。
        if (count > 1) {
            if (index > 0) {
                line.addView(ui.iconButton(StudioIcon.Kind.UP, "上移 " + entry.name, 17, () -> {
                    if (library.move(entry.name, -1)) refresh.run();
                }), ui.size(34, 44));
            }
            if (index + 1 < count) {
                line.addView(ui.iconButton(StudioIcon.Kind.DOWN, "下移 " + entry.name, 17, () -> {
                    if (library.move(entry.name, 1)) refresh.run();
                }), ui.size(34, 44));
            }
        }
        line.addView(ui.iconButton(StudioIcon.Kind.DOTS, "借用或管理 " + entry.name, 20,
                () -> options(entry, picker, refresh)), ui.size(40, 44));
        listBox.addView(line, ui.full(WRAP_CONTENT));
        ui.divider(listBox);
    }

    private void options(ThemeLibrary.Entry entry, StudioUi.Picker libraryPicker, Runnable refresh) {
        StudioUi.Picker picker = ui.new Picker(entry.name);
        String name = light ? "浅色" : "深色";
        picker.note("只借用时仅调整当前" + name + "外观，另一套和收藏保持不变。");
        GlassStyle from = entry.settings.forLight(light);
        GlassStyle to = current.forLight(light);
        for (boolean colors : new boolean[]{true, false}) {
            String label = colors ? "只借配色" : "只借玻璃";
            LinearLayout option = ui.caption(label, colors ? "渐变颜色、强度和首选词颜色" : "材质、透光度、模糊和高光");
            ui.pad(option, 0, 12, 0, 12);
            ui.wire(option, () -> {
                picker.dismiss();
                libraryPicker.dismiss();
                GlassStyle next = colors ? to.borrowColors(from) : to.borrowGlass(from);
                apply.accept(current.withStyle(light, next));
                toast(name + "已借用「" + entry.name + "」的" + (colors ? "配色" : "玻璃参数"));
            });
            picker.body.addView(option, ui.full(WRAP_CONTENT));
            ui.divider(picker.body);
        }
        picker.body.addView(ui.action("分享或导出主题", 15, ui.sea, () -> {
            picker.dismiss();
            libraryPicker.dismiss();
            share.accept(entry.name, entry.settings);
        }), ui.full(50));
        ui.divider(picker.body);
        LinearLayout manage = ui.row();
        manage.addView(ui.action("重命名", 15, ui.ink, () -> {
            picker.dismiss();
            editName(entry, null, refresh);
        }), ui.flex(52));
        final boolean[] armedDelete = {false};
        TextView[] deleteBtn = new TextView[1];
        deleteBtn[0] = ui.action("删除收藏", 15, ui.danger, () -> {
            if (!armedDelete[0]) {
                armedDelete[0] = true;
                deleteBtn[0].setText("再次点击确认删除");
                return;
            }
            boolean removed = library.remove(entry.name);
            picker.dismiss();
            if (removed) {
                toast("已删除「" + entry.name + "」");
                refresh.run();
            } else {
                toast("未能删除主题");
            }
        });
        manage.addView(deleteBtn[0], ui.flex(52));
        picker.body.addView(manage, ui.full(52));
        picker.show();
    }

    private String description(ThemeSettings settings) {
        return MODES[settings.mode] + "  ·  浅 " + GradientPalette.label(settings.light)
                + "  /  深 " + GradientPalette.label(settings.dark);
    }

    void nameTheme(Runnable onSaved) {
        editName(null, null, onSaved);
    }

    void nameImported(String name) {
        editName(null, name, null);
    }

    private void editName(ThemeLibrary.Entry original, String imported, Runnable onChanged) {
        if (showMigrationError(() -> editName(original, imported, onChanged))) return;
        StudioUi.Picker picker = ui.new Picker(original != null ? "重命名收藏"
                : imported == null ? "收藏当前主题" : "收藏导入的主题");
        if (original == null) {
            picker.note("浅色用 " + GradientPalette.label(current.light)
                    + "，深色用 " + GradientPalette.label(current.dark) + "。两套外观和动效会一起保存。");
        }
        EditText input = new EditText(host);
        input.setSingleLine(true);
        input.setHint("主题名称");
        input.setTextColor(ui.ink);
        input.setHintTextColor(ui.muted);
        input.setTextSize(16);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ThemeLibrary.MAX_NAME)});
        String lightName = GradientPalette.label(current.light);
        String darkName = GradientPalette.label(current.dark);
        String title = CuratedThemes.title(current);
        input.setText(original != null ? original.name : imported != null ? imported
                : !title.equals("我的雾光") ? title
                : lightName.equals(darkName) ? lightName : lightName + " · " + darkName);
        input.selectAll();
        GradientDrawable field = ui.shape(ui.soft, 14);
        field.setStroke(Math.max(1, ui.dp(.6f)), ui.line);
        input.setBackground(field);
        ui.pad(input, 14, 0, 14, 0);
        picker.body.addView(input, ui.full(52));
        Runnable save = () -> {
            if (original == null) {
                saveName(input, picker, onChanged);
                return;
            }
            String next = input.getText().toString().trim();
            if (!library.rename(original.name, next)) {
                input.setError(next.isEmpty() ? "请输入主题名称" : "此名称已被使用，请换一个");
                return;
            }
            picker.dismiss();
            if (onChanged != null) onChanged.run();
        };
        picker.primary(original == null ? "保存主题" : "保存名称", save);
        input.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) save.run();
                return true;
            }
            return false;
        });
        picker.setOnShowListener(ignored -> {
            input.requestFocus();
            input.setSelection(0, input.length());
            picker.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        });
        picker.show();
    }

    private void saveName(EditText input, StudioUi.Picker editor, Runnable onChanged) {
        String name = input.getText().toString().trim();
        if (name.isEmpty()) {
            input.setError("请输入主题名称");
            input.requestFocus();
            return;
        }
        for (ThemeLibrary.Entry entry : library.entries()) {
            if (entry.name.equals(name)) {
                confirmReplace(name, editor, onChanged);
                return;
            }
        }
        store(name, editor, onChanged);
    }

    private void confirmReplace(String name, StudioUi.Picker editor, Runnable onChanged) {
        StudioUi.Picker confirm = ui.new Picker("更新同名主题？");
        confirm.note("将用当前的浅色、深色和动效设置替换「" + name + "」。");
        confirm.primary("确认更新", () -> {
            confirm.dismiss();
            store(name, editor, onChanged);
        });
        confirm.show();
    }

    private void store(String name, StudioUi.Picker editor, Runnable onChanged) {
        boolean saved = library.put(name, current);
        if (saved) {
            editor.dismiss();
            if (onChanged != null) onChanged.run();
        }
        toast(saved ? "已收藏「" + name + "」" : "未能保存主题");
    }

    private void toast(String message) {
        Toast.makeText(host, message, Toast.LENGTH_SHORT).show();
    }
}
