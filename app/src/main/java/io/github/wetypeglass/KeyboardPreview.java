package io.github.wetypeglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;

/** 本地示例键盘实时预览控件，支持试按、退格动效、横拖调光与底排展开。 */
final class KeyboardPreview extends View {
    private static final int WIDTH = 1272;
    private static final int HEIGHT = 1008;
    private static final int TOP = 36;
    private static final int COMPACT_CROP = 520;
    private static final int CROP = 716;
    private static final int EXPANDED_CROP = 910;
    private static final String[] ROWS = {"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
    private static final String[][] NINE_KEYS = {
            {"@#", "ABC", "DEF"}, {"GHI", "JKL", "MNO"}, {"PQRS", "TUV", "WXYZ"}
    };
    private static final String[] PUNCTUATION = {"，", "。", "？", "！"};

    private final RenderNode wallpaper = new RenderNode("GlassPreviewBackdrop");
    private final RenderNode keyboard = new RenderNode("GlassPreviewKeys");
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Rect visible = new Rect();
    private final int touchSlop;
    private final PreviewGesture gesture = new PreviewGesture();
    private final GravityFlow flow = new GravityFlow(this, this::tiltFrame);
    private final PressPulse pulse = new PressPulse(this::animateKey);
    private final BackspacePulse bite = new BackspacePulse(this, this::animateKey);

    private GlassStyle style = GlassStyle.DEFAULT;
    private GlassStyle liveStyle;
    private boolean light;
    private boolean dirty = true;
    private boolean pressEnabled = true;
    private boolean trackingPress;
    private boolean compact;
    private boolean expanded;
    private boolean dragTilt;
    private boolean expandDown;
    private boolean backspaceIcon;
    private CatLayout previewLayout = CatLayout.QWERTY;
    private CatOverlay cat;
    private boolean trackingDelete;
    private boolean showChrome = true;
    private int backdrop;
    private boolean draft;
    private Runnable onDraft;
    private Runnable onExpansion;
    private float startX;
    private float startY;
    private float compareX;
    private float compareY;
    private boolean useShader = !"ranchu".equals(Build.HARDWARE) && !"goldfish".equals(Build.HARDWARE);
    private int appliedBlur = -1;
    private float tiltX;
    private float tiltY;
    private float sensorTiltX;
    private float sensorTiltY;
    private float dragTiltX;
    private float dragTiltY;
    private float downX;
    private float downY;
    private boolean effectDirty = true;
    private GlassMaterial material;
    private boolean ownsMaterial = true;

    KeyboardPreview(Context context) {
        super(context);
        touchSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
        describePreview();
        setClickable(true);
        setFocusable(true);
        setForceDarkAllowed(false);
        float radius = 20f * getResources().getDisplayMetrics().density;
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline out) {
                out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        paint.setTextAlign(Paint.Align.CENTER);
        wallpaper.setPosition(0, 0, WIDTH, crop());
        keyboard.setPosition(0, 0, WIDTH, HEIGHT);
    }

    /** 仅限离屏一次性快照（ThemeSnapshots）传入独立材质，避免与存活预览共享可变 uniform 状态。 */
    void setOffscreenMaterial(GlassMaterial dedicated) {
        if (dedicated == null) return;
        material = dedicated;
        ownsMaterial = false;
        dirty = true;
    }

    /** 控制是否绘制预览专用的交互角标（分享图导出时关闭）。 */
    void setShowChrome(boolean show) {
        if (showChrome == show) return;
        showChrome = show;
        keyboard.discardDisplayList();
        postInvalidateOnAnimation();
    }

    void compare(GlassStyle original) {
        if (original != null && liveStyle == null) {
            cancelPress();
            compareX = sensorTiltX;
            compareY = sensorTiltY;
            liveStyle = style;
            style = original;
        } else if (original == null && liveStyle != null) {
            style = liveStyle;
            liveStyle = null;
            applyTilt();
        } else {
            return;
        }
        dirty = true;
        postInvalidateOnAnimation();
    }

    void update(GlassStyle next, boolean light) {
        compare(null);
        if (this.light != light) wallpaper.discardDisplayList();
        if (this.light != light || !style.equals(next)) {
            dirty = true;
            cancelPress();
        }
        this.light = light;
        style = next;
        applyTilt();
        updateFlow();
        if (dirty || appliedBlur != next.blur) postInvalidateOnAnimation();
    }

    private void tiltFrame(float x, float y) {
        sensorTiltX = x;
        sensorTiltY = y;
        applyTilt();
    }

    private void animateKey() {
        if (previewLayout == CatLayout.QWERTY) effectDirty = true;
        postInvalidateOnAnimation();
    }

    private void applyTilt() {
        if (liveStyle != null) return;
        float x = dragTilt || draft ? dragTiltX : style.optics.horizontal(sensorTiltX);
        float y = dragTilt || draft ? dragTiltY : style.optics.vertical(sensorTiltY);
        if (x == tiltX && y == tiltY) return;
        tiltX = x;
        tiltY = y;
        effectDirty = true;
        postInvalidateOnAnimation();
    }

    void onDraftChange(Runnable listener) {
        onDraft = listener;
    }

    void onExpansionChange(Runnable listener) {
        onExpansion = listener;
    }

    boolean hasDraft() {
        return draft;
    }

    GlassStyle freeze(GlassStyle raw) {
        return raw.place(tiltX, tiltY);
    }

    void discardDraft() {
        if (!draft && !dragTilt) return;
        draft = dragTilt = false;
        applyTilt();
        updateFlow();
        if (onDraft != null) onDraft.run();
    }

    CatLayout previewLayout() { return previewLayout; }

    void setPreviewLayout(CatLayout layout) {
        if (layout == previewLayout) return;
        cancelPress();
        previewLayout = layout;
        describePreview();
        if (cat != null) cat.setPreviewLayout(layout);
        keyboard.discardDisplayList();
        dirty = true;
        invalidate();
    }

    void setKeyCat(boolean enabled) {
        if (enabled == (cat != null)) return;
        if (cat != null) cat.stop();
        cat = enabled ? new CatOverlay() : null;
        if (cat != null) cat.setPreviewLayout(previewLayout);
        updateCat();
        keyboard.discardDisplayList();
        dirty = true;
        invalidate();
    }

    private void updateCat() {
        if (cat == null) return;
        if (showChrome && isAttachedToWindow() && hasWindowFocus() && isShown()
                && getWidth() > 0 && getHeight() > 0 && getWindowVisibility() == VISIBLE
                && getLocalVisibleRect(visible)) {
            cat.start(this, Math.round(-TOP * getWidth() / (float) WIDTH), 0f, light, null);
        } else cat.stop();
    }

    void updateFlow() {
        updateCat();
        if (!draft && useShader && style.gravityActive() && hasWindowFocus() && isShown()
                && getWindowVisibility() == VISIBLE && getLocalVisibleRect(visible)) {
            flow.start();
        } else {
            flow.stop();
            if (sensorTiltX != 0 || sensorTiltY != 0) tiltFrame(0, 0);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) cancelPress();
        updateFlow();
    }

    @Override
    public void onVisibilityAggregated(boolean shown) {
        super.onVisibilityAggregated(shown);
        if (!shown) cancelPress();
        updateFlow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        updateFlow();
    }

    void setBackspaceIcon(boolean enabled) {
        if (backspaceIcon == enabled) return;
        cancelPress();
        backspaceIcon = enabled;
        dirty = true;
        invalidate();
    }

    void setPressEnabled(boolean enabled) {
        if (pressEnabled == enabled) return;
        pressEnabled = enabled;
        cancelPress();
    }

    void setCompact(boolean compact) {
        if (this.compact == compact) return;
        this.compact = compact;
        if (compact) expanded = false;
        geometryChanged();
    }

    void setExpanded(boolean expanded) {
        if (this.expanded == expanded) return;
        this.expanded = expanded;
        geometryChanged();
    }

    boolean isExpanded() {
        return expanded;
    }

    void setBackdrop(int value) {
        int next = Math.max(0, Math.min(3, value));
        if (backdrop == next) return;
        backdrop = next;
        wallpaper.discardDisplayList();
        postInvalidateOnAnimation();
    }

    private void describePreview() {
        String name = previewLayout == CatLayout.T9 ? "九宫格" : "全键盘";
        setContentDescription("键盘效果预览，" + name + "，横拖调光，" + (expanded ? "收起底排" : "展开底排"));
    }

    private void geometryChanged() {
        cancelPress();
        describePreview();
        wallpaper.discardDisplayList();
        keyboard.discardDisplayList();
        dirty = true;
        requestLayout();
        postInvalidateOnAnimation();
    }

    private int crop() {
        return expanded ? EXPANDED_CROP : compact ? COMPACT_CROP : CROP;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Math.round(360 * getResources().getDisplayMetrics().density)
                : MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, resolveSize(Math.round(width * (crop() / (float) WIDTH)), heightSpec));
    }

