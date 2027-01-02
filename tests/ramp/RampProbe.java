package io.github.wetypeglass;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Export the production AGSL and actual Java uniform bindings to the Skia fixture. */
public final class RampProbe {
    private final Path out;
    private final GlassMaterial sheet = new GlassMaterial();
    private final KeyBubbleMaterial bubble = new KeyBubbleMaterial(false,GlassStyle.DEFAULT);
    private final String sample;

    private RampProbe(Path out) throws Exception {
        this.out = out;
        var f = StudioPalette.class.getDeclaredField("SAMPLE");
        f.setAccessible(true);
        sample = (String) f.get(null);
    }

    private void dump(String kind,String name,RuntimeShader shader) throws Exception {
        Path source = out.resolve(kind+(shader.uniforms.containsKey("rampStops")?"-nodes":"-old")+".agsl");
        if (!Files.exists(source)) Files.writeString(source,shader.source);
        else if (!Files.readString(source).equals(shader.source)) throw new AssertionError("unstable program");
        StringBuilder values = new StringBuilder();
        shader.uniforms.forEach((key,v) -> values.append(key).append('=').append(Arrays.toString(v)).append('\n'));
        Files.writeString(out.resolve(kind+"-"+name+".txt"),values);
    }

    private void render(String name,GlassStyle style,boolean day) throws Exception {
        RenderEffect idle = sheet.resting(1272,1008,0,34.98f,true,day,style);
        check(idle==sheet.resting(1272,1008,0,34.98f,true,day,style),"uncached resting effect");
        dump("sheet",name,idle.shader);
        bubble.configure(day,style);
        bubble.layout(192,344,480,430,1272,1008);
        RuntimeShader popup = bubble.effect(0,0,0).shader;
        dump("bubble",name,popup);
        int projections = popup.projections;
        bubble.layout(244,302,112,28,1272,1008);
        check(popup.projections==projections,"rebound projection for a neighbouring key");
        if (style.ramp != null) {
            check(Arrays.equals(popup.uniforms.get("rampAxis"),idle.shader.uniforms.get("rampAxis")),
                    "popup has its own direction");
            bubble.layout(244,302,112,28,1080,848);
            check(popup.projections==projections+1,"resized keyboard did not reproject");
        }
    }

    private void sample(String name,ColorRamp ramp,int shape,boolean day) throws Exception {
        RuntimeShader shader = new RuntimeShader(RampField.source(sample));
        GlassStyle s = GlassStyle.DEFAULT.withRamp(ramp).withOptics(Optics.DEFAULT.withShape(shape));
        GradientPalette.bind(shader,s);
        GradientPalette.position(shader,0,0);
        shader.setFloatUniform("daylight",day?1f:0f);
        shader.setFloatUniform("extent",301,151);
        GradientPalette.project(shader,ramp,301,151);
        dump("sample",name,shader);
    }

    private static void check(boolean ok,String why) {
        if (!ok) throw new AssertionError(why);
    }

