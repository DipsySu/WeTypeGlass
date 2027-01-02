package io.github.wetypeglass;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;

/** A private Canvas-only share card. The caller owns both preview bitmaps. */
final class ThemePoster {
    static final int WIDTH = 1080;
    static final int HEIGHT = 1800;
    private static final float MARGIN = 105f;

    private ThemePoster() { }

    static Bitmap render(String name, ThemeSettings settings, Bitmap light, Bitmap dark) {
        if (settings == null || light == null || dark == null || light.isRecycled() || dark.isRecycled()) {
            throw new IllegalArgumentException("A theme and two live previews are required");
        }
        Bitmap output = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        TextPaint text = new TextPaint(paint);
        String title = tidy(name);
        GlassStyle primary = settings.light.ramp==null && settings.light.photo==null
                && (settings.dark.ramp!=null || settings.dark.photo!=null) ? settings.dark : settings.light;
        int[] stops = GradientPalette.stops(primary);

        drawBackground(canvas, paint, stops);
        drawMasthead(canvas, paint, text, title, stops);
        drawPreview(canvas, paint, text, light, settings.light, 225, "浅色");
        drawPreview(canvas, paint, text, dark, settings.dark, 951, "深色");
        text.setTextSize(27);
        text.setColor(0xff465e73);
        text.setLetterSpacing(.05f);
        canvas.drawText("WeTypeGlass",MARGIN,1730,text);
        int[] dots = primary.ramp == null ? stops : GradientPalette.nodeColors(primary.ramp);
        for (int i=0;i<dots.length;i++) {
            paint.setColor(dots[i]);
            canvas.drawCircle(WIDTH-MARGIN-15-(dots.length-1-i)*41,1720,15,paint);
        }
        return output;
    }

    private static void drawBackground(Canvas canvas, Paint paint, int[] stops) {
        int pale = blend(stops[0], Color.WHITE, .83f);
        int middle = blend(stops[1], stops[2], .52f);
        int deep = blend(stops[3], 0xff162a3a, .35f);
        paint.setShader(new LinearGradient(0, 0, WIDTH, HEIGHT,
                new int[]{pale, blend(middle, 0xffffffff, .72f), pale},
                new float[]{0f, .54f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, WIDTH, HEIGHT, paint);
        paint.setShader(new LinearGradient(-120, 250, WIDTH * .78f, HEIGHT * .74f,
                new int[]{withAlpha(middle, 75), withAlpha(deep, 8)}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(WIDTH * .78f, 330, 500, paint);
        canvas.drawCircle(WIDTH * .16f, HEIGHT * .78f, 440, paint);
        paint.setShader(null);
        paint.setColor(0x16ffffff);
        canvas.drawCircle(WIDTH * .84f, 140, 188, paint);
    }

    private static void drawMasthead(Canvas canvas, Paint paint, TextPaint text, String title, int[] stops) {
        paint.setShader(new LinearGradient(MARGIN,62,MARGIN+46,102,
                new int[]{stops[0],stops[2],stops[3]},null,Shader.TileMode.CLAMP));
        canvas.drawCircle(MARGIN+25,82,25,paint);
        paint.setShader(null);
        paint.setColor(0xafffffff);
        canvas.drawCircle(MARGIN+17,74,9,paint);
        text.setColor(0xff385066);
        text.setTextSize(29);
        text.setLetterSpacing(.10f);
        canvas.drawText("雾光主题",MARGIN+70,93,text);
        text.setLetterSpacing(0f);
        text.setColor(0xff162f47);
        text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        float space = WIDTH-2*MARGIN;
        text.setTextSize(fit(text,title,space,72,35));
        canvas.drawText(ellipsize(text,title,space),MARGIN,187,text);
        text.setTypeface(android.graphics.Typeface.DEFAULT);
    }

    private static void drawPreview(Canvas canvas, Paint paint, TextPaint text, Bitmap image,
                                    GlassStyle style, float top, String label) {
        float w = WIDTH-2*MARGIN;
        float h = w*image.getHeight()/image.getWidth();
        RectF target = new RectF(MARGIN,top+55,WIDTH-MARGIN,top+55+h);
        text.setTextSize(31);
        text.setColor(0xff2a4159);
        canvas.drawText(label,MARGIN,top+30,text);
        text.setTextSize(27);
        text.setColor(0xff465e73);
        String palette = GradientPalette.label(style);
        if (style.ramp != null) palette += "渐变  ·  "+style.ramp.angle()+"°";
        String detail = palette+"  ·  "+GlassStyle.Finish.values()[style.optics.finish()].title;
        canvas.drawText(detail,WIDTH-MARGIN-text.measureText(detail),top+30,text);
        paint.setShadowLayer(30,0,12,0x3014314a);
        paint.setColor(0xffffffff);
        canvas.drawRoundRect(target,46,46,paint);
        paint.clearShadowLayer();
        int checkpoint = canvas.save();
        Path clip = new Path();
        clip.addRoundRect(target,46,46,Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawBitmap(image,null,target,paint);
        canvas.restoreToCount(checkpoint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(0x70ffffff);
        canvas.drawRoundRect(target,46,46,paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static String tidy(String name) {
        if (name == null) return "未命名主题";
        String trimmed = name.trim();
        return trimmed.isEmpty() ? "未命名主题" : trimmed;
    }

    private static float fit(TextPaint paint, String value, float available, float preferred, float minimum) {
        for (float size = preferred; size >= minimum; size -= 2f) {
            paint.setTextSize(size);
            if (paint.measureText(value) <= available) return size;
        }
        return minimum;
    }

    private static String ellipsize(TextPaint paint, String value, float width) {
        return android.text.TextUtils.ellipsize(value, paint, width, android.text.TextUtils.TruncateAt.END).toString();
    }

    private static int withAlpha(int color, int alpha) { return (color & 0x00ffffff) | (alpha << 24); }

    private static int blend(int first, int second, float amount) {
        return Color.argb(Math.round(Color.alpha(first) + (Color.alpha(second) - Color.alpha(first)) * amount),
                Math.round(Color.red(first) + (Color.red(second) - Color.red(first)) * amount),
                Math.round(Color.green(first) + (Color.green(second) - Color.green(first)) * amount),
                Math.round(Color.blue(first) + (Color.blue(second) - Color.blue(first)) * amount));
    }
}
