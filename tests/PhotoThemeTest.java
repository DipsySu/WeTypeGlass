package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** Versioned photo themes and the editor paths that must keep all three pigments. */
public final class PhotoThemeTest {
    private static final PhotoTone LIGHT = new PhotoTone(0xffb0c5da,0xffcac7c5,0xffe2c8ad);
    private static final PhotoTone DARK = new PhotoTone(0xffb99f86,0xffa19e9c,0xff889cb0);
    private static final String DAY = "p:B0C5DA,CAC7C5,E2C8AD", NIGHT = "p:B99F86,A19E9C,889CB0";
    private static final String NODES = "35,3,0,200,50,260,100,320";
    private static final ColorRamp RAMP = new ColorRamp(35,new int[]{0,50,100},new int[]{200,260,320});

    private static ThemeFile.Theme read(String text) throws IOException {
        return ThemeFile.decode(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String encode(String name,ThemeSettings theme) throws IOException {
        return new String(ThemeFile.encodeRows(name,theme),StandardCharsets.UTF_8);
    }

    private static void reject(String text) {
        try { read(text); }
        catch (IOException expected) { return; }
        throw new AssertionError("accepted malformed photo theme: "+text);
    }

    private static String roundTrip(ThemeSettings theme,int version,String extra) throws IOException {
        String text = encode("原调",theme);
        String[] rows = text.split("\n",-1);
        assert rows[0].equals("WeTypeGlass/"+version);
        assert rows[2].split(",",-1).length==35;
        assert rows.length==(extra==null ? 4 : 5) && (extra==null || rows[3].equals(extra));
        assert read(text.replace("\n","\r\n")).settings().equals(theme);
        ThemeFile.Theme restored = read(text);
        assert restored.settings().equals(theme) && restored.name().equals("原调");
        assert encode(restored.name(),restored.settings()).equals(text);
        assert Arrays.equals(restored.settings().light.customStops(),theme.light.customStops());
        assert Arrays.equals(restored.settings().dark.customStops(),theme.dark.customStops());
        return text;
    }

    private static void legacy() throws IOException {
        // Frozen /1 and /2 files from the previous studio, independent of the current encoder.
        String v1 = """
                WeTypeGlass/1
                月白
                0,52,27,10,42,-14394766,0,0,200,320,29,25,10,24,-5843477,0,0,200,320,1,0,0,1,0,0,0,0,1,0,0,0,0,0,1,0
                """;
        String v2 = """
                WeTypeGlass/2
                双面渐变
                0,52,27,10,42,-14394766,8,72,200,320,29,25,10,24,-5843477,8,87,200,320,1,0,0,1,0,0,0,0,1,0,0,0,0,0,1,0
                1|142,4,0,200,36,227,77,326,100,320|78,3,0,200,71,46,100,320
                """;
        for (String fixture : List.of(v1,v2)) {
            ThemeFile.Theme item = read(fixture);
            assert !ThemeRamps.hasPhoto(item.settings());
            assert encode(item.name(),item.settings()).equals(fixture);
        }
        reject(v2.replace("WeTypeGlass/2","WeTypeGlass/3"));
        reject(v2.replace("1|142","2|142").replace("WeTypeGlass/2","WeTypeGlass/3"));
        reject(v1.stripTrailing()+"\n2|"+DAY+"|-\n");
    }

    public static void main(String[] args) throws IOException {
        legacy();
        GlassStyle day=GlassStyle.DEFAULT.withPhoto(LIGHT), night=GlassStyle.DEFAULT.withPhoto(DARK);
        GlassStyle nodes=GlassStyle.DEFAULT.withRamp(RAMP);
        assert day.ramp==null && nodes.withPhoto(LIGHT).ramp==null && day.withRamp(RAMP).photo==null;
        assert Arrays.equals(day.customStops(),new int[]{0xffffffff,0xffb0c5da,0xffcac7c5,0xffe2c8ad});
        int[] copy=day.customStops();
        copy[2]=0;
        assert day.customStops()[2]==0xffcac7c5;
        ThemeSettings base=ThemeSettings.DEFAULT;
        ThemeSettings both=new ThemeSettings(GlassStyle.AUTO,day,night,false);
        roundTrip(base,1,null);
        roundTrip(base.withStyle(true,nodes),2,"1|"+NODES+"|-");
        roundTrip(base.withStyle(true,day),3,"2|"+DAY+"|-");
        roundTrip(base.withStyle(false,night),3,"2|-|"+NIGHT);
        roundTrip(both.withStyle(true,nodes),3,"2|"+NODES+"|"+NIGHT);
        roundTrip(both.withStyle(false,nodes),3,"2|"+DAY+"|"+NODES);
        for (int mode : new int[]{GlassStyle.AUTO,GlassStyle.LIGHT,GlassStyle.DARK}) {
            ThemeSettings profile=both.withMode(mode).withPress(true);
            roundTrip(profile,3,"2|"+DAY+"|"+NIGHT);
            assert ThemeRamps.attach(ThemeSettings.decode(profile.encode()),ThemeRamps.encode(profile)).equals(profile);
        }
        String good=roundTrip(both,3,"2|"+DAY+"|"+NIGHT);
        for (String bad : List.of(good.replace("/3","/2"),good.replace("/3","/4"),
                good.replace("2|","1|"),good.replace("2|","9|"),good.replace("B0C5DA","0000FF"),
                good.replace("889CB0","00FF00"),good.replace("CAC7C5","cac7c5"),good.replace("CAC7C5","CAC7CG"),
                good.replace("A19E9C,",""),good.replace("CAC7C5","FFCAC7C5"),good.replace(DAY,"-").replace(NIGHT,"-"),
                good.replace(DAY,"p:"+"0".repeat(84)),good.replace(NIGHT,NIGHT+"|-"),good.stripTrailing())) reject(bad);
        try {
            new PhotoTone(0xff808080,0x00808080,0xff808080);
            throw new AssertionError("transparent pigment accepted");
        } catch (IllegalArgumentException expected) { /* only opaque glass inputs */ }
        // Equal projected hues and an identical base row must not hide a pigment change.
        PhotoTone other=new PhotoTone(LIGHT.startArgb(),0xffcec8c8,LIGHT.endArgb());
        GlassStyle alternate=day.withPhoto(other);
        ThemeSettings updated=both.withStyle(true,alternate);
        assert Arrays.equals(updated.encode(),both.encode()) && !updated.equals(both) && !day.sameAppearance(alternate);
        assert !day.borrowColors(nodes).equals(day) && day.borrowColors(nodes).photo==null;
        assert nodes.borrowColors(day).photo.equals(LIGHT) && day.borrowGlass(nodes).photo.equals(LIGHT);
        assert day.finish(GlassStyle.Finish.ORIGINAL).withGravity(false).place(.2f,.3f).center().photo.equals(LIGHT);
        String stored=RecentColors.remember(RecentColors.remember("1/m:"+NODES,day),alternate);
        assert stored.equals("p:B0C5DA,CEC8C8,E2C8AD/"+DAY+"/1/m:"+NODES);
        assert RecentColors.read("p:bad/"+DAY+"/p:123456,789abc,000001/1").equals(
                List.of(RecentColors.Pick.from(day),new RecentColors.Pick(1,0,0)));
        StudioState state=new StudioState(base,true);
        RecentColors.read(stored).get(1).select(state);
        assert LIGHT.equals(state.current().photo) && state.collection()==StudioState.CUSTOM;
        for (StudioState.Dial d:StudioState.Dial.values()) state.adjust(d,22);
        state.accent(0xff2984da);
        state.resetGlass();
        assert LIGHT.equals(state.current().photo);
        state.copyToOther();
        assert LIGHT.equals(state.theme.dark.photo);
        StudioHistory history=new StudioHistory(both);
        state.apply(both);
        state.gradient(4,day.hue1,day.hue2);
        history.record(state.theme);
        assert history.customStyle(true).photo.equals(LIGHT);
        state.update(alternate);
        history.record(state.theme);
        state.gradient(4,day.hue1,day.hue2);
        history.record(state.theme);
        assert history.customStyle(true).photo.equals(other);
        history.undo();
        state.apply(history.undo());
        assert history.customStyle(true).photo.equals(LIGHT) && state.current().photo==null;
        assert history.redo().equals(updated);
        history.reset();
        assert history.customStyle(true).photo==null && history.customStyle(false).photo==null;
        state.gradient(GlassStyle.CUSTOM,200,320);
        assert state.current().photo==null;
        state.select(false);
        state.gradient(GlassStyle.CUSTOM,30,240);
        roundTrip(state.theme,1,null);
    }
}
