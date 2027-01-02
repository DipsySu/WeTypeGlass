package io.github.wetypeglass;

import android.view.View;
import android.widget.FrameLayout;

import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S9DoublePinQwertyKeyboard;

public final class CatPanelTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        View frame = new View(), mask = new View();
        FrameLayout pages = new FrameLayout(), page = new FrameLayout();
        frame.pages = pages;
        pages.children(page);
        S2ChineseQwertyKeyboard keys = new S2ChineseQwertyKeyboard();
        page.children(keys);
        ToolPanel panel = new ToolPanel(() -> {});
        panel.start(frame);
        check(panel.fullLetterPage(), "letter page missed");
        check(keys.lookups == 0, "should not look up any key");
        keys.w = 893;
        check(!panel.fullLetterPage(), "one-handed keyboard");
        keys.w = 1272;
        pages.children(page,mask);
        check(!panel.fullLetterPage(), "visible mask");
        mask.visibility = View.GONE;
        check(panel.fullLetterPage(), "hidden mask");
        page.setTranslationY(-1f);
        check(!panel.fullLetterPage(), "moving page");
        page.setTranslationY(0);
        page.setAlpha(.5f);
        check(!panel.fullLetterPage(), "crossfade");
        page.setAlpha(1f);
        page.children(new S1ChineseT9Keyboard());
        check(!panel.fullLetterPage(), "T9");
        page.children(new S9DoublePinQwertyKeyboard());
        check(panel.fullLetterPage(), "double pinyin");
        panel.stop();
        check(!panel.fullLetterPage(), "overlay survived stop");
        KeyBubbles.supported = false;
        panel.start(frame);
        check(!panel.fullLetterPage(), "unknown host enabled");
        panel.stop();
    }
}
