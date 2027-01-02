package io.github.wetypeglass;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S11EmojiKeyboard;

class ImeRootView extends ViewGroup {}

/** A transparent but attached page must not leave both it and the keyboard invisible. */
public final class SurfaceAlphaTest {
    public static void main(String[] args) {
        ImeSurface surface = new ImeSurface();
        ImeRootView root = new ImeRootView();
        LinearLayout background = new LinearLayout();
        background.children(new View());
        ViewGroup stage = new ViewGroup(), slot = new ViewGroup();
        View keys = new View();
        keys.setAlpha(.8f);
        S11EmojiKeyboard emoji = new S11EmojiKeyboard();
        Drawable paint = new Drawable();
        emoji.setBackground(paint);
        root.children(background, stage);
        stage.children(keys, slot);
        slot.children(emoji);

        for (View fading : new View[]{emoji, slot, stage}) {
            fading.setAlpha(0);
            assert emoji.isShown();
            assert surface.inspect(root, true).mode() == ImeSurface.Mode.KEYS;
            assert !surface.alphaChanged() && keys.getAlpha() == .8f;
            fading.setAlpha(.1f);
            assert surface.alphaChanged();
            ImeSurface.Inspection rich = surface.inspect(root, true);
            assert rich.mode() == ImeSurface.Mode.RICH_ISOLATED && rich.richOverlay() == emoji;
            surface.isolateRichOverlay(emoji, background);
            assert keys.getAlpha() == 0 && emoji.getBackground() == null && !surface.alphaChanged();
            fading.setAlpha(1);
            assert !surface.alphaChanged();
            fading.setAlpha(0);
            assert surface.alphaChanged() && surface.inspect(root, true).mode() == ImeSurface.Mode.KEYS;
            surface.restore();
            assert keys.getAlpha() == .8f && emoji.getBackground() == paint;
            fading.setAlpha(1);
        }
        root.children(stage);
        assert surface.inspect(root, true).mode() == ImeSurface.Mode.RICH_SKIP;
        emoji.visibility = View.GONE;
        assert surface.alphaChanged() && surface.inspect(root, true).mode() == ImeSurface.Mode.KEYS;
        surface.clearWatch();
        assert !surface.alphaChanged();
    }
}
