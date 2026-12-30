package io.github.wetypeglass;

/** One moving cap and at most one fading reflection, in sheet coordinates. */
final class PressMotion {
    private static final int SINK = 82, RELEASE = 252, FADE = 154;
    float x, y, depth, glowX, glowY, glow;
    private float startDepth, startGlow;
    private int fadeTime, remaining;
    private boolean held;

    boolean down(float x, float y) {
        boolean same = this.x == x && this.y == y;
        if (same && held) return false;
        if (!same && depth > 0f) {
            glowX = this.x;
            glowY = this.y;
            glow = depth * .85f;
            remaining = FADE;
        } else if (glowX == x && glowY == y) {
            clearGlow();
        }
        this.x = x;
        this.y = y;
        held = true;
        // A tap can be shorter than a frame. Start with a visible dent.
        depth = same ? Math.max(.62f,depth) : .62f;
        begin();
        return true;
    }

    boolean up() {
        if (!held) return false;
        held = false;
        begin();
        return true;
    }

    private void begin() {
        startDepth = depth;
        startGlow = glow;
        fadeTime = remaining;
    }

    int duration() { return held ? Math.max(SINK,fadeTime) : RELEASE; }

    void advance(int ms) {
        if (held) {
            float left = Math.max(0f,1f-ms/(float)SINK);
            depth = 1f-(1f-startDepth)*left*left;
        } else {
            // The popup hides the cap until release. Preserve the original
            // delayed overshoot so the exposed key has time to spring back.
            float t = Math.min(1f,ms/(float)RELEASE);
            float left = 1f-t*t;
            depth = startDepth*left*left*(3.1f*left-2.1f);
            if (ms >= RELEASE) x = y = depth = 0f;
        }
        if (ms >= fadeTime) clearGlow();
        else {
            remaining = fadeTime-ms;
            float left = remaining/(float)fadeTime;
            glow = startGlow*left*left;
        }
    }

    private void clearGlow() {
        remaining = fadeTime = 0;
        glowX = glowY = glow = startGlow = 0f;
    }

    boolean active() { return depth != 0f || glow > 0f; }

    void clear() {
        held = false;
        x = y = depth = startDepth = 0f;
        clearGlow();
    }
}
