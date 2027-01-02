package io.github.wetypeglass;

import android.content.Context;
import android.content.SharedPreferences;

/** 仅限工作室使用的本地界面偏好，不随主题同步到输入法或导出文件。 */
final class StudioPreferences {
    private static final String UI = "studio-ui";
    private static final String COLORS = "studio-colors-v1";

    private StudioPreferences() {}

    static SharedPreferences colors(Context context) {
        return context.getApplicationContext().getSharedPreferences(COLORS, Context.MODE_PRIVATE);
    }

    static SharedPreferences open(Context context, boolean activated) {
        return context.getApplicationContext().getSharedPreferences(UI, Context.MODE_PRIVATE);
    }

    static void clearColors(Context context) {
        colors(context).edit().remove("light").remove("dark").apply();
    }
}
