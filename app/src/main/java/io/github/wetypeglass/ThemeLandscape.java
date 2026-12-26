package io.github.wetypeglass;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** A six-scene field guide. Composition is in a 160 × 112 viewport. */
final class ThemeLandscape {
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;
    private final Canvas canvas;
    private final boolean light;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path path = new Path();

    static void paint(Canvas canvas, String id, GlassStyle style, boolean light, int w, int h) {
        if (id.isEmpty()) {
            // Preserve a custom favourite's own colours instead of assigning it a preset.
            MistArtwork swatch = MistArtwork.swatch(style.gradient,style,0);
            swatch.setBounds(0,0,w,h);
            swatch.draw(canvas);
            if (!light) canvas.drawColor(0x630d1b33);
            return;
        }
        float scale = Math.max(w/160f,h/112f);
        canvas.translate((w-160*scale)/2,(h-112*scale)/2);
        canvas.scale(scale,scale);
        ThemeLandscape art = new ThemeLandscape(canvas,light);
        switch (id) {
            case "moon" -> art.moon();
            case "obsidian" -> art.obsidian();
            case "polar" -> art.polar();
            case "sunset" -> art.sunset();
            case "ocean" -> art.ocean();
            case "amber" -> art.amber();
            default -> art.moon();
        }
    }

    private ThemeLandscape(Canvas canvas, boolean light) {
        this.canvas = canvas;
        this.light = light;
    }

    private int tone(int day, int night) { return light ? day : night; }
    private Shader vertical(float top, float bottom, int... colors) {
        return new LinearGradient(0,top,0,bottom,colors,null,CLAMP);
    }
    private Shader across(int... colors) {
        return new LinearGradient(0,35,160,70,colors,null,CLAMP);
    }
    private void field(Shader shade) {
        pen.setShader(shade);
        canvas.drawRect(0,0,160,112,pen);
        pen.setShader(null);
    }
    private void glow(float x, float y, float radius, int color) {
        field(new RadialGradient(x,y,radius,color,color&0xffffff,CLAMP));
    }
    private void dot(float x, float y, float radius, int color) {
        pen.setColor(color);
        canvas.drawCircle(x,y,radius,pen);
        pen.setColor(Color.WHITE);
    }
    private void stars(float... points) {
        for (int i=0;i<points.length;i+=3) dot(points[i],points[i+1],points[i+2],0xceffffff);
    }
    private void fill(Shader shade) {
        pen.setShader(shade);
        canvas.drawPath(path,pen);
        pen.setShader(null);
    }
    private void polygon(Shader shade, float... xy) {
        path.rewind();
        path.moveTo(xy[0],xy[1]);
        for (int i=2;i<xy.length;i+=2) path.lineTo(xy[i],xy[i+1]);
        path.close();
        fill(shade);
    }
    // A continuous silhouette, closed against the bottom edge.
    private void ridge(Shader shade, float y, float... curves) {
        path.rewind();
        path.moveTo(0,y);
        for (int i=0;i<curves.length;i+=6)
            path.cubicTo(curves[i],curves[i+1],curves[i+2],curves[i+3],curves[i+4],curves[i+5]);
        path.lineTo(160,112);
        path.lineTo(0,112);
        path.close();
        fill(shade);
    }
    private void ripples(float x, float y, int color) {
        pen.setColor(color);
        float[] widths = {14,8,12,6,3,5,2};
        for (int i=0;i<widths.length;i++) {
            float dx = (i%2==0 ? -1 : 1)*i*.62f;
            float top = y+i*2.55f+i*i*.22f;
            canvas.drawRoundRect(x+dx-widths[i],top,x+dx+widths[i],top+1.12f,.56f,.56f,pen);
        }
        pen.setColor(Color.WHITE);
    }

