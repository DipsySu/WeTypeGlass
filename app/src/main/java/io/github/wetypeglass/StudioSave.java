package io.github.wetypeglass;

import java.util.function.Consumer;

/** 在主线程跟踪一个设置的串行写入，保留最后一次成功保存的值供失败后重试。 */
final class StudioSave<T> {
    private T persisted;
    private T pending;
    private long revision;
    private long confirmed;

    StudioSave(T initial) {
        persisted = initial;
    }

    /** 已经保存或最后一次排队的值相同时返回 null，否则返回本次写入的完成回调。 */
    Consumer<Boolean> begin(T target) {
        if (target.equals(pending != null ? pending : persisted)) return null;
        pending = target;
        long id = ++revision;
        return ok -> {
            if (Boolean.TRUE.equals(ok) && id > confirmed) {
                persisted = target;
                confirmed = id;
            }
            // B → A → B 时，第一次 B 的回调不能清掉最后一次 B。
            if (id == revision) pending = null;
        };
    }
}
