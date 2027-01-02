"""Run with Python 3.10+ and skia-python. Synthetic colour patches, no device data."""
from concurrent.futures import ProcessPoolExecutor, as_completed
from itertools import combinations, product
from pathlib import Path
import colorsys
import inspect
import json
import os
import re

import numpy as np
import skia


if not __debug__:
    raise RuntimeError("Material checks need assertions. Disable -O and PYTHONOPTIMIZE.")

ROOT = Path(__file__).resolve().parents[1]
SHADER_DIR = ROOT / "app/src/main/assets/shaders"
SHADER = ROOT / "app/src/main/java/io/github/wetypeglass/GlassMaterial.java"


def shader_source(name):
    field = (SHADER_DIR / "palette_field.agsl").read_text(encoding="utf-8")
    source = (SHADER_DIR / name).read_text(encoding="utf-8")
    marker = "// @include palette_field.agsl"
    assert marker in source, name
    return source.replace(marker, field)


SOURCE = shader_source("glass_sheet.agsl")
EFFECT = skia.RuntimeEffect.MakeForShader(SOURCE)
PLATE_SOURCE = shader_source("plate_backdrop.agsl")
PLATE_EFFECT = skia.RuntimeEffect.MakeForShader(PLATE_SOURCE)
assert EFFECT is not None, "glass_sheet.agsl failed to compile"
assert PLATE_EFFECT is not None, "plate_backdrop.agsl failed to compile"
RGBA = dict(
    colorType=skia.ColorType.kRGBA_8888_ColorType,
    alphaType=skia.AlphaType.kUnpremul_AlphaType,
)


def luma(colour):
    # The shader's weights, applied to rendered 8-bit samples.
    return np.asarray(colour)[..., :3] @ np.array([0.25, 0.65, 0.10])


def corner_radius(width, sheet, density):
    # Keep the fixture tied to the Java dimensions passed to the compositor
    # and the shader. A hard-coded test radius would hide a Java regression.
    source = SHADER.with_name("GlassSession.java").read_text(encoding="utf-8")
    limits = re.search(
        r"float\s+radius\s*=\s*Math\.min\(\s*([\d.]+)f\s*\*\s*density\s*,\s*"
        r"Math\.min\(\s*w\s*\*\s*([\d.]+)f\s*,\s*sheet\s*\*\s*([\d.]+)f\s*\)\s*\)",
        source,
    )
    assert limits, "Update the fixture for the GlassSession corner calculation"
    dp, width_fraction, height_fraction = map(float, limits.groups())
    return min(dp * density, width * width_fraction, sheet * height_fraction)


def check_sheet_range():
    # The settings page reports a fallback from the same range the shader uses.
    status = SHADER.with_name("GlassStatus.java").read_text(encoding="utf-8")
    java = re.search(r"MIN_TALL\s*=\s*([\d.]+)f\s*,\s*MAX_TALL\s*=\s*([\d.]+)f", status)
    agsl = re.search(r"tall\s*<\s*([\d.]+)\s*\|\|\s*tall\s*>\s*([\d.]+)", SOURCE)
    assert java and agsl, "Update the fixture for the sheet range"
    assert tuple(map(float, java.groups())) == tuple(map(float, agsl.groups())), "sheet range drifted"


def gradient_colours():
    palette = ROOT / "app/src/main/java/io/github/wetypeglass/GradientPalette.java"
    source = palette.read_text(encoding="utf-8")
    block = re.search(r"COLORS\s*=\s*\{(.*?)\};", source, re.S).group(1)
    rows = []
    for entry in re.findall(r"\bnull\b|\{[^{}]+\}", block):
        if entry == "null":
            rows.append(None)
        else:
            colors = [int(c, 16) for c in re.findall(r"0x[0-9a-fA-F]{8}", entry)]
            assert len(colors) == 4, "every fixed gradient needs four stops"
            rows.append(colors)
    names = re.findall(r'"([^"]+)"', re.search(r"NAMES\s*=\s*\{(.*?)\}", source, re.S).group(1))
    style = palette.with_name("GlassStyle.java").read_text(encoding="utf-8")
    top, custom = map(int, re.search(r"MAX_GRADIENT\s*=\s*(\d+)\s*,\s*CUSTOM\s*=\s*(\d+)", style).groups())
    assert len(set(names)) == len(names) == len(rows) == top + 1
    assert custom == 8 and rows[custom] is None and rows.count(None) == 1
    assert names[:9] == ["原色", "雾光", "香槟", "抹茶", "东京夜", "加州霞", "冰川", "紫藤", "自定义"]
    assert int(re.search(r"FIRST_PAINTING\s*=\s*(\d+)", style)[1]) == 9 and top == 18
    return rows


GRADIENTS = gradient_colours()
TINT_IDS = range(1, len(GRADIENTS))


def custom_recipe():
    # The user's own gradient has no palette row. GlassStyle.customStops() mixes
    # its stops from two hues. Take its number, the default hues and the tones
    # from the Java. custom_stops() copies the two lines that find the middle hue.
    style = SHADER.with_name("GlassStyle.java").read_text(encoding="utf-8")
    number = re.search(r"MAX_GRADIENT\s*=\s*(\d+)\s*,\s*CUSTOM\s*=\s*(\d+)", style)
    hues = re.search(r"DEFAULT_HUE1\s*=\s*(\d+)\s*,\s*DEFAULT_HUE2\s*=\s*(\d+)", style)
    tones = re.search(r"\{\s*0xffffffff\s*,\s*hsv\(hue1,\s*([\d.]+)f,\s*([\d.]+)f\)\s*,\s*"
                      r"hsv\(middle,\s*([\d.]+)f,\s*([\d.]+)f\)\s*,\s*"
                      r"hsv\(hue2,\s*([\d.]+)f,\s*([\d.]+)f\)\s*\}", style)
    copied = "int arc = ((hue2 - hue1 + 540) % 360) - 180; int middle = (hue1 + arc / 2 + 360) % 360;"
    assert number and hues and tones and copied.replace(" ", "") in re.sub(r"\s+", "", style), \
        "Update the fixture for GlassStyle.customStops()"
    assert GRADIENTS[int(number[2])] is None, "custom hue mixing lost its reserved ID"
    pairs = list(map(float, tones.groups()))
    return int(number[2]), tuple(map(int, hues.groups())), list(zip(pairs[::2], pairs[1::2]))


CUSTOM, DEFAULT_HUES, CUSTOM_TONES = custom_recipe()


def hsv(hue, saturation, value):
    # GlassStyle.hsv() in the same single precision, rounding halves up.
    f = np.float32
    h, c = f(hue) / f(60), f(value) * f(saturation)
    x, m = c * (f(1) - abs(h % f(2) - f(1))), f(value) - c
    rgb = [(c, x, 0), (x, c, 0), (0, c, x), (0, x, c), (x, 0, c), (c, 0, x)][int(h)]
    r, g, b = (int(np.floor((f(channel) + m) * f(255) + f(0.5))) for channel in rgb)
    return 0xFF000000 | r << 16 | g << 8 | b


def custom_stops(hue1, hue2):
    # White, the first hue, the hue halfway round the shorter arc, the second hue.
    hue1, hue2 = (min(359, max(0, hue)) for hue in (hue1, hue2))
    arc = (hue2 - hue1 + 540) % 360 - 180
    middle = (hue1 + int(arc / 2) + 360) % 360  # Java halves towards zero
    return [0xFFFFFFFF] + [hsv(hue, *tone) for hue, tone in zip((hue1, middle, hue2), CUSTOM_TONES)]


def gradient_stops(gradient, hues):
    # GradientPalette.stops(): a palette row, or the mix of the user's two hues.
    return custom_stops(*hues) if gradient == CUSTOM else GRADIENTS[gradient]


def check_custom_stops():
    # GlassStyleTest holds customStops() to a table of hues and stops. The port
    # above must give the same colours, or preset 8 here is not the app's.
    table = (ROOT / "tests/GlassStyleTest.java").read_text(encoding="utf-8")
    rows = re.findall(r"\{\s*(\d+)\s*,\s*(\d+)\s*,\s*"
                      + r"\s*,\s*".join([r"(0x[0-9a-fA-F]{8})"] * 4) + r"\s*\}", table)
    assert len(rows) >= 4, "GlassStyleTest lost its table of custom stops"
    for hue1, hue2, *stops in rows:
        mixed = custom_stops(int(hue1), int(hue2))
        assert mixed == [int(stop, 16) for stop in stops], \
            f"custom stops for hues {hue1} and {hue2}: {' '.join(map(hex, mixed))}"

    # Only Java can bind the uniforms. Hold it to the same choice of stops.
    palette = SHADER.with_name("GradientPalette.java").read_text(encoding="utf-8")
    assert re.search(r"style\.gradient\s*==\s*GlassStyle\.CUSTOM\s*\?\s*style\.customStops\(\)\s*:"
                     r"\s*COLORS\[style\.gradient\]", palette), \
        "GradientPalette.stops() no longer mixes preset 8 from the two hues"
    assert re.search(r"int\[\]\s*stops\s*=\s*stops\(style\)\s*;", palette), \
        "the shader uniforms bypass GradientPalette.stops()"


def render(original, blur, inset, density=1.0, clip=None, daylight=False, *,
           transparency=44, roundness=8, shine=50, accent=0xFF07C160,
           gradient=0, strength=75, hues=DEFAULT_HUES, press=(0., 0., 0.), tilt=(0., 0.), pattern=0, finish=0, warmth=0.,
           afterglow=(0., 0., 0.), backspace_icon=False, backspace_pose=(0., 0., 0., 0.), row_extra=0.,
           panel_hint=0.):
    height, width = original.shape[:2]
    image = skia.Image.fromarray(original, **RGBA)
    builder = skia.RuntimeShaderBuilder(EFFECT)
    builder.setChild("content", image.makeShader())
    builder.setUniform("size", [float(width), float(height - inset)])
    builder.setUniform("corner", corner_radius(width, height - inset, density))
    builder.setUniform("origin", float(inset))
    builder.setUniform("frost", float(blur))
    builder.setUniform("daylight", float(daylight))
    builder.setUniform("backspaceIcon", float(backspace_icon))
    builder.setUniform("rowExtra", float(row_extra))
    builder.setUniform("backspacePose", list(backspace_pose))
    builder.setUniform("transmission", transparency / 44)
    builder.setUniform("keyRadius", roundness * 3.5)
    builder.setUniform("press", list(press))
    builder.setUniform("afterglow", list(afterglow))
    builder.setUniform("panelHint", float(panel_hint))
    builder.setUniform("toolOffset", -1.0)
    builder.setUniform("shine", shine / 50)
    builder.setUniform("accentRgb", [((accent >> bit) & 255) / 255 for bit in (16, 8, 0)])
    builder.setUniform("gradient", float(gradient))
    builder.setUniform("strength", strength / 100)
    builder.setUniform("pattern", float(pattern))
    builder.setUniform("finish", float(finish))
    builder.setUniform("warmth",float(warmth))
    builder.setUniform("tilt", list(tilt))
    direction = np.array(tilt) / [.22, .18]
    builder.setUniform("incident", list(direction / max(1., np.linalg.norm(direction))))
    for index, colour in enumerate(gradient_stops(gradient, hues)):
        builder.setUniform("tint" + str(index),
                           [((colour >> bit) & 255) / 255 for bit in (16, 8, 0)])
    surface = skia.Surface(width, height)
    canvas = surface.getCanvas()
    canvas.clear(skia.ColorTRANSPARENT)
    if clip is not None:
        # Restrict CPU shading to the tested pixels, keeping full-size inputs.
        rect = skia.Rect.MakeWH(*clip) if len(clip) == 2 else skia.Rect.MakeLTRB(*clip)
        canvas.clipRect(rect)
    canvas.drawPaint(skia.Paint(Shader=builder.makeShader()))
    return surface.makeImageSnapshot().toarray(**RGBA)


def check_light(blur):
    pixels = np.full((336, 420, 4), [224, 225, 230, 255], np.uint8)
    pixels[:12] = [0, 0, 0, 0]
    pixels[:12, 20:90] = [82, 94, 180, 255]
    pixels[75:124, 8:52] = [251, 251, 251, 255]
    pixels[90:115, 29:34] = [28, 28, 28, 255]
    pixels[170:218, 8:65] = [184, 189, 196, 255]
    pixels[260:311, 340:410] = [96, 196, 149, 255]
    pixels[281:290, 373:382] = [255, 255, 255, 255]
    pixels[286:308, 286:320] = [255, 255, 255, 255]
    pixels[89:100, 7:14] = [179, 179, 179, 255]
    out = render(pixels, blur, 12)
    assert np.array_equal(out[:12], pixels[:12]), "pixels outside keyboard"
    assert out[12, 0, 3] == 0, "top corner"
    plate = out[62, 60]
    face = out[88, 17]
    upper_edge = out[75, 17]
    if blur:
        assert 130 <= plate[3] <= 160, f"glass plate alpha: {plate[3]}"
        assert 6 <= int(face[3]) - int(plate[3]) <= 36, "key should transmit some backdrop"
    else:
        assert plate[3] == face[3] == 255, "opaque fallback"
    assert face[0] > int(plate[0]) + 18, "key face"
    assert upper_edge[0] > int(face[0]) + 6, "missing upper key highlight"
    assert out[201, 21, 0] > int(plate[0]) + 18, "modifier"
    assert out[100, 31, 0] > 219, "primary legend"
    assert out[94, 11, 0] > 118, "microphone contrast"
    assert out[284, 355, 2] > int(out[284, 355, 1]) + 55, "blue action key"
    assert out[285, 377, 0] > 235, "action text"
    assert out[290, 301, 0] < 120, "white non-action key should be glass"


