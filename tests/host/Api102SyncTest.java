package io.github.wetypeglass;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 验证纯 libxposed API 102 RemotePreferences 免重载实时同步（含多色渐变、原调取色、随壁纸与退格开关）。 */
public final class Api102SyncTest {
    private static void drain() throws Exception {
        var f1 = StyleProvider.class.getDeclaredField("IO");
        f1.setAccessible(true);
        ((ExecutorService)f1.get(null)).submit(() -> {}).get(5, TimeUnit.SECONDS);
        var f2 = StyleReader.class.getDeclaredField("IO");
        f2.setAccessible(true);
        ((ExecutorService)f2.get(null)).submit(() -> {}).get(5, TimeUnit.SECONDS);
        Handler.drain();
    }

    public static void main(String[] args) throws Exception {
        ContentResolver bus = new ContentResolver();
        Context app = new Context(bus), host = new Context(bus);
        StyleProvider.initService(app);
        XposedService service = new XposedService();
        XposedServiceHelper.bind(service);
        XposedInterface xposed = new XposedInterface() {
            @Override public long getFrameworkProperties() { return PROP_CAP_REMOTE; }
            @Override public SharedPreferences getRemotePreferences(String group) { return service.remote; }
        };

        AtomicInteger updates = new AtomicInteger();
        StyleReader reader = new StyleReader(host, xposed, t -> updates.incrementAndGet());
        reader.load();
        drain();

        // 1. 多色渐变 + 图片原调实时同步（RemotePreferences 变更自动回调触发，无需广播或重启）
        ThemeSettings rich = new ThemeSettings(GlassStyle.AUTO,
                GlassStyle.DEFAULT.withRamp(new ColorRamp(45, new int[]{0, 42, 100}, new int[]{190, 260, 320})),
                GlassStyle.DEFAULT.withPhoto(new PhotoTone(0xffb0c5da, 0xffcac7c5, 0xffe2c8ad)), true);
        ThemeWrites.save(app, rich);
        drain();
        assert reader.value().equals(rich) && updates.get() >= 1 : "multi-stop & photo tone synced live";

        // 2. 随壁纸配色 (gradient=19) 与退格开关同步
        GlassStyle wallLight = new GlassStyle(GlassStyle.AUTO, 44, 23, 8, 50, 0xff07c160, GlassStyle.WALLPAPER, 80);
        ThemeSettings wall = rich.withStyle(true, wallLight);
        ThemeWrites.save(app, wall);
        ThemeWrites.icon(app, true);
        drain();
        assert reader.value().equals(wall) && reader.backspaceIcon() : "wallpaper gradient and backspace icon synced";
        reader.stop();
        drain();
    }
}
