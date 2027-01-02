package io.github.wetypeglass;

import java.util.Arrays;
import java.util.Random;

public final class ImagePaletteTest {
    private static final int SKY = 0xff75cbff, SUNSET = 0xffed7246, GREY = 0xff848484;
    private static final int RED = 0xffff0000, CYAN = 0xff00ffff;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static int[] split(int size, int count, int first, int second) {
        int[] pixels = new int[size];
        Arrays.fill(pixels, 0, count, first);
        Arrays.fill(pixels, count, size, second);
        return pixels;
    }

    private static int distance(int a, int b) {
        return Math.abs(Math.floorMod(a - b + 180, 360) - 180);
    }

    private static int middle(int start, int end) {
        return Math.floorMod(start + (Math.floorMod(end - start + 180, 360) - 180) / 2, 360);
    }

    private static int[] colors(ImagePalette p) {
        if (p == null) return null;
        int[] result = {p.lightStart,p.lightEnd,p.darkStart,p.darkEnd};
        for (int hue : result) check(hue >= 0 && hue < 360, "hue outside slider range");
        check(distance(p.lightStart,p.lightEnd) >= 30 && distance(p.darkStart,p.darkEnd) >= 30,
                "collapsed gradient");
        check(p.lightStart != p.darkStart || p.lightEnd != p.darkEnd, "identical profiles");
        return result;
    }

    private static void reject(int[] pixels, String description) {
        check(ImagePalette.extract(pixels) == null, description);
    }

    private static void same(ImagePalette expected, int[] pixels, String description) {
        check(Arrays.equals(colors(expected),colors(ImagePalette.extract(pixels))), description);
    }

    public static void main(String[] args) {
        reject(null, "null");
        reject(new int[0], "empty");
        reject(split(15,15,SKY,SKY), "too small");
        reject(split(25601,25601,SKY,SKY), "above thumbnail limit");
        reject(split(25600,12800,0x00ff0000,0x000000ff), "transparent");
        reject(split(256,128,0x20ff0000,0x400000ff), "barely visible pixels");
        reject(split(256,128,0xff000000,0xffffffff), "black and white");
        reject(split(256,128,GREY,0xffe1e2f7), "near neutral");
        reject(split(256,128,0xff06061e,0xff161208), "near black noise");
        reject(split(1000,20,RED,GREY), "sparse over grey");
        reject(split(25600,32,RED,0), "sparse over transparent");

        ImagePalette sky = ImagePalette.extract(split(25600,25600,SKY,SKY));
        check(sky != null && sky.lightEnd == 203 && sky.darkEnd == 203, "single blue hue");
        check(distance(sky.lightStart,sky.darkStart) >= 60, "missing companions");
        same(sky, split(1000,80,SKY,0x00ff00ff), "transparent border");
        same(sky, split(1000,100,SKY,0xffe1e2f7), "weak colour noise");
        same(sky, split(1000,940,SKY,RED), "small saturated logo");
        same(sky, split(1000,820,SKY,0x60ff0000), "small translucent logo");
        ImagePalette close = ImagePalette.extract(split(1000,600,SKY,0xff50aaf0));
        check(close != null && distance(close.lightEnd,203) <= 3 && close.lightEnd == close.darkEnd
                && distance(close.lightStart,close.darkStart) >= 60, "nearby hues");
        ImagePalette red = ImagePalette.extract(split(256,128,0xffff0004,0xffff0400));
        check(red != null && red.lightEnd == 0 && red.darkEnd == 0, "red crossed 0 degrees");
        same(red, split(256,180,RED,0xffff5500), "neighbouring shades need a companion");

        int[] photo = split(1000,650,SKY,SUNSET);
        int[] original = photo.clone();
        ImagePalette sunset = ImagePalette.extract(photo);
        check(Arrays.equals(original,photo), "modified source thumbnail");
        check(sunset != null && sunset.lightEnd == 203 && sunset.darkEnd == 16, "sky and sunset");
        check(distance(sunset.lightStart,16) <= 15 && distance(sunset.darkStart,203) <= 15,
                "second pigment lost");
        System.out.println("Sky + sunset [light start/end, dark start/end] " + Arrays.toString(colors(sunset)));
        same(sunset, split(1000,350,SUNSET,SKY), "pixel order");
        same(sunset, split(2000,1300,SKY,SUNSET), "repeated pixels");
        same(sunset, split(1000,650,SUNSET,SKY), "luminance independent of prevalence");
        Arrays.fill(photo,0,30,0xffff00ff);
        same(sunset,photo,"third tiny saturated spot");
        ImagePalette opposite = ImagePalette.extract(split(25600,12800,RED,CYAN));
        check(opposite != null && opposite.lightEnd == 180 && opposite.darkEnd == 0, "opposites");
        check(distance(middle(opposite.lightStart,opposite.lightEnd),
                middle(opposite.darkStart,opposite.darkEnd)) <= 16, "midpoint flipped by 180 degrees");

        Random random = new Random(17);
        for (int i = 0; i < 200; i++) {
            int[] mixed = new int[256];
            for (int n = 0; n < mixed.length; n++) mixed[n] = random.nextInt();
            ImagePalette result = ImagePalette.extract(mixed);
            check(result != null, "valid image rejected");
            for (int j = 0; j < mixed.length / 2; j++) {
                int other = mixed.length - 1 - j;
                int value = mixed[j];
                mixed[j] = mixed[other];
                mixed[other] = value;
            }
            same(result,mixed,"random reversal");
        }
        System.out.println("Passed: image palette, coverage, wrap, paired profiles and 200 reversals");
    }
}
