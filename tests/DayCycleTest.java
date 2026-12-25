package io.github.wetypeglass;

/** Pure JVM checks for the non-animating morning-to-night snapshot. */
public final class DayCycleTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void close(float actual, float expected, String message) {
        check(Math.abs(actual - expected) < 0.00001f, message + " " + actual);
    }

    public static void main(String[] args) {
        check(DayCycle.at(DayCycle.AUTO, 0) == DayCycle.NIGHT, "midnight");
        check(DayCycle.at(DayCycle.AUTO, 4) == DayCycle.NIGHT, "before morning");
        check(DayCycle.at(DayCycle.AUTO, 5) == DayCycle.MORNING, "morning boundary");
        check(DayCycle.at(DayCycle.AUTO, 9) == DayCycle.MORNING, "morning range");
        check(DayCycle.at(DayCycle.AUTO, 10) == DayCycle.DAY, "day boundary");
        check(DayCycle.at(DayCycle.AUTO, 16) == DayCycle.DAY, "day range");
        check(DayCycle.at(DayCycle.AUTO, 17) == DayCycle.DUSK, "dusk boundary");
        check(DayCycle.at(DayCycle.AUTO, 20) == DayCycle.DUSK, "dusk range");
        check(DayCycle.at(DayCycle.AUTO, 21) == DayCycle.NIGHT, "night boundary");
        check(DayCycle.at(DayCycle.AUTO, 23) == DayCycle.NIGHT, "night range");
        check(DayCycle.at(DayCycle.AUTO, -1) == DayCycle.OFF, "invalid low hour");
        check(DayCycle.at(DayCycle.AUTO, 24) == DayCycle.OFF, "invalid high hour");
        for (int phase = DayCycle.OFF; phase <= DayCycle.NIGHT; phase++)
            check(DayCycle.at(phase, 25) == phase, "explicit phase " + phase);
        check(DayCycle.at(99, 12) == DayCycle.OFF, "invalid setting");

        close(DayCycle.x(DayCycle.OFF), 0f, "off x");
        close(DayCycle.y(DayCycle.OFF), 0f, "off y");
        close(DayCycle.tint(DayCycle.OFF), 1f, "off tint");
        close(DayCycle.shine(DayCycle.OFF), 1f, "off shine");
        close(DayCycle.warmth(DayCycle.OFF), 0f, "off warmth");
        for (int phase = DayCycle.MORNING; phase <= DayCycle.NIGHT; phase++) {
            check(Math.abs(DayCycle.x(phase)) <= .10f, "x range");
            check(Math.abs(DayCycle.y(phase)) <= .08f, "y range");
            check(DayCycle.tint(phase) >= .65f && DayCycle.tint(phase) <= 1.10f, "tint range");
            check(DayCycle.shine(phase) >= .45f && DayCycle.shine(phase) <= 1.10f, "shine range");
            check(Math.abs(DayCycle.warmth(phase)) <= .06f, "warmth range");
        }
        check(DayCycle.warmth(DayCycle.MORNING) > 0f && DayCycle.warmth(DayCycle.DUSK) > 0f,
                "warm phases");
        check(DayCycle.warmth(DayCycle.NIGHT) < 0f, "cool night");
        GlassStyle iris = new GlassStyle(0,44,23,8,50,0xff07c160,7,75);
        GlassStyle auto = iris.withOptics(Optics.DEFAULT.withCycle(DayCycle.AUTO));
        GlassStyle dusk = auto.atHour(18);
        check(dusk.atHour(22)==dusk && dusk.optics.cycle()==DayCycle.DUSK, "static during a session");
        check(auto.atHour(22).edgeLight()<dusk.edgeLight() && auto.atHour(22).tintStrength()<iris.tintStrength(),
                "night reduces both");
        check(auto.atHour(11).optics.cycle()==DayCycle.DAY && auto.optics.cycle()==DayCycle.AUTO,
                "next session resolves without changing preferences");
        GlassStyle still = auto.place(-.15f,.06f);
        close(still.atHour(23).optics.horizontal(0),-.15f,"pin beats clock position");
        close(still.center().atHour(18).optics.horizontal(0),DayCycle.x(DayCycle.DUSK),"release to clock");
        check(iris.atHour(0)==iris, "no changes without clock mode");
        System.out.println("Passed: day cycle phase boundaries and bounded static appearance");
    }
}
