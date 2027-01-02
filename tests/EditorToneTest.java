package io.github.wetypeglass;

/** Host JVM test. The SDK jar supplies types only. No Android methods run. */
public final class EditorToneTest {
    private static final int LIGHT = 1, DARK = -1, FALLBACK = 0;

    private static void expect(int argb, int expected) {
        int actual = EditorTone.classify(argb);
        if (actual != expected) {
            throw new AssertionError("ARGB %08X expected %d, got %d".formatted(argb, expected, actual));
        }
    }

    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        expect(0x00000000, FALLBACK);
        expect(0x8FFFFFFF, FALLBACK);
        expect(0x90FFFFFF, DARK);
        expect(0xFF0000FF, FALLBACK); // Blue would otherwise read as dark ink.
        expect(0xFFFFFF00, FALLBACK); // Yellow would otherwise read as light ink.
        expect(0xFF808080, FALLBACK);
        expect(0xFF20242A, LIGHT);
        expect(0xFFF8FAFF, DARK);
        expect(0xFF5C5C5C, LIGHT);
        expect(0xFF5D5D5D, FALLBACK);
        expect(0xFFADADAD, FALLBACK);
        expect(0xFFAEAEAE, DARK);

        // 宿主底板纯色分类（与文字色极性相反）
        check(EditorTone.classifySurface(0xFFE0E1E6) == LIGHT, "light surface");
        check(EditorTone.classifySurface(0xFF202020) == DARK, "dark surface");
        check(EditorTone.classifySurface(0xFF808080) == FALLBACK, "mid grey surface");
        check(EditorTone.classifySurface(0x00FFFFFF) == FALLBACK, "transparent surface");

        // 包名短期记忆、密码框继承、宿主底板兜底与系统主题翻转清空
        EditorTone tone = new EditorTone();
        check(!tone.resolve("com.example.darkapp", DARK, LIGHT, true), "direct tone wins over surface and system");
        check(!tone.resolve("com.example.darkapp", FALLBACK, LIGHT, true), "remembered app tone survives password/webview box");
        check(!tone.resolve("com.example.other", FALLBACK, DARK, true), "host surface fallback when app unknown");
        check(tone.resolve("com.example.other", FALLBACK, FALLBACK, true), "system fallback when all unknown");
        // 系统浅/深色翻转后清空旧包名记忆
        check(!tone.resolve("com.example.darkapp", FALLBACK, FALLBACK, false), "system flip clears stale cache");
        check(tone.resolve("com.example.darkapp", LIGHT, FALLBACK, false), "new direct tone updates after flip");
        check(tone.resolve("com.example.darkapp", FALLBACK, FALLBACK, false), "new tone remembered");

        System.out.println("Passed: editor ink, surface tone, package memory and fallback thresholds");
    }
}
