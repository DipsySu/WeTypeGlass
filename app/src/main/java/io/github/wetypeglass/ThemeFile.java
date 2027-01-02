package io.github.wetypeglass;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

/**
 * 便携式 .wtg 主题文件编解码：
 * - 导出采用 v2 具名 UTF-8 JSON 格式；
 * - 导入同时支持 v2 JSON 与旧版 WeTypeGlass/1 只读导入，均执行严格边界校验。
 */
final class ThemeFile {
    static final String FORMAT = "WeTypeGlass";
    static final int VERSION = ThemeCodec.SCHEMA_VERSION;
    private static final String V1_PREFIX = "WeTypeGlass/";
    private static final String V1_MAGIC = "WeTypeGlass/1";
    private static final int V1_MAX_BYTES = 4096;
    private static final int V1_VALUE_COUNT = ThemeSettings.SIZE;
    private static final int MAX_BYTES = 8192;
    private static final int MAX_NAME = 24;

    record Theme(String name, ThemeSettings settings) {}

    private ThemeFile() {}

    static byte[] encode(String name, ThemeSettings settings) throws IOException {
        String clean = checkedName(name);
        if (settings == null) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing theme settings");
        }
        StringBuilder out = new StringBuilder(512);
        out.append("{\"format\":");
        ThemeCodec.appendString(out, FORMAT);
        out.append(",\"version\":").append(VERSION)
                .append(",\"name\":");
        ThemeCodec.appendString(out, clean);
        out.append(",\"theme\":");
        ThemeCodec.appendTheme(out, settings);
        out.append("}\n");
        byte[] result = out.toString().getBytes(StandardCharsets.UTF_8);
        if (result.length > MAX_BYTES) {
            throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Theme file too large");
        }
        return result;
    }

    /** 供测试和画廊校验使用的旧版 WeTypeGlass/1 规范编码。 */
    static byte[] encodeV1(String name, ThemeSettings settings) throws IOException {
        String clean = checkedName(name);
        if (settings == null) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing theme settings");
        }
        int[] values = settings.encode();
        if (values.length != V1_VALUE_COUNT) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unsupported v1 layout");
        }
        StringBuilder text = new StringBuilder(V1_MAGIC).append('\n').append(clean).append('\n');
        for (int index = 0; index < values.length; index++) {
            if (index != 0) text.append(',');
            text.append(values[index]);
        }
        byte[] result = text.append('\n').toString().getBytes(StandardCharsets.UTF_8);
        if (result.length > V1_MAX_BYTES) {
            throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Theme file too large");
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    static Theme decode(InputStream stream) throws IOException {
        if (stream == null) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing theme stream");
        }
        byte[] bytes = readBounded(stream);
        String text = utf8(bytes);
        if (text.startsWith(V1_PREFIX)) {
            return decodeV1(bytes.length, text);
        }
        Map<String, Object> root = ThemeCodec.parseObject(text);
        if (!FORMAT.equals(root.get("format"))) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unknown theme format");
        }
        Object verObj = root.get("version");
        if (!(verObj instanceof Integer version)) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing theme version");
        }
        if (version > VERSION) {
            throw new ThemeFormatException(ThemeFormatException.Reason.UNSUPPORTED_VERSION,
                    "Theme file version " + version + " requires a newer WeTypeGlass");
        }
        if (version != VERSION) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unsupported theme version");
        }
        Object nameObj = root.get("name");
        if (!(nameObj instanceof String rawName)) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing theme name");
        }
        String name = checkedName(rawName);
        Object themeObj = root.get("theme");
        if (!(themeObj instanceof Map<?, ?> themeMap)) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing theme payload");
        }
        ThemeSettings settings = ThemeCodec.decodeThemeStrict((Map<String, Object>) themeMap);
        return new Theme(name, settings);
    }

    private static Theme decodeV1(int byteLength, String text) throws IOException {
        if (byteLength > V1_MAX_BYTES) {
            throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Legacy theme file too large");
        }
        if (text.indexOf('\r') >= 0) {
            text = text.replace("\r\n", "\n");
            if (text.indexOf('\r') >= 0) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid line ending");
            }
        }
        String[] rows = text.split("\n", -1);
        if (rows.length != 4 || !rows[3].isEmpty()) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid legacy theme format");
        }
        if (!V1_MAGIC.equals(rows[0])) {
            String suffix = rows[0].substring(V1_PREFIX.length());
            if (suffix.matches("[1-9][0-9]*")) {
                try {
                    if (Integer.parseInt(suffix) > 1) {
                        throw new ThemeFormatException(ThemeFormatException.Reason.UNSUPPORTED_VERSION,
                                "Unsupported legacy theme version " + suffix);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid legacy theme header");
        }
        String name = checkedName(rows[1]);
        int[] values = parseV1Values(rows[2]);
        ThemeSettings settings = ThemeSettings.decode(values);
        if (!Arrays.equals(values, settings.encode())) {
            throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Invalid legacy theme settings");
        }
        return new Theme(name, settings);
    }

    private static int[] parseV1Values(String row) throws IOException {
        String[] columns = row.split(",", -1);
        if (columns.length != V1_VALUE_COUNT) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Wrong legacy value count");
        }
        int[] values = new int[V1_VALUE_COUNT];
        for (int index = 0; index < columns.length; index++) {
            String column = columns[index];
            if (!column.matches("-?(0|[1-9][0-9]*)")) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid legacy number");
            }
            try {
                values[index] = Integer.parseInt(column);
            } catch (NumberFormatException error) {
                throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Legacy number overflow", error);
            }
        }
        return values;
    }

    static String fileName(String name) {
        String candidate;
        try {
            candidate = checkedName(name);
        } catch (IOException ignored) {
            candidate = "theme";
        }
        StringBuilder safe = new StringBuilder();
        boolean dash = false;
        for (int offset = 0; offset < candidate.length(); ) {
            int point = candidate.codePointAt(offset);
            offset += Character.charCount(point);
            if (Character.isLetterOrDigit(point)) {
                safe.appendCodePoint(point);
                dash = false;
            } else if (!dash) {
                safe.append('-');
                dash = true;
            }
        }
        while (safe.length() > 0 && safe.charAt(safe.length() - 1) == '-') {
            safe.setLength(safe.length() - 1);
        }
        if (safe.length() == 0) safe.append("theme");
        return safe.append(".wtg").toString();
    }

    private static byte[] readBounded(InputStream stream) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[512];
        int count;
        while ((count = stream.read(buffer)) != -1) {
            if (output.size() + count > MAX_BYTES) {
                throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Theme file too large");
            }
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private static String utf8(byte[] bytes) throws IOException {
        try {
            CharBuffer decoded = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return decoded.toString();
        } catch (CharacterCodingException error) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Theme is not UTF-8", error);
        }
    }

    private static String checkedName(String name) throws IOException {
        if (name == null || !name.equals(name.trim())) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid theme name");
        }
        if (name.isBlank() || name.length() > MAX_NAME) {
            throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Theme name length invalid");
        }
        for (int offset = 0; offset < name.length(); ) {
            int point = name.codePointAt(offset);
            offset += Character.charCount(point);
            if (Character.isISOControl(point) || bidiControl(point) || point == 0x2028 || point == 0x2029
                    || Character.getType(point) == Character.SURROGATE) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT,
                        "Theme name contains control character");
            }
        }
        return name;
    }

    private static boolean bidiControl(int point) {
        return point == 0x200e || point == 0x200f || (point >= 0x202a && point <= 0x202e)
                || (point >= 0x2066 && point <= 0x2069);
    }
}
