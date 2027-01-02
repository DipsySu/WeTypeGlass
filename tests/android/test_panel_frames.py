"""Synthetic input for the offline open/close timing tool."""
import csv
import tempfile
import unittest
from pathlib import Path

from panel_frames import FIELDS, MS, VSYNC, first_frames, measure


def frame(at, tap=False):
    row = {VSYNC: 0, "HandleInputStart": 1, "DrawStart": 3, "SyncQueued": 5,
           "IssueDrawCommandsStart": 6, "SwapBuffers": 8, "GpuCompleted": 12,
           "FrameDeadline": 13, "FrameCompleted": 14, "DisplayPresentTime": 22}
    return {**{key: (at + offset) * MS for key, offset in row.items()},
            "Flags": 0, "InputEventId": int(tap)}


class PanelFramesTest(unittest.TestCase):
    def setUp(self):
        self.old = frame(100, True)
        self.opened = frame(700, True)
        self.closed = frame(1500, True)
        self.closed["FrameCompleted"] = self.closed["FrameDeadline"]

    def test_excludes_old_frames_warmup_and_later_redraws(self):
        with tempfile.TemporaryDirectory(dir=Path(__file__).parent) as folder:
            for suffix, rows in [
                ("start", [self.old]),
                ("end", [self.old, frame(690), self.opened, frame(720), self.closed]),
            ]:
                path = Path(folder) / f"sample-1-panel-{suffix}.csv"
                with path.open("w", newline="") as stream:
                    writer = csv.DictWriter(stream, fieldnames=sorted(FIELDS))
                    writer.writeheader()
                    writer.writerows(rows)
            pair = measure(Path(folder), "sample", 1)
            self.assertEqual(len(pair["open"]), 1)
            self.assertEqual(pair["open"][0]["done"], 14)
            self.assertEqual(pair["open"][0]["present"], 22)
            self.assertEqual(pair["open"][0]["draw"], 2)
            self.assertEqual(pair["close"][0]["done"], 13)
            with self.assertRaises(FileNotFoundError):
                measure(Path(folder), "sample", 2)

    def test_rejects_incomplete_or_ambiguous_capture(self):
        for rows in ([self.opened, self.closed], [self.old, self.opened],
                     [self.old, self.opened, frame(710, True), self.closed],
                     [self.old, self.opened, self.closed, frame(2100, True)]):
            with self.subTest(rows=rows), self.assertRaises(ValueError):
                first_frames([self.old], rows)

    def test_invalid_timestamps_are_rejected_even_for_exactly_two_taps(self):
        for bad in ("DisplayPresentTime", "GpuCompleted", "FrameDeadline", "SyncQueued"):
            rows = [self.old, {**self.opened, bad: 0}, self.closed]
            with self.subTest(field=bad), self.assertRaises(ValueError):
                first_frames([self.old], rows)

    def test_never_substitutes_a_later_frame(self):
        for invalid in ({"Flags": 1}, {"DisplayPresentTime": 0},
                        {"FrameCompleted": 2**63 - 1}, {"SyncQueued": 0}):
            rows = [self.old, {**self.opened, **invalid}, frame(708, True), self.closed]
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                first_frames([self.old], rows)


if __name__ == "__main__":
    unittest.main()
