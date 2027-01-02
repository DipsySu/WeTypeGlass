package io.github.wetypeglass;

public final class PaletteResetTest {
    public static void main(String[] args) {
        GlassStyle base = GlassStyle.DEFAULT;
        ColorRamp ramp = new ColorRamp(35,new int[]{0,51,100},
                new int[]{base.hue1,77,base.hue2});
        assert !ramp.description().equals(ramp.withHue(1,191).description());
        assert !ramp.description().equals(ramp.move(1,52).description());
        assert !ramp.description().equals(ramp.withAngle(36).description());
        ThemeSettings both = ThemeSettings.DEFAULT.withStyle(true,base.withRamp(ramp))
                .withStyle(false,base.withRamp(ramp.withAngle(240)));
        for (boolean dormant : new boolean[]{false,true}) {
            StudioHistory edits = new StudioHistory(both);
            if (dormant) edits.record(ThemeSettings.DEFAULT);
            assert edits.customStyle(true).ramp.equals(ramp);
            assert edits.customStyle(false).ramp.angle() == 240;
            edits.reset();
            edits.record(ThemeSettings.DEFAULT);
            edits.reset();
            assert edits.current().equals(ThemeSettings.DEFAULT);
            assert edits.customStyle(true).ramp == null && edits.customStyle(false).ramp == null;
            assert edits.undo().equals(dormant ? ThemeSettings.DEFAULT : both);
            assert edits.customStyle(true).ramp.equals(ramp);
            assert edits.customStyle(false).ramp.angle() == 240;
            assert edits.redo().equals(ThemeSettings.DEFAULT) && !edits.canRedo();
            assert edits.customStyle(true).ramp == null && edits.customStyle(false).ramp == null;
        }
        StudioState state = new StudioState(ThemeSettings.DEFAULT,true);
        state.gradient(GlassStyle.CUSTOM,10,30);
        new RecentColors.Pick(0,0,0).select(state);
        assert state.current().hue1 == 10 && state.current().hue2 == 30;
        assert !state.theme.equals(ThemeSettings.DEFAULT);
        assert !state.canCompare(ThemeSettings.DEFAULT);
        state.apply(both);
        state.update(base.withRamp(ramp.withAngle(54)));
        assert state.canCompare(both);
        state.update(base.withRamp(ramp.withHue(1,126)));
        assert state.canCompare(both);
        state.adjust(StudioState.Dial.RADIUS,13);
        assert state.canCompare(both);
    }
}
