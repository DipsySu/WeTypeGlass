package io.github.wetypeglass;

import android.content.Context;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.PorterDuff;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

import java.util.Arrays;

/** 渐变调色板定义、零权限 Material You 系统壁纸动态色板、多色渐变与着色器 uniform 绑定。 */
final class GradientPalette {
    private GradientPalette() {}

    static String label(GlassStyle style) {
        if (style.photo!=null) return "原调";
        return style.ramp == null ? NAMES[style.gradient] : style.ramp.size()+" 色";
    }

    static final String[] NAMES = {
            "原色", "雾光", "香槟", "抹茶", "东京夜", "加州霞", "冰川", "紫藤", "自定义",
            "暮湾", "金箔", "泳池", "雾港", "蓝梦", "杏谷", "薄荷", "绯绒", "赭山", "暮灯",
            "随壁纸"
    };

    // Straight sRGB stops. The material adapts their luminance to the keyboard.
    // 2–3: Champagne Fig and Matcha Dew. 4–5: Tokyo Midnight and California Haze.
    // 6–7: Glacier Mist and Wisteria Air.
    static final int[][] COLORS = {
            {0xffe6e8ec, 0xffc1c7cf, 0xff69717c, 0xff30343b},
            {0xff609aca, 0xff359a95, 0xff50407c, 0xffdf9670},
            {0xfffcf8f1, 0xffeed8bf, 0xffc9a4a8, 0xff785a6c},
            {0xfffafbf5, 0xffdce4c6, 0xffa7b892, 0xff5f7154},
            {0xfff4e6d2, 0xffe59654, 0xff1f6e6a, 0xff0a1114},
            {0xfffce3c4, 0xffe08266, 0xff6a587b, 0xff181722},
            {0xffffffff, 0xffa2efe8, 0xff70c4fa, 0xff4e8bff},
            {0xffffffff, 0xfff7c2e4, 0xffc6a8fc, 0xff87a8ff},
            null, // 8 resolves to an editable pair, photo pigments or custom colour nodes.
            // Painting series, in plate order from guanmo_ai/status/2136753886832558090.
            // Paper, left pigment, right pigment, ink.
            {0xfff8eeea, 0xffdb5a46, 0xff2b3f6e, 0xff0e111e},
            {0xfffaf2df, 0xffe6b84c, 0xff6b3552, 0xff171014},
            {0xfff5f7f6, 0xff46c2bd, 0xffd46d5e, 0xff121b1e},
            {0xfff8f3e6, 0xffdfc46e, 0xff466270, 0xff12181c},
            {0xfff3f1fa, 0xffb88ce0, 0xff2a498f, 0xff0c1124},
            {0xfff8f2ec, 0xffe39d7d, 0xff784c68, 0xff191318},
            {0xfff2f7f4, 0xff8bd1b3, 0xff6b6896, 0xff121620},
            {0xfff7efe6, 0xffc95249, 0xff59382c, 0xff160e0d},
            {0xfff7f2e8, 0xffdc8a54, 0xff3e678a, 0xff111922},
            {0xffeef5fa, 0xff69b4e0, 0xffc99754, 0xff0d131d},
            {0xfff2f6fa, 0xff7eb3e6, 0xff9ec7b8, 0xff162230} // 19 随壁纸默认兜底色板
    };

    private static volatile int[] monetStops = COLORS[GlassStyle.WALLPAPER];
    private static volatile int monetLightAccent = 0xff168dd8;
    private static volatile int monetDarkAccent = 0xff8ac7f7;
    private static volatile int monetRev = 1;

