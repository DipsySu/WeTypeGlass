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

        // ID 8 is already in shipped .wtg files as the user's custom mix.
        // IDs 9..18 are appended named palettes and share the unchanged row.
        GlassStyle custom = new GlassStyle(GlassStyle.AUTO,62,18,10,72,0xff40a8d8,
                GlassStyle.CUSTOM,84,201,304,false,new Optics(-121,88,1,2,3,0));
        ThemeSettings customSettings = new ThemeSettings(GlassStyle.AUTO,custom,dark,true);
        byte[] customBytes = ThemeFile.encode("自定义旧版",customSettings);
        ThemeFile.Theme decodedCustom = ThemeFile.decode(new ByteArrayInputStream(customBytes));
        check(decodedCustom.settings().light.gradient == 8
                        && decodedCustom.settings().light.hue1 == 201 && decodedCustom.settings().light.hue2 == 304
                        && Arrays.equals(customBytes,ThemeFile.encode(decodedCustom.name(),decodedCustom.settings())),
                "custom id 8 stays canonical");
        for (int preset = 9; preset <= 18; preset++) {
            GlassStyle namedLight = new GlassStyle(GlassStyle.AUTO,62,18,10,72,0xff40a8d8,
                    preset,84,201,304,false,new Optics(-121,88,1,2,3,0));
            GlassStyle namedDark = new GlassStyle(GlassStyle.AUTO,31,22,9,39,0xffdd8a52,
                    preset,66,24,325,false,new Optics(0,0,0,5,4,2));
            ThemeSettings named = new ThemeSettings(GlassStyle.AUTO,namedLight,namedDark,true);
            byte[] bytes = ThemeFile.encode("名画" + preset,named);
            ThemeFile.Theme decoded = ThemeFile.decode(new ByteArrayInputStream(bytes));
            check(decoded.settings().light.gradient == preset && decoded.settings().dark.gradient == preset
                            && Arrays.equals(bytes,ThemeFile.encode(decoded.name(),decoded.settings())),
                    "named palette file " + preset);
        }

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
        invalid = settings.encode();
        invalid[1 + 5] = 19;
        invalid[ThemeSettings.DARK_OFFSET + 5] = 19;
        rejects(document(invalid), "unknown gradient 19 accepted");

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
