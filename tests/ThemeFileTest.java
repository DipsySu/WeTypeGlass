package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Pure-Java checks for the portable theme file boundary. */
public final class ThemeFileTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void rejects(String text, String message) {
        try {
            ThemeFile.decode(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
            throw new AssertionError(message);
        } catch (IOException expected) { }
    }

    private static String document(int[] values) {
        StringBuilder line = new StringBuilder("WeTypeGlass/1\n有效主题\n");
        for (int index = 0; index < values.length; index++) {
            if (index != 0) line.append(',');
            line.append(values[index]);
        }
        return line.append('\n').toString();
    }

    private static final class OpenStream extends ByteArrayInputStream {
        boolean closed;
        OpenStream(byte[] data) { super(data); }
        @Override public void close() { closed = true; }
    }

    public static void main(String[] args) throws Exception {
        GlassStyle light = new GlassStyle(GlassStyle.AUTO, 62, 18, 10, 72, 0xff40a8d8,
                7, 84, 201, 304, false, new Optics(-121, 88, 1, 2, 3, 0));
        GlassStyle dark = new GlassStyle(GlassStyle.AUTO, 31, 22, 9, 39, 0xffdd8a52,
                4, 66, 24, 325, false, new Optics(0, 0, 0, 5, 4, 2));
        ThemeSettings settings = new ThemeSettings(GlassStyle.AUTO, light, dark, true);
        byte[] encoded = ThemeFile.encode("晚霞 🌇", settings);
        String stable = new String(encoded, StandardCharsets.UTF_8);
        check(stable.startsWith("WeTypeGlass/1\n晚霞 🌇\n") && stable.endsWith("\n"), "stable header");
        check(Arrays.equals(encoded, ThemeFile.encode("晚霞 🌇", settings)), "stable bytes");

        OpenStream stream = new OpenStream(encoded);
        ThemeFile.Theme restored = ThemeFile.decode(stream);
        check(!stream.closed, "decode leaves stream ownership to caller");
        check("晚霞 🌇".equals(restored.name()) && settings.equals(restored.settings()), "full round trip");
        check(ThemeFile.decode(new ByteArrayInputStream(stable.replace("\n", "\r\n")
                .getBytes(StandardCharsets.UTF_8))).settings().equals(settings), "CRLF compatibility");
        check("晚霞.wtg".equals(ThemeFile.fileName("晚霞 🌇")), "safe filename strips emoji");
        check("theme.wtg".equals(ThemeFile.fileName("\u202e")), "fallback filename");

        rejects(stable.replace("WeTypeGlass/1", "WeTypeGlass/2"), "unknown version accepted");
        rejects(stable.replace("晚霞 🌇", " 晚霞"), "trimmed name accepted");
        rejects(stable.replace("晚霞 🌇", "晚霞\u202e"), "bidi name accepted");
        rejects(stable.replace("晚霞 🌇", "晚霞\t"), "control name accepted");
        rejects(stable.substring(0, stable.indexOf('\n')) + '\r'
                + stable.substring(stable.indexOf('\n') + 1), "bare CR accepted");
        rejects(stable.substring(0, stable.length() - 1), "missing ending accepted");
        rejects(stable + "extra\n", "extra row accepted");
        rejects(stable.replaceFirst(",", ",+"), "plus number accepted");

        int[] invalid = settings.encode();
        invalid[1] = 81;
        rejects(document(invalid), "clamped transparency accepted");
        invalid = settings.encode();
        invalid[ThemeSettings.V23_SIZE] = 8;
        rejects(document(invalid), "unknown settings schema accepted");
        invalid = settings.encode();
        invalid[ThemeSettings.V23_SIZE + 1] = 246;
        rejects(document(invalid), "out of bounds placement accepted");
        invalid = settings.encode();
        invalid[ThemeSettings.V23_SIZE + 3] = 0;
        invalid[ThemeSettings.V23_SIZE + 1] = 2;
        rejects(document(invalid), "unplaced offset accepted");

        rejects("WeTypeGlass/1\n主题\n1,2\n", "short row accepted");
        rejects(stable.replace("72", "999999999999999"), "integer overflow accepted");
        byte[] oversized = new byte[4097];
        Arrays.fill(oversized, (byte) 'x');
        try {
            ThemeFile.decode(new ByteArrayInputStream(oversized));
            throw new AssertionError("oversize input accepted");
        } catch (IOException expected) { }
        try {
            ThemeFile.decode(new ByteArrayInputStream(new byte[] {(byte) 0xc3, 0x28}));
            throw new AssertionError("malformed UTF-8 accepted");
        } catch (IOException expected) { }
        try {
            ThemeFile.encode("x\n", settings);
            throw new AssertionError("invalid encoded name accepted");
        } catch (IOException expected) { }
        try {
            ThemeFile.encode("a".repeat(25), settings);
            throw new AssertionError("long encoded name accepted");
        } catch (IOException expected) { }
        System.out.println("Passed: portable theme file format, validation and round trip");
    }
}
