package io.github.wetypeglass;

import android.view.View;
import android.widget.FrameLayout;
import androidx.recyclerview.widget.RecyclerView;
import com.tencent.wetype.plugin.hld.candidate.ImeCandidateView;
import com.tencent.wetype.plugin.hld.keyboard.S10SettingsKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;

/** Replay header replacement and repeated traversals on the measured 1080 px layout. */
public final class ToolPanelTest {
    private final View root = new View(), mask = new View();
    private final FrameLayout pages = new FrameLayout(), grid = new FrameLayout(), keys = new FrameLayout();
    private final RecyclerView strip = new RecyclerView(), tools = new RecyclerView();
    private int switches;
    private final ToolPanel panel = new ToolPanel(() -> switches++, s -> {});

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static View item(int width) {
        View cell = new View();
        cell.w = width;
        return cell;
    }

    ToolPanelTest() {
        ImeCandidateView bar = new ImeCandidateView();
        bar.w = pages.w = tools.w = 1080;
        pages.h = 628;
        strip.w = 740;
        strip.h = tools.h = 160;
        strip.children(item(130),item(130),item(130),item(130),item(130),item(130));
        tools.children(item(144),item(336));
        bar.children(strip,tools);
        grid.children(new S10SettingsKeyboard());
        keys.children(new S2ChineseQwertyKeyboard());
        pages.children(grid,mask,keys);
        root.pages = pages;
        root.strip = strip;
        header(false);
        panel.start(root);
    }

    private void header(boolean showingTools) {
        strip.visibility = showingTools ? View.GONE : View.VISIBLE;
        tools.visibility = showingTools ? View.VISIBLE : View.GONE;
    }

    private void position(float progress) {
        grid.setAlpha(progress);
        keys.setAlpha(1f-progress);
        mask.setAlpha(1f-progress);
        grid.setTranslationY(-62f*(1f-progress));
    }

    private void draw() {
        check(root.tree.draw != null && root.tree.draw.onPreDraw(), "draw blocked or detached");
        check(root.pending == null, "handoff scheduled an extra frame");
    }

    private void page(float progress, String message) {
        check(grid.getAlpha() == progress && keys.getAlpha() == 1f-progress
                && mask.getAlpha() == keys.getAlpha(), message);
    }

    private void opening() {
        position(0f);
        draw();
        draw();
        page(0f, "tools appeared under the keyboard header");
        check(grid.getTranslationY() == -62f, "outgoing frame moved");
        header(true);
        draw();
        page(1f, "tools missing after header change");
        check(grid.getTranslationY() < 0f && grid.getTranslationY() > -22f, "opening travel");
        draw();
        page(1f, "repeat draw reversed the opening");
        check(switches == 1, "duplicate opening notification");
        position(.5f);
        draw();
        page(1f, "intermediate pages blended");
        panel.stop();
        page(.5f, "interruption lost the host's alphas");
        check(root.tree.draw == null && grid.getTranslationY() == -31f, "stop did not restore");
    }

    private void closing() {
        header(true);
        position(1f);
        draw();
        draw();
        page(1f, "keyboard appeared under the tools header");
        header(false);
        draw();
        draw();
        page(0f, "keyboard missing after header change");
        check(switches == 1, "duplicate closing notification");
        panel.stop();
        page(1f, "closing endpoint lost on interruption");
    }

    private void reverse(boolean settled) {
        header(true);
        position(0f);
        draw();
        position(.98f);
        draw();
        if (settled) {
            position(1f);
            draw();
            draw();
            page(1f, "settled tools reversed without a header change");
        }
        header(false);
        position(1f);
        draw();
        page(0f, "fast close left the old tools below the new keyboard header");
        draw();
        position(.99f);
        draw();
        page(0f, "tools flashed back during close");
        check(switches == 2, "rapid reversal missed or duplicated a notification");
        panel.stop();
    }

    private void invalidBlend() {
        header(true);
        position(0f);
        draw();
        position(.5f);
        mask.setAlpha(.2f);
        draw();
        check(grid.getAlpha() == .5f && mask.getAlpha() == .2f && keys.getAlpha() == .5f,
                "invalid blend was overwritten");
        header(false);
        position(1f);
        draw();
        page(1f, "unrecognised blend left a stale reversal hint");
        check(switches == 1, "unrecognised fade was counted as a close");
        panel.stop();
    }

    private void fallback() {
        position(0f);
        grid.getChildAt(0).w = 0;
        draw();
        page(0f, "empty page shown before measurement");
        grid.getChildAt(0).w = 1080;
        strip.w = 931;
        draw();
        page(1f, "unverified header changed the usual projection");
        position(1f);
        strip.w = 740;
        draw();
        page(1f, "unverified tools header inferred a fast close");
        check(switches == 1, "spurious reversal");
        keys.children(new View());
        position(.5f);
        draw();
        page(.5f, "unsupported page was modified");
        panel.stop();
    }

    public static void main(String[] args) {
        new ToolPanelTest().opening();
        new ToolPanelTest().closing();
        new ToolPanelTest().reverse(false);
        new ToolPanelTest().reverse(true);
        new ToolPanelTest().invalidBlend();
        new ToolPanelTest().fallback();
    }
}
