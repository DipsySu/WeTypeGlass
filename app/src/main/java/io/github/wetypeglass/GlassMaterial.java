package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

/** Only the IME's existing render node is the shader input. No bitmap or readback. */
final class GlassMaterial {
    private GlassMaterial() {}

    static RenderEffect create(int width, int height, int top, float radius, boolean blur, boolean light) {
        return create(width, height, top, radius, blur, light, GlassStyle.DEFAULT);
    }

    static RenderEffect create(int width, int height, int top, float radius, boolean blur,
                               boolean light, GlassStyle style) {
        RuntimeShader shader = new RuntimeShader(SOURCE);
        shader.setFloatUniform("size", (float) width, (float) (height - top));
        shader.setFloatUniform("origin", (float) top);
        shader.setFloatUniform("corner", radius);
        shader.setFloatUniform("frost", blur ? 1f : 0f);
        shader.setFloatUniform("daylight", light ? 1f : 0f);
        // Unit multipliers preserve the 1.5 material at the default slider positions.
        shader.setFloatUniform("transmission", style.transmission());
        shader.setFloatUniform("shine", style.shine / 50f);
        // keyBox is measured in design pixels at 3.5 px/dp, including in the preview.
        shader.setFloatUniform("keyRadius", style.roundness * 3.5f);
        shader.setFloatUniform("accentRgb", ((style.accent >>> 16) & 255) / 255f,
                ((style.accent >>> 8) & 255) / 255f, (style.accent & 255) / 255f);
        shader.setFloatUniform("gradient", (float) style.gradient);
        shader.setFloatUniform("strength", style.strength / 100f);
        int[] stops = GradientPalette.COLORS[style.gradient];
        for (int i = 0; i < stops.length; i++) {
            int rgb = stops[i];
            shader.setFloatUniform("tint" + i, ((rgb >>> 16) & 255) / 255f,
                    ((rgb >>> 8) & 255) / 255f, (rgb & 255) / 255f);
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "content");
    }

