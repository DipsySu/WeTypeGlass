package io.github.wetypeglass;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RoundRectShape;

import java.util.List;

/** Studio-only colour samples. No changes to theme or provider columns. */
final class StudioPalette {
    private StudioPalette() {}

    static List<RecentColors.Pick> recent(Context context,boolean light) {
        return RecentColors.read(StudioPreferences.colors(context).getString(light ? "light" : "dark",""));
    }

    static void remember(Context context,StudioState state) {
        SharedPreferences prefs = StudioPreferences.colors(context);
        String key = state.light ? "light" : "dark";
        String previous = prefs.getString(key,"");
        String next = RecentColors.remember(previous,state.current());
        if (!next.equals(previous)) prefs.edit().putString(key,next).apply();
    }

    static void rememberBoth(Context context,ThemeSettings theme) {
        SharedPreferences prefs = StudioPreferences.colors(context);
        prefs.edit().putString("light",RecentColors.remember(prefs.getString("light",""),theme.light))
                .putString("dark",RecentColors.remember(prefs.getString("dark",""),theme.dark)).apply();
    }

    static void reset(Context context) { StudioPreferences.clearColors(context); }

    /** Fade from the neutral track into the selected palette. */
    static int[] ramp(StudioUi ui,GlassStyle s) {
        if (s.gradient == 0) return null;
        if (s.ramp != null) {
            int[] nodes = GradientPalette.nodeColors(s.ramp);
            float[] x = GradientPalette.nodePositions(s.ramp);
            // GradientDrawable places these samples uniformly. Integer-percent
            // stops, even neighbours only 1% apart, land at their true positions.
            int[] track = new int[101];
            for (int i=0;i<track.length;i++) {
                float t = i/100f;
                track[i] = RampField.mix(ui.track,RampField.sample(nodes,x,t),Math.min(1f,t*2f));
            }
            return track;
        }
        int[] stops = GradientPalette.stops(s);
        if (s.photo!=null) return new int[]{ui.track,blend(ui.track,stops[1]),stops[1],stops[2],stops[3]};
        return new int[]{ui.track,blend(ui.track,stops[1]),stops[1],stops[2]};
    }

    private static int blend(int a,int b) {
        return 0xff000000 | (((a & 0xfefefe) + (b & 0xfefefe)) >> 1);
    }

    // Use the keyboard's own colour field, without a capture or a second
    // implementation of the six shapes. Create these only when expanded.
    private static final String SAMPLE = """
            uniform float2 extent;
            uniform float daylight;
            const float shine = 1.0;
            float luma(float3 c) { return dot(c,float3(0.25,0.65,0.10)); }
            """ + GradientPalette.FIELD + """
            half4 main(float2 p) {
                return half4(backdropTint(p/extent),1.0);
            }
            """;

    static Drawable shape(StudioUi ui,GlassStyle style,int index) {
        float[] corners = new float[8];
        java.util.Arrays.fill(corners,ui.dp(13));
        ShapeDrawable art = new ShapeDrawable(new RoundRectShape(corners,null,null));
        try {
            RuntimeShader shader = new RuntimeShader(style.ramp == null ? SAMPLE : RampField.source(SAMPLE));
            shader.setFloatUniform("daylight",ui.light ? 1f : 0f);
            GlassStyle selected = style.withOptics(style.optics.withShape(index));
            GradientPalette.bind(shader,selected);
            GradientPalette.position(shader,0,0);
            art.setShaderFactory(new ShapeDrawable.ShaderFactory() {
                @Override public Shader resize(int width,int height) {
                    shader.setFloatUniform("extent",Math.max(1f,width),Math.max(1f,height));
                    GradientPalette.project(shader,selected.ramp,width,height);
                    return shader;
                }
            });
            return art;
        } catch (RuntimeException unsupported) {
            return MistArtwork.swatch(style.gradient,style,ui.dp(13));
        }
    }
}
