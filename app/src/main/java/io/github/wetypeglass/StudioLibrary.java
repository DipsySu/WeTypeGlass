package io.github.wetypeglass;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioState.MODES;

/** Local theme snapshots. The picker does not expose names or entries to the IME. */
final class StudioLibrary {
    private final Activity host;
    private final StudioUi ui;
    private final ThemeSettings current;
    private final boolean light;
    private final Consumer<ThemeSettings> apply;
    private final ThemeLibrary library;
    private final java.util.function.BiConsumer<String,ThemeSettings> share;

    StudioLibrary(Activity host, StudioUi ui, ThemeSettings current, boolean light, Consumer<ThemeSettings> apply,
                  java.util.function.BiConsumer<String,ThemeSettings> share) {
        this.host = host;
        this.ui = ui;
        this.current = current;
        this.light = light;
        this.apply = apply;
        this.share = share;
        library = new ThemeLibrary(host);
    }

    void showFavorites() {
        StudioUi.Picker picker = ui.new Picker("主题收藏");
        List<ThemeLibrary.Entry> entries = library.entries();
        if (entries.isEmpty()) {
            picker.note("还没有收藏。把喜欢的浅色和深色搭配存到一起，下次可以一键切换。");
        } else {
            for (int i=0;i<entries.size();i++) addEntry(picker,entries.get(i),i,entries.size());
        }
        picker.primary("收藏当前搭配", () -> {
            picker.dismiss();
            nameTheme();
        });
        picker.show();
    }

    private void addEntry(StudioUi.Picker picker, ThemeLibrary.Entry entry, int index, int count) {
        LinearLayout line = ui.row();
        line.setMinimumHeight(ui.dp(72));
        ThemeSettings target = entry.settings;
        boolean active = current.equals(target);
        LinearLayout applyButton = ui.row();
        ui.wire(applyButton, () -> {
            picker.dismiss();
            apply.accept(target);
            toast("已应用「" + entry.name + "」");
        });
        applyButton.setContentDescription("应用主题 " + entry.name);
        ui.pad(applyButton, 0, 7, 4, 7);
        View tile = new ThemeSwatch(host,target,light,active,ui.sea);
        applyButton.addView(tile,ui.size(64,46));
        LinearLayout copy = ui.column();
        ui.pad(copy, 11, 0, 5, 0);
        applyButton.setSelected(active);
        TextView title = ui.bold(entry.name, 16, active ? ui.sea : ui.ink);
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(title, ui.full(WRAP_CONTENT));
        TextView caption = ui.text(description(target), 12, ui.muted);
        caption.setSingleLine();
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ui.pad(caption, 0, 4, 0, 0);
        copy.addView(caption, ui.full(WRAP_CONTENT));
        applyButton.addView(copy,ui.flex(WRAP_CONTENT));
        line.addView(applyButton, ui.flex(WRAP_CONTENT));
        line.addView(ui.iconButton(StudioIcon.Kind.DOTS,"借用或管理 "+entry.name,21,
                () -> options(entry,picker,index,count)),ui.size(44,44));
        picker.body.addView(line, ui.full(WRAP_CONTENT));
        ui.divider(picker.body);
    }

    private void options(ThemeLibrary.Entry entry, StudioUi.Picker libraryPicker, int index, int count) {
        StudioUi.Picker picker = ui.new Picker(entry.name);
        String name = light ? "浅色" : "深色";
        picker.note("只调整当前"+name+"外观，另一套和收藏保持不变。");
        GlassStyle from = entry.settings.forLight(light);
        GlassStyle to = current.forLight(light);
        for (boolean colors : new boolean[]{true,false}) {
            String label = colors ? "只借配色" : "只借玻璃";
            LinearLayout option = ui.caption(label,colors ? "渐变颜色、强度和首选词颜色"
                    : "材质、透光度、模糊和高光");
            ui.pad(option,0,12,0,12);
            ui.wire(option,() -> {
                picker.dismiss();
                libraryPicker.dismiss();
                GlassStyle next = colors ? to.borrowColors(from) : to.borrowGlass(from);
                apply.accept(current.withStyle(light,next));
                toast(name+"已借用「"+entry.name+"」的"+(colors ? "配色" : "玻璃参数"));
            });
            picker.body.addView(option,ui.full(WRAP_CONTENT));
            ui.divider(picker.body);
        }
        picker.body.addView(ui.action("分享或导出主题",15,ui.sea,() -> {
            picker.dismiss();
            libraryPicker.dismiss();
            share.accept(entry.name,entry.settings);
        }),ui.full(50));
        ui.divider(picker.body);
        LinearLayout manage = ui.row();
        manage.addView(ui.action("重命名",15,ui.ink,() -> {
            picker.dismiss();
            editName(entry,libraryPicker,null);
        }),ui.flex(52));
        for (int delta : new int[]{-1,1}) {
            if (index+delta < 0 || index+delta >= count) continue;
            manage.addView(ui.action(delta < 0 ? "上移" : "下移",15,ui.ink,() -> {
                boolean moved = library.move(entry.name,delta);
                picker.dismiss();
                libraryPicker.dismiss();
                if (!moved) toast("未能调整顺序");
                showFavorites();
            }),ui.flex(52));
        }
        picker.body.addView(manage,ui.full(52));
        ui.divider(picker.body);
        picker.body.addView(ui.action("删除收藏",15,ui.danger,() -> {
            picker.dismiss();
            confirmRemove(entry,libraryPicker);
        }),ui.full(52));
        picker.show();
    }

