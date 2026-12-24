package io.github.wetypeglass;

/** Stable IDs shared by the settings swatches, preview and IME. */
final class GradientPalette {
    private GradientPalette() {}

    static final String[] NAMES = {
            "原色", "雾光", "香槟", "抹茶", "东京夜", "加州霞", "冰川", "紫藤"
    };

    // Straight sRGB stops. The material adapts their luminance to the keyboard.
    // 2–3: Champagne Fig and Matcha Dew. 4–5: Tokyo Midnight and California Haze.
    // 6–7: Glacier Mist and Wisteria Air.
    static final int[][] COLORS = {
            {0xffe6e8ec, 0xffc1c7cf, 0xff69717c, 0xff30343b},
            {0xff609aca, 0xff359a95, 0xff50407c, 0xffdf9670},
            {0xfffcf8f1, 0xffeed8bf, 0xffc9a4a8, 0xff785a6c},
            {0xfffafbf5, 0xffdce4c6, 0xffa7b892, 0xff5f7154},
            {0xfff4e6d2, 0xffe59654, 0xff1f6e6a, 0xff0a1114},
            {0xfffce3c4, 0xffe08266, 0xff6a587b, 0xff181722},
            {0xffffffff, 0xffa2efe8, 0xff70c4fa, 0xff4e8bff},
            {0xffffffff, 0xfff7c2e4, 0xffc6a8fc, 0xff87a8ff}
    };
}
