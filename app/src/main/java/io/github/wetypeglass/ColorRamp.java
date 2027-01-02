package io.github.wetypeglass;

import java.util.Arrays;

/** Immutable gradient stops. Positions are percentages, angles and hues are degrees. */
final class ColorRamp {
    static final int MAX = 4;
    private final int angle;
    private final int[] positions, hues;

    ColorRamp(int angle, int[] positions, int[] hues) {
        if (positions == null || hues == null || positions.length != hues.length
                || positions.length < 2 || positions.length > MAX)
            throw new IllegalArgumentException("node count");
        this.angle = degrees(angle);
        this.positions = positions.clone();
        this.hues = hues.clone();
        if (this.positions[0] != 0 || this.positions[size()-1] != 100)
            throw new IllegalArgumentException("endpoints");
        for (int i = 0; i < size(); i++) {
            if (i > 0 && this.positions[i-1] >= this.positions[i])
                throw new IllegalArgumentException("node order");
            degrees(this.hues[i]);
        }
    }

    private static int degrees(int value) {
        if (value < 0 || value >= 360) throw new IllegalArgumentException("degrees");
        return value;
    }

    private int checkedIndex(int i) {
        if (i < 0 || i >= size()) throw new IllegalArgumentException("node index");
        return i;
    }

    private void checkInterior(int i) {
        if (i <= 0 || i >= size()-1) throw new IllegalArgumentException("expected interior node");
    }

    int angle() { return angle; }

    // Two palettes can have the same count, angle and endpoints. Describe
    // the interior colours for screen readers as well as showing the swatch.
    String description() {
        StringBuilder text = new StringBuilder("多色渐变，").append(size()).append(" 个色点，方向 ")
                .append(angle).append(" 度");
        for (int i=0;i<size();i++)
            text.append("，").append(position(i)).append("% 处色相 ").append(hue(i)).append(" 度");
        return text.toString();
    }
    int size() { return positions.length; }
    int position(int index) { return positions[checkedIndex(index)]; }
    int hue(int index) { return hues[checkedIndex(index)]; }

    ColorRamp withAngle(int angle) { return new ColorRamp(angle, positions, hues); }

    ColorRamp withHue(int index, int hue) {
        int[] next = hues.clone();
        next[checkedIndex(index)] = hue;
        return new ColorRamp(angle, positions, next);
    }

    ColorRamp move(int index, int position) {
        checkInterior(index);
        int[] next = positions.clone();
        next[index] = position;
        return new ColorRamp(angle, next, hues);
    }

    ColorRamp insert(int position) {
        if (size() == MAX || position <= 0 || position >= 100)
            throw new IllegalArgumentException("cannot insert node");
        int right = 1;
        while (position > positions[right]) right++;
        if (position == positions[right]) throw new IllegalArgumentException("duplicate node");
        int left = right - 1;
        // Follow GlassStyle's shorter hue arc, taking the negative arc for a 180° tie.
        int arc = (hues[right] - hues[left] + 540) % 360 - 180;
        int span = positions[right] - positions[left];
        int offset = Math.round(arc * (position - positions[left]) / (float) span);
        int hue = Math.floorMod(hues[left] + offset, 360);
        return new ColorRamp(angle, add(positions, right, position), add(hues, right, hue));
    }

    private static int[] add(int[] values, int index, int value) {
        int[] next = Arrays.copyOf(values, values.length + 1);
        System.arraycopy(values, index, next, index + 1, values.length - index);
        next[index] = value;
        return next;
    }

    ColorRamp remove(int index) {
        checkInterior(index);
        return new ColorRamp(angle, drop(positions, index), drop(hues, index));
    }

    private static int[] drop(int[] values, int index) {
        int[] next = Arrays.copyOf(values, values.length - 1);
        System.arraycopy(values, index + 1, next, index, next.length - index);
        return next;
    }

    int[] encode() {
        int[] values = new int[2 + 2 * size()];
        values[0] = angle;
        values[1] = size();
        for (int i = 0; i < size(); i++) {
            values[2 + 2*i] = positions[i];
            values[3 + 2*i] = hues[i];
        }
        return values;
    }

    static ColorRamp decode(int[] values) {
        if (values == null || values.length < 2 || values[1] < 2 || values[1] > MAX
                || values.length != 2 + 2 * values[1])
            throw new IllegalArgumentException("invalid ramp length");
        int[] positions = new int[values[1]], hues = new int[values[1]];
        for (int i = 0; i < positions.length; i++) {
            positions[i] = values[2 + 2*i];
            hues[i] = values[3 + 2*i];
        }
        return new ColorRamp(values[0], positions, hues);
    }

    @Override public boolean equals(Object other) {
        return other instanceof ColorRamp r && angle == r.angle
                && Arrays.equals(positions, r.positions) && Arrays.equals(hues, r.hues);
    }

    @Override public int hashCode() {
        return 31 * (31 * angle + Arrays.hashCode(positions)) + Arrays.hashCode(hues);
    }
}
