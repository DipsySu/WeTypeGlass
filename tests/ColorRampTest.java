package io.github.wetypeglass;

import java.util.Arrays;
import java.util.Random;

public final class ColorRampTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void rejects(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("invalid ramp accepted");
        } catch (IllegalArgumentException expected) { /* exact failure contract */ }
    }

    private static ColorRamp pair(int first, int last) {
        return new ColorRamp(0, new int[]{0,100}, new int[]{first,last});
    }

    private static void roundTrip(ColorRamp ramp) {
        int[] encoded = ramp.encode();
        ColorRamp copy = ColorRamp.decode(encoded);
        check(copy.equals(ramp) && ramp.equals(copy) && copy.hashCode() == ramp.hashCode(), "value equality");
        check(Arrays.equals(copy.encode(), encoded), "noncanonical encoding");
        Arrays.fill(encoded, -1);
        check(Arrays.equals(copy.encode(), ramp.encode()) && ramp.angle() >= 0, "array escaped");
    }

    private static void values() {
        int[] positions = {0,1,99,100}, hues = {359,0,8,358};
        ColorRamp ramp = new ColorRamp(359, positions, hues);
        positions[1] = hues[0] = 90;
        int[] row = {359,4,0,359,1,0,99,8,100,358};
        check(ColorRamp.MAX == 4 && Arrays.equals(ramp.encode(),row), "layout or constructor arrays");
        check(ramp.size() == 4 && ramp.angle() == 359 && ramp.position(1) == 1 && ramp.hue(0) == 359,
                "accessors");
        ColorRamp edited = ramp.withAngle(0).withHue(0,0).withHue(3,359).move(1,50);
        check(Arrays.equals(edited.encode(), new int[]{0,4,0,0,50,0,99,8,100,359}), "edits");
        check(Arrays.equals(ramp.encode(),row), "source mutated");
        check(!ramp.equals(null) && !ramp.equals(row) && !ramp.equals(ramp.withAngle(0))
                && !ramp.equals(ramp.withHue(2,7)) && !ramp.equals(ramp.move(2,98)), "missing field");
        check(ramp.equals(ramp.move(1,1).withHue(2,8).withAngle(359)), "same values");
        roundTrip(ramp);
        roundTrip(edited);
    }

    private static void invalid() {
        rejects(() -> new ColorRamp(0,null,new int[2]));
        rejects(() -> new ColorRamp(0,new int[2],null));
        rejects(() -> new ColorRamp(0,new int[]{0,100},new int[3]));
        for (int n : new int[]{0,1,5}) rejects(() -> new ColorRamp(0,new int[n],new int[n]));
        rejects(() -> ColorRamp.decode(null));
        for (int[] bad : new int[][]{
                {},{0},{0,0},{0,1,0,1},{0,-1},{0,Integer.MAX_VALUE},{0,Integer.MIN_VALUE},
                {0,2,0,0,100},{0,2,0,0,100,1,3},{0,5,0,1,25,2,50,3,75,4,100,5},
                {-1,2,0,0,100,1},{360,2,0,0,100,1},{0,2,0,-1,100,1},{0,2,0,0,100,360},
                {0,2,1,0,100,1},{0,2,0,0,99,1},{0,3,0,8,80,360,100,40},
                {0,3,0,4,0,3,100,2},{0,3,0,2,101,4,100,7},{0,4,0,4,90,2,30,5,100,6}
        }) rejects(() -> ColorRamp.decode(bad));
        ColorRamp a = pair(0,359);
        ColorRamp b = a.insert(33);
        ColorRamp c = b.insert(67);
        for (int index : new int[]{-1,2,Integer.MAX_VALUE}) {
            rejects(() -> a.hue(index));
            rejects(() -> a.position(index));
            rejects(() -> a.withHue(index,0));
        }
        for (int value : new int[]{-1,360,Integer.MIN_VALUE,Integer.MAX_VALUE}) {
            rejects(() -> a.withAngle(value));
            rejects(() -> a.withHue(1,value));
        }
        for (int index : new int[]{-1,0,3,4}) {
            rejects(() -> c.move(index,50));
            rejects(() -> c.remove(index));
        }
        rejects(() -> a.remove(1));
        rejects(() -> a.move(1,50));
        for (int x : new int[]{-1,0,33,100,101}) rejects(() -> b.insert(x));
        for (int x : new int[]{-1,0,67,90,100,101}) rejects(() -> c.move(1,x));
        rejects(() -> c.move(2,33));
        rejects(() -> c.insert(50));
    }

    private static void interpolate() {
        check(pair(350,10).insert(25).hue(1) == 355, "red forward");
        check(pair(10,350).insert(25).hue(1) == 5, "red backward");
        check(pair(359,1).insert(50).hue(1) == 0 && pair(1,359).insert(50).hue(1) == 0, "red seam");
        check(pair(359,0).insert(50).hue(1) == 0, "round and wrap");
        check(pair(0,180).insert(50).hue(1) == 270, "180 degree tie");
        check(pair(179,179).insert(99).hue(1) == 179, "constant hue");
        ColorRamp base = pair(100,40).insert(40).withHue(1,340);
        check(base.insert(55).hue(2) == 355 && base.insert(20).hue(1) == 40, "local interval");
        check(base.insert(1).remove(1).equals(base) && base.insert(99).remove(2).equals(base),
                "insert/remove near endpoints");
    }

    private static void randomEdits() {
        Random random = new Random(270);
        for (int i = 0; i < 500; i++) {
            ColorRamp original = pair(random.nextInt(360),random.nextInt(360)).withAngle(random.nextInt(360));
            int x = 1 + random.nextInt(99);
            int y = 1 + random.nextInt(98);
            if (y >= x) y++;
            ColorRamp three = original.insert(x);
            ColorRamp four = three.insert(y);
            int inserted = x < y ? 2 : 1;
            check(four.remove(inserted).equals(three) && three.remove(1).equals(original), "random delete");
            int low = four.position(inserted-1), high = four.position(inserted+1);
            int p = low + 1 + random.nextInt(high - low - 1);
            ColorRamp moved = four.move(inserted,p);
            check(moved.position(inserted) == p && moved.hue(inserted) == four.hue(inserted)
                    && moved.move(inserted,y).equals(four), "random move");
            check(moved.remove(inserted).remove(1).equals(original), "endpoints changed");
            roundTrip(original);
            roundTrip(three);
            roundTrip(four);
            roundTrip(moved);
        }
    }

    public static void main(String[] args) {
        values();
        invalid();
        interpolate();
        randomEdits();
        System.out.println("Passed: immutable colour ramps, invalid inputs, hue arcs and 500 edit sequences");
    }
}
