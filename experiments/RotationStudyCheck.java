package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static io.github.wetypeglass.RotationStudy.*;

/** No Android components, timers or user data. Uses the real theme and optics classes. */
public final class RotationStudyCheck {
    private static final LocalDate ANCHOR = LocalDate.of(2028,2,28);
    private static final ThemeSettings MANUAL = CuratedThemes.ALL.get(0).settings();
    private static final ThemeSettings POLAR = CuratedThemes.ALL.get(2).settings();
    private static final ThemeSettings OCEAN = CuratedThemes.ALL.get(4).settings();

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static <T> T unexpected() {
        throw new AssertionError("read again during one composition");
    }

    private static void calendar() {
        var sequence = new ArrayList<>(List.of(8L,3L,9L));
        var daily = new Daily(ANCHOR,sequence);
        sequence.clear();
        var saved = Map.of(3L,POLAR,8L,OCEAN,9L,ThemeSettings.DEFAULT);
        var settings = new Settings(MANUAL,saved,daily);
        ThemeSettings[] expected = {OCEAN,POLAR,ThemeSettings.DEFAULT};
        for (int delta=-366;delta<=366;delta++) {
            LocalDate day = ANCHOR.plusDays(delta);
            for (int hour : new int[]{0,4,5,9,10,16,17,20,21,23}) {
                check(settings.resolve(day.atTime(hour,59)).equals(expected[Math.floorMod(delta,3)]),
                        "unexpected daily pick at "+day);
            }
        }
        var leap = ANCHOR.plusDays(1).atStartOfDay();
        check(new Settings(MANUAL,saved,new Daily(ANCHOR,List.of())).resolve(leap).equals(MANUAL),"empty");
        check(new Settings(MANUAL,Map.of(8L,OCEAN,9L,ThemeSettings.DEFAULT),daily)
                .resolve(leap).equals(MANUAL),"missing slot shifted the other entries");
        check(new Settings(MANUAL,saved,null).resolve(leap).equals(MANUAL),"disabled");
        System.out.println("Passed: 733 local calendar days, empty selection, missing and disabled slots");
    }

    private static void periods() {
        var plan = new Periods(Map.of(DayCycle.MORNING,1L,DayCycle.DAY,2L,
                DayCycle.DUSK,3L,DayCycle.NIGHT,4L));
        var saved = Map.of(1L,POLAR,2L,MANUAL,3L,CuratedThemes.ALL.get(3).settings(),4L,OCEAN);
        var settings = new Settings(ThemeSettings.DEFAULT,saved,plan);
        for (int minute=0;minute<1440;minute++) {
            int hour = minute/60;
            long slot = hour<5 || hour>=21 ? 4 : hour<10 ? 1 : hour<17 ? 2 : 3;
            check(settings.resolve(ANCHOR.atStartOfDay().plusMinutes(minute)).equals(saved.get(slot)),
                    "incorrect period at minute "+minute);
        }
        check(new Settings(MANUAL,saved,new Periods(Map.of())).resolve(ANCHOR.atStartOfDay())
                .equals(MANUAL),"missing phase");
        System.out.println("Passed: 1,440 local minutes, morning/day/dusk/night and unassigned phase");
    }

    private static void session() throws Exception {
        ColorRamp ramp = new ColorRamp(142,new int[]{0,36,77,100},new int[]{200,227,326,320});
        GlassStyle light = POLAR.light.withRamp(ramp).withOptics(Optics.DEFAULT.withCycle(DayCycle.AUTO));
        GlassStyle dark = OCEAN.dark.withOptics(Optics.DEFAULT.withCycle(DayCycle.DUSK));
        ThemeSettings multi = new ThemeSettings(GlassStyle.LIGHT,light,dark,false);
        byte[] original = ThemeFile.encode("手动",MANUAL);
        byte[] favourite = ThemeFile.encode("收藏",multi);
        var entry = ThemeFile.decode(new ByteArrayInputStream(favourite)).settings();
        var daily = new Daily(ANCHOR,List.of(8L,3L));
        var plan = new Settings(MANUAL,Map.of(8L,entry,3L,POLAR),daily);
        var keyboard = new RotationStudy();
        var shown = keyboard.open(() -> plan,() -> ANCHOR.atTime(20,59));
        check(shown.mode==GlassStyle.LIGHT && !shown.press && ramp.equals(shown.light.ramp),"partial theme");
        check(shown.light.optics.cycle()==DayCycle.DUSK,"phase at entry");
        for (int i=0;i<500;i++)
            check(keyboard.open(RotationStudyCheck::unexpected,RotationStudyCheck::unexpected)==shown,
                    "changed during input");
        keyboard.close();
        var later = keyboard.open(() -> plan,() -> ANCHOR.atTime(21,0));
        check(later.light.optics.cycle()==DayCycle.NIGHT && later.dark.optics.cycle()==DayCycle.DUSK,
                "independent auto and fixed optics");
        Supplier<LocalDateTime> midnight = () -> ANCHOR.plusDays(1).atStartOfDay();
        check(keyboard.open(() -> plan,midnight)==later,"midnight interrupted input");
        keyboard.close();
        keyboard.close();
        check(keyboard.open(() -> plan,midnight).equals(POLAR),"new day");
        var deleted = new Settings(MANUAL,Map.of(),daily);
        check(keyboard.open(() -> deleted,midnight).equals(POLAR),"deletion interrupted input");
        keyboard.close();
        check(keyboard.open(() -> deleted,midnight).equals(MANUAL),"deleted favourite");
        keyboard.close();
        check(keyboard.open(() -> new Settings(MANUAL,plan.saved(),null),midnight).equals(MANUAL),"manual");
        check(Arrays.equals(original,ThemeFile.encode("手动",MANUAL))
                && Arrays.equals(favourite,ThemeFile.encode("收藏",entry)),"changed a saved theme");
        System.out.println("Passed: 500 repeat opens, midnight, deletion, restoration, optics and theme files");
    }

    public static void main(String[] args) throws Exception {
        calendar();
        periods();
        session();
    }
}
