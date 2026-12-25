"""Run against a trusted 2.3.0 checkout to check legacy static rendering."""
import argparse
import importlib.util
from pathlib import Path

import numpy as np

import material_test as current


def legacy_helpers(root):
    path = root / "tests" / "material_test.py"
    spec = importlib.util.spec_from_file_location("legacy_material", path)
    if spec is None or spec.loader is None:
        raise ValueError(f"Missing baseline at {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def check(name, before, after, keep):
    if keep is not None:
        before, after = before[keep], after[keep]
    if not np.array_equal(before, after):
        delta = np.abs(before.astype(np.int16) - after.astype(np.int16))
        count = np.count_nonzero(delta.any(axis=-1))
        raise AssertionError(f"{name} changed {count} pixels, largest channel delta {delta.max()}")


def stable_pixels(keyboard, popup):
    # The portrait fixture contains just three recognised lenses. Include
    # the full printed stroke, but exclude its antialiased transition into
    # the new face. Everything outside the cap and its shadow must match.
    y, x = np.ogrid[:keyboard.shape[0], :keyboard.shape[1]]
    keys = np.ones(keyboard.shape[:2], dtype=bool)
    for cx, cy in ((69, 280), (131, 465), (636, 651)):
        dx = abs(x + 0.5 - cx) - (52.5 - 28)
        dy = abs(y + 0.5 - cy) - (74 - 28)
        reach = np.where(y >= cy + 74 - 28, 13, 8)
        keys &= np.hypot(np.maximum(dx, 0), np.maximum(dy, 0)) >= 28 + reach
    keys[249:312, 65:73] = True

    # Popup edges come from source alpha. Preserve the entire exterior,
    # label and face except where the 2.6 px edge or 7.8 px shoulder lands.
    opaque = popup[:, :, 3] != 0
    interior = opaque.copy()
    for shift, axis in ((3, 0), (-3, 0), (3, 1), (-3, 1), (8, 0)):
        interior &= np.roll(opaque, shift, axis=axis)
    return keys, ~opaque | interior


def compare(baseline, outside_glass=False):
    # Identical source pixels for each pair. Material helpers bind the uniforms
    # required by their own shader revision. Keep just one pair in memory.
    keyboard = current.portrait_fixture()
    if outside_glass:
        # The regular fixture uses almost-black (28), which still transmits
        # some of the key colour. Use solid ink (24) for an exact comparison.
        keyboard[249:312, 65:73, :3] = 24
    for day in (False, True):
        popup = current.bubble_fixture(192, [255, 255, 255] if day else [95, 95, 95])
        if day:
            popup[79:101, 85:110] = [25, 25, 25, 255]
        else:
            popup[154:194, 89:103] = [255, 255, 255, 255]
        keys, bubble = stable_pixels(keyboard, popup) if outside_glass else (None, None)
        for gradient in range(9):
            options = dict(daylight=day, gradient=gradient)
            label = f"daylight={day} gradient={gradient}"
            check(f"keyboard {label}",
                  baseline.render(keyboard, True, 0, density=3.5, **options),
                  current.render(keyboard, True, 0, density=3.5, **options), keys)
            check(f"bubble {label}",
                  baseline.render_bubble(popup, at=(480., 430.), **options),
                  current.render_bubble(popup, at=(480., 430.), **options), bubble)
    region = " outside the polished surfaces" if outside_glass else ""
    print(f"Passed: 36 legacy keyboard and bubble images match exactly{region}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path, help="root of a trusted 2.3.0 checkout")
    parser.add_argument("--outside-glass", action="store_true",
                        help="compare unchanged regions after the keycap and popup redesign")
    args = parser.parse_args()
    compare(legacy_helpers(args.baseline.resolve()), args.outside_glass)
