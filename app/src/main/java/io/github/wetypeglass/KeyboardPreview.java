package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;

/** Local sample only. The preview never needs an editor, IME or screenshot. */
final class KeyboardPreview extends View {
    // Keep the complete portrait coordinate system for GlassMaterial's layout
    // checks. The crop starts below the floating top edge of the sample.
    private static final int WIDTH = 1272, HEIGHT = 1008, TOP = 36;
    private static final int COMPACT_CROP = 520, CROP = 716, EXPANDED_CROP = 910;
    private static final String[] ROWS = {"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
    private final RenderNode wallpaper = new RenderNode("GlassPreviewBackdrop");
    private final RenderNode keyboard = new RenderNode("GlassPreviewKeys");
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Rect visible = new Rect();
    private final int touchSlop;
    private final GravityFlow flow = new GravityFlow(this,this::tiltFrame);
    private final PressPulse pulse = new PressPulse(this::animateKey);
    private final BackspacePulse bite = new BackspacePulse(this,this::animateKey);
    private GlassStyle style = GlassStyle.DEFAULT;
    private GlassStyle liveStyle;
    // Software GPU emulation can stall the first frame for seconds compiling
    // the full keyboard shader. Draw the known sample geometry directly there.
    private boolean light, dirty = true, pressEnabled = true, trackingPress;
    private boolean compact, expanded, dragTilt, expandDown, backspaceIcon, trackingDelete;
    private int backdrop;
    private boolean draft;
    private Runnable onDraft, onExpansion;
    private float startX, startY, compareX, compareY;
    private boolean useShader = !"ranchu".equals(Build.HARDWARE) && !"goldfish".equals(Build.HARDWARE);
    private int appliedBlur = -1;
    private float tiltX, tiltY, sensorTiltX, sensorTiltY, dragTiltX, dragTiltY;
    private float downX, downY;
    private boolean effectDirty = true;
    private GlassMaterial material;

    KeyboardPreview(Context context) {
        super(context);
        touchSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription("键盘效果预览，横拖调光，展开底排");
        setClickable(true);
        setFocusable(true);
        setForceDarkAllowed(false);
        float radius = 20f * getResources().getDisplayMetrics().density;
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline out) {
                out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        paint.setTextAlign(Paint.Align.CENTER);
        wallpaper.setPosition(0, 0, WIDTH, crop());
        keyboard.setPosition(0, 0, WIDTH, HEIGHT);
    }

    void compare(GlassStyle original) {
        if (original != null && liveStyle == null) {
            cancelPress();
            compareX = sensorTiltX;
            compareY = sensorTiltY;
            liveStyle = style;
            style = original;
        } else if (original == null && liveStyle != null) {
            style = liveStyle;
            liveStyle = null;
            applyTilt();
        } else return;
        dirty = true;
        postInvalidateOnAnimation();
    }

    void update(GlassStyle next, boolean light) {
        compare(null);
        if (this.light != light) wallpaper.discardDisplayList();
        if (this.light != light || !style.equals(next)) { dirty = true; cancelPress(); }
        this.light = light;
        style = next;
        applyTilt();
        updateFlow();
        if (dirty || appliedBlur != next.blur) postInvalidateOnAnimation();
    }

    private void tiltFrame(float x, float y) {
        sensorTiltX = x;
        sensorTiltY = y;
        applyTilt();
    }

    private void animateKey() {
        effectDirty = true;
        postInvalidateOnAnimation();
    }

    private void applyTilt() {
        // Hold the same physical pose while comparing the two compositions.
        if (liveStyle != null) return;
        float x = dragTilt || draft ? dragTiltX : style.optics.horizontal(sensorTiltX);
        float y = dragTilt || draft ? dragTiltY : style.optics.vertical(sensorTiltY);
        if (x == tiltX && y == tiltY) return;
        tiltX = x;
        tiltY = y;
        effectDirty = true;
        postInvalidateOnAnimation();
    }

    void onDraftChange(Runnable listener) { onDraft = listener; }
    /** Called only after a person expands or collapses the local preview. */
    void onExpansionChange(Runnable listener) { onExpansion = listener; }
    boolean hasDraft() { return draft; }
    GlassStyle freeze(GlassStyle raw) { return raw.place(tiltX,tiltY); }

    void discardDraft() {
        if (!draft && !dragTilt) return;
        draft = dragTilt = false;
        applyTilt();
        updateFlow();
        if (onDraft != null) onDraft.run();
    }

    void updateFlow() {
        if (!draft && useShader && style.gravityActive() && hasWindowFocus() && isShown()
                && getWindowVisibility() == VISIBLE && getLocalVisibleRect(visible)) {
            flow.start();
        } else {
            flow.stop();
            if (sensorTiltX != 0 || sensorTiltY != 0) tiltFrame(0,0);
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) cancelPress();
        updateFlow();
    }

    @Override public void onVisibilityAggregated(boolean shown) {
        super.onVisibilityAggregated(shown);
        if (!shown) cancelPress();
        updateFlow();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        updateFlow();
    }

    void setBackspaceIcon(boolean enabled) {
        if (backspaceIcon == enabled) return;
        cancelPress();
        backspaceIcon = enabled;
        dirty = true;
        invalidate();
    }

    /** The sample has no IME connection. Its press is purely a local demonstration. */
    void setPressEnabled(boolean enabled) {
        if (pressEnabled == enabled) return;
        pressEnabled = enabled;
        cancelPress();
    }

    /** Settings pages with less vertical room start with the familiar two rows. */
    void setCompact(boolean compact) {
        if (this.compact == compact) return;
        this.compact = compact;
        if (compact) expanded = false;
        geometryChanged();
    }

    void setExpanded(boolean expanded) {
        if (this.expanded == expanded) return;
        this.expanded = expanded;
        geometryChanged();
    }

    boolean isExpanded() { return expanded; }

    /** 0 uses the normal calm backdrop. 1–3 are local contrast checks only. */
    void setBackdrop(int value) {
        int next = Math.max(0, Math.min(3, value));
        if (backdrop == next) return;
        backdrop = next;
        wallpaper.discardDisplayList();
        postInvalidateOnAnimation();
    }

    private void geometryChanged() {
        cancelPress();
        setContentDescription(expanded ? "键盘效果预览，横拖调光，收起底排" : "键盘效果预览，横拖调光，展开底排");
        wallpaper.discardDisplayList();
        keyboard.discardDisplayList();
        dirty = true;
        requestLayout();
        postInvalidateOnAnimation();
    }

    private int crop() { return expanded ? EXPANDED_CROP : compact ? COMPACT_CROP : CROP; }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Math.round(360 * getResources().getDisplayMetrics().density)
                : MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, resolveSize(Math.round(width * (crop() / (float) WIDTH)), heightSpec));
    }

    private void recordWallpaper(int scale) {
        if (wallpaper.getWidth() != WIDTH / scale || wallpaper.getHeight() != crop() / scale) {
            wallpaper.discardDisplayList();
            wallpaper.setPosition(0, 0, WIDTH / scale, crop() / scale);
            appliedBlur = -1;
        }
        if (!wallpaper.hasDisplayList()) {
            Canvas canvas = wallpaper.beginRecording();
            try {
                canvas.scale(1f / scale, 1f / scale);
                drawWallpaper(canvas);
            } finally { wallpaper.endRecording(); }
        }
        if (appliedBlur != style.blur) {
            float r = style.blur * 3.5f / scale;
            wallpaper.setRenderEffect(r == 0 ? null : RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP));
            appliedBlur = style.blur;
        }
    }

    private void recordLayers() {
        recordWallpaper(1);
        if (!keyboard.hasDisplayList()) {
            Canvas canvas = keyboard.beginRecording();
            try { drawSample(canvas, true); } finally { keyboard.endRecording(); }
        }
        if (dirty || material == null) {
            if (material == null) material = new GlassMaterial();
            material.configure(WIDTH, HEIGHT, 0, 28f, true, light, style,backspaceIcon);
            effectDirty = true;
            dirty = false;
        }
        if (effectDirty) {
            keyboard.setRenderEffect(material.effect(pulse.motion,shownX(),shownY(),bite.motion));
            effectDirty = false;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        int save = canvas.save();
        canvas.scale(getWidth() / (float) WIDTH, getHeight() / (float) crop());
        boolean hardware = useShader && canvas.isHardwareAccelerated();
        if (hardware) {
            try {
                recordLayers();
            } catch (RuntimeException unavailable) {
                useShader = hardware = false;
                flow.stop();
            }
        }
        if (hardware) {
            canvas.drawRenderNode(wallpaper);
            canvas.translate(0, -TOP);
            canvas.drawRenderNode(keyboard);
        } else {
            // Keep blur interactive at a fraction of the sample resolution.
            boolean backdrop = canvas.isHardwareAccelerated();
            if (backdrop) {
                try { recordWallpaper(4); }
                catch (RuntimeException unavailable) { backdrop = false; }
            }
            if (backdrop) {
                int layer = canvas.save();
                canvas.scale(4f, 4f);
                canvas.drawRenderNode(wallpaper);
                canvas.restoreToCount(layer);
            } else {
                drawWallpaper(canvas);
            }
            canvas.translate(0, -TOP);
            drawSample(canvas, false);
        }
        canvas.restoreToCount(save);
    }

    @Override protected void onDetachedFromWindow() {
        flow.stop();
        tiltX = tiltY = sensorTiltX = sensorTiltY = dragTiltX = dragTiltY = 0f;
        cancelPress();
        wallpaper.discardDisplayList();
        keyboard.discardDisplayList();
        wallpaper.setRenderEffect(null);
        keyboard.setRenderEffect(null);
        appliedBlur = -1;
        material = null;
        effectDirty = true;
        dirty = true;
        super.onDetachedFromWindow();
    }

    // Contrast backgrounds stay within the local sample. They neither inspect
    // the foreground editor nor feed any data back to the settings page.
    private void drawWallpaper(Canvas c) {
        if (backdrop == 1) {
            c.drawColor(Color.WHITE);
        } else if (backdrop == 2) {
            c.drawColor(Color.BLACK);
        } else if (backdrop == 3) {
            paint.setShader(new LinearGradient(0,0,WIDTH,crop(),
                    new int[] {0xff385d86,0xffa275b9,0xffe9a57e,0xff1d6e82},null,Shader.TileMode.CLAMP));
            c.drawRect(0,0,WIDTH,crop(),paint);
            paint.setShader(new RadialGradient(244,crop()*0.82f,360,
                    new int[] {0xffffdc84,0x00ffdc84},null,Shader.TileMode.CLAMP));
            c.drawCircle(244,crop()*0.82f,360,paint);
            paint.setShader(new RadialGradient(1012,164,280,
                    new int[] {0xffff8a8a,0x00ff8a8a},null,Shader.TileMode.CLAMP));
            c.drawCircle(1012,164,280,paint);
            paint.setShader(null);
        } else {
            c.drawColor(light ? 0xfffafaff : 0xff23242a);
            paint.setColor(light ? 0xffe3e6ed : 0xff333540);
            c.drawRoundRect(62,116,595,157,20,20,paint);
            c.drawRoundRect(458,368,1180,422,27,27,paint);
        }
    }

    private float shownX() {
        return liveStyle == null ? tiltX : style.optics.horizontal(compareX);
    }

    private float shownY() {
        return liveStyle == null ? tiltY : style.optics.vertical(compareY);
    }

    private void drawSample(Canvas c, boolean source) {
        float tiltX = shownX(), tiltY = shownY();
        int paper = source ? 0xffe0e1e6 : light ? 0xffd9dce0 : 0xff0f1010;
        int cap = source ? 0xfffcfcfc : light ? 0xeaffffff : 0x2affffff;
        int ink = source || light ? 0xff191919 : 0xffededed;
        int accent = source ? 0xff26a86b : style.accent;
        paint.setColor(paper);
        if (!source) paint.setAlpha(255 - Math.round(style.transmission() * (light ? 66f : 111f)));
        c.drawRect(0, 0, WIDTH, HEIGHT, paint);
        if (!source && style.gradient != 0 && style.strength > 0) {
            // Approximation for devices that cannot run the live AGSL preview.
            float x = WIDTH * tiltX, y = crop() * tiltY;
            int[] stops = GradientPalette.stops(style);
            paint.setShader(switch (style.optics.shape()) {
                case 1 -> new RadialGradient(WIDTH*.52f+x,crop()*.47f+y,WIDTH*.60f,stops,null,Shader.TileMode.CLAMP);
                case 2 -> new LinearGradient(x+600,y,x+220,y+160,stops,null,Shader.TileMode.MIRROR);
                case 3 -> new LinearGradient(x,y,x+38,crop()+y,
                        new int[]{stops[2],stops[0],stops[1],stops[3]},new float[]{0,.44f,.55f,1},Shader.TileMode.CLAMP);
                case 4 -> new RadialGradient(x+212,y+160,WIDTH*.8f,
                        new int[]{stops[3],stops[1],stops[2],stops[0]},null,Shader.TileMode.CLAMP);
                case 5 -> new LinearGradient(x,y,WIDTH+x,crop()+y,
                        new int[]{stops[3],stops[1],stops[0],stops[2]},new float[]{0,.35f,.45f,1},Shader.TileMode.CLAMP);
                default -> style.gradient >= GlassStyle.FIRST_PAINTING
                        ? GradientPalette.painting(stops,x,y,WIDTH,crop())
                        : new LinearGradient(x,y,WIDTH+x,crop()+y,stops,null,Shader.TileMode.CLAMP);
            });
            paint.setAlpha(Math.round(style.tintStrength()*(light ? 74f : 64f)));
            c.drawRect(0,0,WIDTH,HEIGHT,paint);
            paint.setShader(null);
        }
        paint.setColor(source || light ? 0xfffcfcfc : cap);
        c.drawRoundRect(18, 71, 230, 184, 22, 22, paint);
        paint.setTextSize(68);
        paint.setColor(accent);
        c.drawText("雾光", 124, 151, paint);
        paint.setColor(ink);
        c.drawText("午后", 362, 151, paint);
        c.drawText("微光", 598, 151, paint);
        c.drawText("五光十色", 912, 151, paint);
        drawExpand(c,ink);
        paint.setStyle(Paint.Style.FILL);
        float radius = source ? 17f : style.roundness * 3.5f;
        LinearGradient edge = !source && style.shine > 0 && (tiltX != 0 || tiltY != 0)
                ? new LinearGradient(-tiltX*255,-tiltY*400,tiltX*255,tiltY*400,
                        0x70334a60,0xe0ffffff,Shader.TileMode.CLAMP) : null;
        // The Canvas fallback uses the same two pigments and fade timing.
        LinearGradient streak = null;
        if (!source && style.shine > 0 && pulse.motion.active()) {
            boolean tinted = style.gradient != 0 && style.strength > 0;
            int[] stops = GradientPalette.stops(style);
            int a = tinted ? stops[1] : Color.WHITE, b = tinted ? stops[2] : Color.WHITE;
            streak = new LinearGradient(-48,-69,48,69,
                    new int[]{a,a & 0xffffff,b & 0xffffff,b},
                    new float[]{0,.36f,.64f,1},Shader.TileMode.CLAMP);
        }
        int count = compact && !expanded ? 2 : ROWS.length;
        for (int row = 0; row < count; row++) {
            String letters = ROWS[row];
            float y = rowY(row);
            if (row == 2) drawFunctionKey(c,90,y,true,source,ink,radius);
            paint.setTextSize(67);
            for (int i = 0; i < letters.length(); i++) {
                float x = keyX(row,i);
                float amount = source ? 0f : pressAmount(x,y);
                int save = amount == 0f ? -1 : c.save();
                if (save >= 0) {
                    c.translate(0f,7f*amount);
                    c.scale((108f-14f*amount)/108f,(153f-14f*amount)/153f,x,y);
                }
                paint.setColor(cap);
                c.drawRoundRect(x-54, y-78, x+54, y+75, radius, radius, paint);
                if (amount > 0f) {
                    paint.setColor(light ? 0xff0d1b27 : 0xff000000);
                    paint.setAlpha(Math.round((light ? 45f : 77f)*amount));
                    c.drawRoundRect(x-53, y-77, x+53, y+74, radius, radius, paint);
                }
                if (!source && style.shine > 0) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(3f);
                    paint.setColor(light ? 0xff93aabb : 0xffffffff);
                    paint.setAlpha(Math.round(style.edgeLight() * (light ? 22.5f : 42.5f)));
                    c.drawRoundRect(x-53, y-77, x+53, y+74, radius, radius, paint);
                    if (edge != null) {
                        int local = c.save();
                        c.translate(x,y);
                        paint.setShader(edge);
                        paint.setAlpha(Math.round(Math.min(1f,Math.abs(tiltX)*4+Math.abs(tiltY)*5)*220));
                        c.drawRoundRect(-53,-77,53,74,radius,radius,paint);
                        paint.setShader(null);
                        c.restoreToCount(local);
                    }
                    if (amount > 0f) {
                        paint.setStrokeWidth(4f);
                        paint.setColor(light ? 0xff71879a : Color.WHITE);
                        paint.setAlpha(Math.round(style.shine*1.65f*amount));
                        c.drawLine(x-33,y+68,x+33,y+68,paint);
                    }
                    if (streak != null) {
                        float glow = x == pulse.motion.glowX && y == pulse.motion.glowY
                                ? pulse.motion.glow : style.gradient != 0 && style.strength > 0 ? amount : 0f;
                        if (glow > 0f) {
                            int local = c.save();
                            c.translate(x,y);
                            paint.setShader(streak);
                            paint.setStrokeWidth(4f);
                            paint.setAlpha(Math.round(Math.min(1f,style.edgeLight())*glow*195));
                            c.drawRoundRect(-53,-77,53,74,radius,radius,paint);
                            paint.setShader(null);
                            c.restoreToCount(local);
                        }
                    }
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setColor(ink);
                c.drawText(letters, i, i+1, x, y+23, paint);
                if (save >= 0) c.restoreToCount(save);
            }
            if (row == 2) drawFunctionKey(c,1182,y,false,source,ink,radius);
        }
        if (expanded) drawBottomRow(c,source,cap,ink,radius);
    }

    private void drawExpand(Canvas c,int ink) {
        paint.setColor(ink);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(10);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        path.rewind();
        if (expanded) {
            path.moveTo(1157,141);
            path.lineTo(1183,115);
            path.lineTo(1209,141);
        } else {
            path.moveTo(1157,115);
            path.lineTo(1183,141);
            path.lineTo(1209,115);
        }
        c.drawPath(path,paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawFunctionKey(Canvas c,float x,float y,boolean shift,boolean source,int ink,float radius) {
        int face = !shift && trackingDelete ? 0xfffcfcfc : 0xffb7bcc4;
        paint.setColor(source ? face : light ? 0xffdae1e9 : 0x48ffffff);
        c.drawRoundRect(x-76,y-78,x+76,y+75,radius,radius,paint);
        // System fonts disagree on the size and baseline of the Shift and Delete symbols.
        int save = c.save();
        c.translate(x,y-2);
        paint.setColor(ink);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(5.5f);
        path.rewind();
        if (shift) {
            path.moveTo(-30,4);
            path.lineTo(0,-26);
            path.lineTo(30,4);
            path.lineTo(13,4);
            path.lineTo(13,26);
            path.lineTo(-13,26);
            path.lineTo(-13,4);
        } else if (!source && backspaceIcon) {
            // Software fallback only. Hardware uses the same icon shader as the IME.
            c.translate(-0.5f,2f);
            Paint.Join join = paint.getStrokeJoin();
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(5.4f);
            path.addArc(-20.75f,-26.5f,32.25f,26.5f,218f,284f);
            path.lineTo(5.75f,0);
            path.close();
            c.drawPath(path,paint);
            paint.setStrokeJoin(join);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(-28.85f,0,6.35f,paint);
            c.drawOval(2.85f,-18f,10.85f,-9.3f,paint);
            c.restoreToCount(save);
            return;
        } else {
            path.moveTo(-33,0);
            path.lineTo(-14,-22);
            path.lineTo(30,-22);
            path.lineTo(30,22);
            path.lineTo(-14,22);
            c.drawLine(-3,-10,17,10,paint);
            c.drawLine(-3,10,17,-10,paint);
        }
        path.close();
        c.drawPath(path,paint);
        paint.setStyle(Paint.Style.FILL);
        c.restoreToCount(save);
    }

    private void drawBottomRow(Canvas c,boolean source,int cap,int ink,float radius) {
        float y = 837f;
        drawBottomKey(c,100.5f,y,167,"123",source,cap,ink,radius);
        drawBottomKey(c,256,y,105,"☺",source,cap,ink,radius);
        drawBottomKey(c,381,y,105,"，",source,cap,ink,radius);
        drawBottomKey(c,651.5f,y,393,"空格",source,cap,ink,radius);
        drawBottomKey(c,928.5f,y,121,"拼",source,cap,ink,radius);
        // The inactive return key is part of the same glass surface. Keeping
        // it on this path makes the preview match WeType's calm "确定" state.
        drawBottomKey(c,1132.5f,y,247,"确定",source,cap,ink,radius);
    }

    private void drawBottomKey(Canvas c,float x,float y,float width,String label,boolean source,int cap,int ink,float radius) {
        paint.setColor("空格".equals(label) ? cap : source ? 0xffb7bcc4 : light ? 0xffe7ebef : 0x42ffffff);
        c.drawRoundRect(x-width/2,y-78,x+width/2,y+75,radius,radius,paint);
        paint.setColor(ink);
        if ("☺".equals(label)) {
            // Draw a monochrome outline like WeType. The system emoji font
            // may replace this symbol with an unreadable coloured bitmap.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5f);
            c.drawCircle(x,y,28f,paint);
            c.drawArc(x-17,y-15,x+17,y+16,25f,130f,false,paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(x-9,y-8,3.4f,paint);
            c.drawCircle(x+9,y-8,3.4f,paint);
            return;
        }
        paint.setTextSize(label.length() > 1 ? 42 : 54);
        c.drawText(label,x,y+20,paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (liveStyle != null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = tiltX;
                startY = tiltY;
                downX = event.getX();
                downY = event.getY();
                expandDown = expandAt(downX,downY);
                dragTilt = false;
                if (backspaceAt(downX,downY)) {
                    flow.typing();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    deletePressed(true);
                } else if (!expandDown && pressAt(downX,downY)) {
                    flow.typing();
                    trackingPress = true;
                    setPressed(pressEnabled);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX()-downX, dy = event.getY()-downY;
                if (!dragTilt && !expandDown && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                    dragTilt = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    cancelPress();
                }
                if (dragTilt) {
                    dragTiltX = Math.max(-0.22f,Math.min(0.22f,startX+dx/getWidth()*0.44f));
                    dragTiltY = Math.max(-0.18f,Math.min(0.18f,startY+dy/getHeight()*0.36f));
                    applyTilt();
                } else if (trackingDelete) {
                    bite.selected(-dy > 90f*getHeight()/crop());
                } else if (trackingPress) pressAt(event.getX(),event.getY());
                return true;
            case MotionEvent.ACTION_UP:
                if (dragTilt) {
                    dragTilt = false;
                    draft = true;
                    // Show the same quantized position that a saved theme will use.
                    dragTiltX = Math.round(dragTiltX*1000)*.001f;
                    dragTiltY = Math.round(dragTiltY*1000)*.001f;
                    applyTilt();
                    updateFlow();
                    if (onDraft != null) onDraft.run();
                } else if (trackingDelete) {
                    deletePressed(false);
                } else if (expandDown && expandAt(event.getX(),event.getY())) {
                    performClick();
                } else if (trackingPress) {
                    trackingPress = false;
                    setPressed(false);
                    flow.typing();
                    pulse.up();
                }
                expandDown = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (dragTilt) {
                    dragTilt = false;
                    dragTiltX = startX;
                    dragTiltY = startY;
                    applyTilt();
                }
                dragTilt = false;
                expandDown = false;
                cancelPress();
                return true;
            default:
                return trackingPress || trackingDelete;
        }
    }

    @Override public boolean performClick() {
        setExpanded(!expanded);
        if (onExpansion != null) onExpansion.run();
        super.performClick();
        return true;
    }

    /** Convert the crop-local touch point back to the shader's design coordinates. */
    private boolean pressAt(float touchX, float touchY) {
        float scaleX = getWidth() / (float) WIDTH;
        float scaleY = getHeight() / (float) crop();
        if (scaleX <= 0f || scaleY <= 0f) return false;
        float x = touchX / scaleX;
        float y = touchY / scaleY + TOP;
        int count = compact && !expanded ? 2 : ROWS.length;
        for (int row = 0; row < count; row++) {
            float centerY = rowY(row);
            if (Math.abs(y-centerY) > 78f) continue;
            for (int column = 0; column < ROWS[row].length(); column++) {
                float centerX = keyX(row,column);
                if (Math.abs(x-centerX) <= 54f) {
                    if (pressEnabled) pulse.down(centerX,centerY);
                    return true;
                }
            }
        }
        pulse.cancel();
        return false;
    }

    private float pressAmount(float x, float y) {
        if (pulse.motion.x != x || pulse.motion.y != y) return 0f;
        return Math.max(-0.16f,Math.min(1f,pulse.motion.depth));
    }

    // Only this self-drawn, disconnected sample uses a touch threshold.
    // The installed keyboard follows the host's own clear hint.
    private boolean backspaceAt(float x,float y) {
        if (!backspaceIcon || !pressEnabled || !useShader || compact && !expanded
                || getWidth() <= 0 || getHeight() <= 0) return false;
        return Math.abs(x*WIDTH/getWidth()-1182f) <= 76f
                && Math.abs(y*crop()/getHeight()+TOP-651f) <= 76f;
    }

    private void deletePressed(boolean down) {
        trackingDelete = down;
        keyboard.discardDisplayList();
        invalidate();
        bite.pressed(down);
    }

    private void cancelPress() {
        trackingPress = false;
        if (trackingDelete) deletePressed(false);
        bite.cancel();
        setPressed(false);
        pulse.cancel();
    }

    private static float rowY(int row) { return row == 0 ? 280f : row == 1 ? 465f : 651f; }

    private boolean expandAt(float touchX,float touchY) {
        float scaleX = getWidth() / (float) WIDTH;
        float scaleY = getHeight() / (float) crop();
        if (scaleX <= 0 || scaleY <= 0) return false;
        float x = touchX / scaleX, y = touchY / scaleY + TOP;
        return x >= 1120 && y >= 58 && y <= 192;
    }

    private static float keyX(int row, int column) {
        return 126f*column + (row == 0 ? 69f+Math.min(column,1) : row == 1 ? 131f
                : 256f+Math.min(column,2));
    }
}
