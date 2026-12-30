package io.github.wetypeglass;

/**
 * Main-thread programs for one IME service. Only one session uses them at a
 * time. Keep no window, editor, view, bitmap or animation between sessions.
 */
final class GlassPrograms {
    private GlassMaterial sheet;
    private KeyBubbleMaterial single, symbols;

    GlassMaterial sheet() {
        if (sheet == null) sheet = new GlassMaterial();
        return sheet;
    }

    KeyBubbleMaterial bubble(boolean letter, boolean light, GlassStyle style) {
        KeyBubbleMaterial program = letter ? single : symbols;
        if (program == null) {
            program = new KeyBubbleMaterial(light,style);
            if (letter) single = program;
            else symbols = program;
        } else program.configure(light,style);
        return program;
    }

    void resetMotion() {
        try {
            if (sheet != null) sheet.resetMotion();
            if (single != null) single.resetMotion();
            if (symbols != null) symbols.resetMotion();
        } catch (Throwable e) {
            clear();
            GlassHook.warn("discarding glass programs",e);
        }
    }

    void clear() {
        sheet = null;
        single = symbols = null;
    }
}
