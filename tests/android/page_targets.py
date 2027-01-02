"""Locate the first opaque matching page + header in the InputMethod window.

Use only isolated QA tags. Each timestamp is System.nanoTime() inside a View
traversal, not elapsedRealtime, wall time or an estimate from a recording.
The original first-input parser still decides whether each trial is eligible.
"""
import argparse
import csv
from pathlib import Path
import re
import statistics
import panel_frames as pf

NS = 1_000_000
def check(ok, message):
    if not ok:
        raise ValueError(message)

def log_rows(path, pattern):
    lines = path.read_text(encoding='utf-8').splitlines()
    keep = [s.split() for s in lines if not s.startswith('--------- beginning of ') and s.strip()]
    check(all(re.fullmatch(pattern, ' '.join(fields)) for fields in keep), f'{path.name}: invalid event')
    return keep

def plan(path, n):
    if path is None: return ['original'] * (n+1)
    check(n%4 == 0,'incomplete ABBA block')
    events = log_rows(path,r'(control|prepare|ready) [0-9]+ [0-9]+')
    expected = ['control' if i%4 in (0,1) else 'prepare' for i in range(n+1)]
    order = [(name,str(i)) for i,group in enumerate(expected)
             for name in ([group,'ready'] if group=='prepare' else [group])]
    check([(t,i) for t,i,stamp in events] == order,'incomplete or reordered preparations')
    stamps = [int(e[2]) for e in events]
    check(all(a<b for a,b in zip(stamps,stamps[1:])), 'unordered work log')
    return expected

def locate(batch, value):
    found = [i for i,r in enumerate(batch) if r['PerformTraversalsStart'] <= value <= r['SyncQueued']]
    check(len(found)==1,f'{value}: not in exactly one traversal')
    return found[0]

# Each boundary is an observation, not proof that a component caused the miss.
# Keep OnDraw separate: it can occur just before the framework's DrawStart.
STAGES = ('HandleInputStart', 'PerformTraversalsStart', 'DrawStart', 'SyncQueued',
          'SyncStart', 'IssueDrawCommandsStart', 'SwapBuffers', 'FrameCompleted')

def phases(row, pre, draw):
    checkpoints = ('IntendedVsync', *STAGES, 'DisplayPresentTime')
    check(all(key in row for key in checkpoints), 'incomplete target frame')
    check(all(row[a] <= row[b] for a,b in zip(checkpoints,checkpoints[1:])),
          'unordered target frame')
    due = row['FrameDeadline']
    def delta(a,b):
        return round((row[b]-row[a])/NS,5)
    return dict(pre_to_page=round((draw-pre)/NS,5), remaining_at_page=round((due-draw)/NS,5),
                queued=delta('SyncQueued','SyncStart'),
                prepare=delta('SyncStart','IssueDrawCommandsStart'),
                issue=delta('IssueDrawCommandsStart','SwapBuffers'),
                swap_to_done=delta('SwapBuffers','FrameCompleted'),
                done_to_show=delta('FrameCompleted','DisplayPresentTime'),
                first_past_deadline=next((k for k in STAGES if row[k]>due),'on_time'))

HANDOFF = ('pre_to_input_queue', 'input_queue_to_start', 'start_to_traversal',
           'traversal_to_page', 'input_done_to_start')

def split_handoff(start, target, pre, draw, held):
    # Do not pool same-frame transitions or ones with intervening draws.
    # FrameStartTime is an observed boundary. IntendedVsync can be much earlier.
    if held != 1:
        return dict.fromkeys(HANDOFF)
    check('FrameStartTime' in target, 'missing target FrameStartTime')
    begin = target['FrameStartTime']
    queued = start['SyncQueued']
    traversal = target['PerformTraversalsStart']
    check(target['IntendedVsync'] <= begin <= target['HandleInputStart']
          and pre <= queued <= begin <= traversal <= draw, 'unordered handoff')
    # The render thread can finish the old frame after the next UI frame starts.
    durations = (queued-pre, begin-queued, traversal-begin, draw-traversal,
                 begin-start['FrameCompleted'])
    return {name:delta/NS for name,delta in zip(HANDOFF,durations)}

