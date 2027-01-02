package io.github.wetypeglass;

import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.PorterDuff;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/** 渐变调色板定义与着色器 uniform 绑定。 */
final class GradientPalette {
    private GradientPalette() {}

    static final String[] NAMES = {
            "原色", "雾光", "香槟", "抹茶", "东京夜", "加州霞", "冰川", "紫藤", "自定义",
            "暮湾", "金箔", "泳池", "雾港", "蓝梦", "杏谷", "薄荷", "绯绒", "赭山", "暮灯"
    };

    static final int[][] COLORS = {
            {0xffe6e8ec, 0xffc1c7cf, 0xff69717c, 0xff30343b},
            {0xff609aca, 0xff359a95, 0xff50407c, 0xffdf9670},
            {0xfffcf8f1, 0xffeed8bf, 0xffc9a4a8, 0xff785a6c},
            {0xfffafbf5, 0xffdce4c6, 0xffa7b892, 0xff5f7154},
            {0xfff4e6d2, 0xffe59654, 0xff1f6e6a, 0xff0a1114},
            {0xfffce3c4, 0xffe08266, 0xff6a587b, 0xff181722},
            {0xffffffff, 0xffa2efe8, 0xff70c4fa, 0xff4e8bff},
            {0xffffffff, 0xfff7c2e4, 0xffc6a8fc, 0xff87a8ff},
            null, // 8 为用户自定义双色混合
            {0xfff8eeea, 0xffdb5a46, 0xff2b3f6e, 0xff0e111e},
            {0xfffaf2df, 0xffe6b84c, 0xff6b3552, 0xff171014},
            {0xfff5f7f6, 0xff46c2bd, 0xffd46d5e, 0xff121b1e},
            {0xfff8f3e6, 0xffdfc46e, 0xff466270, 0xff12181c},
            {0xfff3f1fa, 0xffb88ce0, 0xff2a498f, 0xff0c1124},
            {0xfff8f2ec, 0xffe39d7d, 0xff784c68, 0xff191318},
            {0xfff2f7f4, 0xff8bd1b3, 0xff6b6896, 0xff121620},
            {0xfff7efe6, 0xffc95249, 0xff59382c, 0xff160e0d},
            {0xfff7f2e8, 0xffdc8a54, 0xff3e678a, 0xff111922},
            {0xffeef5fa, 0xff69b4e0, 0xffc99754, 0xff0d131d}
    };

    static int[] stops(GlassStyle style) {
        return style.gradient == GlassStyle.CUSTOM ? style.customStops() : COLORS[style.gradient];
    }

    /** 名画渐变的轻量化 Canvas 渲染，用于色卡缩略图与软件预览降级。 */
    static Shader painting(int[] colors, float x, float y, float width, float height) {
        Shader pigments = new LinearGradient(
                x + width * .21f, y + height * .50f, x + width * .79f, y + height * .54f,
                colors[1], colors[2], Shader.TileMode.CLAMP);
        Shader wash = new LinearGradient(
                x, y, x + width * .05f, y + height,
                new int[]{colors[0], colors[0] & 0xffffff, colors[3] & 0xffffff, colors[3]},
                new float[]{.04f, .43f, .50f, .95f}, Shader.TileMode.CLAMP);
        return new ComposeShader(pigments, wash, PorterDuff.Mode.SRC_OVER);
    }

    static void bind(RuntimeShader shader, GlassStyle style) {
        shader.setFloatUniform("gradient", (float) style.gradient);
        shader.setFloatUniform("strength", style.tintStrength());
        shader.setFloatUniform("warmth", DayCycle.warmth(style.optics.cycle()));
        shader.setFloatUniform("finish", (float) style.optics.finish());
        shader.setFloatUniform("pattern", (float) style.optics.shape());
        int[] stops = stops(style);
        for (int i = 0; i < stops.length; i++) {
            int rgb = stops[i];
            shader.setFloatUniform("tint" + i,
                    ((rgb >>> 16) & 255) / 255f,
                    ((rgb >>> 8) & 255) / 255f,
                    (rgb & 255) / 255f);
        }
    }

    /** 每帧预计算光照入射方向，避免片元内重复开方归一化。 */
    static void position(RuntimeShader shader, float x, float y) {
        shader.setFloatUniform("tilt", x, y);
        float dx = x / .22f;
        float dy = y / .18f;
        float length = dx * dx + dy * dy;
        float scale = length > 1f ? 1f / (float) Math.sqrt(length) : 1f;
        shader.setFloatUniform("incident", dx * scale, dy * scale);
    }
}
