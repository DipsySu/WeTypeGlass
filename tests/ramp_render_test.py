"""Compile app bindings against Android, then replay their uniforms through desktop Skia."""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import tempfile

import numpy as np
import skia

import material_test as mat
from shader_sources import generate_shader_sources

if not __debug__:
    raise RuntimeError("Run the ramp tests with assertions enabled")

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app/src/main/java"
PACKAGE = JAVA / "io/github/wetypeglass"
TEST = ROOT / "tests/ramp"


def probe(work, jdk, platform):
    def java(tool):
        name = tool + (".exe" if os.name == "nt" else "")
        return str(Path(jdk) / "bin" / name) if jdk else name

    compile_java = [java("javac"), "--release", "17", "-encoding", "UTF-8", "-proc:none", "-d", work]
    # Validate signatures against the real Android jar before loading the two
    # host recorders. Neither fixture is placed on any app classpath.
    subprocess.run([*compile_java, "-classpath", platform, "-sourcepath", JAVA, generate_shader_sources(work),
                    *(PACKAGE / (name + ".java") for name in
                      ("GlassMaterial", "KeyBubbleMaterial", "PlateMaterial", "StudioPalette"))], check=True)
    cp = os.pathsep.join([str(work), str(platform)])
    subprocess.run([*compile_java, "-classpath", cp, *sorted(TEST.glob("*.java"))], check=True)
    subprocess.run([java("java"), "-ea", "-cp", cp, "io.github.wetypeglass.RampProbe", work], check=True)


def inputs(path):
    fields = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        key, value = line.split("=", 1)
        values = json.loads(value)
        fields[key] = values[0] if len(values) == 1 else values
    return fields


