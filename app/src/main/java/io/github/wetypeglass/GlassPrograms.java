package io.github.wetypeglass;

/** 主线程复用的着色器程序池，避免跨键盘会话重复编译 AGSL。 */
final class GlassPrograms {
    private GlassMaterial sheet;
    private PlateMaterial plate;
    private KeyBubbleMaterial single;
    private KeyBubbleMaterial symbols;

    GlassMaterial sheet() {
        if (sheet == null) sheet = new GlassMaterial();
        return sheet;
    }

    PlateMaterial plate() {
        if (plate == null) plate = new PlateMaterial();
        return plate;
    }

    KeyBubbleMaterial bubble(boolean letter, boolean light, GlassStyle style) {
        KeyBubbleMaterial program = letter ? single : symbols;
        if (program == null) {
            program = new KeyBubbleMaterial(light, style);
            if (letter) single = program;
            else symbols = program;
        } else {
            program.configure(light, style);
        }
        return program;
    }

    void resetMotion() {
        try {
            if (sheet != null) sheet.resetMotion();
            if (plate != null) plate.resetMotion();
            if (single != null) single.resetMotion();
            if (symbols != null) symbols.resetMotion();
        } catch (Throwable e) {
            clear();
            GlassHook.warn("discarding glass programs", e);
        }
    }

    void clear() {
        sheet = null;
        plate = null;
        single = symbols = null;
    }
}
