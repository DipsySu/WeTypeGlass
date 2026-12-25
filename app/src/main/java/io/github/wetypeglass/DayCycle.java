package io.github.wetypeglass;

import java.time.LocalTime;

/**
 * A keyboard-open snapshot of the day. Callers choose when to read the clock;
 * this class never schedules work or observes time passing.
 */
final class DayCycle {
    static final int OFF = 0, MORNING = 1, DAY = 2, DUSK = 3, NIGHT = 4, AUTO = 5;

    private DayCycle() {}

    /** Resolves an explicit phase, or one local hour for AUTO. */
    static int at(int setting, int localHour) {
        if (setting >= OFF && setting <= NIGHT) return setting;
        if (setting != AUTO || localHour < 0 || localHour > 23) return OFF;
        if (localHour < 5) return NIGHT;
        if (localHour < 10) return MORNING;
        if (localHour < 17) return DAY;
        if (localHour < 21) return DUSK;
        return NIGHT;
    }

    /** Read once when the keyboard opens, never from a render callback. */
    static int localHour() { return LocalTime.now().getHour(); }

    /** Stable composition offsets, in normalized gradient coordinates. */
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

    /** Gradient strength multiplier. */
    static float tint(int phase) {
        return switch (phase) {
            case MORNING -> 0.82f;
            case DAY -> 1.10f;
            case DUSK -> 0.84f;
            case NIGHT -> 0.65f;
            default -> 1f;
        };
    }

    /** Edge-light multiplier. */
    static float shine(int phase) {
        return switch (phase) {
            case MORNING -> 0.70f;
            case DAY -> 1.10f;
            case DUSK -> 0.60f;
            case NIGHT -> 0.45f;
            default -> 1f;
        };
    }

    /** Positive values are warm. Kept subtle so glyph contrast stays fixed. */
    static float warmth(int phase) {
        return switch (phase) {
            case MORNING -> 0.04f;
            case DUSK -> 0.06f;
            case NIGHT -> -0.04f;
            default -> 0f;
        };
    }
}
