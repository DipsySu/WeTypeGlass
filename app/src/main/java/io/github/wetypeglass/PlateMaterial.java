package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

/** 富媒体面板专用的纯底板毛玻璃着色器，只为背景层着色，不触碰上层表情包与图片内容。 */
final class PlateMaterial {
    private final GradientPalette.Programs programs = new GradientPalette.Programs(ShaderSources.PLATE_BACKDROP);
    private RuntimeShader shader;
    private float lastTiltX = Float.NaN;
    private float lastTiltY;
    private int width;
    private int height;
    private int top;
    private int monetRev;
    private float radius;
    private boolean blur;
    private boolean light;
    private boolean roundBottom;
    private GlassStyle style;
    private RenderEffect rest;

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style, boolean roundBottom) {
        int rev = style.gradient == GlassStyle.WALLPAPER ? GradientPalette.monetRevision() : 0;
        if (rest != null && this.width == width && this.height == height && this.top == top
                && this.radius == radius && this.blur == blur && this.light == light
                && this.roundBottom == roundBottom && this.monetRev == rev && style.equals(this.style)) {
            return rest;
        }
        configure(width, height, top, radius, blur, light, style, roundBottom);
        this.width = width;
        this.height = height;
        this.top = top;
        this.monetRev = rev;
        this.radius = radius;
        this.blur = blur;
        this.light = light;
        this.roundBottom = roundBottom;
        this.style = style;
        rest = effect(style.optics.horizontal(0), style.optics.vertical(0));
        return rest;
    }

    void configure(int width, int height, int top, float radius,
                   boolean blur, boolean light, GlassStyle style, boolean roundBottom) {
        RuntimeShader selected = programs.select(style);
        if (selected != shader) {
            shader = selected;
            lastTiltX = Float.NaN;
        }
        rest = null;
        shader.setFloatUniform("size", (float) width, (float) (height - top));
        shader.setFloatUniform("origin", (float) top);
        shader.setFloatUniform("corner", radius);
        shader.setFloatUniform("frost", blur ? 1f : 0f);
        shader.setFloatUniform("daylight", light ? 1f : 0f);
        shader.setFloatUniform("transmission", style.transmission());
        shader.setFloatUniform("shine", style.edgeLight());
        shader.setFloatUniform("roundBottom", roundBottom ? 1f : 0f);
        GradientPalette.bind(shader, style);
        GradientPalette.project(shader, style.ramp, width, height - top);
    }

    RenderEffect effect(float tiltX, float tiltY) {
        if (lastTiltX != tiltX || lastTiltY != tiltY) {
            GradientPalette.position(shader, tiltX, tiltY);
            lastTiltX = tiltX;
            lastTiltY = tiltY;
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "content");
    }

    void resetMotion() {
        if (shader == null) return;
        lastTiltX = Float.NaN;
        GradientPalette.position(shader, 0f, 0f);
    }
}
