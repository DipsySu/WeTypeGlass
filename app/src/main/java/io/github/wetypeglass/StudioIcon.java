package io.github.wetypeglass;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** 设置页使用的轻量线性矢量图标。 */
final class StudioIcon extends Drawable {
    enum Kind {
        KEYBOARD, PHOTO, IMPORT, SHARE, BOOK, DOTS, SUN, MOON,
        UP, DOWN, RIGHT, CHECK, CLOSE, RESET, UNDO, REDO, BACKDROP
    }

    private final Kind kind;
    private final int size;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int color;
    private int alpha = 255;

    StudioIcon(Kind kind, int color, int sizePx) {
        this.kind = kind;
        this.color = color;
        this.size = Math.max(1, sizePx);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(1.8f);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float scale = Math.min(size, Math.min(b.width(), b.height())) / 24f;
        float ox = b.left + (b.width() - 24f * scale) / 2f;
        float oy = b.top + (b.height() - 24f * scale) / 2f;
        int saved = canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(scale, scale);
        paint.setColor(color);
        paint.setAlpha(alpha * Color.alpha(color) / 255);
        path.reset();
        switch (kind) {
            case KEYBOARD -> {
                canvas.drawRoundRect(1.5f, 4.5f, 22.5f, 19.5f, 3, 3, paint);
                for (int y = 9; y <= 12; y += 3) {
                    for (int i = 0; i < 5; i++) canvas.drawPoint(5.6f + i * 3.2f, y, paint);
                }
                line(canvas, 8, 15.5f, 16, 15.5f);
            }
            case PHOTO -> {
                canvas.drawRoundRect(2.5f,3.5f,21.5f,20.5f,4,4,paint);
                canvas.drawCircle(8,9,1.5f,paint);
                path.moveTo(3,17);
                path.lineTo(7.5f,13.25f);
                path.lineTo(11,16);
                path.lineTo(16.5f,10.5f);
                path.lineTo(21,15);
                canvas.drawPath(path,paint);
            }
            case IMPORT, SHARE -> {
                line(canvas, 3.5f, 13, 3.5f, 19);
                path.moveTo(3.5f, 19);
                path.quadTo(3.5f, 21, 5.5f, 21);
                path.lineTo(18.5f, 21);
                path.quadTo(20.5f, 21, 20.5f, 19);
                path.lineTo(20.5f, 13);
                canvas.drawPath(path, paint);
                if (kind == Kind.IMPORT) canvas.scale(1, -1, 12, 8.5f);
                line(canvas, 12, 2, 12, 15);
                line(canvas, 7, 7, 12, 2);
                line(canvas, 17, 7, 12, 2);
            }
            case BOOK -> {
                path.moveTo(5, 6);
                path.cubicTo(5, 4, 6.2f, 3, 8, 3);
                path.lineTo(16, 3);
                path.cubicTo(18, 3, 19, 4.2f, 19, 6);
                path.lineTo(19, 20);
                path.lineTo(12, 16.55f);
                path.lineTo(5, 20);
                path.close();
                canvas.drawPath(path, paint);
            }
            case DOTS -> {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(5, 12, 1.65f, paint);
                canvas.drawCircle(12, 12, 1.65f, paint);
                canvas.drawCircle(19, 12, 1.65f, paint);
                paint.setStyle(Paint.Style.STROKE);
            }
            case SUN -> {
                canvas.drawCircle(12, 12, 4.5f, paint);
                line(canvas, 12, 1, 12, 3.8f);
                line(canvas, 12, 20.2f, 12, 23);
                line(canvas, 1, 12, 3.8f, 12);
                line(canvas, 20.2f, 12, 23, 12);
                line(canvas, 4.2f, 4.2f, 6.2f, 6.2f);
                line(canvas, 17.8f, 17.8f, 19.8f, 19.8f);
                line(canvas, 4.2f, 19.8f, 6.2f, 17.8f);
                line(canvas, 17.8f, 6.2f, 19.8f, 4.2f);
            }
            case MOON -> {
                path.moveTo(20.9f, 14.7f);
                path.cubicTo(17, 16.4f, 12.6f, 15.4f, 10.2f, 12.8f);
                path.cubicTo(7.8f, 10.2f, 7.6f, 6, 9.3f, 3.1f);
                path.cubicTo(5.1f, 4.3f, 2.9f, 8.1f, 3.2f, 12.2f);
                path.cubicTo(3.7f, 18.2f, 8.8f, 21.8f, 14, 20.7f);
                path.cubicTo(17.2f, 20, 19.8f, 17.8f, 20.9f, 14.7f);
                canvas.drawPath(path, paint);
            }
            case UP -> {
                line(canvas, 5, 15, 12, 8);
                line(canvas, 12, 8, 19, 15);
            }
            case DOWN -> {
                line(canvas, 5.5f, 9, 12, 15.5f);
                line(canvas, 12, 15.5f, 18.5f, 9);
            }
            case RIGHT -> {
                line(canvas, 9, 5, 16, 12);
                line(canvas, 16, 12, 9, 19);
            }
            case CHECK -> {
                line(canvas, 5, 12, 9.5f, 16.5f);
                line(canvas, 9.5f, 16.5f, 19, 7);
            }
            case CLOSE -> {
                line(canvas, 6, 6, 18, 18);
                line(canvas, 6, 18, 18, 6);
            }
            case UNDO, REDO -> {
                if (kind == Kind.REDO) canvas.scale(-1, 1, 12, 12);
                line(canvas, 8, 3.5f, 3, 8.5f);
                line(canvas, 3, 8.5f, 8, 13.5f);
                path.moveTo(3, 8.5f);
                path.lineTo(14, 8.5f);
                path.cubicTo(18, 8.5f, 21, 11, 21, 14.5f);
                path.cubicTo(21, 18, 18.5f, 20, 14, 20);
                path.lineTo(11.5f, 20);
                canvas.drawPath(path, paint);
            }
            case RESET -> {
                path.moveTo(5, 9);
                path.cubicTo(6.8f, 5, 10, 3.5f, 13.5f, 4.2f);
                path.cubicTo(18.5f, 5.2f, 21, 9.5f, 20, 14);
                path.cubicTo(19, 18.5f, 14.5f, 21, 10.2f, 19.8f);
                path.cubicTo(7.5f, 19.2f, 5.5f, 17.2f, 4.8f, 15);
                canvas.drawPath(path, paint);
                line(canvas, 5, 3, 5, 9);
                line(canvas, 5, 9, 11, 9);
            }
            case BACKDROP -> {
                canvas.drawRoundRect(3, 4, 21, 20, 3, 3, paint);
                path.moveTo(3.5f, 16.5f);
                path.lineTo(9, 11.5f);
                path.lineTo(13.5f, 15.5f);
                path.lineTo(16.5f, 12.8f);
                path.lineTo(20.5f, 16.5f);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(15.8f, 8.5f, 1.35f, paint);
                paint.setStyle(Paint.Style.STROKE);
            }
        }
        canvas.restoreToCount(saved);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2) {
        c.drawLine(x1, y1, x2, y2, paint);
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void setAlpha(int value) {
        alpha = Math.max(0, Math.min(255, value));
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
