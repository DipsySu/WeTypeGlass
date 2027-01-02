package io.github.wetypeglass;

import java.util.Arrays;
import java.util.Random;

/** Original-tone fixtures from the palette study, plus noise and editor regressions. */
public final class PhotoPaletteTest {
    private static int[] split(int count,int first,int second) {
        int[] pixels=new int[1000];
        Arrays.fill(pixels,0,count,first);
        Arrays.fill(pixels,count,pixels.length,second);
        return pixels;
    }

    private static void same(ImagePalette a,ImagePalette b) {
        assert a!=null && b!=null && a.lightTone.equals(b.lightTone) && a.darkTone.equals(b.darkTone);
    }

    private static int noisy(int color,int range,Random random) {
        int pixel=0xff000000;
        for (int shift=0;shift<=16;shift+=8) {
            int channel=((color>>shift)&255)+random.nextInt(2*range+1)-range;
            pixel |= Math.min(255,Math.max(0,channel))<<shift;
        }
        return pixel;
    }

    private static void field(int pixel,Oklab expected) {
        Oklab got=Oklab.from(pixel);
        double dot=expected.a()*got.a()+expected.b()*got.b();
        assert Math.abs(got.chroma()-expected.chroma())<=.006;
        assert dot>=Math.cos(Math.toRadians(10))*expected.chroma()*got.chroma();
    }

    private static void protection() {
        int fog=0xffb8c0c8, peach=0xffd0c8c0, red=0xffff0000;
        ImagePalette pair=ImagePalette.extract(split(600,fog,peach));
        assert pair.lightTone.equals(new PhotoTone(0xffc6cfd7,0xffcfcfcf,0xffd7cfc7));
        assert pair.darkTone.equals(new PhotoTone(0xffafa79f,0xffa7a7a7,0xff9ea6ae));
        same(pair,ImagePalette.extract(split(400,peach,fog)));
        ImagePalette plain=ImagePalette.extract(split(1000,fog,fog));
        same(plain,ImagePalette.extract(split(940,fog,red)));
        same(plain,ImagePalette.extract(split(700,fog,red)));
        same(plain,ImagePalette.extract(split(820,fog,0x60ff0000)));
        assert PhotoSampler.muted(split(699,fog,red))==null;
        assert PhotoSampler.muted(split(700,0xfeb8c0c8,red))==null;
        assert PhotoSampler.muted(split(800,0x80b8c0c8,red))==null;
        assert ImagePalette.extract(split(500,0xff888888,0xffd8d8d8))==null;
        assert ImagePalette.extract(split(500,fog,0x00000000))==null;
        assert ImagePalette.extract(split(500,0x00b8c0c8,0x5fd0c8c0))==null;
        ImagePalette shades=ImagePalette.extract(split(500,0xff808890,0xffbac2ca));
        assert shades!=null && shades.lightTone.startArgb()!=shades.lightTone.endArgb();
        assert Oklab.from(shades.lightTone.startArgb()).light()<Oklab.from(shades.lightTone.endArgb()).light();
        assert Oklab.from(shades.darkTone.startArgb()).light()>Oklab.from(shades.darkTone.endArgb()).light();
        Random random=new Random(712019);
        int[] px=new int[6400];
        for (double c:new double[]{0,.006,.018,.03,.04}) {
            for (int noise:new int[]{0,4,8}) for (int h=0;h<360;h+=30)
                for (double l:new double[]{.45,.65,.80}) for (int pct:new int[]{3,6,12}) {
                    double angle=Math.toRadians(h), mark=Math.toRadians(h+136);
                    int background=new Oklab(l,c*Math.cos(angle),c*Math.sin(angle)).argb();
                    int logo=new Oklab(.62,.16*Math.cos(mark),.16*Math.sin(mark)).argb();
                    for (int i=0;i<px.length;i++) px[i]=noisy(i<64*pct ? logo : background,noise,random);
                    if (c<.012) {
                        assert PhotoSampler.muted(px)==null : "false background hue";
                        continue;
                    }
                    ImagePalette result=ImagePalette.extract(px);
                    assert result!=null;
                    Oklab expected=Oklab.from(background);
                    for (PhotoTone profile:new PhotoTone[]{result.lightTone,result.darkTone}) {
                        field(profile.startArgb(),expected);
                        field(profile.endArgb(),expected);
                    }
                    for (int i=0;i<px.length/2;i++) {
                        int j=px.length-1-i,swap=px[j];
                        px[j]=px[i];
                        px[i]=swap;
                    }
                    same(result,ImagePalette.extract(px));
                }
        }
    }

