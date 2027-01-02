package io.github.wetypeglass;

import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import androidx.recyclerview.widget.RecyclerView;
import com.tencent.wetype.plugin.hld.alternative.ImeAlternativePyScrollView;
import com.tencent.wetype.plugin.hld.candidate.ImeCandidateView;
import com.tencent.wetype.plugin.hld.keyboard.S6AlternativeWordsKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S9DoublePinQwertyKeyboard;

import java.util.List;

/** Drive the real studio ResultReceiver and IME watcher without any text or input events. */
public final class TryoutPanelTest {
    private static final String APP = "io.github.wetypeglass";
    private static final String LIGHT = "wetypeglass.test.light", DARK = "wetypeglass.test.dark";
    private static final String EXTRA = "io.github.wetypeglass.tryout.canReset";
    private final InputMethodService service = new InputMethodService();
    private final TryoutPanel.Watcher watcher = new TryoutPanel.Watcher(() -> false);
    private final FrameLayout pages = new FrameLayout(), page = new FrameLayout();

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private TryoutPanelTest() { pages.children(page); }

    private TryoutPanel editor(String mode) {
        TryoutPanel panel = new TryoutPanel();
        EditText field = new EditText();
        panel.connect(field);
        EditorInfo info = new EditorInfo();
        info.packageName = APP;
        info.privateImeOptions = mode;
        info.extras = field.getInputExtras(false);
        ResultReceiver remote = info.extras.getParcelable(EXTRA,ResultReceiver.class);
        check(remote != null && remote.getClass() == ResultReceiver.class, "expected framework receiver");
        service.editor = info;
        return panel;
    }

    private void update(View keyboard) {
        page.children(keyboard);
        watcher.update(pages);
    }

    private void rejected(String reason) {
        TryoutPanel trial = editor(LIGHT);
        EditorInfo info = service.editor;
        switch (reason) {
            case "no-editor" -> service.editor = null;
            case "no-extras" -> info.extras = null;
            case "no-callback" -> info.extras = new Bundle();
            case "wrong-callback" -> info.extras.putParcelable(EXTRA,new Bundle());
            case "foreign" -> info.packageName = APP + ".copy";
            case "no-package" -> info.packageName = null;
            case "no-marker" -> info.privateImeOptions = null;
            case "wrong-marker" -> info.privateImeOptions = LIGHT + ".copy";
            default -> throw new AssertionError(reason);
        }
        watcher.bind(service);
        update(new S2ChineseQwertyKeyboard());
        check(trial.replies.isEmpty(), reason + " received a result");
        TryoutPanel later = editor(DARK);
        update(new S1ChineseT9Keyboard());
        check(later.replies.isEmpty(), reason + " kept an implicit binding");
        watcher.stop();
    }

    private void supported(View keys, String mode) {
        TryoutPanel trial = editor(mode);
        watcher.bind(service);
        update(keys);
        watcher.update(pages);
        watcher.bind(service);
        watcher.update(pages);
        check(trial.canReset() && trial.replies.equals(List.of(1)), "missing or duplicate result " + mode);
        watcher.stop();
        watcher.stop();
        watcher.update(pages);
        check(!trial.canReset() && trial.replies.equals(List.of(1,0)), "stop did not revoke exactly once");
    }

    private void candidates() {
        TryoutPanel trial = editor(LIGHT);
        watcher.bind(service);
        S6AlternativeWordsKeyboard expanded = new S6AlternativeWordsKeyboard();
        FrameLayout layout = new FrameLayout();
        ImeAlternativePyScrollView rail = new ImeAlternativePyScrollView();
        expanded.children(layout);
        layout.children(new View());
        update(expanded);
        check(trial.replies.equals(List.of(0)), "English expansion did not get initial false");
        layout.children(rail,new View());
        watcher.update(pages);
        check(trial.canReset(), "visible Pinyin rail missed");
        rail.visibility = View.GONE;
        watcher.update(pages);
        check(!trial.canReset(), "hidden rail enabled reset");
        rail.visibility = View.VISIBLE;
        rail.w = 0;
        watcher.update(pages);
        rail.w = 110;
        watcher.update(pages);
        layout.children(new View(),rail);
        watcher.update(pages);
        check(trial.replies.equals(List.of(0,1,0,1,0)), "wrong rail, width or position accepted");
        watcher.stop();
        check(trial.replies.size() == 5, "stop sent redundant false");
    }