    private String description(ThemeSettings settings) {
        return MODES[settings.mode] + "  ·  浅 " + GradientPalette.NAMES[settings.light.gradient]
                + "  /  深 " + GradientPalette.NAMES[settings.dark.gradient];
    }

    void nameTheme() {
        editName(null,null,null);
    }

    void nameImported(String name) {
        editName(null,null,name);
    }

    private void editName(ThemeLibrary.Entry original, StudioUi.Picker parent, String imported) {
        StudioUi.Picker picker = ui.new Picker(original != null ? "重命名收藏" :
                imported == null ? "收藏当前主题" : "收藏导入的主题");
        if (original == null) picker.note("浅色用 " + GradientPalette.NAMES[current.light.gradient] + "，深色用 "
                + GradientPalette.NAMES[current.dark.gradient] + "。两套外观和动效会一起保存。");
        EditText input = new EditText(host);
        input.setSingleLine(true);
        input.setHint("主题名称");
        input.setTextColor(ui.ink);
        input.setHintTextColor(ui.muted);
        input.setTextSize(16);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(ThemeLibrary.MAX_NAME)});
        String light = GradientPalette.NAMES[current.light.gradient];
        String dark = GradientPalette.NAMES[current.dark.gradient];
        String title = CuratedThemes.title(current);
        input.setText(original != null ? original.name : imported != null ? imported :
                !title.equals("我的雾光") ? title :
                light.equals(dark) ? light : light + " · " + dark);
        input.selectAll();
        GradientDrawable field = ui.shape(ui.soft,14);
        field.setStroke(Math.max(1,ui.dp(.6f)),ui.line);
        input.setBackground(field);
        ui.pad(input,14,0,14,0);
        picker.body.addView(input, ui.full(52));
        Runnable save = () -> {
            if (original == null) {
                saveName(input,picker);
                return;
            }
            String next = input.getText().toString().trim();
            if (!library.rename(original.name,next)) {
                input.setError(next.isEmpty() ? "请输入主题名称" : "此名称已被使用，请换一个");
                return;
            }
            picker.dismiss();
            parent.dismiss();
            showFavorites();
        };
        picker.primary(original == null ? "保存主题" : "保存名称",save);
        input.setOnEditorActionListener((view,action,event) -> {
            if (action == EditorInfo.IME_ACTION_DONE || (event != null
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) save.run();
                return true;
            }
            return false;
        });
        picker.setOnShowListener(ignored -> {
            input.requestFocus();
            input.setSelection(0,input.length());
            picker.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        });
        picker.show();
    }

    private void saveName(EditText input, StudioUi.Picker editor) {
        String name = input.getText().toString().trim();
        if (name.isEmpty()) {
            input.setError("请输入主题名称");
            input.requestFocus();
            return;
        }
        for (ThemeLibrary.Entry entry : library.entries()) {
            if (entry.name.equals(name)) {
                confirmReplace(name,editor);
                return;
            }
        }
        store(name,editor);
    }

    private void confirmReplace(String name, StudioUi.Picker editor) {
        StudioUi.Picker confirm = ui.new Picker("更新同名主题？");
        confirm.note("将用当前的浅色、深色和动效设置替换「" + name + "」。");
        confirm.primary("确认更新", () -> {
            confirm.dismiss();
            store(name,editor);
        });
        confirm.show();
    }

    private void store(String name, StudioUi.Picker editor) {
        boolean saved = library.put(name,current);
        if (saved) editor.dismiss();
        toast(saved ? "已收藏「" + name + "」" : "未能保存主题");
    }

    private void confirmRemove(ThemeLibrary.Entry entry, StudioUi.Picker parent) {
        StudioUi.Picker confirm = ui.new Picker("删除收藏？");
        confirm.note("将删除「" + entry.name + "」，当前外观不变。");
        confirm.primary("删除", () -> {
            boolean removed = library.remove(entry.name);
            confirm.dismiss();
            parent.dismiss();
            if (removed) {
                toast("已删除「" + entry.name + "」");
                showFavorites();
            } else {
                toast("未能删除主题");
            }
        });
        confirm.show();
    }

    private void toast(String message) {
        Toast.makeText(host,message,Toast.LENGTH_SHORT).show();
    }
}
