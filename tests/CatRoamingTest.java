package io.github.wetypeglass;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public final class CatRoamingTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void near(float actual, float expected) {
        check(Math.abs(actual-expected) < .01f, actual+" != "+expected);
    }

    private static void allKeys(CatMotion cat) {
        float perch = cat.perchX;
        for (float extra : new float[]{-21, 0, 33}) {
            for (int row = 0; row < 3; row++) {
                int count = row == 0 ? 10 : row == 1 ? 9 : 7;
                float y = 281 + 185*row + (row+.5f)*extra;
                for (int i = 0; i < count; i++) {
                    float x = 126*i + (row == 0 ? 69+Math.min(i,1) : row == 1 ? 131 : 256+Math.min(i,2));
                    check(cat.down(x,y,extra), "letter missed");
                    CatMotion.Paw paw = x < perch ? cat.left : cat.right;
                    cat.advance(94);
                    near(cat.perchX,perch);
                    near(perch+paw.x,x);
                    near(CatMotion.Y+paw.y, y+38+.22f*extra);
                    check(paw.hit > .8f && paw.stretch == 1f, "wrong paw");
                    // Guide points before the wrist must stay in the gaps between caps.
                    for (int j = 0; j < row; j++) {
                        float gap = (perch+paw.guides[2*j]-(j == 0 ? 133 : 194))/126;
                        near(gap,Math.round(gap));
                    }
                    cat.advance(cat.tapDuration());
                    check(!cat.jump(), "held key moved cat");
                    cat.up();
                    near(cat.perchX,perch);
                    near(cat.left.x,-27);
                    near(cat.right.x,27);
                }
            }
        }
    }

    private static void duringFlight(int seed, int at) {
        CatMotion cat = new CatMotion(new Random(seed));
        CatMotion reference = new CatMotion(new Random(seed));
        check(cat.jump() && reference.jump(), "takeoff");
        cat.advance(at);
        float x = cat.perchX;
        float key = x > 636 ? 256 : 1014;
        check(cat.down(key,651,0), "tap during jump");
        CatMotion.Paw paw = key < x ? cat.left : cat.right;
        cat.advance(0);
        near(cat.perchX,x);
        cat.advance(80);
        float gap = cat.perchX+paw.guides[0];
        for (int ms = 80; ms <= 146; ms += 6) {
            cat.advance(ms);
            reference.advance(at+ms);
            near(cat.perchX,reference.perchX);
            near(cat.perchX+paw.x,key);
            near(cat.perchX+paw.guides[0],gap);
            near(CatMotion.Y+paw.y,689);
        }
        // Retarget the other arm before the first has come back.
        float oldX = cat.perchX+paw.x;
        float opposite = key == 256 ? 1204 : 69;
        cat.up();
        check(cat.down(opposite,281,0), "second tap");
        cat.advance(0);
        near(cat.perchX+paw.x,oldX);
        cat.advance(95);
        near(cat.perchX+(opposite == 69 ? cat.left : cat.right).x,opposite);
        cat.advance(cat.tapDuration());
        reference.advance(CatMotion.HOP_MS);
        near(cat.perchX,reference.perchX);
        near(cat.left.stretch+cat.right.stretch,0);
        cat.clear();
        near(cat.perchX,636);
    }

    public static void main(String[] args) {
        CatMotion cat = new CatMotion(new Random(1302));
        Set<Float> seen = new HashSet<>();
        Set<Integer> delays = new HashSet<>();
        float previous = -1;
        for (int n = 0; n < 160; n++) {
            float start = cat.perchX;
            int delay = cat.idleDelay();
            check(delay >= 2300 && delay <= 4400, "unbounded idle delay");
            delays.add(delay);
            check(cat.jump() && !cat.jump(), "overlapping jumps");
            cat.advance(0);
            near(cat.perchX,start);
            cat.advance(220);
            float mid = cat.perchX;
            check(cat.lift > 15, "missing arc");
            cat.advance(CatMotion.HOP_MS);
            float end = cat.perchX;
            check(end >= 196 && end <= 1078 && end != previous, "unsafe or repetitive landing");
            check((end-start)*(mid-start) > 0 && (end-mid)*(end-start) > 0, "jump teleported");
            check(Math.abs(end-start) <= 378, "leap too far");
            near((end-196)%126,0);
            if (seen.add(end)) allKeys(cat);
            previous = start;
        }
        check(seen.size() == 8 && delays.size() > 90, "insufficient variation");
        for (int seed = 0; seed < 16; seed++)
            for (int ms = 0; ms < CatMotion.HOP_MS; ms += 11) duringFlight(seed,ms);
    }
}