    // Use a smooth optical surface on verified portrait keycaps. All labels,
    // icons, animations and touch targets still belong to the original IME.
    // Unrecognised surfaces use the host silhouettes.
    static final String SOURCE = """
        uniform shader content;
        uniform float2 size;
        uniform float origin;
        uniform float corner;
        uniform float frost;
        uniform float daylight;
        uniform float transmission;
        uniform float shine;
        uniform float keyRadius;
        uniform float3 accentRgb;
        uniform float gradient;
        uniform float strength;
        uniform float3 tint0;
        uniform float3 tint1;
        uniform float3 tint2;
        uniform float3 tint3;

        float luma(float3 c) {
            return dot(c, float3(0.25, 0.65, 0.10));
        }
        // Evaluate a continuous colour field in sheet coordinates. No texture,
        // screenshot, animation loop or per-key gradient repaints.
        float3 backdropTint(float2 uv) {
            float x = uv.x, y = uv.y;
            float3 c;
            float saturation;
            if (gradient < 1.5) {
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
                float2 d = uv-float2(0.52,0.49);
                d.y += 0.26*d.x;
                c = mix(tint1,tint2,smoothstep(0.06,0.62,x));
                c = mix(c,tint3,smoothstep(0.39,0.95,x+0.10*y));
                c = mix(tint0,c,1.0-smoothstep(0.05,0.57,dot(d,d)));
                saturation = 0.60;
            }
            // Hold background brightness in a readable range, even for palettes
            // that go from near-white to near-black. Preserve the original hues.
            float l = luma(c);
            float3 hue = (c-l)*saturation;
            float3 night = clamp(float3(0.028+0.26*l)+hue,0.025,0.55);
            float3 day = clamp(float3(0.70+0.275*l)+0.72*hue,0.52,1.0);
            return mix(night,day,daylight);
        }

        float cap(float lum, float base, float night) {
            float normal = smoothstep(0.918, 0.969, lum);
            float special = smoothstep(0.60, 0.698, lum)
                          * (1.0 - smoothstep(0.758, 0.818, lum));
            float deep = smoothstep(base + 0.028, base + 0.13, lum);
            return mix(max(normal, special), deep, night);
        }
        float neutralInk(float3 c) {
            float spread = max(c.r,max(c.g,c.b))-min(c.r,min(c.g,c.b));
            // Neutral ink on a white cap never counts as a gap in the surface.
            return 1.0-smoothstep(0.006,0.019,spread);
        }
        float nearby(float2 p, float base, float night) {
            half4 v = content.eval(p);
            if (v.a < 0.1) return 0.0;
            float l = luma(float3(v.rgb));
            // Dark printing within a light key should not cast a specular rim.
            float printMask = (1.0-night) * max(neutralInk(float3(v.rgb)),
                                               1.0-smoothstep(0.56,0.69,l));
            return max(cap(l,base,night), printMask);
        }
        float greenLevel(float3 c) {
            return min(c.g - c.r, (c.g - c.b) * 2.4);
        }
        float greenAt(float2 p) {
            return greenLevel(float3(content.eval(p).rgb));
        }

        // Sample only the paint of caps and gaps. Coordinates below are in
        // the default portrait skin's 1272 x 1008 design space, not screen
        // coordinates. A changed row pitch or a different skin opts out.
        float3 swatch(float x, float y, float scale) {
            return float3(content.eval(float2(x,y)*scale+float2(0.0,origin)).rgb);
        }
        bool gap(float3 c) {
            if (abs(c.r-0.1255) < 0.021 && abs(c.b-c.r) < 0.012) return true;
            return c.r > 0.808 && c.r < 0.922 && c.b-c.r > 0.012 && c.b-c.r < 0.045;
        }
        // These are paint values from the two source skins, independent of
        // the target palette selected by the application.
        bool letterPaint(float r) {
            return r > 0.96 || abs(r-0.373) < 0.024;
        }
        bool modifierPaint(float r) {
            return abs(r-0.718) < 0.030 || abs(r-0.255) < 0.020;
        }
        bool toolPaint(float r) {
            return r > 0.96 || abs(r-0.239) < 0.018 || abs(r-0.302) < 0.018;
        }
        float portrait(float s) {
            if (abs(size.y/s-1008.0) > 2.0) return 0.0;
            float3 first = swatch(66.0,220.0,s);
            if (letterPaint(first.r) && gap(swatch(132.0,230.0,s))
                    && gap(swatch(56.0,410.0,s)) && letterPaint(swatch(120.0,409.0,s).r)
                    && gap(swatch(635.0,555.0,s)) && letterPaint(swatch(635.0,600.0,s).r))
                return 1.0;
            if (modifierPaint(first.r) && gap(swatch(236.0,250.0,s))
                    && gap(swatch(767.0,428.0,s)) && letterPaint(swatch(632.0,399.0,s).r)
                    && gap(swatch(635.0,734.0,s))) return 2.0;
            return 0.0;
        }

        // Return the centre and half extents of the nearest cap. The small
        // inset discards WeType's baked 3 px drop shadow and gives the rim
        // its own single, antialiased edge. Never move the original glyph.
        float4 keyBox(float2 u, float panel) {
            float x = u.x;
            if (panel > 1.5) {
                float y = u.y < 373.0 ? 284.0 : (u.y < 554.0 ? 463.0 :
                          (u.y < 736.0 ? 645.0 : 827.0));
                if (x < 236.0 && u.y < 736.0) return float4(120.5,464.5,104.5,259.0);
                if (x < 236.0 || x > 1034.0)
                    return float4(x < 236.0 ? 120.5 : 1150.5,y,104.5,78.0);
                return float4(635.5+266.0*floor((x-502.5)/266.0),y,121.5,78.0);
            }
            if (u.y < 371.0) {
                float col = clamp(floor((x-6.0)/126.0),0.0,9.0);
                return float4(69.0+126.0*col+min(col,1.0),280.0,52.5,74.0);
            }
            if (u.y < 557.0)
                return float4(131.0+126.0*clamp(floor((x-68.0)/126.0),0.0,8.0),
                              465.0,52.5,74.0);
            if (u.y < 744.0) {
                if (x < 185.0 || x > 1086.0)
                    return float4(x < 185.0 ? 91.5 : 1181.5,651.0,74.5,74.0);
                float col = clamp(floor((x-193.0)/126.0),0.0,6.0);
                return float4(256.0+126.0*col+min(col,2.0),651.0,52.5,74.0);
            }
            if (x < 194.0) return float4(100.5,837.0,83.5,74.0);
            if (x < 318.0) return float4(256.0,837.0,52.5,74.0);
            if (x < 444.0) return float4(381.0,837.0,52.5,74.0);
            if (x < 858.0) return float4(651.5,837.0,196.5,74.0);
            if (x < 999.0) return float4(928.5,837.0,60.5,74.0);
            return float4(1132.5,837.0,123.5,74.0);
        }

        // Signed distance to a rounded glass cap. A 3 px directional bevel
        // and a much wider, dimmer lower reflection share this one contour.
        // Normalise antialiasing in physical pixels, not design units.
        float4 lens(float2 d, float2 halfSize, float radius, float s,
                    float3 c, float3 paint, bool tool, float4 plate) {
            float2 a = abs(d)-halfSize+radius;
            float2 arc = max(a,float2(0.0));
            float len = length(arc);
            float depth = radius-len-min(max(a.x,a.y),0.0);
            if (daylight > 0.5 && depth < 1.0) {
                // A short contact shadow stays inside the adjacent half-gap.
                float falloff = smoothstep(-8.0,0.5,depth);
                float shadow = falloff*(0.012+0.021*smoothstep(-0.65,0.85,d.y/halfSize.y))
                             * (0.55 + 0.45*shine);
                plate = mix(plate,float4(0.14,0.17,0.21,1.0),shadow);
            }
            if (depth*s < -0.85) return plate;
            float shape = smoothstep(-0.82,0.82,depth*s);
            float normalY = arc.y/max(len,0.01);
            float height = d.y/halfSize.y;
            float lower = smoothstep(0.52,1.0,height);
            float rim = 1.0-smoothstep(1.55,3.55,depth);
            float shoulder = 1.0-smoothstep(0.0,14.0,depth);
            float bevel = 0.018*lower + shoulder*(0.009+0.019*lower)
                        + rim*(0.020 + normalY*normalY*(0.045+0.012*lower));
            float reflectance = 0.142 + 0.006*(1.0-height*height) + shine*bevel;
            float4 glass = mix(plate,float4(1.0),reflectance);
            float paper = luma(paint);
            if (daylight > 0.5) {
                // Cool pearl modifiers against warmer, translucent white caps.
                bool white = tool || letterPaint(paint.r);
                float4 surface = white ? float4(1.0)
                                    : float4(0.744,0.766,0.786,1.0);
                glass = mix(plate,surface,white ? 0.885 : 0.805);
                // White key faces have little headroom. Add contrast just
                // inside the bevel for reflections above the default level.
                float shade = 0.052*max(shine-1.0,0.0)*shoulder*(1.0-rim);
                glass.rgb *= 1.0-shade;
                glass = mix(glass,float4(1.0),shine*(0.103*rim+0.025*shoulder));
            }
            // A tighter radius reveals the host key's old corner. It holds
            // gutter/shadow paint, not ink, so extend the key surface there.
            if (!tool && radius < 20.0 && min(halfSize.x-abs(d.x),halfSize.y-abs(d.y)) < 10.0
                    && max(halfSize.x-abs(d.x),halfSize.y-abs(d.y)) < 19.0) c = paint;
            float ink;
            if (tool && greenLevel(c) > 0.002) {
                // Recover the logo's edge independently of the toolbar fill.
                ink = clamp((c.g-c.r)/0.647,0.0,1.0);
                glass = mix(glass,float4(0.137,0.784,0.569,1.0),ink);
            } else if (greenLevel(paint) > 0.25) {
                // White lettering antialiased onto the action key.
                ink = 1.0-clamp((c.g-c.r)/max(paint.g-paint.r,0.01),0.0,1.0);
                float3 blue = mix(float3(0.262,0.540,0.970),float3(0.0,0.516,1.0),daylight);
                glass = mix(float4(blue,1.0),float4(1.0),max(ink,shine*0.044*rim));
            } else {
                float lum = luma(c);
                if (paper < 0.48) {
                    // The night skin paints light strokes on two different
                    // greys. Measure coverage relative to the actual cap.
                    float bright = tool ? 0.620 : 0.937;
                    if (halfSize.x > 180.0) bright = 0.561;
                    ink = clamp((lum-paper)/(bright-paper),0.0,1.0);
                    if (abs(halfSize.x-60.5) < 0.5) ink = min(1.0,ink*2.1);
                    // Muted Send must still look disabled. Keep full white
                    // legends unchanged when the action becomes available.
                    if (halfSize.x > 120.0 && halfSize.x < 125.0 && paper < 0.30)
                        ink = min(1.0,min(ink*2.4,0.44)+max(0.0,ink-0.22)*0.72);
                } else {
                    float dark = tool ? 0.495 : (paper < 0.84 ? 0.072 : 0.098);
                    ink = clamp((paper-lum)/max(paper-dark,0.1),0.0,1.0);
                }
                if (!tool && paper > 0.92) {
                    if (halfSize.x > 180.0)
                        ink = clamp((paper-lum)/0.304,0.0,1.0);
                    else if (abs(halfSize.x-60.5) < 0.5)
                        ink = min(1.0,ink*2.18);
                    else ink += 0.10*ink*(1.0-ink);
                }
                // Retain saturated accents such as a highlighted Shift icon.
                float colour = max(c.r,max(c.g,c.b))-min(c.r,min(c.g,c.b));
                float3 label = mix(float3(mix(0.929,0.098,daylight)),c,smoothstep(0.073,0.22,colour));
                glass = mix(glass,float4(label,1.0),ink);
            }
            return mix(plate,glass,shape);
        }
        // The first suggestion has a selected tile, unlike the toolbar.
        // Use two samples of its outside margin, never the characters. The
        // paint coverage can then be reconstructed from the green channel
        // excess instead of putting a bright edge around each glyph.
        float4 suggestion(float2 q, float3 c, float lum, float night, float4 sheet) {
            float row = clamp(size.x * 0.159, size.y * 0.16, size.y * 0.27);
            if (q.y >= row || q.y < row*0.29) return sheet;
            float sampleY = origin + row*0.61;
            float bg = luma(float3(content.eval(float2(size.x*0.003, sampleY)).rgb));
            float tile = luma(float3(content.eval(float2(size.x*0.023, sampleY)).rgb));
            if (abs(tile-bg) < 0.036) return sheet;

            float excess = min(c.g-c.r,(c.g-c.b)*2.40);
            float teal = c.b-c.r;
            float color = max(c.r,max(c.g,c.b))-min(c.r,min(c.g,c.b));
            bool tint = excess > 0.004 && teal > 0.0 && teal < 1.25*(c.g-c.r);
            if (!tint && color > 0.05) return sheet;
            float chip = clamp((lum-bg)/(tile-bg),0.0,1.0);
            // Leave unselected legends alone, including dark-theme white text.
            if (!tint && ((night < 0.5 && lum < 0.76) ||
                          (night > 0.5 && lum > tile+0.06))) return sheet;

            // One continuous compositing pass for the fill and all edges of
            // the glyph. Premultiplication keeps antialiasing on glass clean.
            float t = clamp((q.y/row-0.33)/0.60,0.0,1.0);
            float opacity = 1.0 - 0.085*frost*transmission;
            float3 charcoal = mix(float3(0.198,0.219,0.251),
                                  float3(0.170,0.186,0.213),t);
            charcoal = mix(charcoal,float3(1.0),daylight);
            float4 backing = float4(charcoal*opacity,opacity);
            float coverage = tint ? clamp((excess-0.005)/mix(0.485,0.46,night),0.0,1.0) : 0.0;
            float4 accent = float4(accentRgb,1.0);
            return mix(sheet,mix(backing,accent,coverage),tint ? 1.0 : chip);
        }
        half4 main(float2 p) {
            half4 inputColor = content.eval(p);
            float2 q = p - float2(0.0, origin);
            if (q.y < 0.0 || inputColor.a < 0.012) return inputColor;
            float2 uv = q / size;
            float scale = clamp(size.x / 1272.0, 0.5, 2.0);
            float2 u = q/scale;
            float3 c = float3(inputColor.rgb) / max(float(inputColor.a), 0.001);
            float lum = luma(c);
            float chroma = max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b));
            // A point in the outer gutter identifies the host palette.
            float2 gutter = float2(0.004 * size.x, origin + 0.36 * size.y);
            float base = luma(float3(content.eval(gutter).rgb));
            float night = 1.0 - smoothstep(0.43, 0.60, base);
            float day = daylight;
            float panel = portrait(scale);
            // Only the empty toolbar has clearance for large top corners.
            // Pin the blur region to the safe radius even as the row changes.
            bool toolbar = panel == 1.0 && u.y < 196.0
                    && toolPaint(swatch(96.0,58.0,scale).r) && gap(swatch(169.0,101.0,scale))
                    && toolPaint(swatch(1017.0,64.0,scale).r);
            float radius = toolbar ? 74.0*scale : corner;
            float2 edge = float2(min(q.x, size.x-q.x), q.y);
            float2 a = float2(radius)-edge;
            float dist = length(max(a,float2(0.0))) + min(max(a.x,a.y),0.0) - radius;
            float cover = (1.0-smoothstep(-0.75,0.75,dist))*float(inputColor.a);
            if (cover < 0.001) return half4(0.0);
            // Use the real compositor backdrop. The low-saturation tint keeps
            // a warm wallpaper warm and a blue wallpaper blue.
            float3 fallback = mix(float3(0.165,0.223,0.280),float3(0.226,0.174,0.154),
                                  smoothstep(0.02,0.93,uv.x));
            fallback += float3(0.035,0.036,0.005)*uv.y*(1.0-uv.x);
            float3 sheet = mix(fallback,float3(0.060,0.062,0.064),frost);
            float3 pearl = mix(float3(0.886,0.895,0.908),float3(0.849,0.860,0.877),frost);
            sheet = mix(sheet,pearl,day);
            float alpha = 1.0 - mix(0.435,0.26,day)*frost*transmission;
            float ring = smoothstep(-4.0*scale,-1.0*scale,dist);
            float4 plate = float4(sheet*alpha,alpha);
            if (gradient > 0.5 && strength > 0.0) {
                // Blend the tint below the lenses. Keep some of the actual app
                // visible at full strength and preserve an opaque fallback.
                float opacity = mix(alpha,1.0,0.70);
                plate = mix(plate,float4(backdropTint(uv)*opacity,opacity),strength);
            }
            plate = mix(plate,float4(1.0),0.085*ring*shine);
            if (panel > 0.5 && u.y >= 196.0) {
                float4 box = keyBox(u,panel);
                float sampleY = box.y-box.w+14.0;
                float3 paint = swatch(box.x,sampleY,scale);
                // Check both gutters of this specific cap before using it.
                // A different bottom row, popup or pressed skin falls back.
                bool plain = letterPaint(paint.r) || modifierPaint(paint.r)
                          || greenLevel(paint) > 0.25;
                if (plain && gap(swatch(box.x-box.z-9.0,box.y,scale))
                          && gap(swatch(box.x+box.z+9.0,box.y,scale))) {
                    return half4(lens(u-box.xy,box.zw,keyRadius,scale,c,paint,false,plate)*cover);
                }
            }
            if (toolbar) {
                float x = 252.5+153.0*floor((u.x-176.0)/153.0);
                if (u.x < 176.0) x = 95.0;
                if (u.x > 1094.0) x = 1177.5;
                float3 paint = swatch(x,59.0,scale);
                if (toolPaint(paint.r))
                    return half4(lens(u-float2(x,101.0),float2(52.0),52.0,
                                      scale,c,paint,true,plate)*cover);
            }

            // General path for the suggestion strip and unrecognised panels.
            float neutral = neutralInk(c);
            float face = max(cap(lum,base,night),neutral*(1.0-night)*step(0.19,uv.y));
            // Secondary legends (e.g. the space-bar mic) are neutral grey.
            // Modifier key fills have a similar brightness but a cool tint.
            float lightInk = mix(1.0 - smoothstep(0.25,0.705,lum),
                                 clamp((0.985-lum)*1.145,0.0,1.0),neutral);
            lightInk += 0.20*lightInk*(1.0-lightInk);
            if (uv.y < 0.19 && chroma < 0.068 && night < 0.1) {
                // Text on the suggestion strip has no keycap and casts no rim.
                float strip = luma(float3(content.eval(float2(0.003*size.x,p.y)).rgb));
                lightInk = clamp((strip-lum)/max(0.35,strip-0.095),0.0,1.0);
                face *= smoothstep(strip,strip+0.062,lum);
            }
            float ink = mix(lightInk,
                            smoothstep(max(0.37, base + 0.20), 0.79, lum), night);
            if (night > 0.9 && uv.y < 0.19 && chroma < 0.068) {
                // The dark header has light lettering directly on the plate.
                ink = clamp((lum-base)/max(0.35,0.91-base),0.0,1.0);
                face = 0.0;
            }
            float2 d = float2(1.65, 2.3) * scale;
            float upper = nearby(p - d, base, night);
            float lower = nearby(p + d, base, night);
            float edgeGlow = 0.072*(1.0-upper) + 0.082*(1.0-lower);
            float glass = face*(0.148 + shine*edgeGlow);
            float3 rgb = mix(plate.rgb,float3(1.0),glass);
            alpha = mix(plate.a,1.0,glass);
            if (day > 0.0) {
                float modifier = smoothstep(0.025,0.048,chroma)*(1.0-smoothstep(0.75,0.84,lum));
                float3 pearlKey = mix(float3(1.0),float3(0.744,0.766,0.786),modifier);
                pearlKey = clamp(pearlKey+(shine-1.0)*edgeGlow,0.0,1.0);
                rgb = mix(rgb,mix(plate.rgb,pearlKey,0.87*face),day);
                alpha = mix(alpha,mix(plate.a,1.0,0.87*face),day);
            }
            rgb = mix(rgb, float3(mix(0.942,0.098,day)), ink);
            alpha = mix(alpha, 1.0, ink);

            // Preserve artwork, including the green toolbar logo.
            float colorWeight = smoothstep(0.065,0.15,chroma);
            float green = greenLevel(c);
            float action = step(0.675, uv.x) * step(0.69, uv.y);
            float greenFace = action * smoothstep(0.025,0.115,green);
            float whiteLabel = 0.0;
            // A bounding box alone would also match the edges of adjacent
            // white keys. Require the actual green fill near a light glyph.
            if (action > 0.5 && lum > 0.925 && green < 0.115) {
                float reach = clamp(10.0 * scale, 5.5, 12.0);
                float2 dx = float2(reach, 0.0);
                float2 dy = float2(0.0, reach);
                float nearGreen = max(max(greenAt(p+dx),greenAt(p-dx)),
                                      max(greenAt(p+dy),greenAt(p-dy)));
                whiteLabel = smoothstep(0.12,0.24,nearGreen);
            }
            float3 blue = mix(float3(0.26,0.54,0.976),float3(1.0),
                              1.0 - smoothstep(0.0,0.30,green));
            float3 artwork = mix(c, blue, greenFace);
            float mark = max(colorWeight, max(greenFace,whiteLabel));
            rgb = mix(rgb,artwork,mark);
            alpha = mix(alpha,1.0,mark);
            float4 painted = suggestion(q,c,lum,night,float4(rgb,alpha));
            return half4(painted * cover);
        }
        """;
}
