package io.github.wetypeglass;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/** Exercise the existing Android SharedPreferences and JSON implementation on synthetic themes. */
public final class RotationShelfCheck extends Instrumentation {
    private static final String KEY = "entries", HIGH = "rotation_last";
    private static final ThemeSettings MANUAL = ThemeSettings.DEFAULT;
    private static final ThemeSettings A = CuratedThemes.ALL.get(2).settings();
    private static final ThemeSettings B = CuratedThemes.ALL.get(4).settings();
    private SharedPreferences prefs;
    private ThemeLibrary library;
    private boolean reopen;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    @Override public void onCreate(Bundle args) {
        reopen = args != null && "reopen".equals(args.getString("stage"));
        start();
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            prefs = context.getSharedPreferences("theme-library-v1",Context.MODE_PRIVATE);
            library = new ThemeLibrary(context);
            if (reopen) {
                check(prefs.contains("test_pid") && prefs.getInt("test_pid",-1)!=android.os.Process.myPid(),
                        "not a fresh process");
                NumberedShelf shelf = load();
                long active = prefs.getLong("test_active",-1);
                check(shelf.ids.get("重启") == active && shelf.lastIssued==active,"changed ID after restart");
                check(nextOpen(shelf,active).equals(multi()),"lost ramp after restart");
                check(nextOpen(shelf,prefs.getLong("test_removed",-1)).equals(MANUAL),"revived deleted item");
                result.putString("checks","rotation-reopen-passed");
            } else {
                exercise();
                result.putString("checks","rotation-shelf-passed");
            }
            finish(Activity.RESULT_OK,result);
        } catch (Throwable failure) {
            result.putString("failure",android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED,result);
        }
    }

    private String raw() { return prefs.getString(KEY,"[]"); }

    private NumberedShelf load() throws Exception {
        return NumberedShelf.load(raw(),prefs.getLong(HIGH,0),library.entries());
    }

    private NumberedShelf save(NumberedShelf next) throws Exception {
        check(prefs.edit().putString(KEY,next.entries).putLong(HIGH,next.lastIssued).commit(),"persist");
        NumberedShelf read = load();
        check(read.ids.equals(next.ids) && read.themes.equals(next.themes)
                && read.lastIssued == next.lastIssued && read.entries.equals(next.entries),"restart");
        return read;
    }

    private NumberedShelf edited(NumberedShelf previous) throws Exception {
        return save(previous.edit(raw(),library.entries()));
    }

    private static ThemeSettings nextOpen(NumberedShelf shelf, long id) {
        LocalDate anchor = LocalDate.of(2028,2,29);
        var plan = new RotationStudy.Daily(anchor,List.of(id));
        var state = new RotationStudy.Settings(MANUAL,shelf.themes,plan);
        return new RotationStudy().open(() -> state,anchor::atStartOfDay);
    }

    private void reject(String input, long last) throws Exception {
        check(prefs.edit().putString(KEY,input).putLong(HIGH,last).commit(),"seed invalid");
        try {
            load();
            throw new AssertionError("migrated a damaged index");
        } catch (IllegalArgumentException | ArithmeticException expected) {
            check(input.equals(raw()) && prefs.getLong(HIGH,-1)==last,"rewrote damaged index");
        }
    }

    private static ThemeSettings multi() {
        ColorRamp ramp = new ColorRamp(142,new int[]{0,36,77,100},new int[]{200,227,326,320});
        return A.withStyle(true,A.light.withRamp(ramp));
    }

    private void exercise() throws Exception {
        check(prefs.getAll().isEmpty(),"requires a new test package");
        ThemeSettings multi = multi();
        check(library.put("甲",A) && library.put("乙",B) && library.put("丙",multi),"seed");
        // Build pre-optics and pre-gravity entries using the real array prefixes.
        JSONArray old = new JSONArray(raw());
        for (int i=1;i<=2;i++) {
            JSONArray v = old.getJSONObject(i).getJSONArray("settings");
            int length = i==1 ? ThemeSettings.V23_SIZE : ThemeSettings.LEGACY_SIZE;
            while (v.length()>length) v.remove(v.length()-1);
        }
        check(prefs.edit().putString(KEY,old.toString()).commit(),"legacy input");
        var previous = library.entries();
        byte[] exported = ThemeFile.encode("丙",multi);
        NumberedShelf shelf = save(load());
        check(shelf.ids.size()==3 && shelf.lastIssued==3,"legacy IDs");
        var numbered = library.entries();
        for (int i=0;i<3;i++) {
            check(numbered.get(i).name.equals(previous.get(i).name)
                    && numbered.get(i).settings.equals(previous.get(i).settings),"order or appearance");
        }
        long id = shelf.ids.get("丙");
        check(Arrays.equals(exported,ThemeFile.encode("丙",numbered.get(0).settings)),"ID leaked");
        check(nextOpen(shelf,id).equals(multi),"missed ramp");
        check(!library.rename("丙","甲") && shelf.entries.equals(raw()),"rename conflict");
        check(library.rename("丙","换名"),"rename");
        shelf = save(shelf.rename(raw(),library.entries(),"丙","换名"));
        check(library.move("换名",1),"reorder");
        shelf = edited(shelf);
        check(shelf.ids.get("换名")==id && nextOpen(shelf,id).equals(multi),"lost identity");
        check(library.put("换名",B),"overwrite");
        shelf = edited(shelf);
        check(nextOpen(shelf,id).equals(B),"stale overwrite");
        check(library.remove("换名"),"remove");
        shelf = edited(shelf);
        check(nextOpen(shelf,id).equals(MANUAL),"missing fallback");
        check(library.put("换名",A),"recreate");
        shelf = edited(shelf);
        check(shelf.ids.get("换名")>id && nextOpen(shelf,id).equals(MANUAL),"reused ID");
        long latest = shelf.lastIssued;
        check(library.move("换名",1),"old writer");
        // An old writer strips the unknown field. Never reactivate its old rule.
        shelf = save(load());
        check(nextOpen(shelf,latest).equals(MANUAL) && shelf.lastIssued==latest+3,"downgrade");
        JSONArray bad = new JSONArray(raw());
        JSONObject first = bad.getJSONObject(0);
        first.put(NumberedShelf.ID,bad.getJSONObject(1).get(NumberedShelf.ID));
        reject(bad.toString(),shelf.lastIssued);
        for (Object value : List.of(1,"0","-1","01","9999999999999999999999","12")) {
            first.put(NumberedShelf.ID,value);
            reject(bad.toString(),shelf.lastIssued);
        }
        reject(old.toString(),Long.MAX_VALUE);
        reject(old.put(new JSONObject()).toString(),0);
        reject(shelf.entries,0);
        save(shelf);
        check(library.put("重启",multi),"restart fixture");
        shelf = edited(shelf);
        check(prefs.edit().putInt("test_pid",android.os.Process.myPid()).putLong("test_removed",id)
                .putLong("test_active",shelf.ids.get("重启")).commit(),"restart expectations");
    }
}
