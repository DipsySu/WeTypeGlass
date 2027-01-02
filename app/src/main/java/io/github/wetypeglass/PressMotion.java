package io.github.wetypeglass;

/** 单键下压回弹与上一键余晖状态机（使用键盘底板像素坐标）。 */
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
        // 短按可能不足一帧，按下即给可见初始下压深度。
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
            // 按键气泡消失后保留略带过冲的回弹曲线，让露出的键帽有弹性归位感。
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
