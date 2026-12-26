package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
import android.view.View;

/** One small, static illustration in the editor's current light or dark palette. */
final class ThemeSwatch extends View {
    private final String id;
    private final GlassStyle style;
    private final boolean light, selected;
    private final int accent;
    private final float density;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path frame = new Path(), tick = new Path();
    private final Picture picture = new Picture();
    private float radius, badge, x, y;

    ThemeSwatch(Context context, ThemeSettings pair, boolean light, boolean selected, int accent) {
        super(context);
        this.light = light;
        this.style = pair.forLight(light);
        this.selected = selected;
        this.accent = accent;
        density = getResources().getDisplayMetrics().density;
        String match = "";
        for (CuratedThemes.Theme theme : CuratedThemes.ALL) {
            if (theme.settings().equals(pair)) { match = theme.id(); break; }
        }
        id = match;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onSizeChanged(int w, int h, int previousW, int previousH) {
        if (w <= 0 || h <= 0) return;
        radius = Math.min(16*density,h*.24f);
        float pad = selected ? 3.5f*density : 0;
        frame.rewind();
        frame.addRoundRect(pad,pad,w-pad,h-pad,radius-pad,radius-pad,Path.Direction.CW);
        // Record paths and gradients once. Cards never register a sensor or draw animation frames.
        Canvas c = picture.beginRecording(w,h);
        try {
            ThemeLandscape.paint(c,id,style,light,w,h);
        } finally { picture.endRecording(); }
        badge = Math.min(9*density,h*.15f);
        x = w-badge-pad-4*density;
        y = h-badge-pad-4*density;
        tick.rewind();
        tick.moveTo(x-badge*.49f,y);
        tick.lineTo(x-badge*.16f,y+badge*.32f);
        tick.lineTo(x+badge*.47f,y-badge*.34f);
    }

    @Override protected void onDraw(Canvas c) {
        int save = c.save();
        c.clipPath(frame);
        c.drawPicture(picture);
        c.restoreToCount(save);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(density*(selected ? 1.8f : .7f));
        pen.setColor(selected ? accent : light ? 0x1a253647 : 0x2affffff);
        float inset = pen.getStrokeWidth()/2;
        c.drawRoundRect(inset,inset,getWidth()-inset,getHeight()-inset,radius,radius,pen);
        if (!selected) return;
        pen.setStyle(Paint.Style.FILL);
        pen.setColor(0x22112034);
        c.drawCircle(x,y+density,badge+density,pen);
        pen.setColor(light ? Color.WHITE : 0xff283749);
        c.drawCircle(x,y,badge,pen);
        pen.setColor(accent);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(badge*.19f);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(tick,pen);
    }
}
