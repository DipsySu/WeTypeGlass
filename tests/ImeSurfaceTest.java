package io.github.wetypeglass;

/** 纯 JVM 测试：验证富媒体面板类名识别边界，避免误伤标准按键面板。 */
public final class ImeSurfaceTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        check(ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.keyboard.selfdraw.S11EmojiKeyboard"),
                "emoji keyboard recognized");
        check(ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.sticker.m"),
                "sticker panel recognized");
        check(ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.handwrite.ImeHandWriteKeyboardView"),
                "handwrite panel recognized");
        check(ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.clipboard.ClipBoardPanel"),
                "clipboard panel recognized");
        check(ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.keyboard.S33ImagePreviewKeyboard"),
                "synced screenshot image preview keyboard recognized");
        check(ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.photo.PhotoPickerView"),
                "photo picker recognized");
        check(ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.media.VideoPreviewPanel"),
                "video preview recognized");
        check(!ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.keyboard.selfdraw.S2ChineseQwertyKeyboard"),
                "qwerty must not be rich media");
        check(!ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.keyboard.selfdraw.S3EnglishQwertyKeyboard"),
                "english qwerty must not be rich media");
        check(!ImeSurface.isRichMediaClass("com.tencent.wetype.plugin.hld.keyboard.S10SettingsKeyboard"),
                "settings panel must not be rich media");
        check(!ImeSurface.isRichMediaClass("android.widget.FrameLayout"),
                "android framework view ignored");
        check(!ImeSurface.isRichMediaClass(null), "null ignored");
        String prefix = "com.tencent.wetype.plugin.hld.keyboard.";
        for (String panel : new String[]{"selfdraw.HandWriteKeyboard", "selfdraw.HandWriteFullScreenKeyboard",
                "selfdraw.S28HandwriteT26Keyboard", "S28HandwriteT26Keyboard"}) {
            check(!ImeSurface.isRichMediaClass(prefix + panel, true), "verified key sheet: " + panel);
            check(ImeSurface.isRichMediaClass(prefix + panel, false), "unknown host: " + panel);
        }
        check(ImeSurface.isRichMediaClass(prefix + "selfdraw.HandWriteKeyboardOther", true),
                "unrecognised handwriting keyboard still isolated");
        check(ImeSurface.isRichMediaClass(prefix + "selfdraw.S11EmojiKeyboard", true),
                "emoji still isolated on verified host");
        System.out.println("Passed: ImeSurface rich media class classification");
    }
}
