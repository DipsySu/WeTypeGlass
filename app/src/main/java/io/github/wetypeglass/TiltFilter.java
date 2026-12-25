package io.github.wetypeglass;

/** Relative to the grip when the keyboard opens. No sample history or wall clock. */
final class TiltFilter {
    private static final float DEAD_ZONE = 0.005f;
    private long last;
    private float baseX, baseY, baseZ, x, y;
    private float drawnX, drawnY;

    void reset() {
        last = 0;
        baseX = baseY = baseZ = x = y = drawnX = drawnY = 0;
    }

    // Android's accelerometer axes are fixed to the device's natural orientation.
    // Express downhill motion in the current display's right/down coordinates.
    void sample(long nanos, float ax, float ay, float az, int rotation) {
        if (nanos <= last) return;
        float length = (float)Math.sqrt(ax*ax + ay*ay + az*az);
        if (!(length > 6f && length < 14f)) return; // free fall, knocks or invalid data
        float right = switch (rotation) {
            case 1 -> ay;
            case 2 -> ax;
            case 3 -> -ay;
            default -> -ax;
        } / length;
        float down = switch (rotation) {
            case 1 -> ax;
            case 2 -> -ay;
            case 3 -> -ax;
            default -> ay;
        } / length;
        float out = az / length;
        if (last == 0) {
            baseX = right;
            baseY = down;
            baseZ = out;
            last = nanos;
            return;
        }
        // Pitch stays responsive even when the phone starts nearly upright.
        float dx = clamp((right - baseX) * 0.56f, 0.22f);
        float dy = clamp((down * baseZ - out * baseY) * 0.45f, 0.18f);
        float dt = (nanos - last) * 1e-6f;
        last = nanos;
        float blend = dt / (95f + dt);
        x += (dx - x) * blend;
        y += (dy - y) * blend;
    }

    private static float clamp(float v, float limit) {
        return Math.max(-limit, Math.min(limit, v));
    }

    boolean changed() {
        return Math.abs(x - drawnX) >= DEAD_ZONE || Math.abs(y - drawnY) >= DEAD_ZONE;
    }

    void commit() { drawnX = x; drawnY = y; }
    float x() { return drawnX; }
    float y() { return drawnY; }
}
