package io.github.wetypeglass;

/** Pure Java checks for the human-readable compatibility report. */
public final class CompatibilityReportTest {
    private static void has(String report, String text) {
        if (report == null || !report.contains(text))
            throw new AssertionError("missing " + text + " in: " + report);
    }

    private static String sample(GlassStatus status) {
        return CompatibilityReport.format("OPPO", "固定样例机", "17", 37,
                "4.0.2", 60201, 60201, "2.5.1-preview", 9, status);
    }

    public static void main(String[] args) {
        GlassStatus matched = new GlassStatus(1272, 1008, GlassStatus.BLURRED, 9);
        String report = sample(matched);
        has(report, "雾光");
        has(report, "固定样例机");
        has(report, "Android 17");
        has(report, "API 37");
        has(report, "1272 × 1008");
        has(report, "系统模糊");
        has(report, "键位比例匹配");
        has(report, "微信输入法　4.0.2（60201）");
        has(report, "2.5.1-preview（9）");
        if (report.contains("请重载输入法") || report.contains("保留原气泡"))
            throw new AssertionError("unexpected fallback for an adapted version");
        report = sample(new GlassStatus(1272, 1008, GlassStatus.CLEAR, 9));
        has(report, "未叠加系统模糊");
        report = sample(new GlassStatus(1272, 1008, GlassStatus.SOLID, 9));
        has(report, "不透明底板");
        report = sample(new GlassStatus(1272, 1311, GlassStatus.BLURRED, 9));
        has(report, "手写");
        has(sample(new GlassStatus(1272, 622, GlassStatus.BLURRED, 9)), "手写");
        has(sample(new GlassStatus(1272, 891, GlassStatus.CLEAR, 9)), "键位比例不匹配");
        report = sample(new GlassStatus(1272, 448, GlassStatus.SKIPPED, 9));
        has(report, "未套用玻璃");
        report = sample(new GlassStatus(1272, 1008, GlassStatus.FAILED, 8));
        has(report, "玻璃效果未能启用");
        has(report, "请重载输入法");
        has(report, "气泡已适配");
        if (report.contains("io.github") || report.contains("剪贴板"))
            throw new AssertionError("report leaked unrelated fields: " + report);

        String unadapted = CompatibilityReport.format("OPPO", "固定样例机", "17", 37,
                "4.0.3", 60202, 60201, "2.5.1", 9,
                new GlassStatus(1272, 1008, GlassStatus.SOLID, 9));
        has(unadapted, "保留原气泡");
        has(unadapted, "尝试按特征适配");
        for (int height : new int[]{801, 953}) {
            GlassStatus adjusted = new GlassStatus(1080, height, GlassStatus.CLEAR, 9);
            has(sample(adjusted), "调整高度后按实际键区适配");
            has(CompatibilityReport.layoutSummary(adjusted, false), "键位比例不匹配");
        }
        String missing = CompatibilityReport.format("OPPO", "固定样例机", "17", 37,
                null, -1, 60201, "2.5.1", 9, matched);
        has(missing, "未找到微信输入法");
        String absent = sample(null);
        has(absent, "尚无上报");
        if (absent.contains("系统模糊") || absent.contains(" × "))
            throw new AssertionError("invented keyboard state without a report");
        String dirty = CompatibilityReport.format("A\nB", null, "17", 37,
                "4.0.2\u2028injected", 60201, 60201, "2.5.1\rX", 9, null);
        if (dirty.lines().count() != absent.lines().count() || dirty.contains("\r") || dirty.contains("\u2028"))
            throw new AssertionError("metadata introduced an extra field");

        if (CompatibilityReport.current(matched, 100, 200, 300) != null)
            throw new AssertionError("stale report was retained");
        if (CompatibilityReport.current(matched, 300, 200, 300) != matched)
            throw new AssertionError("current report changed");
        if (CompatibilityReport.current(matched, 300, 400, 300) != matched)
            throw new AssertionError("future installation discarded current report");
        System.out.println("Passed: compatibility fields, status, bubble, missing IME, and freshness");
    }
}
