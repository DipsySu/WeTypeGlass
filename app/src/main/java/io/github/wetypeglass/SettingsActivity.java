package io.github.wetypeglass;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioIcon.Kind;
import static io.github.wetypeglass.StudioState.Dial;
import static io.github.wetypeglass.StudioState.MODES;

/** Explicit LSPosed entry. No intent, caller or URI supplies theme values. */
public final class SettingsActivity extends Activity {
    private static final GlassStyle.Finish[] FINISHES = GlassStyle.Finish.values();
    private static final String[] FINISH_NAMES = java.util.Arrays.stream(FINISHES)
            .map(f -> f.title).toArray(String[]::new);
    private static final String[] SHAPES = {"原样","柔雾","极光","地平线","弥散","光带"};
    private static final String[] TABS = {"渐变","玻璃","按键","主题"};
    private static final String[] BACKGROUNDS = {"自动","纯白","纯黑","壁纸"};
    private static final int[] COLORS = {0xff07c160,0xff168dd8,0xff546fee,0xff9e61de,0xffe05687,0xffe87926};
    private static final String[] NAMES = {"微信绿","湖蓝","靛蓝","鸢尾紫","玫瑰粉","琥珀橙"};

    private StudioState state;
    private ThemeSettings persisted;
    private StudioHistory history;
    private StudioExchange exchange;
    private boolean fineGlass, fineColor;
    private TextView undo, redo, compare;
    private final Runnable endComparison = () -> compare(false);
    private StudioUi ui;
    private KeyboardPreview preview;
    private LinearLayout stage, header, profiles, tools, desk, nav, controls;
    private ScrollView scroll;
    private TextView gravityHint;
    private boolean dense, narrow, shortWindow, granted;
    private long installed;
    private int previewHour;
    private final Runnable persist = this::writeTheme;

