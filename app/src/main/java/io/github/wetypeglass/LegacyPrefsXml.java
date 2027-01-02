package io.github.wetypeglass;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/**
 * 读取旧版应用私有 shared_prefs 目录下的 Android SharedPreferences XML 文件。
 * 启用 LSPosed xposedsharedprefs 后，Context.getSharedPreferences() 会被重定向至 /data/misc/.../prefs/，
 * 通过本读取器可直接访问升级前留存在 getDataDir()/shared_prefs/ 下的 2.5.x 配置与收藏。
 */
final class LegacyPrefsXml {
    private static final int MAX_BYTES = 512 * 1024;
    // 4,102 条旧版收藏样本转成 v2 后约 2.2 MiB。普通设置沿用原来的上限。
    static final int LIBRARY_MAX_BYTES = 4 * 1024 * 1024;

    static final class TooLarge extends IOException {}

    private LegacyPrefsXml() {}

    static Map<String, Object> read(File file) {
        try {
            return file == null ? null : read(file, MAX_BYTES);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    /** 只有确认文件不存在时才返回 null。读取失败不能触发对更旧收藏库的回退。 */
    static Map<String, Object> readLibrary(File file) throws IOException {
        return read(file, LIBRARY_MAX_BYTES);
    }

    private static Map<String, Object> read(File file, int limit) throws IOException {
        if (Files.notExists(file.toPath())) return null;
        if (!file.isFile()) throw new IOException("Not a preferences file");
        byte[] bytes;
        try (FileInputStream in = new FileInputStream(file)) {
            long length = in.getChannel().size();
            if (length > limit) throw new TooLarge();
            // 只读取已检查的字节数。如果文件在读取时伸缩，留待下次重试。
            bytes = new byte[(int) length];
            new DataInputStream(in).readFully(bytes);
            if (in.read() != -1) throw new IOException("Preferences changed during read");
        }
        try (ByteArrayInputStream in = new ByteArrayInputStream(bytes)) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            parser.setInput(in, StandardCharsets.UTF_8.name());
            Map<String, Object> values = new HashMap<>();
            boolean hasRoot = false;
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    if (!hasRoot) {
                        if (!"map".equals(tag)) throw new IOException("Invalid preferences root");
                        hasRoot = true;
                    }
                    String name = parser.getAttributeValue(null, "name");
                    if (name != null) {
                        if ("int".equals(tag)) {
                            String raw = parser.getAttributeValue(null, "value");
                            if (raw != null) {
                                try {
                                    values.put(name, Integer.parseInt(raw));
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        } else if ("boolean".equals(tag)) {
                            String raw = parser.getAttributeValue(null, "value");
                            if (raw != null) {
                                values.put(name, Boolean.parseBoolean(raw));
                            }
                        } else if ("string".equals(tag)) {
                            values.put(name, parser.nextText());
                        }
                    }
                }
                event = parser.next();
            }
            if (!hasRoot) throw new IOException("Empty preferences XML");
            return values;
        } catch (Exception error) {
            throw new IOException("Invalid preferences XML", error);
        }
    }
}
