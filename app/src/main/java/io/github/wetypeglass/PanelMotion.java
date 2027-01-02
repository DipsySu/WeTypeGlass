package io.github.wetypeglass;

/** 将功能区三层交叉淡入淡出投影为单页可见切换，避免双页重叠闪烁。 */
final class PanelMotion {
    private float previous = -1f;
    private int direction;
    private boolean fresh = true;
    private float originalY, offset;

    void reset() { previous = -1f; direction = 0; fresh = true; }

    // 同一帧内重复回调会看到已改写的不透明值，需识别为自有状态而非方向反转。
    boolean owns(float grid, float mask, float keys, float y) {
        return direction != 0 && grid == (direction > 0 ? 1f : 0f)
                && mask == 1f-grid && keys == mask && y == offset;
    }

    int sample(float grid, float mask, float keys, float y, int height) {
        if (owns(grid,mask,keys,y)) return 0;
        // 仅接管纵向位制约 10% 页高的功能区切换，放行横向翻页与其他淡入淡出。
        if (!(height > 0 && grid >= 0f && grid <= 1f && keys >= 0f && keys <= 1f
                && Math.abs(grid+keys-1f) < 0.001f && mask == keys
                && y <= 0f && Math.abs(y+0.10f*height*keys) < 0.03f*height*keys+1f)) {
            fresh = false;
            previous = -1f;
            direction = 0;
            return 0;
        }
        // 双页与遮罩仅在切页期间同时可见，首端点即可确定切换方向。
        if (grid == 0f || grid == 1f) {
            if (fresh) direction = grid == 0f ? 1 : -1;
            else if (previous != grid) direction = 0;
        } else if (previous < 0f) direction = 0;
        else if (grid != previous) direction = grid > previous ? 1 : -1;
        fresh = false;
        previous = grid;
        originalY = y;
        // 保持首行不顶到工具栏，沿宿主动画曲线提前收稳。
        offset = direction > 0 ? y * keys * keys / 3f : y;
        return direction;
    }

    float offset() { return offset; }
    int direction() { return direction; }
    float originalGrid() { return previous; }
    float originalY() { return originalY; }
}