    private void run() throws Exception {
        for (int id=0;id<=GlassStyle.MAX_GRADIENT;id++) {
            GlassStyle style = new GlassStyle(0,44,23,8,50,0xff07c160,id,75);
            check(GradientPalette.NAMES[id].equals(GradientPalette.label(style)),"legacy palette name");
            render("legacy-"+id+"-0",style,false);
            render("legacy-"+id+"-1",style,true);
        }
        check(RuntimeShader.compiled==2,"legacy mode compiled extra programs");
        // Imported pigments share the old shader. Vary only the midpoint to exercise
        // a cache change with an identical 35-number appearance row.
        PhotoTone day = new PhotoTone(0xffb0c5da,0xffcac7c5,0xffe2c8ad);
        PhotoTone night = new PhotoTone(0xffb99f86,0xffa19e9c,0xff889cb0);
        for (int i=0;i<2;i++) {
            PhotoTone tone=i==1 ? day : night;
            GlassStyle photo=GlassStyle.DEFAULT.withPhoto(tone);
            check("原调".equals(GradientPalette.label(photo)),"photo summary");
            render("photo-"+i,photo,i==1);
            render("photo-middle-"+i,photo.withPhoto(new PhotoTone(tone.startArgb(),0xff60c8ed,tone.endArgb())),i==1);
            render("photo-return-"+i,photo,i==1);
            render("photo-zero-"+i,photo.editPair(photo.hue1,photo.hue2,0),i==1);
        }
        check(RuntimeShader.compiled==2,"photo colours compiled another shader");
        ColorRamp a = new ColorRamp(0,new int[]{0,17,66,100},new int[]{0,120,240,60});
        GlassStyle active = GlassStyle.DEFAULT.withRamp(a);
        check("4 色".equals(GradientPalette.label(active)),"gradient summary");
        check("3 色".equals(GradientPalette.label(active.withRamp(a.remove(1)))),"edited gradient summary");
        render("red",active,false);
        render("shift",active.withRamp(a.move(1,48)),false);
        render("rotated",active.withRamp(a.withAngle(90)),false);
        render("red-day",active,true);
        render("zero",new GlassStyle(0,44,23,8,50,0xff07c160,8,0).withRamp(a),false);
        render("oblique",active.withRamp(a.withAngle(37)),false);
        PressMotion press = new PressMotion();
        press.down(69,280);
        sheet.effect(press,.12f,-.08f);
        bubble.effect(.75f,.12f,-.08f);
        render("return-old",GlassStyle.DEFAULT,false);
        render("return-nodes",active,false);
        check(RuntimeShader.compiled==4,"recompiled on adjustment or mode change");
        // The isolated media backdrop has its own shader and receives the same colour field.
        PlateMaterial plate = new PlateMaterial();
        RenderEffect backdrop = plate.resting(1272,1008,0,34.98f,true,false,active);
        check(backdrop == plate.resting(1272,1008,0,34.98f,true,false,active), "plate missed cache");
        check(Arrays.equals(backdrop.shader.uniforms.get("rampAxis"),
                sheet.resting(1272,1008,0,34.98f,true,false,active).shader.uniforms.get("rampAxis")),
                "plate projection differs from keyboard");
        dump("plate","nodes",backdrop.shader);
        dump("plate","plain",plate.resting(1272,1008,0,34.98f,true,false,GlassStyle.DEFAULT).shader);
        dump("plate","return",plate.resting(1272,1008,0,34.98f,true,false,active).shader);
        check(RuntimeShader.compiled==6, "plate failed to reuse its two programs");
        RenderEffect adjusted = sheet.resting(1272,1008,0,34.98f,true,false,active,true,13f,2f,-1f);
        check(adjusted.shader.uniforms.get("rowExtra")[0]==13f && adjusted.shader.uniforms.get("panelHint")[0]==2f
                && adjusted.shader.uniforms.get("toolOffset")[0]==-1f, "combined row and layout inputs");
        check(adjusted!=sheet.resting(1272,1008,0,34.98f,true,false,active,true,14f,2f,-1f),
                "row height did not invalidate resting snapshot");
        for (int shape=0;shape<6;shape++) sample("shape-"+shape,a,shape,false);
        for (int angle : new int[]{0,37,90,180,270,359}) {
            sample("angle-"+angle,a.withAngle(angle),0,true);
        }
        sample("two",new ColorRamp(0,new int[]{0,100},new int[]{0,240}),0,true);
        for (int middle : new int[]{1,17,50,85,99})
            sample("three-"+middle,new ColorRamp(0,new int[]{0,middle,100},new int[]{0,120,240}),0,true);
        sample("narrow",new ColorRamp(0,new int[]{0,49,50,100},new int[]{0,120,240,60}),0,true);
        check(Arrays.equals(GradientPalette.nodeColors(a),new int[]{0xfffc9090,0xff90fc90,0xff9090fc,0xfffcfc90}),
                "opaque node colours");
        check(Arrays.equals(GradientPalette.nodePositions(a),new float[]{0,.17f,.66f,1}),"node positions");
        System.out.println("Passed: Java shader selection, cache reuse, sheet coordinates and palette binding");
    }

    public static void main(String[] args) throws Exception { new RampProbe(Path.of(args[0])).run(); }
}
