package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Handler;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Real Provider/Reader and two independent preference stores on the host JVM. */
public final class RampProviderTest {
    private static final String AUTHORITY = "io.github.dipsysu.wetypeglass.style";
    private static final String CACHE = "wetypeglass-style-" + AUTHORITY;

    private static class Bus extends ContentResolver {
        boolean oldProvider;
        String override;

        @Override public Cursor query(Uri u, String[] fields, String selection, String[] args, String order) {
            // A legacy provider ignores the JSON projection and supplies a positional row.
            Cursor row = super.query(u,oldProvider || override != null ? null : fields,selection,args,order);
            if (row instanceof MatrixCursor data) {
                if (oldProvider) data.setExtras(null);
                else if (override != null) data.getExtras().putString(StyleProvider.RAMPS,override);
            }
            return row;
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void drain() throws Exception {
        Field f = StyleReader.class.getDeclaredField("IO");
        f.setAccessible(true);
        ((ExecutorService) f.get(null)).submit(() -> {}).get(3,TimeUnit.SECONDS);
        Handler.drain();
    }

    private static void load(StyleReader reader, ThemeSettings theme, boolean icon) throws Exception {
        reader.load();
        drain();
        check(reader.value().equals(theme) && reader.backspaceIcon() == icon, "wrong IME appearance");
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("test.authority",AUTHORITY);
        Bus bus = new Bus();
        Context app = new Context(bus), host = new Context(bus);
        bus.provider = new StyleProvider();
        bus.provider.context = app;
        check(StyleProvider.grant(app), "missing grant");
        SharedPreferences own = host.getSharedPreferences(CACHE,0);
        ColorRamp ramp = new ColorRamp(270,new int[]{0,37,100},new int[]{35,280,179});
        GlassStyle light = GlassStyle.DEFAULT.withRamp(ramp);
        GlassStyle dark = GlassStyle.DEFAULT.withRamp(ramp.withAngle(90).withHue(2,350));
        ThemeSettings pair = new ThemeSettings(GlassStyle.AUTO,light,dark,false);
        ThemeSettings base = ThemeSettings.decode(pair.encode());
        ThemeSettings moved = pair.withStyle(true,light.withRamp(ramp.move(1,59)));

        SharedPreferences old = app.getSharedPreferences("theme-v2",0);
        StyleProvider.editTheme(old,moved).putBoolean(StyleProvider.BACKSPACE_ICON,true).apply();
        SharedPreferences prefs = StyleProvider.themePrefs(app);
        check(StyleProvider.read(app).equals(moved) && StyleProvider.backspaceIcon(app)
                && moved.equals(ThemeSettings.tryFromJson(prefs.getString(StyleProvider.KEY_JSON,null))),
                "private legacy ramp and icon migration");
        check(!StyleProvider.isModuleActivated(app), "ordinary private reads must not activate the framework");

        ThemeWrites.save(app,pair);
        ThemeWrites.icon(app,true);
        check(StyleProvider.read(app).equals(pair), "module prefs lost nodes");
        try (Cursor c = bus.query(StyleProvider.URI,null,null,null,null)) {
            check(c.getColumnCount() == 35 && c.moveToFirst(), "legacy column count");
            int[] values = new int[35];
            for (int i=0;i<35;i++) values[i] = c.getInt(i);
            check(Arrays.equals(values,base.encode()), "legacy values changed");
            check(ThemeRamps.encode(pair).equals(c.getExtras().getString(StyleProvider.RAMPS)),
                    "missing gradient data");
        }

        StyleProvider.editTheme(own,pair).putBoolean(StyleProvider.BACKSPACE_ICON,true).apply();
        int writes = own.applies;
        bus.fail = true;
        AtomicInteger changes = new AtomicInteger();
        StyleReader reader = new StyleReader(host,theme -> changes.incrementAndGet());
        load(reader,pair,true);
        check(own.applies == writes && bus.takes == 0, "cold fallback rewrote cache");
        bus.fail = false;
        load(reader,pair,true);
        check(own.applies == writes, "unchanged cache rewritten");
        int before = changes.get();
        ThemeWrites.save(app,moved);
        load(reader,moved,true);
        check(Arrays.equals(moved.encode(),pair.encode()) && changes.get() == before+1
                && own.applies == writes+1 && StyleProvider.read(own).equals(moved), "missed middle edit");
        bus.fail = true;
        load(reader,moved,true);
        bus.fail = false;
        bus.oldProvider = true;
        load(reader,base,false);
        check(!own.contains(StyleProvider.RAMPS), "legacy provider left stale nodes");
        bus.oldProvider = false;
        load(reader,moved,true);
        for (String corrupt : new String[]{"bad","2|-|-",ThemeRamps.encode(pair).replace("350","351")}) {
            bus.override = corrupt;
            load(reader,base,true);
            check(!own.contains(StyleProvider.RAMPS), "invalid IPC nodes survived");
            bus.override = null;
            load(reader,moved,true);
        }

        ThemeWrites.save(app,base);
        check(!prefs.contains(StyleProvider.RAMPS), "module retained removed nodes");
        load(reader,base,true);
        check(!own.contains(StyleProvider.RAMPS), "IME retained removed nodes");
        for (SharedPreferences store : new SharedPreferences[]{prefs,own}) {
            for (Object bad : new Object[]{123,"bad",ThemeRamps.encode(pair).replace("179","180")}) {
                store.memory.put(StyleProvider.RAMPS,bad);
                check(StyleProvider.read(store).equals(base) && !store.contains(StyleProvider.RAMPS)
                        && store.getBoolean(StyleProvider.BACKSPACE_ICON,false), "corrupt local extension");
            }
        }
        ThemeWrites.save(app,pair.withStyle(false,base.dark));
        load(reader,pair.withStyle(false,base.dark),true);
        // The same 35 integers can represent different original photo pigments.
        PhotoTone pigments = new PhotoTone(0xffb0c5da,0xffcac7c5,0xffe2c8ad);
        PhotoTone changed = new PhotoTone(0xffb0c5da,0xffcbc8c6,0xffe2c8ad);
        ThemeSettings photo=pair.withStyle(true,light.withPhoto(pigments));
        ThemeSettings recolored=photo.withStyle(true,light.withPhoto(changed));
        ThemeWrites.save(app,photo);
        load(reader,photo,true);
        int photoWrites=own.applies, photoEvents=changes.get();
        ThemeWrites.save(app,recolored);
        load(reader,recolored,true);
        check(Arrays.equals(photo.encode(),recolored.encode()) && own.applies==photoWrites+1
                && changes.get()==photoEvents+1 && StyleProvider.read(own).equals(recolored)
                && StyleProvider.read(app).equals(recolored), "lost photo pigment edit");
        load(reader,recolored,true);
        check(own.applies==photoWrites+1, "unchanged photo rewrote cache");
        bus.fail=true;
        load(reader,recolored,true);
        bus.fail=false;
        ThemeSettings plain=ThemeSettings.decode(recolored.encode());
        bus.override=ThemeRamps.encode(recolored).replace("E2C8AD","00FF00");
        load(reader,plain,true);
        check(!own.contains(StyleProvider.RAMPS), "corrupt photo applied only the other profile");
        bus.override=null;
        load(reader,recolored,true);
        bus.oldProvider=true;
        load(reader,plain,false);
        check(!own.contains(StyleProvider.RAMPS), "legacy IPC preserved stale pigments");
        bus.oldProvider=false;
        ThemeWrites.save(app,pair);
        load(reader,pair,true);
        ThemeWrites.save(app,plain);
        load(reader,plain,true);
        check(!prefs.contains(StyleProvider.RAMPS) && !own.contains(StyleProvider.RAMPS), "stale photo cache");
        check(bus.takes == 1, "grant persisted repeatedly");
        reader.stop();
        drain();
    }
}