def verify(work, reference):
    effects = {p.stem: skia.RuntimeEffect.MakeForShader(p.read_text(encoding="utf-8"))
               for p in work.glob("*.agsl")}
    keyboard = np.full((1008, 1272, 4), [228, 232, 238, 255], np.uint8)
    mat.draw_rect(keyboard, 40, 220, 200, 360, [252, 252, 252, 255])
    mat.draw_rect(keyboard, 96, 265, 140, 315, [28, 28, 28, 255])
    popup = np.zeros((344, 192, 4), np.uint8)
    popup[20:324, 20:172] = [251, 251, 251, 255]
    popup[90:129, 92:104, :3] = 25
    empty_grid, empty_table, _ = mat.build_key_maps(None)

    def paint(kind, name, original=None):
        values = inputs(work / f"{kind}-{name}.txt")
        version = "nodes" if "rampStops" in values else "old"
        builder = skia.RuntimeShaderBuilder(effects[f"{kind}-{version}"])
        if original is not None:
            image = skia.Image.fromarray(original, **mat.RGBA)
            builder.setChild("content", image.makeShader())
            height, width = original.shape[:2]
        else:
            width, height = map(int, values["extent"])
        if kind == "sheet":
            builder.setChild("keyGrid", empty_grid)
            builder.setChild("keyTable", empty_table)
        for key, value in values.items():
            builder.setUniform(key, value)
        surface = skia.Surface(width, height)
        canvas = surface.getCanvas()
        canvas.clear(skia.ColorTRANSPARENT)
        canvas.drawPaint(skia.Paint(Shader=builder.makeShader()))
        return surface.makeImageSnapshot().toarray(**mat.RGBA)

    def render_bubble_ref(img, *, at, daylight, gradient):
        h, w = img.shape[:2]
        builder = skia.RuntimeShaderBuilder(mat.BUBBLE_EFFECT)
        builder.setChild("content", skia.Image.fromarray(img, **mat.RGBA).makeShader())
        builder.setUniform("size", [float(w), float(h)])
        builder.setUniform("sheet", [float(at[0]), float(at[1]), 1272.0, 1008.0])
        builder.setUniform("daylight", float(daylight))
        builder.setUniform("transmission", 1.0)
        builder.setUniform("shine", 1.0)
        builder.setUniform("push", 0.0)
        builder.setUniform("accentRgb", [7 / 255.0, 193 / 255.0, 96 / 255.0])
        builder.setUniform("gradient", float(gradient))
        builder.setUniform("strength", 0.75)
        builder.setUniform("pattern", 0.0)
        builder.setUniform("finish", 0.0)
        builder.setUniform("warmth", 0.0)
        builder.setUniform("tilt", [0.0, 0.0])
        builder.setUniform("incident", [0.0, 0.0])
        for i, col in enumerate(mat.gradient_stops(gradient, mat.DEFAULT_HUES)):
            builder.setUniform(f"tint{i}", [((col >> bit) & 255) / 255.0 for bit in (16, 8, 0)])
        surf = skia.Surface(w, h)
        c = surf.getCanvas()
        c.clear(skia.ColorTRANSPARENT)
        c.drawPaint(skia.Paint(Shader=builder.makeShader()))
        return surf.makeImageSnapshot().toarray(**mat.RGBA)

    for day in (False, True):
        for preset in range(19):
            name = f"legacy-{preset}-{int(day)}"
            expected = reference.render(keyboard, True, 0, density=3.5, daylight=day, gradient=preset)
            assert np.array_equal(expected, paint("sheet", name, keyboard)), ("legacy keyboard", name)
            expected = render_bubble_ref(popup, at=(480., 430.), daylight=day, gradient=preset)
            assert np.array_equal(expected, paint("bubble", name, popup)), ("legacy bubble", name)
    print("Passed: 76 full-size legacy keyboard/bubble images exactly match", flush=True)

    for day, pigments in enumerate(((0xB99F86, 0xA19E9C, 0x889CB0), (0xB0C5DA, 0xCAC7C5, 0xE2C8AD))):
        for kind, src in (("sheet", keyboard), ("bubble", popup)):
            values = inputs(work / f"{kind}-photo-{day}.txt")
            assert "rampStops" not in values
            for i, color in enumerate((0xFFFFFF, *pigments)):
                expected = [(color >> shift) & 255 for shift in (16, 8, 0)]
                assert np.array_equal(np.rint(np.array(values[f"tint{i}"]) * 255), expected), (kind, day, i)
            original = paint(kind, f"photo-{day}", src)
            changed = paint(kind, f"photo-middle-{day}", src)
            assert np.max(np.abs(original[:, :, :3].astype(int) - changed[:, :, :3])) > 2, (kind, day)
            assert np.array_equal(original[:, :, 3], changed[:, :, 3]), (kind, day, "photo opacity")
            assert np.array_equal(original, paint(kind, f"photo-return-{day}", src)), (kind, day, "photo cache")
            assert np.array_equal(paint(kind, f"legacy-0-{day}", src), paint(kind, f"photo-zero-{day}", src))
    print("Passed: photo pigments, cached midpoint edits, zero intensity and popup opacity", flush=True)

    for kind, src in (("sheet", keyboard), ("bubble", popup)):
        plain = paint(kind, "legacy-0-0", src)
        assert np.array_equal(plain, paint(kind, "return-old", src)), (kind, "stale old uniforms")
        assert np.array_equal(plain, paint(kind, "zero", src)), (kind, "strength zero")
        initial = paint(kind, "red", src)
        assert np.array_equal(initial, paint(kind, "return-nodes", src)), (kind, "stale ramp uniforms")
        for case in ("shift", "rotated", "oblique", "red-day"):
            changed = paint(kind, case, src)
            assert np.max(np.abs(initial[:, :, :3].astype(int) - changed[:, :, :3])) > 2, (kind, case)
            if case != "red-day":
                assert np.array_equal(initial[:, :, 3], changed[:, :, 3]), (kind, case, "opacity")
        if kind == "bubble":
            assert np.all(initial[src[:, :, 3] == 0] == 0), "ramp painted outside bubble"
    print("Passed: strength, mode changes, moving nodes, direction and popup opacity", flush=True)

    media = np.full_like(keyboard, [224, 225, 230, 255])
    tinted = paint("plate", "nodes", media)
    assert np.array_equal(tinted, paint("plate", "return", media)), "stale plate after switching back"
    assert tinted[0, 0, 3] == 0 and tinted[500, 600, 3] > 0, "plate clip lost"
    assert not np.array_equal(tinted, paint("plate", "plain", media)), "plate ignored the ramp"
    print("Passed: rich media backdrop clip, matching ramp projection and program reuse", flush=True)

    # Compute physical projection independently of the Java/AGSL axis data.
    # Include intervals one percent apart and both sides of the three-node split.
    rgb = np.array([[252, 144, 144], [144, 252, 144], [144, 144, 252], [252, 252, 144]]) / 255.

    def linear(name, angle, stops, colors):
        out = paint("sample", name)
        h, w = out.shape[:2]
        y, x = np.mgrid[:h, :w]
        dx, dy = np.cos(np.deg2rad(angle)), np.sin(np.deg2rad(angle))
        t = .5 + ((x+.5-w/2)*dx + (y+.5-h/2)*dy) / (w*abs(dx) + h*abs(dy))
        pigment = np.stack([np.interp(t*100, stops, ch) for ch in colors.T], axis=-1)
        luma = (pigment @ np.array([.25, .65, .10]))[:, :, None]
        day = np.clip(.63+.32*luma + 1.35*.77*(pigment-luma), .45, 1.)
        error = np.max(np.abs(out[:, :, :3].astype(int) - np.rint(day * 255)))
        assert error <= 2 and out[:, :, 3].min() == 255, (name, "projection or node interpolation", error)

    for angle in (0, 37, 90, 180, 270, 359):
        linear(f"angle-{angle}", angle, [0, 17, 66, 100], rgb)
    linear("two", 0, [0, 100], rgb[[0, 2]])
    for stop in (1, 17, 50, 85, 99):
        linear(f"three-{stop}", 0, [0, stop, 100], rgb[:3])
    linear("narrow", 0, [0, 49, 50, 100], rgb)
    assert len({paint("sample", f"shape-{shape}").tobytes() for shape in range(6)}) == 6
    print("Passed: all six shapes, cardinal and oblique angles, 2–4 nodes and 1% segments", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--platform", type=Path, help="path to android-36/android.jar")
    parser.add_argument("--baseline", type=Path, help="trusted source tree before ramp rendering")
    args = parser.parse_args()
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    platform = args.platform or (Path(sdk) / "platforms/android-36/android.jar" if sdk else None)
    if not platform or not platform.is_file():
        parser.error("set ANDROID_HOME or pass --platform <android-36/android.jar>")
    reference = mat
    if args.baseline:
        spec = importlib.util.spec_from_file_location("baseline_material", args.baseline / "tests/material_test.py")
        reference = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(reference)
    scratch = ROOT / ".build"
    scratch.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=scratch, prefix="ramp-render-") as tmp:
        probe(Path(tmp), args.jdk, platform.resolve())
        verify(Path(tmp), reference)


if __name__ == "__main__":
    main()
