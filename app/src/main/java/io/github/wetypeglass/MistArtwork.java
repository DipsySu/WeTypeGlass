package io.github.wetypeglass;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Classic tiles use illustrated landscapes. Painting tiles use the actual palette. */
final class MistArtwork extends Drawable {
    private static final int[][] ART = {
            {0xfffbfcff,0xffe6ebf3,0xffbac8d7,0xff8b98a6},
            {0xffaac7f3,0xff4cc7bf,0xff496796,0xff553a80},
            {0xfffffaee,0xffffdfbd,0xffe9b5ae,0xffaa758b},
            {0xfffafce3,0xffdee9bf,0xffa6be8b,0xff63866a},
            {0xffffbd86,0xffdd7753,0xff246273,0xff0a1626},
            {0xffffefbf,0xffff9e76,0xffbc7095,0xff514588},
            {0xfff8fdff,0xff9af4ea,0xff66c5fa,0xff4f83f5},
            {0xfffff9fc,0xffffbee3,0xffc8a7ff,0xff86baff}
    };
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path clip = new Path();
    private final Path rear = new Path(), front = new Path(), foot = new Path();
    private final float radius;
    private final int id;
    private final Shader base, glow, hill, bank;
    private final ColorRamp ramp;
    private Shader directed;
    private int veil;
    private int alpha = 255;

    static MistArtwork swatch(int preset, GlassStyle style, float radiusPx) {
        return new MistArtwork(preset,style,radiusPx,false,true);
    }

    static MistArtwork sky(GlassStyle style, boolean light) {
        return new MistArtwork(style.gradient,style,0,true,light);
    }

    private MistArtwork(int preset, GlassStyle style, float radius, boolean sky, boolean light) {
        this.radius = radius;
        boolean painting = preset >= GlassStyle.FIRST_PAINTING;
        int[] p = painting ? GradientPalette.COLORS[preset]
                : preset == GlassStyle.CUSTOM ? style.customStops() : ART[preset];
        id = preset;
        ramp = preset == GlassStyle.CUSTOM ? style.ramp : null;
        if (ramp != null) {
            base = hill = bank = null;
            if (sky) {
                int neutral = light ? 0xfff1f3fa : 0xff151e2b;
                float amount = (light ? .63f : .27f)*style.strength/100f;
                veil = translucent(neutral,Math.round((1f-amount)*255));
            }
            glow = null;
        } else if (sky) {
            // Dissolve the same colours into the page, with a quiet band behind the title.
            float amount = preset==0 ? 0 : (light ? .63f : .27f)*style.strength/100f;
            int neutral = light ? 0xfff1f3fa : 0xff151e2b;
            int left = mix(neutral,p[1],amount), center = mix(neutral,p[2],amount);
            int right = mix(neutral,p[3],amount);
            base = new LinearGradient(0,30,100,46,new int[]{left,center,right},null,CLAMP);
            int mist = light ? 0xfffafbff : 0xff181e2b;
            glow = new LinearGradient(0,0,0,75,new int[]{translucent(mist,208),
                    translucent(mist,15),translucent(mist,105)},new float[]{0,.55f,1},CLAMP);
            hill = bank = null;
        } else if (painting) {
            base = GradientPalette.painting(p,0,0,100,75);
            glow = hill = bank = null;
        } else {
            // Normalized 100 by 75 canvas. Strength never bleaches unselected swatches.
            base = sunset() ? new LinearGradient(16,0,55,75,p,null,CLAMP)
                    : new LinearGradient(12,0,90,75,p,null,CLAMP);
            glow = new RadialGradient(sunset() ? 16 : 25,sunset() ? 24 : 8,sunset() ? 40 : 50,
                    p[0],translucent(p[0],0),CLAMP);
            hill = new LinearGradient(0,25,100,55,new int[]{p[1],p[2],p[3]},null,CLAMP);
            bank = new LinearGradient(0,26,90,68,p[2],p[3],CLAMP);
            landscape();
        }
    }

    private boolean sunset() { return id==4 || id==5; }

