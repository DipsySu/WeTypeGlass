package io.github.wetypeglass;

/**
 * Optional appearance fields following the 2.3 theme row. Positions describe
 * the rendered composition in thousandths, never raw accelerometer samples.
 */
record Optics(int x, int y, int pose, int shape, int finish, int cycle) {
    static final int DEFAULT_POSE = 0, PLACED = 1, RESTORE_MOTION = 2;
    static final Optics DEFAULT = new Optics(0,0,0,0,0,0);

    Optics {
        pose = valid(pose,RESTORE_MOTION);
        x = pose == DEFAULT_POSE ? 0 : Math.max(-245,Math.min(245,x));
        y = pose == DEFAULT_POSE ? 0 : Math.max(-235,Math.min(235,y));
        shape = valid(shape,5);
        finish = valid(finish,5);
        cycle = valid(cycle,5);
    }

    private static int valid(int value, int max) { return value < 0 || value > max ? 0 : value; }
    boolean placed() { return pose != DEFAULT_POSE; }

    Optics place(float dx,float dy,boolean moving) {
        return new Optics(Math.round(dx*1000),Math.round(dy*1000),
                moving || pose==RESTORE_MOTION ? RESTORE_MOTION : PLACED,shape,finish,cycle);
    }

    Optics withCycle(int value) { return new Optics(x,y,pose,shape,finish,value); }
    Optics withFinish(int value) { return new Optics(x,y,pose,shape,value,cycle); }
    Optics withShape(int value) { return new Optics(x,y,pose,value,finish,cycle); }

    Optics center() { return new Optics(0,0,DEFAULT_POSE,shape,finish,cycle); }

    // Keep room for drift from a saved extreme without folding the field over.
    float horizontal(float delta) { return offset(placed() ? x : Math.round(DayCycle.x(cycle)*1000),delta,.245f); }
    float vertical(float delta) { return offset(placed() ? y : Math.round(DayCycle.y(cycle)*1000),delta,.235f); }

    private static float offset(int base,float delta,float limit) {
        if (base == 0) return delta;
        float value = base*.001f;
        return Math.max(-limit,Math.min(limit,value + delta*(value*delta > 0 ? 1f-Math.abs(value)/.25f : .8f)));
    }
}
