package io.github.wetypeglass;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Exercise the actual theme editor, not just the colour-stop codec. */
public final class RampStateTest {
    private static final ColorRamp RAMP =
            new ColorRamp(359, new int[]{0,48,49,100},new int[]{350,345,114,359});

    public static void main(String[] args) {
        GlassStyle day = new GlassStyle(0,61,9,7,44,0xff29b481,3,71,21,350,true)
                .withOptics(Optics.DEFAULT.withShape(2).withFinish(2).withCycle(DayCycle.AUTO));
        GlassStyle night = new GlassStyle(0,41,24,14,64,0xff9844ac,6,58,207,11,false);
        ThemeSettings initial = new ThemeSettings(GlassStyle.AUTO,day,night,false);
        StudioState state = new StudioState(initial,true);
        StudioHistory history = new StudioHistory(initial);
        GlassStyle multi = day.withRamp(RAMP);
        RecentColors.Pick pick = RecentColors.Pick.from(multi);
        pick.select(state);
        assert state.current().equals(multi) && state.theme.dark.equals(night);
        assert state.collection() == StudioState.CUSTOM && state.canCompare(initial);
        assert multi.hue1 == 350 && multi.hue2 == 359;
        assert multi.atHour(9).ramp.equals(RAMP) && multi.withGravity(false).ramp.equals(RAMP);
        assert multi.center().ramp.equals(RAMP) && multi.place(.4f,.5f).ramp.equals(RAMP);
        assert multi.finish(GlassStyle.Finish.ORIGINAL).ramp.equals(RAMP);
        assert multi.borrowGlass(night).ramp.equals(RAMP);
        assert night.borrowGlass(multi).ramp == null && multi.borrowColors(night).ramp == null;
        GlassStyle borrowed = night.borrowColors(multi);
        assert borrowed.ramp.equals(RAMP) && !borrowed.gravity && borrowed.blur == night.blur;
        for (StudioState.Dial dial : StudioState.Dial.values()) {
            state.adjust(dial,12);
            assert state.current().ramp.equals(RAMP) && state.current().gravity;
        }
        state.accent(0xff1266ee);
        state.resetGlass();
        assert state.current().ramp.equals(RAMP) && state.current().strength == 12;
        assert !state.theme.press && state.theme.dark.equals(night);
        history.record(state.theme);
        ThemeSettings edited = state.theme;
        state.gradient(11,350,359);
        assert state.current().ramp == null && state.collection() == StudioState.PAINTINGS;
        history.record(state.theme);
        assert history.undo().equals(edited) && history.undo().equals(initial);
        state.apply(history.redo());
        assert state.theme.equals(edited);
        state.copyToOther();
        state.select(false);
        assert state.current().equals(edited.light);
        for (int mode : new int[]{GlassStyle.AUTO,GlassStyle.LIGHT,GlassStyle.DARK}) {
            ThemeSettings both = state.theme.withMode(mode).withPress(true);
            ThemeSettings base = ThemeSettings.decode(both.encode());
            assert base.light.ramp == null && base.dark.ramp == null;
            assert base.light.hue1 == 350 && base.dark.hue2 == 359;
            assert ThemeRamps.attach(base,ThemeRamps.encode(both)).equals(both);
        }

        // Same endpoints, distinct middles, positions and axes must not collapse.
        String stored = "1/2";
        List<RecentColors.Pick> picks = new ArrayList<>();
        for (ColorRamp r : List.of(RAMP,RAMP.withAngle(358),RAMP.move(1,47),RAMP.withHue(2,358))) {
            GlassStyle style = day.withRamp(r);
            stored = RecentColors.remember(stored,style);
            picks.add(RecentColors.Pick.from(style));
        }
        Collections.reverse(picks);
        assert RecentColors.read(stored).equals(picks);
        assert RecentColors.remember(stored,day.withRamp(picks.get(0).ramp())).equals(stored);
        assert RecentColors.read("m:bad/2/m:-/8,350,359").equals(
                List.of(new RecentColors.Pick(2,0,0),new RecentColors.Pick(8,350,359)));
        for (RecentColors.Pick recent : RecentColors.read(stored)) {
            state.apply(initial);
            recent.select(state);
            assert state.current().ramp.equals(recent.ramp()) && state.theme.light.equals(day);
        }
        state.gradient(GlassStyle.CUSTOM,350,359);
        assert !RecentColors.Pick.from(state.current()).equals(pick);
        assert !multi.equals(day.withRamp(RAMP.withAngle(90)));

        // The last two custom palettes share both endpoints. The visible preset
        // must reopen the right one after undo, even if recent colours disagree.
        ColorRamp alt = RAMP.withHue(2,35).withAngle(90);
        StudioState editor = new StudioState(initial,true);
        StudioHistory edits = new StudioHistory(initial);
        pick.select(editor);
        edits.record(editor.theme);
        editor.gradient(4,350,359);
        edits.record(editor.theme);
        assert edits.customStyle(true).ramp.equals(RAMP);
        assert edits.customStyle(false).ramp == null;
        editor.update(day.withRamp(alt));
        edits.record(editor.theme);
        editor.gradient(4,350,359);
        edits.record(editor.theme);
        assert edits.customStyle(true).ramp.equals(alt);
        edits.undo();
        editor.apply(edits.undo());
        assert edits.customStyle(true).ramp.equals(RAMP);
        assert editor.current().ramp == null && ThemeRamps.encode(editor.theme) == null;
        for (int i=0;i<40;i++) {
            editor.adjust(StudioState.Dial.STRENGTH,i);
            edits.record(editor.theme);
        }
        assert edits.customStyle(true).ramp.equals(RAMP);
        assert edits.customStyle(true).strength == 39 && !edits.canRedo();
        editor.gradient(GlassStyle.CUSTOM,350,359);
        edits.record(editor.theme);
        editor.gradient(5,350,359);
        edits.record(editor.theme);
        assert edits.customStyle(true).ramp == null;
        assert edits.customStyle(true).gradient == GlassStyle.CUSTOM;
    }
}