def check_composition(blur, apostrophe):
    # A small 'w' and a higher apostrophe can both be the first character.
    # Test each at the left margin. The old 77 px corner cut both glyphs.
    height, width = 1008, 1272
    pixels = np.full((height, width, 4), [224, 225, 230, 255], np.uint8)
    strokes = np.zeros((height, width), dtype=bool)
    if apostrophe:
        strokes[8:15, 15:19] = True
        strokes[15:18, 15:17] = True
    else:
        for row in range(16):
            for x in (15 + row // 2, 30 - row // 2, 30 + row // 2, 45 - row // 2):
                strokes[18 + row, x:x + 3] = True
    pixels[strokes] = [28, 28, 28, 255]
    out = render(pixels, blur, 0, density=3.5, clip=(64, 64))
    assert out[0, 0, 3] == 0, "rounded corner disappeared"
    glyph = out[strokes]
    label = "apostrophe" if apostrophe else "w"
    assert glyph[:, 3].min() >= 250, f"clipped first {label} (blur={blur})"
    assert glyph[:, :3].min() >= 220, f"dim first {label} (blur={blur})"


def check_dark():
    pixels = np.full((336, 420, 4), [32, 35, 38, 255], np.uint8)
    pixels[75:124, 8:52] = [62, 65, 69, 255]
    pixels[90:115, 29:34] = [245, 245, 245, 255]
    for daylight in (False, True):
        out = render(pixels, True, 12, clip=(60, 130), daylight=daylight)
        glyph, face = map(int, out[103, [31, 15], 0])
        assert (face - glyph if daylight else glyph - face) > 115, "dark host legends"


def check_dark_portrait():
    # WeType's night skin has neutral charcoal gutters and light glyphs.
    pixels = np.full((1008, 1272, 4), [32, 32, 32, 255], np.uint8)
    pixels[203:354, 15:123, :3] = 95
    pixels[395:427, 95:137, :3] = 95
    pixels[580:617, 620:652, :3] = 95
    pixels[249:312, 65:73, :3] = 239
    pixels[249:312, 64, :3] = 167
    pixels[50:72, 86:102, :3] = 77
    pixels[50:72, 1165:1190, :3] = 61
    pixels[759:912, 453:850, :3] = 95
    pixels[814:872, 644:651, :3] = 143
    pixels[759:912, 1007:1258, :3] = 65
    pixels[812:856, 1125:1132, :3] = 103
    pixels[812:856, 1140:1147, :3] = 236
    out = render(pixels, True, 0, density=3.5, clip=(82, 230))
    assert out[3, 3, 3] == 0, "dark toolbar corner too square"
    assert out[11, 17, 3] > 100, "dark toolbar corner wider than composition"
    assert out[207, 65, 0] > int(out[225, 65, 0]) + 8, "dark cap lost its inner rim"
    out = render(pixels, True, 0, density=3.5, clip=(637, 830, 1151, 840))
    assert out[834, 649, 0] > 220, "dark microphone too dim"
    face, muted, full = map(int, out[834, [1100, 1127, 1143], 0])
    assert face + 40 < muted < full - 30, "muted Send should look distinct and readable"

    pixels[:190, :, :3] = 32
    pixels[8:15, 15:19, :3] = 236
    pixels[72:184, 16:124, :3] = 95
    pixels[96:154, 48:56, :3] = [103, 224, 148]
    pixels[96:154, 47, :3] = [99, 159, 122]
    for day in (False, True):
        out = render(pixels, True, 0, density=3.5, clip=(136, 304), daylight=day)
        assert out[11, 17, 3] >= 250, "first glyph clipped in night skin"
        assert np.allclose(out[124, 48:56], [7, 193, 96, 255], atol=7), "night candidate"
        assert 10 < out[124, 47, 0] < int(out[124, 32, 0]) - 5, "night green edge"
        face, edge, ink = map(int, out[280, [60, 64, 66], 0])
        assert (ink + 30 < edge < face - 30 if day else face + 30 < edge < ink - 30)


def toolbar_fixture(offset, buttons=7, tick=False):
    # The night skin with its idle toolbar. The logo and the collapse button
    # stay put. The buttons between them scroll inside x = 200..1076.
    pixels = np.full((1008, 1272, 4), [32, 32, 32, 255], np.uint8)
    pixels[203:354, 15:123, :3] = 95
    pixels[395:427, 95:137, :3] = 95
    pixels[580:617, 620:652, :3] = 95
    surface = skia.Surface(1272, 196)
    canvas = surface.getCanvas()
    canvas.clear(skia.Color(32, 32, 32))
    paint = skia.Paint(AntiAlias=True, Color=skia.Color(61, 61, 61))
    canvas.save()
    canvas.clipRect(skia.Rect.MakeLTRB(200, 0, 1077, 196))
    for index in range(buttons):
        canvas.drawCircle(252.5 + 153 * index + offset, 101.5, 52.5, paint)
    canvas.restore()
    canvas.drawCircle(1177.5, 101.5, 52.5, paint)
    paint.setColor(skia.Color(35, 200, 145) if tick else skia.Color(77, 77, 77))
    canvas.drawCircle(95.5, 101.5, 52.5, paint)
    pixels[:196] = surface.makeImageSnapshot().toarray(**RGBA)
    return pixels


def check_toolbar_scroll():
    still = render(toolbar_fixture(0), True, 0, density=3.5, clip=(0, 0, 1272, 196))
    assert still[3, 3, 3] == 0 and still[11, 17, 3] > 100, "idle toolbar corner"
    rim = still[150:154, 250:256, :3].astype(int).max()
    assert rim > int(still[101, 252, 0]) + 12, "toolbar button lost its lens"
    for offset in (-61, -20, 9, 37):
        moved = render(toolbar_fixture(offset), True, 0, density=3.5, clip=(0, 0, 1272, 196))
        assert np.array_equal(moved[:60, :60, 3], still[:60, :60, 3]), \
            f"corner changed while scrolling by {offset}"
        # A lens travels with its button. Compare away from the clipped ends
        # and from the sheet's own horizontal shading.
        a = still[40:165, 340:900, :3].astype(int)
        b = moved[40:165, 340 + offset:900 + offset, :3].astype(int)
        assert np.abs(a - b).max() < 14, f"lens left its button at {offset}: {np.abs(a - b).max()}"
        # The fixed ends do not move with the strip.
        assert np.array_equal(still[40:165, 1120:1240], moved[40:165, 1120:1240]), "collapse button moved"

    # A button cut by the strip's edge keeps a lens, cut at the same place.
    cut = render(toolbar_fixture(-30), True, 0, density=3.5, clip=(0, 0, 1272, 196))
    plate = cut[101, 190, :3].astype(int)
    assert np.abs(cut[101, 197, :3].astype(int) - plate).max() < 4, "lens drawn outside the strip"
    assert np.abs(cut[101, 204, :3].astype(int) - plate).max() > 12, "cut button lost its fill"
    assert cut[150:154, 220:226, :3].astype(int).max() > int(cut[101, 222, 0]) + 12, "cut button lost its lens"

    # No lens in the empty slot after the last button.
    short = render(toolbar_fixture(0, buttons=3), True, 0, density=3.5, clip=(0, 0, 1272, 196))
    slot = short[45:160, 660:765, :3].astype(int)
    assert np.abs(slot - short[101, 180, :3].astype(int)).max() < 14, "phantom toolbar button"

    # A long press swaps the logo for a tick and the keys for a tool picker.
    editing = toolbar_fixture(0, tick=True)
    editing[196:, :, :3] = 32
    editing[246:814, 36:1236, :3] = 65
    out = render(editing, True, 0, density=3.5, clip=(0, 0, 60, 60))
    assert np.array_equal(out[:60, :60, 3], still[:60, :60, 3]), "corner changed in toolbar editing"


def check_toolbar_handoff():
    # The key grid and the header can advance on different draws. Replay
    # both orders without moving a single pixel in the header itself.
    for night, day in product((False, True), repeat=2):
        gap = [32]*3 if night else [215, 217, 223]
        keys = toolbar_fixture(0) if night else portrait_fixture()
        grid = np.full_like(keys, gap+[255])
        grid[246:479, 79:314, :3] = 65 if night else 251
        grid[274:356, 190:201, :3] = 247 if night else 25

        def compare(header):
            def draw(body):
                body[:188] = header
                out = render(body, True, 0, 3.5, (0, 0, 1272, 188), day, gradient=7)
                return out[:188]

            normal = draw(keys)
            tools = draw(grid)
            assert np.array_equal(normal, tools), "changing the page restyled a stationary header"
            return normal

        for offset in (0, -37, -108):
            header = toolbar_fixture(offset)[:188].copy()
            if not night:
                header[:, :, :3] = np.where(header[:, :, :1] > 32, 255, gap)
            header[94:108, 1167:1189, :3] = 158 if night else 127
            header[81:118, 86:97, :3] = [35, 200, 145]
            header[95:108, 398+offset:411+offset, :3] = 158 if night else 127
            compare(header)

        # The wide tool-page control occupies several possible icon slots.
        header = np.full((188, 1272, 4), gap+[255], np.uint8)
        for left, right in ((43, 147), (732, 1083), (1125, 1230)):
            header[48:154, left:right, :3] = 61 if night else 255
        for x in (95, 853, 1178):
            header[94:108, x-9:x+9, :3] = 158 if night else 127
        compare(header)


def check_toolbar_insert():
    # On clearing the editor, Undo grows in the first slot, overshoots,
    # then settles. The five following buttons are already at rest.
    for night, day in product((True, False), repeat=2):
        board = toolbar_fixture(0)
        gap = [32]*3 if night else [228, 229, 234]
        face = 61 if night else 255
        ink = 158 if night else 127
        if not night:
            board[:188, :, :3] = np.where(board[:188, :, :1] > 32, 255, gap)
            board[188:] = portrait_fixture()[188:]
        for x in (405, 558, 711, 864, 1017):
            board[87:114, x-5:x+5, :3] = ink

        def draw():
            return render(board, True, 0, 3.5, (193, 36, 1080, 167), day, gradient=7)[36:167]

        rest = draw()
        y, x = np.mgrid[0:188, 200:328] + 0.5
        for scale in (0.30, 0.65, 0.82, 0.92, 1.10, 1.0):
            centre = 94+7*scale
            distance = np.hypot(x-252.5, y-centre)
            mask = np.clip(53*scale+.5-distance, 0, 1)[..., None]
            board[:188, 200:328, :3] = np.rint(mask*face + (1-mask)*gap)
            row = int(centre)
            board[row-2:row+3, 249:256, :3] = ink
            out = draw()
            assert np.array_equal(out[:, 335:1077], rest[:, 335:1077]), \
                f"Undo resized neighbouring lenses at {scale=}"
            line = out[row-36, :, 1].astype(int)
            assert abs(line[252]-line[264]) > 85, "Undo lost its ink"
            assert abs(line[252+int(52*scale)+6]-line[323]) < 9, "Undo outgrew its button"
            assert abs(line[252+int(38*scale)]-line[323]) > 12, "Undo circle clipped"
            if scale > 1:
                assert abs(line[199]-line[193]) > 12, "spring clipped the left edge of Undo"
            else:
                assert abs(line[197]-line[193]) < 5, "Undo leaked into the gutter"


def check_toolbar_editor():
    # WeType rotates the editable icons and their remove badges together.
    # Preserve source coverage even when the badge isn't at a slot centre.
    board = np.full((1008, 1272, 4), [228, 229, 234, 255], np.uint8)
    board[246:814, 36:1236, :3] = [246, 247, 248]
    jade = [35, 200, 145]
    board[53:148, 52:133, :3] = jade
    board[107:112, 91:104, :3] = 255
    board[51:148, 202:301, :3] = 255
    board[95:108, 227:245, :3] = 127
    board[42:84, 271:314, :3] = 187
    board[61:64, 282:302, :3] = 255
    board[565:705, 920:1030, :3] = [211, 244, 233]
    board[616:646, 967:976, :3] = jade
    for day in (False, True):
        def draw(clip):
            return render(board, True, 0, 3.5, clip, day, gradient=7)

        bar = draw((0, 30, 330, 162))
        assert min(bar[109, 95, :3]) > 245, "tick became a grey stroke"
        assert np.allclose(bar[70, 95, :3], jade, atol=2), "tick lost its green face"
        minus, badge, face, ink = map(luma, (bar[62, 292], bar[54, 292], bar[98, 255], bar[98, 237]))
        direction = 1 if day else -1
        assert direction*(minus-badge) > 85, "remove badge lost its minus"
        assert direction*(face-ink) > 135, "editing glyph too faint"
        assert np.ptp([luma(p) for p in bar[61:64, 282:302].reshape(-1, 4)]) < 4, "remove stroke acquired a rim"
        tiles = draw((914, 556, 1033, 714))
        assert np.max(np.abs(tiles[685, 971, :3].astype(int)-tiles[701, 971, :3])) < 5, \
            "selected tool crossed into action-key tint"
        assert direction*(luma(tiles[680, 971])-luma(tiles[630, 971])) > 78, "selected icon too faint"


def check_font_strip():
    # The scrollable samples share a single pale capsule. Its paint is
    # already mixed into both the active green and the black lettering.
    board = np.full((1008, 1272, 4), [227, 228, 233, 255], np.uint8)
    paper = [248, 248, 249]
    board[34:168, 47:1225, :3] = paper
    for x, colour in ((150, [22, 172, 102]), (400, [0, 0, 0]), (1150, [128, 128, 129])):
        board[87:119, x:x+33, :3] = np.rint(np.linspace(paper, colour, 33))
    for day in (False, True):
        def draw(source):
            return render(source, True, 0, 3.5, (85, 77, 1190, 124), day, gradient=7)

        result = draw(board)
        for x, floor in ((150, 65), (400, 155), (1150, 68)):
            edge = luma(result[101, x:x+33]) * (-1 if day else 1)
            assert edge[-1]-edge[0] > floor, "font strip legend lost contrast"
            assert np.diff(edge).min() >= -2, "halo on font strip"
        assert np.ptp(result[101, 182, :3]) > 84, "active font lost its colour"
        assert abs(luma(result[101, 150])-luma(result[101, 147])) < 3, "glow outside font glyph"
        other = board.copy()
        other[34:168, 535:797, :3] = [227, 228, 233]
        assert not np.array_equal(result[101, 166], draw(other)[101, 166]), "unguarded font strip"


def check_layout_selection():
    for height, offset, column, row in ((1008, 0, 1, 1), (1311, 128, 2, 0)):
        board = np.full((height, 1272, 4), [220, 222, 227, 255], np.uint8)
        board[246+offset:841+offset, 36:1236, :3] = [246, 246, 248]
        left, top = 69+283*column, 279+offset+280*row
        board[top:top+247, left:left+283, :3] = 255
        x, y = left+122, top+190
        board[y-9:y+10, x:x+33, :3] = np.rint(np.linspace([255]*3, [35, 200, 145], 33))
        for day in (False, True):
            def draw(source):
                return render(source, True, 0, 3.5, (x-10, y-11, x+40, y+11), day, gradient=7)

            result = draw(board)
            edge = luma(result[y, x:x+33]) * (-1 if day else 1)
            assert np.diff(edge).min() >= -2, "halo on selected keyboard name"
            assert edge[-1]-edge[0] > 75, "selected keyboard name lost contrast"
            other = board.copy()
            other[:, :68, :3] = [220, 222, 227]
            assert not np.array_equal(result[y, x+16], draw(other)[y, x+16]), "unguarded chooser"


def check_one_handed_tools():
    # One-handed mode retains the full sheet. The narrower toolbar shifts
    # 259 units, while its side controls collapse to a vertical ellipsis.
    for right, day in product((False, True), repeat=2):
        start, rail = (259, 0) if right else (0, 1013)
        board = np.full((1008, 1272, 4), [220, 222, 227, 255], np.uint8)
        board[:188, :, :3] = [228, 229, 234]
        for x in (95, 237, 372, 507, 642, 777, 918):
            board[50:151, start+x-49:start+x+49, :3] = 255
            board[92:107, start+x-6:start+x+6, :3] = [35, 200, 145] if x == 95 else 127
        board[507:564, rail+98:rail+105, :3] = [154, 155, 158]
        board[530:541, rail+124:rail+135, :3] = [154, 155, 158]
        board[555:566, rail+124:rail+135, :3] = [153, 154, 158]
        board[598:607, rail+87:rail+94, :3] = [154, 155, 158]
        board[598:607, rail+94, :3] = [187, 189, 193]

        def draw(clip):
            return render(board, True, 0, 3.5, clip, day, gradient=7)

        top = draw((0, 40, 1272, 166))
        assert np.allclose(top[101, start+95, :3], [35, 200, 145], atol=2), "one-handed logo"
        for x in (237, 918):
            assert abs(luma(top[101, start+x])-luma(top[101, start+x+20])) > 128, "narrow toolbar"
        clip = (rail, 495, rail+259, 620)
        expanded = draw(clip)
        ink, edge, paper = [luma(expanded[603, rail+x]) for x in (91, 94, 99)]
        assert abs(ink-paper) > 103 and min(ink,paper) < edge < max(ink,paper), "side control label"
        # On the phone row 560 is the antialiased top of the frame, while
        # it is near the bottom of the middle dot after collapsing.
        board[555:561, rail+124:rail+135, :3] = [202, 204, 209]
        assert np.array_equal(expanded[603], draw(clip)[603]), "side label sampled a bevel"
        board[507:564, rail+98:rail+105, :3] = [220, 222, 227]
        board[550:561, rail+124:rail+135, :3] = [153, 154, 158]
        board[561:566, rail+124:rail+135, :3] = [220, 222, 227]
        collapsed = draw(clip)
        assert abs(luma(collapsed[535, rail+129])-luma(collapsed[535, rail+150])) > 100, "side dots"
        assert np.array_equal(top, draw((0, 40, 1272, 166))), "collapsing controls moved header"


def narrow_keys(panel, night, start):
    # Native one-handed paint on a full-width sheet. Its row pitch stays
    # fixed. The T9 mic spans the two gaps of a numeric bottom row.
    bg = [32]*3 if night else [220, 222, 227]
    cap = [95]*3 if night else [255]*3
    mod = [65]*3 if night else [183, 188, 196]
    board = np.full((1008, 1272, 4), bg+[255], np.uint8)
    cells = []

    def row(y, ends, paint=cap, h=157):
        for lo, hi in ends:
            board[y:y+h, start+lo:start+hi, :3] = paint
            cells.append((start+lo, y, start+hi, y+h))

    if panel in ('qwerty', 'symbols'):
        first = [(x, x+84) for x in (14,115,216,316,416,516,616,716,816,916)]
        if panel == 'qwerty':
            row(201, first)
            row(386, [(64+100*i, 148+100*i) for i in range(9)])
            row(572, [(14,133), (881,1000)], mod)
            row(572, [(x,x+84) for x in (162,263,364,465,565,665,765)])
            row(758, [(14,146),(162,246),(807,1000)], mod)
            row(758, [(261,345),(361,681),(695,793)])
        else:
            for y in (201,386):
                row(y, [(15+100*i, 99+100*i) for i in range(10)])
            row(572, [(15,134),(880,999)], mod)
            row(572, [(165,264),(282,381),(400,498),(516,616),(634,733),(751,850)])
            board[786:887, start+15:start+134, :3] = [35,200,145]
            board[832:839, start+52:start+97, :3] = 255
    else:
        equal = [(197,392),(409,604),(621,816)]
        row(201, [(12,180)], mod, 527)
        for y in (201,380,562,744):
            row(y, [(833,1001)], mod, 166)
            row(y, equal if y < 744 or panel == 'numbers' else [(197,327),(344,667),(684,816)], cap, 166)
        row(744, [(12,180)], mod if panel == 'nine' else [35,200,145], 166)
    return board, cells


def check_one_handed_keys():
    for panel, right in product(('qwerty','nine','numbers','symbols'), (False,True)):
        start = 259 if right else 0
        board, cells = narrow_keys(panel, right, start)

        def paint(r):
            return render(board, True, 0, 3.5, (0,196,1272,924), not right,
                          gradient=7, roundness=r, backspace_icon=True).astype(int)

        straight, curved = paint(3), paint(14)
        delta = abs(curved-straight).max(axis=2)
        for x,y,x2,y2 in cells:
            # Four corners follow the user's radius. The key centre must be
            # stationary. A stray patch on a neighbour cannot pass the test.
            for left in (x+1,x2-19):
                for top in (y+6,y2-24):
                    assert (delta[top:top+18,left:left+18] > 8).sum() >= 34, (panel,right,x,y,left,top)
            assert delta[(y+y2)//2,(x+x2)//2] <= 1, 'moved centre'
        # The native rail starts outside the 1013-wide board. Its inner
        # gutter can receive a soft shadow, but the controls must not.
        rail = 0 if right else 1013
        assert not delta[:,rail:rail+259].any(), 'lens escaped into rail'
        assert max(delta[:,start:start+8].max(), delta[:,start+1005:start+1013].max()) <= 4, 'outer shadow'
        if panel == 'symbols':
            assert np.allclose(curved[819,start+72,:3], [35,200,145], atol=2)
            assert curved[835,start+74,:3].min() > 248, 'native return arrow'
        if panel == 'numbers':
            assert np.allclose(curved[800,start+96,:3], [35,200,145], atol=2), 'numeric return changed colour'
        if panel == 'qwerty':
            # A stock key on a shifted layout must not get the full-size
            # backspace icon or pressure pulse, even on the right.
            other = render(board, True, 0, 3.5, (start+880,572,start+1002,728), not right,
                           gradient=7, roundness=14, press=(1181.5,651.,1.))
            assert np.array_equal(curved[572:728,start+880:start+1002],other[572:728,start+880:start+1002])


def check_narrow_rail_and_fallback():
    for start in (0,259):
        board,_ = narrow_keys('qwerty', True, start)
        rail = 0 if start else 1013
        for x in (95,237,372,507,642,777,918):
            board[50:151, start+x-49:start+x+49, :3] = 77 if x==95 else 61
            board[92:107, start+x-6:start+x+6, :3] = [35,200,145] if x==95 else 158
        board[530:541, rail+124:rail+135, :3] = 99
        board[555:562, rail+124:rail+135, :3] = 99
        board[598:607, rail+87:rail+94, :3] = 99
        for day in (False,True):
            top = render(board,True,0,3.5,(0,45,1272,148),day)
            assert np.allclose(top[101,start+95,:3],[35,200,145],atol=2)
            assert abs(luma(top[73,start+95])-luma(top[73,start+237])) <= 5, 'narrow logo backing'
            for x in (237,918):
                assert abs(luma(top[101,start+x])-luma(top[101,start+x+20])) > 125, 'dark toolbar'
            dots = render(board,True,0,3.5,(rail,502,rail+259,620),day)
            assert abs(luma(dots[535,rail+129])-luma(dots[535,rail+146])) > 112, 'dark dots'
        # An opaque rail or a different row pitch is not a validated layout.
        board[200:920, rail:rail+259,:3] = 95
        clip = (start,196,start+270,360)
        assert np.array_equal(*[render(board, True,0,3.5,clip,roundness=r) for r in (3,14)])
        board[200:920, rail:rail+259,:3] = 32
        board[386:544, start:start+1013, :3] = 32
        assert np.array_equal(*[render(board, True,0,3.5,clip,roundness=r) for r in (3,14)])


def check_resized_narrow_footers():
    for width, height, start in ((1080,848,0),(1440,1157,259)):
        scale = width/1272
        for panel in ('qwerty','nine','numbers'):
            board,_ = narrow_keys(panel, start == 0, start)
            board = board[np.minimum((np.arange(height)/scale).astype(int),1007)[:,None],
                          (np.arange(width)/scale).astype(int)]
            # Preserve the vertical pitch and change just the bottom inset.
            # Swipe across the two T9 gaps and both numeric gaps at the same y.
            y = round((837 if panel=='qwerty' else 827)*scale)
            result = render(board,True,0,scale*3.5,(0,y-5,width,y+6),start>0)
            def sample(x):
                return luma(result[y, round((start+x)*scale)])
            gaps = {'qwerty':(353,688),'nine':(335,675),'numbers':(400,613)}[panel]
            for gap in gaps:
                assert min(sample(gap-27),sample(gap+27)) > sample(gap)+12, (width,panel,gap)
            if panel != 'numbers':
                assert sample(400) > sample(gaps[0])+12 and sample(613) > sample(gaps[1])+12


def check_numeric_action_colours():
    for night in (False, True):
        gap = [32]*3 if night else [215,217,223]
        cap = [95]*3 if night else [255]*3
        mod = [65]*3 if night else [183,188,196]
        base = np.full((1008,1272,4),gap+[255],np.uint8)
        base[202:726,15:226,:3] = mod
        for x in (247,513,779):
            base[380:545,x:x+245,:3] = cap
            base[745:908,x:x+245,:3] = cap
        for x in (15,1045):
            base[745:908,x:x+211,:3] = [35,200,145]
            base[823:831,x+69:x+142,:3] = 255
        for width, height in ((1080,848),(1272,1008),(1440,1157)):
            k = width/1272
            board = base[np.minimum((np.arange(height)/k).astype(int),1007)[:,None],
                         (np.arange(width)/k).astype(int)]
            y = round(827*k)
            result = render(board,True,0,3.5*k,(0,y-28,width,y+7),night)
            left, right = round(121*k),round(1151*k)
            assert np.allclose(result[y-23,left,:3],[35,200,145],atol=2), 'native numeric return'
            assert min(result[y,left,:3]) > 249, 'white return arrow'
            assert result[y-23,right,2] > int(result[y-23,right,1])+65, 'blue submit'


def check_handwriting_lookup():
    # S28 keeps a translucent copy of the letter rows under the canvas.
    # Only Return, Backspace and Enter are active.
    board = np.full((1008, 1272, 4), [215, 217, 223, 255], np.uint8)
    for x, y, w in ((1105, 573, 153), (1007, 759, 251)):
        board[y:y+153, x:x+w, :3] = [183, 188, 196]
        board[y+153:y+156, x:x+w, :3] = [160, 162, 166]
        board[y+54:y+93, x+62:x+70, :3] = [18, 18, 19]
    board[759:912, 202:310, :3] = [209, 211, 217]
    board[905:908, 206:209, :3] = [202, 204, 210]
    board[912:915, 202:310, :3] = [202, 204, 210]
    board[912:915, 15:186, :3] = [160, 162, 166]
    board[913, 241:251, :3] = [16, 16, 16]  # pen crossing the old bevel
    for day, held in product((False, True), repeat=2):
        board[759:912, 15:186, :3] = 252 if held else [35, 200, 145]
        board[833:837, 75:126, :3] = 48 if held else 255
        out = render(board, True, 0, 3.5, (0, 565, 1272, 930), day, gradient=7)
        for x in (50, 255):
            assert np.max(np.abs(out[912:915, x].astype(int)-out[916, x])) < 4, "ghost key on lookup"
        assert np.max(np.abs(out[906, 207].astype(int)-out[906, 202])) < 4, "ghost key corner"
        assert abs(luma(out[913, 245])-luma(out[913, 255])) > 90, "lost pen stroke"
        if held:
            assert abs(luma(out[835, 100])-luma(out[835, 53])) > 120, "held lookup arrow"
        else:
            assert np.all(out[835, 100, :3] == 255), "lookup arrow"
            assert np.allclose(out[835, 53, :3], [35, 200, 145], atol=2), "lookup return"
        for x, y in ((1169, 649), (1071, 835)):
            assert abs(luma(out[y, x])-luma(out[y, x+20])) > 90, "lookup control too faint"
            assert np.max(np.abs(out[y+79, x].astype(int)-out[y+82, x])) < 18, "lookup shadow became a rim"


def check_handwriting():
    # The drawing canvas moves out of the IME sheet in full-screen mode.
    # Compare both footers at the same distance from the bottom.
    for height in (622, 1311):
        y = height - 173
        gap = [215, 217, 223]
        keys = np.full((height, 1272, 4), gap + [255], np.uint8)
        for x, right in ((15, 143), (164, 292), (313, 441), (462, 590),
                         (611, 876), (897, 1026), (1047, 1257)):
            keys[y-75:y+76, x:right, :3] = [183, 188, 196] if x < 460 or x > 1040 else 252
        for x, grey in ((733, 177), (974, 190)):
            keys[y-9:y+9, x:x+15, :3] = np.rint(np.linspace(252, grey, 15))[:, None]
        keys[71:184, 16:124, :3] = 252
        keys[264:324, 45:112, :3] = [129, 130, 134]
        keys[245:305, 1170:1180, :3] = 25

        def draw(source, day, rect, icon=True):
            return render(source, True, 0, 3.5, rect, day, gradient=7, backspace_icon=icon,
                          backspace_pose=(1., 1., 19., 1.))

        for day in (False, True):
            band = (700, y-12, 1012, y+12)
            footer = draw(keys, day, band)
            for x in (733, 974):
                ramp = luma(footer[y, x:x+15]) * (-1 if day else 1)
                assert ramp[-1]-ramp[0] > 104 and np.diff(ramp).min() >= -2, (height, day, x)
            alternate = keys.copy()
            alternate[y-76:y+76, 878:895, :3] = 252
            assert not np.array_equal(footer, draw(alternate, day, band)), "unguarded handwriting layout"
            top = draw(keys, day, (16, 90, 1240, 325))
            assert np.array_equal(top, draw(keys, day, (16, 90, 1240, 325), False)), "animated hand delete"
            chip = luma(top[156:178, 67])
            assert np.max(np.abs(np.diff(chip))) < 4, "candidate tile split across the short header"
            if height == 1311:
                assert abs(float(luma(top[290, 60]))-float(luma(top[290, 34]))) > 92, "faint full-screen button"
            # New ink treatment must not recolour unrelated marks on the canvas.
            assert np.array_equal(top[230:322, 175:1230],
                                  draw(alternate, day, (175, 230, 1230, 322))[230:322, 175:1230])


def check_t9_and_numbers():
    # The two layouts share the upper rows but exchange gutters on the last
    # row. A quiet grey stroke belongs to the space/mode key only on T9.
    for night in (False, True):
        gap = [32, 32, 32] if night else [215, 217, 223]
        modifier = [65]*3 if night else [183, 188, 196]
        paper = 95 if night else 252
        qwerty = toolbar_fixture(0) if night else portrait_fixture()
        if not night:
            header = toolbar_fixture(0)[:196, :, 0]
            qwerty[:196, :, :3] = np.where(header[:, :, None] > 32, 255, gap)
        qwerty[86:116, 246:254, :3] = 158 if night else 127
        board = np.full_like(qwerty, gap + [255])
        board[:196] = qwerty[:196]
        board[203:725, 15:226, :3] = modifier
        equal = ((247, 492), (513, 758), (779, 1024))
        for y in (203, 383, 565):
            for lo, hi in equal:
                board[y:y+159, lo:hi, :3] = paper

        def header_pixels(source, day):
            return render(source, True, 0, 3.5, (40, 42, 320, 160), day)[42:160, 40:320]

        for day in (False, True):
            idle = header_pixels(qwerty, day)
            for t9 in (False, True):
                slots = ((247, 410), (431, 841), (862, 1024)) if t9 else equal
                board[746:905, :, :3] = gap
                for lo, hi in slots:
                    board[746:905, lo:hi, :3] = paper
                for x, grey in ((628, 143 if night else 177), (935, 130 if night else 190)):
                    board[815:841, x:x+11, :3] = np.rint(np.linspace(paper, grey, 11))[:, None]
                assert np.array_equal(idle, header_pixels(board, day)), "same toolbar changed across layouts"
                out = render(board, True, 0, 3.5, (400, 812, 951, 845), day)
                row = out[827, :, 0].astype(int)
                gaps = row[[420, 851]] - row[[502, 768]]
                assert np.all((gaps if not t9 else -gaps) > 12), "misplaced bottom-row gutters"
                for x, contrast in ((628, 130), (935, 100 if day else 109)):
                    edge = (row[x:x+11] - row[x]) * (-1 if day else 1)
                    assert np.diff(edge).min() >= -2, "halo on a bottom-row icon"
                    assert (edge[-1] > contrast if t9 else edge[-1] < 90), \
                        f"wrong legend weight for {t9=}, {day=}, {night=}, {x=}: {edge[-1]}"

            # A composition replaces the T9 toolbar with a selected tile.
            composing = board.copy()
            composing[:196, :, :3] = gap
            composing[71:184, 16:196, :3] = paper
            composing[96:154, 64:74, :3] = [38, 168, 107]
            choice = render(composing, True, 0, 3.5, (40, 90, 100, 150), day)
            assert np.allclose(choice[121, 68], [7, 193, 96, 255], atol=7), "T9 candidate recoloured"


def check_tool_pages():
    # As tool pages slide, icons and transparent edges can cross several
    # gaps at once. Keep each patch outside the observed tile and its gutter.
    gaps = ((525, 5), (838, 1266), (233, 636))
    crossings = [((379, 5),)]  # First row crossing the left edge.
    for count in (1, 2, 3):
        crossings.extend(combinations(gaps, count))
    for dark_source in (False, True):
        gap = [32,32,32,255] if dark_source else [224,225,230,255]
        icon = [248,248,248,255] if dark_source else [25,25,25,255]
        for day in (False, True):
            inset = 16
            pixels = np.full((1008+inset,1272,4), gap, np.uint8)
            pixels[:inset] = 0
            pixels[260:490,420:640,:3] = 65 if dark_source else 251
            pixels[300:400,498:510] = icon

            def tile():
                return render(pixels, True, inset, density=3.5, daylight=day,
                              gradient=7, clip=(390,250,650,520))[250:520,390:650]

            idle = tile()
            for points in crossings:
                for colours in product((icon, [0, 0, 0, 0]), repeat=len(points)):
                    for (y, x), colour in zip(points, colours):
                        pixels[y-17:y+17, x-5:x+6] = colour
                    assert np.array_equal(tile(), idle), (
                        f"tool page flashed with {points=}, {colours=}, {day=}, {dark_source=}")
                for y, x in points:
                    pixels[y-17:y+17, x-5:x+6] = gap

            # A header with artwork, opposing fills or a transparent band
            # must not override the visible host skin below it.
            opposite = [224, 225, 230, 255] if dark_source else [32, 32, 32, 255]
            for a, b in ((gap, opposite), (opposite, gap), (icon, icon),
                         ([0, 0, 0, 0],) * 2, ([32, 180, 32, 255],) * 2):
                pixels[inset:inset+40, :636] = a
                pixels[inset:inset+40, 636:] = b
                assert np.array_equal(tile(), idle), f"obscured header changed the tool page: {a=}, {b=}"


def portrait_fixture():
    # A square-cornered source key with a baked shadow and a single stroke.
    # Two small distant swatches complete the default 26-key layout probes.
    gap = [224, 225, 230, 255]
    pixels = np.full((1008, 1272, 4), gap, np.uint8)
    pixels[203:354, 15:123, :3] = 251
    pixels[354:357, 19:120, :3] = [184, 189, 196]
    pixels[395:427, 95:137, :3] = 251
    pixels[580:617, 620:652, :3] = 251
    pixels[249:312, 65:73, :3] = 28
    pixels[249:312, 64, :3] = 141
    return pixels


def check_daylight():
    pixels = portrait_fixture()
    pixels[72:184, 16:124, :3] = 251
    pixels[96:154, 48:56, :3] = [38, 168, 107]
    pixels[96:154, 47, :3] = [145, 210, 179]  # half-covered edge
    out = render(pixels, True, 0, density=3.5, clip=(136, 304), daylight=True)
    face, ink = out[280, 50], out[280, 68]
    assert face[:3].min() > 185 and face[3] > 100, f"dim daylight cap: {face}"
    assert ink[:3].max() < 85 and ink[3] > 220, f"daylight legend: {ink}"
    assert int(ink[0]) + 15 < out[280, 64, 0] < int(face[0]) - 15, "daylight letter edge"
    tile = out[124, 32]
    assert tile[:3].min() > 175 and tile[3] > 140, f"dim daylight tile: {tile}"
    assert np.allclose(out[124, 48:56], [7, 193, 96, 255], atol=7), "daylight green fill"
    assert 35 < out[124, 47, 0] < int(tile[0]) - 35, "daylight candidate edge"


def check_style_controls():
    pixels = portrait_fixture()
    pixels[72:184, 16:124, :3] = 251
    pixels[96:154, 48:56, :3] = [38, 168, 107]
    pixels[96:154, 47, :3] = [145, 210, 179]
    # The upper corner of a squared-off key exposes a little original gutter.
    pixels[206:211, 17:25, :3] = [184, 189, 196]
    for day in (False, True):
        def sample(rect=(74, 284), **controls):
            # Keep full-size shader coordinates, but shade just the tested
            # rectangle and copy only the top-left probes for comparisons.
            return render(pixels, True, 0, density=3.5, clip=rect,
                          daylight=day, **controls)[:284, :74].astype(int)

        base = sample()
        opaque = sample((30, 55, 71, 281), transparency=0)
        clear = sample((30, 55, 71, 281), transparency=80)
        assert opaque[60, 40, 3] == opaque[124, 32, 3] == 255, "unexpected transmission"
        assert abs(base[60, 40, 3] - (189 if day else 144)) <= 1, "changed default glass"
        assert clear[60, 40, 3] < base[60, 40, 3] - 30, "transmission control"
        assert np.allclose(opaque[280, 68], clear[280, 68], atol=3), "translucent legend"
        fallback = render(pixels, False, 0, density=3.5, clip=(30, 55, 44, 127),
                          daylight=day, transparency=80)
        assert fallback[60, 40, 3] == fallback[124, 32, 3] == 255, "blur unavailable"

        tight, rounder = sample(roundness=3), sample(roundness=14)
        assert tight[210, 21, 0] > base[210, 21, 0] + 10, "minimum key radius"
        assert base[216, 27, 0] > rounder[216, 27, 0] + 10, "maximum key radius"
        assert np.array_equal(tight[:190], rounder[:190]), "key radius changed header"
        assert np.array_equal(tight[280, 68], rounder[280, 68]), "radius changed legend"

        matte = sample((48, 205, 63, 281), shine=0)
        gloss = sample((48, 205, 63, 281), shine=100)
        assert np.array_equal(matte[280, 50], gloss[280, 50]), "shine changed key centre"
        if day:
            assert gloss[210, 60, 0] < matte[210, 60, 0] - 4, "light bevel contrast"
        else:
            assert matte[207, 60, 0] < base[207, 60, 0] < gloss[207, 60, 0], "rim strength"

        custom = sample((30, 120, 70, 281), accent=0xFF4589FF)
        assert np.allclose(custom[124, 50], [69, 137, 255, 255], atol=2), "custom colour"
        # The night tile's red sits next to this accent's, so allow equality.
        assert min(custom[124, 32, 0], 69) <= custom[124, 47, 0] <= max(custom[124, 32, 0], 69)
        assert np.array_equal(custom[190:281, 30:70], base[190:281, 30:70]), "accent recoloured keycaps"


def check_portrait_cap():
    pixels = portrait_fixture()
    gap = pixels[0, 0]
    out = render(pixels, True, 0, density=3.5, clip=(136, 371))
    assert np.array_equal(out, render(pixels, True, 0, density=3.5, clip=(136, 371), panel_hint=1.0)), \
        "panelHint=1 drifted on valid QWERTY layout"
    plate = out[369, 60]
    clean = pixels.copy()
    clean[354:357, 19:120] = gap
    plain = render(clean, True, 0, density=3.5, clip=(136, 371))
    assert np.array_equal(out, plain), "host shadow leaked"
    corner = out[212, 16:44, 0].astype(int)
    assert corner[0] == plate[0] and corner.max() > int(plate[0]) + 40, "square corner"
    assert np.any((corner > int(plate[0]) + 8) & (corner < corner.max() - 25)), "aliased arc"
    face = int(out[280, 50, 0])
    assert out[207, 60, 0] > face + 8 and out[352, 60, 0] > face + 8, "missing inner rim"
    assert np.allclose(out[280, 60:64, 0], face, atol=3), "rim around a letter"
    assert face + 15 < out[280, 64, 0] < int(out[280, 65, 0]) - 15, "lost stroke coverage"

    # The idle toolbar and a composition share one top corner, so the
    # silhouette does not jump between them. It clears the first glyph.
    pixels[50:72, 86:102, :3] = 252
    pixels[50:72, 1165:1190, :3] = 252
    idle = render(pixels, True, 0, density=3.5, clip=(50, 50))
    assert idle[3, 3, 3] == 0, "idle corner too square"
    pixels[50:72, 86:102] = gap
    pixels[8:15, 15:19, :3] = 22
    composing = render(pixels, True, 0, density=3.5, clip=(50, 50))
    assert composing[11, 17, 3] >= 250, "corner cut into composition"
    assert np.array_equal(idle[:50, :50, 3] > 0, composing[:50, :50, 3] > 0), \
        "corner changed between toolbar and composition"

    # Keep the first key's paint and gutters, but invalidate a different
    # row. The blank area below the paint must remain blank at this size,
    # even when panelHint suggests a portrait layout.
    pixels[580:617, 620:652] = gap
    pixels[236:357, 15:123] = gap
    for hint in (0.0, 1.0, 2.0, 3.0):
        other = render(pixels, True, 0, density=3.5, clip=(136, 304), panel_hint=hint)
        assert np.allclose(other[260:300, 15:123], other[280, 130], atol=2), f"phantom cap (panelHint={hint})"

    # Other phones add a different strip below the rows. The caps stay put.
    pixels = portrait_fixture()
    for height in (999, 1022):
        resized = np.full((height, 1272, 4), gap, np.uint8)
        rows = min(height, 1008)
        resized[:rows] = pixels[:rows]
        fitted = render(resized, True, 0, density=3.5, clip=(136, 364))
        assert np.allclose(fitted[196:364, :136].astype(int), out[196:364, :136].astype(int), atol=2), \
            f"cap lost at a sheet height of {height}"
    # A height this far off is another layout, even if the first probes agree.
    stretched = np.full((1200, 1272, 4), gap, np.uint8)
    stretched[:1008] = pixels
    flat = render(stretched, True, 0, density=3.5, clip=(136, 364))
    assert not np.allclose(flat[196:364, :136].astype(int), out[196:364, :136].astype(int), atol=2), \
        "cap drawn on an unrelated sheet height"


def check_legend_edges(blur):
    # Magnify the coverage ramp of a black letter and a pale grey icon on
    # the same key. A separate rim around either stroke shows up as a dip.
    pixels = np.full((336, 420, 4), [224, 225, 230, 255], np.uint8)
    pixels[80:155, 8:133, :3] = 251
    for y, ink in [(104, 28), (134, 179)]:
        ramp = np.rint(np.linspace(251, ink, 17))
        profile = np.r_[ramp, np.full(10, ink), ramp[::-1]]
        pixels[y - 8:y + 9, 30:74, :3] = profile[:, None]
    out = render(pixels, blur, 0, clip=(100, 150)).astype(float)
    # Inspect the visible result, including the glass alpha over either
    # bright or dark content. Test both directions of the key highlight.
    alpha = out[:, :, 3] / 255
    for background in ([0, 220] if blur else [0]):
        value = out[:, :, :3].mean(axis=2) * alpha + background * (1 - alpha)
        for y, label, contrast in [(104, "letter", 80), (134, "mic", 32)]:
            for edge in (value[y, 24:52], value[y, 79:51:-1]):
                message = f"{label}, blur={blur}, bg={background}: {edge.round().astype(int)}"
                assert edge[-1] - edge[0] >= contrast, f"low contrast {message}"
                assert np.diff(edge).min() >= -6, f"dark fringe {message}"
                assert np.diff(edge).max() < 0.35 * (edge[-1] - edge[0]), f"hard edge {message}"


def check_candidate_colour(blur):
    pixels = np.full((336, 420, 4), [224, 225, 230, 255], np.uint8)
    pixels[25:59, 8:83, :3] = 251
    # Two filled strokes precomposited onto the first near-white candidate tile.
    coverage = np.array([.25, .5, .75, 1, 1, 1, .75, .5, .25])[:, None]
    strokes = [(24, [27, 165, 105]), (42, [7, 171, 98]), (60, [38, 168, 107])]
    for x, green in strokes:
        pixels[32:52, x:x + 9, :3] = np.rint(251 * (1 - coverage) + green * coverage)
    # The same green occurs in artwork in the keyboard body, next to other hues.
    art = np.array([[27, 165, 105], [230, 141, 35], [126, 56, 206]], np.uint8)
    pixels[120:128, 20:44, :3] = np.repeat(art, 8, axis=0)
    out = render(pixels, blur, 0, clip=(90, 130)).astype(int)
    tile = out[42, 18]
    # At night the tile is lifted over the plate like a keycap, not a fixed chip.
    plate = out[42, 200]
    assert plate[0] + 15 < tile[0] < 100 and tile[3] >= plate[3], \
        f"candidate backing: {tile} over {plate}"
    for x, green in strokes:
        stroke = out[42, x:x + 9]
        assert np.allclose(stroke[3:6], [7, 193, 96, 255], atol=7), f"green fill: {green}"
        for edge in (stroke[:4], stroke[:4:-1]):
            assert np.all(edge[:, 0] <= tile[0] + 5), f"bright candidate halo: {green}"
            assert np.all(np.diff(edge[:, 1]) >= -2), f"candidate fringe: {green}"
            assert tile[1] + 10 < edge[0, 1] < edge[1, 1] < edge[2, 1], f"aliasing: {green}"
    assert np.allclose(out[124, 24:44:8, :3], art, atol=3), "keyboard artwork recoloured"
    # Same green in the same row, but without the selection tile.
    pixels[25:59] = [224, 225, 230, 255]
    pixels[32:52, 24:33, :3] = art[0]
    toolbar = render(pixels, blur, 0, clip=(48, 60))
    assert np.allclose(toolbar[42, 28, :3], art[0], atol=3), "toolbar logo recoloured"


def check_panel_glass():
    # First suggestions have variable width. Only the painted outline
    # should react to side light, even where a character touches the rim.
    for night in (False, True):
        gap = [32, 32, 32, 255] if night else [224, 225, 230, 255]
        paper = 65 if night else 251
        for day in (True, False):
            for width in (136, 364):
                pixels = np.full((1008, 1272, 4), gap, np.uint8)
                pixels[71:184, 16:width, :3] = paper
                pixels[96:154, 64:74, :3] = [38, 168, 107]
                pixels[96:154, width+37:width+48, :3] = 243 if night else 25
                left, right = [render(pixels, True, 0, 3.5, (440, 194), day,
                                      tilt=(x, 0.)) for x in (-.22, .22)]
                assert luma(left[125, 17]) > luma(right[125, 17]) + 10
                assert luma(right[125, width-2]) > luma(left[125, width-2]) + 10
                assert np.array_equal(left[100:150, 58:79], right[100:150, 58:79])
                assert np.array_equal(left[:, width+4:], right[:, width+4:])
                assert np.array_equal(left[:, :, 3], right[:, :, 3])

        # Free-moving tool and clipboard tiles inherit the coating but
        # preserve source artwork. Nothing is aligned to a fixed grid.
        pixels = np.full((1008, 1272, 4), gap, np.uint8)
        pixels[260:490, 420:640, :3] = paper
        pixels[300:400, 498:510, :3] = [230, 141, 35]
        raw, ice = [render(pixels, True, 0, 3.5, (390, 250, 650, 520), finish=f)
                    for f in (0, 3)]
        assert not np.array_equal(raw[325, 450], ice[325, 450])
        assert np.array_equal(raw[325, 503], ice[325, 503])
        assert np.array_equal(raw[501, 515], ice[501, 515])

    # Ten columns on both upper rows, six wider items on row three.
    pixels = np.full((1008, 1272, 4), [224, 225, 230, 255], np.uint8)
    for y in (203, 388):
        for x in (15, 141, 267):
            pixels[y:y+153, x:x+108, :3] = 251
    pixels[572:724, 203:332, :3] = 251
    pixels[612:685, 264:270, :3] = 25
    pixels[787:870, 35:165, :3] = [38, 195, 144]
    a, b = [render(pixels, True, 0, 3.5, (365, 890), roundness=r) for r in (4, 12)]
    for y, x in [(214, 22), (399, 22), (585, 211)]:
        assert int(a[y, x, 0]) > int(b[y, x, 0]) + 20, "symbol key did not round"
    assert np.array_equal(a[637, 266], b[637, 266])
    assert np.array_equal(a[744:], b[744:]), "category strip became a key"


def check_symbol_strip():
    # The category strip is flat. In the light source skin the antialiased
    # edges of a 50% grey label pass through the modifier key's paint range.
    # Include a page with a different third row, and a scrolled selection.
    for night, wide in product((False, True), repeat=2):
        gap = [32, 32, 32] if night else [215, 217, 223]
        cap = 95 if night else 252
        pixels = np.full((1008, 1272, 4), gap + [255], np.uint8)
        for y in (203, 388):
            pixels[y:y+153, 15:123, :3] = cap
        pixels[572:724, 203:420 if wide else 332, :3] = cap
        pixels[787:884, 15:168, :3] = [35, 200, 145]
        pixels[833:837, 67:119, :3] = 255
        pixels[832, 67:119, :3] = [201, 241, 228]
        ramp = np.linspace(0, 0.5, 21)
        coverage = np.r_[ramp, 0.5, ramp[::-1], 0.05, 1.0, 0.05][:, None]
        x = 831 if wide else 347
        pixels[820:851, x:x+len(coverage), :3] = np.rint(
            gap * (1 - coverage) + (255 if night else 0) * coverage)
        pixels[831:838, 538:547, :3] = [201, 52, 145]
        for day, blur in product((False, True), repeat=2):
            def draw(board, shine):
                return render(board, blur, 0, 3.5, (12, 815, 910, 856), day,
                              gradient=7, strength=70, shine=shine)

            out = draw(pixels, 100)
            assert np.array_equal(out[835, 40], [35, 200, 145, 255]), "return key recoloured"
            assert np.array_equal(out[831:838, 90], pixels[831:838, 90]), "hollow return arrow"
            assert np.array_equal(out[835, 543], [201, 52, 145, 255]), "coloured artwork changed"
            assert np.array_equal(out[835, x:x+46], draw(pixels, 0)[835, x:x+46]), "rim on category"
            row = out[835, x:x+46].astype(float)
            alpha = row[:, 3]/255
            for bg in (0, 255):
                lum = luma(row) * alpha + bg * (1-alpha)
                ink = (lum - lum[0]) * (-1 if day else 1)
                assert ink[20] > 80 and ink[44] > ink[20]+8, "unreadable or indistinct labels"
                assert 2 < ink[43] < ink[20]/3, "selection background lost"
                for edge in (ink[:21], ink[42:21:-1]):
                    assert np.diff(edge).min() >= -2, "halo along category edge"
                    assert np.diff(edge).max() < 0.15*ink[20], "category edge lost antialiasing"
            # The margin and the green return key identify this strip, even on
            # a different host grid. An ordinary row must retain its shading.
            other = pixels.copy()
            other[787:884, 15:168, :3] = gap
            assert not np.array_equal(out[835, x:x+46], draw(other, 100)[835, x:x+46])


def check_category_bar_widths():
    # On a dark source skin, a single colourful item in the upper rows may
    # resemble one edge of a one-handed layout. It must not change the footer.
    for emoji, start, held, day in product((True,False),(-1,0,259),(True,False),(True,False)):
        small = start >= 0
        off = max(start,0)
        if emoji:
            y,top,bottom = 853,810,897
            left,right = (33,146) if small else (41,190)
        else:
            y,top,bottom = 835,787,884
            left,right = (16,133) if small else (15,168)
        cx = (left+right)//2
        sheet = np.full((1008,1272,4),[32,32,32,255],np.uint8)
        board = sheet[:,off:off+(1013 if small else 1272)]
        board[top:bottom,left:right,:3] = 95 if held else [35,200,145]
        board[bottom:bottom+3,left+5:right-5,:3] = 14
        board[y-2:y+3,cx-22:cx+23,:3] = 225 if held else 255
        edge = np.array([32,40,83,144,144,142,111,32])[:,None]
        board[y-8:y+9,436:444,:3] = edge
        board[y-3:y+4,942:948,:3] = 233
        sheet[204:288,1215:1263,:3] = 114
        clip = (0,top-5,1272,bottom+6)
        out = render(sheet,True,0,3.5,clip,day,gradient=18)
        cells = out[:,off:off+board.shape[1]]
        chan = cells[y,436:444,1].astype(float)
        ink = (chan-chan[0])*(-1 if day else 1)
        assert ink.min()>=-2 and ink[3]>72, (emoji,start,held,day,chan)
        assert abs(ink[-1])<3 and 0<ink[2]<ink[3] and 0<ink[-2]<ink[3], chan
        assert abs(int(cells[y,945,1])-int(cells[y,932,1]))>95
        if held:
            assert abs(int(cells[y,cx,1])-int(cells[y,left+10,1]))>75
        else:
            assert np.array_equal(cells[y,cx,:3],[255,255,255])
            assert np.array_equal(cells[y,left+10,:3],[35,200,145])
        assert abs(int(cells[bottom,cx,1])-int(cells[bottom+4,cx,1]))<=3
        sheet[204:288,1215:1263,:3] = 32
        sheet[204:288,35:102,:3] = 114
        other = render(sheet,True,0,3.5,clip,day,gradient=18)
        assert np.array_equal(out[top:bottom],other[top:bottom]), (emoji,start,held,day)


def check_category_footer():
    # Emoji/stickers and punctuation have different return buttons. The
    # three rows immediately below each fill are a baked grey shadow.
    for emoji, pressed in product((True, False), repeat=2):
        cx, y, left, right, top, bottom = ((115, 853, 41, 190, 810, 897) if emoji
                                           else (91, 835, 15, 168, 787, 884))
        gap = np.array([214, 216, 222])
        board = np.full((1008, 1272, 4), [*gap, 255], np.uint8)
        fill = np.array([252]*3 if pressed else [35, 200, 145])
        arrow = np.array([48]*3 if pressed else [255]*3)
        board[top:bottom, left:right, :3] = fill
        board[y-3:y+3, cx-25:cx+26, :3] = arrow
        board[y-4, cx-25:cx+26, :3] = np.rint(.25*fill + .75*arrow)
        shadow = np.array([[153, 155, 158], [161, 163, 166], [190, 191, 196]])
        board[bottom:bottom+3, left+4:right-4, :3] = shadow[:, None, :]
        # The bottom corners blend the green face with the baked shadow.
        edge = np.linspace(1., 0., 13)[:, None]
        board[bottom-1, right-13:right, :3] = np.rint(fill*edge + [161, 163, 166]*(1-edge))
        # Unselected host icons are 50% black, including a soft trailing pixel.
        board[y-6:y+6, 361:368, :3] = [[137, 138, 142], [108, 109, 112], [107, 108, 111],
                                      [107, 108, 111], [166, 167, 172], [207, 209, 214], gap]
        board[y-8:y+9, 248:301, :3] = [203, 205, 211]
        board[y-3:y+3, 270:276, :3] = 0
        board[y-3:y+3, 1165:1173, :3] = [21, 21, 22]
        for day, blur in product((True, False), repeat=2):
            def draw(target, shine):
                return render(target, blur, 0, 3.5, (0, y-5, 1220, bottom+5), day,
                              gradient=7, strength=70, shine=shine)
            out = draw(board, 100)
            plain = draw(board, 0)
            assert np.array_equal(out[y, 350:371], plain[y, 350:371]), "bevel around emoji ink"
            assert np.array_equal(out[y, 1160:1180], plain[y, 1160:1180]), "bevel around footer delete"
            assert np.array_equal(out[bottom:bottom+3, cx], plain[bottom:bottom+3, cx]), "lit shadow"
            if not pressed:
                assert np.array_equal(out[y-4:y+4, cx], board[y-4:y+4, cx]), "return arrow pixels"
                assert np.array_equal(out[y, left+12, :3], fill), "return green changed"
            for bg in (0, 255):
                def visible(p):
                    alpha = p[..., 3].astype(float)/255.
                    light = (p[..., :3] * [0.25, 0.65, 0.10]).sum(axis=-1)
                    return light*alpha + bg*(1-alpha)
                row = visible(out[y])
                contrast = (row[357]-row) * (1 if day else -1)
                assert contrast[363] > 80 and abs(contrast[367]) < 3, "faint inactive icon"
                assert np.diff(contrast[363:368]).max() < 2, "glowing icon edge"
                if emoji:
                    # Tighten the clock's soft rim without turning either
                    # edge into a hard cut.
                    assert .79 < contrast[361]/contrast[363] < .96, "soft clock rim"
                    assert .30 < contrast[365]/contrast[363] < .55, "lost antialiasing"
                assert contrast[270] > contrast[363]+7 and contrast[255] > 3, "selection lost"
                assert abs(row[cx]-row[left+15]) > 65, "arrow lost during press"
                band = visible(out[bottom:bottom+4, left+5:right-5])
                assert np.max(np.abs(band[:3]-band[-1])) < 4, "bright line under return key"
                if not pressed:
                    corner = visible(out[bottom-1, right-13:right+1])
                    assert corner.max() <= max(corner[0], corner[-1])+2, "bright return corner"
            # A different button or a coloured tile must not opt a page into
            # footer treatment, even when the other probes match.
            other = board.copy()
            other[top:bottom, left:right, :3] = gap
            assert not np.array_equal(out[y, 360:370], draw(other, 100)[y, 360:370])


def check_expanded_suggestions():
    gap = [224, 226, 231]
    rail = [198, 201, 208]
    delete = [183, 188, 196]
    board = np.full((1008, 1272, 4), gap + [255], np.uint8)
    board[188:928, :212, :3] = rail
    board[780:928, 1060:, :3] = delete
    board[335, 212:, :3] = [201, 203, 207]
    board[234:264, 458:480, :3] = [220, 60, 115]
    lines = [(82, 250, rail), (291, 250, gap), (1146, 844, delete)]
    for x, y, fill in lines:
        board[y-12:y+12, x:x+25, :3] = np.rint(np.linspace(fill, np.multiply(fill, 0.1), 25))
    for day, blur in product((False, True), repeat=2):
        def draw(source, region):
            return render(source, blur, 0, 3.5, region, day, gradient=7, strength=70)

        for x, y, _ in lines:
            out = draw(board, (x-1, y-1, x+26, y+2))
            edge = luma(out[y, x:x+25]) * (-1 if day else 1)
            assert 90 < edge[-1] - edge[0], "faint candidate legend"
            assert np.diff(edge).min() >= -2 and np.diff(edge).max() < 16, "candidate rim or jaggies"
        out = draw(board, (440, 240, 499, 345))
        assert np.array_equal(out[253, 465], board[253, 465]), "coloured result lost"
        assert abs(luma(out[335, 465])-luma(out[334, 465])) > 6, "missing separator"
        unknown = board.copy()
        unknown[780:928, 1060:, :3] = gap
        region = (290, 245, 320, 257)
        assert not np.array_equal(draw(board, region)[250, 291:316],
                                  draw(unknown, region)[250, 291:316]), "unguarded grid"
        # The English list spans the full width. Its first word can also
        # cross the sample column used by the Pinyin layout.
        english = board.copy()
        english[188:928, :212, :3] = gap
        english[238:262, 82:107, :3] = np.rint(np.linspace(gap, np.multiply(gap, 0.1), 25))
        english[238:262, 216:221, :3] = 24
        region = (80, 240, 320, 260)
        out = draw(english, region)
        edge = luma(out[250, 82:107]) * (-1 if day else 1)
        assert edge[-1] - edge[0] > 90 and np.diff(edge).min() >= -2, "halo on English list"
        assert np.array_equal(out[250, 291:316], draw(board, region)[250, 291:316])


def check_dark_source_captions():
    # The dark host has a flat 93/255 panel and 158/255 secondary labels.
    # Both output palettes should recover the ink, including intermediate coverage.
    board = np.full((1008,1272,4),[32,32,32,255],np.uint8)
    for lo,hi in ((43,147),(732,1083),(1125,1230)):
        board[48:154,lo:hi,:3] = 61
    board[245:481,79:315,:3] = 93
    board[285:355,185:207,:3] = 239
    board[420:448,125:146,:3] = np.rint(np.linspace(93,158,21))[:,None]
    other = board.copy()
    other[48:63,732:1083,:3] = 32
    for day in (False,True):
        def tile(source):
            return render(source,True,0,3.5,(90,263,243,458),day,gradient=7)

        page, control = tile(board), tile(other)
        edge = luma(page[430,125:146]) * (-1 if day else 1)
        assert np.diff(edge).min() >= -2, "dark caption halo"
        assert edge[-1]-edge[0] > 125, "faint dark source caption"
        assert abs(luma(page[430,145])-luma(control[430,145])) > 20, "did not isolate tool grid"
        assert np.array_equal(page[270:362,100:239], control[270:362,100:239]), "changed white icon or tile"


def check_tool_header():
    board = np.full((1008, 1272, 4), [227, 228, 233, 255], np.uint8)
    for left, right in ((43, 147), (732, 1083), (1125, 1230)):
        board[48:154, left:right, :3] = 255
    for x in (80, 850, 1168):
        board[88:118, x:x+21, :3] = np.rint(np.linspace(255, 127, 21))[:, None]
    board[540:766, 950:1180, :3] = [245, 246, 247]
    board[700:730, 1050:1060, :3] = [147, 148, 148]
    for day in (False, True):
        def draw(source):
            return render(source, True, 0, 3.5, (60, 80, 1210, 125), day, gradient=7)

        out = draw(board)
        for x in (80, 850, 1168):
            edge = luma(out[101, x:x+21]) * (-1 if day else 1)
            assert edge[-1] - edge[0] > 95 and np.diff(edge).min() >= -2, "faint tool button"
        other = board.copy()
        other[48:64, 732:1083, :3] = [227, 228, 233]
        assert not np.array_equal(out[101, 870], draw(other)[101, 870]), "unguarded tool header"
        def caption(source):
            return render(source, True, 0, 3.5, (1035, 690, 1080, 740), day, gradient=7)[714, 1055]

        boost = luma(caption(board)) - luma(caption(other))
        assert (boost == 0 if day else boost > 20), "dark tool captions need a local contrast boost"


def check_gradients():
    pixels = portrait_fixture()
    pixels[72:184, 16:124, :3] = 251
    pixels[96:154, 48:56, :3] = [38, 168, 107]
    pixels[96:154, 47, :3] = [145, 210, 179]
    art = np.array([[12, 120, 230], [230, 141, 35], [126, 56, 206]], np.uint8)
    pixels[120:128, 20:44, :3] = np.repeat(art, 8, axis=0)

    # Supplying the original palette, or a zero-strength preset, must retain
    # the material byte-for-byte. This protects the default appearance.
    baseline = render(pixels, True, 0, density=3.5, clip=(320, 760))
    original = render(pixels, True, 0, density=3.5, clip=(320, 760),
                      gradient=0, strength=100)
    disabled = render(pixels, True, 0, density=3.5, clip=(320, 760),
                      gradient=7, strength=0)
    assert np.array_equal(original, baseline), "original gradient changed the default"
    assert np.array_equal(disabled, baseline), "zero gradient strength changed the default"

    # The classic and painting presets, and the user's own gradient at its default hues, are
    # deliberately distinct on both keyboard palettes.
    # Probe a background point, never a source glyph or keycap.
    for daylight in (False, True):
        samples = []
        for gradient in TINT_IDS:
            out = render(pixels, True, 0, density=3.5, daylight=daylight,
                         gradient=gradient, strength=75, clip=(309, 349, 312, 352))
            samples.append(tuple(out[350, 310, :3]))
        assert len(set(samples)) == len(TINT_IDS), f"gradient presets collapsed in {'light' if daylight else 'dark'} mode"

    # The added colour field lives below the host art. Text, selected words and
    # the top safety mask remain under their existing tests' rendering paths.
    # A preset and the user's own gradient share these rules.
    masked = pixels.copy()
    masked[:20] = [0, 0, 0, 0]
    for preset in (6, CUSTOM, 10):
        gradient = render(masked, True, 0, density=3.5, daylight=True,
                          accent=0xFF4589FF, gradient=preset, strength=75,
                          clip=(136, 304))
        assert gradient[11, 17, 3] == 0, f"gradient {preset} filled the protected top mask"
        assert np.allclose(gradient[124, 48:56], [69, 137, 255, 255], atol=7), \
            f"gradient {preset} recoloured the selected candidate"
        artwork = render(masked, True, 0, density=3.5, daylight=True,
                         gradient=preset, strength=75, clip=(136, 304))
        assert np.allclose(artwork[124, 24:44:8, :3], art, atol=4), \
            f"gradient {preset} recoloured keyboard artwork"
        assert gradient[280, 68, :3].max() < 90, f"gradient {preset} reduced key legend contrast"

    # Gradients remain visible when compositor blur is unavailable and when
    # transmission is disabled. Both fallback paths must stay opaque.
    for blur, transmission, label in ((False, 44, "no blur"), (True, 0, "opaque")):
        def swatch(preset, amount):
            return render(pixels, blur, 0, density=3.5, gradient=preset,
                          transparency=transmission, strength=amount,
                          clip=(309, 349, 312, 352))[350, 310].astype(int)

        plain = swatch(0, 100)
        for preset in (4, CUSTOM, 18):
            half, full = swatch(preset, 50), swatch(preset, 100)
            assert plain[3] == half[3] == full[3] == 255, f"{label} gradient {preset} lost opacity"
            assert abs(full - plain).max() > 10, f"{label} gradient {preset} was not applied"
            assert np.allclose(half, (plain + full) / 2, atol=2), f"{label} gradient {preset} strength"


def check_painting_field():
    # 泳池 has turquoise at left, coral at right and a paper-to-ink wash.
    # A diagonal four-stop ramp could pass the uniqueness check but lose this layout.
    sheet = np.full((1008, 1272, 4), [224, 225, 230, 255], np.uint8)
    bubble = bubble_fixture(192, [255, 255, 255])
    for daylight in (False, True):
        options = dict(daylight=daylight, gradient=11, strength=100)
        field = render(sheet, True, 0, density=3.5, **options)
        for x in (215, 1055):
            assert field[85, x, :3].mean() > field[885, x, :3].mean() + 35, "painting wash inverted"
        for left, right in (
            (field[450, 215], field[450, 1055]),
            (render_bubble(bubble, at=(115, 420), **options)[100, 60],
             render_bubble(bubble, at=(919, 420), **options)[100, 60]),
        ):
            assert left[1] > int(left[0]) + 12 and right[0] > int(right[1]) + 12, "painting pigments misplaced"
            assert left[3] == right[3] and left[3] > 0, "painting altered opacity"


def check_custom_gradient():
    # Preset 8 is the user's own: two hues, drawn as the pools of presets 6
    # and 7. The first hue fills the left pool and the second the right one.
    # Between them lies a hue from the shorter way round the wheel. Probe the
    # bare plate in the gutter under the second row.
    pixels = portrait_fixture()
    # A selected candidate, for the comparison at strength 0.
    pixels[72:184, 16:124, :3] = 251
    pixels[96:154, 48:56, :3] = [38, 168, 107]

    def pools(daylight, **style):
        return render(pixels, True, 0, density=3.5, daylight=daylight, clip=(0, 558, 1272, 559),
                      **style)[558, [100, 636, 1145]].astype(int)

    def hue(colour):
        return 360 * colorsys.rgb_to_hsv(*colour[:3] / 255)[0]

    def apart(first, second):
        return abs((first - second + 180) % 360 - 180)

    for daylight in (False, True):
        mode = "light" if daylight else "dark"
        plain = pools(daylight)
        plates = []
        for hue1, hue2 in ((0, 120), (120, 240), (240, 0), DEFAULT_HUES):
            label = f"{mode} gradient of hues {hue1} and {hue2}"
            plate = pools(daylight, gradient=CUSTOM, strength=100, hues=(hue1, hue2))
            assert abs(plate - plain)[:, :3].max(axis=1).min() > 10, f"{label} was not applied"
            left, middle, right = map(hue, plate)
            assert apart(left, hue1) < 30, f"{label}: left pool at {left:.0f} degrees"
            assert apart(right, hue2) < 30, f"{label}: right pool at {right:.0f} degrees"
            arc = apart(hue1, hue2)
            assert apart(middle, hue1) < arc and apart(middle, hue2) < arc, \
                f"{label}: middle at {middle:.0f} degrees, the long way round"
            plates.append(tuple(plate[:, :3].ravel()))
        assert len(set(plates)) == len(plates), f"{mode} custom gradients collapsed"

        # Moving either hue alone moves its pool. Strength 0 leaves no trace
        # on the plate, a keycap or the selected candidate.
        base = pools(daylight, gradient=CUSTOM, strength=100, hues=(0, 120))
        first = pools(daylight, gradient=CUSTOM, strength=100, hues=(60, 120))
        second = pools(daylight, gradient=CUSTOM, strength=100, hues=(0, 180))
        assert abs(first - base)[0].max() > 10, f"{mode}: the first hue does not move the gradient"
        assert abs(second - base)[2].max() > 10, f"{mode}: the second hue does not move the gradient"
        idle = render(pixels, True, 0, density=3.5, daylight=daylight, clip=(136, 304))
        unmixed = render(pixels, True, 0, density=3.5, daylight=daylight, clip=(136, 304),
                         gradient=CUSTOM, strength=0, hues=(0, 120))
        assert np.array_equal(unmixed, idle), f"{mode}: zero strength custom gradient changed the default"


def check_light_gradients():
    # A hue offset reads weaker on a bright sheet than on a dark one, so the
    # light keyboard has to carry at least as much of it. Compare the bare
    # plate along the gutters between the key rows, at full strength.
    pixels = portrait_fixture()

    def plate(daylight, preset):
        return np.concatenate([
            render(pixels, True, 0, density=3.5, daylight=daylight, gradient=preset,
                   strength=100, clip=(0, y, 1272, y + 1))[y, 40:1272:64, :3]
            for y in (372, 744)]).astype(int)

    def colour(samples):
        return (samples.max(axis=1) - samples.min(axis=1)).mean()

    kept = []
    for preset in TINT_IDS:
        dark, light = plate(False, preset), plate(True, preset)
        kept.append(colour(light) / colour(dark))
        assert kept[-1] > 0.9, \
            f"gradient {preset} washed out on the light keyboard: {kept[-1]:.2f} of its dark colour"
        # Deeper must still be a light keyboard, for the dark legends on it.
        assert luma(light).min() > 128, f"gradient {preset} too deep for a light keyboard: {luma(light).min():.0f}"
    assert np.mean(kept) > 1.0, f"light gradients carry less colour than dark ones: {np.mean(kept):.2f}"


def check_gravity_tilt():
    # The sensor moves the colour field and projected light. It must leave alpha, host ink and
    # the key deformation paths alone, while clearly moving a live gradient.
    pixels = portrait_fixture()
    line = dict(blur=True, inset=0, density=3.5, clip=(0, 744, 1272, 745), strength=100)
    offsets = ((0.18, 0.13), (-0.18, -0.13))
    xs = np.array([198, 462, 726, 990])
    for daylight in (False, True):
        label = "light" if daylight else "dark"
        for gradient, hues, name in ((7, DEFAULT_HUES, "Wisteria"),
                                     (CUSTOM, (0, 120), "custom"),
                                     (11, DEFAULT_HUES, "painting")):
            still = render(pixels, daylight=daylight, gradient=gradient, hues=hues, **line)[744, xs]
            changed = [render(pixels, daylight=daylight, gradient=gradient, hues=hues,
                              tilt=offset, **line)[744, xs] for offset in offsets]
            for offset, moved in zip(offsets, changed):
                assert np.max(np.abs(moved[:, :3].astype(int) - still[:, :3].astype(int))) > 8, \
                    f"{label} {name}: tilt {offset} did not move the colour"
                assert np.array_equal(moved[:, 3], still[:, 3]), \
                    f"{label} {name}: tilt {offset} changed alpha"
            assert not np.array_equal(changed[0][:, :3], changed[1][:, :3]), \
                f"{label} {name}: opposite tilt directions collapsed"

        original = render(pixels, daylight=daylight, gradient=0, tilt=offsets[0], **line)
        plain = render(pixels, daylight=daylight, gradient=0, **line)
        zero = render(pixels, daylight=daylight, gradient=7, strength=0, tilt=offsets[0],
                      **{key: value for key, value in line.items() if key != "strength"})
        assert np.array_equal(original, plain), f"{label}: original palette moved with tilt"
        assert np.array_equal(zero, plain), f"{label}: zero-strength palette moved with tilt"

        # A press still dents its cap when the field is shifted. Its exterior
        # and alpha are unchanged by the colour-only movement.
        keys = third_row(not daylight, "modifier")
        pressed = dict(blur=True, inset=0, density=3.5, daylight=daylight, gradient=7,
                       strength=100, press=(278., 655., 1.), clip=(190, 560, 320, 740))
        rest = render(keys, tilt=(0., 0.), **pressed)
        moved = render(keys, tilt=offsets[0], **pressed)
        idle = render(keys, tilt=offsets[0], **{**pressed, "press": (0., 0., 0.)})
        assert np.max(np.abs(rest[:, :, :3].astype(int) - moved[:, :, :3].astype(int))) > 5, \
            f"{label}: tilt disappeared while pressing"
        assert np.max(np.abs(idle[:, :, :3].astype(int) - moved[:, :, :3].astype(int))) > 14, \
            f"{label}: press disappeared when tilt was active"
        assert np.array_equal(rest[:, :, 3], moved[:, :, 3]), f"{label}: tilt changed press alpha"




def third_row(night, ends):
    # The third row of the 26-key layout in either host skin: the '词 key, Z
    # and delete, each with one stroke. WeType paints the two end keys in a
    # deeper grey than the letters. ends is "modifier", "letter" for a twin
    # with letter paint in their place, or None for a sheet without this row.
    gap, letter, deep, ink = (32, 95, 65, 236) if night else ([224, 225, 230], 251, [184, 189, 196], 28)
    pixels = np.full((1008, 1272, 4), 255, np.uint8)
    pixels[:, :, :3] = gap
    # The three swatches of portrait_fixture() complete the layout probes.
    pixels[203:354, 15:123, :3] = letter
    pixels[395:427, 95:137, :3] = letter
    pixels[580:617, 620:652, :3] = letter
    if ends:
        for left, right, paint in ((17, 166, deep), (204, 309, letter), (1107, 1256, deep)):
            pixels[577:725, left:right, :3] = paint if ends == "modifier" else letter
            middle = (left + right) // 2
            pixels[620:683, middle - 4:middle + 4, :3] = ink
    return pixels


def check_backspace_icon():
    # Compare the actual shader mask to the approved standalone vector.
    # Cubic SVG arcs and the analytic circle differ slightly at AA edges.
    artwork = skia.SVGDOM.MakeFromStream(skia.FILEStream(str(ROOT / "tests/fixtures/fusion.svg")))
    surface = skia.Surface(88, 68)
    canvas = surface.getCanvas()
    canvas.clear(skia.ColorTRANSPARENT)
    artwork.render(canvas)
    reference = surface.makeImageSnapshot().toarray(**RGBA)[:, :, 3].astype(int)
    start = SOURCE.index("float singleDotInk(")
    mask = SOURCE[start:SOURCE.index("}", start)+1]
    mask += "half4 main(float2 p) { return half4(singleDotInk(p-float2(44,34),1.0,float4(0))); }"
    shader = skia.RuntimeShaderBuilder(skia.RuntimeEffect.MakeForShader(mask)).makeShader()
    canvas.clear(skia.ColorTRANSPARENT)
    canvas.drawPaint(skia.Paint(Shader=shader))
    rendered = surface.makeImageSnapshot().toarray(**RGBA)[:, :, 3].astype(int)
    assert np.abs(reference-rendered).mean() < 3, "static icon differs from fusion.svg"

    # Approximate the stock outline or its inverse pressed face. Ignore all
    # editor state: only the shape painted in the QWERTY row is available.
    def sample(pixels, enabled, day=True):
        return render(pixels, True, 0, density=3.5, daylight=day,
                      gradient=7, clip=(1076, 564, 1272, 740), backspace_icon=enabled)

    for night, pressed in product((False, True), repeat=2):
        board = third_row(night, "letter" if pressed else "modifier")
        cap = board[600, 1181, :3].copy()
        ink = 236 if night else 28
        board[610:698, 1138:1224, :3] = cap
        board[624:674, 1165:1212, :3] = ink
        if not pressed:
            board[629:669, 1165:1207, :3] = cap
        board[644:655, 1180:1190, :3] = cap if pressed else ink
        for day in (True, False):
            stock, icon = sample(board, False, day), sample(board, True, day)
            delta = np.any(stock != icon, axis=2)
            assert delta.any(), (night, pressed, day)
            # A held key must use the ordinary glass surface all the way
            # around the legend, including the bevel and its inner shadow.
            delta[616:686, 1138:1225] = False
            assert not delta.any(), ("backspace changed outside the icon", night, pressed, day)
            for x,y in ((1153,651), (1188,637), (1213,651), (1187,625)):
                assert abs(int(icon[y,x,1])-int(icon[651,1202,1])) > 90, (day,x,y)
            assert abs(int(icon[651,1208,1])-int(icon[651,1202,1])) < 32, "old right edge survived"
        # Changed host glyph, missing gutter, and non-QWERTY layout.
        for y,x in ((626,1180), (651,1098), (600,635)):
            other = board.copy()
            other[y-2:y+3, x-2:x+3] = board[560,635] if x==635 else board[600,1181]
            assert np.array_equal(sample(other, False), sample(other, True)), (y,x)
        # The symbol panel even uses the same stock legend at the same location.
        symbols = board.copy()
        symbols[397:424, 15:123] = board[220,66]
        symbols[397:424, 123:140] = board[560,635]
        assert np.array_equal(sample(symbols, False), sample(symbols, True)), "symbol key changed"


def check_backspace_motion():
    # Each style should replace only the ink on an otherwise normal key.
    for night, pressed, day in product((False, True), repeat=3):
        keys = third_row(night, "letter" if pressed else "modifier")
        paper = keys[600, 1181].copy()
        keys[610:698, 1138:1224] = paper
        keys[624:674, 1165:1212, :3] = 236 if night else 28
        if not pressed:
            keys[629:669, 1165:1207] = paper

        def frame(pose, enabled=True):
            return render(keys, True, 0, density=3.5, daylight=day, gradient=7,
                          tilt=(.10, -.08), press=(1014., 651., .8),
                          clip=(920, 550, 1272, 744), backspace_icon=enabled, backspace_pose=pose)

        def ink(image, x, y):
            return abs(int(image[y, x, 1])-int(image[651, 1229, 1])) > 86

        idle = (0., 0., 0., 0.)
        closed = (1., 0., 19., 1.)
        upright = (0., 1., 0., 0.)
        raised = (1., 1., -2.5, 1.)
        stock = frame(idle, False)
        assert np.array_equal(stock, frame(raised, False)), "disabled icon animated"
        rest, bite, up, eat = (frame(p) for p in (idle, closed, upright, raised))
        # The near side of the pellet shares x=1153 with the closed circle.
        # Its far side remains clear of the circle throughout the bite.
        assert ink(rest, 1149, 651) and not ink(bite, 1149, 651), "pellet left after bite"
        assert not ink(rest, 1165, 651) and ink(bite, 1165, 651), "jaws did not meet"
        assert ink(up, 1181, 623) and ink(up, 1195, 658), "pellet and eye did not turn"
        assert not ink(up, 1181, 635) and ink(eat, 1181, 635), "no upward bite"
        assert not ink(eat, 1181, 619), "second pellet visible while chewing"
        for image in (rest, bite, up, eat, frame((.36, .53, 10., .61))):
            diff = np.any(image != stock, axis=2)
            diff[616:686, 1138:1225] = False
            assert not diff.any(), ("changed keycap during bite", night, pressed, day)
        # A late frame must be invisible if another panel has replaced QWERTY.
        keys[397:424, 15:123] = keys[220, 66]
        keys[397:424, 123:140] = keys[560, 635]
        assert np.array_equal(frame(raised), frame(idle, False)), "bite leaked into symbols"


def over(colour, page):
    # What the screen shows where a straight-alpha pixel lies on a grey page.
    return (colour[:3] * colour[3] + page * (255 - colour[3])) / 255


def contrast(first, second):
    # The WCAG contrast ratio of two sRGB colours.
    def light(colour):
        part = np.asarray(colour, float) / 255
        return np.where(part <= 0.04045, part / 12.92, ((part + 0.055) / 1.055) ** 2.4) @ [0.2126, 0.7152, 0.0722]
    high, low = sorted((light(first), light(second)), reverse=True)
    return (high + 0.05) / (low + 0.05)


def parse_gallery_theme(path):
    raw = path.read_text(encoding="utf-8")
    if raw.startswith("WeTypeGlass/1\n"):
        row = [int(v) for v in raw.splitlines()[2].split(",")]
        result = {}
        for day, key, offset, optics_offset in ((True, "light", 1, 23), (False, "dark", 10, 29)):
            result[key] = dict(
                daylight=day,
                transparency=row[offset],
                roundness=row[offset + 2],
                shine=row[offset + 3],
                accent=row[offset + 4] & 0xFFFFFFFF,
                gradient=row[offset + 5],
                strength=row[offset + 6],
                hues=(row[offset + 7], row[offset + 8]),
                pattern=row[optics_offset + 3],
                finish=row[optics_offset + 4],
            )
        return result
    payload = json.loads(raw)
    theme = payload["theme"]
    result = {}
    for day, key in ((True, "light"), (False, "dark")):
        s = theme[key]
        opt = s["optics"]
        result[key] = dict(
            daylight=day,
            transparency=s["transparency"],
            roundness=s["roundness"],
            shine=s["shine"],
            accent=s["accent"] & 0xFFFFFFFF,
            gradient=s["gradient"],
            strength=s["strength"],
            hues=(s["hue1"], s["hue2"]),
            pattern=opt["shape"],
            finish=opt["finish"],
        )
    return result


def check_curated_contrast():
    # Render the exact v1 and v2 files offered by the gallery. Compare each first
    # suggestion and letter with its face over pure black and pure white.
    v1_themes = sorted((ROOT / "gallery/themes").glob("*.wtg"))
    v2_themes = sorted((ROOT / "gallery/themes/v2").glob("*.wtg"))
    assert len(v1_themes) == 6 and len(v2_themes) == 6
    for v1_path, v2_path in zip(v1_themes, v2_themes):
        assert v1_path.name == v2_path.name
        parsed_v1 = parse_gallery_theme(v1_path)
        parsed_v2 = parse_gallery_theme(v2_path)
        assert parsed_v1 == parsed_v2, f"v1/v2 mismatch for {v1_path.stem}"
        for day, key in ((True, "light"), (False, "dark")):
            opts = parsed_v2[key]
            cap = portrait_fixture()
            cap[71:184, 16:230, :3] = 251
            cap[97:151, 63:71, :3] = [38, 168, 107]
            r = render(cap, True, 0, 3.5, (10, 69, 232, 290), **opts).astype(float)
            ratios = [contrast(over(r[y, x], bg), over(r[y, x - 14], bg))
                      for y, x in ((123, 67), (280, 68)) for bg in (0, 255)]
            assert min(ratios) >= 4.5, (v2_path.stem, day, "curated contrast", ratios)


def check_modifier_tint():
    # On a light keyboard the modifiers are a cool pearl, one step deeper than
    # the plate. Over a gradient they take the colour under them instead and
    # keep that step. At night they stay the same glass as the letter caps.
    # Every probe is on the middle line of the row: a face and a stroke for
    # each end key, and the face of the letter between them.
    ends, cap = ((45, 91), (1135, 1181)), 230
    stock = np.array([0.744, 0.766, 0.786]) * 255

    def strip(pixels, **style):
        return render(pixels, True, 0, density=3.5, clip=(0, 651, 1272, 652), **style)[651].astype(int)

    def steps(out, under, face):
        return [luma(over(out[face], page)) - luma(over(under[face], page)) for page in (245, 128, 30)]

    def hierarchy(out, under, label):
        for face, stroke in ends:
            assert luma(out[face]) < luma(under[face]) - 6, f"{label}: modifier is not deeper than the plate"
            assert luma(out[face]) < luma(out[cap]) - 25, f"{label}: modifier is not deeper than a letter cap"
            assert out[face, 3] >= under[face, 3], f"{label}: modifier clearer than the plate"
            assert out[stroke, :3].max() < 90 and luma(out[face]) - luma(out[stroke]) > 100, \
                f"{label}: modifier legend {out[stroke]} on {out[face]}"

    for night in (False, True):
        skin = "charcoal skin" if night else "light skin"
        keys, twin, bare = (third_row(night, kind) for kind in ("modifier", "letter", None))

        # The default look, and proof that these keys are lenses: the square
        # corner of the host key is cut back to the plate.
        plain, sheet = strip(keys, daylight=True), strip(bare, daylight=True)
        corner, plate = (render(pixels, True, 0, density=3.5, daylight=True,
                                clip=(17, 577, 22, 582))[579, 19].astype(int) for pixels in (keys, bare))
        assert abs(corner - plate).max() <= 2, f"{skin}: modifier is not drawn as a lens"
        hierarchy(plain, sheet, f"{skin}, no gradient")
        for face, _ in ends:
            pearl = plain[face, :3]
            assert pearl[2] > pearl[0] and pearl.max() - pearl.min() < 20, f"{skin}: default modifier {pearl}"
        for label, style in (("original", dict(gradient=0, strength=100)),
                             ("zero strength", dict(gradient=7, strength=0)),
                             ("zero strength custom", dict(gradient=CUSTOM, strength=0))):
            assert np.array_equal(strip(keys, daylight=True, **style), plain), \
                f"{skin}: {label} gradient changed the modifier row"

        for preset in TINT_IDS:
            label = f"{skin}, gradient {preset}"
            out = strip(keys, daylight=True, gradient=preset, strength=100)
            under = strip(bare, daylight=True, gradient=preset, strength=100)
            hierarchy(out, under, label)
            for face, _ in ends:
                # What is left of each colour once its grey is taken out.
                lean, cast = (colour[face, :3] - colour[face, :3].mean() for colour in (under, out))
                share = (cast @ lean) / (lean @ lean)
                assert share > 0.6, f"{label}: modifier {out[face]} carries {share:.2f} of the tint of {under[face]}"

            # A dark keyboard has no deeper modifiers to tint.
            dark = strip(keys, daylight=False, gradient=preset, strength=100)
            letters = strip(twin, daylight=False, gradient=preset, strength=100)
            for face, _ in ends:
                assert np.array_equal(dark[face - 12:face + 13], letters[face - 12:face + 13]), \
                    f"{label}: dark modifier is no longer the letter glass"

        # The sheet is translucent, and so is a tinted key, by the same
        # amount. Its step below the plate is then the same over a white page
        # and over a dark one. An opaque key would be deeper than the plate
        # on white only, and lost in it on grey. On white the key still looks
        # like that opaque one: four parts tinted pearl to one part plate.
        for preset in TINT_IDS:
            for transparency, strength in ((44, 75), (44, 10), (60, 41), (80, 100), (80, 25), (80, 10)):
                label = f"{skin}, gradient {preset} at {strength}% and transparency {transparency}"
                style = dict(daylight=True, gradient=preset, strength=strength, transparency=transparency)
                out, under = strip(keys, **style), strip(bare, **style)
                for face, stroke in ends:
                    assert under[face, 3] < 250, f"{label}: the plate is opaque, nothing to compare"
                    assert abs(out[face, 3] - under[face, 3]) <= 1, \
                        f"{label}: modifier alpha {out[face, 3]} on a plate of {under[face, 3]}"
                    step = steps(out, under, face)
                    assert -42 < min(step) and max(step) < -10, \
                        f"{label}: modifier steps {np.round(step, 1)} from the plate"
                    assert max(step) - min(step) < 1.5, \
                        f"{label}: modifier step depends on the page, {np.round(step, 1)}"
                    # On the clearest sheets the key can be lighter than its
                    # opaque counterpart so black ink still reads over black.
                    tint = 0.756 * under[face, :3] + 25.5
                    opaque = 0.195 * over(under[face], 255) + 0.805 * (stock + (tint - stock) * strength / 100)
                    lighter = over(out[face], 255) - opaque
                    assert abs(lighter).max() < 3 or strength < 41 and transparency == 80 and -3 < lighter.min(), \
                        f"{label}: modifier is {np.round(over(out[face], 255))} on white, not {np.round(opaque)}"
                    legend = [contrast(over(out[stroke], page), over(out[face], page)) for page in (0, 30)]
                    assert min(legend) >= 4.5 and (transparency != 44 or legend[1] > 5), \
                        f"{label}: modifier legend contrast on black and on a dark page is {np.round(legend, 2)}"

        # The key takes the plate's colour in step with the strength. It lets
        # the page through from a tenth of the strength up, and below that it
        # eases back to the pearl without a jump at the first step of the slider.
        first, half, full = (strip(keys, daylight=True, gradient=4, strength=amount) for amount in (1, 50, 100))
        for face, _ in ends:
            step, whole = half[face, :3] - plain[face, :3], full[face, :3] - plain[face, :3]
            part = (step @ whole) / (whole @ whole)
            assert 0.45 < part < 0.75, f"{skin}: modifier tint at half strength is {part:.2f} of the whole"
            assert abs(first[face] - plain[face]).max() <= 3, \
                f"{skin}: modifier jumps from {plain[face]} to {first[face]} at 1% strength"

    # A sheet too tall for the cap layout keeps the host's key outlines. Its
    # modifiers are found by their paint and take the same tint.
    keys, bare, twin = (np.concatenate([third_row(False, kind), np.full((92, 1272, 4), [224, 225, 230, 255], np.uint8)])
                        for kind in ("modifier", None, "letter"))
    plain = strip(keys, daylight=True)
    assert np.array_equal(render(keys, True, 0, density=3.5, daylight=True, clip=(17, 577, 22, 582))[579, 19],
                          plain[45]), "tall sheet: modifier is drawn as a lens"
    for label, style in (("original", dict(gradient=0, strength=100)), ("zero strength", dict(gradient=7, strength=0))):
        assert np.array_equal(strip(keys, daylight=True, **style), plain), \
            f"tall sheet: {label} gradient changed the modifier row"
    for preset in TINT_IDS:
        label = f"tall sheet, gradient {preset}"
        out, under = (strip(pixels, daylight=True, gradient=preset, strength=100) for pixels in (keys, bare))
        for face, stroke in ends:
            lean, cast = (colour[face, :3] - colour[face, :3].mean() for colour in (under, out))
            share = (cast @ lean) / (lean @ lean)
            assert share > 0.6, f"{label}: modifier {out[face]} carries {share:.2f} of the tint of {under[face]}"
            assert out[stroke, :3].max() < 90, f"{label}: modifier legend {out[stroke]}"
        # Only the modifiers: a letter stays a white cap, clearer than nothing
        # and brighter than the plate.
        assert luma(out[cap]) > luma(under[cap]) + 10 and out[cap, 3] > under[cap, 3] + 10, \
            f"{label}: letter cap {out[cap]} on a plate of {under[cap]}"
        for transparency, strength in ((44, 100), (80, 25)):
            style = dict(daylight=True, gradient=preset, strength=strength, transparency=transparency)
            out, under = strip(keys, **style), strip(bare, **style)
            for face, stroke in ends:
                assert abs(out[face, 3] - under[face, 3]) <= 2, \
                    f"{label}: modifier alpha {out[face, 3]} on a plate of {under[face, 3]}"
                ratio = contrast(over(out[stroke], 0), over(out[face], 0))
                assert ratio >= 4.5, f"{label}: fallback contrast on black is {ratio:.2f}"
                step = steps(out, under, face)
                assert -45 < min(step) and max(step) < -12 and max(step) - min(step) < 1.5, \
                    f"{label}: modifier steps {np.round(step, 1)} from the plate at {strength}%"
        # And only by day. On a dark keyboard a modifier is the letter glass.
        dark, letters = (strip(pixels, daylight=False, gradient=preset, strength=100) for pixels in (keys, twin))
        for face, _ in ends:
            assert abs(dark[face] - letters[face]).max() <= 2, \
                f"{label}: dark modifier {dark[face]} is no longer the letter glass {letters[face]}"

    # A green action key is no letter either, but it stays the same blue.
    action = third_row(False, "modifier")
    action[763:911, 1009:1256, :3] = [96, 196, 149]
    blue, tinted = (render(action, True, 0, density=3.5, daylight=True, clip=(1048, 836, 1052, 838),
                           **style)[837, 1050].astype(int) for style in ({}, dict(gradient=4, strength=100)))
    assert blue[2] > blue[0] + 150 and np.array_equal(blue, tinted), f"gradient tinted the action key: {tinted}"

    # Nor is a toolbar button a modifier. Over a gradient it stays a white cap
    # that is brighter and more opaque than the plate next to it.
    bar = render(toolbar_fixture(0), True, 0, density=3.5, daylight=True, gradient=4, strength=100,
                 clip=(170, 101, 260, 102))[101].astype(int)
    button, plate = bar[252], bar[180]
    assert luma(button) > luma(plate) + 10 and button[3] > plate[3] + 10, \
        f"gradient tinted a toolbar button: {button} on a plate of {plate}"


def check_modifier_legends_at_high_transparency():
    # Tokyo Night at 30%, with a grey return key in place of the blue action.
    keys = (("分词", 651, 45, 91), ("删除", 651, 1135, 1181),
            ("123", 837, 45, 100), ("换行", 837, 1050, 1132))

    def row(pixels, y, transparency):
        return render(pixels, True, 0, density=3.5, clip=(0, y, 1272, y + 1), daylight=True,
                      gradient=4, strength=30, transparency=transparency)[y].astype(int)

    for night in (False, True):
        skin = "charcoal skin" if night else "light skin"
        pixels, bare = (third_row(night, kind) for kind in ("modifier", None))
        deep, ink = (65, 236) if night else ([184, 189, 196], 28)
        for left, right in ((17, 184), (1009, 1256)):
            pixels[763:911, left:right, :3] = deep
        for x in (100, 1132):
            pixels[815:863, x - 4:x + 4, :3] = ink

        under = {y: row(bare, y, 80) for y in (651, 837)}
        for transparency in (44, 50, 60, 70, 80):
            rows = {y: row(pixels, y, transparency) for y in (651, 837)}
            for name, y, face, stroke in keys:
                ratio = contrast(over(rows[y][stroke], 0), over(rows[y][face], 0))
                assert ratio >= 4.5, \
                    f"{skin}, transparency {transparency}, {name}: black-page contrast {ratio:.2f}"
                if transparency == 80:
                    # Sample the bare gradient at the same point as the face.
                    face_luma = luma(over(rows[y][face], 128))
                    plate_luma = luma(over(under[y][face], 128))
                    assert plate_luma - face_luma >= 10, \
                        f"{skin}, {name}: high-transparency key merged with the plate"

        # Only neutral modifier ink darkens. Check a letter and coloured Shift.
        clear = row(pixels, 651, 80)
        assert luma(over(clear[230], 0)) > 180, f"{skin}: high-transparency letter cap went dark"
        assert np.allclose(clear[256], row(pixels, 651, 44)[256], atol=1), f"{skin}: letter ink changed"
        pixels[620:683, 87:95, :3] = [230, 80, 70]
        shown = over(row(pixels, 651, 80)[91], 0)
        assert shown[0] > shown[1] + 42 and shown[0] > shown[2] + 42, \
            f"{skin}: highlighted Shift lost its colour {np.round(shown)}"


def check_press():
    # A normal preview sits above its letter. The projected foot can be
    # off-centre near the sides of the display. Neighbours must stay still.
    for night in (True, False):
        pixels = third_row(night, "modifier")
        pixels[577:725, 330:435, :3] = 95 if night else 251
        for daylight in (True, False):
            def sample(x, y, depth):
                return render(pixels, True, 0, density=3.5, daylight=daylight,
                              gradient=4, strength=30, press=(float(x),float(y),float(depth)),
                              clip=(0,560,480,740))[560:740, :480].astype(int)

            idle = sample(0, 0, 0)
            down = sample(278, 655, 1)
            assert np.array_equal(idle[:, :190], down[:, :190]), "press moved a modifier"
            assert np.array_equal(idle[:, 320:], down[:, 320:]), "press moved a neighbouring letter"
            assert abs(down[91, 230] - idle[91, 230]).max() > 14, "missing press shading"
            assert abs(down[20, 250] - idle[20, 250]).max() > 12, "top edge did not sink"
            assert abs(down[62, 256] - idle[62, 256]).max() > 30, "glyph did not follow the cap"
            assert np.array_equal(idle, sample(256,651,0)), "release left a mark"
            assert np.array_equal(idle, sample(91,651,1)), "a wide key cannot be a letter preview"
            assert np.array_equal(idle, sample(320,651,1)), "a gap cannot be a press"


def bubble_effect():
    return skia.RuntimeEffect.MakeForShader(shader_source("key_bubble.agsl"))


def render_bubble(original, *, daylight, transmission=1.0, shine=1.0,
                  accent=0xFF07C160, gradient=0, strength=75, at=(0.0, 0.0),
                  hues=DEFAULT_HUES, push=0., tilt=(0., 0.), pattern=0, finish=0, warmth=0.):
    height, width = original.shape[:2]
    image = skia.Image.fromarray(original, **RGBA)
    builder = skia.RuntimeShaderBuilder(bubble_effect())
    builder.setChild("content", image.makeShader())
    builder.setUniform("size", [float(width), float(height)])
    builder.setUniform("push", float(push))
    builder.setUniform("daylight", float(daylight))
    builder.setUniform("transmission", transmission)
    builder.setUniform("shine", shine)
    builder.setUniform("accentRgb", [((accent >> bit) & 255) / 255
                                      for bit in (16, 8, 0)])
    builder.setUniform("sheet", [float(at[0]), float(at[1]), 1272.0, 1008.0])
    builder.setUniform("gradient", float(gradient))
    builder.setUniform("strength", strength / 100)
    builder.setUniform("pattern", float(pattern))
    builder.setUniform("finish", float(finish))
    builder.setUniform("warmth",float(warmth))
    builder.setUniform("tilt", list(tilt))
    direction = np.array(tilt) / [.22, .18]
    builder.setUniform("incident", list(direction / max(1., np.linalg.norm(direction))))
    for index, colour in enumerate(gradient_stops(gradient, hues)):
        builder.setUniform("tint" + str(index),
                           [((colour >> bit) & 255) / 255 for bit in (16, 8, 0)])
    surface = skia.Surface(width, height)
    surface.getCanvas().clear(skia.ColorTRANSPARENT)
    surface.getCanvas().drawPaint(skia.Paint(Shader=builder.makeShader()))
    return surface.makeImageSnapshot().toarray(**RGBA)


def bubble_fixture(width, background):
    # The popup node contains transparent pixels beyond its rounded outline.
    pixels = np.zeros((344, width, 4), np.uint8)
    pixels[8:336, 8:width - 8] = [*background, 255]
    pixels[4:12, width // 2 - 20:width // 2 + 20] = [*background, 255]
    return pixels


def check_press_lighting():
    # With the field shifted right, Q and its popup lie entirely in the
    # first colour pool. Changing only the second hue isolates the new rim.
    cap = portrait_fixture()
    popup = bubble_fixture(192, (255, 255, 255))
    popup[65:127, 89:101, :3] = 25
    for day in (True, False):
        def scene(hue, push, shine, strength):
            opts = dict(daylight=day, gradient=CUSTOM, hues=(120, hue), strength=strength, tilt=(.22, .13))
            key = render(cap, True, 0, 3.5, (0, 190, 132, 375), **opts, shine=50*shine,
                         press=(69., 280., push))[190:375, :132]
            return key, render_bubble(popup, **opts, shine=shine, push=push)

        for push, shine, strength in [(0., 1., 75), (1., 0., 75), (1., 1., 0), (1., 1., 75)]:
            a, b = [scene(hue, push, shine, strength) for hue in (280, 320)]
            for first, second, centre in [(a[0], b[0], np.s_[60:144, 44:94]),
                                          (a[1], b[1], np.s_[45:160, 40:152])]:
                if not (push and shine and strength):
                    assert np.array_equal(first, second), "inactive rim changed the material"
                    continue
                assert np.array_equal(first[:, :, 3], second[:, :, 3]), "rim changed opacity"
                assert np.array_equal(first[centre], second[centre]), "rim tinted the face or legend"
                delta = abs(first.astype(int)-second).max(axis=2)
                y, x = (n // 2 for n in delta.shape)
                assert delta.max() > 8, "missing theme colour on pressed rim"
                assert delta[y:, x:].sum() > delta.sum() / 2, "reflection spread around the entire rim"

        # Z has been released and X is already down. Only Z's rim may differ.
        row = third_row(not day, "modifier")
        row[577:725, 330:435, :3] = 251 if day else 95

        def stroke(x, power=1., shine=50, depth=1.):
            return render(row, True, 0, 3.5, (0, 560, 480, 740), daylight=day, gradient=4, shine=shine,
                          press=(383., 651., depth), afterglow=(float(x), 651., power))[560:740, :480]

        single, pair = stroke(256, 0.), stroke(256)
        assert not np.array_equal(pair[:, 320:], stroke(256, depth=0.)[:, 320:]), "second cap never sank"
        assert np.array_equal(single, stroke(383)), "repeat tap lit the same key twice"
        assert np.array_equal(single[:, :, 3], pair[:, :, 3]), "afterglow moved the cap"
        assert np.array_equal(single[45:136, 228:284], pair[45:136, 228:284]), "afterglow reached the glyph"
        changed = np.any(single != pair, axis=2)
        assert changed.any() and not changed[:, :200].any() and not changed[:, 313:].any(), "afterglow leaked"
        assert np.array_equal(single, stroke(91)) and np.array_equal(single, stroke(320)), "modifier or gap lit"
        assert np.array_equal(stroke(256, shine=0), stroke(256, 0., shine=0)), "glow with highlights off"


def check_key_bubbles():
    # The popup hides the key. Its foot stays anchored while the upper
    # part moves down, leaving room for the stroke at the very bottom.
    for day in (True, False):
        sample = bubble_fixture(192, [255,255,255])
        sample[79:101, 85:110] = [25,25,25,255]
        rest = render_bubble(sample, daylight=day)
        held = render_bubble(sample, daylight=day, push=1)
        assert rest[15,96,3] > 220 and held[15,96,3] == 0, "bubble top did not sink"
        assert held[250,13,3] == 0 and rest[250,13,3] > 220, "stem did not contract"
        assert np.array_equal(held[331:,:,3], rest[331:,:,3]), "bubble foot clipped"
        assert held[305,96,0] < rest[305,96,0], "missing shading on the pressed stem"
        assert np.allclose(held[99,96], rest[83,96], atol=1), "bubble label lost contrast"

    # Normal press popups are 192 x 344 in the current WeType skin. Their
    # source can be either night charcoal or day white while the app's editor
    # palette asks for the opposite appearance.
    dark = bubble_fixture(192, [95, 95, 95])
    dark[154:194, 89:103] = [255, 255, 255, 255]
    light = bubble_fixture(192, [255, 255, 255])
    light[154:194, 89:103] = [24, 24, 24, 255]
    dark_to_day = render_bubble(dark, daylight=True)
    light_to_night = render_bubble(light, daylight=False)

    for name, out in (("dark to day", dark_to_day),
                      ("light to night", light_to_night)):
        assert out[0, 0, 3] == 0, f"{name}: transparent exterior"
        top, face = out[10, 96], out[170, 70]
        assert top[3] > 220 and face[3] > 220, f"{name}: missing popup body"
        assert np.max(np.abs(top[:3].astype(int) - face[:3].astype(int))) < 65, \
            f"{name}: top centre treated as a glyph"
        ink = out[170, 96]
        contrast = abs(int(ink[:3].mean()) - int(face[:3].mean()))
        assert contrast > 110, f"{name}: popup label contrast"

    # Long-click popups are wider and carry a selected 108 x 123 cell. The
    # selection follows the configured accent, while its white glyph remains
    # legible. Its upper centre is plain popup material as well.
    long_press = bubble_fixture(283, [255, 255, 255])
    long_press[112:235, 87:195] = [35, 200, 145, 255]
    long_press[152:198, 132:150] = [255, 255, 255, 255]
    # Both axes hit white at the intersection. It must not turn into a dark dot.
    long_press[171:180, 120:164] = [255, 255, 255, 255]
    accent = 0xFF6E5AE6
    long_out = render_bubble(long_press, daylight=False, accent=accent)
    selected, glyph, top = long_out[130, 110], long_out[175, 141], long_out[10, 141]
    expected = np.array([(accent >> bit) & 255 for bit in (16, 8, 0)])
    assert long_out[0, 0, 3] == 0, "long press: transparent exterior"
    assert np.allclose(selected[:3], expected, atol=10), f"long press accent: {selected}"
    assert glyph[:3].min() > 225 and glyph[3] > 240, f"long press selected glyph: {glyph}"
    assert long_out[175, 83, :3].max() < 110, "white halo outside selection"
    assert np.max(np.abs(top[:3].astype(int) - long_out[80, 40, :3].astype(int))) < 65, \
        "long press: top centre treated as a glyph"

    # At the tail of a Q, one side can be white on each sampling axis.
    # On the charcoal skin even those pixels must stay white after conversion.
    curved = bubble_fixture(283, [95, 95, 95])
    curved[24:147, 24:132] = [35, 200, 145, 255]
    curved[92:98, 84:102] = [255, 255, 255, 255]
    curved[92:112, 84:90] = [255, 255, 255, 255]
    curved[104:112, 71:105] = [255, 255, 255, 255]
    q = render_bubble(curved, daylight=True)
    assert q[94, 87, :3].min() > 245, "dark speck at a selected stroke junction"
    assert q[100, 170, :3].min() > 225, "long press: body did not follow daylight"

    # A tinted sheet tints the bubble with the colour under it. Original and
    # 0% keep the neutral material, and the label stays readable.
    for daylight in (False, True):
        plain = render_bubble(dark, daylight=daylight)
        assert np.array_equal(plain, render_bubble(dark, daylight=daylight, gradient=3, strength=0)), \
            "zero gradient strength changed the bubble"
        sheet = render(portrait_fixture(), True, 0, density=3.5, daylight=daylight,
                       gradient=3, strength=100, transparency=0)
        for at in ((40, 150), (980, 420)):
            out = render_bubble(dark, daylight=daylight, gradient=3, strength=100, at=at)
            face = out[100, 60, :3].astype(int)
            under = sheet[at[1] + 100, at[0] + 60, :3].astype(int)
            assert out[0, 0, 3] == 0 and out[100, 60, 3] > 240, "tinted bubble outline"
            assert abs(face - plain[100, 60, :3]).max() > 6, "bubble ignored the gradient"
            # Matcha: green leads on the sheet and on the bubble above it.
            assert under[1] > under[2] and face[1] > face[2], f"bubble hue {face} over {under}"
            assert abs(int(out[170, 96, :3].mean()) - int(out[170, 70, :3].mean())) > 110, \
                "tinted bubble label contrast"

        # The user's own gradient reaches the bubble through the same stops.
        # Hues 0 and 120: red leads over the left pool and green over the right.
        own = dict(gradient=CUSTOM, strength=100, hues=(0, 120))
        assert np.array_equal(plain, render_bubble(dark, daylight=daylight, gradient=CUSTOM, strength=0)), \
            "zero strength custom gradient changed the bubble"
        for at, lead in (((160, 400), 0), ((1040, 400), 1)):
            out = render_bubble(dark, daylight=daylight, at=at, **own)
            face = out[100, 60, :3].astype(int)
            x, y = at[0] + 60, at[1] + 100
            under = render(portrait_fixture(), True, 0, density=3.5, daylight=daylight, transparency=0,
                           clip=(x, y, x + 1, y + 1), **own)[y, x, :3].astype(int)
            assert out[0, 0, 3] == 0 and out[100, 60, 3] > 240, "custom bubble outline"
            assert abs(face - plain[100, 60, :3]).max() > 6, "bubble ignored the custom gradient"
            assert under.argmax() == face.argmax() == lead, f"custom bubble hue {face} over {under}"
            assert abs(int(out[170, 96, :3].mean()) - int(out[170, 70, :3].mean())) > 110, \
                "custom bubble label contrast"

    opaque = render_bubble(dark, daylight=True, transmission=0.0)
    assert opaque[170, 70, 3] == 255, "zero transmission should be opaque"
    dim = render_bubble(dark, daylight=True, shine=0.0)
    bright = render_bubble(dark, daylight=True, shine=2.0)
    difference = np.abs(bright[8:58, 35:157, :3].astype(int)
                        - dim[8:58, 35:157, :3].astype(int))
    assert difference.max() > 4, "bubble shine has no visible effect"


def check_finishes():
    cap = portrait_fixture()
    popup = bubble_fixture(210,(251,251,251))
    popup[65:150,100:110,:3] = 25
    for day in (True,False):
        seen = set()
        bubbles = set()
        for finish,trans,shine in [(0,44,50),(1,29,30),(2,59,85),(3,70,63),(4,34,74),(5,24,38)]:
            opts = dict(daylight=day, gradient=7 if day else 4, finish=finish, pattern=2)
            img = render(cap,True,0,3.5,(11,201,126,360),transparency=trans,shine=shine,**opts).astype(float)
            pop = render_bubble(popup,transmission=trans/44,shine=shine/50,**opts).astype(float)
            for rgb in (0,255):
                assert contrast(over(img[280,69],rgb),over(img[280,59],rgb)) > 3.0, (day,finish,rgb)
                assert contrast(over(pop[105,105],rgb),over(pop[105,75],rgb)) > 3.0, (day,finish,rgb)
            seen.add(img[280,18:64].tobytes())
            bubbles.add(pop[105,8:70].tobytes())
        assert len(seen)==6 and len(bubbles)==6


def check_dark_coatings():
    # At maximum transparency a white page must not erase the letters.
    cap = portrait_fixture()
    for finish in range(1, 6):
        for gradient in (0, 4, 7):
            opts = dict(gradient=gradient, daylight=False, finish=finish, strength=100, pattern=5)
            a, b = [render(cap, True, 0, 3.5, (9, 200, 130, 366), transparency=80,
                           tilt=(x, .12), **opts).astype(float) for x in (-.22, .22)]
            assert np.array_equal(a[:, :, 3], b[:, :, 3]), (finish, "moving opacity")
            for img in (a, b):
                for bg in (0, 255):
                    ratio = contrast(over(img[280, 69], bg), over(img[280, 59], bg))
                    assert ratio >= 4.5, (finish, gradient, bg, ratio)


def check_day_phases():
    # The four snapshots use the same resolved values as DayCycle, including
    # on a busy page whose colour changes between the glyph and its surround.
    phases = [(-.055, -.032, .82, .70, .04), (.018, -.018, 1.10, 1.10, 0.),
              (.075, .046, .84, .60, .06), (-.032, .058, .65, .45, -.04)]
    pages = [(0, 0), (255, 255), (np.array([22, 83, 199]), np.array([238, 145, 46])),
             (np.array([238, 145, 46]), np.array([22, 83, 199]))]
    sample = portrait_fixture()
    popup = bubble_fixture(210, (251, 251, 251))
    popup[65:150, 100:110, :3] = 25
    for day in (True, False):
        plates, bubbles = set(), set()
        for x, y, tint, shine, warmth in phases:
            opts = dict(daylight=day, gradient=7 if day else 4, strength=75*tint,
                        tilt=(x, y), warmth=warmth)
            key = render(sample, True, 0, 3.5, (10, 200, 127, 358), shine=50*shine, **opts).astype(float)
            pop = render_bubble(popup, shine=shine, **opts).astype(float)
            plates.add(key[280, 19:60].tobytes())
            bubbles.add(pop[105, 8:72].tobytes())
            for ink, face in ((key[280, 69], key[280, 59]), (pop[105, 105], pop[105, 75])):
                for first, second in pages:
                    ratio = contrast(over(ink, first), over(face, second))
                    assert ratio > 3, (day, x, y, ratio)
        assert len(plates) == len(bubbles) == 4, (day, "collapsed day phase")


def check_field_shapes():
    plate = portrait_fixture()
    bubble = bubble_fixture(210,(251,251,251))
    for day in (True,False):
        for palette in (1,4,7,8):
            seen, popups = set(), set()
            for pattern in range(6):
                opts = dict(daylight=day, gradient=palette, pattern=pattern, strength=75)
                strip = render(plate,True,0,3.5,(30,740,1240,750),**opts)[744,40:1230:31]
                pop = render_bubble(bubble,at=(400.,50.),**opts)
                seen.add(strip[:,:3].tobytes())
                popups.add(pop[30:310:41,110,:3].tobytes())
            assert len(seen)==6 and len(popups)==6, (day,palette,"shape coupling")


def check_glass_depth():
    cap = portrait_fixture()
    popup = bubble_fixture(192, (255, 255, 255))
    for day in (False, True):
        def sample(push):
            return render(cap, True, 0, 3.5, (0, 196, 136, 371), daylight=day,
                          press=(69., 280., push)).astype(int)

        idle, down = sample(0.), sample(1.)
        # The lower edge stays put during the press. Its shadow should get
        # shorter, fade smoothly and end well before the next row.
        for frame in (idle, down):
            values = [luma(over(frame[y, 60], 124)) for y in (355, 357, 359, 362, 365, 370)]
            assert min(np.diff(values)) >= -1, (day, "shadow banding", values)
            assert np.array_equal(frame[367, 60], frame[370, 60]), "shadow crossed gap"
        assert idle[355, 60, 3] > down[355, 60, 3] > idle[370, 60, 3]
        assert np.array_equal(down[360, 60], idle[370, 60]), "shadow did not contract"
        if day:
            assert idle[207, 45, 0] > idle[210, 45, 0] + 6, "washed out bevel"
        else:
            assert idle[207, 45, 0] > idle[207, 89, 0] + 12, "uniform top rim"
            assert idle[352, 89, 0] > idle[352, 45, 0] + 8, "missing lower reflection"
            bubble = render_bubble(popup, daylight=False)
            assert luma(bubble[9, 32]) > luma(bubble[9, 159]) + 20, "uniform popup rim"

    # The right edge of T sits just beyond the warm beam. Inward bending
    # brings that colour back into the shoulder without moving the ink.
    cap[203:354, 521:627, :3] = 251
    cap[248:309, 570:578, :3] = 25
    for day in (False, True):
        def beam(strength):
            return render(cap, True, 0, 3.5, (500, 196, 645, 370), daylight=day,
                          gradient=4, pattern=5, strength=strength).astype(int)

        plain, lit = beam(0), beam(100)
        assert np.array_equal(plain[248:309, 570:578], lit[248:309, 570:578]), "tinted ink"
        red = lit[239, :, 0] - lit[239, :, 2]
        assert red[623] - red[610] >= (14 if day else 8), (day, "missing refraction")


def check_side_light():
    # A moving light must reverse the contrast of the opposing rims on
    # both surfaces, without changing the glyph or the silhouette.
    for day in (True, False):
        cap = portrait_fixture()
        popup = bubble_fixture(210, (251, 251, 251))
        popup[60:150,100:110,:3] = 25
        def exposure(x):
            options = dict(daylight=day, gradient=0, tilt=(x,0.))
            return (render(cap, True, 0, 3.5, (9,200,130,366), **options),
                    render_bubble(popup, **options))
        left, bubble_l = exposure(-.22)
        right, bubble_r = exposure(.22)
        for a,b,y,x1,x2,ink in [(left,right,280,18,119,69),
                                (bubble_l,bubble_r,100,9,200,105)]:
            assert luma(a[y,x1])-luma(b[y,x1]) > 18, (day,"left bevel",a[y,x1],b[y,x1])
            assert luma(b[y,x2])-luma(a[y,x2]) > 18, (day,"right bevel",a[y,x2],b[y,x2])
            assert abs(luma(a[y,ink])-luma(b[y,ink])) <= 1, "moving ink"
            assert np.array_equal(a[:,:,3],b[:,:,3]), "side light changed alpha"


def check_bubble_tilt():
    # A popup samples the same shifted field as the sheet below it. It retains
    # its transparent exterior and its glyph while the colour moves.
    sample = bubble_fixture(192, [255, 255, 255])
    sample[154:194, 89:103] = [24, 24, 24, 255]
    for daylight in (False, True):
        label = "light" if daylight else "dark"
        base = dict(daylight=daylight, gradient=7, strength=100, at=(510, 426))
        still = render_bubble(sample, tilt=(0., 0.), **base)
        moved = render_bubble(sample, tilt=(0.18, -0.13), **base)
        assert moved[0, 0, 3] == still[0, 0, 3] == 0, f"{label}: tilt filled popup exterior"
        assert np.array_equal(moved[:, :, 3], still[:, :, 3]), f"{label}: tilt changed popup alpha"
        assert abs(moved[100, 60, :3].astype(int) - still[100, 60, :3].astype(int)).max() > 3, \
            f"{label}: Wisteria popup did not follow tilt"
        assert abs(int(moved[170, 96, :3].mean()) - int(moved[170, 70, :3].mean())) > 110, \
            f"{label}: tilted popup label contrast"

        own = dict(daylight=daylight, gradient=CUSTOM, strength=100, hues=(0, 120), at=(510, 426))
        first = render_bubble(sample, tilt=(0.18, -0.13), **own)
        second = render_bubble(sample, tilt=(-0.18, 0.13), **own)
        assert abs(first[100, 60, :3].astype(int) - second[100, 60, :3].astype(int)).max() > 6, \
            f"{label}: custom popup tilt directions collapsed"

        # An explicitly placed side light also works on the original palette.
        # Zero-strength palettes share its lighting, without contributing pigment.
        neutral = render_bubble(sample, daylight=daylight, tilt=(0.18, -0.13))
        assert np.array_equal(neutral, render_bubble(sample, daylight=daylight, gradient=7,
                                                      strength=0, tilt=(0.18, -0.13))), \
            f"{label}: zero-strength popup added pigment"


def render_plate(original, blur, inset=0, density=3.5, daylight=False, *,
                 transparency=44, shine=50, gradient=0, strength=75, hues=DEFAULT_HUES,
                 tilt=(0., 0.), pattern=0, finish=0, warmth=0.):
    height, width = original.shape[:2]
    image = skia.Image.fromarray(original, **RGBA)
    builder = skia.RuntimeShaderBuilder(PLATE_EFFECT)
    builder.setChild("content", image.makeShader())
    builder.setUniform("size", [float(width), float(height - inset)])
    builder.setUniform("corner", corner_radius(width, height - inset, density))
    builder.setUniform("origin", float(inset))
    builder.setUniform("frost", float(blur))
    builder.setUniform("daylight", float(daylight))
    builder.setUniform("transmission", transparency / 44)
    builder.setUniform("shine", shine / 50)
    builder.setUniform("gradient", float(gradient))
    builder.setUniform("strength", strength / 100)
    builder.setUniform("pattern", float(pattern))
    builder.setUniform("finish", float(finish))
    builder.setUniform("warmth", float(warmth))
    builder.setUniform("tilt", list(tilt))
    direction = np.array(tilt) / [.22, .18]
    builder.setUniform("incident", list(direction / max(1., np.linalg.norm(direction))))
    for index, colour in enumerate(gradient_stops(gradient, hues)):
        builder.setUniform("tint" + str(index),
                           [((colour >> bit) & 255) / 255 for bit in (16, 8, 0)])
    surface = skia.Surface(width, height)
    canvas = surface.getCanvas()
    canvas.clear(skia.ColorTRANSPARENT)
    canvas.drawPaint(skia.Paint(Shader=builder.makeShader()))
    return surface.makeImageSnapshot().toarray(**RGBA)


def check_plate_backdrop():
    # Verify plate_backdrop.agsl compiles, clips rounded corners, respects blur/solid alpha,
    # and adapts brightness to the host background tone so foreground emoji/text stay readable.
    light_bg = np.full((240, 320, 4), [224, 225, 230, 255], np.uint8)
    dark_bg = np.full((240, 320, 4), [32, 32, 32, 255], np.uint8)
    for host_name, pixels, expect_light in (("light host", light_bg, True), ("dark host", dark_bg, False)):
        solid = render_plate(pixels, blur=False, gradient=0)
        assert solid[0, 0, 3] == 0, f"{host_name}: top corner not rounded"
        assert solid[120, 160, 3] == 255, f"{host_name}: solid fallback not opaque"

        frosted = render_plate(pixels, blur=True, gradient=0)
        assert 120 <= frosted[120, 160, 3] <= 210, f"{host_name}: unexpected frosted alpha {frosted[120, 160, 3]}"

        for gradient in (0, 4, 7):
            tinted = render_plate(pixels, blur=True, gradient=gradient, strength=100)
            centre = tinted[120, 160]
            lum = float(luma(centre))
            if expect_light:
                assert lum > 140, f"{host_name} gradient={gradient} too dark for dark text: {centre}"
            else:
                assert lum < 120, f"{host_name} gradient={gradient} too bright for light text: {centre}"
            if gradient > 0:
                chroma = int(centre[:3].max()) - int(centre[:3].min())
                assert chroma >= 6, f"{host_name} gradient={gradient} lost colour tint: {centre}"


def check_blur_modes():
    for blur in (False, True):
        check_light(blur)
        check_legend_edges(blur)
        check_candidate_colour(blur)
        check_composition(blur, apostrophe=False)
        check_composition(blur, apostrophe=True)


def check_scaled_key_edges():
    # At 1080 px the host can inset the native fill by 2 physical pixels.
    # A shadow there must not be interpreted as the arrow or microphone ink.
    k = 1080 / 1272

    def scaled(base):
        return base[(np.arange(856) / k).astype(int)[:, None], (np.arange(1080) / k).astype(int)]

    keys = portrait_fixture()
    keys[760:912, 455:848, :3] = 251
    keys[812:848, 646:657, :3] = 112
    numeric = np.full_like(keys, [215, 217, 223, 255])
    numeric[202:726, 15:226, :3] = [183, 188, 196]
    for x in (247, 513, 779):
        numeric[380:545, x:x+245, :3] = 255
        numeric[745:908, x:x+245, :3] = 255
    numeric[745:908, 15:226, :3] = [35, 200, 145]
    numeric[823:831, 84:157, :3] = 255
    for source, area, smear, glyph in (
            (scaled(keys), (365, 645, 730, 778), np.s_[670:750, 386:389, :3], (705, 552)),
            (scaled(numeric), (1, 618, 200, 782), np.s_[636:638, 48:149, :3], (702, 97)),
            (scaled(numeric), (1, 618, 900, 782), np.s_[636:638, 270:354, :3], (702, 97))):
        for day in (False, True):
            def paint(board):
                return render(board, True, 0, 3.0, area, day, gradient=7)

            edged = source.copy()
            edged[smear] = [160, 163, 168]
            clean = paint(source)
            assert np.array_equal(paint(edged), clean), ("native seam repainted as ink", area, day)
            y, x = glyph
            assert abs(luma(clean[y, x])-luma(clean[y-23, x])) > 50, ("lost legend", area, day)


def check_adjusted_qwerty():
    # Vary only the four rows below the fixed-height header. The glyph and
    # both source strokes are independent of the extra height of the keycap.
    for step,night in product((28,-16),(False,True)):
        gap,letter,deep,ink = (32,95,65,236) if night else ([224,225,230],251,[184,189,196],28)
        keys = np.full((1008+4*step,1272,4),255,np.uint8)
        keys[:,:,:3] = gap
        keys[203:354+step,15:123,:3] = letter
        keys[395+step:427+step,95:137,:3] = letter
        keys[580+2*step:617+2*step,620:652,:3] = letter
        keys[577+2*step:725+3*step,1107:1256,:3] = deep
        cy = 651+5*step//2
        keys[cy-27:cy+23,1165:1212,:3] = ink
        keys[cy-22:cy+18,1165:1207,:3] = deep
        keys[cy-7:cy+4,1180:1190,:3] = ink
        def picture(board,on,extra=step):
            return render(board,True,0,3.5,(1080,cy-105,1272,cy+105),not night,
                          backspace_icon=on,row_extra=extra)
        stock = picture(keys,False)
        themed = picture(keys,True)
        # A stale symbol hint must still probe the adjusted QWERTY row spacing.
        hinted = render(keys,True,0,3.5,(1080,cy-105,1272,cy+105),not night,
                        backspace_icon=True,row_extra=step,panel_hint=3.)
        assert np.array_equal(themed,hinted), ("adjusted QWERTY changed with hint",step,night)
        changed = np.any(themed!=stock,axis=2)
        ys,xs = np.nonzero(changed)
        assert len(xs)>650 and min(xs)>=1138 and max(xs)<1225, (step,night,len(xs))
        assert min(ys)>=cy-35 and max(ys)<cy+35, 'new border or shifted ink'
        assert abs(int(themed[cy,1153,1])-int(themed[cy,1202,1]))>90
        assert np.array_equal(picture(keys,False,0),picture(keys,True,0)), 'missing geometry'
        for y,x,paint in ((cy-25,1180,deep),(cy,1098,deep),(600+2*step,635,gap)):
            unknown = keys.copy()
            unknown[y-3:y+4,x-3:x+4,:3] = paint
            assert np.array_equal(picture(unknown,False),picture(unknown,True)), (step,night,y,x)


def check_adjusted_five_columns():
    # The bottom-row gaps are the most sensitive to pitch drift. Omit any
    # keyboard text. Keep the wide space key independent of numeric columns.
    for step,night in product((28,-16),(False,True)):
        gap,modifier,letter = ([32]*3,65,95) if night else ([215,217,223],[183,188,196],252)
        board = np.full((1008+4*step,1272,4),gap+[255],np.uint8)
        board[203:725+3*step,15:226,:3] = modifier
        equal = ((247,492),(513,758),(779,1024))
        for i,base in enumerate((203,383,565)):
            y = base+i*step
            for a,b in equal:
                board[y:y+159+step,a:b,:3] = letter
        cy = 827+7*step//2
        for t9 in (False,True):
            board[746+3*step:905+4*step,:,:3] = gap
            slots = ((247,410),(431,841),(862,1024)) if t9 else equal
            for a,b in slots:
                board[746+3*step:905+4*step,a:b,:3] = letter
            out = render(board,True,0,3.5,(400,cy-18,951,cy+18),not night,row_extra=step)
            row = out[cy,:,0].astype(int)
            gutters = row[[420,851]]-row[[502,768]]
            assert np.all((-gutters if t9 else gutters)>12), (step,night,t9,gutters)


def check_t9_held_middle():
    # The middle cap is also a layout probe. Its pressed paint must leave
    # the eight neighbours intact, without accepting a broken column gutter.
    for step,night in product((-16,0,28),(False,True)):
        gap,modifier,paper = ([32]*3,65,95) if night else ([215,217,223],[183,188,196],252)
        board = np.full((1008+4*step,1272,4),gap+[255],np.uint8)
        board[203:725+3*step,15:226,:3] = modifier
        for i,base in enumerate((203,383,565)):
            y = base+i*step
            for a,b in ((247,492),(513,758),(779,1024)):
                board[y:y+159+step,a:b,:3] = paper
        for a,b in ((247,410),(431,841),(862,1024)):
            board[746+3*step:905+4*step,a:b,:3] = paper

        def neighbour():
            return render(board,True,0,3.5,(234,200,401,292),not night,
                          row_extra=step,panel_hint=2.)[200:292,234:401]

        idle = neighbour()
        board[383+step:542+2*step,513:758,:3] = modifier
        assert np.array_equal(idle,neighbour()), (step,night,"JKL flattened its neighbours")
        board[400+step:450+step,761:774,:3] = paper
        assert not np.array_equal(idle,neighbour()), (step,night,"missing column gutter accepted")


def check_adjusted_candidates():
    # Each expanded delete key is the final fifth of the resized page.
    for step,day,pinyin in product((-16,28),(False,True),(False,True)):
        bottom = 928+4*step
        erase = round(780+3.2*step)
        gap,delete = [224,226,231],[183,188,196]
        board = np.full((bottom+80,1272,4),gap+[255],np.uint8)
        if pinyin:
            board[188:bottom,:212,:3] = [198,201,208]
        board[erase:bottom,1060:,:3] = delete
        for x,y,paint in ((268,236,gap),(1146,round((bottom+erase)/2),delete)):
            board[y-6:y+6,x:x+25,:3] = np.rint(np.linspace(paint,np.multiply(paint,.10),25))
            def strip(extra):
                crop = render(board,True,0,3.5,(x-1,y-1,x+26,y+2),day,
                              gradient=7,strength=70,row_extra=extra)
                return luma(crop[y,x:x+25])*(-1 if day else 1)
            row = strip(step)
            assert row[-1]-row[0]>90 and np.diff(row).min()>=-2 and np.diff(row).max()<16
            assert not np.array_equal(row,strip(0)), 'resized list was not identified'


def check_cat_candidate_tile():
    # Use the actual translated header bounds. The top of the chip must not
    # straddle the shader's transition from the sheet to the candidate strip.
    preview = SHADER.with_name("KeyboardPreview.java").read_text(encoding="utf-8")
    shift = re.search(r"if \(cat != null\) c\.translate\(0, (-?\d+)\);", preview)
    tile = re.search(r"c\.drawRoundRect\((\d+), cat == null \? (\d+) : (\d+), "
                     r"(\d+), (\d+), (\d+), (\d+), paint\);", preview)
    assert shift and tile, "update the fixture for the preview header geometry"
    left, normal, lifted, right, bottom, rx, ry = map(int, tile.groups())
    for cat in (False, True):
        dy = int(shift[1]) if cat else 0
        top = (lifted if cat else normal) + dy
        surface = skia.Surface(1272, 1008)
        canvas = surface.getCanvas()
        canvas.clear(0xffe0e1e6)
        canvas.drawRoundRect(skia.Rect.MakeLTRB(left, top, right, bottom + dy), rx, ry,
                             skia.Paint(Color=0xfffcfcfc, AntiAlias=True))
        src = surface.makeImageSnapshot().toarray(**RGBA)
        for hint, day in product((1., 2.), (False, True)):
            out = render(src, True, 0, 3.5, (0, 36, 250, 160), day, panel_hint=hint)
            band = out[top+4:top+21, left+rx+2:right-rx-2].astype(float)
            alpha = band[:, :, 3:4] / 255
            for paper in (0, 255):
                visible = band[:, :, :3] * alpha + paper * (1-alpha)
                jump = abs(np.diff(visible, axis=0)).max()
                assert jump < 5, (cat, hint, day, paper, top, jump)


def check_adjusted_key_centres():
    # Row centres and grey legend heights measured separately from the
    # original 1080-wide T9 and number pages. No screenshots or text needed.
    samples = ((801, (232,372,514,656), 122),
               (909, (247.5,414.5,583.5,752.5), 149),
               (953, (254,431,611,791), 160))
    for height,centres,key_height in samples:
        step = ((height-228)*1272/1080-740)/4
        board = np.full((height,1080,4),[215,217,223,255],np.uint8)
        first = int(centres[0]-key_height/2)
        board[first:int(centres[2]+key_height/2),13:192,:3] = [183,188,196]
        for cy in centres:
            y = int(cy-key_height/2)
            board[y:y+key_height,888:1066,:3] = [183,188,196]
            for a,b in ((210,418),(436,644),(661,869)):
                board[y:y+key_height,a:b,:3] = 252
        for day in (True,False):
            out = render(board,True,0,3.0,(268,160,285,height),day,row_extra=step)
            column = out[160:,277,:3]
            line = np.sum(column*[.25,.65,.10],axis=1)
            edges = np.flatnonzero(np.diff(np.r_[0,line > (225 if day else 55),0]))
            rows = [(a+b)/2+160 for a,b in edges.reshape(-1,2) if b-a>25]
            assert len(rows)==4 and np.max(np.abs(np.subtract(rows,centres)))<=1, (height,day,rows)

if __name__ == "__main__":
    # Schedule the largest matrices early. check_blur_modes drives the four
    # parameterized helpers. Every other check must run as a standalone test.
    first = (check_tool_pages, check_one_handed_keys, check_backspace_motion, check_backspace_icon)
    helpers = (check_light, check_composition, check_legend_edges, check_candidate_colour)
    checks = [*first]
    checks.extend(fn for name, fn in globals().items()
                  if name.startswith("check_") and inspect.isfunction(fn)
                  and fn not in first and fn not in helpers)
    with ProcessPoolExecutor(max_workers=min(4, os.cpu_count() or 1)) as pool:
        pending = {pool.submit(check): check.__name__ for check in checks}
        for future in as_completed(pending):
            future.result()
            print(f"Passed: {pending[future]}", flush=True)
    print(f"Passed: {len(checks)} material checks")
