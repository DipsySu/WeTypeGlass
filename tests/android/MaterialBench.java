package io.github.wetypeglass;

import android.graphics.RenderEffect;

import java.util.Arrays;

/** Android 13+ CPU microbenchmark & cache-invalidation check. No window, editor, GPU draw or stored settings. */
public final class MaterialBench {
    private static volatile RenderEffect sink;

    private static GlassStyle style(int gradient) {
        return new GlassStyle(GlassStyle.AUTO, 44, 23, 8, 50, 0xff07c160, gradient, 83, 200, 320, true);
    }

    private static RenderEffect get(GlassMaterial program, GlassStyle style) {
        return program == null
                ? GlassMaterial.create(1272, 1008, 0, 35f, true, false, style)
                : program.resting(1272, 1008, 0, 35f, true, false, style);
    }

    private static void measure(String label, GlassMaterial program, GlassStyle a, GlassStyle b) {
        long[] samples = new long[50];
        for (int i = 0; i < 10; i++) sink = get(program, (i & 1) == 0 ? a : b);
        for (int i = 0; i < samples.length; i++) {
            long start = System.nanoTime();
            sink = get(program, (i & 1) == 0 ? a : b);
            samples[i] = System.nanoTime() - start;
        }
        Arrays.sort(samples);
        System.out.println(label + " n=50 p50_ns=" + samples[24] + " p95_ns=" + samples[47]);
    }

    private static void changed(RenderEffect before, RenderEffect after, String what) {
        if (after == null || before == after) throw new AssertionError("no invalidation: " + what);
    }

    private static void handoff(GlassMaterial m, GlassStyle a) {
        m.resting(1272, 1008, 0, 35f, true, false, a);
        PressMotion press = new PressMotion();
        RenderEffect idle = m.effect(null, .1f, .08f);
        press.down(150, 260);
        press.down(345, 260);
        changed(idle, m.effect(press, .1f, .08f), "pressed key and glow");
        press.depth = 0f;
        changed(idle, m.effect(press, .1f, .08f), "afterglow alone");
        press.clear();
        if (idle != m.effect(press, .1f, .08f)) throw new AssertionError("rebuilt tilt on handoff");
        changed(idle, m.effect(null, .11f, .08f), "horizontal tilt");
        RenderEffect other = m.effect(null, .1f, .08f);
        changed(other, m.effect(null, .1f, .09f), "vertical tilt");
        RenderEffect end = m.effect(null, 0f, 0f);
        m.resetMotion();
        changed(end, m.effect(null, 0f, 0f), "new session at the same angle");
        RenderEffect old = m.effect(null, .1f, .08f);
        m.configure(1272, 1008, 0, 35f, true, true, a);
        changed(old, m.effect(null, .1f, .08f), "new style at same tilt");

        // Backspace pose invalidation when backspaceIcon is enabled.
        m.resting(1272, 1008, 0, 35f, true, false, a, true, false);
        RenderEffect bsIdle = m.effect(null, .1f, .08f);
        BackspaceMotion bs = new BackspaceMotion();
        bs.pressed(true, 100);
        bs.advance(160);
        changed(bsIdle, m.effect(null, .1f, .08f, bs), "backspace pose");
        bs.clear();
        if (bsIdle != m.effect(null, .1f, .08f, bs)) throw new AssertionError("rebuilt tilt after backspace");
    }

    private static void bite(GlassMaterial m, GlassStyle a) {
        RenderEffect idle = m.resting(1272, 1008, 0, 35f, true, false, a, true, false);
        RenderEffect tilted = m.effect(null, .1f, .08f);
        BackspaceMotion icon = new BackspaceMotion();
        icon.pressed(true, 0);
        icon.advance(103);
        RenderEffect closed = m.effect(null, .1f, .08f, icon);
        changed(tilted, closed, "bite without a bubble");
        icon.selected(true, 110);
        icon.advance(285);
        changed(closed, m.effect(null, .1f, .08f, icon), "turn on the same cap");
        PressMotion key = new PressMotion();
        key.down(256, 651);
        changed(tilted, m.effect(key, .1f, .08f, icon), "letter and bite together");
        icon.clear();
        if (tilted != m.effect(null, .1f, .08f, icon)) throw new AssertionError("cached a mouth pose");
        m.resetMotion();
        if (idle != m.resting(1272, 1008, 0, 35f, true, false, a, true, false))
            throw new AssertionError("lost static legend on reset");
        get(m, a);
        RenderEffect nativeKey = m.effect(null, 0f, 0f);
        icon.pressed(true, 500);
        icon.advance(600);
        if (nativeKey != m.effect(null, 0f, 0f, icon)) throw new AssertionError("moved a native key");
    }

