package io.github.wetypeglass;

import java.util.Random;

/** A short trip between key tops. All waypoints are chosen before the first frame. */
final class CatRoute {
    static final class Point {
        float x, facing;
        int row, time;
    }

    private final Point[] points = {new Point(),new Point(),new Point(),new Point(),new Point()};
    Point from = points[0], to = from;
    private int count, leg;
    private int elapsed;
    private int previous = -1;
    float progress, air, windup, impact, gaze, pitch, blink, tail, roll;

    CatRoute() { clear(CatMotion.X); }

    void clear(float x) {
        count = leg = elapsed = 0;
        previous = -1;
        from = to = points[0];
        from.x = x;
        from.time = from.row = 0;
        from.facing = 0;
        progress = air = windup = impact = gaze = pitch = blink = tail = roll = 0;
    }

    boolean active() { return elapsed < duration(); }
    int duration() { return points[count].time; }
    int time() { return elapsed; }
    float x() { return from.x + (to.x-from.x)*progress; }
    float row() { return from.row + (to.row-from.row)*progress; }

    // A tap keeps the in-flight arc and discards only the later, unstarted jumps.
    void landNext() { count = leg; }

    void plan(Random random, int rows, CatLayout layout) {
        Point origin = points[0];
        origin.x = to.x;
        origin.row = to.row;
        origin.facing = to.facing;
        origin.time = 0;
        boolean firstTrip = previous < 0;
        count = rows == 1 ? 1 : 2 + random.nextInt(3);
        for (int i = 1; i <= count; i++) {
            Point start = points[i-1], end = points[i];
            int avoid = i == 1 ? previous : id(points[i-2]);
            if (firstTrip && i < rows) {
                // Show each available floor on the first outing.
                end.row = i;
            } else if (rows == 1 || (i > 1 && random.nextInt(3) == 0)) {
                end.row = start.row;
            } else if (start.row == 0 || start.row == rows-1) {
                end.row = start.row == 0 ? 1 : start.row-1;
            } else {
                end.row = random.nextBoolean() ? start.row-1 : start.row+1;
            }
            end.x = destination(random, layout, rows, start, end.row, avoid);
            float dx = end.x - start.x;
            end.facing = Math.signum(dx) * .48f;
            int length = rows == 1 ? CatMotion.HOP_MS
                    : 455 + Math.round(Math.abs(dx)*.42f) + (start.row == end.row ? 0 : 106);
            end.time = start.time + length;
        }
        leg = 1;
        sample(0);
    }

    private static int id(Point point) { return 1272*point.row + (int)point.x; }

    private static float destination(Random random, CatLayout layout, int rows, Point start, int row, int avoid) {
        int width = layout.columns(row);
        int margin = rows == 1 && layout == CatLayout.QWERTY ? 1 : 0;
        int weights = 0;
        float target = start.x;
        for (int i = margin; i < width-margin; i++) {
            float x = layout.centerX(row,i);
            float dx = x-start.x;
            if (1272*row + (int)x == avoid) continue;
            if (layout == CatLayout.T9) {
                // Aligned columns permit a vertical hop. Never jump in place.
                if (row == start.row ? dx == 0f : Math.abs(dx) > 266f) continue;
            } else if (Math.abs(dx) < (row == start.row ? 120 : 50) || Math.abs(dx) > 378) continue;
            // Prefer to keep running in one direction; leave room for an occasional turn.
            int weight = dx == 0f || Math.abs(dx) > 378f ? 1 : dx*start.facing > 0 ? 3 : 2;
            weights += weight;
            if (random.nextInt(weights) < weight) target = x;
        }
        return target;
    }

    void sample(int ms) {
        if (count == 0) return;
        elapsed = Math.min(ms, duration());
        while (leg < count && elapsed >= points[leg].time) leg++;
        from = points[leg-1];
        to = points[leg];
        previous = id(from);
        float t = (elapsed-from.time)/(float)(to.time-from.time);
        // The eyes lead. A short crouch, an uninterrupted flight and a soft landing
        // share a single time base even when two frames straddle a waypoint.
        progress = smooth((t-.16f)/.59f);
        air = 4f*progress*(1f-progress);
        windup = pulse(t/.20f);
        impact = pulse((t-.73f)/.22f);
        blink = pulse((t-.715f)/.17f);
        float dir = Math.signum(to.x-from.x);
        float turn = smooth(t/.21f), relax = smooth((t-.69f)/.31f);
        float heading = from.facing + (.96f*dir-from.facing)*turn;
        gaze = heading + (to.facing-heading)*relax;
        float slope = to.row-from.row;
        pitch = (.68f*slope + .55f*(2f*progress-1f)) * turn*(1-relax);
        pitch = Math.max(-1f, Math.min(1f,pitch));
        roll = dir*(pitch*7f - 3f*air + 3.5f*impact);
        tail = dir*(.55f*windup - air + .58f*impact);
    }

    private static float pulse(float t) {
        float p = smooth(t);
        return 4f*p*(1f-p);
    }

    static float smooth(float t) {
        t = Math.max(0f, Math.min(1f,t));
        return t*t*(3f-2f*t);
    }
}
