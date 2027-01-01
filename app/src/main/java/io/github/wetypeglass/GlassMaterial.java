package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

/** Only the IME's existing render node is the shader input. No bitmap or readback. */
final class GlassMaterial {
    private final RuntimeShader shader = new RuntimeShader(SOURCE);

    private float lastX = Float.NaN, lastY, lastDepth, lastTiltX = Float.NaN, lastTiltY;
    private float lastGlowX = Float.NaN, lastGlowY, lastGlow;
    private float lastJaw = Float.NaN, lastTurn, lastTravel, lastGone;
    private int width, height, top;
    private float radius;
    private boolean blur, light, backspaceIcon;
    private GlassStyle style;
    private RenderEffect rest, unpressed;

    GlassMaterial() {}

    static RenderEffect create(int width, int height, int top, float radius, boolean blur, boolean light) {
        return create(width, height, top, radius, blur, light, GlassStyle.DEFAULT);
    }

    static RenderEffect create(int width, int height, int top, float radius, boolean blur,
                               boolean light, GlassStyle style) {
        return prepare(width,height,top,radius,blur,light,style).effect(null,
                style.optics.horizontal(0),style.optics.vertical(0));
    }

    static GlassMaterial prepare(int width, int height, int top, float radius, boolean blur,
                                 boolean light, GlassStyle style) {
        GlassMaterial material = new GlassMaterial();
        material.configure(width,height,top,radius,blur,light,style);
        return material;
    }

    // One resting snapshot, independent of the IME window and the last press.
    // A RenderEffect snapshots uniforms, not the contents of the host view.
    RenderEffect resting(int width,int height,int top,float radius,boolean blur,boolean light,GlassStyle style) {
        return resting(width,height,top,radius,blur,light,style,false);
    }

    RenderEffect resting(int width,int height,int top,float radius,boolean blur,boolean light,
                         GlassStyle style,boolean icon) {
        if (rest != null && this.width == width && this.height == height && this.top == top
                && this.radius == radius && this.blur == blur && this.light == light
                && backspaceIcon == icon && style.equals(this.style)) return rest;
        configure(width,height,top,radius,blur,light,style,icon);
        this.width = width;
        this.height = height;
        this.top = top;
        this.radius = radius;
        this.blur = blur;
        this.light = light;
        this.style = style;
        rest = effect(null,style.optics.horizontal(0),style.optics.vertical(0));
        return rest;
    }

    // Slider edits only change uniforms. Keep the compiled program for this view.
    void configure(int width,int height,int top,float radius,boolean blur,boolean light,GlassStyle style) {
        configure(width,height,top,radius,blur,light,style,false);
    }

    void configure(int width,int height,int top,float radius,boolean blur,boolean light,
                   GlassStyle style,boolean icon) {
        rest = unpressed = null;
        backspaceIcon = icon;
        setPose(null);
        shader.setFloatUniform("backspaceIcon", icon ? 1f : 0f);
        shader.setFloatUniform("size", (float) width, (float) (height - top));
        shader.setFloatUniform("origin", (float) top);
        shader.setFloatUniform("corner", radius);
        shader.setFloatUniform("frost", blur ? 1f : 0f);
        shader.setFloatUniform("daylight", light ? 1f : 0f);
        // Unit multipliers preserve the 1.5 material at the default slider positions.
        shader.setFloatUniform("transmission", style.transmission());
        shader.setFloatUniform("shine", style.edgeLight());
        // keyBox is measured in design pixels at 3.5 px/dp, including in the preview.
        shader.setFloatUniform("keyRadius", style.roundness * 3.5f);
        shader.setFloatUniform("accentRgb", ((style.accent >>> 16) & 255) / 255f,
                ((style.accent >>> 8) & 255) / 255f, (style.accent & 255) / 255f);
        GradientPalette.bind(shader, style);
    }

    // RenderEffect snapshots the uniforms. Press and drift share one snapshot,
    // without rebuilding the backdrop or its geometry.
    RenderEffect effect(PressMotion motion, float tiltX, float tiltY) {
        return effect(motion,tiltX,tiltY,null);
    }

    RenderEffect effect(PressMotion motion, float tiltX, float tiltY, BackspaceMotion pose) {
        boolean pressed = motion != null && motion.active();
        boolean moving = backspaceIcon && pose != null && pose.visible();
        boolean active = pressed || moving;
        setPress(pressed ? motion : null);
        setPose(moving ? pose : null);
        position(tiltX,tiltY);
        // The panel can interrupt a press while gravity holds the sheet at
        // an angle. Restore the uniform snapshot from before that press.
        // Never cache a key position or the host's rendered pixels.
        if (!active && unpressed != null) return unpressed;
        RenderEffect effect = RenderEffect.createRuntimeShaderEffect(shader, "content");
        if (!active) unpressed = effect;
        return effect;
    }

    void resetMotion() {
        unpressed = null;
        setPose(null);
        setPress(null);
        position(0f,0f);
    }

    void setPose(BackspaceMotion pose) {
        float jaw = pose == null ? 0f : pose.jaw, turn = pose == null ? 0f : pose.turn;
        float travel = pose == null ? 0f : pose.travel, gone = pose == null ? 0f : pose.gone;
        if (lastJaw == jaw && lastTurn == turn && lastTravel == travel && lastGone == gone) return;
        shader.setFloatUniform("backspacePose",jaw,turn,travel,gone);
        lastJaw = jaw;
        lastTurn = turn;
        lastTravel = travel;
        lastGone = gone;
    }

    private void position(float tiltX,float tiltY) {
        if (lastTiltX != tiltX || lastTiltY != tiltY) {
            unpressed = null;
            GradientPalette.position(shader,tiltX,tiltY);
            lastTiltX = tiltX;
            lastTiltY = tiltY;
        }
    }

    // Drop transient coordinates even when the caller reuses a resting snapshot.
    void setPress(PressMotion motion) {
        float x = motion == null ? 0f : motion.x, y = motion == null ? 0f : motion.y;
        float depth = motion == null ? 0f : motion.depth;
        if (lastX != x || lastY != y || lastDepth != depth) {
            shader.setFloatUniform("press", x, y, depth);
            lastX = x;
            lastY = y;
            lastDepth = depth;
        }
        float gx = motion == null ? 0f : motion.glowX, gy = motion == null ? 0f : motion.glowY;
        float glow = motion == null ? 0f : motion.glow;
        if (lastGlowX != gx || lastGlowY != gy || lastGlow != glow) {
            shader.setFloatUniform("afterglow",gx,gy,glow);
            lastGlowX = gx;
            lastGlowY = gy;
            lastGlow = glow;
        }
    }

