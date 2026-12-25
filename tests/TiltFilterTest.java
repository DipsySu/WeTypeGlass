package io.github.wetypeglass;

/** Deterministic gravity vectors in m/s², with a 20 Hz sensor clock. */
public final class TiltFilterTest {
    private final TiltFilter filter = new TiltFilter();
    private long time;

    private boolean step(float x, float y, float z, int rotation) {
        time += 50_000_000L;
        filter.sample(time,x,y,z,rotation);
        if (!filter.changed()) return false;
        filter.commit();
        return true;
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private void verify() {
        float[][] right = {{-4,0},{0,4},{4,0},{0,-4}};
        for (int rotation = 0; rotation < 4; rotation++) {
            filter.reset();
            check(!step(0,0,9.81f,rotation), "initial grip");
            for (int i=0; i<60; i++)
                check(!step(i%2==0 ? 0.03f : -0.03f,0,9.81f,rotation), "idle jitter");
            float[] v = right[rotation];
            check(step(v[0],v[1],9,rotation) && filter.x()>0 && filter.x()<0.12f,
                    "smooth start to the right");
            for (int i=0; i<25; i++) step(v[0],v[1],9,rotation);
            check(filter.x()>0.21f && filter.x()<=0.22f && Math.abs(filter.y())<0.0001f, "bounded drift");
            check(!step(v[0],v[1],9,rotation), "stable tilt must settle");
            for (int i=0; i<25; i++) step(-v[0],-v[1],9,rotation);
            check(filter.x()<-0.21f && filter.x()>=-0.22f, "reverse direction");
        }
        filter.reset();
        check(!step(0,0,0,0) && !step(Float.NaN,0,9,0) && !step(20,0,0,0),
                "reject invalid readings and knocks");
        check(!step(0,9.81f,0,0) && filter.x()==0 && filter.y()==0, "upright calibration");
        check(step(0,9,4,0) && filter.y()<0, "pitch near vertical");
        for (int i=0; i<25; i++) step(0,9,-4,0);
        check(filter.y()>0.17f && filter.y()<=0.18f, "reverse pitch");
        filter.sample(time-1,0,9,4,0);
        check(!filter.changed(), "reject out-of-order delivery");
        for (int i=0; i<25; i++) step(0,9.81f,0,0);
        check(Math.abs(filter.y())<0.005f, "return to initial grip");
    }

    public static void main(String[] args) {
        new TiltFilterTest().verify();
        System.out.println("Passed: gravity calibration, rotation, damping, bounds and idle filtering");
    }
}
