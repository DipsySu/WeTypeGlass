package io.github.wetypeglass;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.recyclerview.widget.RecyclerView;
import com.tencent.wetype.plugin.hld.candidate.ImeCandidateView;
import com.tencent.wetype.plugin.hld.keyboard.S10SettingsKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S11EmojiKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;

/** Hosts can rebuild candidate rows and rich subpages without replacing the input frame. */
public final class PanelReplacementTest {
    private static void richChildren() {
        ImeSurface surface = new ImeSurface();
        View keys = new View(), first = new View(), second = new View();
        ViewGroup stage = new ViewGroup();
        LinearLayout plate = new LinearLayout();
        S11EmojiKeyboard emoji = new S11EmojiKeyboard();
        emoji.h = 710;
        stage.children(keys, emoji);
        Drawable a = new Drawable(), b = new Drawable(), changed = new Drawable();
        first.setBackground(a);
        second.setBackground(b);
        emoji.children(first);
        surface.isolateRichOverlay(emoji, plate);
        assert first.getBackground() == null && keys.getAlpha() == 0f;
        emoji.children(second);
        surface.refreshRichContent(emoji);
        assert first.getBackground() == a && second.getBackground() == null;
        second.w = 100;
        surface.refreshRichContent(emoji);
        assert second.getBackground() == b;
        second.w = emoji.getWidth();
        surface.refreshRichContent(emoji);
        assert second.getBackground() == null;
        second.setBackground(changed);
        surface.restore();
        assert second.getBackground() == changed && keys.getAlpha() == 1f;
    }

    private static RecyclerView strip() {
        ImeCandidateView bar = new ImeCandidateView();
        bar.w = 1080;
        RecyclerView strip = new RecyclerView();
        strip.w = 740;
        strip.h = 160;
        View[] items = new View[6];
        for (int i = 0; i < items.length; i++) {
            items[i] = new View();
            items[i].w = 130;
        }
        strip.children(items);
        bar.children(strip);
        return strip;
    }

    private static void replaceHeader(boolean late) {
        View frame = new View(), mask = new View();
        FrameLayout pages = new FrameLayout(), grid = new FrameLayout(), keys = new FrameLayout();
        pages.w = 1080;
        pages.h = 628;
        grid.children(new S10SettingsKeyboard());
        keys.children(new S2ChineseQwertyKeyboard());
        pages.children(grid, mask, keys);
        frame.pages = pages;
        RecyclerView first = strip();
        if (!late) frame.strip = first;
        ToolPanel tools = new ToolPanel(() -> {}, s -> {});
        tools.start(frame);
        first.attached = false;
        ((ViewGroup)first.getParent()).children();
        frame.strip = null;
        frame.tree.layout.onGlobalLayout();
        frame.strip = strip();
        frame.tree.layout.onGlobalLayout();
        grid.setAlpha(0f);
        grid.setTranslationY(-62f);
        assert frame.tree.draw.onPreDraw();
        assert grid.getAlpha() == 0f && keys.getAlpha() == 1f : "old keys header is still visible";
        frame.strip.visibility = View.GONE;
        assert frame.tree.draw.onPreDraw();
        assert grid.getAlpha() == 1f && keys.getAlpha() == 0f : "host switched its header";
        tools.stop();
        assert frame.tree.layout == null && frame.tree.draw == null;
    }

    public static void main(String[] args) {
        richChildren();
        replaceHeader(false);
        replaceHeader(true);
    }
}
