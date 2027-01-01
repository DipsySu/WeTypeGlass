package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

/** 键盘主玻璃着色器封装，复用编译后的 RuntimeShader 并缓存静止态快照。 */
final class GlassMaterial {
    private final RuntimeShader shader = new RuntimeShader(ShaderSources.GLASS_SHEET);

    private float lastX = Float.NaN;
    private float lastY;
    private float lastDepth;
    private float lastTiltX = Float.NaN;
    private float lastTiltY;
    private float lastGlowX = Float.NaN;
    private float lastGlowY;
    private float lastGlow;
    private float lastPanelHint = Float.NaN;
    private float lastToolOffset = Float.NaN;

    private int width;
    private int height;
    private int top;
    private float radius;
    private boolean blur;
    private boolean light;
    private GlassStyle style;
    private RenderEffect rest;
    private RenderEffect unpressed;

    GlassMaterial() {
        setHints(0f, -1f);
    }

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style) {
        return resting(width, height, top, radius, blur, light, style, 0f, -1f);
    }

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style,
                         float panelHint, float toolOffset) {
        if (rest != null && this.width == width && this.height == height && this.top == top
                && this.radius == radius && this.blur == blur && this.light == light
                && style.equals(this.style)
                && lastPanelHint == panelHint && lastToolOffset == toolOffset) {
            return rest;
        }
        configure(width, height, top, radius, blur, light, style);
        setHints(panelHint, toolOffset);
        this.width = width;
        this.height = height;
        this.top = top;
        this.radius = radius;
        this.blur = blur;
        this.light = light;
        this.style = style;
        rest = effect(null, style.optics.horizontal(0), style.optics.vertical(0));
        return rest;
    }

    void configure(int width, int height, int top, float radius,
                   boolean blur, boolean light, GlassStyle style) {
        rest = unpressed = null;
        shader.setFloatUniform("size", (float) width, (float) (height - top));
        shader.setFloatUniform("origin", (float) top);
        shader.setFloatUniform("corner", radius);
        shader.setFloatUniform("frost", blur ? 1f : 0f);
        shader.setFloatUniform("daylight", light ? 1f : 0f);
        shader.setFloatUniform("transmission", style.transmission());
        shader.setFloatUniform("shine", style.edgeLight());
        shader.setFloatUniform("keyRadius", style.roundness * 3.5f);
        shader.setFloatUniform("accentRgb",
                ((style.accent >>> 16) & 255) / 255f,
                ((style.accent >>> 8) & 255) / 255f,
                (style.accent & 255) / 255f);
        GradientPalette.bind(shader, style);
    }

    /** 传入宿主侧探测的面板类型与工具栏水平偏移，减少片元循环采样。 */
    void setHints(float panelHint, float toolOffset) {
        if (lastPanelHint != panelHint) {
            rest = unpressed = null;
            shader.setFloatUniform("panelHint", panelHint);
            lastPanelHint = panelHint;
        }
        if (lastToolOffset != toolOffset) {
            rest = unpressed = null;
            shader.setFloatUniform("toolOffset", toolOffset);
            lastToolOffset = toolOffset;
        }
    }

    RenderEffect effect(PressMotion motion, float tiltX, float tiltY) {
        boolean active = motion != null && motion.active();
        setPress(active ? motion : null);
        position(tiltX, tiltY);
        if (!active && unpressed != null) return unpressed;
        RenderEffect effect = RenderEffect.createRuntimeShaderEffect(shader, "content");
        if (!active) unpressed = effect;
        return effect;
    }

    void resetMotion() {
        unpressed = null;
        setPress(null);
        position(0f, 0f);
    }

    private void position(float tiltX, float tiltY) {
        if (lastTiltX != tiltX || lastTiltY != tiltY) {
            unpressed = null;
            GradientPalette.position(shader, tiltX, tiltY);
            lastTiltX = tiltX;
            lastTiltY = tiltY;
        }
    }

    void setPress(PressMotion motion) {
        float x = motion == null ? 0f : motion.x;
        float y = motion == null ? 0f : motion.y;
        float depth = motion == null ? 0f : motion.depth;
        if (lastX != x || lastY != y || lastDepth != depth) {
            shader.setFloatUniform("press", x, y, depth);
            lastX = x;
            lastY = y;
            lastDepth = depth;
        }
        float gx = motion == null ? 0f : motion.glowX;
        float gy = motion == null ? 0f : motion.glowY;
        float glow = motion == null ? 0f : motion.glow;
        if (lastGlowX != gx || lastGlowY != gy || lastGlow != glow) {
            shader.setFloatUniform("afterglow", gx, gy, glow);
            lastGlowX = gx;
            lastGlowY = gy;
            lastGlow = glow;
        }
    }
}