    @Override protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        Configuration config = getResources().getConfiguration();
        boolean daylight = (config.uiMode & Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES;
        previewHour = DayCycle.localHour();
        persisted = StyleProvider.read(this);
        Object previous = getLastNonConfigurationInstance();
        history = previous instanceof StudioHistory h && h.current().equals(persisted)
                ? h : new StudioHistory(persisted);
        state = new StudioState(persisted,bundle==null ? daylight : bundle.getBoolean("light",daylight));
        state.tab = StudioState.THEMES;
        exchange = new StudioExchange(this,this::setTheme,() -> ui,bundle);
        if (bundle != null) {
            fineGlass = bundle.getBoolean("fineGlass");
            fineColor = bundle.getBoolean("fineColor");
            state.tab = bundle.getInt("tab",StudioState.THEMES);
            state.backdrop = bundle.getInt("backdrop");
        }
        dense = config.screenHeightDp < 830;
        narrow = config.screenWidthDp < 355 || config.fontScale > 1.12f;
        shortWindow = config.screenHeightDp < 620 || config.screenWidthDp > config.screenHeightDp
                || (config.fontScale > 1.3f && config.screenHeightDp < 710);
        ui = new StudioUi(this,state.light,dense);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        try { installed = getPackageManager().getPackageInfo(getPackageName(),0).lastUpdateTime; }
        catch (Exception ignored) { /* Any report counts. */ }

        FrameLayout root = new FrameLayout(this);
        root.setForceDarkAllowed(false);
        LinearLayout page = ui.column();
        int width = config.screenWidthDp > 460 ? ui.dp(460) : MATCH_PARENT;
        stage = ui.column();
        stage.setClipChildren(false);
        stage.setClipToPadding(false);
        page.addView(stage,ui.full(WRAP_CONTENT));
        header = ui.row();
        stage.addView(header,ui.full(dense ? 51 : 60));
        preview = new KeyboardPreview(this);
        preview.setElevation(ui.dp(6));
        preview.setOutlineAmbientShadowColor(0x50553a77);
        preview.setOutlineSpotShadowColor(0x80402a62);
        preview.setCompact(config.screenHeightDp < 695);
        preview.setExpanded(bundle != null ? bundle.getBoolean("expanded")
                : (config.screenHeightDp >= 725 && !ui.largeType) || shortWindow);
        stage.addView(preview,ui.full(WRAP_CONTENT));
        profiles = ui.largeType ? ui.column() : ui.row();
        if (ui.largeType) {
            profiles.setGravity(Gravity.CENTER);
            ui.pad(profiles,0,8,0,2);
        }
        stage.addView(profiles,ui.full(ui.largeType ? WRAP_CONTENT : dense ? 53 : 61));

        tools = ui.row();
        LinearLayout.LayoutParams toolRow = ui.full(44);
        toolRow.bottomMargin = ui.dp(9);
        stage.addView(tools,toolRow);
        preview.onDraftChange(this::updateTools);

        desk = ui.column();
        LinearLayout.LayoutParams panel = ui.full(shortWindow ? WRAP_CONTENT : 0);
        panel.topMargin = -ui.dp(28);
        if (!shortWindow) panel.weight = 1;
        page.addView(desk,panel);
        nav = ui.row();
        desk.addView(nav,ui.full(dense ? 53 : 59));
        controls = ui.column();
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        if (shortWindow) {
            // Let the entire page move in landscape and very short split-screen windows.
            desk.addView(controls,ui.full(WRAP_CONTENT));
            scroll.addView(page);
            scroll.setOnScrollChangeListener((v,x,y,oldX,oldY) -> preview.updateFlow());
            root.addView(scroll,new FrameLayout.LayoutParams(width,MATCH_PARENT,Gravity.CENTER_HORIZONTAL));
        } else {
            scroll.addView(controls);
            desk.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
            root.addView(page,new FrameLayout.LayoutParams(width,MATCH_PARENT,Gravity.CENTER_HORIZONTAL));
        }
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left,0,i.right,0);
            int pad = ui.dp(narrow ? 12 : 16);
            stage.setPadding(pad,i.top,pad,ui.dp(28));
            desk.setPadding(0,0,0,i.bottom);
            return insets;
        });
        setContentView(root);
        refreshPage();
    }

    private void refreshPage() {
        if (ui.light != state.light) ui = new StudioUi(this,state.light,dense);
        int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(ui.light ? flags : 0,flags);
        findViewById(android.R.id.content).setBackgroundColor(ui.paper);
        desk.setBackground(ui.sheet());
        GradientDrawable edge = ui.shape(Color.TRANSPARENT,20);
        edge.setStroke(ui.dp(.8f),ui.light ? 0xbbffffff : 0x35ffffff);
        preview.setForeground(edge);
        GradientDrawable rail = ui.shape(ui.light ? 0x80ffffff : 0x34111d2a,23);
        rail.setStroke(ui.dp(.65f),ui.light ? 0xbbffffff : 0x26ffffff);
        tools.setBackground(rail);
        ui.pad(tools,4,0,4,0);
        header.removeAllViews();
        ImageView logo = new ImageView(this);
        logo.setImageResource(getApplicationInfo().icon);
        header.addView(logo,ui.size(34,34));
        TextView title = ui.bold("雾光",23,ui.ink);
        title.setLetterSpacing(.04f);
        title.setSingleLine();
        if (narrow) title.setAutoSizeTextTypeUniformWithConfiguration(16,26,1,
                android.util.TypedValue.COMPLEX_UNIT_DIP);
        ui.pad(title,7,0,0,0);
        header.addView(title,ui.flex(WRAP_CONTENT));
        undo = ui.iconButton(Kind.UNDO,"撤销",20,() -> recall(true));
        redo = ui.iconButton(Kind.REDO,"重做",20,() -> recall(false));
        header.addView(undo,ui.size(44,44));
        header.addView(redo,ui.size(44,44));
        updateHistory();
        Runnable favorites = () -> library().showFavorites();
        if (narrow || getResources().getConfiguration().screenWidthDp < 400) {
            header.addView(ui.iconButton(Kind.BOOK,"主题收藏",23,favorites),ui.size(44,44));
        } else {
            TextView library = ui.action("主题收藏",14,ui.ink,favorites);
            ui.glyph(library,Kind.BOOK,17,false);
            ui.pad(library,12,0,12,0);
            GradientDrawable glass = ui.shape(ui.light ? 0x72ffffff : 0x24141e31,20);
            glass.setStroke(ui.dp(.8f),ui.light ? 0xbcffffff : 0x38ffffff);
            library.setBackground(glass);
            header.addView(library,ui.size(WRAP_CONTENT,38));
        }
        header.addView(ui.iconButton(Kind.DOTS,"更多设置",24,this::more),ui.size(44,44));
        preview.discardDraft();
        updateProfiles();
        updateTools();
        showTab(state.tab);
    }

    private void compare(boolean held) {
        preview.removeCallbacks(endComparison);
        preview.compare(held ? history.original().forLight(state.light).atHour(previewHour) : null);
        if (compare != null) {
            compare.setPressed(held);
            compare.setText(held ? "调整前" : ui.largeType ? "对比" : "按住对比");
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused && preview != null) {
            compare(false);
            preview.discardDraft();
        }
    }

    private void updateTools() {
        compare(false);
        tools.removeAllViews();
        boolean draft = preview.hasDraft();
        if (draft) {
            tools.addView(ui.action("取消",14,ui.muted,preview::discardDraft),ui.size(58,44));
            TextView hint = ui.text("仅预览",12,ui.muted);
            hint.setGravity(Gravity.CENTER);
            tools.addView(hint,ui.flex(44));
        } else {
            compare = ui.action(ui.largeType ? "对比" : "按住对比",13,ui.ink,() -> {
                // Keyboard and screen-reader activation gets a timed look.
                compare(true);
                preview.postDelayed(endComparison,1300);
            });
            compare.setContentDescription("按住查看本次调整前的效果");
            compare.setOnTouchListener((v,e) -> {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> compare(true);
                    case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> compare(false);
                }
                return true;
            });
            tools.addView(compare,ui.size(72,44));
            tools.addView(ui.action("试打",13,ui.ink,() -> {
                save();
                // Force-stopping WeType during first setup clears the temporary
                // grant even if the studio remains in the foreground.
                if (!StyleProvider.linked(this)) granted = StyleProvider.grant(this);
                StudioTryout.show(this,ui);
            }),ui.size(50,44));
            if (!state.current().optics.placed() && !narrow) {
                TextView hint = ui.text("横拖预览调光",12,ui.muted);
                hint.setGravity(Gravity.CENTER);
                tools.addView(hint,ui.flex(44));
            } else {
                tools.addView(new View(this),ui.flex(1));
            }
        }
        if (state.current().optics.placed() && !draft) {
            tools.addView(ui.action("复原",13,ui.muted,() -> placeLight(true)),ui.size(50,44));
        }
        TextView freeze = ui.action(ui.largeType ? "定格" : "定格光影",14,ui.sea,() -> placeLight(false));
        ui.pad(freeze,10,0,10,0);
        freeze.setBackground(ui.shape(ui.light ? 0xffe0f4ef : 0xff223d42,19));
        tools.addView(freeze,ui.size(WRAP_CONTENT,36));
    }

    private void placeLight(boolean reset) {
        GlassStyle style = state.current();
        state.update(reset ? style.center() : preview.freeze(style));
        preview.discardDraft();
        save();
        updateControls();
        updateTools();
        String message = reset ? "已复原光影" : style.gravity ? "已定格光影，重力流动已关闭" : "光影已定格";
        Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
    }

    private void updateProfiles() {
        profiles.removeAllViews();
        LinearLayout chooser = ui.row();
        chooser.setBackground(ui.shape(ui.light ? 0x1231496e : 0x36000000,24));
        ui.pad(chooser,4,4,4,4);
        for (int n=0;n<2;n++) {
            boolean light = n==0;
            boolean active = state.light==light;
            String label = light ? "浅色" : "深色";
            String name = GradientPalette.NAMES[state.theme.forLight(light).gradient];
            LinearLayout button = ui.row();
            ui.pad(button,narrow ? 7 : 10,0,narrow ? 7 : 10,0);
            button.setGravity(Gravity.CENTER);
            button.setContentDescription(label+"用 "+name);
            button.setSelected(active);
            if (active) {
                button.setBackground(ui.shape(ui.raised,19));
                button.setElevation(ui.dp(1.5f));
            }
            TextView mode = ui.bold(label,13,active ? ui.ink : ui.muted);
            if (!narrow) ui.glyph(mode,light ? Kind.SUN : Kind.MOON,16,false);
            button.addView(mode);
            TextView preset = ui.text(name,12,active ? ui.sea : ui.muted);
            ui.pad(preset,5,0,0,0);
            button.addView(preset);
            ui.wire(button,() -> {
                if (state.light == light) return;
                state.select(light);
                refreshPage();
            });
            if (!active && state.theme.mode!=GlassStyle.AUTO) {
                button.setEnabled(false);
                button.setAlpha(.5f);
            }
            chooser.addView(button,ui.largeType ? ui.flex(42) : ui.size(WRAP_CONTENT,34));
        }
        profiles.addView(chooser,ui.largeType ? ui.full(50) : ui.size(WRAP_CONTENT,42));
        if (!ui.largeType) profiles.addView(new View(this),ui.flex(1));
        TextView mode = ui.action(MODES[state.theme.mode],13,ui.ink,this::modes);
        ui.glyph(mode,Kind.DOWN,16,true);
        profiles.addView(mode,ui.size(WRAP_CONTENT,44));
    }

    private void showTab(int index) {
        preview.discardDraft();
        state.tab = index;
        nav.removeAllViews();
        int margin = narrow ? 15 : 20;
        ui.pad(nav,margin,0,margin,0);
        for (int tab : new int[]{StudioState.THEMES,StudioState.GRADIENT,StudioState.GLASS,StudioState.KEYS}) {
            boolean active = index==tab;
            TextView label = ui.action(TABS[tab],15,active ? ui.sea : ui.muted,() -> showTab(tab));
            label.setSelected(active);
            if (active) {
                label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                label.setBackground(ui.shape(ui.light ? 0xffe6f6f2 : 0xff213a40,18));
            }
            nav.addView(label,ui.flex(40));
        }
        TextView star = ui.action(narrow ? "" : "收藏",13,ui.sea,() -> library().nameTheme());
        star.setContentDescription("收藏当前主题");
        ui.glyph(star,Kind.ADD,19,false);
        LinearLayout.LayoutParams saveButton = ui.size(narrow ? 40 : 62,46);
        saveButton.leftMargin = ui.dp(8);
        nav.addView(star,saveButton);
        updateControls();
        if (!shortWindow) scroll.scrollTo(0,0);
    }

    private void updateControls() {
        controls.removeAllViews();
        gravityHint = null;
        int margin = narrow ? 15 : 21;
        ui.pad(controls,margin,0,margin,8);
        ui.divider(controls);
        switch (state.tab) {
            case StudioState.THEMES -> themes();
            case StudioState.GRADIENT -> gradients();
            case StudioState.GLASS -> glass();
            case StudioState.KEYS -> keys();
        }
        showPreview(true);
    }

    private void showPreview(boolean recolor) {
        GlassStyle s = state.current();
        if (recolor) stage.setBackground(MistArtwork.sky(s,state.light));
        preview.setBackdrop(state.previewBackdrop());
        preview.setPressEnabled(state.theme.press);
        preview.update(s.atHour(previewHour),state.light);
        if (gravityHint != null) {
            String hint = s.optics.placed() && s.shine>0 ? "围绕定格位置流动，放稳即停"
                    : s.gradient==0 ? "选一款渐变，或横拖预览并定格侧光"
                    : s.strength==0 ? "调高渐变强度后生效" : "倾斜手机随重力流动，横拖预览可定格";
            gravityHint.setText(hint);
        }
    }

    @Override public Object onRetainNonConfigurationInstance() { return history; }

    private void updateHistory() {
        undo.setEnabled(history.canUndo());
        redo.setEnabled(history.canRedo());
        undo.setAlpha(undo.isEnabled() ? 1f : .30f);
        redo.setAlpha(redo.isEnabled() ? 1f : .30f);
    }

    private void recall(boolean back) {
        int y = scroll.getScrollY();
        state.apply(back ? history.undo() : history.redo());
        writeTheme();
        refreshPage();
        scroll.post(() -> scroll.scrollTo(0,y));
    }

    private void save() {
        history.record(state.theme);
        updateHistory();
        writeTheme();
    }

    // Persistence may be debounced during a drag. Only the final value is an edit.
    private void writeTheme() {
        preview.removeCallbacks(persist);
        if (!persisted.equals(state.theme)) {
            preview.discardDraft();
            StyleProvider.save(this,state.theme);
            persisted = state.theme;
        }
    }

    private void setTheme(ThemeSettings next) {
        state.apply(next);
        save();
        refreshPage();
    }

    private StudioLibrary library() {
        save();
        return new StudioLibrary(this,ui,state.theme,state.light,this::setTheme,exchange::share);
    }

    private void slider(Dial kind,String label,int low,int high,int value,String unit) {
        ui.slider(controls,label,low,high,value,unit,
                kind != Dial.STRENGTH || state.current().gradient!=0,v -> {
                    preview.discardDraft();
                    state.adjust(kind,v);
                    showPreview(kind==Dial.STRENGTH);
                    preview.removeCallbacks(persist);
                    preview.postDelayed(persist,180);
                },this::save);
    }

    private void selectGradient(int id,int first,int second) {
        state.gradient(id,first,second);
        save();
        updateProfiles();
        updateControls();
    }

    private void themes() {
        LinearLayout top = ui.row();
        top.addView(ui.bold("精选主题",16,ui.ink),ui.flex(WRAP_CONTENT));
        TextView saved = ui.action("我的收藏",13,ui.sea,() -> library().showFavorites());
        ui.glyph(saved,Kind.RIGHT,15,true);
        top.addView(saved,ui.size(WRAP_CONTENT,44));
        controls.addView(top,ui.full(48));
        int columns = ui.largeType ? 2 : 3;
        LinearLayout row = null;
        for (int i=0;i<CuratedThemes.ALL.size();i++) {
            CuratedThemes.Theme item = CuratedThemes.ALL.get(i);
            if (i%columns == 0) {
                row = ui.row();
                controls.addView(row,ui.full(WRAP_CONTENT));
            }
            boolean selected = item.settings().equals(state.theme);
            LinearLayout card = ui.column();
            card.setSelected(selected);
            card.setContentDescription(item.name()+"，"+item.caption()+"，应用浅色和深色两套外观");
            ui.wire(card,() -> {
                if (item.settings().equals(state.theme)) return;
                setTheme(item.settings());
                Toast.makeText(this,"已应用"+item.name()+"，可撤销",Toast.LENGTH_SHORT).show();
            });
            card.addView(new ThemeSwatch(this,item.settings(),selected,ui.sea),ui.full(dense ? 61 : 73));
            TextView name = ui.bold(item.name(),14,selected ? ui.sea : ui.ink);
            name.setGravity(Gravity.CENTER);
            if (selected) name.setText("✓ "+item.name());
            card.addView(name,ui.full(ui.largeType ? 39 : 32));
            LinearLayout.LayoutParams slot = ui.flex(WRAP_CONTENT);
            slot.bottomMargin = ui.dp(6);
            if (i%columns!=0) slot.leftMargin = ui.dp(12);
            row.addView(card,slot);
        }
        ui.divider(controls);
        LinearLayout actions = ui.largeType ? ui.column() : ui.row();
        actions.addView(ui.action("导入主题",14,ui.sea,exchange::open),
                ui.largeType ? ui.full(48) : ui.flex(48));
        actions.addView(ui.action("分享当前主题",14,ui.sea,this::shareCurrent),
                ui.largeType ? ui.full(48) : ui.flex(48));
        controls.addView(actions,ui.full(WRAP_CONTENT));
    }

    private void shareCurrent() {
        save();
        exchange.share(CuratedThemes.title(state.theme),state.theme);
    }

    private boolean advanced(boolean glass) {
        boolean open = glass ? fineGlass : fineColor;
        TextView toggle = ui.action(glass ? "玻璃细调" : "更多光影设置",15,ui.ink,() -> {
            int y = scroll.getScrollY();
            if (glass) fineGlass = !fineGlass;
            else fineColor = !fineColor;
            updateControls();
            scroll.post(() -> {
                if (open) scroll.scrollTo(0,y);
                else scroll.smoothScrollTo(0,y+ui.dp(160));
            });
        });
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setContentDescription(toggle.getText()+(open ? "，已展开" : "，已收起"));
        ui.glyph(toggle,open ? Kind.UP : Kind.DOWN,18,true);
        controls.addView(toggle,ui.full(52));
        return open;
    }

    private void gradients() {
        GlassStyle s = state.current();
        LinearLayout swatches = ui.column();
        ui.pad(swatches,0,dense ? 10 : 16,0,dense ? 8 : 12);
        for (int start=0;start<GlassStyle.CUSTOM;start+=4) {
            LinearLayout row = ui.row();
            for (int i=start;i<start+4;i++) {
                int preset = i;
                tile(row,i-start,GradientPalette.NAMES[i],MistArtwork.swatch(i,s,ui.dp(14)),
                        s.gradient==i,() -> selectGradient(preset,s.hue1,s.hue2));
            }
            if (start>0) ui.pad(row,0,dense ? 5 : 8,0,0);
            swatches.addView(row,ui.full(WRAP_CONTENT));
        }
        controls.addView(swatches,ui.full(WRAP_CONTENT));
        ui.divider(controls);
        LinearLayout custom = ui.row();
        custom.setSelected(s.gradient==GlassStyle.CUSTOM);
        ui.wire(custom,this::customGradient);
        View wheel = new View(this);
        GradientDrawable spectrum = new GradientDrawable();
        spectrum.setShape(GradientDrawable.OVAL);
        spectrum.setGradientType(GradientDrawable.SWEEP_GRADIENT);
        spectrum.setColors(new int[]{0xffffc584,0xffcde9a7,0xff79dece,0xff82b9fd,0xffb897ee,0xfff096bb,0xffffc584});
        wheel.setBackground(spectrum);
        wheel.setForeground(new android.graphics.drawable.InsetDrawable(ui.shape(ui.paper,6),ui.dp(6)));
        custom.addView(wheel,ui.size(21,21));
        TextView title = ui.text("自定义渐变",15,custom.isSelected() ? ui.sea : ui.ink);
        ui.pad(title,10,0,0,0);
        custom.addView(title,ui.flex(WRAP_CONTENT));
        int[] mixed = s.customStops();
        View mix = new View(this);
        GradientDrawable ends = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{mixed[1],mixed[2],mixed[3]});
        ends.setCornerRadius(ui.dp(12));
        mix.setBackground(ends);
        custom.addView(mix,ui.size(50,21));
        ImageView next = new ImageView(this);
        next.setImageDrawable(ui.icon(custom.isSelected() ? Kind.CHECK : Kind.RIGHT,
                custom.isSelected() ? ui.sea : ui.muted,17));
        next.setScaleType(ImageView.ScaleType.CENTER);
        custom.addView(next,ui.size(26,26));
        controls.addView(custom,ui.full(dense ? 49 : 54));
        ui.divider(controls);
        if (s.gradient != 0) {
            ui.choices(controls,"渐变形态",SHAPES,s.optics.shape(),shape -> {
                GlassStyle current = state.current();
                state.update(current.withOptics(current.optics.withShape(shape)));
                save();
                updateControls();
            });
            ui.divider(controls);
        }
        slider(Dial.STRENGTH,"渐变强度",0,100,s.strength,"%");
        ui.divider(controls);
        gravityHint = ui.toggle(controls,"重力流动","",s.gravity,on -> {
            state.update(state.current().withGravity(on));
            showPreview(false);
            save();
        });
        ui.divider(controls);
        if (!advanced(false)) return;
        new StudioDaylight(controls,ui,previewHour,s.optics.cycle(),value -> {
            preview.discardDraft();
            GlassStyle now = state.current();
            state.update(now.withOptics(now.optics.withCycle(value)));
            showPreview(false);
        },this::save);
    }

    private void tile(LinearLayout row,int column,String label,Drawable art,boolean active,Runnable select) {
        LinearLayout item = ui.column();
        ui.wire(item,select);
        item.setContentDescription(label);
        item.setSelected(active);
        FrameLayout frame = new FrameLayout(this);
        View image = new View(this);
        image.setBackground(art);
        GradientDrawable rim = ui.shape(Color.TRANSPARENT,14);
        rim.setStroke(ui.dp(.65f),0x18233849);
        image.setForeground(rim);
        ui.pad(frame,4,4,4,4);
        frame.addView(image,new FrameLayout.LayoutParams(MATCH_PARENT,MATCH_PARENT));
        if (active) {
            GradientDrawable outline = ui.shape(Color.TRANSPARENT,18);
            outline.setStroke(ui.dp(1.8f),ui.sea);
            frame.setBackground(outline);
            ImageView check = new ImageView(this);
            check.setImageDrawable(ui.icon(Kind.CHECK,ui.sea,13));
            check.setScaleType(ImageView.ScaleType.CENTER);
            check.setBackground(ui.shape(ui.raised,11));
            check.setElevation(ui.dp(1));
            FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(ui.dp(18),ui.dp(18),
                    Gravity.END|Gravity.BOTTOM);
            pos.rightMargin = pos.bottomMargin = ui.dp(5);
            frame.addView(check,pos);
        }
        item.addView(frame,ui.full(dense ? 55 : 65));
        TextView name = active ? ui.bold(label,13,ui.sea) : ui.text(label,13,ui.muted);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(1);
        if (ui.largeType) {
            name.setAutoSizeTextTypeUniformWithConfiguration(14,23,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
        }
        item.addView(name,ui.full(ui.largeType ? 34 : 24));
        LinearLayout.LayoutParams cell = ui.flex(WRAP_CONTENT);
        if (column>0) cell.leftMargin = ui.dp(narrow ? 2 : 6);
        row.addView(item,cell);
    }

    private void glass() {
        GlassStyle s = state.current();
        ui.choices(controls,"玻璃材质",FINISH_NAMES,s.optics.finish(),id -> {
            state.update(state.current().finish(FINISHES[id]));
            save();
            updateControls();
        });
        ui.divider(controls);
        slider(Dial.TRANSPARENCY,"透光度",0,80,s.transparency,"%");
        ui.divider(controls);
        if (!advanced(true)) return;
        slider(Dial.BLUR,"模糊半径",0,34,s.blur," dp");
        ui.divider(controls);
        slider(Dial.SHINE,"边缘高光",0,100,s.shine,"%");
        ui.divider(controls);
        LinearLayout label = ui.row();
        label.addView(ui.text("预览背景",15,ui.ink),ui.flex(WRAP_CONTENT));
        label.addView(ui.text("只影响上方预览",12,ui.muted));
        label.setMinimumHeight(ui.dp(ui.largeType ? 52 : 38));
        controls.addView(label,ui.full(WRAP_CONTENT));
        LinearLayout options = ui.row();
        for (int i=0;i<BACKGROUNDS.length;i++) {
            int index = i;
            Drawable background = switch (i) {
                case 1 -> ui.shape(Color.WHITE,14);
                case 2 -> ui.shape(Color.BLACK,14);
                case 3 -> wallpaper();
                default -> MistArtwork.swatch(s.gradient,s,ui.dp(14));
            };
            tile(options,i,BACKGROUNDS[i],background,state.backdrop==i,() -> {
                state.backdrop = index;
                updateControls();
            });
        }
        controls.addView(options,ui.full(WRAP_CONTENT));
        TextView reset = ui.action("还原玻璃参数",13,ui.muted,() -> {
            state.resetGlass();
            save();
            updateControls();
        });
        ui.glyph(reset,Kind.RESET,16,false);
        LinearLayout.LayoutParams p = ui.size(WRAP_CONTENT,50);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        p.topMargin = ui.dp(13);
        controls.addView(reset,p);
    }

    private Drawable wallpaper() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff385d86,0xffa275b9,0xffe9a57e,0xff1d6e82});
        g.setCornerRadius(ui.dp(14));
        return g;
    }

    private void keys() {
        GlassStyle s = state.current();
        slider(Dial.RADIUS,"键帽圆角",3,14,s.roundness," dp");
        ui.divider(controls);
        ui.toggle(controls,"液态玻璃按压反馈","浅色和深色共用，轻点上方字母试试",state.theme.press,on -> {
            state.apply(state.theme.withPress(on));
            showPreview(false);
            save();
        });
        ui.divider(controls);
        LinearLayout title = ui.row();
        title.addView(ui.text("首选词颜色",15,ui.ink),ui.flex(WRAP_CONTENT));
        TextView chosen = ui.text("主题色",13,ui.muted);
        title.addView(chosen);
        controls.addView(title,ui.full(53));
        LinearLayout palette = ui.row();
        for (int i=0;i<COLORS.length;i++) {
            int color = COLORS[i];
            boolean selected = s.accent==color;
            if (selected) chosen.setText(NAMES[i]);
            FrameLayout target = new FrameLayout(this);
            target.setSelected(selected);
            target.setContentDescription(NAMES[i]);
            ui.wire(target,() -> {
                state.accent(color);
                save();
                updateControls();
            });
            int size = narrow ? 29 : 33;
            ImageView dot = new ImageView(this);
            dot.setScaleType(ImageView.ScaleType.CENTER);
            dot.setBackground(ui.shape(color,20));
            if (selected) {
                dot.setImageDrawable(ui.icon(Kind.CHECK,Color.WHITE,19));
                View mark = new View(this);
                GradientDrawable edge = ui.shape(Color.TRANSPARENT,24);
                edge.setStroke(ui.dp(1.8f),ui.ink);
                mark.setBackground(edge);
                target.addView(mark,new FrameLayout.LayoutParams(ui.dp(size+9),ui.dp(size+9),Gravity.CENTER));
            }
            target.addView(dot,new FrameLayout.LayoutParams(ui.dp(size),ui.dp(size),Gravity.CENTER));
            palette.addView(target,ui.flex(48));
        }
        controls.addView(palette,ui.full(48));
    }

    private void customGradient() {
        StudioUi.Picker picker = ui.new Picker("自定义渐变");
        StudioState draft = new StudioState(state.theme,state.light);
        GlassStyle s = state.current();
        View art = new View(this);
        picker.body.addView(art,ui.full(94));
        Runnable update = () -> art.setBackground(MistArtwork.swatch(GlassStyle.CUSTOM,
                draft.current(),ui.dp(16)));
        update.run();
        ui.slider(picker.body,"起始色",0,359,s.hue1,"°",true,x -> {
            draft.gradient(GlassStyle.CUSTOM,x,draft.current().hue2);
            update.run();
        },() -> {});
        ui.slider(picker.body,"结束色",0,359,s.hue2,"°",true,x -> {
            draft.gradient(GlassStyle.CUSTOM,draft.current().hue1,x);
            update.run();
        },() -> {});
        picker.primary("使用渐变",() -> {
            picker.dismiss();
            selectGradient(GlassStyle.CUSTOM,draft.current().hue1,draft.current().hue2);
        });
        picker.show();
    }

    private void modes() {
        StudioUi.Picker picker = ui.new Picker("键盘配色");
        for (int i=0;i<MODES.length;i++) {
            int option = i;
            boolean active = state.theme.mode==i;
            LinearLayout line = ui.row();
            line.setSelected(active);
            String hint = i==0 ? "根据输入框切换浅色和深色" : "始终使用"+MODES[i].substring(2)+"键盘";
            line.addView(ui.caption(MODES[i],hint),ui.flex(WRAP_CONTENT));
            if (active) {
                ImageView mark = new ImageView(this);
                mark.setImageDrawable(ui.icon(Kind.CHECK,ui.sea,21));
                line.addView(mark,ui.size(22,22));
            }
            ui.wire(line,() -> {
                picker.dismiss();
                setTheme(state.theme.withMode(option));
            });
            if (i>0) ui.divider(picker.body);
            line.setMinimumHeight(ui.dp(66));
            ui.pad(line,0,9,0,9);
            picker.body.addView(line,ui.full(WRAP_CONTENT));
        }
        picker.show();
    }

    private void more() {
        StudioUi.Picker picker = ui.new Picker("更多设置");
        String destination = state.light ? "深色" : "浅色";
        String source = state.light ? "浅色" : "深色";
        for (boolean importing : new boolean[]{true,false}) {
            TextView action = ui.action(importing ? "导入主题" : "分享当前主题",15,ui.ink,() -> {
                picker.dismiss();
                if (importing) exchange.open(); else shareCurrent();
            });
            action.setGravity(Gravity.CENTER_VERTICAL);
            ui.glyph(action,Kind.RIGHT,18,true);
            picker.body.addView(action,ui.full(54));
            ui.divider(picker.body);
        }
        TextView copy = ui.action("将"+source+"外观复制到"+destination,15,ui.ink,() -> {
            picker.dismiss();
            StudioUi.Picker confirm = ui.new Picker("覆盖"+destination+"外观？");
            confirm.note("用"+source+"的配色、光影、玻璃和按键设置替换"+destination+"外观。复制后可以撤销。");
            confirm.primary("确认复制",() -> {
                confirm.dismiss();
                state.copyToOther();
                save();
                updateProfiles();
                if (state.tab==StudioState.THEMES) updateControls();
                Toast.makeText(this,"已复制到"+destination,Toast.LENGTH_SHORT).show();
            });
            confirm.show();
        });
        copy.setGravity(Gravity.CENTER_VERTICAL);
        ui.glyph(copy,Kind.RIGHT,18,true);
        picker.body.addView(copy,ui.full(56));
        ui.divider(picker.body);
        TextView runtime = ui.action("运行状态",15,ui.ink,() -> {
            picker.dismiss();
            showStatus();
        });
        runtime.setGravity(Gravity.CENTER_VERTICAL);
        ui.glyph(runtime,Kind.RIGHT,18,true);
        picker.body.addView(runtime,ui.full(56));
        ui.divider(picker.body);
        TextView reset = ui.action("恢复默认",15,ui.danger,() -> {
            picker.dismiss();
            StudioUi.Picker confirm = ui.new Picker("恢复默认外观？");
            confirm.note("将还原两套外观、跟随应用和按压反馈。已收藏的主题会保留。");
            confirm.primary("恢复默认",() -> {
                confirm.dismiss();
                state.tab = StudioState.GRADIENT;
                state.backdrop = 0;
                state.light = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        != Configuration.UI_MODE_NIGHT_YES;
                setTheme(ThemeSettings.DEFAULT);
                Toast.makeText(this,"已恢复默认外观",Toast.LENGTH_SHORT).show();
            });
            confirm.show();
        });
        reset.setGravity(Gravity.CENTER_VERTICAL);
        ui.glyph(reset,Kind.RESET,18,true);
        picker.body.addView(reset,ui.full(56));
        String version = "";
        try { version = getPackageManager().getPackageInfo(getPackageName(),0).versionName; }
        catch (Exception ignored) {}
        picker.note("雾光  "+version+"   ·   外观自动保存到本机");
        picker.show();
    }

    private void showStatus() {
        StudioUi.Picker picker = ui.new Picker("运行状态");
        TextView runtime = ui.text("",14,ui.ink);
        TextView status = ui.text("",13,ui.muted);
        runtime.setLineSpacing(ui.dp(7),1f);
        status.setLineSpacing(ui.dp(4),1f);
        ui.pad(runtime,0,12,0,18);
        ui.pad(status,0,15,0,10);
        picker.body.addView(runtime,ui.full(WRAP_CONTENT));
        ui.divider(picker.body);
        picker.body.addView(status,ui.full(WRAP_CONTENT));
        Runnable refresh = () -> {
            runtime.setText(runtimeText());
            status.setText(!granted ? "已保存到本机，请确认已安装微信输入法后重新打开此页"
                    : StyleProvider.linked(this) ? "已连接微信输入法，重新调出键盘即可查看效果"
                    : "微信输入法尚未读取过设置。请先重载输入法，再回到此页，然后调出键盘。");
        };
        SharedPreferences reports = StyleProvider.reports(this);
        SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs,key) -> {
            runtime.removeCallbacks(refresh);
            runtime.post(refresh);
        };
        picker.setOnDismissListener(d -> {
            reports.unregisterOnSharedPreferenceChangeListener(listener);
            runtime.removeCallbacks(refresh);
        });
        reports.registerOnSharedPreferenceChangeListener(listener);
        refresh.run();
        picker.show();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("fineGlass",fineGlass);
        out.putBoolean("fineColor",fineColor);
        exchange.saveState(out);
        out.putBoolean("light",state.light);
        out.putInt("tab",state.tab);
        out.putInt("backdrop",state.backdrop);
        out.putBoolean("expanded",preview.isExpanded());
        super.onSaveInstanceState(out);
    }

    @Override protected void onActivityResult(int request,int result,android.content.Intent data) {
        super.onActivityResult(request,result,data);
        exchange.result(request,result,data);
    }

    @Override protected void onResume() {
        super.onResume();
        granted = StyleProvider.grant(this);
        int hour = DayCycle.localHour();
        if (previewHour != hour) {
            previewHour = hour;
            updateControls();
        }
    }

    @Override protected void onPause() {
        compare(false);
        preview.discardDraft();
        save();
        super.onPause();
    }

    /** What the keyboard last drew, so a fallback is never silent. */
    private String runtimeText() {
        StringBuilder out = new StringBuilder();
        GlassStatus s = StyleProvider.status(this);
        long time = StyleProvider.statusTime(this);
        long now = System.currentTimeMillis();
        // A report from before this install describes the code it replaced.
        // An install time ahead of the clock says nothing about either.
        if (s != null && time < installed && installed <= now) s = null;
        if (s == null) {
            // The initial permission grant needs renewal after the IME restarts.
            out.append(granted ? "安装或更新后还没有收到微信输入法的上报。请先重载输入法，回到此页，再调出一次键盘。"
                    : "还没有收到微信输入法的上报。");
        } else if (s.backdrop == GlassStatus.SKIPPED) {
            out.append("键盘：").append(s.width).append(" × ").append(s.sheet)
                    .append("，未套用玻璃。悬浮、全屏或过矮的键盘保持原样");
        } else if (s.backdrop == GlassStatus.FAILED) {
            out.append("键盘：").append(s.width).append(" × ").append(s.sheet)
                    .append("，玻璃效果未能启用，键盘保持原样");
        } else {
            out.append("键盘：").append(s.width).append(" × ").append(s.sheet)
                    .append(s.fits() ? "，键位比例匹配" : "，键位比例不匹配，键帽沿用原轮廓");
            out.append("\n背景：").append(s.backdrop == GlassStatus.BLURRED ? "系统模糊"
                    : s.backdrop == GlassStatus.CLEAR ? "未叠加系统模糊" : "不透明底板，系统模糊未开启或不可用");
        }
        if (s != null && s.module != ModuleIdentity.VERSION_CODE)
            out.append("\n模块：输入法里运行的不是当前版本，请重载输入法");
        try {
            PackageInfo host = getPackageManager().getPackageInfo(StyleProvider.TARGET,0);
            out.append("\n气泡：").append(host.getLongVersionCode() == KeyBubbles.HOST_VERSION
                    ? "已适配微信输入法 " : "未适配微信输入法 ").append(host.versionName);
            if (host.getLongVersionCode() != KeyBubbles.HOST_VERSION) out.append("，保留原气泡");
        } catch (Exception e) {
            out.append("\n气泡：未找到微信输入法");
        }
        if (s != null && time > 0) out.append("\n上报：").append(now - time < DateUtils.MINUTE_IN_MILLIS ? "刚刚"
                : DateUtils.getRelativeTimeSpanString(time,now,DateUtils.MINUTE_IN_MILLIS));
        return out.toString();
    }
}
