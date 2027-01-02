package io.github.wetypeglass;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 零依赖的具名 JSON 编解码器，统一服务于本地设置、IPC、收藏与 .wtg 主题文件。
 * 消除 35 长度 int[] 位置编码耦合，同时可在无 Android 环境的纯 JVM 单测中直接运行。
 */
final class ThemeCodec {
    static final int SCHEMA_VERSION = 2;

    private ThemeCodec() {}

    static String encodeTheme(ThemeSettings settings) {
        ThemeSettings s = settings == null ? ThemeSettings.DEFAULT : settings;
        StringBuilder out = new StringBuilder(384);
        appendTheme(out, s);
        return out.toString();
    }

    static void appendTheme(StringBuilder out, ThemeSettings s) {
        out.append("{\"v\":").append(SCHEMA_VERSION)
                .append(",\"mode\":").append(s.mode)
                .append(",\"press\":").append(s.press)
                .append(",\"light\":");
        appendStyle(out, s.light);
        out.append(",\"dark\":");
        appendStyle(out, s.dark);
        String ramps = ThemeRamps.encode(s);
        if (ramps != null) {
            out.append(",\"ramps_v1\":");
            appendString(out, ramps);
        }
        out.append('}');
    }

    private static void appendStyle(StringBuilder out, GlassStyle s) {
        out.append("{\"transparency\":").append(s.transparency)
                .append(",\"blur\":").append(s.blur)
                .append(",\"roundness\":").append(s.roundness)
                .append(",\"shine\":").append(s.shine)
                .append(",\"accent\":").append(s.accent)
                .append(",\"gradient\":").append(s.gradient)
                .append(",\"strength\":").append(s.strength)
                .append(",\"hue1\":").append(s.hue1)
                .append(",\"hue2\":").append(s.hue2)
                .append(",\"gravity\":").append(s.gravity)
                .append(",\"optics\":");
        appendOptics(out, s.optics);
        out.append('}');
    }

    private static void appendOptics(StringBuilder out, Optics o) {
        out.append("{\"x\":").append(o.x())
                .append(",\"y\":").append(o.y())
                .append(",\"pose\":").append(o.pose())
                .append(",\"shape\":").append(o.shape())
                .append(",\"finish\":").append(o.finish())
                .append(",\"cycle\":").append(o.cycle())
                .append('}');
    }