    private static void draft(ImagePalette colors) {
        GlassStyle style=GlassStyle.DEFAULT.withGravity(true).withOptics(Optics.DEFAULT.withShape(2));
        GlassStyle multi=style.withRamp(new ColorRamp(35,new int[]{0,45,100},new int[]{55,15,260}));
        for (int mode:new int[]{GlassStyle.AUTO,GlassStyle.LIGHT,GlassStyle.DARK}) {
            ThemeSettings old=new ThemeSettings(mode,style.editPair(90,60,43),multi.editPair(5,8,0).withRamp(multi.ramp),false);
            ImageDraft draft=ImageDraft.fromPhoto(old,colors,false);
            assert draft.preserving() && draft.current().photo.equals(colors.darkTone);
            assert draft.current().strength==GlassStyle.DEFAULT_GRADIENT_STRENGTH && draft.current().ramp==null;
            assert draft.result().light.strength==43 && draft.result().light.photo.equals(colors.lightTone);
            draft.adjust(draft.current().hue1,draft.current().hue2,52);
            assert draft.current().photo.equals(colors.darkTone) && draft.current().strength==52;
            GlassStyle editedDark=draft.current();
            draft.select(true);
            int[] track=colors.lightTone.hueTrack(true);
            draft.adjust(120,draft.current().hue2,32);
            GlassStyle day=draft.current();
            assert day.photo.startArgb()==track[4] && day.photo.endArgb()==colors.lightTone.endArgb();
            assert day.strength==32 && day.gravity && day.optics.equals(style.optics);
            assert draft.result().dark.equals(editedDark) && draft.result().mode==mode && !draft.result().press;
            draft.preserve(false);
            assert draft.result().dark.photo==null && draft.result().light.photo==null && draft.current().strength==43;
            assert draft.current().hue1==colors.lightStart && draft.current().hue2==colors.lightEnd;
            draft.adjust(190,13,0);
            ThemeSettings classic=draft.result();
            assert classic.light.strength==0 && ThemeRamps.encode(classic)==null;
            draft.preserve(true);
            assert draft.current().equals(day) && draft.result().dark.equals(editedDark);
            draft.preserve(false);
            assert draft.result().equals(classic) && old.dark.ramp.equals(multi.ramp);
        }
    }

    public static void main(String[] args) {
        ImagePalette dust=ImagePalette.extract(split(600,0xff8ca0b4,0xffd2b89e));
        ImagePalette vivid=ImagePalette.extract(split(600,0xff1478dc,0xfff5820f));
        assert dust.lightStart==225 && dust.lightEnd==30;
        assert dust.lightStart==vivid.lightStart && dust.lightEnd==vivid.lightEnd;
        assert dust.lightTone.equals(new PhotoTone(0xffb0c5da,0xffcac7c5,0xffe2c8ad));
        assert dust.darkTone.equals(new PhotoTone(0xffb99f86,0xffa19e9c,0xff889cb0));
        assert vivid.lightTone.equals(new PhotoTone(0xff81bafe,0xffc9b7c4,0xffffb17a));
        assert vivid.darkTone.equals(new PhotoTone(0xffe77b14,0xff9f8e9a,0xff388ded));
        assert vivid.lightTone.withHues(vivid.lightTone.startHue(),vivid.lightTone.endHue())==vivid.lightTone;
        ImagePalette blues=ImagePalette.extract(split(500,0xff173757,0xff96bde4));
        assert blues.lightTone.startArgb()!=blues.lightTone.endArgb();
        assert blues.darkTone.startArgb()!=blues.darkTone.endArgb();
        draft(vivid);
        protection();
        System.out.println("Passed: original tones, separate drafts, 972 muted fields and 648 neutral controls");
    }
}