    private void moon() {
        field(vertical(0,100,tone(0xffa5bbd6,0xff253a5c),tone(0xffe5eff8,0xff6d8aaa),
                tone(0xfffdf7ee,0xffbacad6)));
        glow(59,36,49,tone(0xf6fffdf7,0x85e4faff));
        stars(24,27,.8f,37,13,.6f,104,29,.9f,123,18,.55f,83,21,.6f);
        dot(59,36,14,0xfffffdf6);
        ridge(vertical(45,74,tone(0xffb7c9de,0xff526c91),tone(0xfff4f5f6,0xff99b0c3)),
                63, 32,61,47,46,73,57, 98,68,117,27,160,42);
        ridge(vertical(45,79,tone(0xff7b9cb8,0xff344965),tone(0xffd7e2eb,0xff9cb2c9)),
                39, 34,42,30,65,81,67, 119,69,133,55,160,54);
        ridge(vertical(73,112,tone(0xffe8f0f6,0xff91b1cc),tone(0xff91adcc,0xff324b72)),
                73, 65,72,93,73,160,72);
        ripples(59,75,0xafffffff);
        ridge(across(tone(0xffb3c8df,0xff587399),tone(0xff627c9c,0xff1e334d)),
                112, 61,110,94,98,116,81, 129,71,145,70,160,65);
        ridge(across(tone(0xff5b7797,0xff16283e),tone(0xffc6d5df,0xff506684)),
                81, 29,83,29,102,70,106, 108,110,129,105,160,99);
    }

    private void obsidian() {
        field(vertical(0,92,tone(0xff8e9eae,0xff101520),tone(0xffdde2e5,0xff313943),
                tone(0xfffffaf2,0xff88929e)));
        glow(106,54,59,tone(0xd8fffcf3,0x5aacbfd9));
        stars(28,23,.75f,52,32,.55f,77,18,.82f,112,14,.5f,135,33,.75f,106,43,.6f);
        polygon(new LinearGradient(72,34,119,17,0x00ffffff,0xfaffffff,CLAMP),
                70,34,119,17,72,35.4f);
        polygon(vertical(48,92,tone(0xffa3b2bd,0xff536277),tone(0xfffdfbf8,0xff1e283d)),
                0,56,30,65,54,55,72,65,92,55,122,68,142,52,160,58,160,112,0,112);
        polygon(across(tone(0xff263442,0xff050914),tone(0xff80909d,0xff3e495b)),
                0,74,31,55,50,61,92,31,107,48,115,51,160,82,160,112,0,112);
        polygon(vertical(30,87,tone(0xfffbfdff,0xffd9ebfa),0x058c9ebd),
                92,31,85,49,91,48,64,73,48,77,50,61);
        polygon(vertical(32,82,tone(0xff607183,0xff313c4a),tone(0xff344253,0xff0c101e)),
                92,31,107,48,115,51,125,66,113,59,103,60);
        polygon(across(tone(0xff8397a9,0xff667489),tone(0xff242e3e,0xff090e19)),
                0,99,42,87,66,77,91,77,132,59,160,48,160,112,0,112);
        polygon(across(tone(0xff253243,0xff060916),tone(0xff52697f,0xff2a3142)),
                0,61,21,68,39,82,70,89,104,112,0,112);
        polygon(across(0x55b2c1d6,0xb4ffffff),66,77,91,77,132,59,90,78,64,79);
        ridge(across(tone(0xff708397,0xff252d40),tone(0xff141c27,0xff050911)),
                112, 75,105,101,98,160,73);
    }

