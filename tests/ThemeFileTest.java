package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** 纯 JVM 测试：.wtg 具名 JSON 文件编解码、版本区分与严格校验。 */
public final class ThemeFileTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void rejects(String text, ThemeFormatException.Reason expectedReason, String message) {
        try {
            ThemeFile.decode(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
            throw new AssertionError(message);
        } catch (ThemeFormatException e) {
            if (expectedReason != null && e.reason != expectedReason) {
                throw new AssertionError(message + " (got " + e.reason + ")");
            }
        } catch (IOException e) {
            throw new AssertionError(message + " (unexpected IOException)");
        }
    }

    private static final class OpenStream extends ByteArrayInputStream {
        boolean closed;

        OpenStream(byte[] data) {
            super(data);
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    public static void main(String[] args) throws Exception {
        GlassStyle light = new GlassStyle(GlassStyle.AUTO, 62, 18, 10, 72, 0xff40a8d8,
                7, 84, 201, 304, false, new Optics(-121, 88, 1, 2, 3, 0));
        GlassStyle dark = new GlassStyle(GlassStyle.AUTO, 31, 22, 9, 39, 0xffdd8a52,
                4, 66, 24, 325, false, new Optics(0, 0, 0, 5, 4, 2));
        ThemeSettings settings = new ThemeSettings(GlassStyle.AUTO, light, dark, true);

        byte[] encoded = ThemeFile.encode("晚霞 🌇", settings);
        String stable = new String(encoded, StandardCharsets.UTF_8);
        check(stable.startsWith("{\"format\":\"WeTypeGlass\",\"version\":2,") && stable.endsWith("}\n"),
                "canonical JSON envelope");
        check(Arrays.equals(encoded, ThemeFile.encode("晚霞 🌇", settings)), "stable bytes");

        OpenStream stream = new OpenStream(encoded);
        ThemeFile.Theme restored = ThemeFile.decode(stream);
        check(!stream.closed, "caller owns stream");
        check("晚霞 🌇".equals(restored.name()) && settings.equals(restored.settings()), "round trip");
        check("晚霞.wtg".equals(ThemeFile.fileName("晚霞 🌇")), "safe filename strips emoji");
        check("theme.wtg".equals(ThemeFile.fileName("\u202e")), "fallback filename");

        for (int preset = 9; preset <= 18; preset++) {
            GlassStyle namedLight = new GlassStyle(GlassStyle.AUTO, 62, 18, 10, 72, 0xff40a8d8,
                    preset, 84, 201, 304, false, new Optics(-121, 88, 1, 2, 3, 0));
            GlassStyle namedDark = new GlassStyle(GlassStyle.AUTO, 31, 22, 9, 39, 0xffdd8a52,
                    preset, 66, 24, 325, false, new Optics(0, 0, 0, 5, 4, 2));
            ThemeSettings named = new ThemeSettings(GlassStyle.AUTO, namedLight, namedDark, true);
            byte[] bytes = ThemeFile.encode("名画" + preset, named);
            ThemeFile.Theme decoded = ThemeFile.decode(new ByteArrayInputStream(bytes));
            check(decoded.settings().equals(named)
                    && Arrays.equals(bytes, ThemeFile.encode(decoded.name(), decoded.settings())),
                    "named palette file " + preset);
        }

        rejects(stable.replace("\"version\":2", "\"version\":3"),
                ThemeFormatException.Reason.UNSUPPORTED_VERSION, "future version detected");
        rejects(stable.replace("\"v\":2", "\"v\":3"),
                ThemeFormatException.Reason.UNSUPPORTED_VERSION, "future inner schema detected");
        rejects(stable.replace("\"format\":\"WeTypeGlass\"", "\"format\":\"Other\""),
                ThemeFormatException.Reason.INVALID_FORMAT, "wrong format rejected");
        rejects(stable.replace("晚霞 🌇", " 晚霞"),
                ThemeFormatException.Reason.INVALID_FORMAT, "untrimmed name rejected");
        rejects(stable.replace("晚霞 🌇", "晚霞\\u202e"),
                ThemeFormatException.Reason.INVALID_FORMAT, "bidi name rejected");
        rejects(stable.replace("\"transparency\":62", "\"transparency\":81"),
                ThemeFormatException.Reason.OUT_OF_RANGE, "out of range transparency rejected");
        rejects(stable.replace("\"gradient\":7", "\"gradient\":19"),
                ThemeFormatException.Reason.OUT_OF_RANGE, "unknown gradient rejected");
        rejects(stable + "extra",
                ThemeFormatException.Reason.INVALID_FORMAT, "trailing content rejected");

        byte[] oversized = new byte[8193];
        Arrays.fill(oversized, (byte) 'x');
        try {
            ThemeFile.decode(new ByteArrayInputStream(oversized));
            throw new AssertionError("oversized input accepted");
        } catch (ThemeFormatException expected) {
            check(expected.reason == ThemeFormatException.Reason.OUT_OF_RANGE, "oversize reason");
        }
        try {
            ThemeFile.encode("a".repeat(25), settings);
            throw new AssertionError("long name accepted");
        } catch (ThemeFormatException expected) {
        }

        System.out.println("Passed: ThemeFile JSON format, version distinction and strict validation");
    }
}
