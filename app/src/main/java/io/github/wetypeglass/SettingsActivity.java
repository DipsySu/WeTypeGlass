package io.github.wetypeglass;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.wetypeglass.StudioIcon.Kind;
import static io.github.wetypeglass.StudioState.Dial;
import static io.github.wetypeglass.StudioState.MODES;

/** 雾光主题工作室主界面：固定顶栏、实时预览、条件连通提示与按 Tab 就地更新架构。 */
public final class SettingsActivity extends Activity implements StudioHost {
    private static final String[] TABS = {"渐变", "玻璃", "按键", "主题"};
    private static final int[] TAB_ORDER = {
            StudioState.THEMES, StudioState.GRADIENT, StudioState.GLASS, StudioState.KEYS
    };

    private StudioState state;
    private StudioSave<ThemeSettings> themeSaves;
    private boolean backspaceIcon;
    private StudioSave<Boolean> backspaceSaves;
    private boolean keyCat;
    private StudioSave<Boolean> catSaves;
    private StudioHistory history;
    private StudioExchange exchange;
    private StudioImage image;
    private StudioGradient gradient;
    private boolean editingHues;
    private record Session(StudioSession settings, ImageDraft draft, StudioGradient.Draft gradient) {}
    private final StudioUi.Pickers pickers = new StudioUi.Pickers();
    private StudioUi ui;
    private SharedPreferences uiPrefs;

    private boolean fineGlass;
    private boolean fineColor;
    private boolean dense;
    private boolean narrow;
    private boolean shortWindow;
    private boolean granted;
    private boolean dragHintDismissed;
    private long installed;
    private int previewHour;

    private LinearLayout stage;
    private LinearLayout header;
    private TextView statusBanner;
    private KeyboardPreview preview;
    private TextView dragHint;
    private LinearLayout profiles;
    private LinearLayout editBar;
    private LinearLayout tools;
    private LinearLayout desk;
    private LinearLayout nav;
    private FrameLayout tabHost;
    private ScrollView scroll;

    private TextView backdropBtn;
    private TextView undoBtn;
    private TextView redoBtn;
    private TextView compareBtn;

    private ThemesTab themesTab;
    private GradientTab gradientTab;
    private GlassTab glassTab;
    private KeysTab keysTab;

