package io.github.wetypeglass;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/** Studio-only preferences. The keyboard and exported themes never receive these values. */
final class StudioPreferences {
    private static final String UI = "studio-ui";
    private static final String COLORS = "studio-colors-v1";
    private static final String IMPORTED = "private_imported_v1";

    private StudioPreferences() {}

    static SharedPreferences colors(Context context) {
        return context.getSharedPreferences(COLORS, Context.MODE_PRIVATE);
    }

    /** Run before the first studio read or edit, including a direct launch into tryout. */
    static SharedPreferences open(Context context, boolean redirected) {
        Context app = context.getApplicationContext();
        SharedPreferences ui = app.getSharedPreferences(UI, Context.MODE_PRIVATE);
        if (redirected) {
            File dir = new File(app.getDataDir(), "shared_prefs");
            migrate(new File(dir, UI + ".xml"), ui, false);
            migrate(new File(dir, COLORS + ".xml"), colors(app), true);
        }
        return ui;
    }

    private static void migrate(File file, SharedPreferences target, boolean palette) {
        if (target.contains(IMPORTED) || !file.isFile()) return;
        Map<String, Object> old = LegacyPrefsXml.read(file);
        if (old == null) return;
        SharedPreferences.Editor edit = target.edit();
        if (palette) {
            for (String key : new String[]{"light", "dark"}) {
                if (!(old.get(key) instanceof String raw)) continue;
                String current = target.getString(key, "");
                List<RecentColors.Pick> picks = RecentColors.read(current);
                int before = picks.size();
                // A user may already have picked new colours after activation.
                for (RecentColors.Pick pick : RecentColors.read(raw)) {
                    if (picks.size() == RecentColors.LIMIT) break;
                    if (!picks.contains(pick)) picks.add(pick);
                }
                if (picks.size() > before) {
                    StringJoiner joined = new StringJoiner("/");
                    for (RecentColors.Pick pick : picks) joined.add(pick.encode());
                    edit.putString(key, joined.toString());
                }
            }
        } else {
            for (String key : new String[]{"expanded", "dragHintSeen"}) {
                if (!target.contains(key) && old.get(key) instanceof Boolean value) edit.putBoolean(key, value);
            }
        }
        // Mark the same atomic edit so later resets never re-import the private copy.
        edit.putBoolean(IMPORTED, true).apply();
    }

    static void clearColors(Context context) {
        colors(context).edit().remove("light").remove("dark").putBoolean(IMPORTED, true).apply();
    }
}
