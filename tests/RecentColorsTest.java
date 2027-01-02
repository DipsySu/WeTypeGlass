package io.github.wetypeglass;

import java.util.List;

public final class RecentColorsTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void roundTrip(boolean light) {
        StudioState state = new StudioState(ThemeSettings.DEFAULT,light);
        state.gradient(11,22,312);
        ThemeSettings startingTheme = state.theme;
        String history = RecentColors.remember("",state.current());
        state.gradient(7,22,312);
        history = RecentColors.remember(history,state.current());
        state.gradient(11,22,312);
        history = RecentColors.remember(history,state.current());
        check(state.theme.equals(startingTheme), "round trip changed the original theme");
        check(history.equals("11/7"), "round trip discarded the intermediate colour");
    }

    public static void main(String[] args) {
        roundTrip(true);
        roundTrip(false);
        StudioState state = new StudioState(ThemeSettings.DEFAULT,true);
        ThemeSettings before = state.theme;
        for (int group : new int[]{1,2,0,1}) {
            state.browse(group);
            check(state.collection() == group && state.theme.equals(before), "browsing changed the theme");
        }
        state.gradient(GlassStyle.CUSTOM,22,312);
        String list = RecentColors.remember(null,state.current());
        state.gradient(GlassStyle.CUSTOM,23,313);
        list = RecentColors.remember(list,state.current());
        check(state.collection() == StudioState.CUSTOM, "custom group");
        state.gradient(11,23,313);
        list = RecentColors.remember(list,state.current());
        state.gradient(7,23,313);
        list = RecentColors.remember(list,state.current());
        check(list.equals("7/11/8,23,313/8,22,312"), "history order");
        RecentColors.read(list).get(1).select(state);
        check(state.collection() == StudioState.PAINTINGS && state.current().hue1 == 23,
                "preset discarded custom colours");
        list = RecentColors.remember(list,state.current());
        check(list.equals("11/7/8,23,313/8,22,312"), "promotion duplicated a preset");
        RecentColors.read(list).get(3).select(state);
        check(state.current().hue1==22 && state.current().hue2==312, "lost custom hue");
        state.adjust(StudioState.Dial.STRENGTH,40);
        state.gradient(11,22,312);
        check(RecentColors.remember(list,state.current()).equals(list), "preset retained dormant hues");
        String dirty = "bad/20/7/8,4/8,-1,3/8,0,360/8/7/2,5/1";
        check(RecentColors.read(dirty).equals(List.of(new RecentColors.Pick(7,0,0),
                new RecentColors.Pick(1,0,0))), "read invalid values");
        check(RecentColors.read("19").equals(List.of(new RecentColors.Pick(GlassStyle.WALLPAPER,0,0))),
                "wallpaper gradient accepted");
        check(RecentColors.read("8,1,2/7/6/5/4").size() == 4, "history bound");
        state.gradient(0,22,312);
        check(RecentColors.remember(list,state.current()).equals("0/11/7/8,23,313"), "oldest eviction");
        check(state.theme.dark.equals(before.dark),"other profile changed");
        StudioHistory log = new StudioHistory(state.theme);
        state.gradient(11,22,312);
        state.adjust(StudioState.Dial.STRENGTH,75);
        log.record(state.theme);
        for (int i=74;i>=40;i--) state.adjust(StudioState.Dial.STRENGTH,i);
        log.record(state.theme);
        state.apply(log.undo());
        check(state.current().gradient==11 && state.current().strength==75
                && state.theme.dark.equals(before.dark), "drag did not undo as a single edit");
        System.out.println("Passed: palette browsing, recency, custom hues, limits and drag undo");
    }
}