    private void recordWallpaper(int scale) {
        if (wallpaper.getWidth() != WIDTH / scale || wallpaper.getHeight() != crop() / scale) {
            wallpaper.discardDisplayList();
            wallpaper.setPosition(0, 0, WIDTH / scale, crop() / scale);
            appliedBlur = -1;
        }
        if (!wallpaper.hasDisplayList()) {
            Canvas canvas = wallpaper.beginRecording();
            try {
                canvas.scale(1f / scale, 1f / scale);
                drawWallpaper(canvas);
            } finally {
                wallpaper.endRecording();
            }
        }
        if (appliedBlur != style.blur) {
            float r = style.blur * 3.5f / scale;
            wallpaper.setRenderEffect(r == 0 ? null : RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP));
            appliedBlur = style.blur;
        }
    }

    private void recordLayers() {
        recordWallpaper(1);
        if (!keyboard.hasDisplayList()) {
            Canvas canvas = keyboard.beginRecording();
            try {
                drawSample(canvas, true);
            } finally {
                keyboard.endRecording();
            }
        }
        boolean nine = previewLayout == CatLayout.T9;
        if (dirty || material == null) {
            if (material == null) {
                material = new GlassMaterial();
                ownsMaterial = true;
            }
            material.configure(WIDTH, HEIGHT, 0, 28f, true, light, style, backspaceIcon && !nine);
            material.setHints(nine ? 2f : 1f, -1f);
            effectDirty = true;
            dirty = false;
        }
        if (effectDirty) {
            keyboard.setRenderEffect(material.effect(nine ? null : pulse.motion, shownX(), shownY(),
                    nine ? null : bite.motion));
            effectDirty = false;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int save = canvas.save();
        canvas.scale(getWidth() / (float) WIDTH, getHeight() / (float) crop());
        boolean hardware = useShader && canvas.isHardwareAccelerated();
        if (hardware) {
            try {
                recordLayers();
            } catch (RuntimeException unavailable) {
                useShader = hardware = false;
                flow.stop();
            }
        }
        if (hardware) {
            canvas.drawRenderNode(wallpaper);
            canvas.translate(0, -TOP);
            canvas.drawRenderNode(keyboard);
        } else {
            boolean hwBackdrop = canvas.isHardwareAccelerated();
            if (hwBackdrop) {
                try {
                    recordWallpaper(4);
                } catch (RuntimeException unavailable) {
                    hwBackdrop = false;
                }
            }
            if (hwBackdrop) {
                int layer = canvas.save();
                canvas.scale(4f, 4f);
                canvas.drawRenderNode(wallpaper);
                canvas.restoreToCount(layer);
            } else {
                drawWallpaper(canvas);
            }
            canvas.translate(0, -TOP);
            drawSample(canvas, false);
        }
        // The shader's moving lens is exclusive to QWERTY. Nine-key presses
        // use a fixed cap with a short tint, as in the input method.
        if (previewLayout == CatLayout.T9 && pulse.motion.depth > 0f) {
            float x = pulse.motion.x, y = pulse.motion.y;
            float r = style.roundness * 3.5f;
            paint.setColor(light ? Color.BLACK : Color.WHITE);
            paint.setAlpha(Math.round(48f * pulse.motion.depth));
            canvas.drawRoundRect(x - 121.5f, y - 78, x + 121.5f, y + 78, r, r, paint);
        }
        if (showChrome) {
            if (cat != null) canvas.translate(0,-23);
            drawExpandBadge(canvas);
        }
        canvas.restoreToCount(save);
    }

    @Override
    protected void onDetachedFromWindow() {
        flow.stop();
        if (cat != null) cat.stop();
        tiltX = tiltY = sensorTiltX = sensorTiltY = dragTiltX = dragTiltY = 0f;
        cancelPress();
        wallpaper.discardDisplayList();
        keyboard.discardDisplayList();
        wallpaper.setRenderEffect(null);
        keyboard.setRenderEffect(null);
        appliedBlur = -1;
        if (ownsMaterial) material = null;
        effectDirty = true;
        dirty = true;
        super.onDetachedFromWindow();
    }

    private void drawWallpaper(Canvas c) {
        if (backdrop == 1) {
            c.drawColor(Color.WHITE);
        } else if (backdrop == 2) {
            c.drawColor(Color.BLACK);
        } else if (backdrop == 3) {
            paint.setShader(new LinearGradient(0, 0, WIDTH, crop(),
                    new int[]{0xff385d86, 0xffa275b9, 0xffe9a57e, 0xff1d6e82}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, WIDTH, crop(), paint);
            paint.setShader(new RadialGradient(244, crop() * 0.82f, 360,
                    new int[]{0xffffdc84, 0x00ffdc84}, null, Shader.TileMode.CLAMP));
            c.drawCircle(244, crop() * 0.82f, 360, paint);
            paint.setShader(new RadialGradient(1012, 164, 280,
                    new int[]{0xffff8a8a, 0x00ff8a8a}, null, Shader.TileMode.CLAMP));
            c.drawCircle(1012, 164, 280, paint);
            paint.setShader(null);
        } else {
            c.drawColor(light ? 0xfffafaff : 0xff23242a);
            paint.setColor(light ? 0xffe3e6ed : 0xff333540);
            c.drawRoundRect(62, 116, 595, 157, 20, 20, paint);
            c.drawRoundRect(458, 368, 1180, 422, 27, 27, paint);
        }
    }

    private float shownX() {
        return liveStyle == null ? tiltX : style.optics.horizontal(compareX);
    }

    private float shownY() {
        return liveStyle == null ? tiltY : style.optics.vertical(compareY);
    }

    private void drawSample(Canvas c, boolean source) {
        float tiltX = shownX();
        float tiltY = shownY();
        int paper = source ? 0xffe0e1e6 : light ? 0xffd9dce0 : 0xff0f1010;
        int cap = source ? 0xfffcfcfc : light ? 0xeaffffff : 0x2affffff;
        int ink = source || light ? 0xff191919 : 0xffededed;
        int accent = source ? 0xff26a86b : style.accent;
        paint.setColor(paper);
        if (!source) paint.setAlpha(255 - Math.round(style.transmission() * (light ? 66f : 111f)));
        c.drawRect(0, 0, WIDTH, HEIGHT, paint);
        if (!source && style.gradient != 0 && style.strength > 0) {
            float x = WIDTH * tiltX;
            float y = crop() * tiltY;
            int[] stops = GradientPalette.stops(style);
            paint.setShader(style.ramp != null
                    ? GradientPalette.nodeGradient(style.ramp, x, HEIGHT * tiltY, WIDTH, HEIGHT)
                    : switch (style.optics.shape()) {
                case 1 -> new RadialGradient(WIDTH * .52f + x, crop() * .47f + y, WIDTH * .60f,
                        stops, null, Shader.TileMode.CLAMP);
                case 2 -> new LinearGradient(x + 600, y, x + 220, y + 160, stops, null, Shader.TileMode.MIRROR);
                case 3 -> new LinearGradient(x, y, x + 38, crop() + y,
                        new int[]{stops[2], stops[0], stops[1], stops[3]},
                        new float[]{0, .44f, .55f, 1}, Shader.TileMode.CLAMP);
                case 4 -> new RadialGradient(x + 212, y + 160, WIDTH * .8f,
                        new int[]{stops[3], stops[1], stops[2], stops[0]}, null, Shader.TileMode.CLAMP);
                case 5 -> new LinearGradient(x, y, WIDTH + x, crop() + y,
                        new int[]{stops[3], stops[1], stops[0], stops[2]},
                        new float[]{0, .35f, .45f, 1}, Shader.TileMode.CLAMP);
                default -> style.gradient >= GlassStyle.FIRST_PAINTING
                        ? GradientPalette.painting(stops, x, y, WIDTH, crop())
                        : new LinearGradient(x, y, WIDTH + x, crop() + y, stops, null, Shader.TileMode.CLAMP);
            });
            paint.setAlpha(Math.round(style.tintStrength() * (light ? 74f : 64f)));
            c.drawRect(0, 0, WIDTH, HEIGHT, paint);
            paint.setShader(null);
        }
        // Keep the sample words above the whole flight path, not just the centre gap.
        int header = c.save();
        if (cat != null) c.translate(0, -23);
        paint.setColor(source || light ? 0xfffcfcfc : cap);
        // The candidate shader begins just below y=58. With the header
        // translated up, keep the entire tile inside that region (83 - 23 = 60).
        c.drawRoundRect(18, cat == null ? 71 : 83, 230, 184, 22, 22, paint);
        paint.setTextSize(cat == null ? 68 : 62);
        paint.setColor(accent);
        c.drawText("雾光", 124, 151, paint);
        paint.setColor(ink);
        c.drawText("午后", 362, 151, paint);
        c.drawText("微光", 598, 151, paint);
        c.drawText("五光十色", 912, 151, paint);
        c.restoreToCount(header);
        if (!showChrome) drawExpandArrow(c, ink);
        paint.setStyle(Paint.Style.FILL);
        float radius = source ? 17f : style.roundness * 3.5f;
        if (previewLayout == CatLayout.T9) {
            drawNineKeys(c, source, cap, ink, radius);
            return;
        }
        LinearGradient edge = !source && style.shine > 0 && (tiltX != 0 || tiltY != 0)
                ? new LinearGradient(-tiltX * 255, -tiltY * 400, tiltX * 255, tiltY * 400,
                0x70334a60, 0xe0ffffff, Shader.TileMode.CLAMP) : null;
        LinearGradient streak = null;
        if (!source && style.shine > 0 && pulse.motion.active()) {
            boolean tinted = style.gradient != 0 && style.strength > 0;
            int[] stops = GradientPalette.stops(style);
            int a = tinted ? stops[1] : Color.WHITE;
            int b = tinted ? stops[2] : Color.WHITE;
            streak = new LinearGradient(-48, -69, 48, 69,
                    new int[]{a, a & 0xffffff, b & 0xffffff, b},
                    new float[]{0, .36f, .64f, 1}, Shader.TileMode.CLAMP);
        }
        int count = compact && !expanded ? 2 : ROWS.length;
        for (int row = 0; row < count; row++) {
            String letters = ROWS[row];
            float y = previewLayout.centerY(row, 0f);
            if (row == 2) drawFunctionKey(c, 90, y, true, source, ink, radius);
            paint.setTextSize(67);
            for (int i = 0; i < letters.length(); i++) {
                float x = previewLayout.centerX(row, i);
                float amount = source ? 0f : pressAmount(x, y);
                int save = amount == 0f ? -1 : c.save();
                if (save >= 0) {
                    c.translate(0f, 7f * amount);
                    c.scale((108f - 14f * amount) / 108f, (153f - 14f * amount) / 153f, x, y);
                }
                paint.setColor(cap);
                c.drawRoundRect(x - 54, y - 78, x + 54, y + 75, radius, radius, paint);
                if (amount > 0f) {
                    paint.setColor(light ? 0xff0d1b27 : 0xff000000);
                    paint.setAlpha(Math.round((light ? 45f : 77f) * amount));
                    c.drawRoundRect(x - 53, y - 77, x + 53, y + 74, radius, radius, paint);
                }
                if (!source && style.shine > 0) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(3f);
                    paint.setColor(light ? 0xff93aabb : 0xffffffff);
                    paint.setAlpha(Math.round(style.edgeLight() * (light ? 22.5f : 42.5f)));
                    c.drawRoundRect(x - 53, y - 77, x + 53, y + 74, radius, radius, paint);
                    if (edge != null) {
                        int local = c.save();
                        c.translate(x, y);
                        paint.setShader(edge);
                        paint.setAlpha(Math.round(Math.min(1f, Math.abs(tiltX) * 4 + Math.abs(tiltY) * 5) * 220));
                        c.drawRoundRect(-53, -77, 53, 74, radius, radius, paint);
                        paint.setShader(null);
                        c.restoreToCount(local);
                    }
                    if (amount > 0f) {
                        paint.setStrokeWidth(4f);
                        paint.setColor(light ? 0xff71879a : Color.WHITE);
                        paint.setAlpha(Math.round(style.shine * 1.65f * amount));
                        c.drawLine(x - 33, y + 68, x + 33, y + 68, paint);
                    }
                    if (streak != null) {
                        float glow = x == pulse.motion.glowX && y == pulse.motion.glowY
                                ? pulse.motion.glow
                                : style.gradient != 0 && style.strength > 0 ? amount : 0f;
                        if (glow > 0f) {
                            int local = c.save();
                            c.translate(x, y);
                            paint.setShader(streak);
                            paint.setStrokeWidth(4f);
                            paint.setAlpha(Math.round(Math.min(1f, style.edgeLight()) * glow * 195));
                            c.drawRoundRect(-53, -77, 53, 74, radius, radius, paint);
                            paint.setShader(null);
                            c.restoreToCount(local);
                        }
                    }
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setColor(ink);
                c.drawText(letters, i, i + 1, x, y + 23, paint);
                if (save >= 0) c.restoreToCount(save);
            }
            if (row == 2) drawFunctionKey(c, 1182, y, false, source, ink, radius);
        }
        if (expanded) drawBottomRow(c, source, cap, ink, radius);
    }

    private void drawNineKeys(Canvas c, boolean source, int cap, int ink, float radius) {
        int rows = compact && !expanded ? 2 : NINE_KEYS.length;
        float bottom = previewLayout.centerY(rows - 1, 0f) + 78;
        paint.setColor(source ? 0xffb7bcc4 : light ? 0xffe7ebef : 0x42ffffff);
        c.drawRoundRect(15, 203, 226, bottom, radius, radius, paint);
        paint.setColor(ink);
        paint.setTextSize(52);
        for (int i = 0; i < PUNCTUATION.length; i++) {
            float y = 203 + (i + .5f) * (bottom - 203) / PUNCTUATION.length;
            c.drawText(PUNCTUATION[i], 120, y + 18, paint);
            if (i > 0) {
                float edge = 203 + i * (bottom - 203) / PUNCTUATION.length;
                paint.setAlpha(38);
                c.drawRect(18, edge - 1, 223, edge + 1, paint);
                paint.setColor(ink);
            }
        }
        for (int row = 0; row < rows; row++) {
            float y = previewLayout.centerY(row, 0f);
            paint.setTextSize(56);
            for (int col = 0; col < previewLayout.columns(row); col++) {
                float x = previewLayout.centerX(row, col);
                paint.setColor(cap);
                c.drawRoundRect(x - 123, y - 81, x + 122, y + 78, radius, radius, paint);
                paint.setColor(ink);
                c.drawText(NINE_KEYS[row][col], x, y + 19, paint);
            }
            if (row == 0) drawFunctionKey(c, 1150.5f, y, false, source, ink, radius);
            else drawBottomKey(c, 1150.5f, y, 211, row == 1 ? "重输" : "☺", source, cap, ink, radius);
        }
        if (expanded) {
            drawBottomKey(c, 120.5f, 827, 211, "符号", source, cap, ink, radius);
            drawBottomKey(c, 328.5f, 827, 163, "123", source, cap, ink, radius);
            drawBottomKey(c, 636, 827, 410, "空格", source, cap, ink, radius);
            drawBottomKey(c, 943, 827, 162, "拼", source, cap, ink, radius);
            drawBottomKey(c, 1150.5f, 827, 211, "确定", source, cap, ink, radius);
        }
    }

    /** 独立胶囊样式的底排展开/收起按钮，与候选栏箭头明确区分。 */
    private void drawExpandBadge(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(light ? 0xccffffff : 0x55223042);
        c.drawRoundRect(1122, 82, 1244, 174, 46, 46, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(light ? 0x26182d37 : 0x38ffffff);
        c.drawRoundRect(1122, 82, 1244, 174, 46, 46, paint);
        drawExpandArrow(c, light ? 0xff182d37 : 0xffeff4fc);
    }

    private void drawExpandArrow(Canvas c, int ink) {
        paint.setColor(ink);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(10);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        path.rewind();
        if (expanded) {
            path.moveTo(1157, 141);
            path.lineTo(1183, 115);
            path.lineTo(1209, 141);
        } else {
            path.moveTo(1157, 115);
            path.lineTo(1183, 141);
            path.lineTo(1209, 115);
        }
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawFunctionKey(Canvas c, float x, float y, boolean shift, boolean source, int ink, float radius) {
        int face = !shift && trackingDelete ? 0xfffcfcfc : 0xffb7bcc4;
        paint.setColor(source ? face : light ? 0xffdae1e9 : 0x48ffffff);
        float half = previewLayout == CatLayout.T9 ? 105.5f : 76f;
        c.drawRoundRect(x - half, y - 78, x + half, y + 75, radius, radius, paint);
        int save = c.save();
        c.translate(x, y - 2);
        paint.setColor(ink);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(5.5f);
        path.rewind();
        if (shift) {
            path.moveTo(-30, 4);
            path.lineTo(0, -26);
            path.lineTo(30, 4);
            path.lineTo(13, 4);
            path.lineTo(13, 26);
            path.lineTo(-13, 26);
            path.lineTo(-13, 4);
        } else if (!source && backspaceIcon && previewLayout == CatLayout.QWERTY) {
            c.translate(-0.5f, 2f);
            Paint.Join join = paint.getStrokeJoin();
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(5.4f);
            path.addArc(-20.75f, -26.5f, 32.25f, 26.5f, 218f, 284f);
            path.lineTo(5.75f, 0);
            path.close();
            c.drawPath(path, paint);
            paint.setStrokeJoin(join);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(-28.85f, 0, 6.35f, paint);
            c.drawOval(2.85f, -18f, 10.85f, -9.3f, paint);
            c.restoreToCount(save);
            return;
        } else {
            path.moveTo(-33, 0);
            path.lineTo(-14, -22);
            path.lineTo(30, -22);
            path.lineTo(30, 22);
            path.lineTo(-14, 22);
            c.drawLine(-3, -10, 17, 10, paint);
            c.drawLine(-3, 10, 17, -10, paint);
        }
        path.close();
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        c.restoreToCount(save);
    }

    private void drawBottomRow(Canvas c, boolean source, int cap, int ink, float radius) {
        float y = 837f;
        drawBottomKey(c, 100.5f, y, 167, "123", source, cap, ink, radius);
        drawBottomKey(c, 256, y, 105, "☺", source, cap, ink, radius);
        drawBottomKey(c, 381, y, 105, "，", source, cap, ink, radius);
        drawBottomKey(c, 651.5f, y, 393, "空格", source, cap, ink, radius);
        drawBottomKey(c, 928.5f, y, 121, "拼", source, cap, ink, radius);
        drawBottomKey(c, 1132.5f, y, 247, "确定", source, cap, ink, radius);
    }

    private void drawBottomKey(Canvas c, float x, float y, float width, String label,
                               boolean source, int cap, int ink, float radius) {
        boolean plain = "空格".equals(label) || (previewLayout == CatLayout.T9
                && ("123".equals(label) || "拼".equals(label)));
        paint.setColor(plain ? cap : source ? 0xffb7bcc4 : light ? 0xffe7ebef : 0x42ffffff);
        c.drawRoundRect(x - width / 2, y - 78, x + width / 2, y + 75, radius, radius, paint);
        paint.setColor(ink);
        if ("☺".equals(label)) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5f);
            c.drawCircle(x, y, 28f, paint);
            c.drawArc(x - 17, y - 15, x + 17, y + 16, 25f, 130f, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(x - 9, y - 8, 3.4f, paint);
            c.drawCircle(x + 9, y - 8, 3.4f, paint);
            return;
        }
        paint.setTextSize(label.length() > 1 ? 42 : 54);
        c.drawText(label, x, y + 20, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (liveStyle != null) return false;
        switch (gesture.action(event.getActionMasked(), event.getPointerCount())) {
            case PreviewGesture.IGNORE -> { return true; }
            case MotionEvent.ACTION_DOWN -> {
                startX = tiltX;
                startY = tiltY;
                downX = event.getX();
                downY = event.getY();
                expandDown = expandAt(downX, downY);
                dragTilt = false;
                if (backspaceAt(downX, downY)) {
                    flow.typing();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    deletePressed(true);
                } else if (!expandDown && pressAt(downX, downY)) {
                    flow.typing();
                    trackingPress = true;
                    setPressed(pressEnabled);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!dragTilt && !expandDown && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                    dragTilt = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    cancelPress();
                }
                if (dragTilt) {
                    dragTiltX = Math.max(-0.22f, Math.min(0.22f, startX + dx / getWidth() * 0.44f));
                    dragTiltY = Math.max(-0.18f, Math.min(0.18f, startY + dy / getHeight() * 0.36f));
                    applyTilt();
                } else if (trackingDelete) {
                    bite.selected(-dy > 90f * getHeight() / crop());
                } else if (trackingPress) {
                    if (!pressAt(event.getX(), event.getY())) {
                        pulse.cancel();
                        if (cat != null) cat.up();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                if (dragTilt) {
                    dragTilt = false;
                    draft = true;
                    dragTiltX = Math.round(dragTiltX * 1000) * .001f;
                    dragTiltY = Math.round(dragTiltY * 1000) * .001f;
                    applyTilt();
                    updateFlow();
                    if (onDraft != null) onDraft.run();
                } else if (trackingDelete) {
                    deletePressed(false);
                } else if (expandDown && expandAt(event.getX(), event.getY())) {
                    performClick();
                } else if (trackingPress) {
                    trackingPress = false;
                    setPressed(false);
                    flow.typing();
                    pulse.up();
                    if (cat != null) cat.up();
                }
                expandDown = false;
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                if (dragTilt) {
                    dragTilt = false;
                    dragTiltX = startX;
                    dragTiltY = startY;
                    applyTilt();
                }
                dragTilt = false;
                expandDown = false;
                cancelPress();
                return true;
            }
            default -> {
                return trackingPress || trackingDelete;
            }
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        setExpanded(!expanded);
        if (onExpansion != null) onExpansion.run();
        return true;
    }

    private boolean expandAt(float x, float y) {
        if (getWidth() <= 0 || getHeight() <= 0) return false;
        float u = x * WIDTH / getWidth();
        float v = y * crop() / getHeight() + TOP;
        return u >= 1090f && v <= 198f;
    }

    private boolean pressAt(float x, float y) {
        if ((!pressEnabled && cat == null) || getWidth() <= 0 || getHeight() <= 0) return false;
        float u = x * WIDTH / getWidth();
        float v = y * crop() / getHeight() + TOP;
        int count = compact && !expanded ? 2 : ROWS.length;
        if (previewLayout == CatLayout.T9) {
            int slot = previewLayout.slot(u, v, 0f);
            if (slot < 0 || slot / 10 >= count) return false;
            return pressKey(slot / 10, slot % 10);
        }
        for (int row = 0; row < count; row++) {
            float cy = previewLayout.centerY(row, 0f);
            if (Math.abs(v - cy) > 77f) continue;
            for (int i = 0; i < previewLayout.columns(row); i++) {
                if (Math.abs(u - previewLayout.centerX(row, i)) <= 55f) return pressKey(row, i);
            }
        }
        return false;
    }

    private boolean pressKey(int row, int column) {
        float x = previewLayout.centerX(row, column), y = previewLayout.centerY(row, 0f);
        if (pressEnabled) pulse.down(x, y);
        if (cat != null) cat.down(x, y);
        return true;
    }

    private float pressAmount(float x, float y) {
        if (!pulse.motion.active() || x != pulse.motion.x || y != pulse.motion.y) return 0f;
        return Math.max(-0.16f, Math.min(1f, pulse.motion.depth));
    }

    private boolean backspaceAt(float x, float y) {
        if (previewLayout != CatLayout.QWERTY || !backspaceIcon || !pressEnabled || !useShader
                || (compact && !expanded) || getWidth() <= 0 || getHeight() <= 0) return false;
        return Math.abs(x * WIDTH / getWidth() - 1182f) <= 76f
                && Math.abs(y * crop() / getHeight() + TOP - 651f) <= 76f;
    }

    private void deletePressed(boolean down) {
        trackingDelete = down;
        keyboard.discardDisplayList();
        invalidate();
        bite.pressed(down);
    }

    private void cancelPress() {
        trackingPress = false;
        if (cat != null) cat.cancel();
        if (trackingDelete) deletePressed(false);
        bite.cancel();
        setPressed(false);
        pulse.cancel();
    }
}
