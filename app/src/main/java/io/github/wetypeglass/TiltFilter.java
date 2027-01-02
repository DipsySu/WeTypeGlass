package io.github.wetypeglass;

/** 相对握持姿态的加速度计低通滤波与打字防抖器。 */
final class TiltFilter {
    private static final float DEAD_ZONE = 0.005f;
    private static final long HOLD_NS = 200_000_000L;
    private long last, holdUntil;
    private float response = 1f;
    private float baseX, baseY, baseZ, x, y;
    private float drawnX, drawnY;

    void reset() {
        last = holdUntil = 0;
        response = 1f;
        baseX = baseY = baseZ = x = y = drawnX = drawnY = 0;
    }

    void typing(long nanos) {
        holdUntil = nanos + HOLD_NS;
        response = 0f;
        // 丢弃尚未绘制的倾角增量，保留原始握持基准。
        x = drawnX;
        y = drawnY;
    }

    // 将设备自然坐标系加速度映射到当前屏幕方向的右/下位移分量。
    void sample(long nanos, float ax, float ay, float az, int rotation) {
        if (nanos <= last) return;
        if (last != 0 && nanos <= holdUntil) {
            last = nanos;
            return;
        }
        float length = (float)Math.sqrt(ax*ax + ay*ay + az*az);
        if (!(length > 6f && length < 14f)) return; // 过滤跌落、敲击与异常采样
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
        // 近乎竖握时俯仰轴仍保持线性响应。
        float dx = clamp((right - baseX) * 0.56f, 0.22f);
        float dy = clamp((down * baseZ - out * baseY) * 0.45f, 0.18f);
        float dt = (nanos - Math.max(last,holdUntil)) * 1e-6f;
        last = nanos;
        if (response < 1f) {
            // 仅随传感器事件平滑恢复响应，单次间隔最多计 50ms。
            dt = Math.min(dt,50f);
            response = Math.min(1f,response + dt/240f);
        }
        float blend = dt / (95f + dt) * response * response;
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
