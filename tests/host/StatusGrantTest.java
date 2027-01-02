package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import de.robv.android.xposed.XSharedPreferences;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Status updates need an independent read grant even if the theme comes from XPrefs. */
public final class StatusGrantTest {
    private static void drain() throws Exception {
        var field = StyleReader.class.getDeclaredField("IO");
        field.setAccessible(true);
        ((ExecutorService)field.get(null)).submit(() -> {}).get(5, TimeUnit.SECONDS);
        Handler.drain();
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("test.authority", "io.github.dipsysu.wetypeglass.style");
        ContentResolver bus = new ContentResolver();
        Context app = new Context(bus), host = new Context(bus);
        app.activated = true;
        bus.provider = new StyleProvider();
        bus.provider.context = app;
        ThemeSettings theme = ThemeSettings.DEFAULT.withMode(GlassStyle.DARK);
        ThemeWrites.save(app, theme);
        XSharedPreferences.source = StyleProvider.themePrefs(app);
        StyleReader first = new StyleReader(host, ignored -> {});
        GlassStatus status = new GlassStatus(1080, 800, GlassStatus.BLURRED, 15);
        bus.flags = 0;
        first.load();
        first.report(status);
        drain();
        assert first.value().equals(theme) && bus.takes == 0 && StyleProvider.status(app) == null;

        assert StyleProvider.grant(app);
        bus.flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        first.report(status);
        drain();
        assert status.equals(StyleProvider.status(app)) && bus.takes == 1 && !StyleProvider.linked(app);
        assert StyleProvider.grant(app);
        first.report(status);
        first.report(status);
        drain();
        assert StyleProvider.linked(app) && bus.takes == 2;
        first.stop();
        drain();
        // A new session only has access if an earlier one persisted its grant.
        bus.flags = StyleProvider.linked(app) ? Intent.FLAG_GRANT_READ_URI_PERMISSION : 0;
        StyleReader next = new StyleReader(host, ignored -> {});
        next.load();
        next.report(new GlassStatus(1272, 1020, GlassStatus.CLEAR, 15));
        drain();
        assert next.value().equals(theme) && StyleProvider.status(app).width == 1272;
        next.stop();
    }
}
