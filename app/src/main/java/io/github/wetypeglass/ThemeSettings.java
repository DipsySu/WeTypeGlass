package io.github.wetypeglass;

import java.util.Objects;

/** 浅深两套外观以及共享的配色模式与按压反馈开关。 */
final class ThemeSettings {
    private static final int STYLE_COLUMNS = 9;
    static final int DARK_OFFSET = 1 + STYLE_COLUMNS;
    static final int PRESS_INDEX = DARK_OFFSET + STYLE_COLUMNS;
    static final int LEGACY_SIZE = PRESS_INDEX + 1;
    static final int LIGHT_GRAVITY_INDEX = LEGACY_SIZE;
    static final int DARK_GRAVITY_INDEX = LIGHT_GRAVITY_INDEX + 1;
    static final int V23_SIZE = DARK_GRAVITY_INDEX + 1;
    private static final int OPTICS_VERSION = 1;
    private static final int OPTICS_STRIDE = 6;
    private static final int LIGHT_OPTICS = V23_SIZE + 1;
    private static final int DARK_OPTICS = LIGHT_OPTICS + OPTICS_STRIDE;
    static final int SIZE = DARK_OPTICS + OPTICS_STRIDE;

    static final ThemeSettings DEFAULT = new ThemeSettings(
            GlassStyle.AUTO, GlassStyle.DEFAULT, GlassStyle.DEFAULT, true);

    final int mode;
    final GlassStyle light;
    final GlassStyle dark;
    final boolean press;

    ThemeSettings(int mode, GlassStyle light, GlassStyle dark, boolean press) {
        this.mode = mode == GlassStyle.LIGHT || mode == GlassStyle.DARK ? mode : GlassStyle.AUTO;
        this.light = match(light);
        this.dark = match(dark);
        this.press = press;
    }

    GlassStyle forLight(boolean light) {
        return light ? this.light : dark;
    }

    ThemeSettings withMode(int mode) {
        return new ThemeSettings(mode, light, dark, press);
    }

    ThemeSettings withStyle(boolean light, GlassStyle value) {
        return new ThemeSettings(mode, light ? value : this.light, light ? dark : value, press);
    }

    ThemeSettings withPress(boolean press) {
        return new ThemeSettings(mode, light, dark, press);
    }

    /** 忽略配色模式（跟随/固定），判断浅深视觉外观与按压设置是否一致。 */
    boolean matchesLook(ThemeSettings other) {
        if (other == null) return false;
        ThemeSettings normalized = other.withMode(mode);
        return press == normalized.press && light.equals(normalized.light) && dark.equals(normalized.dark);
    }

    String toJson() {
        return ThemeCodec.encodeTheme(this);
    }

    static ThemeSettings fromJson(String json) {
        return ThemeCodec.decodeTheme(json);
    }

    /** 解码失败或遇到更高版本时返回 null，便于调用方区分失败与默认主题。 */
    static ThemeSettings tryFromJson(String json) {
        return ThemeCodec.tryDecodeTheme(json);
    }

    /** 新安装或只保存过退格开关时没有主题。已有的坏数据不能当作用户选择了默认主题。 */
    static ThemeSettings fromStoredPayload(String payload) {
        return payload == null ? DEFAULT : tryFromJson(payload);
    }

    /** 供旧版 .wtg (WeTypeGlass/1) 校验与 2.5.x 升级迁移使用的 35 位编码。 */
    int[] encode() {
        int[] values = new int[SIZE];
        values[0] = mode;
        put(values, 1, light);
        put(values, DARK_OFFSET, dark);
        values[PRESS_INDEX] = press ? 1 : 0;
        values[LIGHT_GRAVITY_INDEX] = light.gravity ? 1 : 0;
        values[DARK_GRAVITY_INDEX] = dark.gravity ? 1 : 0;
        values[V23_SIZE] = OPTICS_VERSION;
        putOptics(values, LIGHT_OPTICS, light.optics);
        putOptics(values, DARK_OPTICS, dark.optics);
        return values;
    }

    /** 供旧版 .wtg (WeTypeGlass/1) 导入与 2.5.x 配置/收藏迁移使用的解码入口。 */
    static ThemeSettings decode(int[] values) {
        if (values == null || values.length < 6) return DEFAULT;
        int mode = values[0];
        GlassStyle light = style(mode, values, 1);
        if (values.length < PRESS_INDEX) return new ThemeSettings(mode, light, light, true);
        GlassStyle dark = style(mode, values, DARK_OFFSET);
        boolean press = values.length <= PRESS_INDEX || values[PRESS_INDEX] != 0;
        light = light.withGravity(values.length > LIGHT_GRAVITY_INDEX && values[LIGHT_GRAVITY_INDEX] != 0);
        dark = dark.withGravity(values.length > DARK_GRAVITY_INDEX && values[DARK_GRAVITY_INDEX] != 0);
        if (values.length >= SIZE && values[V23_SIZE] == OPTICS_VERSION) {
            light = light.withOptics(optics(values, LIGHT_OPTICS));
            dark = dark.withOptics(optics(values, DARK_OPTICS));
        }
        return new ThemeSettings(mode, light, dark, press);
    }

    private GlassStyle match(GlassStyle value) {
        GlassStyle style = value == null ? GlassStyle.DEFAULT : value;
        if (style.mode == mode) return style;
        return new GlassStyle(mode, style.transparency, style.blur, style.roundness, style.shine,
                style.accent, style.gradient, style.strength, style.hue1, style.hue2, style.gravity,
                style.optics, style.ramp, style.photo);
    }

    private static void putOptics(int[] row, int i, Optics o) {
        row[i] = o.x();
        row[i + 1] = o.y();
        row[i + 2] = o.pose();
        row[i + 3] = o.shape();
        row[i + 4] = o.finish();
        row[i + 5] = o.cycle();
    }

    private static Optics optics(int[] row, int i) {
        return new Optics(row[i], row[i + 1], row[i + 2], row[i + 3], row[i + 4], row[i + 5]);
    }

    private static void put(int[] values, int offset, GlassStyle style) {
        values[offset] = style.transparency;
        values[offset + 1] = style.blur;
        values[offset + 2] = style.roundness;
        values[offset + 3] = style.shine;
        values[offset + 4] = style.accent;
        values[offset + 5] = style.gradient;
        values[offset + 6] = style.strength;
        values[offset + 7] = style.hue1;
        values[offset + 8] = style.hue2;
    }

    private static GlassStyle style(int mode, int[] values, int offset) {
        GlassStyle d = GlassStyle.DEFAULT;
        int transparency = at(values, offset, d.transparency);
        int blur = at(values, offset + 1, d.blur);
        int roundness = at(values, offset + 2, d.roundness);
        int shine = at(values, offset + 3, d.shine);
        int accent = at(values, offset + 4, d.accent);
        int gradient = at(values, offset + 5, d.gradient);
        int strength = at(values, offset + 6, d.strength);
        int hue1 = at(values, offset + 7, d.hue1);
        int hue2 = at(values, offset + 8, d.hue2);
        return new GlassStyle(mode, transparency, blur, roundness, shine, accent, gradient, strength, hue1, hue2);
    }

    private static int at(int[] values, int index, int fallback) {
        return index < values.length ? values[index] : fallback;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ThemeSettings s)) return false;
        return mode == s.mode && press == s.press && light.equals(s.light) && dark.equals(s.dark);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mode, light, dark, press);
    }
}
