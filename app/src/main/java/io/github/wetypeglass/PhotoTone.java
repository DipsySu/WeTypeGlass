package io.github.wetypeglass;

/** Precomputed opaque sRGB pigments. The IME never needs a photo or a colour conversion. */
record PhotoTone(int startArgb, int middleArgb, int endArgb) {
    PhotoTone {
        if ((startArgb & middleArgb & endArgb)>>>24 != 255)
            throw new IllegalArgumentException("transparent pigment");
    }

    int startHue() { return hue(startArgb); }
    int endHue() { return hue(endArgb); }
    int[] stops() { return new int[]{0xffffffff,startArgb,middleArgb,endArgb}; }

    // The studio's sliders and the legacy appearance row use HSV degrees, not OKLCH angles.
    static int hue(int rgb) {
        int r=rgb>>16&255, g=rgb>>8&255, b=rgb&255;
        int high=Math.max(r,Math.max(g,b)), range=high-Math.min(r,Math.min(g,b));
        if (range==0) return 0;
        float sector = high==r ? (g-b)/(float)range
                : high==g ? 2+(b-r)/(float)range : 4+(r-g)/(float)range;
        return Math.floorMod(Math.round(60*sector),360);
    }

    private static int recolor(int rgb,int hue) {
        if (hue==hue(rgb)) return rgb;
        int r=rgb>>16&255, g=rgb>>8&255, b=rgb&255;
        int high=Math.max(r,Math.max(g,b)), range=high-Math.min(r,Math.min(g,b));
        return high==0 ? rgb : GlassStyle.hsv(hue,range/(float)high,high/255f);
    }

    // Show the colour the slider will actually produce, including subdued tones.
    int[] hueTrack(boolean first) {
        int rgb=first ? startArgb : endArgb;
        int[] colors=new int[13];
        for (int i=0;i<colors.length;i++) colors[i]=recolor(rgb,i*30%360);
        return colors;
    }

    PhotoTone withHues(int first, int last) {
        int a=recolor(startArgb,first), b=recolor(endArgb,last);
        // A strength-only edit must preserve even a midpoint computed outside sRGB.
        if (a==startArgb && b==endArgb) return this;
        int middle = a==b ? a : Oklab.from(a).middle(Oklab.from(b)).argb();
        return new PhotoTone(a,middle,b);
    }
}
