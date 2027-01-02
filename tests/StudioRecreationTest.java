package io.github.wetypeglass;

/** Configuration changes can race both serial writes and writes from another settings window. */
public final class StudioRecreationTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        ThemeSettings initial = ThemeSettings.DEFAULT;
        ThemeSettings local = initial.withMode(GlassStyle.DARK);
        ThemeSettings external = initial.withMode(GlassStyle.LIGHT);
        StudioSession first = StudioSession.restore(null, initial, false, false);
        StudioSession edit = new StudioSession(local, first.history(), first.themeSaves(), true, first.backspaceSaves(),
                true, first.catSaves());
        StudioSession unqueued = StudioSession.restore(edit, external, false, false);
        check(unqueued.theme().equals(local) && unqueued.history().canUndo() && unqueued.backspaceIcon(),
                "an edit not yet queued must survive recreation");

        check(unqueued.keyCat(), "unqueued cat setting");
        var cat = edit.catSaves().begin(true);
        var theme = edit.themeSaves().begin(local);
        var icon = edit.backspaceSaves().begin(true);
        StudioSession pending = StudioSession.restore(edit, initial, false, false);
        check(pending.themeSaves().begin(local) == null && pending.backspaceSaves().begin(true) == null,
                "recreation must not duplicate queued writes");
        check(pending.keyCat() && pending.catSaves().begin(true) == null, "duplicate cat save on recreation");
        cat.accept(false);
        theme.accept(false);
        icon.accept(false);
        // A failed SharedPreferences commit may already be visible in process memory.
        StudioSession failed = StudioSession.restore(pending, local, true, false);
        var retry = failed.themeSaves().begin(local);
        var retryIcon = failed.backspaceSaves().begin(true);
        check(retry != null && retryIcon != null, "late failures remain retryable after another rotation");
        var retryCat = failed.catSaves().begin(true);
        check(failed.keyCat() && retryCat != null, "cat write remains retryable after failure");
        retryCat.accept(true);
        retry.accept(true);
        retryIcon.accept(true);

        StudioSession clean = StudioSession.restore(failed, external, false, false);
        check(clean.theme().equals(external) && !clean.backspaceIcon() && !clean.history().canUndo(),
                "clean fields accept externally committed changes without stale undo");
        check(clean.themeSaves().begin(external) == null && clean.backspaceSaves().begin(false) == null,
                "pause must not echo external changes");
        check(!clean.keyCat() && clean.catSaves().begin(false) == null, "accept external cat setting independently");
        var undoExternal = clean.themeSaves().begin(local);
        check(undoExternal != null, "an external change must update the last-successful baseline");

        StudioSession changingTheme = new StudioSession(local, clean.history(), clean.themeSaves(),
                false, clean.backspaceSaves(), clean.keyCat(), clean.catSaves());
        StudioSession newIcon = StudioSession.restore(changingTheme, external, true, false);
        check(newIcon.theme().equals(local) && newIcon.backspaceIcon(),
                "pending theme must not mask another window's icon change");
        undoExternal.accept(true);
        var iconOff = newIcon.backspaceSaves().begin(false);
        StudioSession changingIcon = new StudioSession(local, newIcon.history(), newIcon.themeSaves(),
                false, newIcon.backspaceSaves(), newIcon.keyCat(), newIcon.catSaves());
        StudioSession newTheme = StudioSession.restore(changingIcon, external, true, false);
        check(newTheme.theme().equals(external) && !newTheme.backspaceIcon(),
                "pending icon must not mask another window's theme change");
        iconOff.accept(true);

        StudioSave<Boolean> sameValue = new StudioSave<>(false);
        var enable = sameValue.begin(true);
        var undo = sameValue.begin(false);
        enable.accept(false);
        undo.accept(false);
        check(!sameValue.restore(false, true) && sameValue.begin(false) != null,
                "failed undo must retry even when its value matches the original baseline");
        System.out.println("Passed: unqueued edit, retained failures, independent external values and new baseline");
    }
}
