package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

/** Shade the host's own silhouette, text and selection without redrawing any keys. */
final class KeyBubbleMaterial {
    private final GradientPalette.Programs programs = new GradientPalette.Programs(ShaderSources.KEY_BUBBLE);
    private RuntimeShader shader;

    private float lastTiltX = Float.NaN, lastTiltY;
    private float projectedWidth, projectedHeight;
    private ColorRamp ramp;

    KeyBubbleMaterial(boolean light, GlassStyle style) {
        configure(light,style);
    }

    void configure(boolean light, GlassStyle style) {
        RuntimeShader selected = programs.select(style);
        if (selected != shader) {
            if (shader != null) resetMotion();
            shader = selected;
            lastTiltX = Float.NaN;
        }
        ramp = style.ramp;
        projectedWidth = projectedHeight = 0f;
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

    // Only geometry changes between keys. The effect snapshots the sheet coordinates.
    void layout(int width,int height,float x,float y,float sheetWidth,float sheetHeight) {
        if (ramp != null && (projectedWidth != sheetWidth || projectedHeight != sheetHeight)) {
            GradientPalette.project(shader,ramp,sheetWidth,sheetHeight);
            projectedWidth = sheetWidth;
            projectedHeight = sheetHeight;
        }
        shader.setFloatUniform("size", (float)width, (float)height);
        shader.setFloatUniform("sheet", x, y, Math.max(1f, sheetWidth), Math.max(1f, sheetHeight));
    }

    RenderEffect effect(float depth, float tiltX, float tiltY) {
        shader.setFloatUniform("push",depth);
        if (lastTiltX != tiltX || lastTiltY != tiltY) {
            GradientPalette.position(shader,tiltX,tiltY);
            lastTiltX = tiltX;
            lastTiltY = tiltY;
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "content");
    }

    // The next session always lays out the bubble again. Forget its key and
    // the phone's orientation as soon as the current keyboard goes away.
    void resetMotion() {
        layout(1,1,0,0,1,1);
        shader.setFloatUniform("push",0f);
        GradientPalette.position(shader,0f,0f);
        lastTiltX = lastTiltY = 0f;
    }
}
