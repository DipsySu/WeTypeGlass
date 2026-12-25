package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Two sampled palettes on one swatch. No RenderEffects or sensors in the list. */
final class ThemeSwatch extends View {
    private final ThemeSettings pair;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path frame = new Path(), split = new Path();
    private final Shader[] field = new Shader[2], glow = new Shader[2];
    private final boolean selected;
    private final int accent;
    private float r, pad;

    ThemeSwatch(Context context, ThemeSettings pair, boolean selected, int accent) {
        super(context);
        this.pair = pair;
        this.selected = selected;
        this.accent = accent;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static int tint(int from, int to, float amount) {
        return Color.rgb(Math.round(Color.red(from)*(1-amount)+Color.red(to)*amount),
                Math.round(Color.green(from)*(1-amount)+Color.green(to)*amount),
                Math.round(Color.blue(from)*(1-amount)+Color.blue(to)*amount));
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        if (w <= 0 || h <= 0) return;
        float density = getResources().getDisplayMetrics().density;
        pad = selected ? 3.5f*density : 0;
        r = Math.min(16*density, h*.24f);
        frame.reset();
        frame.addRoundRect(pad,pad,w-pad,h-pad,r-pad,r-pad,Path.Direction.CW);
        split.reset();
        split.moveTo(0,h);
        split.lineTo(w*.32f,h);
        split.cubicTo(w*.56f,h*.70f,w*.38f,h*.3f,w*.66f,0);
        split.lineTo(w,0);
        split.lineTo(w,h);
        split.close();
        for (int i=0; i<2; i++) {
            GlassStyle style = pair.forLight(i==0);
            int[] c = GradientPalette.stops(style);
            boolean original = style.gradient==0 || style.strength==0;
            boolean smoked = style.optics.finish()==5;
            int base = i==0 ? (smoked ? 0xff8b919d : 0xffd2dfe7) : (smoked ? 0xff0d1017 : 0xff536c81);
            float amount = original ? 0 : style.strength*.01f;
            int a = tint(base,c[i==0 ? 1 : 2],amount);
            int b = tint(base,c[i==0 ? 2 : 3],amount);
            if (i==0) b = tint(b,Color.WHITE,.15f);
            else b = tint(b,Color.BLACK,.24f);
            field[i] = new LinearGradient(0,h*.3f,w,h,new int[]{a,b},null,Shader.TileMode.CLAMP);
            int spot = original ? (i==0 ? 0xfaffffff : 0x35394558) : (c[i==0 ? 0 : 1]&0xffffff) | 0xaf000000;
            glow[i] = new RadialGradient(i==0 ? .14f*w : .8f*w, i==0 ? .09f*h : .86f*h,
                    .56f*w,spot,spot&0xffffff,Shader.TileMode.CLAMP);
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        int save = canvas.save();
        canvas.clipPath(frame);
        for (int i=0;i<2;i++) {
            if (i==1) canvas.clipPath(split);
            brush.setShader(field[i]);
            canvas.drawRect(0,0,w,h,brush);
            brush.setShader(glow[i]);
            canvas.drawRect(0,0,w,h,brush);
        }
        brush.setShader(null);
        canvas.restoreToCount(save);
        float d = getResources().getDisplayMetrics().density;
        float width = Math.min(w*.265f, h*.48f), height = width*1.27f;
        brush.setTextAlign(Paint.Align.CENTER);
        brush.setTextSize(width*.60f);
        for (int i=0;i<2;i++) {
            GlassStyle style = pair.forLight(i==0);
            float x = w*(i==0 ? .286f : .714f), y = h*.5f;
            float curve = width*Math.min(.48f,style.roundness*.032f);
            canvas.save();
            canvas.translate(x-width/2,y-height/2);
            brush.setColor(0x19132136);
            canvas.drawRoundRect(0,1.7f*d,width,height+1.7f*d,curve,curve,brush);
            brush.setColor(i==0 ? 0xdcffffff : 0x95364454);
            canvas.drawRoundRect(0,0,width,height,curve,curve,brush);
            brush.setStyle(Paint.Style.STROKE);
            brush.setColor(i==0 ? 0xeeffffff : 0x73ffffff);
            brush.setStrokeWidth(.7f*d);
            canvas.drawRoundRect(0,0,width,height,curve,curve,brush);
            brush.setStyle(Paint.Style.FILL);
            brush.setColor(i==0 ? 0xff293238 : Color.WHITE);
            canvas.drawText(i==0 ? "A" : "a",width*.5f,(height-brush.ascent()-brush.descent())*.5f,brush);
            canvas.restore();
        }
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(selected ? d*1.8f : d*.7f);
        brush.setColor(selected ? accent : 0x2324374e);
        float inset = brush.getStrokeWidth()/2;
        canvas.drawRoundRect(inset,inset,w-inset,h-inset,r,r,brush);
        brush.setStyle(Paint.Style.FILL);
    }
}
