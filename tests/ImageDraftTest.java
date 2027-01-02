package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class ImageDraftTest {
    public static void main(String[] args) throws Exception {
        int[] pixels = new int[512];
        Arrays.fill(pixels,0,300,0xff8875da);
        Arrays.fill(pixels,300,pixels.length,0xffd2744b);
        ImagePalette colors = ImagePalette.extract(pixels);
        assert colors != null;

        for (int mode : new int[]{GlassStyle.AUTO, GlassStyle.LIGHT, GlassStyle.DARK}) {
            GlassStyle day = new GlassStyle(mode,64,9,7,45,0xff28ab7c,7,40,70,169,true)
                    .withOptics(Optics.DEFAULT.withShape(2).withFinish(2));
            GlassStyle night = new GlassStyle(mode,36,28,11,87,0xff955cae,6,0,7,291,false)
                    .withOptics(Optics.DEFAULT.withShape(3).withFinish(4));
            ThemeSettings original = new ThemeSettings(mode,day,night,false);
            StudioHistory history = new StudioHistory(original);
            ImageDraft draft = new ImageDraft(original,colors,false);
            assert !draft.light() && draft.current().hue1 == colors.darkStart;
            assert draft.current().strength == GlassStyle.DEFAULT_GRADIENT_STRENGTH;
            draft.adjust(25,312,84);
            GlassStyle darkEdit = draft.current();
            draft.select(true);
            assert draft.light() && draft.current().hue2 == colors.lightEnd;
            assert draft.current().strength == 40;
            draft.adjust(99,249,0);
            assert draft.result().dark.equals(darkEdit);
            draft.adjust(128,280,59);
            assert history.current().equals(original) && !history.canUndo();
            ThemeSettings result = draft.result();
            assert mode == result.mode && !result.press;
            assert result.light.equals(new GlassStyle(mode,64,9,7,45,0xff28ab7c,8,59,128,280,true,day.optics));
            assert result.dark.equals(new GlassStyle(mode,36,28,11,87,0xff955cae,8,84,25,312,false,night.optics));
            history.record(result);
            assert history.undo().equals(original) && !history.canUndo();
            assert history.redo().equals(result) && !history.canRedo();
            String light = RecentColors.remember("1/2/3/4",result.light);
            String dark = RecentColors.remember("",result.dark);
            assert light.equals("8,128,280/1/2/3") && dark.equals("8,25,312");
            assert light.equals(RecentColors.remember(light,result.light));
            assert dark.equals(RecentColors.remember(dark,result.dark));
            byte[] data = ThemeFile.encodeV1("松影",result);
            assert new String(data,StandardCharsets.UTF_8).startsWith("WeTypeGlass/1\n");
            assert result.encode().length == 35;
            ThemeFile.Theme decoded = ThemeFile.decode(new ByteArrayInputStream(data));
            assert result.equals(decoded.settings()) && decoded.name().equals("松影");
            byte[] current = ThemeFile.encode("松影", result);
            assert ThemeFile.decode(new ByteArrayInputStream(current)).equals(decoded);
        }
    }
}
