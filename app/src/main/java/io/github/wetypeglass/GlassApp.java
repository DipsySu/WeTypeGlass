package io.github.wetypeglass;

import android.app.Application;

/** 模块应用入口：注册 libxposed 服务并提前向微信输入法授予状态回传权限。 */
public final class GlassApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        StyleProvider.initService(this);
        StyleProvider.grant(this);
    }
}
