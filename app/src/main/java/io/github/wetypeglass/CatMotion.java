package io.github.wetypeglass;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/** Finite poses in the same 1272-wide design space as the glass and key bubbles. */
final class CatMotion {
    enum Posture { HIDDEN, PERCHED, TUCKED }

    static final float X = 636f, Y = 215f;
    static final int TAP_MS = 366, HOP_MS = 506;
    static final float REST = 27f;
    final CatRoute route = new CatRoute();
    private final Random random;
    // Until the overlay has measured the available space only the top ledge is safe.
    private int rows = 1;
    float perchX = X;
    private int flightOffset;

    CatMotion() { this(ThreadLocalRandom.current()); }

    CatMotion(Random random) { this.random = random; }

    int idleDelay() { return 2300 + random.nextInt(2101); }

    static int visibleRows(float height, float extra) {
        for (int row=2; row>0; row--) {
            if (height >= centerY(row,extra)+58f+.22f*extra) return row+1;
        }
        return 1;
    }

    void setRows(int visible) {
        if (visible < 1 || visible > 3) throw new IllegalArgumentException("letter rows");
        if (rows != visible) {
            rows = visible;
            clear();
        }
    }

    static float keyX(int row, int column) {
        return switch (row) {
            case 0 -> 69f + 126f*column + Math.min(column,1);
            case 1 -> 131f + 126f*column;
            default -> 256f + 126f*column + Math.min(column,2);
        };
    }

    static float centerY(int row, float extra) {
        return 281f + 185f*row + (row+.5f)*extra;
    }

    static final class Paw {
        final float home;
        float x, y, stretch, hit;
        private float fromX, fromY, toX, toY, fromStretch;
        // One guide per letter row. Retargeting blends from the visible curve.
        final float[] guides = new float[6];
        private final float[] start = new float[6], end = new float[6];

        Paw(float home) {
            this.home = home;
            rest();
        }

        void begin(float destX, float destY, int row, float extra, float origin, int sourceRow) {
            System.arraycopy(guides, 0, start, 0, guides.length);
            float side = destX < home ? 1f : -1f;
            boolean up = row < sourceRow;
            float edge = destX + side*(up ? 39f : 53f);
            if (row == sourceRow-1 && row >= 0 && Math.abs(destX) < 85f) {
                // The letter directly overhead needs an elbow around the outside ear.
                edge = Math.copySign(76f,home);
            }
            for (int r=0; r<3; r++) {
                if (row < 0) {
                    end[2*r] = home;
                    end[2*r+1] = 0;
                    continue;
                }
                // Walk the actual rows between the shoulder and the target. When
                // reaching up, curl around the lower rim instead of crossing its letter.
                int i = up ? Math.max(sourceRow-1-r,row) : Math.min(sourceRow+r,row);
                float gap = i == 0 ? 133f : 194f;
                float ideal = edge + side*Math.min(Math.abs(home-edge),62f*Math.abs(row-i));
                float via = gap + 126f*Math.round((ideal+origin-gap)/126f) - origin;
                end[2*r] = i == row ? edge : via;
                end[2*r+1] = centerY(i,extra)-Y + (up ? (i == row ? 69f : 8f) : -8f);
            }
            fromStretch = stretch;
            fromX = x;
            fromY = y;
            toX = destX;
            toY = destY;
        }

