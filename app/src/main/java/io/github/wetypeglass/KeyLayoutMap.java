package io.github.wetypeglass;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Shader;

import java.util.Arrays;
import java.util.List;

/**
 * 紧凑双表键帽几何查找图（API 33+ FILTER_MODE_NEAREST，零尺寸归一化耦合）：
 * - keyGrid（320×160，每格固定 10×10 真实像素，覆盖最大 3200×1600 手机/平板横屏键盘区域）：
 *   R=键帽索引(1..255)，G=键帽类型(1..6)，B=标志位，A=255；
 *   复用实例级纯整数数组光栅化（零每帧大数组 GC 与逐像素 JNI 拷贝），先铺外扩阴影区再覆写精确键帽主体。
 * - keyTable（256×2，2 KB）：以 12-bit × 2 直接存储每个键帽的精确整数像素坐标 (left, top) 与 (right, bottom)。
 * 仅在布局指纹变更时分配新不可变 Bitmap（DENSITY_NONE），避免原地修改已上传 GPU 的纹理缓存。
 */
final class KeyLayoutMap {
    static final int CELL_PX = 10;
    static final int GRID_W = 320;
    static final int GRID_H = 160;
    static final int TABLE_W = 256;
    static final int TABLE_H = 2;
    static final int MAX_KEYS = 255;

    static final int FLAG_PRESSABLE = 1 << 0;
    static final int FLAG_SCROLLED_TOOL = 1 << 1;

    private static BitmapShader emptyGridShader;
    private static BitmapShader emptyTableShader;

    private final int[] gridPixels = new int[GRID_W * GRID_H];
    private final int[] tablePixels = new int[TABLE_W * TABLE_H];
    private BitmapShader gridShader;
    private BitmapShader tableShader;
    private long lastHash = Long.MIN_VALUE;
    private boolean hasKeys;

    static BitmapShader emptyGrid() {
        if (emptyGridShader == null) {
            Bitmap b = createDataBitmap(1, 1);
            b.setPixel(0, 0, Color.rgb(0, 0, 0));
            emptyGridShader = nearestShader(b);
        }
        return emptyGridShader;
    }

    static BitmapShader emptyTable() {
        if (emptyTableShader == null) {
            Bitmap b = createDataBitmap(1, 1);
            b.setPixel(0, 0, Color.rgb(0, 0, 0));
            emptyTableShader = nearestShader(b);
        }
        return emptyTableShader;
    }

