package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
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
    private GlassStyle style = GlassStyle.DEFAULT;
    // Software GPU emulation can stall the first frame for seconds compiling
    // the full keyboard shader. Draw the known sample geometry directly there.
    private boolean light, dirty = true;
    private boolean useShader = !"ranchu".equals(Build.HARDWARE) && !"goldfish".equals(Build.HARDWARE);
    private int appliedBlur = -1;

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
        dirty |= this.light != light || style.transparency != next.transparency
                || style.roundness != next.roundness || style.shine != next.shine
                || style.accent != next.accent;
        this.light = light;
        style = next;
        if (dirty || appliedBlur != next.blur) postInvalidateOnAnimation();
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
        if (dirty) {
            keyboard.setRenderEffect(GlassMaterial.create(WIDTH, HEIGHT, 0, 28f, true, light, style));
            dirty = false;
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
        wallpaper.discardDisplayList();
        keyboard.discardDisplayList();
        wallpaper.setRenderEffect(null);
        keyboard.setRenderEffect(null);
        appliedBlur = -1;
        dirty = true;
        super.onDetachedFromWindow();
    }

    // Broad coloured folds behind the frosted surface make the difference
    // between reducing opacity and increasing blur visible while dragging.
    private void drawWallpaper(Canvas c) {
        paint.setShader(new LinearGradient(0, 0, WIDTH, CROP,
                new int[]{0xff609aca, 0xff345174, 0xff785773, 0xffdf9670},
                null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, WIDTH, CROP, paint);
        path.rewind();
        path.moveTo(0, 178);
        path.cubicTo(226, 12, 426, 368, 708, 298);
        path.cubicTo(918, 242, 932, 34, WIDTH, 83);
        path.lineTo(WIDTH, CROP);
        path.lineTo(0, CROP);
        path.close();
        paint.setShader(new LinearGradient(0, 210, WIDTH, 390,
                new int[]{0xff359a95, 0xff1a435c, 0xff484978, 0xff9c6b79},
                null, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        path.rewind();
        path.moveTo(0, 424);
        path.cubicTo(292, 550, 485, 149, 853, 343);
        path.cubicTo(1050, 448, 1187, 350, WIDTH, 286);
        path.lineTo(WIDTH, CROP);
        path.lineTo(0, CROP);
        path.close();
        paint.setShader(new LinearGradient(0, 370, WIDTH, 450,
                0xff183d59, 0xff50407c, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        paint.setShader(null);
    }

    private void drawSample(Canvas c, boolean source) {
        int paper = source ? 0xffe0e1e6 : light ? 0xffd9dce0 : 0xff0f1010;
        int cap = source ? 0xfffcfcfc : light ? 0xeaffffff : 0x2affffff;
        int ink = source || light ? 0xff191919 : 0xffededed;
        int accent = source ? 0xff26a86b : style.accent;
        paint.setColor(paper);
        if (!source) paint.setAlpha(255 - Math.round(style.transmission() * (light ? 66f : 111f)));
        c.drawRect(0, 0, WIDTH, HEIGHT, paint);
        paint.setColor(source || light ? 0xfffcfcfc : 0xff33383f);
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
            int y = row == 0 ? 280 : row == 1 ? 465 : 651;
            for (int i = 0; i < letters.length(); i++) {
                int x = 126 * i + (row == 0 ? 69 + Math.min(i, 1)
                        : row == 1 ? 131 : 256 + Math.min(i, 2));
                paint.setColor(cap);
                c.drawRoundRect(x-54, y-78, x+54, y+75, radius, radius, paint);
                if (!source && style.shine > 0) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(3f);
                    paint.setColor(light ? 0xff93aabb : 0xffffffff);
                    paint.setAlpha(Math.round(style.shine * (light ? 0.45f : 0.85f)));
                    c.drawRoundRect(x-53, y-77, x+53, y+74, radius, radius, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setColor(ink);
                c.drawText(letters, i, i+1, x, y+23, paint);
            }
        }
    }
}
