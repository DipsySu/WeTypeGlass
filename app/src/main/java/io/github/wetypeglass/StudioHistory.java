package io.github.wetypeglass;

import java.util.ArrayList;
import java.util.List;

/** 单次设置会话内的撤销/重做历史栈，最多保留最近 30 步。 */
final class StudioHistory {
    private static final int MAX_STEPS = 30;

    private final ThemeSettings original;
    private final List<ThemeSettings> snapshots = new ArrayList<>();
    private int position;

    StudioHistory(ThemeSettings initial) {
        original = initial == null ? ThemeSettings.DEFAULT : initial;
        snapshots.add(original);
    }

    ThemeSettings original() { return original; }

    ThemeSettings current() { return snapshots.get(position); }

    /** 记录一次已完成编辑；重复写入当前值时不清空重做分支。 */
    void record(ThemeSettings next) {
        if (next == null || current().equals(next)) return;
        while (snapshots.size() > position + 1) snapshots.remove(snapshots.size() - 1);
        snapshots.add(next);
        position = snapshots.size() - 1;
        // 仅保留最近 30 步可撤销编辑，original() 独立保存供按住对比使用。
        if (snapshots.size() > MAX_STEPS + 1) {
            snapshots.remove(0);
            position--;
        }
    }

    boolean canUndo() { return position > 0; }

    boolean canRedo() { return position + 1 < snapshots.size(); }

    ThemeSettings undo() {
        if (canUndo()) position--;
        return current();
    }

    ThemeSettings redo() {
        if (canRedo()) position++;
        return current();
    }
}
