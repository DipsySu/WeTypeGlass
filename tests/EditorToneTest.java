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
        System.out.println("Passed: editor ink, alpha, colour and luminance thresholds");
    }
}