    private void polar() {
        field(vertical(0,100,tone(0xff609bec,0xff0d2266),tone(0xff75d7f6,0xff175194),
                tone(0xffd9fffa,0xff62ddd9)));
        glow(110,66,58,tone(0xd3dfffff,0x8163ebf6));
        // Two folded curtains. The glow widens towards the zenith.
        path.rewind();
        path.moveTo(0,0);
        path.lineTo(139,0);
        path.cubicTo(52,17,123,41,65,34);
        path.cubicTo(33,30,23,47,0,61);
        path.close();
        fill(vertical(0,46,0x003fe0d2,0x4270faea,0xe395ffdb));
        path.rewind();
        path.moveTo(0,60);
        path.cubicTo(55,8,62,55,86,26);
        path.cubicTo(80,53,47,17,0,63);
        fill(across(0x789afff9,0xecbeffef,0x0088fef7));
        path.rewind();
        path.moveTo(67,68);
        path.cubicTo(130,52,90,31,160,15);
        path.lineTo(160,0);
        path.lineTo(79,0);
        path.close();
        fill(vertical(6,53,0x0021f7f2,0x2858eae7,0xbb9efbec));
        stars(27,17,.8f,41,21,.5f,77,12,1,109,26,.7f,95,44,.7f,24,55,.65f,134,47,1);
        polygon(vertical(47,90,tone(0xffecffff,0xff84d0eb),tone(0xff65b5e3,0xff2868ae)),
                0,70,19,61,34,74,62,48,78,63,87,58,122,78,160,54,160,112,0,112);
        polygon(across(tone(0xff3b8edb,0xff182e78),tone(0xff75e6ef,0xff3d96bb)),
                62,48,54,68,60,65,57,76,87,58,79,83,24,83);
        polygon(vertical(56,89,tone(0xff337dbb,0xff102964),tone(0xff70cde3,0xff3359a3)),
                0,56,27,69,36,76,56,84,92,84,128,63,141,71,160,57,160,112,0,112);
        ridge(vertical(83,112,tone(0xffe7ffff,0xff57d9eb),tone(0xff4da9f2,0xff183679)),
                84, 64,83,99,84,160,83);
        ripples(82,87,0x93c8fcff);
        polygon(across(tone(0xff77b9e3,0xff30478b),tone(0xff24559d,0xff091f50)),
                34,112,82,104,64,101,110,97,99,93,140,87,160,75,160,112);
        polygon(across(tone(0xff438dc6,0xff19336b),0xbc7fe6fe),
                0,86,38,94,26,97,70,103,0,112);
    }

    private void sunset() {
        field(vertical(0,82,tone(0xffad9cdf,0xff51366e),tone(0xffffa9a5,0xffc55d7a),
                tone(0xffffe3ac,0xffff9c60)));
        glow(99,55,55,tone(0xafffcb86,0xdcffb650));
        dot(99,55,16.5f,0xffffefbb);
        ridge(vertical(22,40,0x96ffddd6,0x00ffb19d),29, 29,26,42,17,62,23, 92,30,125,23,160,11);
        ridge(vertical(36,54,0x99ffdfbe,0x00ffceba),51, 50,52,71,24,119,38, 139,41,148,42,160,42);
        ridge(vertical(48,72,tone(0xffe79ea0,0xffbc5264),tone(0xffffc797,0xfff99368)),55,
                34,46,39,60,74,65, 128,72,141,44,160,44);
        ridge(vertical(47,77,tone(0xffb67ea4,0xff824264),tone(0xffffb1a0,0xffd16562)),47,
                28,44,41,76,91,72, 122,71,135,55,160,52);
        ridge(vertical(74,112,tone(0xffffd198,0xffffa566),tone(0xffb178ad,0xff793566)),
                74, 33,74,117,74,160,74);
        ripples(99,76,0xd3fff1b2);
        ridge(across(tone(0xff705592,0xff442755),tone(0xfff0949b,0xffad4857)),60,
                45,60,46,84,79,87, 96,90,117,105,160,114);
        ridge(across(tone(0xffe19aa6,0xffb85168),tone(0xff72558c,0xff37244b)),116,
                36,111,113,102,132,82, 144,74,151,73,160,72);
        ridge(across(tone(0xff704c84,0xff302043),0x96583665),87,
                35,85,65,114,117,111, 129,111,140,111,160,112);
    }

