package io.github.wetypeglass;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 读取旧版应用私有 shared_prefs 目录下的 Android SharedPreferences XML 文件。
 * 启用 LSPosed xposedsharedprefs 后，Context.getSharedPreferences() 会被重定向至 /data/misc/.../prefs/，
 * 通过本读取器可直接访问升级前留存在 getDataDir()/shared_prefs/ 下的 2.5.x 配置与收藏。
 */
final class LegacyPrefsXml {
    private static final long MAX_BYTES = 512L * 1024L;

    private LegacyPrefsXml() {}

    static Map<String, Object> read(File file) {
        if (file == null || !file.isFile() || !file.canRead() || file.length() > MAX_BYTES) {
            return null;
        }
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            parser.setInput(in, StandardCharsets.UTF_8.name());
            Map<String, Object> values = new HashMap<>();
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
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
            return values;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
