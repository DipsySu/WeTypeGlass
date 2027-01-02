package io.github.wetypeglass;

/** One bounded, off-thread pass per operation. Pixel arrays never leave ImageSampler. */
final class PhotoSampler {
    private PhotoSampler() {}

    record Pigments(Oklab bright, Oklab deep) {
        static Pigments ordered(Oklab a, Oklab b) {
            return a.light()>=b.light() ? new Pigments(a,b) : new Pigments(b,a);
        }

        PhotoTone forLight(boolean light) {
            Oklab first = (light ? deep : bright).glass(light);
            Oklab last = (light ? bright : deep).glass(light);
            // Average before gamut mapping, so clipping one endpoint cannot skew the midpoint.
            return new PhotoTone(first.argb(),first.middle(last).argb(),last.argb());
        }
    }

    // All moments use integer sums, so mirrored/reordered scans give the same answer.
    private static final class Pool {
        long l, a, b, weight;
        void add(Oklab c, int alpha) {
            l+=Math.round(c.light()*1e7)*alpha;
            a+=Math.round(c.a()*1e7)*alpha;
            b+=Math.round(c.b()*1e7)*alpha;
            weight+=alpha;
        }

        Oklab mean() {
            double d=weight*1e7;
            return new Oklab(l/d,a/d,b/d);
        }
    }

    private static boolean near(int h, int peak) {
        int d=Math.abs(h-peak);
        return d<=14 || d>=346;
    }

    /** Preserve the two original hue peaks. A monochrome photo can still have distinct shadows. */
    static Pigments sample(int[] pixels, int first, int second) {
        Pool one=new Pool(), two=new Pool();
        for (int pixel:pixels) {
            int h=ImagePalette.visibleHue(pixel);
            if (h<0) continue;
            if (near(h,first)) one.add(Oklab.from(pixel),pixel>>>24);
            else if (near(h,second)) two.add(Oklab.from(pixel),pixel>>>24);
        }
        if (one.weight==0) return null;
        Oklab base=one.mean();
        if (two.weight>0) return Pigments.ordered(base,two.mean());
        Pool low=new Pool(), high=new Pool();
        for (int pixel:pixels) {
            int h=ImagePalette.visibleHue(pixel);
            if (h<0 || !near(h,first)) continue;
            Oklab c=Oklab.from(pixel);
            (c.light()<base.light() ? low : high).add(c,pixel>>>24);
        }
        return Math.min(low.weight,high.weight)*8>=one.weight
                ? Pigments.ordered(high.mean(),low.mean()) : new Pigments(base,base);
    }

    private static Oklab soft(int pixel) {
        if ((pixel>>>24)<96) return null;
        Oklab c=Oklab.from(pixel);
        return c.light()>=.32 && c.light()<=.89 && c.chroma()<=.055 ? c : null;
    }

    /**
     * Look at the entire image before accepting a bright speck in an otherwise muted field.
     * The dominant axis of the a/b second moment separates opposed pastel pigments even when
     * their average is gray. A single tint must point in a consistent direction. Neutral noise
     * has no such direction. Require support relative to the frame, including transparent areas.
     */
    static Pigments muted(int[] pixels) {
        long frame=pixels.length*255L;
        Pool field=new Pool();
        long aa=0, ab=0, bb=0, lengths=0;
        for (int i=0;i<pixels.length;i++) {
            // Stop once even an opaque remainder cannot reach 70% of the frame.
            if ((field.weight+(pixels.length-i)*255L)*10<7*frame) return null;
            int pixel=pixels[i];
            Oklab c=soft(pixel);
            if (c==null) continue;
            int w=pixel>>>24;
            field.add(c,w);
            aa+=w*Math.round(c.a()*c.a()*1e9);
            ab+=w*Math.round(c.a()*c.b()*1e9);
            bb+=w*Math.round(c.b()*c.b()*1e9);
            lengths+=w*Math.round(c.chroma()*1e7);
        }
        if (field.weight*10<7*frame || field.weight<16*255 || lengths==0) return null;
        double angle=.5*Math.atan2(2.*ab,(double)aa-bb);
        double da=Math.cos(angle), db=Math.sin(angle);
        Oklab mean=field.mean();
        Pool one=new Pool(), two=new Pool(), low=new Pool(), high=new Pool();
        for (int pixel:pixels) {
            Oklab c=soft(pixel);
            if (c==null) continue;
            (c.a()*da+c.b()*db>0 ? one : two).add(c,pixel>>>24);
            (c.light()<mean.light() ? low : high).add(c,pixel>>>24);
        }
        if (Math.min(one.weight,two.weight)*5>=frame) {
            Oklab a=one.mean(), b=two.mean();
            if (Math.min(a.chroma(),b.chroma())>=.012 && a.a()*b.a()+a.b()*b.b()<0)
                return Pigments.ordered(a,b);
        }
        if (mean.chroma()<.012 || mean.chroma()*field.weight<.65*lengths/1e7) return null;
        // Retain real shadows in a monochrome field. Do not split sensor noise or
        // an uncoloured margin into a second pigment.
        if (Math.min(low.weight,high.weight)*8>=field.weight) {
            Oklab a=low.mean(), b=high.mean();
            if (b.light()-a.light()>=.04 && Math.min(a.chroma(),b.chroma())>=.012)
                return Pigments.ordered(a,b);
        }
        return new Pigments(mean,mean);
    }
}
