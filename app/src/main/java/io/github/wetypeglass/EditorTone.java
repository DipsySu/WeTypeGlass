package io.github.wetypeglass;

import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.TextAppearanceInfo;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 输入框明暗探测器（零额外设置项）：
 * 1. 优先通过 Android 14+ 单次 CursorAnchorInfo 文本色识别应用内真实深浅模式；
 * 2. 在进程内存按包名短期记忆最近一次有效判定（系统深浅切换时自动清空），避免同应用内切到密码框/WebView 时闪回；
 * 3. 无文本色与记忆时参考微信输入法自身底板色，最终回落系统夜间模式。
 */
final class EditorTone {
    private static final int MAX_REMEMBERED_PACKAGES = 32;
    private final Map<String, Integer> packageTones = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            return size() > MAX_REMEMBERED_PACKAGES;
        }
    };

    private int identity;
    private int tone;
    private String currentPackage;
    private Boolean lastSystemLight;
    private boolean enabled;
    private boolean checked;
    private boolean pending;

    void enable() {
        enabled = true;
    }

    void clear() {
        identity = tone = 0;
        currentPackage = null;
        checked = pending = false;
    }

    void clearMemory() {
        packageTones.clear();
    }

    private static boolean eligible(EditorInfo e) {
        if (e == null || e.inputType == InputType.TYPE_NULL
                || "com.heytap.quicksearchbox".equals(e.packageName)
                || (e.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        int type = e.inputType & InputType.TYPE_MASK_CLASS;
        int variation = e.inputType & InputType.TYPE_MASK_VARIATION;
        if (type == InputType.TYPE_CLASS_NUMBER)
            return variation != InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return type == InputType.TYPE_CLASS_TEXT
                && variation != InputType.TYPE_TEXT_VARIATION_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    }

    private void request(InputMethodService service, EditorInfo editor) {
        clear();
        identity = System.identityHashCode(editor);
        currentPackage = editor == null ? null : editor.packageName;
        checked = true;
        if (!eligible(editor)) return;
        try {
            InputConnection connection = service.getCurrentInputConnection();
            pending = connection != null && connection.requestCursorUpdates(
                    InputConnection.CURSOR_UPDATE_IMMEDIATE
                            | InputConnection.CURSOR_UPDATE_FILTER_TEXT_APPEARANCE);
        } catch (RuntimeException ignored) {
            pending = false;
        }
    }

    boolean accept(InputMethodService service, CursorAnchorInfo update) {
        if (!pending || update == null
                || identity != System.identityHashCode(service.getCurrentInputEditorInfo())) return false;
        TextAppearanceInfo appearance = update.getTextAppearanceInfo();
        if (appearance == null) return false;
        pending = false;
        int color = appearance.getTextColor();
        tone = classify(color);
        if (tone != 0) rememberPackage(currentPackage, tone);
        return tone != 0;
    }

    void rememberPackage(String packageName, int detectedTone) {
        if (packageName == null || packageName.isEmpty() || detectedTone == 0) return;
        packageTones.put(packageName, detectedTone);
    }

    /** 根据前景文字色判定键盘应使用的明暗：深色字 -> +1(浅色键盘)，浅色字 -> -1(深色键盘)，不确定 -> 0。 */
    static int classify(int argb) {
        int r = (argb >>> 16) & 255, g = (argb >>> 8) & 255, b = argb & 255;
        int lo = Math.min(r, Math.min(g, b)), hi = Math.max(r, Math.max(g, b));
        if ((argb >>> 24) < 144 || hi - lo > 48) return 0;
        int y = (54 * r + 183 * g + 19 * b) >> 8;
        return y >= 174 ? -1 : y <= 92 ? 1 : 0;
    }

    /** 根据宿主键盘自身纯色底板判定明暗：浅底板 -> +1(浅色)，深底板 -> -1(深色)，不确定 -> 0。 */
    static int classifySurface(int argb) {
        int r = (argb >>> 16) & 255, g = (argb >>> 8) & 255, b = argb & 255;
        int lo = Math.min(r, Math.min(g, b)), hi = Math.max(r, Math.max(g, b));
        if ((argb >>> 24) < 200 || hi - lo > 48) return 0;
        int y = (54 * r + 183 * g + 19 * b) >> 8;
        return y >= 174 ? 1 : y <= 92 ? -1 : 0;
    }

    boolean resolve(String packageName, int directTone, int hostSurfaceTone, boolean systemLight) {
        if (lastSystemLight != null && lastSystemLight != systemLight) {
            packageTones.clear();
        }
        lastSystemLight = systemLight;
        if (directTone != 0) {
            rememberPackage(packageName, directTone);
            return directTone > 0;
        }
        if (packageName != null) {
            Integer remembered = packageTones.get(packageName);
            if (remembered != null && remembered != 0) return remembered > 0;
        }
        if (hostSurfaceTone != 0) {
            return hostSurfaceTone > 0;
        }
        return systemLight;
    }

    boolean daylight(InputMethodService service, EditorInfo editor, boolean fallback) {
        return daylight(service, editor, 0, fallback);
    }

    boolean daylight(InputMethodService service, EditorInfo editor, int hostSurfaceTone, boolean fallback) {
        String pkg = editor == null ? null : editor.packageName;
        if (enabled && (!checked || identity != System.identityHashCode(editor))) {
            request(service, editor);
        }
        return resolve(pkg, enabled ? tone : 0, hostSurfaceTone, fallback);
    }
}