    private void invalidPages() {
        TryoutPanel trial = editor(LIGHT);
        watcher.bind(service);
        S2ChineseQwertyKeyboard board = new S2ChineseQwertyKeyboard();
        update(new View());
        page.setAlpha(.99f);
        update(board);
        page.setAlpha(1f);
        board.h = 0;
        watcher.update(pages);
        board.h = 628;
        board.visibility = View.GONE;
        watcher.update(pages);
        board.visibility = View.VISIBLE;
        page.children(board,new View());
        watcher.update(pages);
        check(trial.replies.equals(List.of(0)), "unrecognised or unsettled page accepted");
        update(board);
        check(trial.canReset(), "valid page failed to recover");
        service.editor.packageName = APP + ".foreign";
        update(new View());
        check(trial.replies.equals(List.of(0,1)), "sent after editor ownership changed");
        watcher.stop();
    }

    private List<Integer> rebind(View board, int expected) {
        TryoutPanel first = editor(LIGHT);
        watcher.bind(service);
        update(board);
        check(first.replies.equals(List.of(expected)), "first trial missing initial value");
        TryoutPanel second = editor(LIGHT);
        watcher.bind(service);
        watcher.update(pages);
        watcher.update(pages);
        return List.copyOf(second.replies);
    }

    private void toolbar() {
        TryoutPanel trial = editor(LIGHT);
        ToolPanel tools = new ToolPanel(() -> { throw new AssertionError("unexpected transition"); }, s -> {});
        View root = new View();
        root.pages = pages;
        page.children(new S9DoublePinQwertyKeyboard());
        ImeCandidateView header = new ImeCandidateView();
        RecyclerView strip = new RecyclerView();
        root.strip = strip;
        header.children(strip);
        strip.w = 877;
        strip.h = 188;
        View[] buttons = new View[6];
        for (int i=0;i<buttons.length;i++) {
            buttons[i] = new View();
            buttons[i].w = 153;
        }
        strip.children(buttons);
        tools.start(root);
        tools.bindTrial(service);
        tools.onPreDraw();
        tools.onPreDraw();
        check(trial.replies.equals(List.of(0)), "ordinary toolbar must not reset a temporary layout");
        strip.visibility = View.GONE;
        tools.onPreDraw();
        check(trial.canReset(), "pending pinyin no longer clears");
        strip.visibility = View.VISIBLE;
        strip.w = 505;
        tools.onPreDraw();
        check(trial.canReset(), "unverified header incorrectly suppressed a reset");
        strip.w = 877;
        tools.onPreDraw();
        tools.stop();
        check(trial.replies.equals(List.of(0,1,0)), "unexpected toolbar state changes");
    }

    public static void main(String[] args) {
        System.setProperty("test.authority",APP + ".style");
        for (String reason : new String[] {"no-editor","no-extras","no-callback","wrong-callback",
                "foreign","no-package","no-marker","wrong-marker"}) new TryoutPanelTest().rejected(reason);
        new TryoutPanelTest().supported(new S2ChineseQwertyKeyboard(),LIGHT);
        new TryoutPanelTest().supported(new S1ChineseT9Keyboard(),DARK);
        new TryoutPanelTest().supported(new S9DoublePinQwertyKeyboard(),LIGHT);
        new TryoutPanelTest().candidates();
        new TryoutPanelTest().invalidPages();
        new TryoutPanelTest().toolbar();
        System.out.println("Passed: trial ownership, S2/S1/S9, candidate rail, page state, deduplication and stop");
        List<Integer> active = new TryoutPanelTest().rebind(new S2ChineseQwertyKeyboard(),1);
        List<Integer> inactive = new TryoutPanelTest().rebind(new View(),0);
        check(active.equals(List.of(1)) && inactive.equals(List.of(0)),
                "new receiver needs one initial value on unchanged layout. Expected [1] and [0], got "
                        + active + " and " + inactive);
    }
}
