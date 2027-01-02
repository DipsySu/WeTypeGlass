"""Compare isolated long presses using numeric InputMethod framestats only.

Record begin before injecting one stationary swipe, end after release and
settling, idle after a further fixed observation window. Only frames between
the first and last input marks contribute to latency. Idle is window activity,
not evidence about a particular view or about deletion count.
"""
import argparse
import csv
import math
from pathlib import Path
import re
import statistics
import sys

from panel_frames import MS, VSYNC, read_frames


def delta(earlier, later):
    last = earlier[-1][VSYNC]
    if not any(row[VSYNC] == last for row in later):
        raise ValueError("lost framestats overlap")
    return [row for row in later if row[VSYNC] > last]


def isolate(before, after, idle, duration_ms):
    batch = delta(before, after)
    tail = delta(after, idle)
    marks = [i for i, row in enumerate(batch) if row["InputEventId"]]
    if len(marks) < 2 or any(row["InputEventId"] for row in tail):
        raise ValueError("need one isolated hold and an input-free observation")
    held = batch[marks[0]:marks[-1]+1]
    span = (held[-1][VSYNC] - held[0][VSYNC]) / MS
    if duration_ms <= 0 or abs(span-duration_ms) > 50:
        raise ValueError(f"unexpected input span {span:.1f} ms")
    for row in held:
        if row["Flags"] or not all(0 < row[field]-row[VSYNC] < 1000*MS
                                  for field in ("FrameDeadline","FrameCompleted")):
            raise ValueError("flagged or incomplete frame during hold")
    return held, len(tail)


def summarize(tag, batches):
    rows = [row for held, _ in batches for row in held]
    times = sorted((row["FrameCompleted"] - row[VSYNC])/MS for row in rows)
    late = sum(row["FrameCompleted"] > row["FrameDeadline"] for row in rows)
    return [tag, len(batches), len(times), f"{statistics.median(times):.3f}",
            f"{times[math.ceil(.95*len(times))-1]:.3f}", late,
            f"{100*late/len(times):.2f}", sum(n for _, n in batches)]


def measure(folder, tags, rounds, duration_ms):
    if rounds <= 0 or len(tags) != len(set(tags)):
        raise ValueError("use distinct captures and positive round counts")
    seen = set()
    result = []
    for tag in tags:
        if not re.fullmatch(r"[a-zA-Z0-9_-]+",tag):
            raise ValueError("expected a bare capture name")
        batches = []
        for i in range(1,rounds+1):  # zero is reserved for warm-up
            prefix = f"{tag}-{i}-hold-"
            try:
                before, after, idle = [read_frames(folder/(prefix+s+".csv"))
                                       for s in ("begin","end","idle")]
                held, count = isolate(before,after,idle,duration_ms)
                if any(row[VSYNC] in seen for row in held):
                    raise ValueError("repeated frame")
                seen.update(row[VSYNC] for row in held)
                batches.append((held,count))
            except ValueError as exc:
                raise ValueError(f"{prefix} {exc}") from exc
        result.append(summarize(tag,batches))
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder",type=Path)
    parser.add_argument("tags",nargs="+")
    parser.add_argument("--rounds",type=int,required=True)
    parser.add_argument("--duration-ms",type=int,required=True)
    options = parser.parse_args()
    try:
        rows = measure(options.folder, options.tags, options.rounds, options.duration_ms)
    except (OSError, ValueError) as error:
        parser.error(str(error))
    out = csv.writer(sys.stdout,lineterminator="\n")
    out.writerow(("group","rounds","frames","p50_ms","p95_ms","late","late_pct","idle_frames"))
    out.writerows(rows)


if __name__ == "__main__":
    main()
