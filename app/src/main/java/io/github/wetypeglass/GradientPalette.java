package io.github.wetypeglass;

import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.PorterDuff;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/** Stable IDs shared by the settings swatches, preview and IME. */
final class GradientPalette {
    private GradientPalette() {}

    static final String[] NAMES = {
            "原色", "雾光", "香槟", "抹茶", "东京夜", "加州霞", "冰川", "紫藤", "自定义",
            "暮湾", "金箔", "泳池", "雾港", "蓝梦", "杏谷", "薄荷", "绯绒", "赭山", "暮灯"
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
            null, // 8 is always mixed from the two custom hues.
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
            {0xffeef5fa, 0xff69b4e0, 0xffc99754, 0xff0d131d}
    };

    /** The preset's stops, or the ones mixed from the user's two hues. */
    static int[] stops(GlassStyle style) {
        return style.gradient == GlassStyle.CUSTOM ? style.customStops() : COLORS[style.gradient];
    }

    /** Lightweight Canvas version of the painting field for tiles and software previews. */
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

    // Shared by the keyboard sheet and the key bubbles, so a bubble continues
    // the colour under it. The including shader declares daylight and luma().
    static final String FIELD = """
            uniform float gradient;
            uniform float strength;
            uniform float pattern;
            uniform float finish;
            uniform float warmth;
            uniform float2 tilt;
            uniform float2 incident;
            uniform float3 tint0;
            uniform float3 tint1;
            uniform float3 tint2;
            uniform float3 tint3;

            // Two short reflections share the palette and direction of the
            // glass. Work in premultiplied colour, under the original ink.
            float3 pressLight(float3 rgb, float alpha, float2 normal, float2 pos, float power) {
                if (gradient < 0.5 || strength <= 0.0 || shine <= 0.0 || power <= 0.0) return rgb;
                float2 light = float2(-0.78,-0.63) + 0.42*incident;
                float facing = dot(normal,light);
                float along = normal.y*pos.x + normal.x*pos.y;
                float streak = smoothstep(-0.52,0.72,along+0.16*power);
                float glint = smoothstep(0.04,0.92,abs(facing));
                float3 pigment = mix(tint2,tint1,smoothstep(-0.86,0.86,facing));
                float lo = min(pigment.r,min(pigment.g,pigment.b));
                float hi = max(pigment.r,max(pigment.g,pigment.b));
                float3 hue = (pigment-lo)/max(hi-lo,0.18);
                float3 ray = mix(float3(0.27),float3(1.0),hue);
                float amount = power * min(1.25,shine) * smoothstep(0.0,0.65,strength);
                amount *= (0.11+0.89*streak)*(0.26+0.74*glint);
                return mix(rgb,ray*alpha,min(0.88,amount*(0.64+0.12*dot(normal,incident))));
            }

            // Bend only the synthetic colour field. span is the sheet size
            // in design pixels, shared by the caps and the separate popup.
            float2 bentUV(float2 uv, float2 normal, float curve, float2 span) {
                float path = finish > 1.5 && finish < 3.5 ? 56.0 : 40.0;
                return clamp(uv - normal*(path*curve)/span,0.0,1.0);
            }

            // A broad window above the left corner and a smaller return
            // below the right. Vary along straight edges as well as arcs.
            float windowLight(float2 normal, float2 pos) {
                float along = normal.y*pos.x + normal.x*pos.y;
                float sweep = smoothstep(-0.84,0.96,along);
                float facing = dot(normal,float2(-0.51,-0.86));
                return (0.18+0.82*sweep)*(max(facing,0.0)+0.64*max(-facing,0.0));
            }

            // Apply the coating to glass only, before the original type and
            // selection are composited. No extra sampling of host content.
            float3 coated(float3 face, float alpha, float rim, float vertical) {
                if (finish < 0.5) return face;
                float amount = min(1.15,shine);
                if (finish < 1.5) {
                    float haze = mix(0.48,0.94,daylight);
                    return mix(face,float3(haze*alpha),0.17);
                }
                if (finish < 2.5) {
                    return mix(face, float3(alpha),0.32*amount*rim);
                }
                if (finish < 3.5) {
                    return mix(face,float3(0.68,0.93,1.0)*alpha,0.105+0.18*amount*rim);
                }
                if (finish < 4.5) {
                    float3 pearl = mix(float3(1.0,0.78,0.84),float3(0.75,0.89,1.0),vertical);
                    return mix(face,pearl*alpha,0.16+0.12*rim*amount);
                }
                return face*mix(0.69,0.86,daylight);
            }

            // Evaluate a continuous colour field in sheet coordinates. No texture,
            // screenshot, animation loop or per-key gradient repaints.
            float3 backdropTint(float2 uv) {
                // Drift the colour pools under the glass, anchored at each edge.
                // The bounded offset keeps the field smooth without clamped bands.
                uv -= tilt * (4.0 * uv * (1.0 - uv));
                float x = uv.x, y = uv.y;
                float3 c;
                float saturation;
                if (pattern > 0.5) {
                    // Shape is independent of the four colour stops. A zero choice
                    // preserves the original per-preset field (including its saturation).
                    float2 d = uv-float2(0.52,0.47);
                    if (pattern < 1.5) {
                        // Fog: a high luminous centre surrounded by a soft ellipse.
                        d.y += 0.14*d.x;
                        float haze = smoothstep(0.0,0.43,dot(d,d));
                        c = mix(mix(tint0,tint1,haze),mix(tint2,tint3,x),0.15+0.80*haze);
                    } else if (pattern < 2.5) {
                        // Aurora: two asymmetrical, curved curtains over a dark field.
                        float fold = x + 0.52*d.y*d.y - 0.34*y;
                        float veil = 1.0-smoothstep(0.02,0.30,abs(fold-0.29));
                        float lip = 1.0-smoothstep(0.0,0.105,abs(fold-0.51));
                        c = mix(mix(tint3,tint2,y),mix(tint1,tint0,y),0.88*veil);
                        c = mix(c,tint1,0.70*lip);
                    } else if (pattern < 3.5) {
                        // Horizon: warm light in a narrow gap between sky and ground.
                        float level = y-0.44+0.06*d.x;
                        c = mix(tint2,tint1,smoothstep(-0.50,0.02,level));
                        c = mix(c,tint3,smoothstep(0.0,0.48,level));
                        c = mix(c,tint0,0.78*(1.0-smoothstep(0.0,0.12,abs(level))));
                    } else if (pattern < 4.5) {
                        float2 a = uv-float2(0.17,0.23);
                        float2 b = uv-float2(0.76,0.72);
                        c = mix(tint1,tint2,smoothstep(0.0,1.0,x+0.2*y));
                        c = mix(c,tint3,1.0-smoothstep(0.0,0.31,dot(a,a)));
                        c = mix(c,tint0,1.0-smoothstep(0.0,0.24,dot(b,b)));
                    } else {
                        float beam = 0.72*x+0.53*y;
                        c = mix(tint3,tint2,smoothstep(0.12,0.95,beam));
                        c = mix(c,tint1,1.0-smoothstep(0.04,0.28,abs(beam-0.54)));
                        c = mix(c,tint0,1.0-smoothstep(0.0,0.13,abs(beam-0.52)));
                    }
                    saturation = 0.77;
                } else if (gradient > 8.5) {
                    // Two soft pools meet under the paper. Let the pale centre dip
                    // between them, then settle both sides into a common ink wash.
                    float across = smoothstep(0.17,0.83,x+0.09*(y-0.48));
                    float ridge = 4.0*across*(1.0-across);
                    float level = y+0.065*(x-0.5);
                    float3 pigment = mix(tint1,tint2,across);
                    c = mix(tint0,pigment,smoothstep(0.02,0.43,level-0.078*ridge));
                    c = mix(c,tint3,smoothstep(0.47,0.98,level+0.025*ridge));
                    saturation = 0.72;
                } else if (gradient < 1.5) {
                    // The overlapping teal, violet and amber folds of the original preview.
                    float3 sky = mix(tint0,tint3,smoothstep(0.08,1.05,x));
                    float3 wave = mix(tint1,tint2,smoothstep(0.04,0.85,x));
                    float crest = y + 0.46*(x-0.5)*(x-0.5);
                    c = mix(sky,wave,smoothstep(0.01,0.62,crest+0.30-0.62*x));
                    c = mix(c,mix(float3(0.094,0.239,0.349),tint2,x),smoothstep(0.40,1.06,crest));
                    saturation = 0.49;
                } else if (gradient < 3.5) {
                    // Soft diagonal ribbon of light, fading into the darker corner.
                    float t = 0.63*x + 0.48*y - 0.10*x*(1.0-y);
                    c = mix(tint1,tint0,smoothstep(0.01,0.34,t));
                    c = mix(c,tint2,smoothstep(0.30,0.76,t));
                    c = mix(c,tint3,smoothstep(0.61,1.10,t));
                    saturation = 1.12;
                } else if (gradient < 5.5) {
                    // Warm spill on the left and a cool shadow drifting across the horizon.
                    float t = y + 0.21*x;
                    c = mix(tint1,tint2,smoothstep(0.03,0.94,x+0.16*y));
                    c = mix(tint0,c,smoothstep(-0.08,0.58,t));
                    c = mix(c,tint3,smoothstep(0.47,1.10,t));
                    saturation = 0.55;
                } else {
                    // Feathered pools of colour, with light around the outside.
                    // The user's own gradient, preset 8, is drawn this way too.
                    float2 d = uv-float2(0.52,0.49);
                    d.y += 0.26*d.x;
                    c = mix(tint1,tint2,smoothstep(0.06,0.62,x));
                    c = mix(c,tint3,smoothstep(0.39,0.95,x+0.10*y));
                    c = mix(tint0,c,1.0-smoothstep(0.05,0.57,dot(d,d)));
                    saturation = 0.60;
                }
                // Hold background brightness in a readable range, even for palettes
                // that go from near-white to near-black. Preserve the original hues.
                c = clamp(c+warmth*float3(1.0,0.14,-0.92),0.0,1.0);
                float l = luma(c);
                float3 hue = (c-l)*saturation;
                float3 night = clamp(float3(0.028+0.26*l)+hue,0.025,0.55);
                // On a bright sheet the same hue offset reads weaker than at night,
                // so the light keyboard carries more of it over a slightly deeper base.
                float3 day = clamp(float3(0.63+0.32*l)+1.35*hue,0.45,1.0);
                return mix(night,day,daylight);
            }
            """;
}
