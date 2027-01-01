package io.github.wetypeglass;

import java.util.Objects;

/** 浅深两套外观以及共享的配色模式与按压反馈开关。 */
final class ThemeSettings {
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

    private GlassStyle match(GlassStyle value) {
        GlassStyle style = value == null ? GlassStyle.DEFAULT : value;
        if (style.mode == mode) return style;
        return new GlassStyle(mode, style.transparency, style.blur, style.roundness, style.shine,
                style.accent, style.gradient, style.strength, style.hue1, style.hue2, style.gravity, style.optics);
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
