package io.github.wetypeglass;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Explicit LSPosed settings entry. No intent, caller or URI can supply preferences. */
public final class SettingsActivity extends Activity {
    private static final int FULL = -1, WRAP = -2;
    private static final String[] THEMES = {"跟随应用", "固定浅色", "固定深色"};
    private static final int STRENGTH = 4;
    private static final String[] LABELS = {"透光度", "模糊半径", "键帽圆角", "边缘高光", "渐变强度"};
    private static final int[] MIN = {0, 0, 3, 0, 0}, MAX = {80, 34, 14, 100, 100};
    private static final int[] COLORS = {0xff07c160,0xff168dd8,0xff546fee,0xff9e61de,0xffe05687,0xffe87926};
    private static final String[] NAMES = {"微信绿","湖蓝","靛蓝","鸢尾紫","玫瑰粉","琥珀橙"};
    private final TextView[] tabs = new TextView[THEMES.length];
    private final TextView[] values = new TextView[LABELS.length];
    private final SeekBar[] sliders = new SeekBar[LABELS.length];
    private final Swatch[] swatches = new Swatch[COLORS.length];
    private final SeekBar[] hues = new SeekBar[2];
    private static final int PRESETS = GlassStyle.CUSTOM;
    private boolean dark, binding;
    private int ink, muted, accent, panel, track;
    private ThemeSettings saved;
    private ThemeLibrary library;
    private boolean editingLight;
    private LinearLayout editors;
    private final ProfileChoice[] profiles = new ProfileChoice[2];
    private Switch press;
    private final GradientChoice[] gradients = new GradientChoice[GradientPalette.NAMES.length];
    private int colorIndex, gradient;
    private TextView colorName, status, runtime;
    private KeyboardPreview preview;
    private final Runnable persist = this::save;
    private boolean granted;
    private long installed;
    private final Runnable refresh = this::refresh;
    // A report is several keys in one edit. Read them once, after the last of them.
    // Held in a field: SharedPreferences keeps its listeners weakly.
    private final SharedPreferences.OnSharedPreferenceChangeListener reported = (prefs, key) -> {
        runtime.removeCallbacks(refresh);
        runtime.post(refresh);
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        ink = dark ? 0xffedf3f1 : 0xff172421;
        muted = dark ? 0xffa8bab5 : 0xff586b65;
        accent = dark ? 0xff67dbb1 : 0xff007751;
        panel = dark ? 0xff202825 : Color.WHITE;
        track = dark ? 0xff36443f : 0xffe0e9e5;
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        FrameLayout base = new FrameLayout(this);
        base.setForceDarkAllowed(false);
        int bg = dark ? 0xff121816 : 0xfff1f5f3;
        base.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{dark ? 0xff142922 : 0xffe0f2e9, bg, bg}));
        base.setOnApplyWindowInsetsListener((v,insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);
            return insets;
        });
        setContentView(base);
        int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : bars, bars);
        LinearLayout content = column();
        int width = getResources().getConfiguration().screenWidthDp > 560 ? dp(536) : FULL;
        base.addView(content,new FrameLayout.LayoutParams(width,FULL,Gravity.CENTER_HORIZONTAL));
        content.setPadding(dp(17),0,dp(17),0);
        LinearLayout header = row();
        content.addView(header,full(62));
        TextView back = text("‹",33,ink);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("返回");
        back.setBackground(ripple());
        back.setOnClickListener(v -> finish());
        header.addView(back,new LinearLayout.LayoutParams(dp(40),dp(48)));
        TextView title = text("雾光",23,ink);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title);
        TextView version = text("  2.2",13,muted);
        header.addView(version,flex());
        TextView favorites = text("主题收藏",14,accent);
        favorites.setGravity(Gravity.CENTER);
        favorites.setBackground(ripple());
        favorites.setOnClickListener(v -> showFavorites());
        header.addView(favorites,new LinearLayout.LayoutParams(dp(76),dp(48)));
        TextView reset = text("恢复默认",14,accent);
        reset.setGravity(Gravity.CENTER);
        reset.setMinWidth(dp(76));
        reset.setBackground(ripple());
        reset.setOnClickListener(v -> confirmReset());
        header.addView(reset,new LinearLayout.LayoutParams(WRAP,dp(48)));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout controls = column();
        controls.setPadding(0,0,0,dp(14));
        scroll.addView(controls,new ScrollView.LayoutParams(FULL,WRAP));
        preview = new KeyboardPreview(this);
        // Keep the live sample in view unless vertical space is limited.
        boolean compact = getResources().getConfiguration().screenHeightDp < 590;
        (compact ? controls : content).addView(preview,full(WRAP));
        content.addView(scroll,new LinearLayout.LayoutParams(FULL,0,1));
        LinearLayout modes = row();
        modes.setBackground(shape(dark ? 0xff27342f : 0xffdde8e3,16));
        modes.setPadding(dp(4),dp(4),dp(4),dp(4));
        controls.addView(modes,spaced(48,12));
        for (int i=0;i<tabs.length;i++) {
            int index = i;
            tabs[i] = text(THEMES[i],14,ink);
            tabs[i].setGravity(Gravity.CENTER);
            tabs[i].setOnClickListener(v -> {
                save();
                applyTheme(saved.withMode(index),editingLight);
            });
            modes.addView(tabs[i],new LinearLayout.LayoutParams(0,FULL,1));
        }
        editors = row();
        for (int i=0;i<profiles.length;i++) {
            boolean light = i == 0;
            ProfileChoice choice = profiles[i] = new ProfileChoice();
            choice.setOnClickListener(v -> {
                if (editingLight == light) return;
                save();
                bind(saved,light);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,dp(42),1);
            if (i != 0) params.leftMargin = dp(8);
            editors.addView(choice,params);
        }
        controls.addView(editors,spaced(42,8));
        controls.addView(gradientPanel(),spaced(WRAP,14));
        LinearLayout material = column();
        material.setBackground(shape(panel,21));
        material.setPadding(dp(16),dp(4),dp(14),dp(4));
        controls.addView(material,spaced(WRAP,12));
        for (int i=0;i<STRENGTH;i++) addControl(material,i);

        LinearLayout motion = row();
        motion.setBackground(shape(panel,21));
        motion.setPadding(dp(16),dp(12),dp(14),dp(12));
        LinearLayout description = column();
        description.addView(text("液态玻璃按压反馈",15,ink),full(WRAP));
        description.addView(text("浅色和深色共用，轻点顶部字母试试",12,muted),spaced(WRAP,4));
        motion.addView(description,flex());
        press = new Switch(this);
        press.setContentDescription("液态玻璃按压反馈");
        press.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},
                new int[]{accent,muted}));
        press.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},
                new int[]{dark ? 0xff366553 : 0xff9fdbbf,track}));
        press.setOnCheckedChangeListener((button,enabled) -> {
            if (!binding) { render(); save(); }
        });
        motion.addView(press,new LinearLayout.LayoutParams(WRAP,dp(48)));
        motion.setOnClickListener(v -> press.toggle());
        controls.addView(motion,spaced(WRAP,12));

        LinearLayout colors = column();
        colors.setBackground(shape(panel,21));
        colors.setPadding(dp(12),dp(12),dp(12),dp(9));
        controls.addView(colors,spaced(WRAP,12));
        LinearLayout line = row();
        line.setPadding(dp(4),0,dp(4),0);
        line.addView(text("首选词颜色",15,ink),flex());
        colorName = text("",13,muted);
        line.addView(colorName);
        colors.addView(line,full(WRAP));
        LinearLayout palette = row();
        colors.addView(palette,spaced(48,6));
        for (int i=0;i<COLORS.length;i++) {
            int index = i;
            swatches[i] = new Swatch(i);
            swatches[i].setOnClickListener(v -> { colorIndex = index; render(); save(); });
            palette.addView(swatches[i],new LinearLayout.LayoutParams(0,FULL,1));
        }
        LinearLayout report = column();
        report.setBackground(shape(panel,21));
        report.setPadding(dp(16),dp(14),dp(16),dp(14));
        controls.addView(report,spaced(WRAP,12));
        report.addView(text("运行状态",15,ink),full(WRAP));
        runtime = text("",13,muted);
        runtime.setLineSpacing(dp(4),1);
        report.addView(runtime,spaced(WRAP,8));
        status = text("",12,muted);
        status.setGravity(Gravity.CENTER);
        status.setLineSpacing(dp(2),1);
        controls.addView(status,spaced(WRAP,13));
        try { installed = getPackageManager().getPackageInfo(getPackageName(),0).lastUpdateTime; }
        catch (Exception ignored) { /* then any report counts */ }
        library = new ThemeLibrary(this);
        bind(StyleProvider.read(this),state == null ? !dark : state.getBoolean("editingLight",!dark));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("editingLight",editingLight);
        super.onSaveInstanceState(state);
    }

    @Override protected void onStart() {
        super.onStart();
        // In split screen the page stays resumed while the keyboard comes up
        // next to it, and a keyboard left alone only reports once it is gone.
        StyleProvider.reports(this).registerOnSharedPreferenceChangeListener(reported);
    }

    @Override protected void onStop() {
        StyleProvider.reports(this).unregisterOnSharedPreferenceChangeListener(reported);
        runtime.removeCallbacks(refresh);
        super.onStop();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && runtime != null) refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        granted = StyleProvider.grant(this);
        refresh();
    }

    private void refresh() {
        runtime.setText(runtimeText());
        status.setText(!granted ? "已保存到本机，请确认已安装微信输入法后重新打开此页"
                : StyleProvider.linked(this) ? "自动保存 · 重新调出微信输入法即可查看效果"
                : "自动保存 · 微信输入法尚未读取过设置\n请先重载输入法，再回到此页，然后调出键盘");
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
            // The same order as the line at the bottom of the page: a grant
            // the keyboard has not kept yet does not survive its restart.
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

    private LinearLayout gradientPanel() {
        LinearLayout group = column();
        group.setBackground(shape(panel,21));
        group.setPadding(dp(16),dp(14),dp(14),0);
        group.addView(text("键盘渐变",15,ink),full(WRAP));
        for (int start=0;start<PRESETS;start+=4) {
            LinearLayout line = row();
            group.addView(line,spaced(62,6));
            for (int i=start;i<Math.min(start+4,PRESETS);i++) {
                int index = i;
                gradients[i] = new GradientChoice(i);
                gradients[i].setOnClickListener(v -> {
                    gradient = index;
                    render();
                    save();
                });
                line.addView(gradients[i],new LinearLayout.LayoutParams(0,FULL,1));
            }
        }
        // The user's own gradient: its swatch, and one rainbow per end.
        LinearLayout own = row();
        group.addView(own,spaced(84,6));
        gradients[PRESETS] = new GradientChoice(PRESETS);
        gradients[PRESETS].setOnClickListener(v -> { gradient = PRESETS; render(); save(); });
        own.addView(gradients[PRESETS],new LinearLayout.LayoutParams(0,dp(62),1));
        LinearLayout mix = column();
        own.addView(mix,new LinearLayout.LayoutParams(0,FULL,3));
        for (int i=0;i<hues.length;i++) mix.addView(hues[i] = hueSlider(i),new LinearLayout.LayoutParams(FULL,0,1));
        addControl(group,STRENGTH);
        return group;
    }

    private SeekBar hueSlider(int index) {
        SeekBar bar = new SeekBar(this);
        bar.setMax(359);
        bar.setSplitTrack(false);
        bar.setContentDescription(index == 0 ? "自定义渐变的起始色相" : "自定义渐变的结束色相");
        int[] rainbow = new int[13];
        for (int i=0;i<rainbow.length;i++) rainbow[i] = Color.HSVToColor(new float[]{i*30f%360f,0.55f,0.95f});
        GradientDrawable track = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,rainbow);
        track.setCornerRadius(dp(5));
        LayerDrawable line = new LayerDrawable(new Drawable[]{track});
        line.setLayerHeight(0,dp(10));
        line.setLayerGravity(0,Gravity.CENTER_VERTICAL);
        bar.setProgressDrawable(line);
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(Color.WHITE);
        thumb.setStroke(dp(2),dark ? 0xff101614 : 0xff8a9a95);
        thumb.setSize(dp(22),dp(22));
        // Keep the default offset of half a thumb: its centre then sits on the
        // hue it selects, and a tap on the thumb leaves the value alone.
        bar.setThumb(thumb);
        bar.setPadding(dp(12),0,dp(12),0);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b,int value,boolean fromUser) {
                if (binding || !fromUser) return;
                // Moving a hue is choosing the gradient it belongs to.
                gradient = PRESETS;
                render();
                preview.removeCallbacks(persist);
                preview.postDelayed(persist,180);
            }
            @Override public void onStartTrackingTouch(SeekBar b) {}
            @Override public void onStopTrackingTouch(SeekBar b) { save(); }
        });
        return bar;
    }

    private final class GradientChoice extends TextView {
        private final GradientDrawable sample;
        private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);

        GradientChoice(int i) {
            super(SettingsActivity.this);
            setText(GradientPalette.NAMES[i]);
            setTextSize(12);
            setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            setPadding(0,0,0,dp(5));
            setBackground(ripple());
            setFocusable(true);
            sample = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    i < PRESETS ? GradientPalette.COLORS[i] : GlassStyle.DEFAULT.customStops());
            sample.setCornerRadius(dp(9));
            outline.setStyle(Paint.Style.STROKE);
            outline.setStrokeWidth(dp(1.7f));
            outline.setColor(accent);
        }

        void stops(int[] colors) {
            sample.setColors(colors);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            sample.setBounds(dp(7),dp(5),getWidth()-dp(7),dp(35));
            sample.draw(canvas);
            if (isSelected()) canvas.drawRoundRect(dp(4),dp(2),getWidth()-dp(4),dp(38),
                    dp(12),dp(12),outline);
            super.onDraw(canvas);
        }
    }

    /** Keep the swatch and label centred as one unit even for a shorter name. */
    private final class ProfileChoice extends LinearLayout {
        private final TextView label = text("",13,ink);
        private final GradientDrawable sample = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                GradientPalette.COLORS[0]);
        private int gradient = -1, hue1, hue2;

        ProfileChoice() {
            super(SettingsActivity.this);
            setGravity(Gravity.CENTER);
            setFocusable(true);
            setPadding(dp(6),0,dp(6),0);
            sample.setShape(GradientDrawable.OVAL);
            sample.setBounds(0,0,dp(16),dp(16));
            label.setCompoundDrawablesRelative(sample,null,null,null);
            label.setCompoundDrawablePadding(dp(7));
            label.setMaxLines(1);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(label,new LinearLayout.LayoutParams(WRAP,WRAP));
        }

        void show(GlassStyle style, boolean light, boolean active) {
            boolean changed = gradient != style.gradient;
            if (changed || (gradient == GlassStyle.CUSTOM && (hue1 != style.hue1 || hue2 != style.hue2))) {
                gradient = style.gradient;
                hue1 = style.hue1;
                hue2 = style.hue2;
                sample.setColors(GradientPalette.stops(style));
            }
            if (!changed && isSelected() == active) return;
            String name = GradientPalette.NAMES[gradient];
            label.setText((light ? "浅色用 " : "深色用 ")+name);
            setContentDescription((light ? "浅色使用 " : "深色使用 ")+name
                    + (active ? "，已选中" : "，点按调整这套外观"));
            setSelected(active);
            label.setTextColor(active ? accent : muted);
            label.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            GradientDrawable fill = shape(active ? (dark ? 0xff233e34 : 0xffe0f4ea) : panel,14);
            if (active) fill.setStroke(dp(1.25f),accent);
            setBackground(fill);
        }
    }

    private void addControl(LinearLayout container, int i) {
        if (i > 0) {
            View rule = new View(this);
            rule.setBackgroundColor(dark ? 0xff303a36 : 0xffeef2f0);
            container.addView(rule,new LinearLayout.LayoutParams(FULL,dp(0.65f)));
        }
        LinearLayout line = row();
        container.addView(line,full(55));
        TextView name = text(LABELS[i],15,ink);
        line.addView(name,new LinearLayout.LayoutParams(dp(72),WRAP));
        SeekBar slider = sliders[i] = new SeekBar(this);
        slider.setMin(MIN[i]);
        slider.setMax(MAX[i]);
        slider.setSplitTrack(false);
        slider.setContentDescription(LABELS[i]);
        slider.setProgressTintList(ColorStateList.valueOf(accent));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(track));
        slider.setThumbTintList(ColorStateList.valueOf(accent));
        slider.setPadding(dp(12),0,dp(12),0);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int value,boolean fromUser) {
                if (binding) return;
                render();
                if (fromUser) {
                    preview.removeCallbacks(persist);
                    preview.postDelayed(persist,180);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) { save(); }
        });
        line.addView(slider,new LinearLayout.LayoutParams(0,FULL,1));
        values[i] = text("",13,muted);
        values[i].setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        values[i].setFontFeatureSettings("tnum");
        line.addView(values[i],new LinearLayout.LayoutParams(dp(52),WRAP));
    }

    private void bind(ThemeSettings theme, boolean light) {
        preview.removeCallbacks(persist);
        binding = true;
        saved = theme;
        editingLight = theme.mode == GlassStyle.AUTO ? light : theme.mode == GlassStyle.LIGHT;
        GlassStyle s = theme.forLight(editingLight);
        press.setChecked(theme.press);
        gradient = s.gradient;
        colorIndex = 0;
        for (int i=0;i<COLORS.length;i++) if (COLORS[i] == s.accent) colorIndex = i;
        int[] p = {s.transparency,s.blur,s.roundness,s.shine,s.strength};
        for (int i=0;i<p.length;i++) sliders[i].setProgress(p[i]);
        hues[0].setProgress(s.hue1);
        hues[1].setProgress(s.hue2);
        binding = false;
        render();
    }

    private GlassStyle selection() {
        return new GlassStyle(saved.mode,sliders[0].getProgress(),sliders[1].getProgress(),
                sliders[2].getProgress(),sliders[3].getProgress(),COLORS[colorIndex],
                gradient,sliders[STRENGTH].getProgress(),hues[0].getProgress(),hues[1].getProgress());
    }

    private void render() {
        GlassStyle selected = selection();
        editors.setVisibility(saved.mode == GlassStyle.AUTO ? View.VISIBLE : View.GONE);
        for (int i=0;i<profiles.length;i++) {
            boolean light = i == 0, active = editingLight == light;
            GlassStyle style = active ? selected : saved.forLight(light);
            profiles[i].show(style,light,active);
        }
        for (int i=0;i<tabs.length;i++) {
            boolean active = saved.mode == i;
            if (tabs[i].getBackground() != null && active == tabs[i].isSelected()) continue;
            tabs[i].setSelected(active);
            tabs[i].setBackground(active ? shape(panel,13) : ripple());
            tabs[i].setTextColor(active ? accent : muted);
            tabs[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        for (int i=0;i<gradients.length;i++) {
            boolean active = i == gradient;
            gradients[i].setSelected(active);
            gradients[i].setTextColor(active ? accent : muted);
        }
        gradients[PRESETS].stops(selected.customStops());
        sliders[STRENGTH].setEnabled(gradient != 0);
        sliders[STRENGTH].setAlpha(gradient != 0 ? 1f : 0.35f);
        for (int i=0;i<values.length;i++) {
            int n = sliders[i].getProgress();
            values[i].setText(i == STRENGTH && gradient == 0 ? "关闭" :
                    n + (i == 1 || i == 2 ? " dp" : "%"));
        }
        for (int i=0;i<swatches.length;i++) {
            swatches[i].setSelected(i == colorIndex);
            swatches[i].invalidate();
        }
        colorName.setText(NAMES[colorIndex]);
        preview.setPressEnabled(press.isChecked());
        preview.update(selected,editingLight);
    }

    private void save() {
        preview.removeCallbacks(persist);
        ThemeSettings selected = saved.withStyle(editingLight,selection()).withPress(press.isChecked());
        if (!selected.equals(saved)) {
            StyleProvider.save(this,selected);
            saved = selected;
        }
    }

    private void applyTheme(ThemeSettings next, boolean light) {
        if (!next.equals(saved)) StyleProvider.save(this,next);
        bind(next,light);
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this,dark ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    private void showFavorites() {
        save();
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        list.setPadding(dp(16),dp(10),dp(16),0);
        AlertDialog picker = dialog().setTitle("主题收藏").setView(scroll)
                .setPositiveButton("收藏当前主题",(d,which) -> nameTheme())
                .setNegativeButton("关闭",null).create();
        for (ThemeLibrary.Entry e : library.entries()) {
            ThemeSettings theme = e.settings;
            LinearLayout line = row();
            LinearLayout look = column();
            look.setPadding(dp(8),dp(12),dp(4),dp(12));
            look.setBackground(ripple());
            look.setContentDescription("应用主题 "+e.name);
            look.setOnClickListener(v -> {
                picker.dismiss();
                applyTheme(theme,editingLight);
                Toast.makeText(this,"已应用「"+e.name+"」",Toast.LENGTH_SHORT).show();
            });
            boolean active = saved.equals(theme);
            TextView name = text((active ? "✓  " : "")+e.name,16,active ? accent : ink);
            name.setSingleLine();
            name.setEllipsize(TextUtils.TruncateAt.END);
            look.addView(name,full(WRAP));
            look.addView(text(THEMES[theme.mode]+"  ·  浅 "+GradientPalette.NAMES[theme.light.gradient]
                    +"  /  深 "+GradientPalette.NAMES[theme.dark.gradient],12,muted),spaced(WRAP,4));
            line.addView(look,flex());
            TextView remove = text("删除",13,dark ? 0xffffada7 : 0xffac3634);
            remove.setContentDescription("删除主题 "+e.name);
            remove.setGravity(Gravity.CENTER);
            remove.setBackground(ripple());
            remove.setOnClickListener(v -> dialog().setTitle("删除「"+e.name+"」？")
                    .setMessage("当前键盘外观不会改变。").setNegativeButton("取消",null)
                    .setPositiveButton("删除",(d,which) -> {
                        if (library.remove(e.name)) {
                            picker.dismiss();
                            showFavorites();
                        } else Toast.makeText(this,"未能删除主题",Toast.LENGTH_SHORT).show();
                    }).show());
            line.addView(remove,new LinearLayout.LayoutParams(dp(48),dp(48)));
            list.addView(line,full(WRAP));
        }
        if (list.getChildCount() == 0) {
            TextView empty = text("收藏当前主题，一起保存浅色、深色外观和按压反馈。",14,muted);
            empty.setPadding(dp(8),dp(6),dp(8),dp(8));
            list.addView(empty,full(WRAP));
        }
        picker.show();
    }

    private void nameTheme() {
        EditText input = new EditText(this);
        input.setHint("主题名称");
        input.setSingleLine(true);
        input.setTextColor(ink);
        input.setHintTextColor(muted);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ThemeLibrary.MAX_NAME)});
        String light = GradientPalette.NAMES[saved.light.gradient];
        String night = GradientPalette.NAMES[saved.dark.gradient];
        input.setText(light.equals(night) ? light : light+" · "+night);
        input.selectAll();
        LinearLayout box = column();
        box.setPadding(dp(20),dp(12),dp(20),0);
        box.addView(input,full(WRAP));
        AlertDialog editor = dialog().setTitle("收藏当前主题").setView(box)
                .setPositiveButton("保存",null).setNegativeButton("取消",null).create();
        editor.show();
        View save = editor.getButton(AlertDialog.BUTTON_POSITIVE);
        save.setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) { input.setError("请输入主题名称"); return; }
            for (ThemeLibrary.Entry e : library.entries()) {
                if (!e.name.equals(name)) continue;
                dialog().setTitle("更新「"+name+"」？").setMessage("将用当前的两套外观和按压设置替换原收藏。")
                        .setNegativeButton("取消",null)
                        .setPositiveButton("更新",(d,which) -> storeTheme(editor,name)).show();
                return;
            }
            storeTheme(editor,name);
        });
        input.setOnEditorActionListener((v,action,event) ->
                action == EditorInfo.IME_ACTION_DONE && save.performClick());
    }

    private void storeTheme(AlertDialog editor, String name) {
        boolean ok = library.put(name,saved);
        if (ok) editor.dismiss();
        Toast.makeText(this,ok ? "已收藏「"+name+"」" : "未能保存主题",Toast.LENGTH_SHORT).show();
    }

    @Override protected void onPause() {
        save();
        super.onPause();
    }

    private void confirmReset() {
        dialog()
                .setTitle("恢复默认外观？")
                .setMessage("将恢复两套外观、跟随应用和按压反馈。已收藏的主题会保留。")
                .setNegativeButton("取消",null)
                .setPositiveButton("恢复", (dialog,which) -> {
                    applyTheme(ThemeSettings.DEFAULT,!dark);
                    Toast.makeText(this,"已恢复默认外观",Toast.LENGTH_SHORT).show();
                }).show();
    }

    private final class Swatch extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tick = new Path();
        private final int index;
        Swatch(int i) {
            super(SettingsActivity.this);
            index = i;
            setFocusable(true);
            setContentDescription(NAMES[i]);
            setBackground(ripple());
        }
        @Override protected void onDraw(Canvas c) {
            float x = getWidth()/2f, y = getHeight()/2f, r = Math.min(dp(14), x-dp(6));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(COLORS[index]);
            c.drawCircle(x,y,r,paint);
            if (!isSelected()) return;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.8f));
            c.drawCircle(x,y,r+dp(3.5f),paint);
            paint.setColor(Color.WHITE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            tick.reset();
            tick.moveTo(x-r*.43f,y);
            tick.lineTo(x-r*.12f,y+r*.3f);
            tick.lineTo(x+r*.45f,y-r*.32f);
            c.drawPath(tick,paint);
        }
    }
    private int dp(float value) { return Math.round(value*getResources().getDisplayMetrics().density); }
    private TextView text(String value,int size,int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setText(value);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    private LinearLayout row() {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        return line;
    }
    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    private LinearLayout.LayoutParams full(int h) { return new LinearLayout.LayoutParams(FULL,h < 0 ? h : dp(h)); }
    private LinearLayout.LayoutParams flex() { return new LinearLayout.LayoutParams(0,WRAP,1); }
    private LinearLayout.LayoutParams spaced(int h,int top) {
        LinearLayout.LayoutParams lp = full(h);
        lp.topMargin = dp(top);
        return lp;
    }
    private GradientDrawable shape(int color,float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }
    private RippleDrawable ripple() {
        return new RippleDrawable(ColorStateList.valueOf(0x267cb79e),null,shape(Color.WHITE,18));
    }
}
