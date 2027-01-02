package io.github.wetypeglass;

/** 跨配置变化保留编辑和写入进度，不持有窗口、控件或 Activity。 */
record StudioSession(ThemeSettings theme, StudioHistory history, StudioSave<ThemeSettings> themeSaves,
                     boolean backspaceIcon, StudioSave<Boolean> backspaceSaves,
                     boolean keyCat, StudioSave<Boolean> catSaves) {
    static StudioSession restore(StudioSession previous, ThemeSettings stored, boolean icon, boolean cat) {
        if (previous == null) {
            return new StudioSession(stored, new StudioHistory(stored), new StudioSave<>(stored),
                    icon, new StudioSave<>(icon), cat, new StudioSave<>(cat));
        }
        ThemeSettings current = previous.themeSaves.restore(previous.theme, stored);
        StudioHistory history = previous.history;
        if (current.equals(previous.theme)) history.record(current);
        else history = new StudioHistory(current);
        return new StudioSession(current, history, previous.themeSaves,
                previous.backspaceSaves.restore(previous.backspaceIcon, icon), previous.backspaceSaves,
                previous.catSaves.restore(previous.keyCat, cat), previous.catSaves);
    }
}
