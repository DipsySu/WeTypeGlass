package io.github.wetypeglass;

/** Geometry and sRGB interpolation for the optional multi-stop colour field. */
final class RampField {
    private RampField() {}

    static int[] colors(ColorRamp ramp) {
        int[] rgb = new int[ramp.size()];
        for (int i=0;i<rgb.length;i++) rgb[i] = GlassStyle.hsv(ramp.hue(i),.43f,.99f);
        return rgb;
    }

    static float[] positions(ColorRamp ramp) {
        float[] x = new float[ramp.size()];
        for (int i=0;i<x.length;i++) x[i] = ramp.position(i)/100f;
        return x;
    }

    // Keep each authored stop. Insert points on the same straight RGB segments
    // rather than sampling on a uniform grid, which would erase narrow bands.
    static float[] coordinates(ColorRamp ramp) {
        if (ramp.size()==4) return positions(ramp);
        if (ramp.size()==2) return new float[]{0,1f/3f,2f/3f,1};
        float t = ramp.position(1)/100f;
        return t < .5f ? new float[]{0,t,(1+t)*.5f,1} : new float[]{0,t*.5f,t,1};
    }

    static int mix(int a,int b,float t) {
        int value = 0xff000000;
        for (int shift=0;shift<=16;shift+=8) {
            int first = (a >>> shift)&255, last = (b >>> shift)&255;
            value |= Math.round(first+(last-first)*t) << shift;
        }
        return value;
    }

    static int sample(int[] rgb,float[] x,float t) {
        int right = 1;
        while (right < x.length-1 && t > x[right]) right++;
        int left = right-1;
        float u = Math.max(0,Math.min(1,(t-x[left])/(x[right]-x[left])));
        return mix(rgb[left],rgb[right],u);
    }

    static int[] stops(ColorRamp ramp) {
        int[] rgb = colors(ramp);
        if (rgb.length==4) return rgb;
        float[] x = positions(ramp), q = coordinates(ramp);
        return new int[]{rgb[0],sample(rgb,x,q[1]),sample(rgb,x,q[2]),rgb[rgb.length-1]};
    }

    // Project the complete rectangle, including its corners, onto a physical
    // direction. The caller passes the keyboard dimensions even for a popup.
    static float[] axis(int angle,float width,float height) {
        double radians = Math.toRadians(angle);
        double x = angle==90 || angle==270 ? 0 : Math.cos(radians)*Math.max(width,1f);
        double y = angle==0 || angle==180 ? 0 : Math.sin(radians)*Math.max(height,1f);
        double span = Math.abs(x)+Math.abs(y);
        return new float[]{(float)(x/span),(float)(y/span)};
    }

    // Construct the second program only on first use. The original AGSL is
    // byte-for-byte unchanged. Both variants share the optics and final grading.
    static String source(String original) {
        int start = original.indexOf("// @begin palette");
        int grade = original.indexOf("// @grade palette",start);
        if (start<0 || grade<0) throw new IllegalArgumentException("missing gradient field");
        return original.substring(0,start) + FIELD + original.substring(grade);
    }

    private static final String FIELD = """
            uniform float4 rampStops;
            uniform float2 rampAxis;

            float3 backdropTint(float2 uv) {
                uv -= tilt * (4.0 * uv * (1.0 - uv));
                float t = 0.5 + dot(uv-0.5,rampAxis);
                // Shape bends the sampling coordinate, never the stop order.
                // The default is exactly linear and needs no shape arithmetic.
                if (pattern > 0.5) {
                    float2 d = uv-float2(0.52,0.47);
                    float offset;
                    if (pattern < 1.5) {
                        d.y += 0.14*d.x;
                        offset = 0.21*(smoothstep(0.0,0.43,dot(d,d))-0.62);
                    } else if (pattern < 2.5) {
                        float fold = uv.x + 0.52*d.y*d.y - 0.34*uv.y;
                        offset = 0.19*(1.0-smoothstep(0.02,0.30,abs(fold-0.29)))
                               - 0.12*(1.0-smoothstep(0.0,0.105,abs(fold-0.51)));
                    } else if (pattern < 3.5) {
                        offset = 0.15*(2.0*smoothstep(-0.11,0.11,uv.y-0.44+0.06*d.x)-1.0);
                    } else if (pattern < 4.5) {
                        float2 a = uv-float2(0.17,0.23);
                        float2 b = uv-float2(0.76,0.72);
                        offset = 0.19*(smoothstep(0.0,0.24,dot(b,b))-smoothstep(0.0,0.31,dot(a,a)));
                    } else {
                        float beam = 0.72*uv.x+0.53*uv.y;
                        offset = 0.23*(1.0-smoothstep(0.0,0.15,abs(beam-0.52)))-0.055;
                    }
                    t += 4.0*t*(1.0-t)*offset;
                }
                // Strictly ordered positions let Skia use constant swizzles.
                float3 u = clamp((float3(t)-rampStops.xyz)/(rampStops.yzw-rampStops.xyz),0.0,1.0);
                float3 c = mix(mix(mix(tint0,tint1,u.x),tint2,u.y),tint3,u.z);
                float saturation = 0.77;
            """;
}
