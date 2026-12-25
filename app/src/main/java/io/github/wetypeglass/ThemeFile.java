package io.github.wetypeglass;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * A small, stable theme exchange format. It deliberately contains only a
 * display name and the public appearance row, never editor history or device
 * state. Callers own the supplied input stream.
 */
final class ThemeFile {
    private static final String MAGIC = "WeTypeGlass/1";
    private static final int MAX_BYTES = 4096;
    private static final int MAX_NAME = 24;
    // WeTypeGlass/1 freezes the current appearance row. A future IPC extension
    // must explicitly migrate files instead of silently truncating them.
    private static final int VALUE_COUNT = 35;

    record Theme(String name, ThemeSettings settings) { }

    private ThemeFile() { }

    static byte[] encode(String name, ThemeSettings settings) throws IOException {
        String clean = checkedName(name);
        if (settings == null) throw new IOException("Missing theme settings");
        int[] values = settings.encode();
        if (values.length!=VALUE_COUNT) throw new IOException("Unsupported theme layout");
        StringBuilder text = new StringBuilder(MAGIC).append('\n').append(clean).append('\n');
        for (int index = 0; index < values.length; index++) {
            if (index != 0) text.append(',');
            text.append(values[index]);
        }
        byte[] result = (text.append('\n').toString()).getBytes(StandardCharsets.UTF_8);
        if (result.length > MAX_BYTES) throw new IOException("Theme is too large");
        return result;
    }

    static Theme decode(InputStream stream) throws IOException {
        if (stream == null) throw new IOException("Missing theme file");
        byte[] bytes = readBounded(stream);
        String text = utf8(bytes);
        if (text.indexOf('\r') >= 0) {
            text = text.replace("\r\n", "\n");
            if (text.indexOf('\r') >= 0) throw new IOException("Invalid line ending");
        }
        String[] rows = text.split("\n", -1);
        if (rows.length != 4 || !rows[3].isEmpty() || !MAGIC.equals(rows[0]))
            throw new IOException("Invalid theme format");
        String name = checkedName(rows[1]);
        int[] values = parseValues(rows[2]);
        // The internal reader clamps out-of-range values and supplies defaults.
        // Reject every such correction at the file boundary, including a
        // mismatched optics version, unknown flags and non-opaque accents.
        ThemeSettings settings = ThemeSettings.decode(values);
        if (!java.util.Arrays.equals(values,settings.encode())) throw new IOException("Invalid theme settings");
        return new Theme(name, settings);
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
        for (int offset = 0; offset < candidate.length();) {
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
        while (safe.length() > 0 && safe.charAt(safe.length() - 1) == '-') safe.setLength(safe.length() - 1);
        if (safe.length() == 0) safe.append("theme");
        return safe.append(".wtg").toString();
    }

    private static byte[] readBounded(InputStream stream) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[512];
        int count;
        while ((count = stream.read(buffer)) != -1) {
            if (output.size() + count > MAX_BYTES) throw new IOException("Theme is too large");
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
            throw new IOException("Theme is not UTF-8", error);
        }
    }

    private static String checkedName(String name) throws IOException {
        if (name == null || !name.equals(name.trim())) throw new IOException("Invalid theme name");
        if (name.isBlank() || name.length() > MAX_NAME)
            throw new IOException("Theme name is too long");
        for (int offset = 0; offset < name.length();) {
            int point = name.codePointAt(offset);
            offset += Character.charCount(point);
            if (Character.isISOControl(point) || bidiControl(point) || point==0x2028 || point==0x2029
                    || Character.getType(point)==Character.SURROGATE)
                throw new IOException("Theme name contains a control character");
        }
        return name;
    }

    private static boolean bidiControl(int point) {
        return point == 0x200e || point == 0x200f || (point >= 0x202a && point <= 0x202e)
                || (point >= 0x2066 && point <= 0x2069);
    }

    private static int[] parseValues(String row) throws IOException {
        String[] columns = row.split(",", -1);
        if (columns.length != VALUE_COUNT) throw new IOException("Wrong theme value count");
        int[] values = new int[VALUE_COUNT];
        for (int index = 0; index < columns.length; index++) {
            String column = columns[index];
            if (!column.matches("-?(0|[1-9][0-9]*)")) throw new IOException("Invalid theme number");
            try {
                values[index] = Integer.parseInt(column);
            } catch (NumberFormatException error) {
                throw new IOException("Theme number is outside integer range", error);
            }
        }
        return values;
    }
}
