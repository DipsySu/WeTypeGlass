package io.github.wetypeglass;

import android.graphics.RenderEffect;

/** 独立进程材质准备基准测试入口。 */
public final class MaterialBench {
    private static RenderEffect prepare(GlassPrograms programs, boolean reuse, GlassStyle style) {
        return reuse
                ? programs.sheet().resting(1272, 1008, 0, 35f, true, false, style)
                : new GlassMaterial().resting(1272, 1008, 0, 35f, true, false, style);
    }

    private static long run(GlassPrograms programs, boolean reuse, int count, GlassStyle a, GlassStyle b) {
        long start = System.nanoTime();
        RenderEffect last = null;
        for (int i = 0; i < count; i++) {
            last = prepare(programs, reuse, (i & 1) == 0 ? a : b);
        }
        if (last == null) throw new AssertionError("missing render effect");
        return System.nanoTime() - start;
    }

    public static void main(String[] args) {
        GlassStyle a = new GlassStyle(GlassStyle.AUTO, 44, 23, 8, 50, 0xff07c160, 16, 83);
        GlassStyle b = new GlassStyle(GlassStyle.AUTO, 44, 23, 8, 50, 0xff07c160, 16, 83);
        GlassStyle c = new GlassStyle(GlassStyle.AUTO, 44, 23, 8, 50, 0xff07c160, 11, 83);
        GlassPrograms programs = new GlassPrograms();
        for (int i = 0; i < 10; i++) {
            prepare(programs, true, a);
            prepare(programs, false, a);
        }
        long freshNs = run(programs, false, 50, a, b);
        long reuseNs = run(programs, true, 50, a, b);
        long recolorNs = run(programs, true, 50, a, c);
        System.out.printf("fresh=%.2f ms/50, reuse=%.2f ms/50, recolor=%.2f ms/50%n",
                freshNs / 1e6, reuseNs / 1e6, recolorNs / 1e6);
    }
}