    /** 将两个 12-bit 整数 [0, 4095] 打包进不透明 RGB 像素（A=255），零 premultiplied alpha 精度损失。 */
    static int packPair12(int a, int b) {
        int ca = Math.max(0, Math.min(4095, a));
        int cb = Math.max(0, Math.min(4095, b));
        int r = (ca >>> 4) & 0xFF;
        int g = ((ca & 0xF) << 4) | ((cb >>> 8) & 0xF);
        int bl = cb & 0xFF;
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static int unpackFirst12(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        return (r << 4) | (g >>> 4);
    }

    static int unpackSecond12(int argb) {
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return ((g & 0xF) << 8) | b;
    }

    /**
     * 更新查找图；返回 true 表示内容发生变化，需重新绑定到着色器。
     */
    boolean update(List<KeySpec> keys, int sheetWidth, int sheetHeight, int toolClipL, int toolClipR, long hash) {
        if (keys == null || keys.isEmpty() || sheetWidth <= 0 || sheetHeight <= 0) {
            boolean changed = hasKeys || lastHash != 0L;
            hasKeys = false;
            lastHash = 0L;
            return changed;
        }
        if (hasKeys && lastHash == hash && gridShader != null && tableShader != null) {
            return false;
        }

        int emptyCode = 0xFF000000;
        Arrays.fill(gridPixels, emptyCode);
        Arrays.fill(tablePixels, emptyCode);

        int count = Math.min(keys.size(), MAX_KEYS);
        int clipMin = Math.max(0, toolClipL);
        int clipMax = toolClipR > clipMin ? Math.min(sheetWidth, toolClipR) : sheetWidth;
        // 第一遍：写入外扩阴影归属区 + 写入精确整数像素坐标表
        for (int i = 0; i < count; i++) {
            KeySpec k = keys.get(i);
            int idx = i + 1;
            int flags = (k.pressable ? FLAG_PRESSABLE : 0)
                    | (k.scrolledTool ? FLAG_SCROLLED_TOOL : 0);
            int code = 0xFF000000 | (idx << 16) | ((k.kind & 0xFF) << 8) | (flags & 0xFF);

            int drawL = k.scrolledTool ? Math.max(clipMin, k.left) : k.left;
            int drawR = k.scrolledTool ? Math.min(clipMax, k.right) : k.right;
            int padX = k.kind == KeySpec.KIND_PASSTHROUGH ? 0 : (k.scrolledTool ? 2 : 8);
            int padY = k.kind == KeySpec.KIND_PASSTHROUGH ? 0 : 8;
            int gl = Math.max(0, (drawL - padX) / CELL_PX);
            int gt = Math.max(0, (k.top - padY) / CELL_PX);
            int gr = Math.min(GRID_W - 1, (drawR + padX) / CELL_PX);
            int gb = Math.min(GRID_H - 1, (k.bottom + padY) / CELL_PX);
            fillRect(gridPixels, gl, gt, gr, gb, code);

            tablePixels[idx] = packPair12(Math.max(0, k.left), Math.max(0, k.top));
            tablePixels[TABLE_W + idx] = packPair12(Math.max(0, k.right), Math.max(0, k.bottom));
        }

        // 第二遍：以精确键帽主体覆写，确保任何键帽内部像素 100% 属于自身不被邻键阴影区抢占。
        for (int i = 0; i < count; i++) {
            KeySpec k = keys.get(i);
            int idx = i + 1;
            int flags = (k.pressable ? FLAG_PRESSABLE : 0)
                    | (k.scrolledTool ? FLAG_SCROLLED_TOOL : 0);
            int code = 0xFF000000 | (idx << 16) | ((k.kind & 0xFF) << 8) | (flags & 0xFF);

            int drawL = k.scrolledTool ? Math.max(clipMin, k.left) : k.left;
            int drawR = k.scrolledTool ? Math.min(clipMax, k.right) : k.right;
            if (drawR <= drawL) continue;
            int gl = Math.max(0, drawL / CELL_PX);
            int gt = Math.max(0, k.top / CELL_PX);
            int gr = Math.min(GRID_W - 1, Math.max(gl, (drawR - 1) / CELL_PX));
            int gb = Math.min(GRID_H - 1, Math.max(gt, (k.bottom - 1) / CELL_PX));
            fillRect(gridPixels, gl, gt, gr, gb, code);
        }

        Bitmap gridBitmap = createDataBitmap(GRID_W, GRID_H);
        gridBitmap.setPixels(gridPixels, 0, GRID_W, 0, 0, GRID_W, GRID_H);
        Bitmap tableBitmap = createDataBitmap(TABLE_W, TABLE_H);
        tableBitmap.setPixels(tablePixels, 0, TABLE_W, 0, 0, TABLE_W, TABLE_H);

        gridShader = nearestShader(gridBitmap);
        tableShader = nearestShader(tableBitmap);
        hasKeys = true;
        lastHash = hash;
        return true;
    }

    private static void fillRect(int[] pixels, int l, int t, int r, int b, int color) {
        for (int y = t; y <= b; y++) {
            int row = y * GRID_W;
            for (int x = l; x <= r; x++) {
                pixels[row + x] = color;
            }
        }
    }

    boolean active() {
        return hasKeys && gridShader != null && tableShader != null;
    }

    BitmapShader gridShader() {
        return active() ? gridShader : emptyGrid();
    }

    BitmapShader tableShader() {
        return active() ? tableShader : emptyTable();
    }

    void clear() {
        hasKeys = false;
        lastHash = Long.MIN_VALUE;
    }

    private static Bitmap createDataBitmap(int width, int height) {
        Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        b.setDensity(Bitmap.DENSITY_NONE);
        return b;
    }

    private static BitmapShader nearestShader(Bitmap bitmap) {
        BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setFilterMode(BitmapShader.FILTER_MODE_NEAREST);
        return shader;
    }
}
