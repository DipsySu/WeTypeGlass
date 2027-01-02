package io.github.wetypeglass;

/** Extracts two CUSTOM gradients from a small, unpremultiplied ARGB thumbnail. */
final class ImagePalette {
    final int lightStart, lightEnd, darkStart, darkEnd;

    final PhotoTone lightTone, darkTone;

    private ImagePalette(int bright, int deep, PhotoSampler.Pigments source) {
        // Keep the classic editable two-hue alternative, including its single-hue companions.
        int inset=(wrap(deep-bright+180)-180)/12;
        lightStart=wrap(bright==deep ? bright-36 : deep-inset);
        lightEnd=bright;
        darkStart=wrap(bright==deep ? bright+36 : bright+inset);
        darkEnd=deep;
        lightTone=source.forLight(true);
        darkTone=source.forLight(false);
    }

    static int visibleHue(int pixel) {
        if ((pixel>>>24)<96) return -1;
        int r=pixel>>16&255, g=pixel>>8&255, b=pixel&255;
        int high=Math.max(r,Math.max(g,b)), range=high-Math.min(r,Math.min(g,b));
        if (high<32 || range<16 || range*8<high) return -1;
        return PhotoTone.hue(pixel);
    }

    /** The caller samples to at most 160 x 160. No pixels are retained. */
    static ImagePalette extract(int[] pixels) {
        if (pixels == null || pixels.length < 16 || pixels.length > 160 * 160) return null;
        // JPEG noise can split a muted background into multiple HSV peaks. Check
        // the whole field before a small vivid logo is promoted to either endpoint.
        PhotoSampler.Pigments muted=PhotoSampler.muted(pixels);
        if (muted!=null) return new ImagePalette(PhotoTone.hue(muted.bright().argb()),
                PhotoTone.hue(muted.deep().argb()),muted);
        int[] area = new int[360];
        int[] luminance = new int[360];
        int visible = 0, colored = 0;
        for (int pixel : pixels) {
            int alpha = pixel >>> 24;
            if (alpha < 96) continue;
            visible += alpha;
            int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
            int hue = visibleHue(pixel);
            if (hue < 0) continue;
            // Count coverage, not saturation. A bright logo should not outweigh the sky.
            colored += alpha;
            area[hue] += alpha;
            luminance[hue] += alpha * ((54 * r + 183 * g + 19 * b) >> 8);
        }
        // Require 16 opaque pixels, 5% of visible content and 1% of the frame.
        boolean usable = colored >= 16*255 && colored*20 >= visible && colored*100 >= pixels.length*255;
        if (!usable) return null;
        Tone first=peak(area,luminance);
        for (int d=-35;d<=35;d++) {
            int i=wrap(first.hue+d);
            area[i]=luminance[i]=0;
        }
        Tone second=peak(area,luminance);
        if (second==null || second.area*8<first.area || second.area*20<colored) second=first;
        Tone bright=first.luma>=second.luma ? first : second;
        Tone deep=bright==first ? second : first;
        PhotoSampler.Pigments pigments=PhotoSampler.sample(pixels,bright.hue,deep.hue);
        return pigments==null ? null : new ImagePalette(bright.hue,deep.hue,pigments);
    }

    private record Tone(int hue, int area, int luma) {}

    private static int wrap(int degrees) { return Math.floorMod(degrees, 360); }

    /** Circular triangular smoothing keeps a cluster across 359°/0° together. */
    private static Tone peak(int[] area, int[] luminance) {
        int center = 0, best = 0;
        for (int hue = 0; hue < 360; hue++) {
            int score = 0;
            for (int d = -14; d <= 14; d++)
                score += area[wrap(hue + d)] * (15 - Math.abs(d));
            if (score > best) {
                best = score;
                center = hue;
            }
        }
        if (best == 0) return null;
        int weight = 0, offset = 0, light = 0;
        for (int d = -14; d <= 14; d++) {
            int i = wrap(center + d);
            weight += area[i];
            offset += d * area[i];
            light += luminance[i];
        }
        return new Tone(wrap(center + Math.round(offset / (float) weight)), weight, light / weight);
    }
}
