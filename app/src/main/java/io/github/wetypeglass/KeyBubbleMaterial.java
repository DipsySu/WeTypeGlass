package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

/** 按键弹出气泡与长按选符浮层的玻璃着色器封装。 */
final class KeyBubbleMaterial {
    private final RuntimeShader shader = new RuntimeShader(ShaderSources.KEY_BUBBLE);
    private float lastTiltX = Float.NaN;
    private float lastTiltY;

    KeyBubbleMaterial(boolean light, GlassStyle style) {
        configure(light, style);
    }

    void configure(boolean light, GlassStyle style) {
        shader.setFloatUniform("daylight", light ? 1f : 0f);
        shader.setFloatUniform("transmission", style.transmission());
        shader.setFloatUniform("shine", style.edgeLight());
        int accent = GradientPalette.effectiveAccent(style, light);
        shader.setFloatUniform("accentRgb",
                ((accent >>> 16) & 255) / 255f,
                ((accent >>> 8) & 255) / 255f,
                (accent & 255) / 255f);
        GradientPalette.bind(shader, style);
    }

    void layout(int width, int height, float x, float y, float sheetWidth, float sheetHeight) {
        shader.setFloatUniform("size", (float) width, (float) height);
        shader.setFloatUniform("sheet", x, y, Math.max(1f, sheetWidth), Math.max(1f, sheetHeight));
    }

    RenderEffect effect(float depth, float tiltX, float tiltY) {
        shader.setFloatUniform("push", depth);
        if (lastTiltX != tiltX || lastTiltY != tiltY) {
            GradientPalette.position(shader, tiltX, tiltY);
            lastTiltX = tiltX;
            lastTiltY = tiltY;
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "content");
    }

    void resetMotion() {
        layout(1, 1, 0, 0, 1, 1);
        shader.setFloatUniform("push", 0f);
        GradientPalette.position(shader, 0f, 0f);
        lastTiltX = lastTiltY = 0f;
    }
}
