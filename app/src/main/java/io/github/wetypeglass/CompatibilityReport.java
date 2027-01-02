package io.github.wetypeglass;

/** Fixed technical fields only. No context, editor, log, clipboard or account access. */
final class CompatibilityReport {
    private CompatibilityReport() {}

    static GlassStatus current(GlassStatus status, long time, long installed, long now) {
        // A clock set back before the install cannot date the last report reliably.
        return time < installed && installed <= now ? null : status;
    }

    private static String label(String value) {
        if (value == null) return "未知";
        String clean = value.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+", " ").trim();
        if (clean.isEmpty()) return "未知";
        return clean.length() <= 64 ? clean : clean.substring(0, 64) + "…";
    }

    static String bubbleSummary(boolean verified) {
        return verified ? "当前版本气泡已适配" : "尝试按特征适配，未识别时保留原气泡";
    }

    static String layoutSummary(GlassStatus status, boolean verified) {
        if (status.fits()) return "键位比例匹配";
        if (PanelMotion.handwritingHeight(status.tall())) return "符合手写面板比例，单独适配底排";
        if (verified && KeyboardRows.adjustable(status.tall())) return "调整高度后按实际键区适配，未识别时保留原键轮廓";
        return "键位比例不匹配，沿用原键轮廓";
    }

    static String format(String maker, String model, String android, int sdk,
                         String imeVersion, long imeCode, long supportedImeCode,
                         String moduleVersion, long moduleCode, GlassStatus status) {
        StringBuilder out = new StringBuilder("雾光兼容性报告");
        out.append("\n设备　").append(label(maker)).append(' ').append(label(model));
        out.append("\n系统　Android ").append(label(android)).append("（API ").append(sdk).append("）");
        out.append("\n雾光　").append(label(moduleVersion)).append("（").append(moduleCode).append("）");
        if (imeCode < 0) {
            out.append("\n输入法　未找到微信输入法\n气泡　无法判断");
        } else {
            out.append("\n微信输入法　").append(label(imeVersion)).append("（").append(imeCode).append("）");
            out.append("\n气泡　").append(bubbleSummary(imeCode == supportedImeCode));
        }
        if (status == null) return out.append("\n键盘　尚无上报").toString();
        out.append("\n键盘　").append(status.width).append(" × ").append(status.sheet).append(" px");
        if (status.backdrop == GlassStatus.SKIPPED) {
            out.append("，未套用玻璃\n背景　沿用输入法原样");
        } else if (status.backdrop == GlassStatus.FAILED) {
            out.append("，玻璃效果未能启用\n背景　沿用输入法原样");
        } else {
            out.append("，").append(layoutSummary(status, imeCode == supportedImeCode));
            out.append("\n背景　").append(status.backdrop == GlassStatus.BLURRED ? "系统模糊"
                    : status.backdrop == GlassStatus.CLEAR ? "未叠加系统模糊" : "不透明底板，系统模糊未开启或不可用");
        }
        out.append("\n输入法内的模块　").append(status.module);
        if (status.module != moduleCode) out.append("，版本不一致，请重载输入法");
        return out.toString();
    }
}
