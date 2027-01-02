package io.github.wetypeglass;

import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import com.tencent.wetype.plugin.hld.floatview.g;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.j;

/** Follow the clear action as it is deselected, hidden, or removed while delete is still held. */
public final class BackspaceHintTest {
    private static final class Item extends View {
        boolean selected = true;
        @Override public boolean isSelected() { return selected; }
    }

    private static void advance(View frame) {
        for (int i = 0; i < 24; i++) {
            SystemClock.now += 16;
            assert frame.tree.draw.onPreDraw();
            Runnable tick = frame.pending;
            frame.pending = null;
            if (tick != null) tick.run();
        }
    }

    private static void run(String change) {
        ViewGroup frame = new ViewGroup(), pages = new ViewGroup(), layer = new ViewGroup();
        frame.pages = pages;
        pages.children(layer);
        S2ChineseQwertyKeyboard keys = new S2ChineseQwertyKeyboard();
        keys.active = new j();
        layer.children(keys);
        BackspacePulse pulse = new BackspacePulse(frame, () -> {});
        BackspaceFeedback feedback = new BackspaceFeedback(frame, pulse);
        g hint = new g();
        LinearLayout row = new LinearLayout();
        Item item = new Item();
        frame.children(hint);
        hint.children(row);
        row.children(item);
        hint.w = row.w = 360;
        hint.h = 344;
        hint.x = 884;
        hint.y = 383;
        row.h = 171;
        item.w = 312;
        item.h = 123;
        feedback.start(0);
        keys.active.t1("press");
        advance(frame);
        assert pulse.motion.turn == 1f;
        switch (change) {
            case "deselect" -> item.selected = false;
            case "hidden" -> hint.visibility = View.GONE;
            case "removed" -> frame.children();
            case "transparent" -> hint.setAlpha(0f);
            case "child" -> item.visibility = View.GONE;
            case "measuring" -> item.h = 0;
        }
        frame.tree.layout.onGlobalLayout();
        advance(frame);
        assert pulse.motion.turn == (change.equals("measuring") ? 1f : 0f) : change;
        keys.active.t1("normal");
        advance(frame);
        assert pulse.motion.turn == 0f;
        feedback.stop();
    }

    public static void main(String[] args) {
        for (String change : new String[]{"deselect", "hidden", "removed", "transparent", "child", "measuring"})
            run(change);
    }
}
