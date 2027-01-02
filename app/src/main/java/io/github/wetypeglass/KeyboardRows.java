package io.github.wetypeglass;

/** WeType 60201: the header and bottom inset stay put when the four rows resize. */
final class KeyboardRows {
    private KeyboardRows() {}

    static boolean pinyinNine(String name) {
        return "com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard".equals(name);
    }

    static boolean qwerty(String name) {
        final String prefix = "com.tencent.wetype.plugin.hld.keyboard.selfdraw.";
        return (prefix+"S2ChineseQwertyKeyboard").equals(name) || (prefix+"S3EnglishQwertyKeyboard").equals(name)
                || (prefix+"S9DoublePinQwertyKeyboard").equals(name) || (prefix+"S17WuBiQwertyKeyboard").equals(name);
    }

    static boolean adjustable(float tall) { return tall >= 912f && tall <= 1152f; }

    // Return the change per row in the material's 1272-wide coordinate system.
    // An extra bottom margin alone must never stretch the keyboard.
    static float extra(int width, int sheet, int header, int page) {
        if (width <= 0 || sheet <= 0 || page <= 0) return 0f;
        float unit = 1272f / width;
        float scaled = page*unit;
        if (!adjustable(sheet*unit) || Math.abs(header*unit-188f) > 4f
                || scaled < 660f || scaled > 868f) return 0f;
        float rest = (sheet-page)*unit+740f;
        if (rest < GlassStatus.MIN_TALL || rest > GlassStatus.MAX_TALL) return 0f;
        return Math.abs(scaled-740f) <= 4f ? 0f : (scaled-740f)/4f;
    }
}