    private void landscape() {
        switch (id) {
            case 0 -> {
                rear.moveTo(-4,55); rear.quadTo(31,9,61,29); rear.quadTo(91,49,110,23);
                front.moveTo(-6,72); front.cubicTo(23,53,55,85,106,18);
            }
            case 1 -> {
                rear.moveTo(-2,57); rear.cubicTo(36,45,27,9,76,21); rear.quadTo(95,25,107,12);
                front.moveTo(-5,49); front.cubicTo(53,78,51,16,104,39);
            }
            case 2 -> {
                rear.moveTo(-2,16); rear.cubicTo(22,2,38,31,57,33); rear.cubicTo(76,35,90,32,103,16);
                front.moveTo(-2,22); front.quadTo(16,11,48,42); front.quadTo(80,73,105,46);
            }
            case 3 -> {
                rear.moveTo(-4,44); rear.quadTo(16,8,53,31); rear.quadTo(90,54,104,11);
                front.moveTo(-3,60); front.cubicTo(34,64,59,13,108,34);
            }
            case 4 -> {
                rear.moveTo(-3,38); rear.quadTo(13,27,33,32); rear.quadTo(53,37,74,22); rear.lineTo(106,29);
                front.moveTo(-3,54); front.cubicTo(35,19,50,69,107,20);
            }
            case 5 -> {
                rear.moveTo(-5,44); rear.quadTo(20,55,53,30); rear.quadTo(86,5,106,32);
                front.moveTo(-5,55); front.quadTo(17,38,40,51); front.cubicTo(62,66,75,26,105,36);
            }
            case 6 -> {
                rear.moveTo(-5,58); rear.quadTo(15,62,45,30); rear.quadTo(75,-2,105,16);
                front.moveTo(-4,48); front.cubicTo(36,89,67,3,105,34);
            }
            default -> {
                rear.moveTo(-8,31); rear.cubicTo(18,0,47,66,78,26); rear.quadTo(93,7,111,15);
                front.moveTo(-9,43); front.cubicTo(47,85,62,11,106,39);
            }
        }
        foot.moveTo(-8,71); foot.cubicTo(27,69,56,25,110,57);
        for (Path shape : new Path[]{rear,front,foot}) {
            shape.lineTo(110,82);
            shape.lineTo(-10,82);
            shape.close();
        }
    }

    @Override protected void onBoundsChange(Rect bounds) {
        if (ramp != null && !bounds.isEmpty())
            directed = GradientPalette.nodeGradient(ramp,0,0,bounds.width(),bounds.height());
        clip.rewind();
        clip.addRoundRect(bounds.left,bounds.top,bounds.right,bounds.bottom,radius,radius,Path.Direction.CW);
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        int save = canvas.save();
        canvas.clipPath(clip);
        canvas.translate(b.left,b.top);
        if (directed != null) {
            paint.setShader(directed);
            paint.setAlpha(alpha);
            canvas.drawRect(0,0,b.width(),b.height(),paint);
            paint.setShader(null);
            if (veil != 0) {
                paint.setColor(veil);
                paint.setAlpha(Color.alpha(veil)*alpha/255);
                canvas.drawRect(0,0,b.width(),b.height(),paint);
            }
            canvas.restoreToCount(save);
            return;
        }
        canvas.scale(b.width()/100f,b.height()/75f);
        paint.setShader(base);
        paint.setAlpha(alpha);
        canvas.drawRect(0,0,100,75,paint);
        if (glow != null) {
            paint.setShader(glow);
            canvas.drawRect(0,0,100,75,paint);
        }
        if (hill != null) {
            if (sunset()) {
                paint.setShader(null);
                paint.setColor(0xfffff3dc);
                paint.setAlpha(alpha);
                canvas.drawCircle(id==4 ? 26 : 32,24,5.5f,paint);
            }
            drawFold(canvas,rear,hill,198);
            drawFold(canvas,front,bank,sunset() ? 216 : 156);
            drawFold(canvas,foot,bank,107);
        }
        canvas.restoreToCount(save);
    }

    private void drawFold(Canvas c,Path path,Shader shader,int opacity) {
        paint.setShader(shader);
        paint.setAlpha(alpha*opacity/255);
        c.drawPath(path,paint);
        paint.setShader(null);
        paint.setColor(Color.WHITE);
        paint.setAlpha(alpha*opacity/560);
        paint.setStrokeWidth(.48f);
        paint.setStyle(Paint.Style.STROKE);
        c.drawPath(path,paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static int mix(int a,int b,float weight) {
        return Color.rgb(Math.round(Color.red(a)+(Color.red(b)-Color.red(a))*weight),
                Math.round(Color.green(a)+(Color.green(b)-Color.green(a))*weight),
                Math.round(Color.blue(a)+(Color.blue(b)-Color.blue(a))*weight));
    }
    private static int translucent(int rgb,int a) { return (rgb & 0x00ffffff) | a<<24; }

    @Override public void setAlpha(int value) { alpha=value; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