    private final Runnable endComparison = () -> compare(false);
    private final Runnable persist = this::writeTheme;
    private final SharedPreferences.OnSharedPreferenceChangeListener reportListener =
            (prefs, key) -> runOnUiThread(this::updateStatusBanner);

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        Configuration config = getResources().getConfiguration();
        boolean daylight = (config.uiMode & Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES;
        previewHour = DayCycle.localHour();
        Object previous = getLastNonConfigurationInstance();
        Session session = previous instanceof Session prior ? prior : null;
        StudioSession settings = StudioSession.restore(session == null ? null : session.settings,
                StyleProvider.read(this), StyleProvider.backspaceIcon(this), StyleProvider.keyCat(this));
        themeSaves = settings.themeSaves();
        backspaceIcon = settings.backspaceIcon();
        backspaceSaves = settings.backspaceSaves();
        keyCat = settings.keyCat();
        catSaves = settings.catSaves();
        history = settings.history();
        state = new StudioState(settings.theme(), bundle == null ? daylight : bundle.getBoolean("light", daylight));
        state.tab = StudioState.THEMES;
        uiPrefs = StudioPreferences.open(this, StyleProvider.isModuleActivated(this));
        dragHintDismissed = uiPrefs.getBoolean("dragHintSeen", false);

        if (bundle != null) {
            fineGlass = bundle.getBoolean("fineGlass");
            fineColor = bundle.getBoolean("fineColor");
            state.browse(bundle.getInt("collection", state.collection()));
            state.tab = bundle.getInt("tab", StudioState.THEMES);
            state.backdrop = bundle.getInt("backdrop");
        }
        dense = config.screenHeightDp < 830;
        narrow = config.screenWidthDp < 355 || config.fontScale > 1.12f;
        shortWindow = config.screenHeightDp < 620 || config.screenWidthDp > config.screenHeightDp
                || (config.fontScale > 1.3f && config.screenHeightDp < 710);
        ui = new StudioUi(this, state.light, dense, pickers);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        try {
            installed = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
        } catch (Exception ignored) {
        }

        FrameLayout root = new FrameLayout(this);
        root.setForceDarkAllowed(false);
        LinearLayout page = ui.column();
        int width = config.screenWidthDp > 460 ? ui.dp(460) : MATCH_PARENT;

        stage = ui.column();
        stage.setClipChildren(false);
        stage.setClipToPadding(false);
        page.addView(stage, ui.full(WRAP_CONTENT));

        header = ui.row();
        stage.addView(header, ui.full(dense ? 50 : 58));

        statusBanner = ui.text("", 12, ui.sea);
        statusBanner.setGravity(Gravity.CENTER);
        statusBanner.setSingleLine();
        statusBanner.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statusBanner.setVisibility(View.GONE);
        LinearLayout.LayoutParams bannerLp = ui.full(34);
        bannerLp.bottomMargin = ui.dp(8);
        stage.addView(statusBanner, bannerLp);

        preview = new KeyboardPreview(this);
        if (bundle != null && bundle.getBoolean("previewNine")) preview.setPreviewLayout(CatLayout.T9);
        preview.setBackspaceIcon(backspaceIcon);
        preview.setKeyCat(keyCat);
        preview.setElevation(ui.dp(6));
        preview.setOutlineAmbientShadowColor(0x50553a77);
        preview.setOutlineSpotShadowColor(0x80402a62);
        preview.setCompact(config.screenHeightDp < 695);
        preview.setExpanded(bundle != null ? bundle.getBoolean("expanded")
                : uiPrefs.getBoolean("expanded", false));
        preview.onExpansionChange(() -> uiPrefs.edit().putBoolean("expanded", preview.isExpanded()).apply());
        stage.addView(preview, ui.full(WRAP_CONTENT));

        dragHint = ui.text("左右拖动预览可调节光向并定格", 11, ui.muted);
        dragHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = ui.full(WRAP_CONTENT);
        hintLp.topMargin = ui.dp(6);
        stage.addView(dragHint, hintLp);

        // 预览下方条：平时展示浅/深切换与模式，拖出光影草稿时就地切换为定格确认条。
        FrameLayout strip = new FrameLayout(this);
        LinearLayout normalStrip = ui.column();
        profiles = ui.largeType ? ui.column() : ui.row();
        if (ui.largeType) {
            profiles.setGravity(Gravity.CENTER);
            ui.pad(profiles, 0, 6, 0, 2);
        }
        normalStrip.addView(profiles, ui.full(WRAP_CONTENT));
        editBar = ui.row();
        editBar.setGravity(Gravity.CENTER);
        editBar.setVisibility(View.GONE);
        normalStrip.addView(editBar, ui.full(36));
        strip.addView(normalStrip, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER));

