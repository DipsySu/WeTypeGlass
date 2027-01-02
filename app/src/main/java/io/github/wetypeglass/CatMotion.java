package io.github.wetypeglass;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/** Finite poses in the same 1272-wide design space as the glass and key bubbles. */
final class CatMotion {
    static final float X = 636f, Y = 215f;
    static final int TAP_MS = 366, HOP_MS = 506;
    static final float REST = 27f;
    final CatRoute route = new CatRoute();
    CatLayout layout = CatLayout.QWERTY;
    private final Random random;
    // Until the overlay has measured the available space only the top ledge is safe.
    private int rows = 1;
    float perchX = X;
    private int flightOffset;

    CatMotion() { this(ThreadLocalRandom.current()); }

    CatMotion(Random random) { this.random = random; }

    int idleDelay() { return 2300 + random.nextInt(2101); }

    static int visibleRows(float height, float extra) {
        return CatLayout.QWERTY.visibleRows(height,extra);
    }

    void setRows(int visible) {
        setLayout(layout,visible);
    }

    boolean setLayout(CatLayout next, int visible) {
        if (visible < 1 || visible > 3) throw new IllegalArgumentException("letter rows");
        if (layout == next && rows == visible) return false;
        layout = next;
        rows = visible;
        clear();
        return true;
    }

    static float keyX(int row, int column) {
        return CatLayout.QWERTY.centerX(row,column);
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

        void begin(float destX, float destY, int row, float extra, float origin, int sourceRow,
                   CatLayout layout, float offset) {
            System.arraycopy(guides, 0, start, 0, guides.length);
            float side = destX < home ? 1f : -1f;
            boolean up = row < sourceRow;
            float edge = destX + side*(up ? 39f : 53f);
            if (layout == CatLayout.T9) {
                // All three T9 rows share a gutter. Keep the long sleeve clear
                // of wide legends such as PQRS, even on a two-floor reach.
                edge = destX-offset + 133f*(offset == 0f ? side : Math.signum(offset));
            } else if (row == sourceRow-1 && row >= 0 && Math.abs(destX) < 85f) {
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
                float via = edge;
                if (i != row && layout == CatLayout.QWERTY) {
                    float gap = i == 0 ? 133f : 194f;
                    float ideal = edge + side*Math.min(Math.abs(home-edge),62f*Math.abs(row-i));
                    via = gap + 126f*Math.round((ideal+origin-gap)/126f) - origin;
                }
                end[2*r] = via;
                end[2*r+1] = layout.centerY(i,extra)-Y + (up ? (i == row ? 69f : 8f) : -8f);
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
    private float reachOrigin, targetX, targetY, rowExtra;
    private int held = -1;
    private boolean tapping;

    // Only recognised letter positions can move a paw. Menus, the bottom row and
    // unrecognised popups have no target. Keep no label or history of positions.
    boolean down(float x, float y, float extra) {
        int slot = layout.slot(x,y,extra);
        if (slot < 0 || held == slot) return false;
        int row = slot/10, column = slot%10;
        float center = layout.centerY(row,extra);
        float key = layout.centerX(row,column);
        int sourceRow = Math.round(route.row() - .40f*route.air);
        // On T9 the key directly overhead lines up with both ears. Land the
        // mitten beside them, still well inside the same wide key.
        float offset = layout == CatLayout.T9 && row == sourceRow-1 && Math.abs(key-perchX)<76f
                ? (key < perchX || (key == perchX && column == 2) ? -82f : 82f) : 0f;
        key += offset;
        held = slot;
        // Restart the finite tap clock without restarting or truncating a hop in flight.
        tapping = true;
        route.landNext();
        flightOffset = route.time();
        reachOrigin = perchX;
        targetX = key;
        targetY = center;
        rowExtra = extra;
        fromLean = lean;
        fromLift = lift - 17f*route.air;
        fromLook = look;
        fromPitch = pitch;
        fromRoll = roll;
        fromDuck = duck;
        Paw reach = key < perchX ? left : right;
        Paw retract = reach == left ? right : left;
        // The pads land on the lower half of the cap, leaving the legend readable.
        float pad = layout == CatLayout.T9 ? 42f : 38f;
        reach.begin(key-perchX,center-Y+pad+.22f*extra,row,extra,perchX,sourceRow,layout,offset);
        retract.begin(retract.home,0f,-1,0f,perchX,sourceRow,layout,0f);
        return true;
    }

    void up() { held = -1; }

    int tapDuration() { return Math.max(TAP_MS, route.duration() - flightOffset); }

    boolean jump() {
        if (held >= 0 || tapping || route.active()) return false;
        route.plan(random, rows, layout);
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
        float a = layout.rise(route.from.row,rowExtra), b = layout.rise(route.to.row,rowExtra);
        float dy = targetY-Y - (a+(b-a)*route.progress) + route.air*65f;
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
        perchX = rows == 1 || layout == CatLayout.T9 ? X : keyX(0,random.nextBoolean() ? 4 : 5);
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
