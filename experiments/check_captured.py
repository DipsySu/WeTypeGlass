"""Replay an isolated 1080 x 856 native QWERTY capture, never an active display."""
import argparse
from pathlib import Path

import numpy as np
import skia

from check_neighbour import experiment, frames, mat

ROWS = (("QWERTYUIOP", 69, 280, 1), ("ASDFGHJKL", 131, 465, 0), ("ZXCVBNM", 256, 651, 2))


def run(pixels, effect, day, out):
    skin = "light" if day else "dark"
    scale = 1080 / 1272
    changes, peak, adjacent = [], 0, 0
    for letters, left, y, correction in ROWS:
        centres = [left + 126*i + min(i, correction) for i in range(len(letters))]
        for index, (letter, x) in enumerate(zip(letters, centres)):
            original, new = frames(effect, pixels, day=day, clip=None, press=(float(x), float(y), 1.))
            delta = np.abs(original.astype(np.int16) - new)
            assert not np.any(delta[:, :, 3]), (letter, "alpha")
            yp, xp = np.where(np.any(delta[:, :, :3], axis=2))
            # Every changed pixel must be paint, including on the two W strokes
            # and on the narrow gaps facing the first and last letter of a row.
            assert len(xp) and np.all(pixels[yp, xp] == [252, 252, 252, 255]), (letter, "ink")
            assert np.all(abs((yp+.5)/scale - y) < 74), (letter, "row")
            eligible = np.zeros(len(xp), dtype=bool)
            for neighbour, direction in ((index-1, 1), (index+1, -1)):
                if 0 <= neighbour < len(centres):
                    facing = ((xp+.5)/scale - centres[neighbour]) * direction
                    hit = (facing > 38.5) & (facing < 52.5)
                    assert hit.any(), (letter, "missing side", letters[neighbour])
                    eligible |= hit
                    adjacent += 1
            assert eligible.all(), (letter, "outside facing side")
            changes.append(len(xp))
            assert 0 < delta.max() <= 48, (letter, "intensity")
            peak = max(peak, int(delta.max()))
            if out and letter == "V":
                for name, data in (("plain", original), ("reflection", new)):
                    skia.Image.fromarray(data, **mat.RGBA).save(str(out/f"{skin}-{name}.png"), skia.kPNG)
        print("Passed:", skin, letters, flush=True)
    assert len(changes) == 26 and adjacent == 46
    for x, y in ((91., 651.), (1181., 651.), (636., 837.), (636., 86.), (132., 280.)):
        a, b = frames(effect, pixels, day=day, clip=None, press=(x, y, 1.))
        assert np.array_equal(a, b), (skin, "unexpected reflection", x, y)
    print(skin, "letters", len(changes), "sides", adjacent, "changed pixels", min(changes),
          max(changes), "peak", peak, "other targets unchanged", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("capture", type=Path, help="native light, empty, default height, keyboard only")
    parser.add_argument("--out", type=Path, help="optional before and after renders")
    args = parser.parse_args()
    capture = skia.Image.MakeFromEncoded(skia.Data.MakeWithCopy(args.capture.read_bytes()))
    if not capture or (capture.width(), capture.height()) != (1080, 856):
        parser.error("expected a 1080 x 856 keyboard")
    if args.out:
        args.out.mkdir(exist_ok=True, parents=True)
    shader = experiment()
    for daylight in (True, False):
        run(capture.toarray(**mat.RGBA), shader, daylight, args.out)
