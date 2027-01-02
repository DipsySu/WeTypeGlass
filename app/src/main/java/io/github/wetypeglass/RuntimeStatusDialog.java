package io.github.wetypeglass;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.text.format.DateUtils;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** 运行状态诊断弹窗与首页激活/版本提示计算（基于 libxposed API 102 XposedService）。 */
final class RuntimeStatusDialog {
    private RuntimeStatusDialog() {}

    /** 返回首页需要提示的异常文案；已激活且版本正常时返回 null。 */
    static String bannerMessage(Activity host, boolean granted, long installed) {
        if (!StyleProvider.isModuleActivated(host)) {
            return "尚未连接 LSPosed（需 API 102+），请在管理器中启用模块 · 查看状态";
        }
        if (!granted) {
            return "未检测到微信输入法，请安装后重试 · 查看状态";
        }
        GlassStatus s = validStatus(host, installed);
        if (s != null && s.module != ModuleIdentity.VERSION_CODE) {
            return "模块已更新，若未自动热重载请重载微信输入法 · 查看状态";
        }
        if (s == null) {
            return "已连接 API 102，调出一次微信输入法即可确认状态 · 查看状态";
        }
        return null;
    }

    static void show(Activity host, StudioUi ui, boolean granted, long installed) {
        StudioUi.Picker picker = ui.new Picker("运行状态");
        TextView runtime = ui.text("", 14, ui.ink);
        TextView status = ui.text("", 13, ui.muted);
        runtime.setLineSpacing(ui.dp(7), 1f);
        status.setLineSpacing(ui.dp(4), 1f);
        ui.pad(runtime, 0, 12, 0, 18);
        ui.pad(status, 0, 15, 0, 10);
        picker.body.addView(runtime, ui.full(WRAP_CONTENT));
        ui.divider(picker.body);
        picker.body.addView(status, ui.full(WRAP_CONTENT));
        Runnable refresh = () -> {
            runtime.setText(runtimeText(host, granted, installed));
            boolean active = StyleProvider.isModuleActivated(host);
            status.setText(!active ? "模块尚未连接到 libxposed API 102 框架，请在管理器启用本模块"
                    : !granted ? "已保存到本机，请确认已安装微信输入法"
                    : "已启用 libxposed API 102 RemotePreferences 实时同步、热重载与动态结构探测");
        };
        SharedPreferences reports = StyleProvider.reports(host);
        SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> {
            runtime.removeCallbacks(refresh);
            runtime.post(refresh);
        };
        Runnable serviceListener = () -> {
            runtime.removeCallbacks(refresh);
            runtime.post(refresh);
        };
        picker.setOnDismissListener(d -> {
            reports.unregisterOnSharedPreferenceChangeListener(listener);
            StyleProvider.removeServiceListener(serviceListener);
            runtime.removeCallbacks(refresh);
        });
        reports.registerOnSharedPreferenceChangeListener(listener);
        StyleProvider.addServiceListener(serviceListener);
        refresh.run();
        picker.show();
    }

    private static GlassStatus validStatus(Activity host, long installed) {
        GlassStatus s = StyleProvider.status(host);
        long time = StyleProvider.statusTime(host);
        long now = System.currentTimeMillis();
        if (s != null && time < installed && installed <= now) return null;
        return s;
    }

    private static String runtimeText(Activity host, boolean granted, long installed) {
        StringBuilder out = new StringBuilder();
        boolean active = StyleProvider.isModuleActivated(host);
        String fw = StyleProvider.frameworkLabel();
        out.append("框架：").append(active
                ? (fw != null ? fw : "libxposed API 102")
                        + (StyleProvider.hasRemotePreferences() ? "（RemotePreferences 实时同步）" : "（无 RemotePreferences）")
                : "未连接（需 libxposed API 102）");
        GlassStatus s = validStatus(host, installed);
        long time = StyleProvider.statusTime(host);
        long now = System.currentTimeMillis();
        if (s == null) {
            out.append("\n键盘：").append(active ? "等待调出微信输入法上报状态" : "请先在管理器启用模块");
        } else if (s.module != ModuleIdentity.VERSION_CODE) {
            out.append("\n模块：输入法里运行的仍是旧版本（").append(s.module).append("），请触发热重载或重载输入法");
        } else if (s.backdrop == GlassStatus.SKIPPED) {
            out.append("\n键盘：").append(s.width).append(" × ").append(s.sheet)
                    .append("，未套用玻璃（全屏或过矮布局保持原样）");
        } else if (s.backdrop == GlassStatus.FAILED) {
            out.append("\n键盘：").append(s.width).append(" × ").append(s.sheet)
                    .append("，玻璃效果未能启用");
        } else {
            out.append("\n键盘：").append(s.width).append(" × ").append(s.sheet)
                    .append(s.hasProbe(GlassStatus.PROBE_KEY_MAP) ? "（动态键帽几何已接管）"
                            : "（通用自适应轮廓）");
            out.append("\n背景：").append(s.backdrop == GlassStatus.BLURRED ? "系统模糊"
                    : s.backdrop == GlassStatus.CLEAR ? "未叠加系统模糊"
                    : "不透明底板，系统模糊未开启或不可用");
            out.append("\n探测：").append(formatProbes(s));
        }
        try {
            PackageInfo ime = host.getPackageManager().getPackageInfo(StyleProvider.TARGET, 0);
            out.append("\n宿主：微信输入法 ").append(ime.versionName)
                    .append("（").append(ime.getLongVersionCode()).append(" · 动态适配")
                    .append(active && StyleProvider.isScopeActive() ? " · 作用域已锁定" : "").append("）");
        } catch (Exception e) {
            out.append("\n宿主：未找到微信输入法");
        }
        out.append("\n表情：富媒体分层隔离（氛围底板 + 原色表情包）");
        if (s != null && time > 0) {
            out.append("\n上报：").append(now - time < DateUtils.MINUTE_IN_MILLIS ? "刚刚"
                    : DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS));
        }
        return out.toString();
    }

    private static String formatProbes(GlassStatus s) {
        StringBuilder p = new StringBuilder();
        appendProbe(p, "键帽", s.hasProbe(GlassStatus.PROBE_KEY_MAP));
        appendProbe(p, "按压", s.hasProbe(GlassStatus.PROBE_PRESS_HOOK));
        appendProbe(p, "退格", s.hasProbe(GlassStatus.PROBE_DELETE_KEY));
        appendProbe(p, "顶栏", s.hasProbe(GlassStatus.PROBE_TOOLBAR));
        appendProbe(p, "纸色", s.hasProbe(GlassStatus.PROBE_ADAPTIVE_SKIN));
        return p.toString();
    }

    private static void appendProbe(StringBuilder out, String label, boolean ok) {
        if (out.length() > 0) out.append("  ");
        out.append(label).append(ok ? "✓" : "○");
    }
}
