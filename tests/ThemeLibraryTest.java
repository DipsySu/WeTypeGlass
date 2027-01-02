package io.github.wetypeglass;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 纯 JVM 测试：2.5.x 收藏库迁移（保名保序）以及未来/无法识别收藏条目的原文保留。 */
public final class ThemeLibraryTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static String intArrayJson(int[] values) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(values[i]);
        }
        return sb.append(']').toString();
    }

    public static void main(String[] args) {
        ThemeSettings first = CuratedThemes.ALL.get(3).settings(); // 晚霞
        ThemeSettings second = CuratedThemes.ALL.get(4).settings(); // 深海

        // 1. 模拟 2.5.0 theme-library-v1 收藏数据（含 35 位完整版与 20 位更早旧版 + 一条损坏条目）
        int[] v20 = Arrays.copyOf(second.encode(), ThemeSettings.LEGACY_SIZE);
        String legacyJson = "["
                + "{\"name\":\"我的晚霞\",\"settings\":" + intArrayJson(first.encode()) + "},"
                + "{\"name\":\"损坏条目\",\"settings\":[1,2,3]},"
                + "{\"name\":\"旧版深海\",\"settings\":" + intArrayJson(v20) + "}"
                + "]";

        List<ThemeLibrary.Stored> migrated = ThemeLibrary.parseLegacy(legacyJson);
        check(migrated.size() == 2, "migrated 2 valid entries");
        check("我的晚霞".equals(migrated.get(0).entry.name), "first name preserved");
        check(first.equals(migrated.get(0).entry.settings), "first settings preserved");
        check("旧版深海".equals(migrated.get(1).entry.name), "second name and order preserved");
        check(ThemeSettings.decode(v20).equals(migrated.get(1).entry.settings), "legacy 20-int settings decoded");

        // 2. 迁移后落盘再读取应完全一致
        String encodedV2 = ThemeLibrary.encodeStored(migrated);
        List<ThemeLibrary.Stored> reread = ThemeLibrary.parseStored(encodedV2);
        check(reread.size() == 2
                && "我的晚霞".equals(reread.get(0).entry.name)
                && first.equals(reread.get(0).entry.settings)
                && "旧版深海".equals(reread.get(1).entry.name), "v2 round trip");

        // 3. 混入未来版本（v=99）与结构未知条目时，调序或重编其他条目绝不覆写为 DEFAULT 也不丢失原文
        String futureRaw = "{\"name\":\"未来主题\",\"theme\":\"{\\\"v\\\":99,\\\"mode\\\":0,\\\"extra\\\":123}\"}";
        String mixed = "["
                + "{\"name\":\"我的晚霞\",\"theme\":" + quote(first.toJson()) + "},"
                + futureRaw + ","
                + "{\"name\":\"深海\",\"theme\":" + quote(second.toJson()) + "}"
                + "]";
        check(ThemeLibrary.isStoredArray(" [ ] "), "empty v2 library takes precedence over stale v1");
        check(ThemeLibrary.isStoredArray(mixed), "v2 with unknown entries is still a valid library");
        check(!ThemeLibrary.isStoredArray("[broken") && !ThemeLibrary.isStoredArray("[] trailing")
                && !ThemeLibrary.isStoredArray("{}"), "invalid v2 still permits legacy migration");
        List<ThemeLibrary.Stored> parsed = ThemeLibrary.parseStored(mixed);
        check(parsed.size() == 3, "all 3 items kept in storage");
        check(parsed.get(0).entry != null && "我的晚霞".equals(parsed.get(0).entry.name), "item 0 decoded");
        check(parsed.get(1).entry == null && futureRaw.equals(parsed.get(1).rawJson), "future item preserved verbatim");
        check(parsed.get(2).entry != null && "深海".equals(parsed.get(2).entry.name), "item 2 decoded");

        // 调换两条可识别条目的顺序后重新序列化，未来条目必须原样留在文件中
        Collections.swap(parsed, 0, 2);
        String resaved = ThemeLibrary.encodeStored(parsed);
        check(resaved.contains(futureRaw), "future item survives reorder without turning into DEFAULT");
        List<ThemeLibrary.Stored> afterSwap = ThemeLibrary.parseStored(resaved);
        check(afterSwap.size() == 3
                && "深海".equals(afterSwap.get(0).entry.name)
                && afterSwap.get(1).entry == null
                && futureRaw.equals(afterSwap.get(1).rawJson)
                && "我的晚霞".equals(afterSwap.get(2).entry.name), "reordered items and preserved future entry");

        ThemeSettings extended = new ThemeSettings(GlassStyle.LIGHT,
                first.light.withRamp(new ColorRamp(35, new int[]{0, 50, 100}, new int[]{200, 260, 320})),
                second.dark.withPhoto(new PhotoTone(0xffb0c5da, 0xffcac7c5, 0xffe2c8ad)), true);
        String before = "[{\"name\":\"原调\",\"settings\":" + intArrayJson(extended.encode())
                + ",\"ramps_v1\":" + quote(ThemeRamps.encode(extended)) + "}]";
        List<ThemeLibrary.Stored> migratedColors = ThemeLibrary.parseLegacy(before);
        check(migratedColors.size() == 1 && extended.equals(migratedColors.get(0).entry.settings),
                "legacy favorite preserves both custom colors");
        String after = ThemeLibrary.encodeStored(migratedColors);
        check(extended.equals(ThemeLibrary.parseStored(after).get(0).entry.settings), "extended v2 favorite");
        check(ThemeLibrary.parseLegacy(before.replace("B0C5DA", "0000FF")).get(0).entry.settings
                        .equals(ThemeSettings.decode(extended.encode())),
                "damaged legacy companion preserves base settings");
        String unknownColors = after.replace("2|35,", "99|35,");
        check(ThemeLibrary.parseStored(unknownColors).get(0).entry == null
                        && unknownColors.equals(ThemeLibrary.encodeStored(ThemeLibrary.parseStored(unknownColors))),
                "unsupported color extension survives library edits verbatim");

        System.out.println("Passed: ThemeLibrary legacy v1 migration and unrecognized entry preservation");
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder();
        ThemeCodec.appendString(sb, s);
        return sb.toString();
    }
}
