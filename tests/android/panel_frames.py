"""Compare open/close frame timings from paired InputMethod framestats CSVs.

Read only the window's numeric CSV block, with its header. The first tap must
open the panel and the second must close it. Never infer direction from timing.
"""
import argparse
import csv
import statistics
import sys
from pathlib import Path

MS = 1_000_000
VSYNC = "IntendedVsync"
# Endpoints may overlap. In particular, the GPU tail is not total GPU work.
INTERVALS = {
    "budget": (VSYNC, "FrameDeadline"),
    "done": (VSYNC, "FrameCompleted"),
    "present": (VSYNC, "DisplayPresentTime"),
    "after_input": ("HandleInputStart", "FrameCompleted"),
    "draw": ("DrawStart", "SyncQueued"),
    "sync": ("SyncQueued", "IssueDrawCommandsStart"),
    "issue": ("IssueDrawCommandsStart", "SwapBuffers"),
    "gpu_tail": ("SwapBuffers", "GpuCompleted"),
}
FIELDS = {"Flags", "InputEventId"} | {k for pair in INTERVALS.values() for k in pair}


def read_frames(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if not FIELDS.issubset(reader.fieldnames or []):
            raise ValueError(f"{path.name}: missing framestats columns")
        frames = [{k: int(row[k]) for k in FIELDS} for row in reader
                  if row["Flags"] != "Flags"]
    if not frames or any(a[VSYNC] >= b[VSYNC] for a, b in zip(frames, frames[1:])):
        raise ValueError(f"{path.name}: missing or unordered window frames")
    return frames


def first_frames(before, after):
    last = before[-1][VSYNC]
    if not any(row[VSYNC] == last for row in after):
        raise ValueError("no overlap: window changed or frame history was overwritten")
    # Only accept isolated pairs. Extra taps, two taps in one burst or flagged
    # input frames must never silently move the measurement to a later frame.
    result = []
    previous = last
    burst_has_input = False
    for row in after:
        if row[VSYNC] <= last:
            continue
        if row[VSYNC] - previous > 300 * MS:
            burst_has_input = False
        previous = row[VSYNC]
        if not row["InputEventId"]:
            continue
        if burst_has_input or row["Flags"]:
            raise ValueError("ambiguous or flagged input frame")
        burst_has_input = True
        times = {key: (row[end] - row[start]) / MS
                 for key, (start, end) in INTERVALS.items()}
        if (any(not 0 <= value < 1000 for value in times.values())
                or any(times[key] == 0 for key in ("budget", "done", "present"))):
            raise ValueError("missing or invalid first-frame timestamps")
        result.append(times)
    if len(result) != 2:
        raise ValueError(f"expected two input bursts, got {len(result)}")
    return result


def measure(folder, tag, rounds):
    samples = {"open": [], "close": []}
    # Round zero is reserved for warm-up. Do not skip gaps in the capture.
    for run in range(1, rounds + 1):
        prefix = f"{tag}-{run}-panel"
        try:
            pair = first_frames(read_frames(folder / f"{prefix}-start.csv"),
                                read_frames(folder / f"{prefix}-end.csv"))
        except (TypeError, ValueError) as error:
            raise ValueError(f"{prefix}: {error}") from error
        for direction, row in zip(samples, pair):
            samples[direction].append(row)
    return samples


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("tags", nargs="+", help="capture names, e.g. before after")
    parser.add_argument("--rounds", type=int, default=12, help="pairs per tag excluding warm-up")
    args = parser.parse_args()
    if args.rounds < 1:
        parser.error("rounds must be positive")
    output = []
    for tag in args.tags:
        try:
            pairs = measure(args.folder, tag, args.rounds)
        except (OSError, ValueError) as error:
            parser.error(str(error))
        for direction, rows in pairs.items():
            late = sum(row["done"] > row["budget"] for row in rows)
            medians = [f"{statistics.median(row[k] for row in rows):.3f}" for k in INTERVALS]
            output.append([tag, direction, len(rows), late, *medians])
    writer = csv.writer(sys.stdout, lineterminator="\n")
    writer.writerow(["group", "direction", "count", "late", *[k + "_ms" for k in INTERVALS]])
    writer.writerows(output)


if __name__ == "__main__":
    main()
