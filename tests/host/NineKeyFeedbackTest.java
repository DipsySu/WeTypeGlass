package io.github.wetypeglass;

import android.view.View;
import android.widget.FrameLayout;

import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.j;
import de.robv.android.xposed.XposedBridge;

/** Synthetic paint changes only. No editor, text or input events. */
public final class NineKeyFeedbackTest {
    private final View frame = new View();
    private final S1ChineseT9Keyboard keys = new S1ChineseT9Keyboard();
    private int presses, releases, last = -1;
    private final NineKeyFeedback feedback = new NineKeyFeedback((page,index,down) -> {
        check(page == keys, "stale view");
        if (down) { presses++; last = index; }
        else { check(index == last, "released the wrong cap"); releases++; last = -1; }
    });

    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private void page() {
        FrameLayout pages = new FrameLayout(), layer = new FrameLayout();
        frame.pages = pages;
        pages.children(layer);
        layer.children(keys);
        ToolPanel panel = new ToolPanel(() -> {});
        panel.start(frame);
        check(panel.nineKeyPage() == keys && !panel.fullLetterPage(), "T9 mixed with letter bubbles");
        check(keys.lookups == 0, "page detection queried a cap");
        keys.w = 1013;
        check(panel.nineKeyPage() == null, "narrow");
        keys.w = 1272;
        pages.children(layer,new View());
        check(panel.nineKeyPage() == null, "picker");
        pages.children(layer);
        layer.setAlpha(.45f);
        check(panel.nineKeyPage() == null, "crossfade");
        layer.setAlpha(1f);
        layer.setTranslationY(-2f);
        check(panel.nineKeyPage() == null, "moving");
        layer.setTranslationY(0f);
        keys.setTranslationX(12f);
        check(panel.catKeyboard() == null, "sliding keyboard");
        keys.setTranslationX(0f);
        layer.setTranslationX(-4f);
        check(panel.catKeyboard() == null, "sliding container");
        layer.setTranslationX(0f);
        layer.children(new S2ChineseQwertyKeyboard());
        check(panel.nineKeyPage() == null && panel.fullLetterPage(), "full keyboard");
        layer.children(new View());
        check(panel.nineKeyPage() == null && !panel.fullLetterPage(), "unknown");
        layer.children(keys);
        panel.stop();
        check(panel.nineKeyPage() == null, "stopped");
        KeyBubbles.supported = false;
        panel.start(frame);
        check(panel.nineKeyPage() == null && !feedback.update(keys,frame,0,0), "unknown version");
        check(keys.lookups == 0, "unknown version queried");
        panel.stop();
        feedback.stop();
        KeyBubbles.supported = true;
    }

    private boolean draw() { return feedback.update(keys,frame,0,0); }

    private void signals(boolean immediate) {
        XposedBridge.available = immediate;
        check(draw(), "grid did not bind");
        for (int i=0; i<100; i++) check(draw(), "lost grid");
        check(keys.lookups == 9 && keys.pending == null,"rescanned a stationary keyboard");
        new j().t1("press");
        for (int n=0; n<18; n++) {
            int i = n/2;
            keys.grid[i].t1("press");
            keys.grid[i].t1("press");
            if (!immediate) { draw(); draw(); }
            check(last == i && presses == n+1, "missing or duplicated press "+i);
            keys.grid[i].t1("normal");
            if (!immediate) draw();
            check(last == -1 && releases == n+1, "stuck cap");
        }
        keys.grid[0].t1("press");
        draw();
        keys.grid[8].t1("press");
        draw();
        // Repainting both held thumbs must not retarget on every frame.
        for (int i=0; i<8; i++) {
            keys.grid[0].t1("press");
            keys.grid[8].t1("press");
            draw();
        }
        check(presses == 20 && last == 8,"held thumbs fired repeatedly");
        keys.grid[0].t1("normal");
        draw();
        check(last == 8 && presses == 20, "old release cancelled retarget");
        j previous = keys.grid[8];
        keys.grid[8] = new j();
        keys.grid[8].r = previous.r;
        feedback.onGlobalLayout();
        check(draw() && last == -1, "replaced face remained held");
        previous.t1("press");
        check(presses == 20,"old face triggered after relayout");
        keys.grid[4].r.w = 109;
        feedback.onGlobalLayout();
        check(!draw() && XposedBridge.listener == null, "accepted one bad rectangle");
        int budget = keys.lookups;
        for (int i=0; i<60; i++) check(!draw(), "invalid layout animated");
        check(keys.lookups <= budget+9, "unbounded probing");
        keys.grid[4].r.w = 247;
        keys.h = 515;
        feedback.onGlobalLayout();
        check(!draw(), "third row cut off");
        keys.h = 740;
        feedback.onGlobalLayout();
        check(draw(), "did not recover");
        check(!feedback.update(null,frame,0,0), "page hidden");
        check(keys.tree.layout == null && XposedBridge.listener == null, "observer leaked");
        keys.grid[4].t1("press");
        check(presses == 20,"paint survived stop");
    }

    public static void main(String[] args) {
        new NineKeyFeedbackTest().page();
        new NineKeyFeedbackTest().signals(true);
        new NineKeyFeedbackTest().signals(false);
    }
}
