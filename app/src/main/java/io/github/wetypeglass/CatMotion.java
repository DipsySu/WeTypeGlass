package io.github.wetypeglass;

/** Finite poses in the same 1272-wide design space as the glass and key bubbles. */
final class CatMotion {
    enum Posture { HIDDEN, PERCHED, TUCKED }

    static final float X = 636f, Y = 215f;
    static final int TAP_MS = 366, HOP_MS = 506;
    static final float REST = 27f;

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

        void begin(float destX, float destY, int row, float extra) {
            System.arraycopy(guides, 0, start, 0, guides.length);
            float side = destX < home ? 1f : -1f;
            float edge = destX + side * 53f;
            for (int r=0; r<3; r++) {
                int i = Math.min(r, row);
                // Travel in the gutters. On the target row turn around the letter.
                float gap = i == 0 ? 133f : 194f;
                float ideal = edge + side * Math.min(Math.abs(home-edge), 62f * (row-i));
                float via = gap + 126f * Math.round((ideal + X - gap) / 126f) - X;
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

        private void interpolate(float[] a, float[] b, float f) {
            for (int i=0; i<6; i++) guides[i] = a[i] + (b[i]-a[i])*f;
        }

        void sample(int ms) {
            if (toY == 0f) {
                // The previous paw can still be in flight when typing with two thumbs.
                float f = smooth(ms / 146f);
                interpolate(start, end, f);
                x = fromX + (home - fromX) * f;
                y = fromY * (1f - f);
                hit = 0f;
            } else if (ms < 146) {
                float t = clamp(ms / 80f);
                float reach = 1f - (1f - t) * (1f - t) * (1f - t);
                interpolate(start, end, reach);
                x = fromX + (toX - fromX) * reach;
                y = fromY + (toY - fromY) * reach;
                hit = bump((ms - 45f) / 120f);
            } else {
                float f = smooth((ms - 146f) / (TAP_MS - 146f));
                for (int i=0; i<6; i++) guides[i] = end[i] + ((i%2 == 0 ? home : 0f)-end[i])*f;
                x = toX + (home - toX) * f;
                y = toY * (1f - f);
                hit = bump((ms - 45f) / 120f);
            }
            stretch = clamp((Math.abs(x - home) + y) / 66f);
        }
    }

    final Paw left = new Paw(-REST), right = new Paw(REST);
    float lift, lean, look, blink, squash, tail;
    private float fromLean, fromLift, fromLook, direction;
    private int held = -1;
    private boolean hop;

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
        hop = false;
        fromLean = lean;
        fromLift = lift;
        fromLook = look;
        direction = (key - X) / 564f;
        Paw reach = key < X ? left : right;
        Paw retract = reach == left ? right : left;
        // The pads land on the lower half of the cap, leaving the legend readable.
        reach.begin(key - X, center - Y + 38f + .22f * extra, row, extra);
        retract.begin(retract.home, 0f, -1, 0f);
        return true;
    }

    void up() { held = -1; }

    boolean jump() {
        if (held >= 0) return false;
        settle();
        hop = true;
        return true;
    }

    void advance(int ms) {
        if (hop) {
            if (ms >= HOP_MS) { settle(); return; }
            float t = ms / (float) HOP_MS;
            lift = 15f * bump((t - .15f) / .56f);
            squash = .12f * bump(t / .20f) + .12f * bump((t - .68f) / .25f) - .07f * lift / 15f;
            blink = bump((t - .66f) / .28f);
            tail = (float) Math.sin(t * Math.PI * 2);
            return;
        }
        if (ms >= TAP_MS) { settle(); return; }
        left.sample(ms);
        right.sample(ms);
        float in = smooth(ms / 84f);
        float hold = 1f - smooth((ms - 140f) / 226f);
        look = (fromLook + (direction - fromLook) * in) * hold;
        lean = (fromLean + (direction * 13f - fromLean) * in) * hold;
        lift = fromLift * (1f - in) + 9f * bump(ms / 145f) + 4f * bump((ms - 187f) / 164f);
        squash = .09f * bump((ms - 104f) / 100f) - .05f * lift / 9f;
        blink = 0f;
        tail = bump(ms / 194f) - .42f * bump((ms - 185f) / 181f);
    }

    void clear() { up(); settle(); }

    private void settle() {
        left.rest();
        right.rest();
        fromLean = fromLook = fromLift = direction = lean = look = squash = blink = lift = tail = 0f;
        hop = false;
    }

    private static float clamp(float t) { return Math.max(0f, Math.min(1f, t)); }
    private static float smooth(float t) { t = clamp(t); return t * t * (3f - 2f * t); }
    private static float bump(float t) { t = clamp(t); return 4f * t * (1f - t); }
}
