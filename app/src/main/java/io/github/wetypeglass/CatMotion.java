package io.github.wetypeglass;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/** Finite poses in the same 1272-wide design space as the glass and key bubbles. */
final class CatMotion {
    enum Posture { HIDDEN, PERCHED, TUCKED }

    static final float X = 636f, Y = 215f;
    static final int TAP_MS = 366, HOP_MS = 506;
    static final float REST = 27f;
    // The eight inner caps leave space for whiskers and a curled tail at both edges.
    private static final int[] PERCHES = {196, 322, 448, 574, 700, 826, 952, 1078};
    private final Random random;
    float perchX = X;
    private float takeoffX = X, landingX = X;
    private int flightMs = HOP_MS, flightOffset = HOP_MS;

    CatMotion() { this(ThreadLocalRandom.current()); }

    CatMotion(Random random) { this.random = random; }

    int idleDelay() { return 2300 + random.nextInt(2101); }

    static final class Paw {
        final float home;
        float x, y, stretch, hit;
        private float fromX, fromY, toX, toY;
        // One guide per letter row. Retargeting blends from the visible curve.
        final float[] guides = new float[6];
        private final float[] start = new float[6], end = new float[6];

        Paw(float home) {
            this.home = home;
            rest();
        }

        void begin(float destX, float destY, int row, float extra, float origin) {
            System.arraycopy(guides, 0, start, 0, guides.length);
            float side = destX < home ? 1f : -1f;
            float edge = destX + side * 53f;
            for (int r=0; r<3; r++) {
                int i = Math.min(r, row);
                // Travel in the gutters. On the target row turn around the letter.
                float gap = i == 0 ? 133f : 194f;
                float ideal = edge + side * Math.min(Math.abs(home-edge), 62f * (row-i));
                float via = gap + 126f * Math.round((ideal + origin - gap) / 126f) - origin;
                end[2*r] = row < 0 ? home : i == row ? edge : via;
                end[2*r+1] = row < 0 ? 0f : 281f + 185f * i + (i+.5f) * extra - Y - 8f;
            }
            fromX = x;
            fromY = y;
            toX = destX;
            toY = destY;
        }

        void rest() {
            fromX = toX = x = home;
            fromY = toY = y = stretch = hit = 0f;
            for (int i=0; i<6; i++)
                guides[i] = start[i] = end[i] = i%2 == 0 ? home : 0f;
        }

        private void interpolate(float f, float shift) {
            for (int i=0; i<6; i++) {
                float target = end[i] + (i%2 == 0 ? shift : 0f);
                guides[i] = start[i] + (target-start[i])*f;
            }
        }

        void sample(int ms, float shift) {
            if (toY == 0f) {
                // The previous paw can still be in flight when typing with two thumbs.
                float f = smooth(ms / 146f);
                interpolate(f, 0f);
                x = fromX + (home - fromX) * f;
                y = fromY * (1f - f);
                hit = 0f;
            } else if (ms < 146) {
                float t = clamp(ms / 80f);
                float reach = 1f - (1f - t) * (1f - t) * (1f - t);
                // Shoulder follows the cat. The fingertip and guides stay on the keyboard.
                interpolate(reach, shift);
                x = fromX + (toX + shift - fromX) * reach;
                y = fromY + (toY - fromY) * reach;
                hit = bump((ms - 45f) / 120f);
            } else {
                float f = smooth((ms - 146f) / (TAP_MS - 146f));
                for (int i=0; i<6; i++) {
                    float target = end[i] + (i%2 == 0 ? shift : 0f);
                    guides[i] = target + ((i%2 == 0 ? home : 0f)-target)*f;
                }
                x = toX + shift + (home - toX - shift) * f;
                y = toY * (1f - f);
                hit = bump((ms - 45f) / 120f);
            }
            stretch = clamp((Math.abs(x - home) + y) / 66f);
        }
    }

    final Paw left = new Paw(-REST), right = new Paw(REST);
    float lift, lean, look, blink, squash, tail;
    private float fromLean, fromLift, fromLook, reachOrigin, targetX, hopLift;
    private int held = -1;
    private boolean tapping;

