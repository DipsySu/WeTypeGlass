package io.github.wetypeglass;

import android.view.View;
import android.widget.FrameLayout;
import com.tencent.wetype.plugin.hld.floatview.A;
import com.tencent.wetype.plugin.hld.floatview.D;
import com.tencent.wetype.plugin.hld.floatview.g;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;

public final class CatPopupTest {
    public static void main(String[] args) {
        FrameLayout root = new FrameLayout(), frame = new FrameLayout() {
            @Override public View getRootView() { return root; }
        };
        FrameLayout pages = new FrameLayout(), layer = new FrameLayout();
        frame.pages = pages;
        frame.children(pages);
        pages.children(layer);
        ToolPanel panel = new ToolPanel(() -> {});
        panel.start(frame);
        A single = new A();
        for (View keys : new View[]{new S2ChineseQwertyKeyboard(), new S1ChineseT9Keyboard()}) {
            layer.children(keys);
            root.children(frame, single);
            assert panel.catKeyboard() == keys;
            for (View popup : new View[]{new D(), new g()}) {
                root.children(frame, single, popup);
                assert panel.catKeyboard() == null;
                popup.setAlpha(0f);
                assert panel.catKeyboard() == keys;
                popup.setAlpha(.25f);
                assert panel.catKeyboard() == null;
                popup.visibility = View.GONE;
                assert panel.catKeyboard() == keys;
                popup.visibility = View.VISIBLE;
                popup.w = 0;
                assert panel.catKeyboard() == keys;
                popup.w = 450;
                assert panel.catKeyboard() == null;
                root.children(frame);
                assert panel.catKeyboard() == keys;
            }
            pages.setAlpha(0f);
            assert panel.catKeyboard() == null;
            pages.setAlpha(1f);
            assert panel.catKeyboard() == keys;
        }
        panel.stop();
        assert panel.catKeyboard() == null;
    }
}