    private void ocean() {
        field(vertical(0,110,tone(0xff8bf6e5,0xff36d1c2),tone(0xff35bacc,0xff086276),
                tone(0xff184e94,0xff061637)));
        glow(57,14,65,tone(0xf2e5ffff,0xb5a2ffec));
        polygon(vertical(7,93,0xb4e3fffa,0x00a9eeff),44,11,62,9,19,99,0,102);
        polygon(vertical(6,106,0x8de0ffff,0x00a2effb),68,11,76,10,59,106,39,103);
        polygon(vertical(8,84,0x67ffffff,0x009cfee6),81,8,91,10,103,92,81,85);
        polygon(vertical(12,87,0x52cefff6,0x00d9fffb),106,10,112,8,154,92,117,89);
        path.rewind();
        path.moveTo(0,0);
        path.lineTo(160,0);
        path.lineTo(160,25);
        path.cubicTo(103,35,113,5,50,20);
        path.quadTo(22,29,0,23);
        path.close();
        fill(across(0xbb168fad,0xa6b2fff4,0xbe14a5a7));
        path.rewind();
        path.moveTo(0,25);
        path.cubicTo(43,28,54,7,98,16);
        path.cubicTo(128,22,135,31,160,24);
        path.cubicTo(131,35,118,24,93,17);
        path.cubicTo(51,10,40,33,0,25);
        fill(across(0x45dff7ff,0xe8f5ffef,0x24ccfaf6));
        stars(75,37,.65f,30,35,.6f,37,59,1,140,56,.7f,100,81,.9f,72,72,.5f,56,52,.8f);
        // Three distant fish following the same diagonal as the light.
        float[] fish = {85,51,104,60,119,46};
        for (int i=0;i<3;i++) {
            int save=canvas.save();
            canvas.translate(fish[i*2],fish[i*2+1]);
            canvas.rotate(-12);
            float s = i==0 ? 1 : .65f;
            canvas.scale(s,s);
            path.rewind();
            path.moveTo(-8,0);
            path.quadTo(-2,-5,6,0);
            path.quadTo(-2,4,-8,0);
            path.lineTo(-12,3);
            path.lineTo(-12,-3);
            path.close();
            fill(across(0xd4155873,0xb4093a64));
            canvas.restoreToCount(save);
        }
        ridge(across(tone(0xff227b9c,0xff074059),tone(0xff0d657d,0xff06273f)),
                68, 45,80,28,99,81,92, 113,88,125,61,160,66);
        ridge(across(tone(0xff155a81,0xff071932),tone(0xff2686aa,0xff08556a)),
                74, 39,82,38,114,100,101, 132,94,140,87,160,89);
        ridge(across(0x88154070,tone(0xff123c6c,0xff05122e)),
                116, 99,115,114,84,160,76);
    }

    private void amber() {
        field(vertical(0,90,tone(0xfff4ad62,0xff743729),tone(0xffffcd77,0xffd77b38),
                tone(0xfffff4d9,0xfffacc77)));
        glow(63,36,57,tone(0xbbffe7a3,0xfbfcb044));
        dot(63,36,11,0xfffff7ce);
        ridge(vertical(33,73,tone(0xffdeb171,0xffb56032),tone(0xffffecc3,0xfff6b258)),
                34, 31,35,52,71,95,50, 122,35,135,44,160,25);
        ridge(vertical(38,81,tone(0xffdc9656,0xff803120),tone(0xffffd491,0xffda8634)),
                68, 56,71,99,55,118,42, 141,26,148,43,160,29);
        ridge(vertical(41,90,tone(0xffcb7434,0xff763224),tone(0xffffc675,0xffce682c)),
                40, 32,49,47,67,80,71, 120,76,139,91,160,97);
        ridge(vertical(47,100,tone(0xffa9532d,0xff582623),tone(0xffeb9241,0xff974122)),
                102, 32,94,98,74,117,65, 142,52,153,57,160,49);
        ridge(across(tone(0xff9e502c,0xff371e1d),tone(0xffe8a965,0xffb65d2a)),
                64, 44,78,76,91,96,93, 116,97,127,102,160,115);
        int pine = tone(0xff824325,0xff281820);
        for (int i=0;i<27;i++) {
            float x=82+i*3.2f, y=109-(x-82)*.45f;
            float height=6+i*.42f+(i*17%13)*.8f;
            if (i==20) height+=10;
            path.rewind();
            path.moveTo(x,y-height);
            path.lineTo(x+height*.14f,y-height*.35f);
            path.lineTo(x+height*.07f,y-height*.4f);
            path.lineTo(x+height*.22f,y+2);
            path.lineTo(x-height*.22f,y+2);
            path.lineTo(x-height*.07f,y-height*.4f);
            path.lineTo(x-height*.14f,y-height*.35f);
            path.close();
            pen.setColor(pine);
            canvas.drawPath(path,pen);
        }
        pen.setColor(Color.WHITE);
        polygon(across(tone(0xff994f2f,0xff431e1b),pine,pine),0,119,81,105,160,69,160,112,0,112);
    }
}
