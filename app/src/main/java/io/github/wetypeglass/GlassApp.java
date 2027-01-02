package io.github.wetypeglass;

import android.app.Application;

/** 模块应用入口：启动即注册 libxposed XposedService 监听，接管 RemotePreferences 与激活状态。 */
public final class GlassApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        StyleProvider.initService(this);
    }
}
