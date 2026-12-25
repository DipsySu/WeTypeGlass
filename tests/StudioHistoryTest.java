package io.github.wetypeglass;

/** Pure JVM checks for the studio's bounded, in-memory undo stack. */
public final class StudioHistoryTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static ThemeSettings theme(int number) {
        GlassStyle light = new GlassStyle(GlassStyle.AUTO, 20 + number % 50, 5 + number % 20,
                3 + number % 12, number % 100, 0xff000000 | number, number % 8,
                10 + number % 90, number % 360, (number * 7) % 360, number % 2 == 0);
        GlassStyle dark = new GlassStyle(GlassStyle.AUTO, 30 + number % 40, 8 + number % 20,
                3 + number % 12, (number * 3) % 100, 0xff110000 | number, number % 8,
                10 + number % 90, number % 360, (number * 11) % 360, number % 3 == 0);
        return new ThemeSettings(number % 3, light, dark, number % 2 == 0);
    }

    public static void main(String[] args) {
        ThemeSettings initial = theme(1);
        ThemeSettings second = theme(2);
        ThemeSettings third = theme(3);
        StudioHistory history = new StudioHistory(initial);

        check(history.original().equals(initial) && history.current().equals(initial), "initial snapshot");
        check(!history.canUndo() && !history.canRedo(), "empty stack boundaries");
        check(history.undo().equals(initial) && history.redo().equals(initial), "empty stack stays safe");

        history.record(second);
        history.record(third);
        check(history.canUndo() && !history.canRedo() && history.current().equals(third), "recorded states");
        check(history.undo().equals(second) && history.canRedo(), "undo returns prior completed edit");
        history.record(second);
        check(history.canRedo(), "repeated value preserves redo branch");
        check(history.redo().equals(third), "redo survives repeated value");

        history.undo();
        history.record(theme(4));
        check(!history.canRedo() && history.current().equals(theme(4)), "new branch clears redo");
        check(history.original().equals(initial), "original survives branch");

        StudioHistory bounded = new StudioHistory(initial);
        for (int i = 2; i <= 36; i++) bounded.record(theme(i));
        int undos = 0;
        while (bounded.canUndo()) {
            bounded.undo();
            undos++;
        }
        check(undos == 30, "undo history is capped at thirty completed edits");
        check(bounded.original().equals(initial), "original remains available after cap");

        System.out.println("Passed: studio undo, redo, branches, original and history cap");
    }
}
