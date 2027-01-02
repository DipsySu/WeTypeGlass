package io.github.wetypeglass;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.ArrayList;

/** 预览键盘的静态键帽几何、矢量符号绘制与动态查找图装配。 */
final class KeyboardPreviewPainter {
    static final int WIDTH = 1272;
    static final int HEIGHT = 1008;
    static final String[] ROWS = {"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};

    private KeyboardPreviewPainter() {}

    static float rowY(int row) {
        return row == 0 ? 281f : row == 1 ? 466f : 651f;
    }

    static float keyX(int row, int index) {
        return switch (row) {
            case 0 -> 69f + 126f * index + Math.min(index, 1);
            case 1 -> 131f + 126f * index;
            default -> 256f + 126f * index + Math.min(index, 2);
        };
    }

    /** 将示例键盘的真实按键矩形列表注入动态查找图，使预览与实际输入法共用同一渲染管线。 */
    static void bindPreviewKeys(GlassMaterial target, boolean compact, boolean expanded) {
        ArrayList<KeySpec> keys = new ArrayList<>(36);
        int count = compact && !expanded ? 2 : ROWS.length;
        for (int row = 0; row < count; row++) {
            String letters = ROWS[row];
            float y = rowY(row);
            if (row == 2) {
                keys.add(new KeySpec(Math.round(90 - 76), Math.round(y - 78),
                        Math.round(90 + 76), Math.round(y + 75), KeySpec.KIND_MODIFIER, "shift", true));
            }
            for (int i = 0; i < letters.length(); i++) {
                float x = keyX(row, i);
                keys.add(new KeySpec(Math.round(x - 54), Math.round(y - 78),
                        Math.round(x + 54), Math.round(y + 75), KeySpec.KIND_LETTER,
                        String.valueOf(letters.charAt(i)), true));
            }
            if (row == 2) {
                keys.add(new KeySpec(Math.round(1182 - 76), Math.round(y - 78),
                        Math.round(1182 + 76), Math.round(y + 75), KeySpec.KIND_DELETE, "delete", true));
            }
        }
        if (expanded) {
            float y = 837f;
            addBottomSpec(keys, 100.5f, y, 167, KeySpec.KIND_MODIFIER, "123");
            addBottomSpec(keys, 256f, y, 105, KeySpec.KIND_MODIFIER, "emoji");
            addBottomSpec(keys, 381f, y, 105, KeySpec.KIND_LETTER, "comma");
            addBottomSpec(keys, 651.5f, y, 393, KeySpec.KIND_SPACE, "space");
            addBottomSpec(keys, 928.5f, y, 121, KeySpec.KIND_MODIFIER, "lang");
            addBottomSpec(keys, 1132.5f, y, 247, KeySpec.KIND_ACTION, "enter");
        }
        long hash = KeySpec.layoutHash(keys, WIDTH, HEIGHT);
        target.setKeyLayout(keys, WIDTH, HEIGHT, hash);
    }

    private static void addBottomSpec(ArrayList<KeySpec> out, float cx, float cy,
                                      float width, int kind, String id) {
        out.add(new KeySpec(Math.round(cx - width * 0.5f), Math.round(cy - 78),
                Math.round(cx + width * 0.5f), Math.round(cy + 75), kind, id, true));
    }

    /** 独立胶囊样式的底排展开/收起按钮。 */
    static void drawExpandBadge(Canvas c, Paint paint, Path path, boolean light, boolean expanded) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(light ? 0xccffffff : 0x55223042);
        c.drawRoundRect(1122, 82, 1244, 174, 46, 46, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(light ? 0x26182d37 : 0x38ffffff);
        c.drawRoundRect(1122, 82, 1244, 174, 46, 46, paint);
        drawExpandArrow(c, paint, path, light ? 0xff182d37 : 0xffeff4fc, expanded);
    }

    static void drawExpandArrow(Canvas c, Paint paint, Path path, int ink, boolean expanded) {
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

    static void drawFunctionKey(Canvas c, Paint paint, Path path, float x, float y,
                                boolean shift, boolean source, boolean light,
                                boolean trackingDelete, boolean backspaceIcon, int ink, float radius) {
        int face = !shift && trackingDelete ? 0xfffcfcfc : 0xffb7bcc4;
        paint.setColor(source ? face : light ? 0xffdae1e9 : 0x48ffffff);
        c.drawRoundRect(x - 76, y - 78, x + 76, y + 75, radius, radius, paint);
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
        } else if (!source && backspaceIcon) {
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

    static void drawBottomRow(Canvas c, Paint paint, boolean source, boolean light, int cap, int ink, float radius) {
        float y = 837f;
        drawBottomKey(c, paint, 100.5f, y, 167, "123", source, light, cap, ink, radius);
        drawBottomKey(c, paint, 256, y, 105, "☺", source, light, cap, ink, radius);
        drawBottomKey(c, paint, 381, y, 105, "，", source, light, cap, ink, radius);
        drawBottomKey(c, paint, 651.5f, y, 393, "空格", source, light, cap, ink, radius);
        drawBottomKey(c, paint, 928.5f, y, 121, "拼", source, light, cap, ink, radius);
        drawBottomKey(c, paint, 1132.5f, y, 247, "确定", source, light, cap, ink, radius);
    }

    private static void drawBottomKey(Canvas c, Paint paint, float x, float y, float width, String label,
                                      boolean source, boolean light, int cap, int ink, float radius) {
        paint.setColor("空格".equals(label) ? cap : source ? 0xffb7bcc4 : light ? 0xffe7ebef : 0x42ffffff);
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
}