    private static void gradientEdits(GlassMaterial m, GlassStyle a) {
        ColorRamp ramp = new ColorRamp(142, new int[]{0, 36, 77, 100}, new int[]{200, 227, 326, 320});
        GlassStyle multi = a.withRamp(ramp);
        RenderEffect start = get(m, multi);
        if (start != get(m, a.withRamp(ColorRamp.decode(ramp.encode()))))
            throw new AssertionError("identical imported ramp missed cache");
        changed(start, get(m, a.withRamp(ramp.move(1, 37))), "interior position");
        changed(get(m, multi), get(m, a.withRamp(ramp.withHue(2, 320))), "interior hue");
        changed(get(m, multi), get(m, a.withRamp(ramp.withAngle(143))), "direction");
        changed(get(m, multi), get(m, a.withRamp(ramp.remove(1))), "removed stop");
        changed(get(m, multi), get(m, a), "return to preset");
        changed(get(m, multi), m.resting(1272, 1008, 0, 35f, true, false, multi, false, true), "roundBottom");
    }

    public static void main(String[] args) {
        GlassStyle a = style(16), b = style(16), c = style(15);
        if (a == b || !a.equals(b) || a.equals(c)) throw new AssertionError("invalid fixture");
        GlassMaterial m = new GlassMaterial();
        RenderEffect rest = get(m, a);
        if (rest == null || rest != get(m, b)) {
            throw new AssertionError("equivalent styles missed");
        }
        PressMotion press = new PressMotion();
        press.down(150, 260);
        press.down(345, 260);
        changed(rest, m.effect(press, 0.1f, 0.08f), "motion");
        m.resetMotion();
        if (rest != get(m, a)) {
            throw new AssertionError("lost resting effect after motion");
        }
        changed(get(m, a), m.resting(1271, 1008, 0, 35f, true, false, a), "width");
        changed(get(m, a), m.resting(1272, 1007, 0, 35f, true, false, a), "height");
        changed(get(m, a), m.resting(1272, 1008, 1, 35f, true, false, a), "inset");
        changed(get(m, a), m.resting(1272, 1008, 0, 34f, true, false, a), "corner");
        changed(get(m, a), m.resting(1272, 1008, 0, 35f, false, false, a), "blur");
        changed(get(m, a), m.resting(1272, 1008, 0, 35f, true, true, a), "daylight");
        changed(get(m, a), get(m, c), "style");
        changed(m.resting(1272, 1008, 0, 35f, true, false, a, false, false),
                m.resting(1272, 1008, 0, 35f, true, false, a, true, false), "backspaceIcon");
        changed(m.resting(1272, 1008, 0, 35f, true, false, a, false, false),
                m.resting(1272, 1008, 0, 35f, true, false, a, false, true), "roundBottom");
        KeySpec k1 = new KeySpec(10, 200, 120, 350, KeySpec.KIND_LETTER, "q", true);
        KeySpec del = new KeySpec(1100, 575, 1255, 725, KeySpec.KIND_DELETE, "delete", true);
        java.util.List<KeySpec> layout = java.util.Arrays.asList(k1, del);
        RenderEffect noMap = m.resting(1272, 1008, 0, 35f, true, false, a, true, false);
        m.setToolTransition(1f);
        m.setKeyLayout(layout, 1272, 1008, KeySpec.layoutHash(layout, 1272, 1008));
        RenderEffect refreshed = m.refreshResting();
        changed(noMap, refreshed, "keyLayout");
        m.setToolTransition(0f);
        if (refreshed != m.resting(1272, 1008, 0, 35f, true, false, a, true, false)) {
            throw new AssertionError("refreshResting leaked toolTransition into rest cache");
        }
        RenderEffect before = get(m, a);
        m.configure(990, 800, 0, 28f, false, true, c);
        changed(before, get(m, b), "external configure");
        handoff(m, a);
        bite(m, a);
        gradientEdits(m, a);
        measure("fresh", null, a, b);
        measure("reuse", m, a, b);
        measure("recolour", m, a, c);
    }
}
