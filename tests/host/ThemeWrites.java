package io.github.wetypeglass;

import android.content.Context;
import android.os.Handler;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Wait for a real serial save and deliver its completion to the fake main queue. */
final class ThemeWrites {
    static void save(Context app, ThemeSettings theme) throws Exception {
        AtomicBoolean ok = new AtomicBoolean();
        StyleProvider.save(app, theme, ok::set);
        finish(ok);
    }

    static void icon(Context app, boolean enabled) throws Exception {
        AtomicBoolean ok = new AtomicBoolean();
        StyleProvider.saveBackspaceIcon(app, enabled, ok::set);
        finish(ok);
    }

    private static void finish(AtomicBoolean ok) throws Exception {
        var field = StyleProvider.class.getDeclaredField("IO");
        field.setAccessible(true);
        ((ExecutorService) field.get(null)).submit(() -> {}).get(3, TimeUnit.SECONDS);
        Handler.drain();
        if (!ok.get()) throw new AssertionError("theme save did not complete successfully");
    }
}
