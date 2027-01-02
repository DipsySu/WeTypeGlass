package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

import java.util.List;

/** 键盘主玻璃着色器封装：复用编译后的 RuntimeShader，管理双表键帽查找图与静止态快照缓存。 */
final class GlassMaterial {
    private final GradientPalette.Programs programs = new GradientPalette.Programs(ShaderSources.GLASS_SHEET);
    private final KeyLayoutMap layoutMap = new KeyLayoutMap();
    private RuntimeShader shader;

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
    private float lastToolTransition = Float.NaN;
    private float lastRoundBottom = Float.NaN;
    private float lastHasKeyMap = Float.NaN;
    private float lastToolClipL = Float.NaN;
    private float lastToolClipR;

    private int width;
    private int height;
    private int top;
    private int monetRev;
    private float radius;
    private boolean blur;
    private boolean light;
    private boolean backspaceIcon;
    private GlassStyle style;
    private RenderEffect rest;
    private RenderEffect unpressed;

    static RenderEffect create(int width, int height, int top, float radius, boolean blur, boolean light) {
        return create(width, height, top, radius, blur, light, GlassStyle.DEFAULT);
    }

    static RenderEffect create(int width, int height, int top, float radius, boolean blur,
                               boolean light, GlassStyle style) {
        return new GlassMaterial().resting(width, height, top, radius, blur, light, style);
    }

    static GlassMaterial prepare(int width, int height, int top, float radius, boolean blur,
                                 boolean light, GlassStyle style) {
        GlassMaterial material = new GlassMaterial();
        material.configure(width, height, top, radius, blur, light, style);
        return material;
    }

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style) {
        return resting(width, height, top, radius, blur, light, style, false, false);
    }

    RenderEffect resting(int width, int height, int top, float radius,
                         boolean blur, boolean light, GlassStyle style,
                         boolean icon, boolean roundBottom) {
        float rb = roundBottom ? 1f : 0f;
        int rev = style.gradient == GlassStyle.WALLPAPER ? GradientPalette.monetRevision() : 0;
        if (rest != null && this.width == width && this.height == height && this.top == top
                && this.radius == radius && this.blur == blur && this.light == light
                && backspaceIcon == icon && style.equals(this.style)
                && monetRev == rev
                && lastRoundBottom == rb && lastToolTransition == 0f) {
            return rest;
        }
        configure(width, height, top, radius, blur, light, style, icon);
        setRoundBottom(roundBottom);
        setToolTransition(0f);
        this.width = width;
        this.height = height;
        this.top = top;
        this.monetRev = rev;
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
        RuntimeShader selected = programs.select(style);
        if (selected != shader) {
            if (shader != null) resetMotion();
            shader = selected;
            lastX = lastGlowX = lastTiltX = lastJaw = Float.NaN;
            lastToolTransition = lastRoundBottom = lastHasKeyMap = lastToolClipL = Float.NaN;
            shader.setInputBuffer("keyGrid", layoutMap.active() ? layoutMap.gridShader() : KeyLayoutMap.emptyGrid());
            shader.setInputBuffer("keyTable", layoutMap.active() ? layoutMap.tableShader() : KeyLayoutMap.emptyTable());
            setHasKeyMap(layoutMap.active());
            setToolClip(0f, 4096f);
            setToolTransition(0f);
            setRoundBottom(false);
        }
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
        int accent = GradientPalette.effectiveAccent(style, light);
        shader.setFloatUniform("accentRgb",
                ((accent >>> 16) & 255) / 255f,
                ((accent >>> 8) & 255) / 255f,
                (accent & 255) / 255f);
        GradientPalette.bind(shader, style);
        GradientPalette.project(shader, style.ramp, width, height - top);
    }

    /** 绑定动态采集的键帽几何查找图与工具栏视口边界；仅布局指纹变更时更新纹理。 */
    boolean setKeyLayout(List<KeySpec> keys, int sheetWidth, int sheetHeight, long hash) {
        return setKeyLayout(keys, sheetWidth, sheetHeight, 0, sheetWidth, hash);
    }

    boolean setKeyLayout(List<KeySpec> keys, int sheetWidth, int sheetHeight,
                         int toolClipL, int toolClipR, long hash) {
        boolean mapChanged = layoutMap.update(keys, sheetWidth, sheetHeight, toolClipL, toolClipR, hash);
        boolean active = layoutMap.active();
        if (shader == null) return mapChanged;
        if (mapChanged) {
            shader.setInputBuffer("keyGrid", layoutMap.gridShader());
            shader.setInputBuffer("keyTable", layoutMap.tableShader());
            rest = unpressed = null;
        }
        boolean flagChanged = setHasKeyMap(active);
        boolean clipChanged = setToolClip(toolClipL, toolClipR);
        if (flagChanged || clipChanged) {
            rest = unpressed = null;
        }
        return mapChanged || flagChanged || clipChanged;
    }

    private boolean setToolClip(float left, float right) {
        if (shader == null || (lastToolClipL == left && lastToolClipR == right)) return false;
        shader.setFloatUniform("toolClip", left, right);
        lastToolClipL = left;
        lastToolClipR = right;
        return true;
    }

    /** 在样式与尺寸未变、仅键帽查找图更新后轻量重建静止态 RenderEffect（强制 toolTransition=0 避免污染缓存）。 */
    RenderEffect refreshResting() {
        if (style == null) return null;
        if (rest != null) return rest;
        float savedTransition = lastToolTransition;
        if (savedTransition != 0f) setToolTransition(0f);
        rest = effect(null, style.optics.horizontal(0), style.optics.vertical(0));
        if (savedTransition != 0f) setToolTransition(savedTransition);
        return rest;
    }

    private boolean setHasKeyMap(boolean enabled) {
        float val = enabled ? 1f : 0f;
        if (lastHasKeyMap == val) return false;
        shader.setFloatUniform("hasKeyMap", val);
        lastHasKeyMap = val;
        return true;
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
        if (shader == null) return;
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
