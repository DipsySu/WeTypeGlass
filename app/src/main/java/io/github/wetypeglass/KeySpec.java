package io.github.wetypeglass;

import java.util.List;
import java.util.Locale;

/**
 * 宿主键盘单个可见键帽或顶栏按钮的真实几何与语义分类（坐标系相对于 frame 内容区顶部 origin）。
 * 纯值对象，不依赖 Xposed，供动态探测、键帽查找图生成与单元测试共用。
 */
final class KeySpec {
    static final int KIND_LETTER = 1;
    static final int KIND_MODIFIER = 2;
    static final int KIND_ACTION = 3;
    static final int KIND_TOOL = 4;
    static final int KIND_DELETE = 5;
    static final int KIND_SPACE = 6;
    /** 顶栏真实位图缩略图（如跨设备同步截图小图）原色直通区域，着色器跳过玻璃重着色。 */
    static final int KIND_PASSTHROUGH = 7;

    final int left;
    final int top;
    final int right;
    final int bottom;
    final int kind;
    final String id;
    final boolean pressable;
    final boolean scrolledTool;

    KeySpec(int left, int top, int right, int bottom, int kind, String id, boolean pressable) {
        this(left, top, right, bottom, kind, id, pressable, false);
    }

    KeySpec(int left, int top, int right, int bottom, int kind, String id,
            boolean pressable, boolean scrolledTool) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.kind = kind;
        this.id = id == null ? "" : id;
        this.pressable = pressable;
        this.scrolledTool = scrolledTool;
    }

    int width() {
        return Math.max(0, right - left);
    }

    int height() {
        return Math.max(0, bottom - top);
    }

    /** 按键 ID、宿主 KeyData.type、动作键标记与几何比例归类键帽语义。 */
    static int classifyKey(String rawId, Integer dataType, boolean isAction,
                           int keyWidth, int keyHeight, int keyboardWidth) {
        String id = rawId == null ? "" : rawId.toLowerCase(Locale.ROOT);
        if (isAction || id.equals("enter") || id.equals("action") || id.equals("send")
                || id.equals("done") || id.equals("search") || id.equals("go")
                || id.equals("next") || id.endsWith("_enter") || id.endsWith("_action")) {
            return KIND_ACTION;
        }
        if (id.equals("delete") || id.equals("del") || id.equals("backspace")
                || id.endsWith("_delete") || id.endsWith("_del")) {
            return KIND_DELETE;
        }
        if (id.equals("space") || id.contains("space")
                || (keyboardWidth > 0 && keyWidth >= keyboardWidth * 0.28f && keyHeight > 0
                && keyWidth >= keyHeight * 1.9f)) {
            return KIND_SPACE;
        }
        if (id.contains("shift") || id.contains("caps") || id.contains("symbol")
                || id.contains("sym") || id.contains("num") || id.contains("123")
                || id.contains("switch") || id.contains("lang") || id.contains("cn_en")
                || id.contains("en_cn") || id.contains("emoji") || id.contains("voice")
                || id.contains("return") || id.contains("back") || id.contains("clear")
                || id.contains("left_list") || id.contains("punc_list")
                || id.equals("more") || id.equals("tab") || id.equals("lock")) {
            return KIND_MODIFIER;
        }
        // WeType KeyData.type 通常 0/1 为常规输入键，功能修饰键常用独立类型码；结合 ID 兜底即可。
        if (dataType != null && (dataType == 2 || dataType == 3)) {
            return KIND_MODIFIER;
        }
        return KIND_LETTER;
    }

    /** 计算键帽列表的布局指纹，布局未变时跳过查找图重绘。 */
    static long layoutHash(List<KeySpec> keys, int sheetWidth, int sheetHeight) {
        return layoutHash(keys, sheetWidth, sheetHeight, 0, sheetWidth);
    }

    static long layoutHash(List<KeySpec> keys, int sheetWidth, int sheetHeight, int toolClipL, int toolClipR) {
        long h = 0x9E3779B97F4A7C15L;
        h = mix(h, sheetWidth);
        h = mix(h, sheetHeight);
        h = mix(h, toolClipL);
        h = mix(h, toolClipR);
        h = mix(h, keys == null ? 0 : keys.size());
        if (keys != null) {
            for (int i = 0; i < keys.size(); i++) {
                KeySpec k = keys.get(i);
                h = mix(h, k.left);
                h = mix(h, k.top);
                h = mix(h, k.right);
                h = mix(h, k.bottom);
                h = mix(h, (k.kind << 1) | (k.scrolledTool ? 1 : 0));
            }
        }
        return h;
    }

    private static long mix(long h, int v) {
        h ^= (v & 0xFFFFFFFFL);
        h *= 0xBF58476D1CE4E5B9L;
        return h ^ (h >>> 31);
    }
}