    /**
     * 零权限读取 Android 13+ 系统 Monet 动态取色（随手机壁纸实时变化）。
     * 返回 true 表示系统壁纸色板相比上次采集发生了变化。
     */
    static boolean refreshMonet(Context context) {
        if (context == null) return false;
        try {
            int paper = context.getColor(android.R.color.system_neutral1_50) | 0xff000000;
            int left = context.getColor(android.R.color.system_accent1_300) | 0xff000000;
            int right = context.getColor(android.R.color.system_accent3_300) | 0xff000000;
            int accent2 = context.getColor(android.R.color.system_accent2_300) | 0xff000000;
            int deep = context.getColor(android.R.color.system_accent1_800) | 0xff000000;
            int lightAcc = context.getColor(android.R.color.system_accent1_600) | 0xff000000;
            int darkAcc = context.getColor(android.R.color.system_accent1_300) | 0xff000000;
            // 若第三强调色与主色几乎相同，轻微混入第二强调色以保证渐变层次。
            if (colorDistance(left, right) < 28) right = blend(right, accent2, 0.55f);
            int[] next = {paper, left, right, deep};
            if (Arrays.equals(monetStops, next)
                    && monetLightAccent == lightAcc && monetDarkAccent == darkAcc) {
                return false;
            }
            monetStops = next;
            monetLightAccent = lightAcc;
            monetDarkAccent = darkAcc;
            monetRev++;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static int[] monetStops() {
        return monetStops;
    }

    static int monetRevision() {
        return monetRev;
    }

    /** 随壁纸模式下首选词强调色自动跟随系统壁纸主色（浅深色分别取高对比度色阶）。 */
    static int effectiveAccent(GlassStyle style, boolean light) {
        if (style != null && style.gradient == GlassStyle.WALLPAPER) {
            return light ? monetLightAccent : monetDarkAccent;
        }
        return style == null ? 0xff07c160 : style.accent;
    }

    /** 四锚点色标：支持随壁纸动态取色、多色节点渐变、原调取色与预设配色。 */
    static int[] stops(GlassStyle style) {
        if (style.gradient == GlassStyle.WALLPAPER) return monetStops;
        if (style.ramp != null) return RampField.stops(style.ramp);
        return style.gradient == GlassStyle.CUSTOM ? style.customStops() : COLORS[style.gradient];
    }

    private static int colorDistance(int a, int b) {
        int dr = ((a >>> 16) & 255) - ((b >>> 16) & 255);
        int dg = ((a >>> 8) & 255) - ((b >>> 8) & 255);
        int db = (a & 255) - (b & 255);
        return Math.abs(dr) + Math.abs(dg) + Math.abs(db);
    }

    private static int blend(int a, int b, float t) {
        int r = Math.round(((a >>> 16) & 255) * (1f - t) + ((b >>> 16) & 255) * t);
        int g = Math.round(((a >>> 8) & 255) * (1f - t) + ((b >>> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1f - t) + (b & 255) * t);
        return 0xff000000 | (r << 16) | (g << 8) | bl;
    }

    static int[] nodeColors(ColorRamp ramp) { return RampField.colors(ramp); }

    static float[] nodePositions(ColorRamp ramp) { return RampField.positions(ramp); }

    static LinearGradient nodeGradient(ColorRamp ramp,float x,float y,float width,float height) {
        float w = Math.max(1f,width), h = Math.max(1f,height);
        float[] axis = RampField.axis(ramp.angle(),w,h);
        // Invert t=0.5+dot(uv-0.5,axis) for Canvas pixel coordinates.
        float dx = axis[0]/w, dy = axis[1]/h;
        float half = .5f/(dx*dx+dy*dy);
        float cx = x+w*.5f, cy = y+h*.5f;
        return new LinearGradient(cx-dx*half,cy-dy*half,cx+dx*half,cy+dy*half,
                nodeColors(ramp),nodePositions(ramp),Shader.TileMode.CLAMP);
    }

    /** 单个材质实例独占自己的着色器缓存，按键不触发重编译。 */
    static final class Programs {
        private final String source;
        private RuntimeShader original, multi;

        Programs(String source) { this.source = source; }

        RuntimeShader select(GlassStyle style) {
            if (style.ramp == null) {
                if (original == null) original = new RuntimeShader(source);
                return original;
            }
            if (multi == null) multi = new RuntimeShader(RampField.source(source));
            return multi;
        }
    }

    static void project(RuntimeShader shader,ColorRamp ramp,float width,float height) {
        if (ramp != null) shader.setFloatUniform("rampAxis",RampField.axis(ramp.angle(),width,height));
    }

    /** 名画与壁纸渐变的轻量化 Canvas 渲染，用于色卡缩略图与软件预览降级。 */
    static Shader painting(int[] colors, float x, float y, float width, float height) {
        Shader pigments = new LinearGradient(x+width*.21f,y+height*.50f,x+width*.79f,y+height*.54f,
                colors[1],colors[2],Shader.TileMode.CLAMP);
        Shader wash = new LinearGradient(x,y,x+width*.05f,y+height,
                new int[]{colors[0],colors[0]&0xffffff,colors[3]&0xffffff,colors[3]},
                new float[]{.04f,.43f,.50f,.95f},Shader.TileMode.CLAMP);
        return new ComposeShader(pigments,wash,PorterDuff.Mode.SRC_OVER);
    }

    static void bind(RuntimeShader shader, GlassStyle style) {
        shader.setFloatUniform("gradient", (float) style.gradient);
        shader.setFloatUniform("strength", style.tintStrength());
        shader.setFloatUniform("warmth",DayCycle.warmth(style.optics.cycle()));
        shader.setFloatUniform("finish", (float)style.optics.finish());
        shader.setFloatUniform("pattern", (float)style.optics.shape());
        if (style.ramp != null) shader.setFloatUniform("rampStops",RampField.coordinates(style.ramp));
        int[] stops = stops(style);
        for (int i = 0; i < stops.length; i++) {
            int rgb = stops[i];
            shader.setFloatUniform("tint" + i, ((rgb >>> 16) & 255) / 255f,
                    ((rgb >>> 8) & 255) / 255f, (rgb & 255) / 255f);
        }
    }

    // The keyboard and its floating preview share the same projected light.
    // Compute direction once per effect snapshot, never once per pixel.
    static void position(RuntimeShader shader, float x, float y) {
        shader.setFloatUniform("tilt",x,y);
        float dx = x / .22f, dy = y / .18f;
        float length = dx*dx + dy*dy;
        float scale = length > 1f ? 1f/(float)Math.sqrt(length) : 1f;
        shader.setFloatUniform("incident",dx*scale,dy*scale);
    }

    static final String FIELD = ShaderSources.PALETTE_FIELD;
}
