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
    private float lastJaw = Float.NaN;
    private float lastTurn;
    private float lastTravel;
    private float lastGone;
    private float lastPanelHint = Float.NaN;
    private float lastToolOffset = Float.NaN;
    private float lastToolTransition = Float.NaN;
    private float lastRoundBottom = Float.NaN;

    private int width;
    private int height;
    private int top;
    private float radius;
    private boolean blur;
    private boolean light;
    private boolean backspaceIcon;
    private GlassStyle style;
    private RenderEffect rest;
    private RenderEffect unpressed;

    GlassMaterial() {
        setHints(0f, -1f);
        setToolTransition(0f);
        setRoundBottom(false);
    }

    static RenderEffect create(int width, int height, int top, float radius,
                               boolean blur, boolean light, GlassStyle style) {
        return new GlassMaterial().resting(width, height, top, radius, blur, light, style);
    }

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style) {
        return resting(width, height, top, radius, blur, light, style, false, 0f, -1f, false);
    }

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style, boolean icon) {
        return resting(width, height, top, radius, blur, light, style, icon, 0f, -1f, false);
    }

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style,
                         boolean icon, float panelHint, float toolOffset) {
        return resting(width, height, top, radius, blur, light, style, icon, panelHint, toolOffset, false);
    }

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style,
                         boolean icon, float panelHint, float toolOffset, boolean roundBottom) {
        float rb = roundBottom ? 1f : 0f;
        if (rest != null && this.width == width && this.height == height && this.top == top
                && this.radius == radius && this.blur == blur && this.light == light
                && backspaceIcon == icon && style.equals(this.style)
                && lastPanelHint == panelHint && lastToolOffset == toolOffset
                && lastRoundBottom == rb && lastToolTransition == 0f) {
            return rest;
        }
        configure(width, height, top, radius, blur, light, style, icon);
        setHints(panelHint, toolOffset);
        setRoundBottom(roundBottom);
        setToolTransition(0f);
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
        configure(width, height, top, radius, blur, light, style, false);
    }

    void configure(int width, int height, int top, float radius,
                   boolean blur, boolean light, GlassStyle style, boolean icon) {
        rest = unpressed = null;
        backspaceIcon = icon;
        setPose(null);
        shader.setFloatUniform("backspaceIcon", icon ? 1f : 0f);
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

    /** 传入宿主侧探测的面板类型提示与工具栏水平偏移。 */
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

    /** 功能区展开/收起双区过渡锁：1 = 展开/功能区态，-1 = 收起回键盘态，0 = 常规。 */
    void setToolTransition(float state) {
        if (lastToolTransition != state) {
            unpressed = null;
            shader.setFloatUniform("toolTransition", state);
            lastToolTransition = state;
        }
    }

    /** 是否启用底部双圆角（悬浮键盘为 true，贴底键盘为 false）。 */
    void setRoundBottom(boolean enabled) {
        float val = enabled ? 1f : 0f;
        if (lastRoundBottom != val) {
            rest = unpressed = null;
            shader.setFloatUniform("roundBottom", val);
            lastRoundBottom = val;
        }
    }

    RenderEffect effect(PressMotion motion, float tiltX, float tiltY) {
        return effect(motion, tiltX, tiltY, null);
    }

    RenderEffect effect(PressMotion motion, float tiltX, float tiltY, BackspaceMotion pose) {
        boolean pressed = motion != null && motion.active();
        boolean moving = backspaceIcon && pose != null && pose.visible();
        boolean active = pressed || moving || lastToolTransition != 0f;
        setPress(pressed ? motion : null);
        setPose(moving ? pose : null);
        position(tiltX, tiltY);
        if (!active && unpressed != null) return unpressed;
        RenderEffect effect = RenderEffect.createRuntimeShaderEffect(shader, "content");
        if (!active) unpressed = effect;
        return effect;
    }

    void resetMotion() {
        unpressed = null;
        setToolTransition(0f);
        setPose(null);
        setPress(null);
        position(0f, 0f);
    }

    void setPose(BackspaceMotion pose) {
        float jaw = pose == null ? 0f : pose.jaw;
        float turn = pose == null ? 0f : pose.turn;
        float travel = pose == null ? 0f : pose.travel;
        float gone = pose == null ? 0f : pose.gone;
        if (lastJaw == jaw && lastTurn == turn && lastTravel == travel && lastGone == gone) return;
        shader.setFloatUniform("backspacePose", jaw, turn, travel, gone);
        lastJaw = jaw;
        lastTurn = turn;
        lastTravel = travel;
        lastGone = gone;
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
