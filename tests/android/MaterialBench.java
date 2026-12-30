package io.github.wetypeglass;

import android.graphics.RenderEffect;

import java.util.Arrays;

/** Android 13+ CPU microbenchmark. No window, editor, GPU draw or stored settings. */
public final class MaterialBench {
    private static volatile RenderEffect sink;

    private static GlassStyle style(int gradient) {
        return new GlassStyle(GlassStyle.AUTO,44,23,8,50,0xff07c160,gradient,83,200,320,true);
    }

    private static RenderEffect get(GlassMaterial program, GlassStyle style) {
        return program == null
                ? GlassMaterial.create(1272,1008,0,35f,true,false,style)
                : program.resting(1272,1008,0,35f,true,false,style);
    }

    private static void measure(String label, GlassMaterial program, GlassStyle a, GlassStyle b) {
        long[] samples = new long[50];
        for (int i=0; i<10; i++) sink = get(program,(i&1)==0 ? a : b);
        for (int i=0; i<samples.length; i++) {
            long start = System.nanoTime();
            sink = get(program,(i&1)==0 ? a : b);
            samples[i] = System.nanoTime()-start;
        }
        Arrays.sort(samples);
        System.out.println(label+" n=50 p50_ns="+samples[24]+" p95_ns="+samples[47]);
    }

    private static void changed(RenderEffect before, RenderEffect after, String what) {
        if (after == null || before == after) throw new AssertionError("no invalidation: "+what);
    }

    public static void main(String[] args) {
        GlassStyle a = style(16), b = style(16), c = style(15);
        if (a==b || !a.equals(b) || a.equals(c)) throw new AssertionError("invalid fixture");
        GlassMaterial m = new GlassMaterial();
        RenderEffect rest = get(m,a);
        if (rest == null || rest != get(m,b)) throw new AssertionError("equivalent styles missed");
        PressMotion press = new PressMotion();
        press.down(150,260);
        press.down(345,260);
        changed(rest,m.effect(press,0.1f,0.08f),"motion");
        m.resetMotion();
        if (rest != get(m,a)) throw new AssertionError("lost resting effect after motion");
        changed(get(m,a),m.resting(1271,1008,0,35f,true,false,a),"width");
        changed(get(m,a),m.resting(1272,1007,0,35f,true,false,a),"height");
        changed(get(m,a),m.resting(1272,1008,1,35f,true,false,a),"inset");
        changed(get(m,a),m.resting(1272,1008,0,34f,true,false,a),"corner");
        changed(get(m,a),m.resting(1272,1008,0,35f,false,false,a),"blur");
        changed(get(m,a),m.resting(1272,1008,0,35f,true,true,a),"daylight");
        changed(get(m,a),get(m,c),"style");
        RenderEffect before = get(m,a);
        m.configure(990,800,0,28f,false,true,c);
        changed(before,get(m,b),"external configure");
        measure("fresh",null,a,b);
        measure("reuse",m,a,b);
        measure("recolour",m,a,c);
    }
}
