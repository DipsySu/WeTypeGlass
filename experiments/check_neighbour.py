"""Render the isolated AGSL study against the unmodified real keyboard shader."""
import argparse
import importlib.util
from pathlib import Path
import subprocess

import numpy as np
import skia

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("study_material", HERE.parent/"tests/material_test.py")
mat = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(mat)


def experiment():
    start, end = "return half4(lens(u-box.xy", "plate,push,glow,profile)*cover);"
    source = mat.SOURCE
    if source.count(start) != 1 or source.count(end) != 1:
        raise ValueError("keyboard lens changed, recheck the prototype")
    snippet = (HERE/"neighbour.agsl").read_text(encoding="utf-8")
    source = source.replace(start, "float4 pixel = lens(u-box.xy")
    source = source.replace(end, "plate,push,glow,profile);\n" + snippet + "\nreturn half4(pixel*cover);")
    return skia.RuntimeEffect.MakeForShader(source)


def board(night):
    pixels = mat.third_row(night,"modifier")
    cap, ink = (95,236) if night else (251,28)
    surface = skia.Surface(1272,1008)
    canvas = surface.getCanvas()
    canvas.clear(skia.ColorTRANSPARENT)
    font = skia.Font(skia.Typeface.MakeFromName("sans-serif",skia.FontStyle.Normal()),64)
    pen = skia.Paint(Color=skia.ColorSetRGB(ink,ink,ink),AntiAlias=True)
    for i, letter in enumerate("ZXCVBNM"):
        x = 256 + 126*i + min(i,2)
        pixels[577:725,x-52:x+53,:3] = cap
        canvas.drawString(letter,x-font.measureText(letter)/2,674,font,pen)
    letters = surface.makeImageSnapshot().toarray(**mat.RGBA)[:,:,3:4]/255.
    pixels[:,:,:3] = np.rint(pixels[:,:,:3]*(1-letters)+ink*letters)
    return pixels


def frames(effect, pixels, day=False, **params):
    args = dict(density=3.5, daylight=day, gradient=7, strength=80,
                press=(636.,651.,1.), clip=(0,552,1272,742))
    args.update(params)
    original = mat.render(pixels,True,0,**args)
    reference = mat.EFFECT
    try:
        mat.EFFECT = effect
        changed = mat.render(pixels,True,0,**args)
    finally:
        mat.EFFECT = reference
    return original,changed


def compare(effect, pixels, active=True, day=False, **params):
    original,changed = frames(effect,pixels,day,**params)
    delta = np.abs(changed.astype(np.int16)-original)
    if not active:
        assert not delta.any(), ("expected untouched frame",params,delta.max())
        return
    assert not delta[:,:,3].any(), "alpha changed"
    diff = delta[:,:,:3].max(axis=2)
    y,x = np.nonzero(diff)
    assert len(x)>0, "no reflection"
    # Only two narrow shoulders on the C and B keys facing the V key.
    assert np.all((y>=577)&(y<725))
    assert np.all(((x>=548)&(x<563)) | ((x>=709)&(x<724))), (x.min(),x.max())
    assert np.all(pixels[y,x,:3] == pixels[590,510,0]), "ink or gutter changed"
    assert 0 < diff[:,548:563].max() <= 48 and 0 < diff[:,709:724].max() <= 48
    return original,changed,len(x),int(diff.max())


def side_by_side(original, changed, paper):
    # Unmagnified, same crop on both sides, opaque neutral backing.
    def crop(rgba):
        p = rgba[560:742,319:955].astype(np.float32)
        return np.rint(p[:,:,:3]*p[:,:,3:]/255. + paper*(1-p[:,:,3:]/255.)).astype(np.uint8)
    return np.hstack([crop(original),np.full((182,14,3),paper,np.uint8),crop(changed)])


