package io.github.wetypeglass;

import java.time.LocalTime;

/** 晨昏时段计算：按本地小时映射清晨/白昼/黄昏/深夜的光向、色温与高光权重。 */
final class DayCycle {
    static final int OFF = 0, MORNING = 1, DAY = 2, DUSK = 3, NIGHT = 4, AUTO = 5;

    private DayCycle() {}

    /** 解析固定时段，或按本地小时计算 AUTO 对应时段。 */
    static int at(int setting, int localHour) {
        if (setting >= OFF && setting <= NIGHT) return setting;
        if (setting != AUTO || localHour < 0 || localHour > 23) return OFF;
        if (localHour < 5) return NIGHT;
        if (localHour < 10) return MORNING;
        if (localHour < 17) return DAY;
        if (localHour < 21) return DUSK;
        return NIGHT;
    }

    /** 仅在键盘调出时读取一次本地小时，不在渲染回调中重复读取。 */
    static int localHour() { return LocalTime.now().getHour(); }

    /** 归一化渐变坐标下的构图偏移量。 */
    static float x(int phase) {
        return switch (phase) {
            case MORNING -> -0.055f;
            case DAY -> 0.018f;
            case DUSK -> 0.075f;
            case NIGHT -> -0.032f;
            default -> 0f;
        };
    }

    static float y(int phase) {
        return switch (phase) {
            case MORNING -> -0.032f;
            case DAY -> -0.018f;
            case DUSK -> 0.046f;
            case NIGHT -> 0.058f;
            default -> 0f;
        };
    }

    /** 渐变强度倍率。 */
    static float tint(int phase) {
        return switch (phase) {
            case MORNING -> 0.82f;
            case DAY -> 1.10f;
            case DUSK -> 0.84f;
            case NIGHT -> 0.65f;
            default -> 1f;
        };
    }

    /** 边缘高光倍率。 */
    static float shine(int phase) {
        return switch (phase) {
            case MORNING -> 0.70f;
            case DAY -> 1.10f;
            case DUSK -> 0.60f;
            case NIGHT -> 0.45f;
            default -> 1f;
        };
    }

    /** 色温微调（正值偏暖），保持轻微幅度以免影响文字对比度。 */
    static float warmth(int phase) {
        return switch (phase) {
            case MORNING -> 0.04f;
            case DUSK -> 0.06f;
            case NIGHT -> -0.04f;
            default -> 0f;
        };
    }
}
