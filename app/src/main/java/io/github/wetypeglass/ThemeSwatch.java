package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.View;

/** 精选主题与收藏条目的圆角缩略图，支持就地更新选中状态与深浅色，不销毁重建视图。 */
final class ThemeSwatch extends View {
    private final String id;
    private final ThemeSettings pair;
    private boolean light;
    private boolean selected;
    private int accent;
    private final float density;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path frame = new Path();
    private final Path tick = new Path();
    private Drawable art;
    private float radius;
    private float badge;
    private float x;
    private float y;

    ThemeSwatch(Context context, ThemeSettings pair, boolean light, boolean selected, int accent) {
        super(context);
        this.pair = pair;
        this.light = light;
        this.selected = selected;
        this.accent = accent;
        density = getResources().getDisplayMetrics().density;
        CuratedThemes.Theme matched = CuratedThemes.match(pair);
        id = matched != null ? matched.id() : "";
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        loadArt();
    }

    void update(boolean light, boolean selected, int accent) {
        boolean artChanged = this.light != light;
        boolean layoutChanged = this.selected != selected;
        if (!artChanged && !layoutChanged && this.accent == accent) return;
        this.light = light;
        this.selected = selected;
        this.accent = accent;
        if (artChanged) loadArt();
        if (layoutChanged) updateGeometry(getWidth(), getHeight());
        invalidate();
    }

    private void loadArt() {
        if (!id.isEmpty()) {
            String name = "theme_" + id + (light ? "_light" : "_dark");
            int res = getContext().getResources().getIdentifier(name, "drawable", getContext().getPackageName());
            if (res != 0) {
                art = getContext().getDrawable(res);
                return;
            }
        }
        GlassStyle style = pair.forLight(light);
        art = MistArtwork.swatch(style.gradient, style, 0);
    }

    @Override
    protected void onSizeChanged(int w, int h, int previousW, int previousH) {
        updateGeometry(w, h);
    }

    private void updateGeometry(int w, int h) {
        if (w <= 0 || h <= 0) return;
        radius = Math.min(16 * density, h * .24f);
        float pad = selected ? 3.5f * density : 0;
        frame.rewind();
        frame.addRoundRect(pad, pad, w - pad, h - pad, radius - pad, radius - pad, Path.Direction.CW);
        badge = Math.min(9 * density, h * .15f);
        x = w - badge - pad - 4 * density;
        y = h - badge - pad - 4 * density;
        tick.rewind();
        tick.moveTo(x - badge * .49f, y);
        tick.lineTo(x - badge * .16f, y + badge * .32f);
        tick.lineTo(x + badge * .47f, y - badge * .34f);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        int save = c.save();
        c.clipPath(frame);
        if (art != null) {
            art.setBounds(0, 0, w, h);
            art.draw(c);
        }
        if (id.isEmpty() && !light) {
            c.drawColor(0x630d1b33);
        }
        c.restoreToCount(save);

        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(density * (selected ? 1.8f : .7f));
        pen.setColor(selected ? accent : light ? 0x1a253647 : 0x2affffff);
        float inset = pen.getStrokeWidth() / 2;
        c.drawRoundRect(inset, inset, w - inset, h - inset, radius, radius, pen);
        if (!selected) return;
        pen.setStyle(Paint.Style.FILL);
        pen.setColor(0x22112034);
        c.drawCircle(x, y + density, badge + density, pen);
        pen.setColor(light ? Color.WHITE : 0xff283749);
        c.drawCircle(x, y, badge, pen);
        pen.setColor(accent);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(badge * .19f);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(tick, pen);
    }
}