def save_pair(path, original, changed, paper):
    pair = side_by_side(original,changed,paper)
    out = np.dstack([pair,np.full(pair.shape[:2],255,np.uint8)])
    skia.Image.fromarray(out,**mat.RGBA).save(str(path),skia.kPNG)


def motion(effect, trace, path):
    """Test each uncompressed pair before encoding the optional, silent preview."""
    states = np.loadtxt(trace,delimiter=",")
    assert states.shape == (63,6) and np.isfinite(states).all()
    with subprocess.Popen(["ffmpeg","-v","error","-nostdin","-n","-f","rawvideo","-pix_fmt","rgb24",
                           "-s","1286x364","-r","30","-i","pipe:0","-an","-c:v","libx264",
                           "-pix_fmt","yuv420p","-crf","12","-movflags","+faststart",str(path)],
                          stdin=subprocess.PIPE) as movie:
        boards = [board(False),board(True)]
        cache = {}
        overlapping = 0
        for state in states:
            x,_,amount,previous,_,fading = state
            if fading>0:
                overlapping += 1
            key = tuple(state)
            if key not in cache:
                strips = []
                for daylight,pixels in zip([True,False],boards):
                    a,b = frames(effect,pixels,day=daylight,press=state[:3],afterglow=state[3:],
                                 clip=(175,552,1090,742))
                    assert np.array_equal(a[:,:,3],b[:,:,3])
                    changed = np.any(a!=b,axis=2)
                    if amount<=0:
                        assert not changed.any(), "reflection during overshoot or rest"
                    else:
                        y,xx = np.nonzero(changed)
                        assert len(xx)>0 and np.all((y>=577)&(y<725))
                        assert np.all((abs(xx-x)>=73)&(abs(xx-x)<=88)), "spill outside facing shoulder"
                        assert np.all(pixels[y,xx,:3]==pixels[590,510,0]), "fast input changed ink"
                        if fading>0:
                            assert not np.any(abs(xx-previous)<53), "doubled the previous glow"
                    strips.append(side_by_side(a,b,232 if daylight else 36))
                cache[key] = np.vstack(strips).tobytes()
            movie.stdin.write(cache[key])
        movie.stdin.close()
        assert movie.wait()==0 and overlapping>0
        print("Passed: 63 motion pairs per skin,",overlapping,"with a fading previous key")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out",type=Path,help="optional directory for before/after PNGs")
    parser.add_argument("--trace",type=Path,help="optional PressStudyTrace CSV, requires --out and ffmpeg")
    args = parser.parse_args()
    effect = experiment()
    if args.out:
        args.out.mkdir(exist_ok=True,parents=True)
    for night in (False,True):
        pixels = board(night)
        for day in (True,False):
            label = ("dark" if night else "light")+"-to-"+("light" if day else "dark")
            a,b,count,peak = compare(effect,pixels,day=day,clip=None)
            print(label,"changed pixels",count,"peak",peak,flush=True)
            if args.out:
                save_pair(args.out/(label+".png"),a,b,232 if day else 36)
            weaker = compare(effect,pixels,day=day,press=(662.,656.,.62))
            assert weaker[-1] < peak, "partial pressure too bright"
        for press in [(0.,0.,0.),(636.,651.,-.1),(320.,651.,1.),(91.,651.,1.),
                      (1181.,651.,1.),(636.,555.,1.)]:
            compare(effect,pixels,False,press=press)
        for options in [dict(gradient=0),dict(shine=0),dict(strength=0),dict(row_extra=18)]:
            compare(effect,pixels,False,**options)
        for panel in ("qwerty","nine","numbers","symbols"):
            narrow,_ = mat.narrow_keys(panel,night,0)
            compare(effect,narrow,False,press=(565.,651.,1.))
    print("Passed: original key, glyphs, surrounding pixels, reset and fallback cases")
    if args.trace:
        if not args.out:
            parser.error("--trace requires --out")
        motion(effect,args.trace,args.out/"neighbours.mp4")


if __name__ == "__main__":
    main()
