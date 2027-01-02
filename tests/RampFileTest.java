package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** The extra row belongs only to /2 and must describe the same two endpoint hues. */
public final class RampFileTest {
    private static final String NAME = "潮汐";
    private static final String LIGHT = "15,3,0,359,40,82,100,5";
    private static final String DARK = "327,4,0,191,12,23,99,217,100,329";

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static ThemeFile.Theme read(String text) throws IOException {
        return ThemeFile.decode(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static void rejects(String text) {
        try { read(text); }
        catch (IOException expected) { return; }
        throw new AssertionError("accepted malformed theme: " + text);
    }

    private static String roundTrip(ThemeSettings settings, String extra) throws IOException {
        byte[] bytes = ThemeFile.encodeRows(NAME,settings);
        String text = new String(bytes,StandardCharsets.UTF_8);
        String[] rows = text.split("\n",-1);
        check(rows.length == (extra == null ? 4 : 5) && rows[rows.length-1].isEmpty(), "row count");
        check(rows[0].equals(extra == null ? "WeTypeGlass/1" : "WeTypeGlass/2"), "wrong version");
        check(rows[1].equals(NAME) && rows[2].split(",").length == 35, "base row");
        if (extra != null) check(rows[3].equals(extra), "noncanonical extra row");
        ThemeFile.Theme restored = read(text);
        check(restored.settings().equals(settings) && restored.name().equals(NAME), "lost appearance");
        check(Arrays.equals(bytes,ThemeFile.encodeRows(restored.name(),restored.settings())), "unstable bytes");
        check(read(text.replace("\n","\r\n")).equals(restored), "CRLF");
        return text;
    }

    public static void main(String[] args) throws IOException {
        ColorRamp light = new ColorRamp(15,new int[]{0,40,100},new int[]{359,82,5});
        ColorRamp dark = new ColorRamp(327,new int[]{0,12,99,100},new int[]{191,23,217,329});
        ThemeSettings pair = new ThemeSettings(GlassStyle.AUTO,GlassStyle.DEFAULT.withRamp(light),
                GlassStyle.DEFAULT.withRamp(dark).withGravity(true),false);
        ThemeSettings base = ThemeSettings.decode(pair.encode());
        String one = roundTrip(base,null);
        String two = roundTrip(pair,"1|"+LIGHT+"|"+DARK);
        check(one.split("\n")[2].equals(two.split("\n")[2]), "legacy endpoints changed");
        roundTrip(pair.withStyle(false,base.dark),"1|"+LIGHT+"|-");
        roundTrip(pair.withStyle(true,base.light).withMode(GlassStyle.DARK),"1|-|"+DARK);
        roundTrip(ThemeSettings.DEFAULT.withStyle(false,GlassStyle.DEFAULT.withRamp(
                new ColorRamp(90,new int[]{0,100},new int[]{120,190}))),"1|-|90,2,0,120,100,190");
        ThemeSettings moved = pair.withStyle(true,pair.light.withRamp(light.move(1,41)));
        check(Arrays.equals(moved.encode(),pair.encode()) && !moved.equals(pair), "lost middle change");
        check(!two.equals(roundTrip(moved,"1|"+LIGHT.replace(",40,",",41,")+"|"+DARK)), "same file");
        String prefix = two.substring(0,two.indexOf("1|"+LIGHT));
        for (String bad : new String[]{"","1|-|-","2|"+LIGHT+"|-","1|"+LIGHT,"1|"+LIGHT+"|-|",
                "1|"+LIGHT+"|junk","1|"+DARK+"|"+LIGHT,"1|"+LIGHT+"|"+DARK.replace("329","330"),
                "1|"+LIGHT.replace("359","358")+"|-","1|"+LIGHT.replace("15,","015,")+"|-",
                "1|"+LIGHT.replace(",40,",",0,")+"|-","1|"+LIGHT.replace(",40,",",100,")+"|-",
                "1|"+LIGHT.replace(",82,",",360,")+"|-","1|"+LIGHT.replace("15,","360,")+"|-",
                "1|"+LIGHT.replace(",3,",",4,")+"|-","1|"+LIGHT.replace(",82,",",+82,")+"|-",
                "1|"+LIGHT+"|"+"1".repeat(90)}) rejects(prefix+bad+"\n");
        rejects(two.replace("WeTypeGlass/2","WeTypeGlass/1"));
        rejects(two.replace("WeTypeGlass/2","WeTypeGlass/3"));
        rejects(one.replace("WeTypeGlass/1","WeTypeGlass/2"));
        rejects(two.substring(0,two.length()-1));
        rejects(two+"extra\n");
        rejects(two.replace("\n0,44,","\n0,81,"));
        rejects(two.replace("\n0,44,","\n-0,44,"));
        String preset = roundTrip(ThemeSettings.DEFAULT,null).replace("WeTypeGlass/1","WeTypeGlass/2");
        rejects(preset+"1|15,2,0,200,100,320|-\n");
        System.out.println("Passed: theme /1 and /2 versioning, gradient round trips and invalid extensions");
    }
}