    // Only recognised letter positions can move a paw. Menus, the bottom row and
    // unrecognised popups have no target. Keep no label or history of positions.
    boolean down(float x, float y, float extra) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(extra)
                || extra < -21f || extra > 33f) return false;
        int row = Math.round((y - 281f - extra * .5f) / (185f + extra));
        if (row < 0 || row > 2) return false;
        float center = 281f + 185f * row + (row + .5f) * extra;
        float first = row == 0 ? 69f : row == 1 ? 131f : 256f;
        int column = Math.round((x - first) / 126f);
        if (column < 0 || column >= (row == 0 ? 10 : row == 1 ? 9 : 7)) return false;
        float key = first + 126f * column + (row == 0 ? Math.min(column, 1) : row == 2 ? Math.min(column, 2) : 0);
        if (Math.abs(x - key) > 55f || Math.abs(y - center) > 68f) return false;
        int slot = row * 10 + column;
        if (held == slot) return false; // layout pass for a bubble already shown
        held = slot;
        // Restart the finite tap clock without restarting or truncating a hop in flight.
        tapping = true;
        flightOffset = flightMs;
        reachOrigin = perchX;
        targetX = key;
        fromLean = lean;
        fromLift = lift - hopLift;
        fromLook = look;
        Paw reach = key < perchX ? left : right;
        Paw retract = reach == left ? right : left;
        // The pads land on the lower half of the cap, leaving the legend readable.
        reach.begin(key - perchX, center - Y + 38f + .22f * extra, row, extra, perchX);
        retract.begin(retract.home, 0f, -1, 0f, perchX);
        return true;
    }

    void up() { held = -1; }

    int tapDuration() { return Math.max(TAP_MS, HOP_MS - flightOffset); }

    boolean jump() {
        if (held >= 0 || tapping || flightMs < HOP_MS) return false;
        // Sample without allocating or retrying, and avoid shuttling back and forth.
        int choices = 0;
        for (int x : PERCHES) {
            float distance = Math.abs(x - perchX);
            if (distance < 120 || distance > 378 || x == takeoffX) continue;
            choices++;
            if (random.nextInt(choices) == 0) landingX = x;
        }
        takeoffX = perchX;
        flightMs = flightOffset = 0;
        return true;
    }

    void advance(int ms) {
        flightMs = Math.min(HOP_MS, flightOffset + ms);
        float t = flightMs / (float) HOP_MS;
        float travel = (t - .15f) / .56f;
        perchX = takeoffX + (landingX - takeoffX) * smooth(travel);
        if (flightMs == HOP_MS && (!tapping || ms >= TAP_MS)) { settle(); return; }
        hopLift = 17f * bump(travel);
        lift = hopLift;
        squash = .12f * bump(t / .20f) + .12f * bump((t - .68f) / .25f) - .07f * hopLift / 17f;
        blink = bump((t - .66f) / .28f);
        tail = flightMs == HOP_MS ? 0f : (float) Math.sin(t * Math.PI * 2);
        look = .8f * Math.signum(landingX - takeoffX) * bump(t / .85f);
        if (!tapping) return;
        float shift = reachOrigin - perchX;
        left.sample(ms, shift);
        right.sample(ms, shift);
        float in = smooth(ms / 84f);
        float hold = 1f - smooth((ms - 140f) / 226f);
        float direction = Math.max(-1f, Math.min(1f, (targetX - perchX) / 544f));
        look = (fromLook + (direction - fromLook) * in) * hold + look * (1f - hold);
        lean = (fromLean + (direction * 13f - fromLean) * in) * hold;
        float bounce = fromLift * (1f - in) + 9f * bump(ms / 145f) + 4f * bump((ms - 187f) / 164f);
        lift += bounce;
        squash += .09f * bump((ms - 104f) / 100f) - .05f * bounce / 9f;
        tail += bump(ms / 194f) - .42f * bump((ms - 185f) / 181f);
    }

    void clear() {
        up();
        perchX = takeoffX = landingX = X;
        settle();
    }

    private void settle() {
        left.rest();
        right.rest();
        fromLean = fromLook = fromLift = reachOrigin = targetX = hopLift = 0f;
        lean = look = squash = blink = lift = tail = 0f;
        flightMs = flightOffset = HOP_MS;
        tapping = false;
    }

    private static float clamp(float t) { return Math.max(0f, Math.min(1f, t)); }
    private static float smooth(float t) { t = clamp(t); return t * t * (3f - 2f * t); }
    private static float bump(float t) { t = clamp(t); return 4f * t * (1f - t); }
}