    // Only the optional backspace legend changes. All input stays with the IME.
    static final String SOURCE = String.join("", """
        uniform shader content;
        uniform float2 size;
        uniform float origin;
        uniform float corner;
        uniform float frost;
        uniform float daylight;
        uniform float backspaceIcon;
        uniform float4 backspacePose;
        uniform float transmission;
        uniform float shine;
        uniform float keyRadius;
        uniform float3 accentRgb;
        uniform float3 press;
        uniform float3 afterglow;

        // Half the width of a toolbar button where toolCentre crosses it.
        const float TOOL_CHORD = 30.56;

        float luma(float3 c) {
            return dot(c, float3(0.25, 0.65, 0.10));
        }
        """, GradientPalette.FIELD, """

        // A light modifier key over a gradient takes the colour of the sheet
        // under it, a step deeper.
        float3 tinted(float3 pearl, float4 plate, float amount) {
            float3 under = plate.rgb/max(plate.a,0.01);
            return mix(pearl,mix(under*0.84,float3(1.0),0.10),amount);
        }

        // Premultiplied RGB is what will be visible over pure black. Keep
        // enough light for black ink, with room for a step up to the sheet.
        const float MIN_FACE = 0.465;
        const float MIN_SHEET = MIN_FACE + 0.055;

        // Match the sheet's alpha so the step survives a change of page.
        // Remove the white that the old opacity hid, down to the ink limit.
        float4 seeThrough(float4 key, float4 plate, float amount) {
            float extra = max(key.a-plate.a,0.0)*amount*smoothstep(0.0,0.10,strength);
            float hidden = min(extra,max(luma(key.rgb)-MIN_FACE,0.0));
            return float4(clamp(key.rgb-hidden,0.0,key.a-extra),key.a-extra);
        }

        // Leave the default slider position alone. Darken the print before
        // the cap reaches its minimum, including at low gradient strengths.
        float modifierInk() {
            return frost*smoothstep(1.0,1.36,transmission)*smoothstep(0.0,0.08,strength);
        }
        bool gap(float3 c) {
            if (abs(c.r-0.1255) < 0.021 && abs(c.b-c.r) < 0.012) return true;
            return c.r > 0.808 && c.r < 0.922 && c.b-c.r > 0.012 && c.b-c.r < 0.045;
        }
        float hostBase(bool toolPage) {
            float2 offset = float2(0.0,origin);
            // The grid can cover several row gaps in the same frame. Its
            // top margin stays outside the moving cards. Trust it only if
            // both ends show the same opaque paint from a known host skin.
            if (toolPage) {
                half4 first = content.eval(offset+size*float2(0.08,0.02));
                half4 last = content.eval(offset+size*float2(0.92,0.02));
                float3 paint = float3(first.rgb);
                if (min(first.a,last.a) > 0.995 && gap(paint)
                        && abs(paint.g-paint.r) < 0.012
                        && all(lessThan(abs(paint-float3(last.rgb)),float3(0.006))))
                    return luma(paint);
            }
            // Other layouts and obscured margins keep the three-gap median.
            half4 top = content.eval(offset+size*float2(0.50,0.215));
            half4 left = content.eval(offset+size*float2(0.004,0.505));
            half4 right = content.eval(offset+size*float2(0.996,0.815));
            float a = luma(float3(top.rgb))/max(float(top.a),0.001);
            float b = left.a < 0.5 ? a : luma(float3(left.rgb))/float(left.a);
            float c = right.a < 0.5 ? a : luma(float3(right.rgb))/float(right.a);
            return clamp(a,min(b,c),max(b,c));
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
        // the default portrait skin's design space, 1272 wide and measured
        // from the top, not screen coordinates. A changed row pitch or a
        // different skin opts out.
        float3 swatch(float x, float y, float scale) {
            return float3(content.eval(float2(x,y)*scale+float2(0.0,origin)).rgb);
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
        // The middle of the toolbar scrolls freely between x = 200 and 1077.
        // Return the centre of one of its buttons, or a negative value.
        // Every pixel walks the same samples, so all lenses agree on it.
        float toolCentre(float s) {
            // WeType inserts Undo at the leading edge and springs its size
            // from 30% to 110%. Measure one pitch further along when that
            // neighbouring button is present. Short rows can still use slot 1.
            float x = toolPaint(swatch(405.5,59.0,s).r) ? 359.0 : 206.0;
            float stop = x+168.0;
            bool inside = toolPaint(swatch(x,59.0,s).r);
            for (int i = 0; i < 28; i++) {
                bool next = toolPaint(swatch(x+6.0,59.0,s).r);
                if (next && !inside) break;
                inside = next;
                x += 6.0;
            }
            if (x >= stop) return -1.0;
            // Refine just the first rising edge. Keep the four probes out
            // of the 28-step loop so unrolling cannot duplicate them.
            float low = x, high = x+6.0;
            for (int j = 0; j < 4; j++) {
                float mid = 0.5*(low+high);
                if (toolPaint(swatch(mid,59.0,s).r)) high = mid; else low = mid;
            }
            return 0.5*(low+high)+TOOL_CHORD;
        }
        // The source scales the first button around the row midpoint (94).
        // Its top is 46 above the pivot at rest. Probe the cap above the
        // arrow only during the scale change. No state survives a draw.
        float leadingScale(float x, float s) {
            if (toolPaint(swatch(x,49.5,s).r) && gap(swatch(x,46.5,s))) return 1.0;
            float low = 39.0, high = 83.0;
            for (int i = 0; i < 6; i++) {
                float mid = (low+high)*0.5;
                if (toolPaint(swatch(x,mid,s).r)) high = mid; else low = mid;
            }
            return clamp((94.0-0.5*(low+high))/46.0,0.26,1.16);
        }
        // The host keeps its full IME window in one-handed mode. Only
        // columns contract. Detect a blank rail on exactly one side, then
        // require the same row and gutter evidence as the full keyboard.
        const float NARROW = 1013.0/1272.0;
        float3 column(float x, float y, float dock, float s) {
            return swatch(dock < 0.0 ? x : dock+x*NARROW,y,s);
        }
        float portrait(float s, out float dock) {
            dock = -1.0;
            // WeType lays the rows out from the top at a pitch that follows
            // the width, then adds a strip below them that does not. So the
            // height is 1008 only on the phone this was drawn on (999 and
            // 1022 at other widths). Accept that strip within a range; the
            // probes below still reject a changed row pitch.
            float tall = size.y/s;
            if (tall < 960.0 || tall > 1060.0) return 0.0;
            float3 first = swatch(66.0,220.0,s);
            bool ten = letterPaint(first.r) && gap(swatch(132.0,230.0,s));
            bool five = modifierPaint(first.r) && gap(swatch(236.0,250.0,s));
            if (!ten && !five) {
                bool left = gap(first);
                bool right = gap(swatch(1240.0,228.0,s));
                if (left == right || !gap(swatch(left ? 30.0 : 1242.0,646.0,s))) return 0.0;
                dock = left ? 259.0 : 0.0;
                first = column(66.0,220.0,dock,s);
                ten = letterPaint(first.r) && gap(column(132.0,230.0,dock,s));
                five = modifierPaint(first.r) && gap(column(236.0,250.0,dock,s));
            }
            if (ten
                    && gap(column(56.0,410.0,dock,s)) && letterPaint(column(120.0,409.0,dock,s).r)
                    && gap(column(635.0,555.0,dock,s)) && letterPaint(column(635.0,600.0,dock,s).r))
                return 1.0;
            // Symbol pages repeat the ten-column pitch on the second
            // row, then use six wider punctuation keys. Other categories
            // change that row, so identify the scrolling strip separately.
            if (ten
                    && letterPaint(column(66.0,408.0,dock,s).r) && gap(column(132.0,408.0,dock,s))
                    && letterPaint(column(267.0,596.0,dock,s).r) && gap(column(340.0,606.0,dock,s)))
                return 3.0;
            if (five
                    && gap(column(767.0,428.0,dock,s)) && letterPaint(column(632.0,399.0,dock,s).r)
                    && gap(column(635.0,734.0,dock,s))) return 2.0;
            return 0.0;
        }

        // Both the edit tick and the narrow symbol return have a green
        // background. Preserve their native white stroke and antialiasing.
        float4 greenControl(float2 d, float3 c, float3 fill, float3 margin, float4 plate) {
            if (abs(d.x) < 42.0 && abs(d.y) < 29.0) return float4(c,1.0);
            float base = margin.g-margin.r;
            float amount = clamp((c.g-c.r-base)/(fill.g-fill.r-base),0.0,1.0);
            return mix(plate,float4(fill,1.0),amount);
        }

        // At y=59 a round button spans about 61 units on a 153 unit pitch.
        // Only the wide tool-page control can cover two points 77 apart,
        // even while the ordinary buttons are scrolling.
        bool toolChip(float s) {
            return toolPaint(swatch(906.0,59.0,s).r) && toolPaint(swatch(829.0,59.0,s).r);
        }
        bool toolsOpen(float s) {
            return toolPaint(swatch(95.0,59.0,s).r) && toolPaint(swatch(1177.5,59.0,s).r)
                    && toolChip(s) && gap(swatch(560.0,101.0,s));
        }
        // Only the light host skin has these neutral badges on a cool grey
        // sheet. The ordinary green logo doesn't reach both tick samples.
        bool editingTools(float s) {
            if (greenLevel(swatch(95.0,59.0,s)) < 0.35
                    || greenLevel(swatch(59.0,101.0,s)) < 0.35) return false;
            float3 margin = swatch(169.0,101.0,s);
            return margin.r > 0.8 && gap(margin);
        }
        // The one-handed row is 1013 units wide in the full-width window.
        // Check the two stationary ends and the empty gutter on the other
        // side. Its middle buttons have a different pitch and still scroll.
        bool narrowTools(float s) {
            float3 left = swatch(95.0,59.0,s), right = swatch(1177.0,59.0,s);
            return (toolPaint(left.r) && gap(right) && toolPaint(swatch(918.0,59.0,s).r)
                        && gap(swatch(169.0,101.0,s)))
                || (toolPaint(right.r) && gap(left) && toolPaint(swatch(354.0,59.0,s).r)
                        && gap(swatch(428.0,101.0,s)));
        }
        // The adjustment icon and the ellipsis share the upper sample.
        // Their lower strokes meet at an antialiased edge. Probe inside
        // each stroke and leave both margins of the rail clear.
        bool sideControls(float x, float s) {
            float3 base = swatch(x+20.0,535.0,s);
            float grey = base.r < 0.5 ? 0.388 : 0.602;
            return gap(base) && gap(swatch(x+224.0,535.0,s))
                    && abs(swatch(x+129.5,535.5,s).r-grey) < 0.018
                    && (abs(swatch(x+129.5,562.5,s).r-grey) < 0.018
                        || abs(swatch(x+129.5,556.5,s).r-grey) < 0.018);
        }
        float4 flatTool(float3 c, float3 margin, float4 plate, float darkFace) {
            // Recover the moving silhouette from its loss of background
            // tint, then the grey print on white. This follows the host's
            // rotating remove badges without assuming a fixed position.
            float face = clamp(1.0-(c.b-c.r)/max(0.015,margin.b-margin.r),0.0,1.0);
            float ink = clamp((1.0-luma(c)-(1.0-face)*(1.0-luma(margin)))/0.46,0.0,face);
            if (margin.r < 0.5) {
                face = clamp((c.r-margin.r)/(darkFace-margin.r),0.0,1.0);
                ink = clamp((luma(c)-darkFace)/(0.620-darkFace),0.0,1.0);
            }
            float4 paper = mix(plate,float4(1.0),mix(0.15,0.86,daylight));
            float4 print = float4(float3(mix(0.942,0.098,daylight)),1.0);
            return mix(plate,paper,face)+(print-paper)*ink;
        }

        // On the tool page only these three controls have ink on white,
        // not directly on the header strip. Stay inside their flat fills.
        bool toolHeaderInk(float2 u, float s) {
            if (abs(u.y-101.0) >= 34.0 || !((u.x > 762.0 && u.x < 1054.0)
                    || abs(u.x-95.0) < 34.0 || abs(u.x-1177.5) < 34.0)) return false;
            return toolsOpen(s);
        }

        // Return the centre and half extents of the nearest cap. The small
        // inset discards WeType's baked 3 px drop shadow and gives the rim
        // its own single, antialiased edge.
        float4 keyBox(float2 u, float panel, float s, float dock) {
            // Use the common column boundaries to select a slot. The host
            // distributes its rounding remainder per row, and its bottom
            // keys have different proportions. Preserve physical radii.
            bool narrow = dock >= 0.0;
            float x = narrow ? (u.x-dock)/NARROW : u.x;
            if (panel == 3.0) {
                if (u.y < 557.0) {
                    float col = clamp(floor((x-6.0)/126.0),0.0,9.0);
                    float y = u.y < 371.0 ? 280.0 : 465.0;
                    if (narrow) return float4(57.0+100.0*col,y,41.5,74.0);
                    return float4(69.0+126.0*col,y,52.5,74.0);
                }
                if (x < 185.0 || x > 1086.0) {
                    if (narrow) return float4(x < 185.0 ? 74.5 : 939.5,651.0,59.0,74.0);
                    return float4(x < 185.0 ? 91.5 : 1181.5,651.0,74.5,74.0);
                }
                float col = clamp(floor((x-193.0)/147.3),0.0,5.0);
                if (narrow) return float4(214.5+117.2*col,651.0,49.0,74.0);
                return float4(267.5+147.3*col,651.0,63.0,74.0);
            }
            if (panel == 2.0) {
                float y = u.y < 373.0 ? 284.0 : (u.y < 554.0 ? 463.0 :
                          (u.y < 736.0 ? 645.0 : 827.0));
                if (x < 236.0 && u.y < 736.0)
                    return float4(narrow ? 96.0 : 120.5,464.5,narrow ? 83.5 : 104.5,259.0);
                if (x < 236.0 || x > 1034.0) {
                    if (narrow) return float4(x < 236.0 ? 96.0 : 917.0,y,83.5,78.0);
                    return float4(x < 236.0 ? 120.5 : 1150.5,y,104.5,78.0);
                }
                // T9 and numbers share three rows. Only T9 has a wide
                // space bar bridging both gaps of the numeric bottom row.
                if (narrow && u.y >= 736.0 && gap(column(420.5,780.0,dock,s)) && gap(column(851.5,780.0,dock,s))
                        && letterPaint(column(502.5,780.0,dock,s).r) && letterPaint(column(768.5,780.0,dock,s).r)) {
                    if (x < 420.5) return float4(262.0,y,64.5,78.0);
                    if (x < 851.5) return float4(505.5,y,161.0,78.0);
                    return float4(750.0,y,65.5,78.0);
                }
                float col = floor((x-502.5)/266.0);
                if (narrow) return float4(506.5+212.0*col,y,97.0,78.0);
                return float4(635.5+266.0*col,y,121.5,78.0);
            }
            if (u.y < 371.0) {
                float col = clamp(floor((x-6.0)/126.0),0.0,9.0);
                if (narrow) return float4(56.0+100.0*col+min(col,2.0),280.0,41.5,74.0);
                return float4(69.0+126.0*col+min(col,1.0),280.0,52.5,74.0);
            }
            if (u.y < 557.0) {
                float col = clamp(floor((x-68.0)/126.0),0.0,8.0);
                if (narrow) return float4(106.0+100.0*col,465.0,41.5,74.0);
                return float4(131.0+126.0*col,465.0,52.5,74.0);
            }
            if (u.y < 744.0) {
                if (x < 185.0 || x > 1086.0) {
                    if (narrow) return float4(x < 185.0 ? 73.5 : 940.5,651.0,59.0,74.0);
                    return float4(x < 185.0 ? 91.5 : 1181.5,651.0,74.5,74.0);
                }
                float col = clamp(floor((x-193.0)/126.0),0.0,6.0);
                if (narrow) return float4(204.0+100.0*col+min(col,3.0),651.0,41.5,74.0);
                return float4(256.0+126.0*col+min(col,2.0),651.0,52.5,74.0);
            }
            if (narrow) {
                if (x < 194.0) return float4(80.0,837.0,65.5,74.0);
                if (x < 318.0) return float4(204.0,837.0,41.5,74.0);
                if (x < 444.0) return float4(303.0,837.0,41.5,74.0);
                if (x < 858.0) return float4(521.0,837.0,159.5,74.0);
                if (x < 999.0) return float4(744.0,837.0,48.5,74.0);
                return float4(903.5,837.0,96.0,74.0);
            }
            if (x < 194.0) return float4(100.5,837.0,83.5,74.0);
            if (x < 318.0) return float4(256.0,837.0,52.5,74.0);
            if (x < 444.0) return float4(381.0,837.0,52.5,74.0);
            if (x < 858.0) return float4(651.5,837.0,196.5,74.0);
            if (x < 999.0) return float4(928.5,837.0,60.5,74.0);
            return float4(1132.5,837.0,123.5,74.0);
        }

        // fusion.svg in 1272-wide design coordinates. Rotate in the legend's
        // own space. The cap, its shadow and the native press never move.
        float singleDotInk(float2 d, float s, float4 pose) {
            float angle = 1.57079633*pose.y;
            float2 axis = float2(cos(angle),sin(angle));
            float2 p = float2(dot(d,axis),dot(d,float2(-axis.y,axis.x)));
            float centre = 5.75-5.2*pose.x;
            float2 q = float2(centre-p.x,abs(p.y));
            float halfMouth = 0.66322512*(1.0-pose.x);
            float2 ray = float2(cos(halfMouth),sin(halfMouth));
            float line = length(q-ray*clamp(dot(q,ray),8.0*smoothstep(0.84,1.0,pose.x),26.5));
            if (q.y*ray.x >= q.x*ray.y) line = min(line,abs(length(q)-26.5));
            float dotEdge = length(p+float2(28.85-pose.z-0.8*pose.y,0.0))-6.35*(1.0-pose.w);
            if (pose.w >= 0.999) dotEdge = 100.0;
            float eye = length((p-float2(centre+1.10,-13.65))*float2(1.0,0.91954))-4.0;
            return clamp(0.5-s*min(line-2.7,min(dotEdge,eye)),0.0,1.0);
        }

        // Check the top and right strokes of the stock backspace before
        // changing any ink. This also excludes a blank or remapped cap.
        bool stockBackspace(float3 paint, float s) {
            float paper = luma(paint);
            return abs(luma(swatch(1209.5,649.5,s))-paper) > 0.29
                && abs(luma(swatch(1180.5,626.5,s))-paper) > 0.29
                && abs(luma(swatch(1180.5,683.5,s))-paper) < 0.06;
        }

        // Outward normal and signed depth in design pixels. The bevel,
        // refraction and contact shadow all follow the same pressed outline.
        float3 contour(float2 d, float2 halfSize, float radius) {
            float2 a = abs(d)-halfSize+radius;
            float2 arc = max(a,float2(0.0));
            float len = length(arc);
            return float3(sign(d)*arc/max(len,0.01),radius-len-min(max(a.x,a.y),0.0));
        }

        float4 lens(float2 d, float2 halfSize, float radius, float s,
                    float3 c, float3 paint, bool tool, bool language, bool voice, bool back, float4 plate,
                    float push, float glow, float3 edge) {
            float depth = edge.z;
            float2 n = edge.xy;
            if (depth < 0.85/s) {
                // Tight occlusion at contact, softer falloff below the cap.
                // Stay within the half-gap even with the keys fully raised.
                float down = max(0.0,n.y);
                float lift = 1.0-0.60*max(push,0.0);
                float contact = smoothstep(-4.5,0.5,depth);
                float soft = smoothstep(-lift*(8.0+5.0*down),0.5,depth);
                float shadow = (0.040*contact+0.067*soft)*(0.38+0.62*down)*lift;
                // The top of a toolbar button can touch the sheet corner.
                if (tool) shadow *= down;
                plate = mix(plate,float4(0.038,0.046,0.062,1.0),shadow*mix(1.85,1.0,daylight));
            }
            if (depth*s < -0.85) return plate;
            float shape = smoothstep(-0.82,0.82,depth*s);
            float2 pos = d/halfSize;
            float height = pos.y;
            float lower = smoothstep(0.52,1.0,height);
            float rim = 1.0-smoothstep(1.25,3.25,depth);
            float shoulder = 1.0-smoothstep(0.0,14.0,depth);
            float window = windowLight(n,pos);
            float sky = smoothstep(0.18,1.0,dot(pos,float2(-0.28,-0.72)));
            float reflectance = 0.142 + 0.006*(1.0-height*height)
                              + shine*(0.012*lower + 0.024*shoulder*window + 0.025*sky);
            float4 glass = mix(plate,float4(1.0),reflectance);
            float paper = luma(paint);
            float boost = 0.0;
            if (daylight > 0.5) {
                // Cool pearl modifiers against warmer, translucent white caps.
                bool white = tool || letterPaint(paint.r);
                float4 surface = white ? float4(1.0)
                                    : float4(0.744,0.766,0.786,1.0);
                // Over a gradient the fixed pearl reads as a grey patch.
                bool follows = !white && gradient > 0.5;
                if (follows) surface.rgb = tinted(surface.rgb,plate,strength);
                // Ease uncoloured modifiers into the sheet. Keep the
                // existing ink floor at high transparency and full tint.
                float pearl = mix(0.65,0.805,smoothstep(0.0,0.10,strength)*step(0.5,gradient));
                glass = mix(plate,surface,white ? 0.725+0.085*sky : pearl-0.09*sky);
                // White key faces have little headroom. Add contrast just
                // inside the bevel for reflections above the default level.
                float shade = 0.052*max(shine-1.0,0.0)*shoulder*(1.0-rim);
                glass.rgb *= 1.0-shade;
                if (follows) {
                    glass = seeThrough(glass,plate,1.0);
                    boost = modifierInk();
                }
            }
            // The curved shoulder transmits more of the sheet than the face.
            // Keep the centre and the printed legends out of this band.
            float band = shoulder*(1.0-rim);
            float clear = finish > 1.5 && finish < 3.5 ? mix(0.32,0.46,daylight)
                                                        : mix(0.15,0.32,daylight);
            glass.rgb = mix(glass.rgb,plate.rgb*glass.a/max(plate.a,0.1),band*clear);
            float reflection = rim*(0.065+0.935*window);
            if (finish > 0.5) {
                glass.rgb = coated(glass.rgb,glass.a,reflection,clamp(0.5+height*0.5,0.0,1.0));
                if (daylight < 0.5) {
                    // A bright wallpaper can wash out the white print on ice
                    // and crystal. Bound the face over white without reading
                    // the editor. Keep the bevel clear and the alpha independent
                    // of the moving colour field.
                    float face = smoothstep(3.5,11.0,depth);
                    float alpha = max(glass.a,0.94-0.045*min(1.8,transmission));
                    float peak = max(glass.r,max(glass.g,glass.b));
                    float scale = min(1.0,(alpha-0.59)/max(peak,0.01));
                    glass = mix(glass,float4(glass.rgb*scale,alpha),face);
                }
            }
            // Narrow highlights sit above a softer band of side light.
            // Respect premultiplied alpha, even at maximum gloss.
            if (depth < 10.0 && shine > 0.0) {
                float light = dot(n,incident);
                float side = min(1.25,shine)*(0.62*rim+0.38*(1.0-smoothstep(1.0,10.0,depth)));
                float fade = 1.0-0.36*max(push,0.0);
                float glint = shine*reflection*mix(0.31,0.77,daylight);
                // A faint return on the shadow side gives pale glass a clear lip.
                float returnLight = smoothstep(0.0,1.0,dot(n,float2(0.36,0.93)));
                glass.rgb *= 1.0-daylight*shine*band*returnLight*0.035;
                glint += max(light,0.0)*side*0.42;
                glass.rgb *= 1.0+min(light,0.0)*side*0.20;
                glass.rgb = mix(glass.rgb,float3(glass.a),min(1.0,glint*fade));
            }
            // As the lens sinks, a slim reflection rolls onto the lower lip.
            // Shade the face before laying the original ink back on top.
            if (push != 0.0) {
                float lip = 1.0-smoothstep(1.0,9.0,abs(depth-3.0));
                float sweep = 1.0-smoothstep(0.0,0.46,abs(height-(1.6*push-0.68)));
                float gleam = lip*(0.09+0.34*lower+0.20*sweep);
                glass.rgb *= 1.0-max(push,0.0)*mix(0.32,0.175,daylight);
                glass = mix(glass,float4(1.0),min(0.85,abs(push)*gleam*shine));
            }
            // Only the current letter sinks. The previous one catches a
            // final streak at its resting outline while the new bubble rises.
            if ((push > 0.0 || glow > 0.0) && depth > 0.0 && depth < 5.0 && shine > 0.0) {
                float bevel = 1.0-smoothstep(1.8,5.0,depth);
                if (glow > 0.0) {
                    float white = bevel*glow*window*min(1.0,shine);
                    glass.rgb = mix(glass.rgb,float3(glass.a),white*0.52);
                }
                glass.rgb = pressLight(glass.rgb,glass.a,n,pos,max(push,glow)*bevel);
            }
            // The antialias fringe can overlap the host's baked shadow.
            if (!tool && depth < 0.0) c = paint;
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
                glass = mix(float4(back ? paint : blue,1.0),float4(1.0),back ? ink : max(ink,shine*0.044*rim));
            } else {
                float lum = luma(c);
                if (paper < 0.48) {
                    // The night skin paints light strokes on two different
                    // greys. Measure coverage relative to the actual cap.
                    float bright = tool ? 0.620 : 0.937;
                    if (voice) bright = 0.561;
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
                    if (voice)
                        ink = clamp((paper-lum)/0.304,0.0,1.0);
                    else if (abs(halfSize.x-60.5) < 0.5)
                        ink = min(1.0,ink*2.18);
                    else if (!language) ink += 0.10*ink*(1.0-ink);
                }
                // Keep the globe secondary to the language label, with
                // enough light to separate it from brighter dark gradients.
                if (language) ink = min(1.0,ink*mix(3.05,2.40,daylight));
                // Retain saturated accents such as a highlighted Shift icon.
                float colour = max(c.r,max(c.g,c.b))-min(c.r,min(c.g,c.b));
                float accent = smoothstep(0.073,0.22,colour);
                // Restore full coverage in the centre of neutral strokes,
                // keeping antialiased edges and the host's coloured icons.
                ink = mix(ink,min(1.0,ink*1.07),boost*(1.0-accent));
                float3 label = mix(float3(mix(0.929,0.098,daylight)*(1.0-boost)),c,accent);
                glass = mix(glass,float4(label,1.0),ink);
            }
            return mix(plate,glass,shape);
        }
        // Detect an outside edge by its gutter paint, never by the
        // width of the first word or by the shape of its strokes.
        float marginAt(float2 p, float bg) {
            float3 v = float3(content.eval(p).rgb);
            return (1.0-smoothstep(0.008,0.032,abs(luma(v)-bg)))
                    * (1.0-smoothstep(0.035,0.070,max(v.r,max(v.g,v.b))-min(v.r,min(v.g,v.b))));
        }
        // The first suggestion has a selected tile, unlike the toolbar.
        // Use two samples of its outside margin, never the characters. The
        // paint coverage can then be reconstructed from the green channel
        // excess instead of putting a bright edge around each glyph.
        float4 suggestion(float2 q, float3 c, float lum, float night, float4 sheet,
                          float4 plate) {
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
            if (!tint && chip < 0.001) return sheet;
            float2 p = q+float2(0.0,origin);
            float2 dx = float2(max(1.0,size.x*0.0021),0.0);
            float2 n = float2(marginAt(p+dx,bg)-marginAt(p-dx,bg),
                              marginAt(p+dx.yx,bg)-marginAt(p-dx.yx,bg));
            float rim = min(1.0,length(n));
            n /= max(1.0,length(n));
            float2 pos = float2(smoothstep(0.01,0.20,q.x/size.x),t)*2.0-1.0;
            float reflection = 0.10*rim+0.90*windowLight(n,pos);
            float4 backing = mix(plate,float4(1.0),mix(0.17-0.05*t,0.81-0.13*t,daylight));
            // Keep the chosen accent on a readable field even on bright
            // wallpaper. Apply the moving highlight before compositing ink.
            backing.a = max(backing.a,mix(0.89,0.91,daylight));
            backing.rgb = coated(backing.rgb,backing.a,reflection,t);
            if (daylight < 0.5 && finish > 0.5) {
                // Pale coatings can make a coloured word fade on a white
                // page. Retain hue while bounding the transmitted light.
                backing.a = max(backing.a,0.96);
                backing.rgb *= min(1.0,0.245/max(luma(backing.rgb),0.01));
            }
            float side = dot(n,incident);
            float glint = shine*(0.34*reflection+0.20*max(side,0.0));
            backing.rgb *= 1.0+min(side,0.0)*0.11*shine;
            backing.rgb = mix(backing.rgb,float3(backing.a),min(1.0,glint));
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
            // WeType replaces the 188-unit header and the page below it on
            // separate draws. A stationary row must never borrow the incoming
            // page's lenses, even for the first frame of a fast reversal.
            float tall = size.y/scale;
            bool standard = tall >= 960.0 && tall <= 1060.0;
            bool header = u.y < 188.0 && standard;
            float dock = -1.0;
            float panel = 0.0;
            if (!header) panel = portrait(scale,dock);
            bool narrow = dock >= 0.0;
            if (narrow && (u.x < dock || u.x >= dock+1013.0)) panel = 0.0;
            float day = daylight;
            // Identify the toolbar by its two fixed ends, because the buttons
            // between them scroll.
            bool toolbar = header && gap(swatch(169.0,101.0,scale))
                    && toolPaint(swatch(1177.5,58.0,scale).r) && toolPaint(swatch(96.0,58.0,scale).r)
                    && !toolChip(scale);
            // Every row shares one top corner, so the silhouette holds still
            // when the toolbar gives way to candidates. Java sizes it to clear
            // the first glyph of a composition.
            float radius = corner;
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
            float4 box = float4(0.0);
            float3 paint = float3(0.0);
            float push = 0.0;
            float glow = 0.0;
            bool hasLens = false;
            if (panel > 0.5 && u.y >= 196.0 && (panel != 3.0 || u.y < 744.0)) {
                box = keyBox(u,panel,scale,dock);
                box.x += max(dock,0.0);
                float sampleY = box.y-box.w+14.0;
                paint = swatch(box.x,sampleY,scale);
                // Check both gutters of this specific cap before using it.
                // A different bottom row, popup or pressed skin falls back.
                bool plain = letterPaint(paint.r) || modifierPaint(paint.r)
                          || greenLevel(paint) > 0.25;
                float gutter = box.z+(narrow ? 7.0 : 9.0);
                if (plain && gap(swatch(box.x-gutter,box.y,scale))
                          && gap(swatch(box.x+gutter,box.y,scale))) {
                    hasLens = true;
                    // Symbol layouts share this key's geometry. Require the
                    // QWERTY probes as well as both gutters and the stock ink.
                    if (!narrow && backspaceIcon > 0.5 && panel == 1.0 && box.x == 1181.5 && box.y == 651.0
                            && all(lessThan(abs(u-box.xy),float2(43.0,35.0))) && stockBackspace(paint,scale)) {
                        float pen = luma(paint) < 0.48 ? 0.937 : 0.072;
                        c = mix(paint,float3(pen),singleDotInk(u-box.xy,scale,backspacePose));
                    }
                    if (!narrow && panel == 1.0 && letterPaint(paint.r)) {
                        if (press.z != 0.0 && all(lessThan(abs(press.xy-box.xy),box.zw))) {
                            push = press.z;
                            c = float3(content.eval(p-float2(0.0,floor(7.0*scale*push+0.5))).rgb);
                        } else if (afterglow.z > 0.0 && all(lessThan(abs(afterglow.xy-box.xy),box.zw))) {
                            glow = afterglow.z;
                        }
                    }
                }
            }
            if (toolbar) {
                float x = u.x < 176.0 ? 95.0 : 1177.5;
                float2 probe = float2(x,59.0);
                float zoom = 1.0;
                bool found = u.x < 176.0 || u.x > 1094.0;
                if (!found && u.x >= 190.0 && u.x < 1077.0 && abs(u.y-101.0) < 62.0) {
                    float first = toolCentre(scale);
                    x = first+153.0*floor((u.x-first)/153.0+0.5);
                    // The host clips a button at either end of the strip. Probe
                    // the visible part, above the icon where that is possible.
                    float inside = clamp(x,203.0,1074.0);
                    probe = float2(inside,abs(inside-x) < 28.0 ? 59.0 : 101.0);
                    // A wider chip is not a button. Its middle has no gap.
                    float between = x+76.5;
                    found = first > 0.0 && abs(inside-x) < 49.0
                            && (between > 1074.0 || gap(swatch(between,101.0,scale)));
                    if (found && abs(x-252.5) < 3.0) {
                        zoom = leadingScale(x,scale);
                        probe.y = 94.0-35.0*zoom;
                    }
                    // The spring briefly overhangs the scrolling viewport.
                    // Complete only its blank rim, never a scrolled button.
                    if (u.x < 200.0) found = found && zoom > 1.0 && gap(c);
                }
                paint = swatch(probe.x,probe.y,scale);
                box = float4(x,94.0+7.0*zoom,52.0*zoom,52.0*zoom);
                hasLens = found && toolPaint(paint.r);
                if (hasLens && zoom > 1.0 && u.x < 200.0) c = paint;
            }

            float3 profile = float3(0.0);
            float capRadius = toolbar ? box.z : keyRadius;
            if (hasLens) {
                box.zw -= float2(7.0*push);
                box.y += 7.0*push;
                capRadius = min(capRadius,min(box.z,box.w));
                profile = contour(u-box.xy,box.zw,capRadius);
            }
            float4 plate = float4(sheet*alpha,alpha);
            if (gradient > 0.5 && strength > 0.0) {
                float2 fieldUV = uv;
                if (hasLens && profile.z > 0.0 && profile.z < 15.0) {
                    float curve = smoothstep(0.0,2.8,profile.z)*(1.0-smoothstep(2.8,15.0,profile.z));
                    fieldUV = bentUV(uv,profile.xy,curve*(1.0-0.35*push),size/scale);
                }
                // Blend the tint below the lenses. Keep some of the actual app
                // visible at full strength and preserve an opaque fallback.
                float opacity = mix(alpha,1.0,0.70);
                plate = mix(plate,float4(backdropTint(fieldUV)*opacity,opacity),strength);
                // Only the clearest parts need help separating the key from
                // the sheet. Adding equal RGB and alpha leaves white unchanged.
                plate += float4(day*smoothstep(0.0,0.10,strength)*max(MIN_SHEET-luma(plate.rgb),0.0));
            }
            plate = mix(plate,float4(1.0),0.085*ring*shine);
            if (hasLens) {
                float keyX = box.x-max(dock,0.0);
                // Keep the full-width 2.5.0 ink and action colours unchanged.
                bool language = narrow && ((panel == 1.0 && keyX == 744.0)
                        || (panel == 2.0 && keyX == 750.0));
                bool voice = box.z > (narrow ? 145.0 : 180.0);
                bool numericBack = narrow && panel == 2.0 && box.y == 827.0 && keyX < 150.0;
                return half4(lens(u-box.xy,box.zw,capRadius,scale,c,paint,toolbar,language,voice,numericBack,
                                  plate,push,glow,profile)*cover);
            }

            if (header && !toolbar && (editingTools(scale) || narrowTools(scale))) {
                float3 margin = swatch(4.0,u.y,scale);
                if (u.x < 169.0 && greenLevel(swatch(95.0,59.0,scale)) > 0.35)
                    return half4(greenControl(u-float2(95.0,101.0),c,swatch(95.0,59.0,scale),margin,plate)*cover);
                // The night skin puts its green logo on 77 grey and the
                // remaining icons on 61. Neither grey is part of the ink.
                float logoX = gap(swatch(95.0,59.0,scale)) ? 354.0 : 95.0;
                float darkFace = abs(u.x-logoX) <= 53.0 ? 0.302 : 0.239;
                if (greenLevel(c) > 0.002 && abs(u.x-logoX) < 43.0) {
                    float amount = clamp((c.g-c.r)/0.647,0.0,1.0);
                    return half4(mix(flatTool(float3(margin.r < 0.5 ? darkFace : 1.0),margin,plate,darkFace),
                            float4(0.137,0.784,0.569,1.0),amount)*cover);
                }
                if (gap(margin) && max(c.r,max(c.g,c.b))-min(c.r,min(c.g,c.b)) < 0.065)
                    return half4(flatTool(c,margin,plate,darkFace)*cover);
            }
            if (narrow && panel == 3.0 && u.y >= 744.0 && u.y < 924.0 && u.x < dock+145.0) {
                float3 margin = swatch(dock+4.0,u.y,scale);
                float3 fill = swatch(dock+23.0,835.0,scale);
                if (gap(margin) && gap(swatch(dock+145.0,835.0,scale))
                        && greenLevel(fill) > 0.25 && greenLevel(swatch(dock+126.0,835.0,scale)) > 0.25)
                    return half4(greenControl(u-float2(dock+74.5,835.0),c,fill,margin,plate)*cover);
            }
            if (standard && panel == 0.0 && u.y >= 188.0 && u.y < 928.0
                    && (u.x < 259.0 || u.x >= 1013.0) && c.r < 0.90) {
                float rail = u.x < 259.0 ? 0.0 : 1013.0;
                if (sideControls(rail,scale)) {
                    float paper = luma(swatch(rail+4.0,u.y,scale));
                    float ink = clamp((luma(c)-paper)/(paper < 0.5 ? 0.263 : -0.30*paper),0.0,1.0);
                    return half4(mix(plate,float4(float3(mix(0.942,0.098,day)),1.0),ink*0.86)*cover);
                }
            }

            // Only the suggestion strip and unrecognised panels need to
            // sample the host background. Lenses already have their paint.
            bool toolPage = panel < 0.5 && size.y/scale >= 960.0 && size.y/scale <= 1060.0;
            float base = hostBase(toolPage);
            float night = 1.0 - smoothstep(0.43, 0.60, base);
            float lum = luma(c);
            float chroma = max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b));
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
            bool headerButton = toolPage && night < 0.1 && chroma < 0.065 && toolHeaderInk(u,scale);
            if (headerButton) {
                face = 1.0;
                ink = clamp((1.0-lum)/0.66,0.0,1.0);
            }
            float2 d = float2(1.65, 2.3) * scale;
            float upper = 0.0, lower = 0.0;
            if (face > 0.0) {
                upper = headerButton ? 1.0 : nearby(p - d, base, night);
                lower = headerButton ? 1.0 : nearby(p + d, base, night);
            }
            float edgeGlow = 0.072*(1.0-upper) + 0.082*(1.0-lower);
            float glass = face*(0.148 + shine*edgeGlow);
            float3 rgb = mix(plate.rgb,float3(1.0),glass);
            alpha = mix(plate.a,1.0,glass);
            if (day > 0.0) {
                float modifier = smoothstep(0.025,0.048,chroma)*(1.0-smoothstep(0.75,0.84,lum));
                float3 pearlKey = mix(float3(1.0),float3(0.744,0.766,0.786),modifier);
                // The same tint as on recognised layouts, see lens().
                if (gradient > 0.5) pearlKey = tinted(pearlKey,plate,modifier*strength);
                pearlKey = clamp(pearlKey+(shine-1.0)*edgeGlow,0.0,1.0);
                float4 key = float4(mix(plate.rgb,pearlKey,0.87*face),mix(plate.a,1.0,0.87*face));
                if (gradient > 0.5) key = seeThrough(key,plate,modifier);
                rgb = mix(rgb,key.rgb,day);
                alpha = mix(alpha,key.a,day);
            }
            // Tool grids and clipboard tiles slide freely. Use their
            // own silhouettes to carry the finish rather than imposing
            // fixed key boxes on moving icons or user text.
            if (toolPage && u.y >= 196.0) {
                float edgeLight = (lower-upper)*(0.55*incident.x+0.83*incident.y);
                float rim = face*clamp(abs(lower-upper),0.0,1.0);
                float3 coatedTile = coated(rgb,alpha,rim,uv.y);
                rgb = mix(rgb,coatedTile,face);
                rgb = mix(rgb,float3(alpha),min(1.0,shine*rim*(0.09+0.13*max(edgeLight,0.0))));
                // Raise the contrast of quiet captions, leaving artwork
                // and the underlying plate intact.
                ink += 0.52*ink*(1.0-ink)*neutral;
                // Dark-source captions are only 65 grey levels above the
                // tile. Recover midtones on both palettes, leaving white
                // icons and the unprinted face unchanged.
                float lift = night > 0.9 ? 0.86 : (night < 0.1 ? 0.90*(1.0-day) : 0.0);
                if (lift > 0.0 && neutral > 0.0 && ink > 0.0 && ink < 1.0 && toolsOpen(scale))
                    ink += lift*ink*(1.0-ink)*neutral;
            }
            float printLevel = mix(0.942,0.098,day);
            // On an unrecognised layout the stroke itself is neutral. Check
            // for the host's cool grey paint beside it, away from the strip.
            if (day > 0.5 && night < 0.1 && gradient > 0.5 && modifierInk() > 0.0
                    && uv.y >= 0.19 && neutral > 0.5 && ink > 0.0) {
                float2 dx = float2(10.0*scale,0.0);
                float3 left = float3(content.eval(p-dx).rgb);
                float3 right = float3(content.eval(p+dx).rgb);
                if ((modifierPaint(left.r) && left.b-left.r > 0.025)
                        || (modifierPaint(right.r) && right.b-right.r > 0.025))
                    printLevel *= 1.0-modifierInk();
            }
            rgb = mix(rgb, float3(printLevel), ink);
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
            float4 painted = suggestion(q,c,lum,night,float4(rgb,alpha),plate);
            return half4(painted * cover);
        }
        """);
}
