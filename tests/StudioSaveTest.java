package io.github.wetypeglass;

import java.util.function.Consumer;

/** Exercise the same pending-write logic used by the theme and the local backspace switch. */
public final class StudioSaveTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        ThemeSettings a = ThemeSettings.DEFAULT;
        ThemeSettings b = a.withMode(GlassStyle.DARK);
        StudioSave<ThemeSettings> theme = new StudioSave<>(a);
        check(theme.begin(a) == null, "unchanged value");
        Consumer<Boolean> saveB = theme.begin(b);
        check(saveB != null && theme.begin(a.withMode(GlassStyle.DARK)) == null,
                "same pending theme coalesced by value");
        Consumer<Boolean> undo = theme.begin(a);
        check(undo != null, "undo to persisted value must follow a different pending write");
        check(theme.begin(a) == null, "pause does not enqueue the same undo twice");
        saveB.accept(true);
        check(theme.begin(a) == null, "earlier completion leaves the undo in flight");
        undo.accept(true);
        check(theme.begin(a) == null, "undo was committed");

        StudioSave<Boolean> icon = new StudioSave<>(false);
        Consumer<Boolean> first = icon.begin(true);
        Consumer<Boolean> second = icon.begin(false);
        Consumer<Boolean> last = icon.begin(true);
        check(first != null && second != null && last != null, "rapid on/off/on writes");
        first.accept(true);
        second.accept(true);
        check(icon.begin(true) == null, "first on callback cannot clear the last on request");
        last.accept(false);
        Consumer<Boolean> retry = icon.begin(true);
        check(retry != null, "failed latest write remains retryable");
        retry.accept(true);
        check(icon.begin(true) == null, "retry committed");

        Consumer<Boolean> older = theme.begin(b);
        Consumer<Boolean> newer = theme.begin(a);
        newer.accept(true);
        older.accept(true);
        check(theme.begin(a) == null, "late completion cannot overwrite newer success");
        System.out.println("Passed: queued save, fast undo, repeated values, retry and late completion");
    }
}