    /** 宽松解码；解码失败或版本不受支持时返回 null，便于 IPC/收藏区分失败与用户选定的默认主题。 */
    static ThemeSettings tryDecodeTheme(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            Map<String, Object> root = parseObject(json);
            if (!(root.get("v") instanceof Integer)
                    || !(root.get("light") instanceof Map<?, ?>)
                    || !(root.get("dark") instanceof Map<?, ?>)) {
                return null;
            }
            return decodeThemeObject(root, false);
        } catch (ThemeFormatException ignored) {
            return null;
        }
    }

    static ThemeSettings decodeTheme(String json) {
        ThemeSettings decoded = tryDecodeTheme(json);
        return decoded != null ? decoded : ThemeSettings.DEFAULT;
    }

    static ThemeSettings decodeThemeStrict(Map<String, Object> root) throws ThemeFormatException {
        return decodeThemeObject(root, true);
    }

    private static ThemeSettings decodeThemeObject(Map<String, Object> root, boolean strict)
            throws ThemeFormatException {
        int version = requireInt(root, "v", SCHEMA_VERSION, strict);
        if (version > SCHEMA_VERSION) {
            throw new ThemeFormatException(ThemeFormatException.Reason.UNSUPPORTED_VERSION,
                    "Theme schema version " + version + " is newer than supported " + SCHEMA_VERSION);
        }
        if (version < 1 || (strict && version != SCHEMA_VERSION)) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unsupported schema version");
        }
        int mode = requireInt(root, "mode", GlassStyle.AUTO, strict);
        boolean press = requireBool(root, "press", true, strict);
        GlassStyle light = decodeStyle(requireObject(root, "light", strict), mode, strict);
        GlassStyle dark = decodeStyle(requireObject(root, "dark", strict), mode, strict);
        ThemeSettings result = new ThemeSettings(mode, light, dark, press);
        if (strict && (result.mode != mode || !matchesStyle(result.light, root, "light")
                || !matchesStyle(result.dark, root, "dark"))) {
            throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Theme value out of range");
        }
        if (root.containsKey("ramps_v1")) {
            if (!(root.get("ramps_v1") instanceof String ramps)) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid gradient data");
            }
            try {
                return ThemeRamps.attach(result, ramps);
            } catch (IllegalArgumentException error) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid gradient data", error);
            }
        }
        return result;
    }

    private static boolean matchesStyle(GlassStyle style, Map<String, Object> root, String key) {
        @SuppressWarnings("unchecked")
        Map<String, Object> raw = (Map<String, Object>) root.get(key);
        if (raw == null) return false;
        @SuppressWarnings("unchecked")
        Map<String, Object> opt = (Map<String, Object>) raw.get("optics");
        if (opt == null) return false;
        return intEquals(raw.get("transparency"), style.transparency)
                && intEquals(raw.get("blur"), style.blur)
                && intEquals(raw.get("roundness"), style.roundness)
                && intEquals(raw.get("shine"), style.shine)
                && intEquals(raw.get("accent"), style.accent)
                && intEquals(raw.get("gradient"), style.gradient)
                && intEquals(raw.get("strength"), style.strength)
                && intEquals(raw.get("hue1"), style.hue1)
                && intEquals(raw.get("hue2"), style.hue2)
                && intEquals(opt.get("x"), style.optics.x())
                && intEquals(opt.get("y"), style.optics.y())
                && intEquals(opt.get("pose"), style.optics.pose())
                && intEquals(opt.get("shape"), style.optics.shape())
                && intEquals(opt.get("finish"), style.optics.finish())
                && intEquals(opt.get("cycle"), style.optics.cycle());
    }

    private static boolean intEquals(Object obj, int expected) {
        return obj instanceof Integer n && n == expected;
    }

    private static GlassStyle decodeStyle(Map<String, Object> obj, int mode, boolean strict)
            throws ThemeFormatException {
        if (obj == null) return GlassStyle.DEFAULT;
        GlassStyle d = GlassStyle.DEFAULT;
        int transparency = requireInt(obj, "transparency", d.transparency, strict);
        int blur = requireInt(obj, "blur", d.blur, strict);
        int roundness = requireInt(obj, "roundness", d.roundness, strict);
        int shine = requireInt(obj, "shine", d.shine, strict);
        int accent = requireInt(obj, "accent", d.accent, strict);
        int gradient = requireInt(obj, "gradient", d.gradient, strict);
        int strength = requireInt(obj, "strength", d.strength, strict);
        int hue1 = requireInt(obj, "hue1", d.hue1, strict);
        int hue2 = requireInt(obj, "hue2", d.hue2, strict);
        boolean gravity = requireBool(obj, "gravity", false, strict);
        Map<String, Object> optObj = requireObject(obj, "optics", strict);
        Optics optics = decodeOptics(optObj, strict);
        return new GlassStyle(mode, transparency, blur, roundness, shine, accent,
                gradient, strength, hue1, hue2, gravity, optics);
    }

    private static Optics decodeOptics(Map<String, Object> obj, boolean strict) throws ThemeFormatException {
        if (obj == null) return Optics.DEFAULT;
        int x = requireInt(obj, "x", 0, strict);
        int y = requireInt(obj, "y", 0, strict);
        int pose = requireInt(obj, "pose", Optics.DEFAULT_POSE, strict);
        int shape = requireInt(obj, "shape", 0, strict);
        int finish = requireInt(obj, "finish", 0, strict);
        int cycle = requireInt(obj, "cycle", DayCycle.OFF, strict);
        return new Optics(x, y, pose, shape, finish, cycle);
    }

    static void appendString(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (ch < 0x20) out.append(String.format("\\u%04x", (int) ch));
                    else out.append(ch);
                }
            }
        }
        out.append('"');
    }

    static Map<String, Object> parseObject(String json) throws ThemeFormatException {
        Parser parser = new Parser(json);
        Map<String, Object> result = parser.readObject();
        parser.skipWhitespace();
        if (!parser.eof()) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Trailing JSON content");
        }
        return result;
    }

    /** 将顶层 JSON 数组切分为逐个元素的原始文本片段，便于保留无法识别的未来条目原文。 */
    static List<String> splitJsonArrayElements(String json) throws ThemeFormatException {
        if (json == null) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Null JSON array");
        }
        Parser parser = new Parser(json);
        List<String> elements = parser.readRawArrayElements();
        parser.skipWhitespace();
        if (!parser.eof()) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Trailing JSON content");
        }
        return elements;
    }

    private static int requireInt(Map<String, Object> map, String key, int fallback, boolean strict)
            throws ThemeFormatException {
        Object value = map.get(key);
        if (value instanceof Integer n) return n;
        if (strict) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing integer: " + key);
        }
        return fallback;
    }

    private static boolean requireBool(Map<String, Object> map, String key, boolean fallback, boolean strict)
            throws ThemeFormatException {
        Object value = map.get(key);
        if (value instanceof Boolean b) return b;
        if (strict) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing boolean: " + key);
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> requireObject(Map<String, Object> map, String key, boolean strict)
            throws ThemeFormatException {
        Object value = map.get(key);
        if (value instanceof Map<?, ?> m) return (Map<String, Object>) m;
        if (strict) {
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Missing object: " + key);
        }
        return null;
    }

    private static final class Parser {
        private static final int MAX_DEPTH = 12;
        private final String src;
        private int pos;
        private int depth;

        Parser(String src) {
            this.src = src;
        }

        boolean eof() {
            return pos >= src.length();
        }

        void skipWhitespace() {
            while (pos < src.length()) {
                char ch = src.charAt(pos);
                if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') pos++;
                else break;
            }
        }

        List<String> readRawArrayElements() throws ThemeFormatException {
            skipWhitespace();
            expect('[');
            List<String> items = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return items;
            }
            while (true) {
                skipWhitespace();
                int start = pos;
                skipValue();
                items.add(src.substring(start, pos).trim());
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                } else if (peek(']')) {
                    pos++;
                    return items;
                } else {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Expected ',' or ']'");
                }
            }
        }

        private void skipValue() throws ThemeFormatException {
            if (++depth > MAX_DEPTH) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "JSON nesting too deep");
            }
            try {
                skipWhitespace();
                if (eof()) {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unexpected EOF");
                }
                char ch = src.charAt(pos);
                if (ch == '{') {
                    pos++;
                    skipWhitespace();
                    if (peek('}')) {
                        pos++;
                        return;
                    }
                    while (true) {
                        skipWhitespace();
                        readString();
                        skipWhitespace();
                        expect(':');
                        skipValue();
                        skipWhitespace();
                        if (peek(',')) pos++;
                        else if (peek('}')) {
                            pos++;
                            return;
                        } else {
                            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT,
                                    "Expected ',' or '}'");
                        }
                    }
                } else if (ch == '[') {
                    pos++;
                    skipWhitespace();
                    if (peek(']')) {
                        pos++;
                        return;
                    }
                    while (true) {
                        skipValue();
                        skipWhitespace();
                        if (peek(',')) pos++;
                        else if (peek(']')) {
                            pos++;
                            return;
                        } else {
                            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT,
                                    "Expected ',' or ']'");
                        }
                    }
                } else if (ch == '"') {
                    readString();
                } else if (ch == 't' && src.startsWith("true", pos)) {
                    pos += 4;
                } else if (ch == 'f' && src.startsWith("false", pos)) {
                    pos += 5;
                } else if (ch == 'n' && src.startsWith("null", pos)) {
                    pos += 4;
                } else if (ch == '-' || (ch >= '0' && ch <= '9')) {
                    skipNumber();
                } else {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unsupported JSON value");
                }
            } finally {
                depth--;
            }
        }

        private void skipNumber() throws ThemeFormatException {
            if (peek('-')) pos++;
            if (eof()) throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid number");
            char first = src.charAt(pos);
            if (first == '0') {
                pos++;
            } else if (first >= '1' && first <= '9') {
                while (!eof() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') pos++;
            } else {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid number");
            }
            if (peek('.')) {
                pos++;
                if (eof() || src.charAt(pos) < '0' || src.charAt(pos) > '9') {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid fraction");
                }
                while (!eof() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') pos++;
            }
            if (peek('e') || peek('E')) {
                pos++;
                if (peek('+') || peek('-')) pos++;
                if (eof() || src.charAt(pos) < '0' || src.charAt(pos) > '9') {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid exponent");
                }
                while (!eof() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') pos++;
            }
        }

        Map<String, Object> readObject() throws ThemeFormatException {
            if (++depth > MAX_DEPTH) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "JSON nesting too deep");
            }
            skipWhitespace();
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                depth--;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = readString();
                skipWhitespace();
                expect(':');
                skipWhitespace();
                Object value = readValue();
                if (map.put(key, value) != null) {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Duplicate key: " + key);
                }
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                } else if (peek('}')) {
                    pos++;
                    depth--;
                    return map;
                } else {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Expected ',' or '}'");
                }
            }
        }

        List<Object> readArray() throws ThemeFormatException {
            if (++depth > MAX_DEPTH) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "JSON nesting too deep");
            }
            skipWhitespace();
            expect('[');
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                pos++;
                depth--;
                return list;
            }
            while (true) {
                skipWhitespace();
                list.add(readValue());
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                } else if (peek(']')) {
                    pos++;
                    depth--;
                    return list;
                } else {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Expected ',' or ']'");
                }
            }
        }

        private Object readValue() throws ThemeFormatException {
            if (eof()) throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unexpected EOF");
            char ch = src.charAt(pos);
            if (ch == '{') return readObject();
            if (ch == '[') return readArray();
            if (ch == '"') return readString();
            if (ch == 't' && src.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (ch == 'f' && src.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            if (ch == '-' || (ch >= '0' && ch <= '9')) return readInt();
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unsupported JSON value");
        }

        private String readString() throws ThemeFormatException {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char ch = src.charAt(pos++);
                if (ch == '"') return sb.toString();
                if (ch < 0x20) {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unescaped control char");
                }
                if (ch == '\\') {
                    if (eof()) throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Bad escape");
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > src.length()) {
                                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Bad unicode");
                            }
                            try {
                                sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
                            } catch (NumberFormatException e) {
                                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Bad hex", e);
                            }
                            pos += 4;
                        }
                        default -> throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT,
                                "Unknown escape");
                    }
                } else {
                    sb.append(ch);
                }
            }
            throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Unterminated string");
        }

        private Integer readInt() throws ThemeFormatException {
            int start = pos;
            if (peek('-')) pos++;
            if (eof()) throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid number");
            char first = src.charAt(pos);
            if (first == '0') {
                pos++;
                if (!eof() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
                    throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Leading zero");
                }
            } else if (first >= '1' && first <= '9') {
                while (!eof() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') pos++;
            } else {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Invalid number");
            }
            try {
                return Integer.parseInt(src.substring(start, pos));
            } catch (NumberFormatException e) {
                throw new ThemeFormatException(ThemeFormatException.Reason.OUT_OF_RANGE, "Integer overflow", e);
            }
        }

        private void expect(char expected) throws ThemeFormatException {
            if (eof() || src.charAt(pos) != expected) {
                throw new ThemeFormatException(ThemeFormatException.Reason.INVALID_FORMAT, "Expected '" + expected + "'");
            }
            pos++;
        }

        private boolean peek(char expected) {
            return !eof() && src.charAt(pos) == expected;
        }
    }
}