        void rest() {
            fromX = toX = x = home;
            fromY = toY = y = stretch = fromStretch = hit = 0f;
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
                stretch = fromStretch * (1f-f);
                hit = 0f;
            } else if (ms < 146) {
                float t = clamp(ms / 80f);
                float reach = 1f - (1f - t) * (1f - t) * (1f - t);
                // Shoulder follows the cat. The fingertip and guides stay on the keyboard.
                interpolate(reach, shift);
                x = fromX + (toX + shift - fromX) * reach;
                y = fromY + (toY - fromY) * reach;
                stretch = fromStretch + (1f-fromStretch)*reach;
                hit = bump((ms - 45f) / 120f);
            } else {
                float f = smooth((ms - 146f) / (TAP_MS - 146f));
                for (int i=0; i<6; i++) {
                    float target = end[i] + (i%2 == 0 ? shift : 0f);
                    guides[i] = target + ((i%2 == 0 ? home : 0f)-target)*f;
                }
                x = toX + shift + (home - toX - shift) * f;
                y = toY * (1f - f);
                stretch = 1f-f;
                hit = bump((ms - 45f) / 120f);
            }
        }
    }

    final Paw left = new Paw(-REST), right = new Paw(REST);
    float lift, lean, look, pitch, roll, blink, squash, tail, duck;
    private float fromLean, fromLift, fromLook, fromPitch, fromRoll, fromDuck;
    private float reachOrigin, targetX, targetY, rowPitch;
    private int held = -1;
    private boolean tapping;

    // Only recognised letter positions can move a paw. Menus, the bottom row and
    // unrecognised popups have no target. Keep no label or history of positions.
    boolean down(float x, float y, float extra) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(extra)
                || extra < -21f || extra > 33f) return false;
        int row = Math.round((y - 281f - extra * .5f) / (185f + extra));
        if (row < 0 || row > 2) return false;
        float center = centerY(row,extra);
        float first = row == 0 ? 69f : row == 1 ? 131f : 256f;
        int column = Math.round((x - first) / 126f);
        if (column < 0 || column >= (row == 0 ? 10 : row == 1 ? 9 : 7)) return false;
        float key = keyX(row,column);
        if (Math.abs(x - key) > 55f || Math.abs(y - center) > 68f) return false;
        int slot = row * 10 + column;
        if (held == slot) return false; // layout pass for a bubble already shown
        held = slot;
        // Restart the finite tap clock without restarting or truncating a hop in flight.
        tapping = true;
        route.landNext();
        flightOffset = route.time();
        reachOrigin = perchX;
        targetX = key;
        targetY = center;
        rowPitch = 185f + extra;
        fromLean = lean;
        fromLift = lift - 17f*route.air;
        fromLook = look;
        fromPitch = pitch;
        fromRoll = roll;
        fromDuck = duck;
        Paw reach = key < perchX ? left : right;
        Paw retract = reach == left ? right : left;
        // The pads land on the lower half of the cap, leaving the legend readable.
        int sourceRow = Math.round(route.row() - .40f*route.air);
        reach.begin(key - perchX, center - Y + 38f + .22f*extra, row, extra, perchX,sourceRow);
        retract.begin(retract.home, 0f, -1, 0f, perchX,sourceRow);
        return true;
    }

    void up() { held = -1; }

    int tapDuration() { return Math.max(TAP_MS, route.duration() - flightOffset); }

    boolean jump() {
        if (held >= 0 || tapping || route.active()) return false;
        route.plan(random, rows);
        flightOffset = 0;
        return true;
    }

    void advance(int ms) {
        route.sample(flightOffset + ms);
        perchX = route.x();
        if (!route.active() && (!tapping || ms >= TAP_MS)) { settle(); return; }
        lift = 17f*route.air;
        squash = .15f*route.windup + .17f*route.impact - .065f*route.air;
        blink = route.blink;
        tail = route.tail;
        look = route.gaze;
        pitch = route.pitch;
        roll = route.roll;
        if (!tapping) return;
        float shift = reachOrigin - perchX;
        left.sample(ms, shift);
        right.sample(ms, shift);
        float in = smooth(ms / 84f);
        float hold = 1f - smooth((ms - 140f) / 226f);
        float dx = targetX-perchX;
        float dy = targetY-Y - route.row()*rowPitch + route.air*65f;
        float aim = signed(dx/230f);
        float vertical = signed((dy+18f)/165f);
        look = follow(fromLook,aim,in,hold,route.gaze);
        pitch = follow(fromPitch,vertical,in,hold,route.pitch);
        roll = follow(fromRoll,6f*aim*vertical,in,hold,route.roll);
        lean = follow(fromLean,12f*signed(dx/390f),in,hold,0);
        // Make room for the mitten when reaching just above our own ears.
        duck = follow(fromDuck,clamp((-dy-40f)/60f)*clamp((108f-Math.abs(dx))/76f),in,hold,0);
        float bounce = fromLift*(1f-in) + 8f*bump(ms/145f) + 3f*bump((ms-187f)/164f);
        lift += bounce;
        squash += .09f*bump((ms-104f)/100f) - .05f*bounce/9f;
        tail += bump(ms/194f) - .42f*bump((ms-185f)/181f);
    }

    private static float follow(float from, float aim, float in, float hold, float idle) {
        return (from + (aim-from)*in)*hold + idle*(1f-hold);
    }

    void clear() {
        up();
        perchX = rows == 1 ? X : keyX(0,random.nextBoolean() ? 4 : 5);
        route.clear(perchX);
        settle();
    }

    private void settle() {
        left.rest();
        right.rest();
        fromLean = fromLook = fromLift = fromPitch = fromRoll = fromDuck = 0f;
        reachOrigin = targetX = targetY = 0f;
        lean = pitch = roll = squash = blink = lift = tail = duck = 0f;
        look = route.gaze;
        flightOffset = route.time();
        tapping = false;
    }

    private static float signed(float t) { return Math.max(-1f, Math.min(1f,t)); }
    private static float clamp(float t) { return Math.max(0f, Math.min(1f,t)); }
    private static float smooth(float t) { return CatRoute.smooth(t); }
    private static float bump(float t) { t = clamp(t); return 4f * t * (1f - t); }
}
