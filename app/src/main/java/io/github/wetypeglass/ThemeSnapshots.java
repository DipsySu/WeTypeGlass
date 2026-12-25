package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RenderNode;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;
import android.view.View;

import java.io.IOException;

/** Records only synthetic keyboard artwork. Never captures a window or an editor. */
final class ThemeSnapshots {
    private ThemeSnapshots() {}

    // Record the existing preview on the UI thread. Render the immutable nodes
    // and encode the full-size card on the exchange worker.
    static RenderNode record(Context context, ThemeSettings pair, boolean light) {
        KeyboardPreview sample = new KeyboardPreview(context);
        sample.setExpanded(true);
        sample.update(pair.forLight(light).atHour(DayCycle.localHour()).withGravity(false),light);
        sample.measure(View.MeasureSpec.makeMeasureSpec(936,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        int w = sample.getMeasuredWidth(), h = sample.getMeasuredHeight();
        sample.layout(0,0,w,h);
        RenderNode node = new RenderNode("ThemeCard");
        node.setPosition(0,0,w,h);
        try {
            sample.draw(node.beginRecording());
        } finally {
            node.endRecording();
        }
        return node;
    }

    static Bitmap render(RenderNode node) throws IOException {
        try (ImageReader frames = ImageReader.newInstance(node.getWidth(),node.getHeight(),
                PixelFormat.RGBA_8888,2,HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)) {
            HardwareRenderer renderer = new HardwareRenderer();
            try {
                renderer.setSurface(frames.getSurface());
                renderer.setContentRoot(node);
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw();
                try (Image image = frames.acquireLatestImage()) {
                    if (image == null) throw new IOException("Missing theme frame");
                    try (HardwareBuffer buffer = image.getHardwareBuffer()) {
                        if (buffer == null) throw new IOException("Missing theme buffer");
                        Bitmap gpu = Bitmap.wrapHardwareBuffer(buffer,ColorSpace.get(ColorSpace.Named.SRGB));
                        if (gpu == null) throw new IOException("Cannot read theme frame");
                        try {
                            Bitmap result = gpu.copy(Bitmap.Config.ARGB_8888,false);
                            if (result == null) throw new IOException("Cannot copy theme frame");
                            return result;
                        } finally { gpu.recycle(); }
                    }
                }
            } finally {
                renderer.destroy();
            }
        } finally {
            node.discardDisplayList();
        }
    }
}
