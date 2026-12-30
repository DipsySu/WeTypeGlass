package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

/** Shade the host's own silhouette, text and selection without redrawing any keys. */
final class KeyBubbleMaterial {
    private final RuntimeShader shader = new RuntimeShader(SOURCE);

    private float lastTiltX = Float.NaN, lastTiltY;

    KeyBubbleMaterial(boolean light, GlassStyle style) {
        configure(light,style);
    }

    void configure(boolean light, GlassStyle style) {
        shader.setFloatUniform("daylight", light ? 1f : 0f);
        shader.setFloatUniform("transmission", style.transmission());
        shader.setFloatUniform("shine", style.edgeLight());
        shader.setFloatUniform("accentRgb", ((style.accent >>> 16) & 255) / 255f,
                ((style.accent >>> 8) & 255) / 255f, (style.accent & 255) / 255f);
        GradientPalette.bind(shader, style);
    }

    // Only geometry changes between keys. The effect snapshots the sheet coordinates.
    void layout(int width,int height,float x,float y,float sheetWidth,float sheetHeight) {
        shader.setFloatUniform("size", (float)width, (float)height);
        shader.setFloatUniform("sheet", x, y, Math.max(1f, sheetWidth), Math.max(1f, sheetHeight));
    }

    RenderEffect effect(float depth, float tiltX, float tiltY) {
        shader.setFloatUniform("push",depth);
        if (lastTiltX != tiltX || lastTiltY != tiltY) {
            GradientPalette.position(shader,tiltX,tiltY);
            lastTiltX = tiltX;
            lastTiltY = tiltY;
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "content");
    }

    // The next session always lays out the bubble again. Forget its key and
    // the phone's orientation as soon as the current keyboard goes away.
    void resetMotion() {
        layout(1,1,0,0,1,1);
        shader.setFloatUniform("push",0f);
        GradientPalette.position(shader,0f,0f);
        lastTiltX = lastTiltY = 0f;
    }

