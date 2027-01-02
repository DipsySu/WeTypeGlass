package io.github.wetypeglass;

import java.util.Collections;
import java.util.List;

/** 纯 JVM 测试：主题收藏库 v2 序列化往返以及未来/无法识别收藏条目的原文保留。 */
public final class ThemeLibraryTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        ThemeSettings first = CuratedThemes.ALL.get(3).settings(); // 晚霞
        ThemeSettings second = CuratedThemes.ALL.get(4).settings(); // 深海

        // 1. 正常条目序列化往返
        String futureRaw = "{\"name\":\"未来主题\",\"theme\":\"{\\\"v\\\":99,\\\"mode\\\":0,\\\"extra\\\":123}\"}";
        String mixed = "["
                + "{\"name\":\"我的晚霞\",\"theme\":" + quote(first.toJson()) + "},"
                + futureRaw + ","
                + "{\"name\":\"深海\",\"theme\":" + quote(second.toJson()) + "}"
                + "]";
        List<ThemeLibrary.Stored> parsed = ThemeLibrary.parseStored(mixed);
        check(parsed.size() == 3, "all 3 items kept in storage");
        check(parsed.get(0).entry != null && "我的晚霞".equals(parsed.get(0).entry.name)
                && first.equals(parsed.get(0).entry.settings), "item 0 decoded");
        check(parsed.get(1).entry == null && futureRaw.equals(parsed.get(1).rawJson), "future item preserved verbatim");
        check(parsed.get(2).entry != null && "深海".equals(parsed.get(2).entry.name)
                && second.equals(parsed.get(2).entry.settings), "item 2 decoded");

        // 2. 调换可识别条目顺序后重新序列化，未知/更高版本条目必须原样保留
        Collections.swap(parsed, 0, 2);
        String resaved = ThemeLibrary.encodeStored(parsed);
        check(resaved.contains(futureRaw), "future item survives reorder without turning into DEFAULT");
        List<ThemeLibrary.Stored> afterSwap = ThemeLibrary.parseStored(resaved);
        check(afterSwap.size() == 3
                && "深海".equals(afterSwap.get(0).entry.name)
                && afterSwap.get(1).entry == null
                && futureRaw.equals(afterSwap.get(1).rawJson)
                && "我的晚霞".equals(afterSwap.get(2).entry.name), "reordered items and preserved future entry");

        // 3. 含多色节点与原调取色的 v2 收藏往返及不兼容扩展原文保留
        ThemeSettings extended = new ThemeSettings(GlassStyle.LIGHT,
                first.light.withRamp(new ColorRamp(35, new int[]{0, 50, 100}, new int[]{200, 260, 320})),
                second.dark.withPhoto(new PhotoTone(0xffb0c5da, 0xffcac7c5, 0xffe2c8ad)), true);
        String after = ThemeLibrary.encodeStored(Collections.singletonList(
                new ThemeLibrary.Stored(new ThemeLibrary.Entry("原调", extended), null)));
        check(extended.equals(ThemeLibrary.parseStored(after).get(0).entry.settings), "extended v2 favorite");
        String unknownColors = after.replace("2|35,", "99|35,");
        check(ThemeLibrary.parseStored(unknownColors).get(0).entry == null
                        && unknownColors.equals(ThemeLibrary.encodeStored(ThemeLibrary.parseStored(unknownColors))),
                "unsupported color extension survives library edits verbatim");

        System.out.println("Passed: ThemeLibrary v2 round trip and unrecognized entry preservation");
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder();
        ThemeCodec.appendString(sb, s);
        return sb.toString();
    }
}
