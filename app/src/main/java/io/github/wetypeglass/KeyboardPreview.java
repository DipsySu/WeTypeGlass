package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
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
    // checks. The visible crop contains just the suggestion strip and two rows.
    private static final int WIDTH = 1272, HEIGHT = 1008, TOP = 36, CROP = 520;
    private static final String[] ROWS = {"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
    private final RenderNode wallpaper = new RenderNode("GlassPreviewBackdrop");
    private final RenderNode keyboard = new RenderNode("GlassPreviewKeys");
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final PressPulse pulse = new PressPulse((x,y,depth) -> {
        pressX = x;
        pressY = y;
        pressDepth = depth;
        postInvalidateOnAnimation();
    });
    private GlassStyle style = GlassStyle.DEFAULT;
    // Software GPU emulation can stall the first frame for seconds compiling
    // the full keyboard shader. Draw the known sample geometry directly there.
    private boolean light, dirty = true, pressEnabled = true, trackingPress;
    private boolean useShader = !"ranchu".equals(Build.HARDWARE) && !"goldfish".equals(Build.HARDWARE);
    private int appliedBlur = -1;
    private float pressX = -1f, pressY = -1f, pressDepth;
    private float appliedPressX = Float.NaN, appliedPressY = Float.NaN, appliedPressDepth = Float.NaN;
    private GlassMaterial material;

    KeyboardPreview(Context context) {
        super(context);
        setContentDescription("键盘效果预览");
        setForceDarkAllowed(false);
        float radius = 20f * getResources().getDisplayMetrics().density;
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline out) {
                out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        paint.setTextAlign(Paint.Align.CENTER);
        wallpaper.setPosition(0, 0, WIDTH, CROP);
        keyboard.setPosition(0, 0, WIDTH, HEIGHT);
    }

    void update(GlassStyle next, boolean light) {
        if (this.light != light) wallpaper.discardDisplayList();
        if (this.light != light || !style.equals(next)) { dirty = true; cancelPress(); }
        this.light = light;
        style = next;
        if (dirty || appliedBlur != next.blur) postInvalidateOnAnimation();
    }

    /** The sample has no IME connection. Its press is purely a local demonstration. */
    void setPressEnabled(boolean enabled) {
        if (pressEnabled == enabled) return;
        pressEnabled = enabled;
        cancelPress();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Math.round(360 * getResources().getDisplayMetrics().density)
                : MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, resolveSize(Math.round(width * (CROP / (float) WIDTH)), heightSpec));
    }

    private void recordWallpaper(int scale) {
        if (wallpaper.getWidth() != WIDTH / scale) {
            wallpaper.discardDisplayList();
            wallpaper.setPosition(0, 0, WIDTH / scale, CROP / scale);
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
            material = GlassMaterial.prepare(WIDTH, HEIGHT, 0, 28f, true, light, style);
            appliedPressX = appliedPressY = appliedPressDepth = Float.NaN;
            dirty = false;
        }
        if (appliedPressX != pressX || appliedPressY != pressY || appliedPressDepth != pressDepth) {
            keyboard.setRenderEffect(material.effect(pressX,pressY,pressDepth));
            appliedPressX = pressX;
            appliedPressY = pressY;
            appliedPressDepth = pressDepth;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        int save = canvas.save();
        canvas.scale(getWidth() / (float) WIDTH, getHeight() / (float) CROP);
        boolean hardware = useShader && canvas.isHardwareAccelerated();
        if (hardware) {
            try {
                recordLayers();
            } catch (RuntimeException unavailable) {
                useShader = hardware = false;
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
        cancelPress();
        wallpaper.discardDisplayList();
        keyboard.discardDisplayList();
        wallpaper.setRenderEffect(null);
        keyboard.setRenderEffect(null);
        appliedBlur = -1;
        material = null;
        appliedPressX = appliedPressY = appliedPressDepth = Float.NaN;
        dirty = true;
        super.onDetachedFromWindow();
    }

    // Use a neutral page behind the sample. The keyboard shader supplies the
    // selected palette, so Original and 0% do not inherit a demo-only gradient.
    private void drawWallpaper(Canvas c) {
        c.drawColor(light ? 0xfffafaff : 0xff23242a);
        paint.setColor(light ? 0xffe3e6ed : 0xff333540);
        c.drawRoundRect(62,116,595,157,20,20,paint);
        c.drawRoundRect(458,368,1180,422,27,27,paint);
    }

    private void drawSample(Canvas c, boolean source) {
        int paper = source ? 0xffe0e1e6 : light ? 0xffd9dce0 : 0xff0f1010;
        int cap = source ? 0xfffcfcfc : light ? 0xeaffffff : 0x2affffff;
        int ink = source || light ? 0xff191919 : 0xffededed;
        int accent = source ? 0xff26a86b : style.accent;
        paint.setColor(paper);
        if (!source) paint.setAlpha(255 - Math.round(style.transmission() * (light ? 66f : 111f)));
        c.drawRect(0, 0, WIDTH, HEIGHT, paint);
        if (!source && style.gradient != 0 && style.strength > 0) {
            // Approximation for devices that cannot run the live AGSL preview.
            paint.setShader(new LinearGradient(0,0,WIDTH,CROP,GradientPalette.stops(style),
                    null,Shader.TileMode.CLAMP));
            paint.setAlpha(Math.round(style.strength*(light ? 0.74f : 0.64f)));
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
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(10);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        path.rewind();
        path.moveTo(1157, 115);
        path.lineTo(1183, 141);
        path.lineTo(1209, 115);
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(67);
        float radius = source ? 17f : style.roundness * 3.5f;
        for (int row = 0; row < ROWS.length; row++) {
            String letters = ROWS[row];
            float y = rowY(row);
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
                    paint.setAlpha(Math.round(style.shine * (light ? 0.45f : 0.85f)));
                    c.drawRoundRect(x-53, y-77, x+53, y+74, radius, radius, paint);
                    if (amount > 0f) {
                        paint.setStrokeWidth(4f);
                        paint.setColor(light ? 0xff71879a : Color.WHITE);
                        paint.setAlpha(Math.round(style.shine*1.65f*amount));
                        c.drawLine(x-33,y+68,x+33,y+68,paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setColor(ink);
                c.drawText(letters, i, i+1, x, y+23, paint);
                if (save >= 0) c.restoreToCount(save);
            }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!pressEnabled) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!pressAt(event.getX(),event.getY())) return false;
                trackingPress = true;
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!trackingPress) return false;
                pressAt(event.getX(),event.getY());
                return true;
            case MotionEvent.ACTION_UP:
                if (!trackingPress) return false;
                trackingPress = false;
                setPressed(false);
                boolean activated = pressX >= 0f && pressY >= 0f;
                pulse.up();
                if (activated) performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (!trackingPress) return false;
                cancelPress();
                return true;
            default:
                return trackingPress;
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    /** Convert the crop-local touch point back to the shader's design coordinates. */
    private boolean pressAt(float touchX, float touchY) {
        float scaleX = getWidth() / (float) WIDTH;
        float scaleY = getHeight() / (float) CROP;
        if (scaleX <= 0f || scaleY <= 0f) return false;
        float x = touchX / scaleX;
        float y = touchY / scaleY + TOP;
        // Only the two visible alpha rows belong to the interactive sample.
        for (int row = 0; row < 2; row++) {
            float centerY = rowY(row);
            if (Math.abs(y-centerY) > 78f) continue;
            for (int column = 0; column < ROWS[row].length(); column++) {
                float centerX = keyX(row,column);
                if (Math.abs(x-centerX) <= 54f) {
                    pulse.down(centerX,centerY);
                    return true;
                }
            }
        }
        pulse.cancel();
        pressX = pressY = -1f;
        return false;
    }

    private float pressAmount(float x, float y) {
        if (pressX != x || pressY != y) return 0f;
        return Math.max(-0.16f,Math.min(1f,pressDepth));
    }

    private void cancelPress() {
        trackingPress = false;
        setPressed(false);
        pressX = pressY = -1f;
        pulse.cancel();
    }

    private static float rowY(int row) { return row == 0 ? 280f : row == 1 ? 465f : 651f; }

    private static float keyX(int row, int column) {
        return 126f*column + (row == 0 ? 69f+Math.min(column,1) : row == 1 ? 131f
                : 256f+Math.min(column,2));
    }
}