def first_draw(batch, event, initial, *, breakdown=False, handoff=False):
    kind,pre,draw,held = event
    pre,draw,held = (int(v) for v in (pre,draw,held))
    start = batch[0]
    check(kind == initial and 0 < pre <= draw,'bad direction or stamp')
    begin = locate(batch,pre)
    target = locate(batch,draw)
    # Input bursts, traversals and onDraw count must agree without shifting
    # the starting row or selecting a nearby frame by timestamp distance.
    check(begin == 0,'first transition sample not on input frame')
    check(target==held,'missing or skipped draw')
    for r in batch[:target+1]:
        check(not r['Flags'],'flagged window frame')
        check(0 < r['IntendedVsync'] <= r['PerformTraversalsStart'] <= r['DrawStart'] <= r['SyncQueued']
              <= r['FrameCompleted'] <= r['DisplayPresentTime'] < r['IntendedVsync']+1000*NS,
              'incomplete or stale presentation timestamp')
        check(0 < r['FrameDeadline']-r['IntendedVsync'] < 1000*NS,'invalid deadline')
    r = batch[target]
    check(start['DisplayPresentTime']<=r['DisplayPresentTime'],'reversed presentation')
    def ms(x): return round(x/NS,5)
    relative = lambda key:ms(r[key]-r['IntendedVsync'])
    sample = dict(direction=kind,input_vsync=start['IntendedVsync'],target_vsync=r['IntendedVsync'],
                held=held,input_done=ms(start['FrameCompleted']-start['IntendedVsync']),
                input_present=ms(start['DisplayPresentTime']-start['IntendedVsync']),
                target_budget=relative('FrameDeadline'),target_done=relative('FrameCompleted'),
                target_late=int(r['FrameCompleted'] > r['FrameDeadline']),
                input_to_target=ms(r['DisplayPresentTime']-start['IntendedVsync']),
                extra_display=ms(r['DisplayPresentTime']-start['DisplayPresentTime']),
                target_lead=relative('PerformTraversalsStart'),
                target_traversal=ms(r['DrawStart']-r['PerformTraversalsStart']),
                target_draw=ms(r['SyncQueued']-r['DrawStart']),
                target_after=ms(r['FrameCompleted']-r['SyncQueued']))
    if breakdown or handoff:
        sample.update(phases(r,pre,draw))
    if handoff:
        sample.update(split_handoff(start,r,pre,draw,held))
    return sample

def measure(folder,tag,n,work, *, breakdown=False, handoff=False):
    marks = log_rows(folder/(tag+'.events'),r'(open|close) [0-9]+ [0-9]+ [0-9]+')
    check(len(marks)==(n+1)*2,'expected a warm-up plus all recorded pairs')
    groups = plan(work,n)
    records = []
    seen = set()
    for i in range(1,n+1):
        a,b = [folder/f'{tag}-{i}-panel-{k}.csv' for k in ('start','end')]
        older,newer = pf.read_frames(a),pf.read_frames(b)
        pf.first_frames(older,newer)
        with b.open(encoding='utf-8-sig',newline='') as src:
            rows = [{k:int(v) for k,v in r.items() if k}
                    for r in csv.DictReader(src) if r['Flags']!='Flags' and int(r[pf.VSYNC])>older[-1][pf.VSYNC]]
        taps = [j for j,r in enumerate(rows) if r['InputEventId']]
        check(len(taps)==2,'wrong tap count')
        for j,d in enumerate(('open','close')):
            subset = rows[taps[j]:taps[1] if j==0 else len(rows)]
            row = first_draw(subset,marks[i*2+j],d,breakdown=breakdown,handoff=handoff)
            check(row['input_vsync'] not in seen, 'reused frame')
            seen.add(row['input_vsync'])
            # The work is posted only after opening. The preceding cycle is
            # the exposure for the next open, the same cycle for this close.
            exposure = groups[i-1 if j==0 else i]
            records.append(dict(pair=i,exposure=exposure,**row))
    return records

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('folder',type=Path)
    p.add_argument('tag')
    p.add_argument('n',type=int)
    p.add_argument('--work',type=Path)
    p.add_argument('--out',type=Path)
    p.add_argument('--phases',action='store_true',
                   help='split the target frame and count the first timestamp beyond its deadline')
    p.add_argument('--handoff',action='store_true',
                   help='include --phases and split transitions that take exactly one extra draw')
    args = p.parse_args()
    check(args.n>=1,'need scored pairs')
    rows = measure(args.folder,args.tag,args.n,args.work,breakdown=args.phases,handoff=args.handoff)
    if args.out:
        with args.out.open('x',encoding='utf-8',newline='') as f:
            w = csv.DictWriter(f,list(rows[0]))
            w.writeheader()
            w.writerows(rows)
    metrics = ['input_done','input_present','target_budget','target_done','input_to_target','extra_display',
               'target_lead','target_traversal','target_draw','target_after']
    if args.phases or args.handoff:
        metrics += ['pre_to_page','remaining_at_page','queued','prepare','issue','swap_to_done','done_to_show']
    print('group direction n same_frame late',' '.join(metrics))
    for g in sorted({x['exposure'] for x in rows}):
        for d in ('open','close'):
            samples = [r for r in rows if r['direction']==d and r['exposure']==g]
            print(g,d,len(samples),sum(r['held']==0 for r in samples),sum(r['target_late'] for r in samples),
                  *(f'{statistics.median(r[k] for r in samples):.3f}' for k in metrics))
            if args.phases or args.handoff:
                counts = [(k,sum(r['first_past_deadline']==k for r in samples)) for k in (*STAGES,'on_time')]
                print('  first_past_deadline',*(f'{k}={n}' for k,n in counts if n))
            if args.handoff:
                extra = [r for r in samples if r['held']==1]
                print('  one_extra_draw',len(extra),'more',sum(r['held']>1 for r in samples))
                if extra:
                    print('  split_ms',*(f'{k}={statistics.median(r[k] for r in extra):.3f}' for k in HANDOFF),
                          'start_before_input_done',sum(r['input_done_to_start']<0 for r in extra))

if __name__=='__main__': main()