        tools = ui.largeType ? ui.column() : ui.row();
        tools.setVisibility(View.GONE);
        strip.addView(tools, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER));
        LinearLayout.LayoutParams stripLp = ui.full(WRAP_CONTENT);
        stripLp.topMargin = ui.dp(6);
        stripLp.bottomMargin = ui.dp(4);
        stage.addView(strip, stripLp);

        preview.onDraftChange(() -> {
            if (preview.hasDraft() && !dragHintDismissed) {
                dragHintDismissed = true;
                uiPrefs.edit().putBoolean("dragHintSeen", true).apply();
            }
            updateTools();
        });

        exchange = new StudioExchange(this, this::setTheme, () -> ui, bundle);
        image = new StudioImage(this, state, () -> ui, this::setTheme);

        desk = ui.column();
        LinearLayout.LayoutParams panel = ui.full(shortWindow ? WRAP_CONTENT : 0);
        panel.topMargin = -ui.dp(24);
        if (!shortWindow) panel.weight = 1;
        page.addView(desk, panel);

        nav = ui.row();
        desk.addView(nav, ui.full(dense ? 52 : 58));

        tabHost = new FrameLayout(this);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        if (shortWindow) {
            desk.addView(tabHost, ui.full(WRAP_CONTENT));
            scroll.addView(page);
            scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> preview.updateFlow());
            root.addView(scroll, new FrameLayout.LayoutParams(width, MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        } else {
            scroll.addView(tabHost);
            desk.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
            root.addView(page, new FrameLayout.LayoutParams(width, MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        }
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, shortWindow ? i.top : 0, i.right, shortWindow ? i.bottom : 0);
            int pad = ui.dp(narrow ? 12 : 16);
            stage.setPadding(pad, shortWindow ? 0 : i.top, pad, ui.dp(26));
            desk.setPadding(0, 0, 0, shortWindow ? 0 : i.bottom);
            return insets;
        });
        setContentView(root);
        rebuildSurfaceForPalette();
        if (session != null && session.draft != null) image.preview(session.draft);
        else if (session != null && session.gradient != null) customGradient(session.gradient);
    }

    /** 仅在初始化或浅/深色主题色板切换时重建框架与 Tab 实例；日常编辑走就地 bind。 */
    private void rebuildSurfaceForPalette() {
        if (ui.light != state.light) ui = new StudioUi(this, state.light, dense, pickers);
        int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        WindowInsetsController controller = getWindow().getInsetsController();
        if (controller != null) controller.setSystemBarsAppearance(ui.light ? flags : 0, flags);
        findViewById(android.R.id.content).setBackgroundColor(ui.paper);
        desk.setBackground(ui.sheet());
        GradientDrawable edge = ui.shape(Color.TRANSPARENT, 20);
        edge.setStroke(ui.dp(.8f), ui.light ? 0xbbffffff : 0x35ffffff);
        preview.setForeground(edge);
        compare(false);

        buildFixedHeader();
        buildEditBar();
        buildNav();
        rebuildTabViews();

        preview.discardDraft();
        updateStatusBanner();
        updateProfiles();
        updateTools();
        selectTab(state.tab, false);
    }

    /** 固定顶栏：只保留品牌与全局入口，编辑态绝不挤压 Logo 或产生按钮漂移。 */
    private void buildFixedHeader() {
        header.removeAllViews();
        ImageView logo = new ImageView(this);
        logo.setImageResource(getApplicationInfo().icon);
        header.addView(logo, ui.size(32, 32));
        TextView title = ui.bold("雾光", 22, ui.ink);
        title.setLetterSpacing(.04f);
        title.setSingleLine();
        title.setAutoSizeTextTypeUniformWithConfiguration(16, 22, 1, TypedValue.COMPLEX_UNIT_DIP);
        ui.pad(title, 7, 0, 0, 0);
        header.addView(title, ui.flex(WRAP_CONTENT));

        int slot = narrow ? 38 : 42;
        backdropBtn = ui.iconButton(Kind.BACKDROP, "切换预览对比背景", 19, this::cycleBackdrop);
        header.addView(backdropBtn, ui.size(slot, 44));
        updateBackdropButton();

        TextView tryout = ui.action(narrow ? "" : "试打", 13, ui.ink, this::tryKeyboard);
        tryout.setContentDescription("试打");
        tryout.setTooltipText("试打");
        ui.glyph(tryout, Kind.KEYBOARD, 19, false);
        int insetY = ui.dp(6);
        tryout.setBackground(new InsetDrawable(
                ui.shape(ui.light ? 0xafffffff : 0x20ffffff, 18), ui.dp(2), insetY, ui.dp(2), insetY));
        ui.pad(tryout, narrow ? 10 : 12, 0, narrow ? 10 : 12, 0);
        header.addView(tryout, ui.size(WRAP_CONTENT, 44));

        header.addView(ui.iconButton(Kind.BOOK, "主题收藏", 21, () -> library().showFavorites()), ui.size(slot, 44));
        header.addView(ui.iconButton(Kind.DOTS, "更多设置", 23, this::more), ui.size(slot, 44));
    }

    /** 预览下方独立的撤销/重做/对比编辑条。 */
    private void buildEditBar() {
        editBar.removeAllViews();
        undoBtn = ui.action("撤销", 13, ui.ink, () -> recall(true));
        ui.glyph(undoBtn, Kind.UNDO, 15, false);
        ui.pad(undoBtn, 10, 0, 10, 0);

        redoBtn = ui.action("重做", 13, ui.ink, () -> recall(false));
        ui.glyph(redoBtn, Kind.REDO, 15, false);
        ui.pad(redoBtn, 10, 0, 10, 0);

        compareBtn = ui.action("按住对比", 13, ui.sea, () -> {
            compare(true);
            preview.postDelayed(endComparison, 1400);
        });
        compareBtn.setContentDescription("按住查看调整前效果，点按闪看");
        ui.pad(compareBtn, 12, 0, 12, 0);
        compareBtn.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> compare(true);
                case MotionEvent.ACTION_UP -> {
                    long held = e.getEventTime() - e.getDownTime();
                    if (held < ViewConfiguration.getLongPressTimeout()
                            && e.getX() >= 0 && e.getX() < v.getWidth()
                            && e.getY() >= 0 && e.getY() < v.getHeight()) {
                        v.performClick();
                    } else {
                        compare(false);
                    }
                }
                case MotionEvent.ACTION_CANCEL -> compare(false);
            }
            return true;
        });

        editBar.addView(undoBtn, ui.size(WRAP_CONTENT, 34));
        editBar.addView(redoBtn, ui.size(WRAP_CONTENT, 34));
        editBar.addView(compareBtn, ui.size(WRAP_CONTENT, 34));
    }

    private void buildNav() {
        nav.removeAllViews();
        int margin = narrow ? 15 : 20;
        ui.pad(nav, margin, 0, margin, 0);
        for (int tab : TAB_ORDER) {
            TextView label = ui.action(TABS[tab], 15, ui.muted, () -> selectTab(tab, true));
            label.setTag(tab);
            nav.addView(label, ui.flex(40));
        }
    }

    private void rebuildTabViews() {
        tabHost.removeAllViews();
        themesTab = new ThemesTab(this);
        gradientTab = new GradientTab(this);
        glassTab = new GlassTab(this);
        keysTab = new KeysTab(this);
        tabHost.addView(themesTab.view(), new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        tabHost.addView(gradientTab.view(), new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        tabHost.addView(glassTab.view(), new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        tabHost.addView(keysTab.view(), new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
    }

    private void selectTab(int index, boolean resetScroll) {
        preview.discardDraft();
        state.tab = index;
        for (int i = 0; i < nav.getChildCount(); i++) {
            TextView label = (TextView) nav.getChildAt(i);
            int tab = (int) label.getTag();
            boolean active = tab == index;
            label.setSelected(active);
            label.setTextColor(active ? ui.sea : ui.muted);
            label.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.create(Typeface.DEFAULT, 500, false));
            label.setBackground(active ? ui.shape(ui.light ? 0xffe6f6f2 : 0xff213a40, 18) : null);
        }
        themesTab.view().setVisibility(index == StudioState.THEMES ? View.VISIBLE : View.GONE);
        gradientTab.view().setVisibility(index == StudioState.GRADIENT ? View.VISIBLE : View.GONE);
        glassTab.view().setVisibility(index == StudioState.GLASS ? View.VISIBLE : View.GONE);
        keysTab.view().setVisibility(index == StudioState.KEYS ? View.VISIBLE : View.GONE);
        bindActiveTab();
        showPreview(true);
        updateDragHint();
        if (resetScroll && !shortWindow) scroll.scrollTo(0, 0);
    }

    private void bindActiveTab() {
        switch (state.tab) {
            case StudioState.THEMES -> themesTab.bind(state, ui);
            case StudioState.GRADIENT -> gradientTab.bind(state, ui);
            case StudioState.GLASS -> glassTab.bind(state, ui);
            case StudioState.KEYS -> keysTab.bind(state, ui, backspaceIcon, keyCat, preview.previewLayout());
        }
    }

    private void updateStatusBanner() {
        String msg = RuntimeStatusDialog.bannerMessage(this, granted, installed);
        if (msg == null) {
            statusBanner.setVisibility(View.GONE);
            return;
        }
        statusBanner.setText(msg);
        statusBanner.setTextColor(ui.sea);
        statusBanner.setBackground(ui.shape(ui.light ? 0xd8e6f6f2 : 0xd81f3640, 14));
        ui.pad(statusBanner, 12, 0, 12, 0);
        ui.wire(statusBanner, () -> RuntimeStatusDialog.show(this, ui, granted, installed));
        statusBanner.setVisibility(View.VISIBLE);
    }

    private void updateDragHint() {
        boolean show = !dragHintDismissed && state.tab == StudioState.GRADIENT && !preview.hasDraft();
        dragHint.setVisibility(show ? View.VISIBLE : View.GONE);
        dragHint.setTextColor(ui.muted);
    }

    private void cycleBackdrop() {
        onBackdropChanged((state.backdrop + 1) % GlassTab.BACKGROUNDS.length);
        Toast.makeText(this, "预览背景：" + GlassTab.BACKGROUNDS[state.backdrop], Toast.LENGTH_SHORT).show();
    }

    private void updateBackdropButton() {
        if (backdropBtn == null) return;
        boolean custom = state.backdrop != 0;
        backdropBtn.setBackground(ui.icon(Kind.BACKDROP, custom ? ui.sea : ui.ink, 19));
        backdropBtn.setContentDescription("切换预览对比背景，当前为" + GlassTab.BACKGROUNDS[state.backdrop]);
    }

    private void compare(boolean held) {
        preview.removeCallbacks(endComparison);
        preview.compare(held ? history.original().forLight(state.light).atHour(previewHour) : null);
        if (compareBtn != null) {
            compareBtn.setPressed(held);
            compareBtn.setText(held ? "查看原样中" : "按住对比");
        }
    }

    private void updateTools() {
        compare(false);
        boolean draft = preview.hasDraft();
        ((View) profiles.getParent()).setVisibility(draft ? View.INVISIBLE : View.VISIBLE);
        tools.setVisibility(draft ? View.VISIBLE : View.GONE);
        tools.removeAllViews();
        updateHistory();
        updateDragHint();
        if (state.tab == StudioState.GRADIENT) gradientTab.bind(state, ui);
        if (!draft) return;
        TextView hint = ui.text("光影预览", 13, ui.muted);
        hint.setGravity(Gravity.CENTER);
        TextView cancel = ui.action("取消", 14, ui.ink, preview::discardDraft);
        TextView freeze = ui.action("定格光影", 14, ui.sea, () -> onPlaceLight(false));
        freeze.setBackground(ui.shape(ui.light ? 0xffe0f4ef : 0xff223d42, 19));
        if (ui.largeType) {
            tools.addView(hint, ui.full(44));
            LinearLayout actions = ui.row();
            actions.addView(cancel, ui.flex(48));
            actions.addView(freeze, ui.flex(48));
            tools.addView(actions, ui.full(48));
        } else {
            tools.addView(cancel, ui.size(60, 44));
            tools.addView(hint, ui.flex(44));
            ui.pad(freeze, 14, 0, 14, 0);
            freeze.setMinimumWidth(ui.dp(86));
            tools.addView(freeze, ui.size(WRAP_CONTENT, 44));
        }
        tools.animate().cancel();
        tools.setAlpha(0);
        tools.animate().alpha(1).setDuration(150).start();
    }

    private void updateProfiles() {
        profiles.removeAllViews();
        LinearLayout chooser = ui.row();
        chooser.setBackground(ui.shape(ui.light ? 0x1231496e : 0x36000000, 24));
        ui.pad(chooser, 4, 4, 4, 4);
        for (int n = 0; n < 2; n++) {
            boolean light = n == 0;
            boolean active = state.light == light;
            String label = light ? "浅色" : "深色";
            String name = GradientPalette.label(state.theme.forLight(light));
            LinearLayout button = ui.row();
            ui.pad(button, narrow ? 7 : 10, 0, narrow ? 7 : 10, 0);
            button.setGravity(Gravity.CENTER);
            button.setContentDescription(label + "用 " + name);
            button.setSelected(active);
            if (active) {
                button.setBackground(ui.shape(ui.raised, 19));
                button.setElevation(ui.dp(1.5f));
            }
            TextView mode = ui.bold(label, 13, active ? ui.ink : ui.muted);
            if (!narrow) ui.glyph(mode, light ? Kind.SUN : Kind.MOON, 16, false);
            button.addView(mode);
            TextView preset = ui.text(name, 12, active ? ui.sea : ui.muted);
            ui.pad(preset, 5, 0, 0, 0);
            button.addView(preset);
            ui.wire(button, () -> {
                if (state.light == light) return;
                state.select(light);
                rebuildSurfaceForPalette();
            });
            if (!active && state.theme.mode != GlassStyle.AUTO) {
                button.setEnabled(false);
                button.setAlpha(.5f);
            }
            chooser.addView(button, ui.largeType ? ui.flex(42) : ui.size(WRAP_CONTENT, 34));
        }
        profiles.addView(chooser, ui.largeType ? ui.full(50) : ui.size(WRAP_CONTENT, 42));
        if (!ui.largeType) profiles.addView(new View(this), ui.flex(1));
        TextView mode = ui.action(MODES[state.theme.mode], 13, ui.ink, this::modes);
        ui.glyph(mode, Kind.DOWN, 16, true);
        profiles.addView(mode, ui.size(WRAP_CONTENT, 44));
    }

    private void updateHistory() {
        boolean editing = history.canUndo() || history.canRedo();
        boolean changed = !preview.hasDraft() && state.canCompare(history.original());
        editBar.setVisibility(editing || changed ? View.VISIBLE : View.GONE);
        undoBtn.setVisibility(editing ? View.VISIBLE : View.GONE);
        redoBtn.setVisibility(editing ? View.VISIBLE : View.GONE);
        compareBtn.setVisibility(changed ? View.VISIBLE : View.GONE);
        undoBtn.setEnabled(history.canUndo());
        redoBtn.setEnabled(history.canRedo());
        undoBtn.setAlpha(undoBtn.isEnabled() ? 1f : .32f);
        redoBtn.setAlpha(redoBtn.isEnabled() ? 1f : .32f);
    }

    private void showPreview(boolean recolor) {
        GlassStyle s = state.current();
        if (recolor) stage.setBackground(MistArtwork.sky(s, state.light));
        preview.setBackdrop(state.previewBackdrop());
        preview.setPressEnabled(state.theme.press);
        preview.setBackspaceIcon(backspaceIcon);
        preview.setKeyCat(keyCat);
        preview.update(s.atHour(previewHour), state.light);
    }

    private void recall(boolean back) {
        state.apply(back ? history.undo() : history.redo());
        writeTheme();
        if (ui.light != state.light) {
            rebuildSurfaceForPalette();
        } else {
            updateHistory();
            updateProfiles();
            bindActiveTab();
            showPreview(true);
        }
    }

    private void save() {
        history.record(state.theme);
        updateHistory();
        writeTheme();
    }

    private void writeTheme() {
        preview.removeCallbacks(persist);
        ThemeSettings target = state.theme;
        Consumer<Boolean> completion = themeSaves.begin(target);
        if (completion == null) return;
        preview.discardDraft();
        StyleProvider.save(this, target, completion);
    }

    private void writeBackspaceIcon(boolean target) {
        Consumer<Boolean> completion = backspaceSaves.begin(target);
        if (completion != null) StyleProvider.saveBackspaceIcon(this, target, completion);
    }

    private void writeKeyCat() {
        Consumer<Boolean> completion = catSaves.begin(keyCat);
        if (completion != null) StyleProvider.saveKeyCat(this, keyCat, completion);
    }

    private void setTheme(ThemeSettings next) {
        state.apply(next);
        save();
        if (ui.light != state.light) {
            rebuildSurfaceForPalette();
        } else {
            updateProfiles();
            bindActiveTab();
            showPreview(true);
        }
    }

    private StudioLibrary library() {
        save();
        return new StudioLibrary(this, ui, state.theme, state.light, this::setTheme, exchange::share);
    }

    private void tryKeyboard() {
        save();
        granted = StyleProvider.grant(this);
        updateStatusBanner();
        ThemeSettings original = state.theme;
        StudioTryout.show(this, ui, state, customStyle(), this::writeTheme, this::save, () -> {
            if (isFinishing() || isDestroyed()) return;
            if (original.equals(state.theme)) {
                // A → B → A still changes recency. Leave the tab and scroll position intact.
                if (state.tab == StudioState.GRADIENT) bindActiveTab();
                return;
            }
            state.revealSelection();
            updateProfiles();
            selectTab(StudioState.GRADIENT, true);
        });
    }

    private void modes() {
        StudioUi.Picker picker = ui.new Picker("键盘配色");
        for (int i = 0; i < MODES.length; i++) {
            int option = i;
            boolean active = state.theme.mode == i;
            LinearLayout line = ui.row();
            line.setSelected(active);
            String hint = i == 0 ? "根据输入框切换浅色和深色" : "始终使用" + MODES[i].substring(2) + "键盘";
            line.addView(ui.caption(MODES[i], hint), ui.flex(WRAP_CONTENT));
            if (active) {
                ImageView mark = new ImageView(this);
                mark.setImageDrawable(ui.icon(Kind.CHECK, ui.sea, 21));
                line.addView(mark, ui.size(22, 22));
            }
            ui.wire(line, () -> {
                picker.dismiss();
                setTheme(state.theme.withMode(option));
            });
            if (i > 0) ui.divider(picker.body);
            line.setMinimumHeight(ui.dp(66));
            ui.pad(line, 0, 9, 0, 9);
            picker.body.addView(line, ui.full(WRAP_CONTENT));
        }
        picker.show();
    }

    private void more() {
        StudioUi.Picker picker = ui.new Picker("更多设置");
        String destination = state.light ? "深色" : "浅色";
        String source = state.light ? "浅色" : "深色";
        TextView copy = ui.action("将" + source + "外观复制到" + destination, 15, ui.ink, () -> {
            picker.dismiss();
            StudioUi.Picker confirm = ui.new Picker("覆盖" + destination + "外观？");
            confirm.note("用" + source + "的配色、光影、玻璃和按键设置替换" + destination + "外观。复制后可以撤销。");
            confirm.primary("确认复制", () -> {
                confirm.dismiss();
                state.copyToOther();
                save();
                updateProfiles();
                bindActiveTab();
                Toast.makeText(this, "已复制到" + destination, Toast.LENGTH_SHORT).show();
            });
            confirm.show();
        });
        copy.setGravity(Gravity.CENTER_VERTICAL);
        ui.glyph(copy, Kind.RIGHT, 18, true);
        picker.body.addView(copy, ui.full(56));
        ui.divider(picker.body);

        TextView runtime = ui.action("运行状态", 15, ui.ink, () -> {
            picker.dismiss();
            RuntimeStatusDialog.show(this, ui, granted, installed);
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
                state.tab = StudioState.GRADIENT;
                state.backdrop = 0;
                state.light = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        != Configuration.UI_MODE_NIGHT_YES;
                StudioPalette.reset(this);
                history.reset();
                backspaceIcon = false;
                writeBackspaceIcon(false);
                preview.setBackspaceIcon(false);
                preview.setPreviewLayout(CatLayout.QWERTY);
                onKeyCatToggled(false);
                updateBackdropButton();
                setTheme(ThemeSettings.DEFAULT);
                selectTab(StudioState.GRADIENT, true);
                Toast.makeText(this, "已恢复默认外观", Toast.LENGTH_SHORT).show();
            });
            confirm.show();
        });
        reset.setGravity(Gravity.CENTER_VERTICAL);
        ui.glyph(reset, Kind.RESET, 18, true);
        picker.body.addView(reset, ui.full(56));
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        picker.note("雾光  " + version + "   ·   外观自动保存到本机");
        picker.show();
    }

    // --- StudioHost 回调实现 ---

    @Override
    public Context context() {
        return this;
    }

    @Override
    public StudioUi ui() {
        return ui;
    }

    @Override
    public StudioState state() {
        return state;
    }

    @Override
    public boolean narrow() {
        return narrow;
    }

    @Override
    public int previewHour() {
        return previewHour;
    }

    @Override
    public boolean hasLightDraft() {
        return preview.hasDraft();
    }

    @Override
    public boolean fineGlass() {
        return fineGlass;
    }

    @Override
    public void setFineGlass(boolean open) {
        fineGlass = open;
    }

    @Override
    public boolean fineColor() {
        return fineColor;
    }

    @Override
    public void setFineColor(boolean open) {
        fineColor = open;
    }

    @Override
    public boolean backspaceIcon() {
        return backspaceIcon;
    }

    @Override
    public void onApplyCurated(CuratedThemes.Theme item) {
        if (item.settings().matchesLook(state.theme)) return;
        state.applyCurated(item.settings());
        save();
        updateProfiles();
        bindActiveTab();
        showPreview(true);
        Toast.makeText(this, "浅色和深色已切换为「" + item.name() + "」，可撤销", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onImportTheme() {
        exchange.open();
    }

    @Override
    public void onShareCurrent() {
        save();
        exchange.share(CuratedThemes.title(state.theme), state.theme);
    }

    @Override
    public GlassStyle customStyle() {
        return history.customStyle(state.light);
    }

    @Override
    public void onEditGradient() {
        customGradient(null);
    }

    private void customGradient(StudioGradient.Draft saved) {
        StudioGradient editor = new StudioGradient(this, ui, customStyle(), state.theme.press, this::onPickRecent);
        gradient = editor;
        editor.show(saved, () -> {
            if (gradient == editor) gradient = null;
        });
    }

    @Override
    public void onPickImage() {
        image.open();
    }

    @Override
    public void onPickRecent(RecentColors.Pick pick) {
        preview.discardDraft();
        pick.select(state);
        StudioPalette.remember(this, state);
        save();
        updateProfiles();
        bindActiveTab();
        showPreview(true);
    }

    @Override
    public void onGradientSelected(int id, int hue1, int hue2, boolean commit) {
        preview.discardDraft();
        if (commit) {
            onPickRecent(new RecentColors.Pick(id, hue1, hue2));
            return;
        }
        state.gradient(id, hue1, hue2);
        editingHues = true;
        updateProfiles();
        bindActiveTab();
        showPreview(true);
        preview.removeCallbacks(persist);
        preview.postDelayed(persist, 180);
    }

    @Override
    public void onDialChanged(Dial dial, int value, boolean recolor) {
        preview.discardDraft();
        state.adjust(dial, value);
        showPreview(recolor);
        if (state.tab == StudioState.GRADIENT) gradientTab.bind(state, ui);
        preview.removeCallbacks(persist);
        preview.postDelayed(persist, 180);
    }

    @Override
    public void onStyleMutated(boolean recolor, boolean refreshProfiles) {
        if (refreshProfiles) updateProfiles();
        bindActiveTab();
        showPreview(recolor);
    }

    @Override
    public boolean keyCat() { return keyCat; }

    @Override
    public void onPreviewLayoutChanged(CatLayout layout) {
        preview.setPreviewLayout(layout);
        bindActiveTab();
    }

    @Override
    public void onKeyCatToggled(boolean enabled) {
        if (enabled == keyCat) return;
        keyCat = enabled;
        preview.setKeyCat(enabled);
        writeKeyCat();
    }

    @Override
    public void onPressToggled(boolean enabled) {
        state.apply(state.theme.withPress(enabled));
        showPreview(false);
        save();
    }

    @Override
    public void onBackspaceIconToggled(boolean enabled) {
        if (backspaceIcon == enabled) return;
        backspaceIcon = enabled;
        preview.setBackspaceIcon(enabled);
        writeBackspaceIcon(enabled);
    }

    @Override
    public void onBackdropChanged(int backdrop) {
        state.backdrop = backdrop;
        updateBackdropButton();
        if (state.tab == StudioState.GLASS) glassTab.bind(state, ui);
        showPreview(false);
    }

    @Override
    public void onPlaceLight(boolean reset) {
        GlassStyle style = state.current();
        state.update(reset ? style.center() : preview.freeze(style));
        preview.discardDraft();
        save();
        bindActiveTab();
        updateTools();
        showPreview(false);
        String message = reset ? "已复原光影" : style.gravity ? "已定格光影，重力流动已关闭" : "光影已定格";
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onCommit() {
        // 自定义色卡从历史读取配色，松手后先记录最终值再刷新卡片。
        save();
        if (editingHues) {
            editingHues = false;
            StudioPalette.remember(this, state);
            bindActiveTab();
        }
    }

    @Override
    public void onScrollHint(int deltaDp) {
        int y = scroll.getScrollY();
        scroll.post(() -> scroll.smoothScrollTo(0, y + ui.dp(deltaDp)));
    }

    @Override
    public void discardDraft() {
        preview.discardDraft();
    }

    // --- Activity 生命周期 ---

    @Override
    public Object onRetainNonConfigurationInstance() {
        StudioSession settings = new StudioSession(state.theme, history, themeSaves,
                backspaceIcon, backspaceSaves, keyCat, catSaves);
        return new Session(settings, image.previewDraft(), gradient == null ? null : gradient.draft());
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused && preview != null) {
            compare(false);
            preview.discardDraft();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("fineGlass", fineGlass);
        out.putBoolean("fineColor", fineColor);
        out.putInt("collection", state.collection());
        exchange.saveState(out);
        out.putBoolean("light", state.light);
        out.putInt("tab", state.tab);
        out.putInt("backdrop", state.backdrop);
        out.putBoolean("expanded", preview.isExpanded());
        out.putBoolean("previewNine", preview.previewLayout() == CatLayout.T9);
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request == StudioImage.PICK) image.result(result, data);
        else exchange.result(request, result, data);
    }

    @Override
    protected void onDestroy() {
        pickers.close();
        image.close();
        gradient = null;
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        granted = StyleProvider.grant(this);
        StyleProvider.reports(this).registerOnSharedPreferenceChangeListener(reportListener);
        updateStatusBanner();
        int hour = DayCycle.localHour();
        if (previewHour != hour) {
            previewHour = hour;
            bindActiveTab();
            showPreview(false);
        }
    }

    @Override
    protected void onPause() {
        StyleProvider.reports(this).unregisterOnSharedPreferenceChangeListener(reportListener);
        compare(false);
        preview.discardDraft();
        save();
        writeBackspaceIcon(backspaceIcon);
        writeKeyCat();
        super.onPause();
    }
}
