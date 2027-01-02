package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;

/** Studio-only UI & recent-color preferences stay isolated from exported themes and clear cleanly. */
public final class StudioPreferencesTest {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) {
        Context app = new Context(new ContentResolver());
        SharedPreferences ui = StudioPreferences.open(app, true);
        ui.edit().putBoolean("expanded", true).putBoolean("dragHintSeen", true).apply();
        SharedPreferences colors = StudioPreferences.colors(app);
        colors.edit().putString("light", "19/11/2").putString("dark", "8,45,120").apply();
        check(StudioPreferences.open(app, true).getBoolean("expanded", false), "studio ui persisted");
        check("19/11/2".equals(StudioPreferences.colors(app).getString("light", "")), "recent colors persisted");
        StudioPreferences.clearColors(app);
        check(!colors.contains("light") && !colors.contains("dark"), "clearColors removes both palettes");
        check(ui.getBoolean("expanded", false), "clearColors preserves studio UI flags");
    }
}
