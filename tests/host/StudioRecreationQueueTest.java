package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Handler;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Use the production serial executor and callbacks, with the host fixtures for Android storage. */
public final class StudioRecreationQueueTest {
    private static final Context app = new Context(new ContentResolver());

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void drain(ExecutorService io) throws Exception {
        io.submit(() -> {}).get(5, TimeUnit.SECONDS);
        Handler.drain();
    }

    private static StudioSession recreate(StudioSession previous) {
        return StudioSession.restore(previous, StyleProvider.read(app), StyleProvider.backspaceIcon(app),
                StyleProvider.keyCat(app));
    }

    private static StudioSession save(StudioSession session, ThemeSettings theme, boolean icon) {
        session.history().record(theme);
        var themeDone = session.themeSaves().begin(theme);
        if (themeDone != null) StyleProvider.save(app, theme, themeDone);
        var iconDone = session.backspaceSaves().begin(icon);
        if (iconDone != null) StyleProvider.saveBackspaceIcon(app, icon, iconDone);
        var catDone = session.catSaves().begin(icon);
        if (catDone != null) StyleProvider.saveKeyCat(app, icon, catDone);
        return new StudioSession(theme, session.history(), session.themeSaves(),
                icon, session.backspaceSaves(), icon, session.catSaves());
    }

    private static void run(ExecutorService io, boolean blocked, boolean undo) throws Exception {
        ThemeWrites.save(app, ThemeSettings.DEFAULT);
        ThemeWrites.icon(app, false);
        StyleProvider.saveKeyCat(app, false, ok -> check(ok, "reset cat"));
        drain(io);
        StudioSession first = recreate(null);
        StudioState state = new StudioState(first.theme(), true);
        state.adjust(StudioState.Dial.TRANSPARENCY, 72);
        CountDownLatch gate = new CountDownLatch(1);
        if (blocked) io.submit(() -> gate.await(10, TimeUnit.SECONDS));
        StudioSession next;
        try {
            StudioSession saved = save(first, state.theme, true);
            if (blocked) {
                check(StyleProvider.read(app).equals(first.theme()) && !StyleProvider.backspaceIcon(app),
                        "write gate must leave storage at the old values during recreation");
            } else {
                drain(io);
            }
            next = recreate(saved);
            check(next.theme().light.transparency == 72 && next.backspaceIcon() && next.history().canUndo(),
                    "recreated UI, local switch and undo history");
            check(next.keyCat(), "pending cat switch lost on recreation");
            if (undo) {
                next = save(next, next.history().undo(), false);
                next = recreate(next);
                check(next.history().canRedo() && !next.backspaceIcon(), "pending undo and redo across rotations");
            }
        } finally {
            gate.countDown();
        }
        drain(io);
        check(StyleProvider.read(app).equals(next.theme()) && StyleProvider.backspaceIcon(app) == next.backspaceIcon(),
                "serial writes and restored UI must agree");
        check(next.keyCat() == !undo && StyleProvider.keyCat(app) == next.keyCat(),
                "serial cat writes and restored UI must agree");
        StudioState resumed = new StudioState(next.theme(), true);
        resumed.adjust(StudioState.Dial.BLUR, 31);
        save(next, resumed.theme, next.backspaceIcon());
        drain(io);
        GlassStyle stored = StyleProvider.read(app).light;
        check(stored.blur == 31 && stored.transparency == (undo ? first.theme().light.transparency : 72)
                && StyleProvider.backspaceIcon(app) == !undo, "blur-only edit must preserve previous choices");
        check(StyleProvider.keyCat(app) == !undo, "blur-only edit changed cat switch");
        System.out.println("Passed: blocked=" + blocked + ", undo=" + undo + ", transparency="
                + stored.transparency + ", blur=" + stored.blur + ", icon=" + StyleProvider.backspaceIcon(app));
    }

    public static void main(String[] args) throws Exception {
        var field = StyleProvider.class.getDeclaredField("IO");
        field.setAccessible(true);
        ExecutorService io = (ExecutorService) field.get(null);
        run(io, false, false);
        run(io, true, false);
        run(io, true, true);
    }
}
