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


def check(name, before, after):
    if not np.array_equal(before, after):
        delta = np.abs(before.astype(np.int16) - after.astype(np.int16))
        count = np.count_nonzero(delta.any(axis=2))
        raise AssertionError(f"{name} changed {count} pixels, largest channel delta {delta.max()}")


def compare(baseline):
    # Identical source pixels for each pair. Material helpers bind the uniforms
    # required by their own shader revision. Keep just one pair in memory.
    keyboard = current.portrait_fixture()
    for day in (False, True):
        popup = current.bubble_fixture(192, [255, 255, 255] if day else [95, 95, 95])
        if day:
            popup[79:101, 85:110] = [25, 25, 25, 255]
        else:
            popup[154:194, 89:103] = [255, 255, 255, 255]
        for gradient in range(9):
            options = dict(daylight=day, gradient=gradient)
            label = f"daylight={day} gradient={gradient}"
            check(f"keyboard {label}",
                  baseline.render(keyboard, True, 0, density=3.5, **options),
                  current.render(keyboard, True, 0, density=3.5, **options))
            check(f"bubble {label}",
                  baseline.render_bubble(popup, at=(480., 430.), **options),
                  current.render_bubble(popup, at=(480., 430.), **options))
    print("Passed: 36 legacy keyboard and bubble images match exactly")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path, help="root of a trusted 2.3.0 checkout")
    compare(legacy_helpers(parser.parse_args().baseline.resolve()))
