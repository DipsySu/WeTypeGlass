package io.github.wetypeglass;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.drawable.AnimatedImageDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;

/** Self-instrumented emulator test. All documents are generated in the test package's cache. */
public final class ImageSamplerCheck extends Instrumentation {
    private static void check(boolean value, String detail) {
        if (!value) throw new AssertionError(detail);
    }

    @Override public void onCreate(Bundle args) { start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            runChecks(File.createTempFile("document-", ".bin",getTargetContext().getCacheDir()));
            result.putString("checks","image-sampler-passed");
            finish(Activity.RESULT_OK,result);
        } catch (Throwable failure) {
            result.putString("failure",android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED,result);
        }
    }

    private static void reject(AssetFileDescriptor file, boolean cancelled) throws IOException {
        CancellationSignal signal = new CancellationSignal();
        if (cancelled) signal.cancel();
        FileDescriptor handle = file.getFileDescriptor();
        try {
            ImageSampler.checked(file,signal);
            throw new AssertionError("unexpected descriptor transfer");
        } catch (OperationCanceledException expected) {
            check(cancelled,"unexpected cancellation");
        } catch (IOException expected) {
            check(!cancelled,"cancellation swallowed");
        }
        check(!handle.valid(),"rejected descriptor still open");
    }

    private static AssetFileDescriptor open(File path, long offset, long length) throws IOException {
        return new AssetFileDescriptor(ParcelFileDescriptor.open(path,ParcelFileDescriptor.MODE_READ_ONLY),
                offset,length);
    }

    private static void descriptors(File path) throws IOException {
        reject(open(path,0,AssetFileDescriptor.UNKNOWN_LENGTH),false);
        for (long declared : new long[]{AssetFileDescriptor.UNKNOWN_LENGTH,256}) {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            try (ParcelFileDescriptor writer = pipe[1]) {
                reject(new AssetFileDescriptor(pipe[0],0,declared),false);
            }
        }
        long limit = 48L * 1024 * 1024;
        try (RandomAccessFile backing = new RandomAccessFile(path,"rw")) {
            backing.setLength(limit+1);
            reject(open(path,0,16),false);
            backing.setLength(limit);
            reject(open(path,limit-4,5),false);
            reject(open(path,0,0),false);
            reject(open(path,0,limit),true);
            try (AssetFileDescriptor ok = open(path,8,limit-8)) {
                check(ImageSampler.checked(ok,new CancellationSignal())==ok
                        && ok.getFileDescriptor().valid(),"valid slice not transferred");
            }
            backing.setLength(0);
        }
    }

    private static void write(File path, Bitmap bitmap) throws IOException {
        try (FileOutputStream out = new FileOutputStream(path)) {
            check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out),"PNG fixture");
        }
    }

    private static void limits(ContentResolver files, Uri document, File path) throws IOException {
        // A short, very wide image exercises the header limit without allocating a large bitmap.
        for (int width : new int[]{32768,32769}) {
            Bitmap strip = Bitmap.createBitmap(width,2,Bitmap.Config.ARGB_8888);
            try {
                strip.eraseColor(Color.GRAY);
                write(path,strip);
            } finally { strip.recycle(); }
            try {
                ImagePalette colors = ImageSampler.read(files,document,new CancellationSignal());
                check(width==32768 && colors==null,"long edge boundary");
            } catch (ImageSampler.UnsupportedHeader header) {
                check(width==32769 && !header.animated,"incorrect oversized header reason");
            }
        }
        try (RandomAccessFile backing = new RandomAccessFile(path,"rw")) {
            backing.setLength(48L * 1024 * 1024 + 1);
        }
        try {
            ImageSampler.read(files,document,new CancellationSignal());
            throw new AssertionError("oversized file accepted");
        } catch (ImageSampler.DocumentTooLarge expected) { /* size checked before decoding */ }
    }

    private static void animated(File path) throws IOException {
        // Two 1x1 frames with a red/green palette and a nonzero delay.
        String hex = "47494638396101000100800000ff000000ff00"
                + "21f904000a0000002c0000000001000100000202440100"
                + "21f904000a0000002c00000000010001000002024c01003b";
        byte[] bytes = new byte[hex.length()/2];
        for (int i = 0; i < bytes.length; i++)
            bytes[i] = (byte)Integer.parseInt(hex.substring(2*i,2*i+2),16);
        Files.write(path.toPath(),bytes);
        check(ImageDecoder.decodeDrawable(ImageDecoder.createSource(path)) instanceof AnimatedImageDrawable,
                "test input must really be animated");
    }

    private void runChecks(File path) throws IOException {
        ContentResolver files = getTargetContext().getContentResolver();
        Uri document = Uri.fromFile(path);
        try {
            descriptors(path);
            limits(files,document,path);
            Bitmap pixels = Bitmap.createBitmap(1024,512,Bitmap.Config.ARGB_8888);
            try {
                pixels.eraseColor(Color.RED);
                Paint ink = new Paint();
                ink.setColor(Color.BLUE);
                new Canvas(pixels).drawRect(512,0,1024,512,ink);
                write(path,pixels);
                ImagePalette pair = ImageSampler.read(files,document,new CancellationSignal());
                check(pair!=null && pair.lightEnd==0 && pair.darkEnd==240,"scaled PNG palette");
                pixels.eraseColor(0xffb8c0c8);
                ink.setColor(Color.RED);
                new Canvas(pixels).drawRect(960,0,1024,512,ink);
                write(path,pixels);
                ImagePalette guarded = ImageSampler.read(files,document,new CancellationSignal());
                check(guarded!=null && guarded.lightTone.startArgb()==0xffc6cfd7
                        && guarded.darkTone.endArgb()==0xff9ea6ae, "muted PNG dominated by a small red mark");
                pixels.eraseColor(0xff8ca0b4);
                ink.setColor(0xffd2b89e);
                new Canvas(pixels).drawRect(512,0,1024,512,ink);
                write(path,pixels);
                ImagePalette dust = ImageSampler.read(files,document,new CancellationSignal());
                check(dust!=null && dust.lightTone.middleArgb()==0xffcac7c5
                        && dust.darkTone.middleArgb()==0xffa19e9c, "photo midpoint changed after scaling");
                for (int color : new int[]{Color.GRAY,Color.TRANSPARENT}) {
                    pixels.eraseColor(color);
                    write(path,pixels);
                    check(ImageSampler.read(files,document,new CancellationSignal())==null,"unusable image");
                }
            } finally { pixels.recycle(); }
            animated(path);
            try {
                ImageSampler.read(files,document,new CancellationSignal());
                throw new AssertionError("animated image accepted");
            } catch (IllegalArgumentException expected) {
                check(expected instanceof ImageSampler.UnsupportedHeader header && header.animated,
                        "missed animated image reason");
            }
            Files.write(path.toPath(),new byte[]{1,2,3,4});
            try {
                ImageSampler.read(files,document,new CancellationSignal());
                throw new AssertionError("invalid image accepted");
            } catch (IOException expected) { /* decoder refused */ }
        } finally { Files.deleteIfExists(path.toPath()); }
    }
}
