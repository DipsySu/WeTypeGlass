package io.github.wetypeglass;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Offline only. A schedule uses stable, local IDs, never a display name or an app ID. */
final class RotationStudy {
    interface Schedule {
        ThemeSettings choose(LocalDateTime now, Map<Long,ThemeSettings> saved, ThemeSettings manual);
    }

    // Use calendar days, so changing the length of a day does not shift the rotation.
    record Daily(LocalDate anchor, List<Long> sequence) implements Schedule {
        Daily {
            Objects.requireNonNull(anchor);
            sequence = List.copyOf(sequence);
        }

        @Override public ThemeSettings choose(LocalDateTime now, Map<Long,ThemeSettings> saved, ThemeSettings manual) {
            if (sequence.isEmpty()) return manual;
            long offset = now.toLocalDate().toEpochDay() - anchor.toEpochDay();
            long id = sequence.get(Math.floorMod(offset,sequence.size()));
            return saved.getOrDefault(id,manual);
        }
    }

    // Night is one uninterrupted slot from 21:00 through 04:59.
    record Periods(Map<Integer,Long> assignments) implements Schedule {
        Periods { assignments = Map.copyOf(assignments); }

        @Override public ThemeSettings choose(LocalDateTime now, Map<Long,ThemeSettings> saved, ThemeSettings manual) {
            Long id = assignments.get(DayCycle.at(DayCycle.AUTO,now.getHour()));
            return id == null ? manual : saved.getOrDefault(id,manual);
        }
    }

    record Settings(ThemeSettings manual, Map<Long,ThemeSettings> saved, Schedule schedule) {
        Settings {
            Objects.requireNonNull(manual);
            saved = Map.copyOf(saved);
        }

        ThemeSettings resolve(LocalDateTime now) {
            ThemeSettings chosen = schedule == null ? manual : schedule.choose(now,saved,manual);
            // Resolve the appearance and its optical phase at the same instant.
            return new ThemeSettings(chosen.mode,chosen.light.atHour(now.getHour()),
                    chosen.dark.atHour(now.getHour()),chosen.press);
        }
    }

    private ThemeSettings visible;

    // Several callbacks can announce the same visible keyboard. Don't read the
    // clock, consult favourites, or reselect a theme until it actually closes.
    ThemeSettings open(Supplier<Settings> settings, Supplier<LocalDateTime> clock) {
        if (visible == null) visible = settings.get().resolve(clock.get());
        return visible;
    }

    void close() { visible = null; }
}
