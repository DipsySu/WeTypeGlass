package io.github.wetypeglass;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Trial projection of the existing private library. Never used by the module. */
final class NumberedShelf {
    static final String ID = "rotation_id";
    final String entries;
    final long lastIssued;
    final Map<String,Long> ids;
    final Map<Long,ThemeSettings> themes;

    private NumberedShelf(String entries, long lastIssued, Map<String,Long> ids,
                          Map<Long,ThemeSettings> themes) {
        this.entries = entries;
        this.lastIssued = lastIssued;
        this.ids = Map.copyOf(ids);
        this.themes = Map.copyOf(themes);
    }

    // A missing ID on disk is always new. Do not guess identity from a name,
    // position or colour after a downgrade or interrupted migration.
    static NumberedShelf load(String raw, long last, List<ThemeLibrary.Entry> decoded) throws JSONException {
        return number(raw,last,decoded,null);
    }

    // Only use names inside one known edit, between two outputs of the real
    // library. A delete and a later save are two edits, even for the same name.
    NumberedShelf edit(String raw, List<ThemeLibrary.Entry> decoded) throws JSONException {
        return number(raw,lastIssued,decoded,ids);
    }

    NumberedShelf rename(String raw, List<ThemeLibrary.Entry> decoded, String from, String to)
            throws JSONException {
        if (!ids.containsKey(from) || ids.containsKey(to)) throw new IllegalArgumentException("rename");
        Map<String,Long> next = new HashMap<>(ids);
        next.put(to,next.remove(from));
        NumberedShelf result = number(raw,lastIssued,decoded,next);
        if (!next.equals(result.ids) || !themes.equals(result.themes))
            throw new IllegalArgumentException("unrelated rename");
        return result;
    }

    private static NumberedShelf number(String raw, long last, List<ThemeLibrary.Entry> decoded,
                                        Map<String,Long> known) throws JSONException {
        JSONArray array = new JSONArray(raw);
        // The ordinary library can salvage part of a damaged collection. Never
        // rewrite such a file to install a schedule or drop the unreadable items.
        if (last < 0 || decoded.size() != array.length()) throw new IllegalArgumentException("shelf");
        Map<String,Long> ids = new HashMap<>();
        Map<Long,ThemeSettings> themes = new HashMap<>();
        long issued = last;
        for (int i=0;i<array.length();i++) {
            JSONObject row = array.getJSONObject(i);
            ThemeLibrary.Entry entry = decoded.get(i);
            if (!entry.name.equals(row.get("name"))) throw new IllegalArgumentException("name");
            Long id = known == null ? null : known.get(entry.name);
            if (row.has(ID)) {
                if (known != null || !(row.get(ID) instanceof String text))
                    throw new IllegalArgumentException("unexpected ID");
                id = Long.valueOf(text);
                if (id <= 0 || id > last || !id.toString().equals(text))
                    throw new IllegalArgumentException("invalid ID");
            } else {
                if (id == null) id = issued = Math.incrementExact(issued);
                row.put(ID,id.toString());
            }
            if (ids.put(entry.name,id) != null || themes.put(id,entry.settings) != null)
                throw new IllegalArgumentException("ambiguous ID");
        }
        return new NumberedShelf(array.toString(),issued,ids,themes);
    }
}
