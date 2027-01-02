package io.github.wetypeglass;

import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.ViewGroup;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.j;
import de.robv.android.xposed.XposedBridge;

/** Drive the real observer with a reusable page and a deterministic animation clock. */
public final class BackspaceFeedbackTest {
    private final ViewGroup frame = new ViewGroup(), pages = new ViewGroup(), page = new ViewGroup();
    private final BackspacePulse pulse = new BackspacePulse(frame, () -> {});
    private final BackspaceFeedback feedback = new BackspaceFeedback(frame, pulse);
    private S2ChineseQwertyKeyboard keys = new S2ChineseQwertyKeyboard();

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private void draw(int frames) {
        for (int i = 0; i < frames; i++) {
            SystemClock.now += 16;
            check(frame.tree.draw != null && frame.tree.draw.onPreDraw(), "lost or blocked draw");
        }
    }

    private void layout() {
        if (frame.tree.layout != null) frame.tree.layout.onGlobalLayout();
        draw(1);
    }

    private void exercise(String scenario) {
        SystemClock.now = 1000;
        frame.pages = pages;
        pages.children(page);
        page.children(keys);
        j old = new j();
        keys.active = old;
        switch (scenario) {
            case "late", "budget" -> keys.active = null;
            case "layout", "unsupported" -> old.r.x = 930;
            case "late-page" -> frame.pages = null;
            case "unknown" -> KeyBubbles.supported = false;
        }
        feedback.start(0);
        if (scenario.equals("unknown")) {
            KeyBubbles.supported = true;
            check(keys.lookups == 0 && frame.tree.draw == null, "unsupported host observed");
            return;
        }
        switch (scenario) {
            case "budget", "unsupported" -> {
                draw(120);
                check(keys.lookups > 0 && keys.lookups <= 5, "unbounded reflection " + keys.lookups);
                check(frame.pending == null, "probing scheduled new frames");
                old.t1("press");
                draw(1);
                check(frame.pending == null, "invalid geometry animated");
                old.t1("normal");
                keys.active = old;
                old.r.x = 1182;
                layout();
            }
            case "late-page" -> { frame.pages = pages; layout(); }
            case "replaced-page" -> {
                pages.attached = false;
                frame.pages = null;
                draw(1);
                ViewGroup replacement = new ViewGroup();
                replacement.children(page);
                frame.pages = replacement;
                keys.active = new j();
                layout();
            }
            case "late" -> keys.active = old;
            case "layout" -> old.r.x = 1182;
            case "other-view" -> {
                keys = new S2ChineseQwertyKeyboard();
                page.children(keys);
                keys.active = new j();
            }
            case "new-key" -> keys.active = new j();
            case "relayout" -> {
                draw(10);
                keys.active = new j();
                frame.y = keys.y = 97;
                layout();
            }
            case "invalidated" -> {
                draw(10);
                old.r.x = 930;
                layout();
                old.t1("press");
                draw(1);
                check(frame.pending == null, "stale geometry animated");
                keys.active = new j();
                layout();
            }
        }
        draw(10);
        int lookups = keys.lookups;
        draw(90);
        check(keys.lookups == lookups, "stable frame repeats lookup");
        if (old != keys.active) {
            old.t1("press");
            draw(1);
            check(frame.pending == null, "retained old face");
        }
        keys.active.t1("press");
        draw(1);
        if (XposedBridge.available) check(XposedBridge.listener != null, "paint hook missing");
        if (scenario.equals("hold")) layout();
        SystemClock.now += 84;
        pulse.run();
        check(pulse.motion.jaw > .95f, scenario + " did not bite, hook=" + XposedBridge.available);
        ValueAnimator.enabled = false;
        draw(1);
        check(!pulse.motion.visible() && frame.pending == null, "animation disabled");
        ValueAnimator.enabled = true;
        feedback.stop();
        check(frame.tree.layout == null && frame.tree.draw == null && XposedBridge.listener == null,
                "listener leaked");
        keys.active.t1("normal");
        keys.active.t1("press");
        check(!pulse.motion.visible() && frame.pending == null, "motion survived stop");
    }

    public static void main(String[] args) {
        for (boolean hook : new boolean[]{false,true}) {
            XposedBridge.available = hook;
            for (String s : new String[]{"normal","late","layout","new-key","other-view","budget",
                    "unsupported","late-page","replaced-page","relayout","invalidated","hold","unknown"})
                new BackspaceFeedbackTest().exercise(s);
        }
    }
}
