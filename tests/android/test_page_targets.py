"""Fixtures for the opt-in traversal-to-InputMethod timing probe."""
import csv
from pathlib import Path
import tempfile
import unittest

from panel_frames import MS
from page_targets import first_draw, measure, plan


def frame(at, tap=False):
    row = {"IntendedVsync": 0, "HandleInputStart": 1, "PerformTraversalsStart": 2,
           "DrawStart": 3, "SyncQueued": 5, "IssueDrawCommandsStart": 6,
           "SwapBuffers": 8, "GpuCompleted": 12, "FrameDeadline": 13,
           "FrameCompleted": 14, "DisplayPresentTime": 22}
    return {**{key: (at+offset)*MS for key, offset in row.items()},
            "Flags": 0, "InputEventId": int(tap)}


class PageTargetsTest(unittest.TestCase):
    def setUp(self):
        self.burst = [frame(700,True),frame(708),frame(716)]
        self.open = ('open',702*MS,711*MS,1)

    def test_target_and_input_deadlines_are_independent(self):
        self.burst[1]['FrameDeadline'] = self.burst[1]['FrameCompleted']
        r = first_draw(self.burst,self.open,'open')
        self.assertEqual((r['held'],r['input_present'],r['input_to_target'],r['extra_display']),(1,22,30,8))
        self.assertEqual((r['target_budget'],r['target_done'],r['target_late']),(14,14,0))
        same = first_draw(self.burst,('close',702*MS,703*MS,0),'close')
        self.assertEqual((same['held'],same['target_late'],same['extra_display']),(0,1,0))

    def test_never_guesses_a_nearby_frame(self):
        for event in [('open',702,709,1),('open',702,712,0),('close',702,711,1),
                      ('open',710,711,0),('open',703,702,0)]:
            name,start,stamp,count = event
            with self.subTest(event=event), self.assertRaises(ValueError):
                first_draw(self.burst,(name,start*MS,stamp*MS,count),'open')
        for invalid in ({"Flags": 1},{"FrameDeadline": 0},{"FrameCompleted": 0},
                        {"DisplayPresentTime": 0},{"DisplayPresentTime": 2**63-1},
                        {"PerformTraversalsStart": 702*MS},{"SyncQueued": 0}):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                first_draw([self.burst[0],{**self.burst[1],**invalid},self.burst[2]],self.open,'open')

    def test_phase_marker_and_actual_target_deadline(self):
        # OnDraw can precede DrawStart. The deadline belongs to the later
        # target frame even when the original input was already processed.
        target = self.burst[1]
        target.update(SyncStart=714*MS, FrameDeadline=714*MS)
        marker = ('open',702*MS,711*MS-20_000,1)
        self.assertNotIn('queued',first_draw(self.burst,marker,'open'))
        out = first_draw(self.burst,marker,'open',breakdown=True)
        self.assertEqual((out['pre_to_page'],out['remaining_at_page']),(8.98,3.02))
        self.assertEqual(out['first_past_deadline'],'SwapBuffers')
        self.assertEqual((out['queued'],out['prepare'],out['issue'],out['swap_to_done'],
                          out['done_to_show']),(1,0,2,6,8))
        target['FrameDeadline'] = target['FrameCompleted']
        self.assertEqual(first_draw(self.burst,marker,'open',breakdown=True)['first_past_deadline'],'on_time')
        target['FrameDeadline'] = 709*MS
        out = first_draw(self.burst,marker,'open',breakdown=True)
        self.assertEqual((out['first_past_deadline'],out['remaining_at_page']),('PerformTraversalsStart',-1.98))

    def test_phase_check_rejects_invalid_intervals(self):
        for changes in ({}, {'SyncStart':712*MS}, {'SyncStart':714*MS,'SwapBuffers':725*MS},
                        {'SyncStart':714*MS,'HandleInputStart':712*MS}):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                target = {**self.burst[1],**changes}
                first_draw([self.burst[0],target],self.open,'open',breakdown=True)

    def test_work_must_complete(self):
        with tempfile.TemporaryDirectory(dir=Path(__file__).parent) as temp:
            p = Path(temp)/'work.events'
            good = 'control 0 1\ncontrol 1 2\nprepare 2 3\nready 2 4\nprepare 3 5\nready 3 6\ncontrol 4 7\n'
            p.write_text(good,encoding='utf-8')
            self.assertEqual(plan(p,4),['control','control','prepare','prepare','control'])
            for broken in (good[:-5],good.replace('ready 2 4\n',''),good.replace('ready 3 6','ready 3 1')):
                p.write_text(broken,encoding='utf-8')
                with self.assertRaises(ValueError):
                    plan(p,4)

    def test_handoff_splits_only_one_extra_draw(self):
        for i,row in enumerate(self.burst):
            row.update(SyncStart=(705+8*i)*MS,FrameStartTime=(701+8*i)*MS)
        split = first_draw(self.burst,self.open,'open',handoff=True)
        parts = ('pre_to_input_queue','input_queue_to_start','start_to_traversal','traversal_to_page')
        self.assertEqual([split[key] for key in parts],[3,4,1,1])
        self.assertEqual(sum(split[key] for key in parts),split['pre_to_page'])
        self.assertEqual(split['input_done_to_start'],-5)
        for time,count in ((703,0),(719,2)):
            event = ('open',702*MS,time*MS,count)
            sample = first_draw(self.burst,event,'open',handoff=True)
            self.assertTrue(all(sample[k] is None for k in parts))
            self.assertIsNone(sample['input_done_to_start'])
        self.assertNotIn('input_queue_to_start', first_draw(self.burst,self.open,'open',breakdown=True))

    def test_handoff_rejects_missing_reversed_or_overlapping_ui_times(self):
        self.burst[1]['SyncStart'] = 713*MS
        with self.assertRaisesRegex(ValueError,'missing target FrameStartTime'):
            first_draw(self.burst,self.open,'open',handoff=True)
        for time in (0,707,710):
            self.burst[1]['FrameStartTime'] = time*MS
            with self.subTest(time=time), self.assertRaisesRegex(ValueError,'unordered handoff'):
                first_draw(self.burst,self.open,'open',handoff=True)
        # A late first traversal can overlap the intended vsync of the next,
        # but cannot end after the next UI frame already started.
        self.burst[1]['FrameStartTime'] = 708*MS
        self.burst[0]['SyncQueued'] = 709*MS
        with self.assertRaisesRegex(ValueError,'unordered handoff'):
            first_draw(self.burst,self.open,'open',handoff=True)

    def test_paired_capture_and_warmup(self):
        with tempfile.TemporaryDirectory(dir=Path(__file__).parent) as temp:
            root = Path(temp)
            before = [frame(100,True)]
            after = before+self.burst+[frame(1200,True)]
            for name,rows in [('start',before),('end',after)]:
                with (root/f'run-1-panel-{name}.csv').open('w',encoding='utf-8',newline='') as f:
                    w = csv.DictWriter(f,list(rows[0]))
                    w.writeheader()
                    w.writerows(rows)
            events = root/'run.events'
            data = 'open 1 2 0\nclose 3 4 0\nopen 702000000 711000000 1\nclose 1202000000 1203000000 0\n'
            events.write_text(data,encoding='utf-8')
            rows = measure(root,'run',1,None)
            self.assertEqual([row['held'] for row in rows],[1,0])
            for bad in (data+data,data.split('\n',1)[1],data.replace('close 1202','open 1202')):
                events.write_text(bad,encoding='utf-8')
                with self.assertRaises(ValueError):
                    measure(root,'run',1,None)


if __name__ == '__main__':
    unittest.main()