    private static final String SOURCE = """
        uniform shader content;
        uniform float2 size;
        uniform float daylight;
        uniform float transmission;
        uniform float shine;
        uniform float push;
        uniform float3 accentRgb;
        uniform float4 sheet;

        float luma(float3 c) {
            return dot(c, float3(0.25, 0.65, 0.10));
        }
        """ + GradientPalette.FIELD + """
        float coverage(float2 p) {
            if (min(p.x,p.y) < 0.0 || max(p.x-size.x,p.y-size.y) >= 0.0) return 0.0;
            return float(content.eval(p).a);
        }
        float greenLevel(half4 v) {
            return max(0.0, min(float(v.g-v.r), float(v.g-v.b)*3.1));
        }
        float green(float2 p) {
            return greenLevel(content.eval(p));
        }
        half4 main(float2 at) {
            float scale = clamp(size.y/344.0,0.35,3.0);
            float2 p = at;
            if (push > 0.0) {
                // The host covers the entire cap with the stem. Compress the
                // stem towards its foot, keeping the glyph on whole pixels
                // and the bottom rim inside the original view.
                float stem = smoothstep(0.42,0.98,at.y/size.y);
                p.y -= floor(16.0*scale*push+0.5)*(1.0-stem);
                // Pull the sides in along the stem, away from the label.
                float neck = smoothstep(0.44,0.68,at.y/size.y)*(1.0-smoothstep(0.80,0.97,at.y/size.y));
                p.x += (at.x-0.5*size.x)*0.13*neck*push;
                if (p.y < 0.0 || p.x < 0.0 || p.x >= size.x) return half4(0.0);
            }
            half4 pixel = content.eval(p);
            if (pixel.a < 0.004) return pixel;
            float3 c = float3(pixel.rgb) / float(pixel.a);
            // The top margin of either bubble is blank, including while sliding.
            // Source skin and the session's target palette are independent.
            float paper = float(content.eval(size * float2(0.5,0.032)).r);
            float lum = dot(c, float3(0.25,0.65,0.10));
            float ink = paper < 0.6 ? (lum-paper)/max(0.93-paper,0.1)
                                   : (paper-lum)/max(paper-0.10,0.1);
            ink = clamp(ink,0.0,1.0);

            // Reconstruct the selection tile and its white lettering separately.
            // White ink can be identical to a light bubble's unprinted surface.
            float2 d = float2(scale*13.0,0.0);
            float tint = greenLevel(pixel);
            float tile = clamp(tint/0.647,0.0,1.0);
            float white = 0.0;
            if (tile < 1.0 && lum > 0.5) {
                float left = green(p-d), right = green(p+d);
                float up = green(p-d.yx), down = green(p+d.yx);
                // On charcoal, a bright stroke beside green is selected ink.
                // A curved letter can cover opposite samples on every axis.
                float inside = max(max(left,right),max(up,down));
                if (paper > 0.6) {
                    // On white require green on both sides to exclude the margin.
                    // The top and bottom insets of a 4.0.2 symbol tile remain
                    // coloured at stroke junctions such as the tail of Q.
                    inside = max(min(left,right),min(up,down));
                    if (p.y > size.y*0.125 && p.y < size.y*0.38) {
                        float above = green(float2(p.x,size.y*0.125));
                        float below = green(float2(p.x,size.y*0.38));
                        inside = max(inside,min(above,below));
                    }
                    float2 diag = float2(d.x,d.x);
                    inside = max(inside,min(green(p-diag),green(p+diag)));
                } else {
                    // Exclude antialiased green merging into the charcoal edge.
                    inside *= smoothstep(0.765,0.786,c.g);
                }
                white = (1.0-tile)*smoothstep(0.15,0.42,inside);
                tile += white;
            }

            // A thin specular rim follows the original shoulders and stem.
            float2 stepPx = float2(2.6*scale,0.0);
            float top = 1.0 - coverage(p-stepPx.yx);
            float left = coverage(p-stepPx), right = coverage(p+stepPx);
            float side = 1.0 - min(left,right);
            float bottom = 1.0 - coverage(p+stepPx.yx);
            float shoulder = (1.0-top)*(1.0-coverage(p-3.0*stepPx.yx));
            float t = clamp(p.y/size.y,0.0,1.0);
            float2 n = float2(left-right,bottom-top);
            n /= max(1.0,length(n));
            float rimLight = windowLight(n,p/size*2.0-1.0);
            float3 dark = mix(float3(0.305,0.316,0.338),float3(0.205,0.212,0.226),t);
            float3 pearl = mix(float3(0.997,0.999,1.0),float3(0.900,0.924,0.955),t);
            float3 face = mix(dark,pearl,daylight);
            if (gradient > 0.5 && strength > 0.0) {
                // Neutral grey looks hard on a tinted sheet. Continue the colour
                // under the bubble, lifted to the brightness of a keycap.
                float2 uv = clamp((sheet.xy+p)/sheet.zw,0.0,1.0);
                uv = bentUV(uv,n,0.75-0.25*push,sheet.zw/scale);
                float3 glass = mix(backdropTint(uv),float3(1.0),mix(0.20,0.74,daylight));
                glass *= mix(1.0,mix(0.74,0.93,daylight),t);
                face = mix(face,glass,strength);
            }
            float reflection = 0.065*max(side,max(top,bottom))+0.935*rimLight;
            face = coated(face,1.0,reflection,t);
            float glint = shine*0.38*reflection;
            float edgeLight = dot(incident,n);
            float edgePower = min(1.25,shine);
            face *= 1.0+min(edgeLight,0.0)*edgePower*0.22;
            glint += max(edgeLight,0.0)*edgePower*(0.42+0.10*push);
            float2 bevelNormal = n;
            float bevel = max(max(top,bottom),side);
            if (push > 0.0) {
                float stem = smoothstep(0.45,0.80,t);
                float lip = 1.0-coverage(p+stepPx.yx*3.0);
                float arc = 1.0-smoothstep(0.0,0.25,abs(t-(0.22+0.52*push)));
                float innerLeft = coverage(p-stepPx*2.5);
                float innerRight = coverage(p+stepPx*2.5);
                float rim = 1.0-min(innerLeft,innerRight);
                // Extend a softer return onto the shoulder using the same
                // samples as the white glint. Keep the centre transparent to it.
                if (bevel < 0.01) {
                    bevelNormal = float2(innerLeft-innerRight,lip-shoulder);
                    bevelNormal /= max(1.0,length(bevelNormal));
                    bevel = 0.34*max(rim,max(shoulder,lip));
                }
                face *= 1.0-push*(0.038+stem*mix(0.29,0.15,daylight));
                glint += push*shine*(0.20*stem*lip+0.20*arc*rim+0.15*bottom+0.10*top);
            }
            face = mix(face,float3(1.0),clamp(glint,0.0,1.0));
            if (push > 0.0 && bevel > 0.0)
                face = pressLight(face,1.0,bevelNormal,p/size*2.0-1.0,push*bevel);
            face *= 1.0 - daylight*shine*(0.039*shoulder + (0.055*side + 0.086*bottom)*(1.0-rimLight));
            // The keyboard immediately behind the bubble still has labels.
            // Keep transmission low enough that they never compete with the preview.
            float opacity = 1.0 - min(0.020,0.010*transmission);
            float4 result = float4(face*opacity,opacity);
            float3 label = float3(mix(0.96,0.095,daylight));
            result = mix(result,float4(label,1.0),ink);
            result = mix(result,float4(accentRgb,1.0),tile);
            result = mix(result,float4(1.0),white);
            return half4(result*float(pixel.a));
        }
        """;
}
