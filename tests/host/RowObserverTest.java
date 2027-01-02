package io.github.wetypeglass;

import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.j;
import de.robv.android.xposed.XposedBridge;

public final class RowObserverTest {
    public static void main(String[] args) {
        ViewGroup frame = new ViewGroup();
        FrameLayout pages = new FrameLayout();
        ToolPanel tool = new ToolPanel(() -> {});
        int[] location = new int[2];
        frame.w = pages.w = 1080;
        pages.h = 725;
        frame.y = 80;
        pages.y = 240;
        frame.pages = pages;
        float step = tool.rowExtra(frame,953,0,80,location);
        assert step > 28 && step < 29;
        pages.x = 30;
        assert tool.rowExtra(frame,953,0,80,location) == 0;
        pages.x = 0;
        pages.w = 980;
        assert tool.rowExtra(frame,953,0,80,location) == 0;
        pages.w = 1080;
        pages.visibility = View.GONE;
        assert tool.rowExtra(frame,953,0,80,location) == 0;
        pages.visibility = View.VISIBLE;
        KeyBubbles.supported = false;
        assert tool.rowExtra(frame,953,0,80,location) == 0;
        KeyBubbles.supported = true;
        // 1080 x 801: compact face and compact clear hint, including
        // cancellation when the host deselects the same hint object.
        verifyCompactHint(frame,pages);
        for (boolean hook : new boolean[]{false,true}) {
            XposedBridge.available = hook;
            for (boolean resized : new boolean[]{false,true}) {
                BackspacePulse pulse = new BackspacePulse(frame,() -> {});
                BackspaceFeedback observer = new BackspaceFeedback(frame,pulse);
                FrameLayout page = new FrameLayout();
                S2ChineseQwertyKeyboard keys = new S2ChineseQwertyKeyboard();
                pages.children(page);
                page.children(keys);
                keys.w = frame.w;
                keys.y = pages.y;
                keys.active = new j();
                keys.active.r.x = 1003;
                keys.active.r.y = 453;
                keys.active.r.w = 130;
                keys.active.r.h = 150;
                observer.start(0,resized ? step : 0f);
                SystemClock.now = 1000;
                keys.active.t1("press");
                for (int i=0;i<4;i++) {
                    SystemClock.now += 16;
                    assert frame.tree.draw.onPreDraw();
                    animate(frame);
                }
                assert pulse.motion.visible() == resized;
                if (resized) {
                    com.tencent.wetype.plugin.hld.floatview.g hint =
                            new com.tencent.wetype.plugin.hld.floatview.g();
                    android.widget.LinearLayout row = new android.widget.LinearLayout();
                    View clear = new View() {
                        @Override public boolean isSelected() { return true; }
                    };
                    frame.children(hint);
                    hint.children(row);
                    row.children(clear);
                    hint.w = row.w = 306;
                    hint.h = 327;
                    hint.x = 750;
                    hint.y = frame.y+688-327;
                    row.h = 161;
                    clear.w = 265;
                    clear.h = 104;  // valid at the stock height only
                    for (int h : new int[]{104,121}) {
                        clear.h = h;
                        for (int i=0;i<8;i++) {
                            SystemClock.now += 16;
                            assert frame.tree.draw.onPreDraw();
                            animate(frame);
                        }
                        assert pulse.motion.turn == (h == 121 ? 1f : 0f);
                    }
                    frame.children();
                }
                observer.stop();
                assert frame.pending == null;
            }
        }
    }

    private static void animate(View frame) {
        Runnable tick = frame.pending;
        frame.pending = null;
        if (tick != null) tick.run();
    }

    private static void verifyCompactHint(ViewGroup frame, FrameLayout pages) {
        BackspacePulse pulse = new BackspacePulse(frame,() -> {});
        BackspaceFeedback observer = new BackspaceFeedback(frame,pulse);
        FrameLayout page = new FrameLayout();
        S2ChineseQwertyKeyboard keys = new S2ChineseQwertyKeyboard();
        pages.children(page);
        page.children(keys);
        keys.w = frame.w;
        keys.y = pages.y;
        keys.active = new j();
        keys.active.r.x = 1003;
        keys.active.r.y = 359;
        keys.active.r.w = 130;
        keys.active.r.h = 119;
        com.tencent.wetype.plugin.hld.floatview.g hint =
                new com.tencent.wetype.plugin.hld.floatview.g();
        android.widget.LinearLayout row = new android.widget.LinearLayout();
        class Clear extends View {
            boolean selected;
            @Override public boolean isSelected() { return selected; }
        }
        Clear item = new Clear();
        frame.children(hint);
        hint.children(row);
        row.children(item);
        hint.w = row.w = 276;
        hint.h = 267;
        hint.x = 780;
        hint.y = frame.y+578-267;
        row.h = 133;
        item.w = 240;
        item.h = 97;
        SystemClock.now = 2000;
        XposedBridge.available = false;
        observer.start(0,KeyboardRows.extra(1080,801,160,573));
        keys.active.t1("press");
        for (boolean selected : new boolean[]{false,true,false}) {
            item.selected = selected;
            for (int i=0;i<10;i++) {
                SystemClock.now += 16;
                assert frame.tree.draw.onPreDraw();
                animate(frame);
            }
            assert pulse.motion.turn == (selected ? 1f : 0f);
        }
        observer.stop();
        frame.children();
        assert frame.pending == null;
    }
}
