package io.github.wetypeglass;

import java.util.ArrayList;
import java.util.List;

/** 单次设置会话内的撤销/重做历史栈，最多保留最近 30 步。 */
final class StudioHistory {
    private static final int MAX_STEPS = 30;

    private final ThemeSettings original;
    private final List<Snapshot> snapshots = new ArrayList<>();
    private int position;

    // Keep dormant custom stops and photo pigments local to this visit.
    private record Snapshot(ThemeSettings theme, RecentColors.Pick light, RecentColors.Pick dark) {
        private static RecentColors.Pick carry(GlassStyle next, RecentColors.Pick previous) {
            if (next.gradient == GlassStyle.CUSTOM)
                return next.ramp!=null || next.photo!=null ? RecentColors.Pick.from(next) : null;
            return previous != null && previous.first()==next.hue1 && previous.second()==next.hue2 ? previous : null;
        }

        Snapshot next(ThemeSettings value) {
            return new Snapshot(value,carry(value.light,light),carry(value.dark,dark));
        }
    }

    StudioHistory(ThemeSettings initial) {
        original = initial == null ? ThemeSettings.DEFAULT : initial;
        snapshots.add(new Snapshot(original,Snapshot.carry(original.light,null),Snapshot.carry(original.dark,null)));
    }

    ThemeSettings original() { return original; }

    ThemeSettings current() { return snapshots.get(position).theme(); }

    GlassStyle customStyle(boolean light) {
        Snapshot active = snapshots.get(position);
        GlassStyle s = active.theme().forLight(light);
        if (s.gradient == GlassStyle.CUSTOM) return s;
        RecentColors.Pick pick = light ? active.light() : active.dark();
        if (pick != null) return pick.photo()!=null ? s.withPhoto(pick.photo()) : s.withRamp(pick.ramp());
        return new GlassStyle(s.mode,s.transparency,s.blur,s.roundness,s.shine,s.accent,
                GlassStyle.CUSTOM,s.strength,s.hue1,s.hue2,s.gravity,s.optics);
    }

    /** Adds a completed edit. Repeating the current value preserves the redo branch. */
    void record(ThemeSettings next) {
        if (next == null || current().equals(next)) return;
        append(snapshots.get(position).next(next));
    }

    // Restoring defaults discards both saved custom palettes, even when
    // the visible preset and its two endpoints are already the defaults.
    void reset() { append(new Snapshot(ThemeSettings.DEFAULT,null,null)); }

    private void append(Snapshot next) {
        if (snapshots.get(position).equals(next)) return;
        while (snapshots.size() > position + 1) snapshots.remove(snapshots.size() - 1);
        snapshots.add(next);
        position = snapshots.size() - 1;
        // Keep the most recent 30 reversible edits. original() is intentionally
        // retained separately for the hold-to-compare interaction.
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
