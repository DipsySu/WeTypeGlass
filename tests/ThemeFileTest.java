package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** 纯 JVM 测试：.wtg v2 具名 JSON 与 v1 (WeTypeGlass/1) 只读导入、版本区分与严格校验。 */
public final class ThemeFileTest {
    private static final String LEGACY_MOON_V1 =
            "WeTypeGlass/1\n"
            + "月白\n"
            + "0,52,27,10,42,-14394766,0,0,200,320,29,25,10,24,-5843477,0,0,200,320,1,0,0,1,0,0,0,0,1,0,0,0,0,0,1,0\n";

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

        // 固定旧版 v1 (WeTypeGlass/1) 样本只读导入校验
        ThemeFile.Theme moonV1 = ThemeFile.decode(
                new ByteArrayInputStream(LEGACY_MOON_V1.getBytes(StandardCharsets.UTF_8)));
        check("月白".equals(moonV1.name()), "legacy v1 name");
        check(CuratedThemes.ALL.get(0).settings().equals(moonV1.settings()), "legacy v1 matches moon");
        ThemeFile.Theme moonCrlf = ThemeFile.decode(
                new ByteArrayInputStream(LEGACY_MOON_V1.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8)));
        check(moonV1.settings().equals(moonCrlf.settings()), "legacy v1 CRLF");

        byte[] v1Encoded = ThemeFile.encodeV1("晚霞 🌇", settings);
        ThemeFile.Theme v1Decoded = ThemeFile.decode(new ByteArrayInputStream(v1Encoded));
        check("晚霞 🌇".equals(v1Decoded.name()) && settings.equals(v1Decoded.settings()), "v1 round trip");

        rejects(LEGACY_MOON_V1.replace("WeTypeGlass/1", "WeTypeGlass/2"),
                ThemeFormatException.Reason.UNSUPPORTED_VERSION, "future v1 header detected");
        rejects(LEGACY_MOON_V1.replace("0,52,", "0,81,"),
                ThemeFormatException.Reason.OUT_OF_RANGE, "legacy v1 out of range transparency rejected");
        rejects(LEGACY_MOON_V1.replace("-14394766", "12345"),
                ThemeFormatException.Reason.OUT_OF_RANGE, "legacy v1 non-opaque accent rejected");
        rejects(LEGACY_MOON_V1.replace(",1,0,0,0,0,1,0,0,0,0,0,1,0", ",2,0,0,0,0,1,0,0,0,0,0,1,0"),
                ThemeFormatException.Reason.OUT_OF_RANGE, "legacy v1 mismatched optics version rejected");
        rejects(LEGACY_MOON_V1.replace("\n", "\r"),
                ThemeFormatException.Reason.INVALID_FORMAT, "legacy v1 bare CR rejected");
        rejects("WeTypeGlass/1\n月白\n0,1,2\n",
                ThemeFormatException.Reason.INVALID_FORMAT, "legacy v1 wrong count rejected");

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
            ThemeFile.Theme decodedV1 = ThemeFile.decode(new ByteArrayInputStream(ThemeFile.encodeV1("名画" + preset, named)));
            check(decodedV1.settings().equals(named), "named palette v1 " + preset);
        }

        ColorRamp ramp = new ColorRamp(15, new int[]{0, 40, 100}, new int[]{359, 82, 5});
        PhotoTone photo = new PhotoTone(0xffb0c5da, 0xffcac7c5, 0xffe2c8ad);
        ThemeSettings multi = settings.withStyle(true, light.withRamp(ramp));
        ThemeSettings original = multi.withStyle(false, dark.withPhoto(photo)).withMode(GlassStyle.DARK);
        for (ThemeSettings extended : new ThemeSettings[]{multi, original}) {
            byte[] exported = ThemeFile.encode("混色", extended);
            String expected = extended == multi ? "WeTypeGlass/2\n" : "WeTypeGlass/3\n";
            check(new String(exported, StandardCharsets.UTF_8).startsWith(expected), "lossless export version");
            check(Arrays.equals(exported, ThemeFile.encodeRows("混色", extended)), "canonical extension export");
            check(extended.equals(ThemeFile.decode(new ByteArrayInputStream(exported)).settings()),
                    "default export preserves gradient and photo colors");
            check(extended.equals(ThemeSettings.fromStoredPayload(extended.toJson())), "IPC preserves extensions");
            try {
                ThemeFile.encodeV1("混色", extended);
                throw new AssertionError("v1 silently lost gradient data");
            } catch (ThemeFormatException unsupported) {
                check(unsupported.reason == ThemeFormatException.Reason.UNSUPPORTED_VERSION, "v1 extension error");
            }
        }
        check(original.light.ramp.equals(ramp) && original.dark.photo.equals(photo), "mode change preserved colors");
        check(ThemeSettings.tryFromJson(original.toJson().replace("B0C5DA", "0000FF")) == null,
                "invalid color extension must not replace a cached theme");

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

        System.out.println("Passed: ThemeFile v2 JSON, v1 legacy import, version distinction and strict validation");
    }
}
