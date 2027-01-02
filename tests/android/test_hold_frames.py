"""Synthetic holds, truncated history and invalid frame controls."""
import unittest

from hold_frames import MS, VSYNC, isolate, summarize


def frame(at, tap=False, done=8):
    return {VSYNC: at*MS, "FrameCompleted": (at+done)*MS, "FrameDeadline": (at+12)*MS,
            "Flags": 0, "InputEventId": int(tap)}


class HoldTest(unittest.TestCase):
    def setUp(self):
        self.before = [frame(1)]
        self.after = self.before + [frame(10,done=67),frame(100,True),frame(340,done=21),
                                    frame(1450,True,12),frame(1560,done=87)]
        self.idle = self.after[-1:] + [frame(3000)]

    def sample(self):
        return isolate(self.before,self.after,self.idle,1350)

    def test_only_between_marks_including_animation(self):
        batch = self.sample()
        self.assertEqual(summarize("hold",[batch]),["hold",1,3,"12.000","21.000",1,"33.33",1])

    def test_require_first_and_last_input(self):
        self.after[2]["InputEventId"] = 0
        with self.assertRaises(ValueError): self.sample()

    def test_invalid_or_truncated_samples(self):
        for key in ("FrameCompleted","FrameDeadline","Flags"):
            with self.subTest(key=key):
                original = self.after[3].copy()
                self.after[3][key] = 1
                with self.assertRaises(ValueError): self.sample()
                self.after[3] = original
        with self.assertRaises(ValueError): isolate(self.before,self.after[1:],self.idle,1350)
        with self.assertRaises(ValueError): isolate(self.before,self.after,self.idle[1:],1350)
        with self.assertRaises(ValueError): isolate(self.before,self.after,self.idle,1000)
        self.idle[-1]["InputEventId"] = 1
        with self.assertRaises(ValueError): self.sample()


if __name__ == "__main__":
    unittest.main()
