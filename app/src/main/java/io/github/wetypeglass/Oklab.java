package io.github.wetypeglass;

/** Perceptual colour coordinates for photos only. All storage and shader inputs remain sRGB.
 *  Direct sRGB matrices by Björn Ottosson, https://bottosson.github.io/posts/oklab/ */
record Oklab(double light, double a, double b) {
    private static final double[] LINEAR = linearChannels();

    private static double[] linearChannels() {
        double[] channels = new double[256];
        for (int i=0;i<channels.length;i++) {
            double s = i/255.;
            channels[i] = s<=.04045 ? s/12.92 : Math.pow((s+.055)/1.055,2.4);
        }
        return channels;
    }

    static Oklab from(int rgb) {
        double r=LINEAR[(rgb>>16)&255], g=LINEAR[(rgb>>8)&255], b=LINEAR[rgb&255];
        double x=Math.cbrt(.4122214708*r+.5363325363*g+.0514459929*b);
        double y=Math.cbrt(.2119034982*r+.6806995451*g+.1073969566*b);
        double z=Math.cbrt(.0883024619*r+.2817188376*g+.6299787005*b);
        return new Oklab(.2104542553*x+.7936177850*y-.0040720468*z,
                1.9779984951*x-2.4285922050*y+.4505937099*z,
                .0259040371*x+.7827717662*y-.8086757660*z);
    }

    double chroma() { return Math.hypot(a,b); }

    Oklab middle(Oklab other) {
        return new Oklab((light+other.light)/2,(a+other.a)/2,(b+other.b)/2);
    }

    /** Keep the ordering of light and shadow. GradientPalette grades the sheet again. */
    Oklab glass(boolean day) {
        double l = day ? clamp(.80+.32*(light-.65),.65,.90) : clamp(.63+.36*(light-.55),.48,.80);
        double scale = Math.min(1,.165/Math.max(1e-10,chroma()));
        return new Oklab(l,a*scale,b*scale);
    }

    private static double clamp(double x,double low,double high) { return Math.max(low,Math.min(high,x)); }
    private static double cube(double x) { return x*x*x; }
    private static int channel(double x) {
        double encoded = x<=.0031308 ? 12.92*x : 1.055*Math.pow(x,1./2.4)-.055;
        return (int)Math.round(255*clamp(encoded,0,1));
    }

    int argb() {
        // Project out-of-gamut colours toward the neutral axis, preserving hue.
        double scale=1;
        for (int pass=0;;pass++,scale*=.95) {
            double u=a*scale, v=b*scale;
            double x=cube(light+.3963377774*u+.2158037573*v);
            double y=cube(light-.1055613458*u-.0638541728*v);
            double z=cube(light-.0894841775*u-1.291485548*v);
            double r=4.0767416621*x-3.3077115913*y+.2309699292*z;
            double g=-1.2684380046*x+2.6097574011*y-.3413193965*z;
            double blue=-.0041960863*x-.7034186147*y+1.7076147010*z;
            if (pass==80 || (Math.min(r,Math.min(g,blue))>=-1e-6 && Math.max(r,Math.max(g,blue))<=1.000001))
                return 0xff000000 | channel(r)<<16 | channel(g)<<8 | channel(blue);
        }
    }
}
