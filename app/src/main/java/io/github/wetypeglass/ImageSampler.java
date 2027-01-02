package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.CancellationSignal;

import java.io.IOException;

/** Decode one selected document off the UI thread. Only bounded colour values leave this class. */
final class ImageSampler {
    private static final int EDGE = 160;
    private static final long MAX_BYTES = 48L * 1024 * 1024;
    private ImageSampler() {}

    static final class DocumentTooLarge extends IOException {
        private static final long serialVersionUID = 1L;
    }

    static final class UnsupportedHeader extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        final boolean animated;
        UnsupportedHeader(boolean animated) { this.animated = animated; }
    }

    // ImageDecoder owns the descriptor after transfer. A pipe can keep the
    // native decoder and a worker blocked even after cancellation.
    static AssetFileDescriptor checked(AssetFileDescriptor file, CancellationSignal signal) throws IOException {
        if (file == null) throw new IOException();
        boolean transfer = false;
        try {
            signal.throwIfCanceled();
            long size = file.getParcelFileDescriptor().getStatSize();
            long start = file.getStartOffset(), length = file.getLength();
            // getStatSize() returns -1 for a pipe, including pipes wrapped
            // with a plausible declared length. Check the backing file too.
            if (size > MAX_BYTES) throw new DocumentTooLarge();
            if (size <= 0 || start < 0 || length <= 0 || length > size - start)
                throw new IOException();
            transfer = true;
            return file;
        } finally {
            if (!transfer) file.close();
        }
    }

    static ImagePalette read(ContentResolver files, Uri source, CancellationSignal signal) throws IOException {
        signal.throwIfCanceled();
        ImageDecoder.Source image = ImageDecoder.createSource(() ->
                checked(files.openAssetFileDescriptor(source,"r",signal),signal));
        Bitmap sample = ImageDecoder.decodeBitmap(image,(decoder,info,ignored) -> {
            signal.throwIfCanceled();
            int width = info.getSize().getWidth(), height = info.getSize().getHeight();
            int longest = Math.max(width,height);
            if (info.isAnimated()) throw new UnsupportedHeader(true);
            if (width <= 0 || height <= 0 || longest > 32768 || (long)width * height > 64_000_000L)
                throw new UnsupportedHeader(false);
            float scale = Math.min(1f,EDGE/(float)longest);
            decoder.setTargetSize(Math.max(1,Math.round(width*scale)),Math.max(1,Math.round(height*scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
        });
        try {
            signal.throwIfCanceled();
            int w = sample.getWidth(), h = sample.getHeight();
            if (w > EDGE || h > EDGE) throw new IOException();
            int[] pixels = new int[w*h];
            sample.getPixels(pixels,0,w,0,0,w,h);
            ImagePalette result = ImagePalette.extract(pixels);
            signal.throwIfCanceled();
            return result;
        } finally {
            sample.recycle();
        }
    }
}
