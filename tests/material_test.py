"""Run with Python 3.10+ and skia-python. Synthetic colour patches, no device data."""
from pathlib import Path
import re

import numpy as np
import skia


ROOT = Path(__file__).resolve().parents[1]
SHADER = ROOT / "app/src/main/java/io/github/wetypeglass/GlassMaterial.java"


def shader_source(path):
    # Both materials splice the shared colour field between two text blocks.
    palette = path.with_name("GradientPalette.java").read_text(encoding="utf-8")
    blocks = path.read_text(encoding="utf-8").split('"""')
    assert len(blocks) == 5 and "GradientPalette.FIELD" in blocks[2], path.name
    return blocks[1] + palette.split('"""')[1] + blocks[3]


SOURCE = shader_source(SHADER)
EFFECT = skia.RuntimeEffect.MakeForShader(SOURCE)
RGBA = dict(
    colorType=skia.ColorType.kRGBA_8888_ColorType,
    alphaType=skia.AlphaType.kUnpremul_AlphaType,
)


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
    rows = re.findall(r"\{\s*(0x[0-9a-fA-F]{8})\s*,\s*(0x[0-9a-fA-F]{8})\s*,\s*"
                     r"(0x[0-9a-fA-F]{8})\s*,\s*(0x[0-9a-fA-F]{8})\s*\}",
                     palette.read_text(encoding="utf-8"))
    assert len(rows) == 8, "gradient palette must contain original plus seven presets"
    return [[int(colour, 16) for colour in row] for row in rows]


GRADIENTS = gradient_colours()


def render(original, blur, inset, density=1.0, clip=None, daylight=False, *,
           transparency=44, roundness=8, shine=50, accent=0xFF07C160,
           gradient=0, strength=75):
    height, width = original.shape[:2]
    image = skia.Image.fromarray(original, **RGBA)
    builder = skia.RuntimeShaderBuilder(EFFECT)
    builder.setChild("content", image.makeShader())
    builder.setUniform("size", [float(width), float(height - inset)])
    builder.setUniform("corner", corner_radius(width, height - inset, density))
    builder.setUniform("origin", float(inset))
    builder.setUniform("frost", float(blur))
    builder.setUniform("daylight", float(daylight))
    builder.setUniform("transmission", transparency / 44)
    builder.setUniform("keyRadius", roundness * 3.5)
    builder.setUniform("shine", shine / 50)
    builder.setUniform("accentRgb", [((accent >> bit) & 255) / 255 for bit in (16, 8, 0)])
    builder.setUniform("gradient", float(gradient))
    builder.setUniform("strength", strength / 100)
    for index, colour in enumerate(GRADIENTS[gradient]):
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
    out = render(pixels, True, 0, density=3.5, clip=(136, 364))
    plate = out[360, 60]
    assert np.allclose(out[355:357, 40:100], plate, atol=2), "host shadow leaked"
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
    # row. The blank area below the paint must remain blank at this size.
    pixels[580:617, 620:652] = gap
    pixels[236:357, 15:123] = gap
    other = render(pixels, True, 0, density=3.5, clip=(136, 304))
    assert np.allclose(other[260:300, 15:123], other[280, 130], atol=2), "phantom cap"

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

    # The seven presets are deliberately distinct on both keyboard palettes.
    # Probe a background point, never a source glyph or keycap.
    for daylight in (False, True):
        samples = []
        for gradient in range(1, 8):
            out = render(pixels, True, 0, density=3.5, daylight=daylight,
                         gradient=gradient, strength=75, clip=(420, 570))
            samples.append(tuple(out[350, 310, :3]))
        assert len(set(samples)) == 7, f"gradient presets collapsed in {'light' if daylight else 'dark'} mode"

    # The added colour field lives below the host art. Text, selected words and
    # the top safety mask remain under their existing tests' rendering paths.
    masked = pixels.copy()
    masked[:20] = [0, 0, 0, 0]
    gradient = render(masked, True, 0, density=3.5, daylight=True,
                      accent=0xFF4589FF, gradient=6, strength=75,
                      clip=(136, 304))
    assert gradient[11, 17, 3] == 0, "gradient filled the protected top mask"
    assert np.allclose(gradient[124, 48:56], [69, 137, 255, 255], atol=7), \
        "gradient recoloured the selected candidate"
    artwork = render(masked, True, 0, density=3.5, daylight=True,
                     gradient=6, strength=75, clip=(136, 304))
    assert np.allclose(artwork[124, 24:44:8, :3], art, atol=4), \
        "gradient recoloured keyboard artwork"
    assert gradient[280, 68, :3].max() < 90, "gradient reduced key legend contrast"

    # Gradients remain visible when compositor blur is unavailable and when
    # transmission is disabled. Both fallback paths must stay opaque.
    for blur, transmission, label in ((False, 44, "no blur"), (True, 0, "opaque")):
        def swatch(preset, amount):
            return render(pixels, blur, 0, density=3.5, gradient=preset,
                          transparency=transmission, strength=amount,
                          clip=(309, 349, 312, 352))[350, 310].astype(int)

        plain, half, full = swatch(0, 100), swatch(4, 50), swatch(4, 100)
        assert plain[3] == half[3] == full[3] == 255, f"{label} gradient lost opacity"
        assert abs(full - plain).max() > 10, f"{label} gradient was not applied"
        assert np.allclose(half, (plain + full) / 2, atol=2), f"{label} gradient strength"


def bubble_effect():
    return skia.RuntimeEffect.MakeForShader(shader_source(SHADER.with_name("KeyBubbleMaterial.java")))


def render_bubble(original, *, daylight, transmission=1.0, shine=1.0,
                  accent=0xFF07C160, gradient=0, strength=75, at=(0.0, 0.0)):
    height, width = original.shape[:2]
    image = skia.Image.fromarray(original, **RGBA)
    builder = skia.RuntimeShaderBuilder(bubble_effect())
    builder.setChild("content", image.makeShader())
    builder.setUniform("size", [float(width), float(height)])
    builder.setUniform("daylight", float(daylight))
    builder.setUniform("transmission", transmission)
    builder.setUniform("shine", shine)
    builder.setUniform("accentRgb", [((accent >> bit) & 255) / 255
                                      for bit in (16, 8, 0)])
    builder.setUniform("sheet", [float(at[0]), float(at[1]), 1272.0, 1008.0])
    builder.setUniform("gradient", float(gradient))
    builder.setUniform("strength", strength / 100)
    for index, colour in enumerate(GRADIENTS[gradient]):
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


def check_key_bubbles():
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

    opaque = render_bubble(dark, daylight=True, transmission=0.0)
    assert opaque[170, 70, 3] == 255, "zero transmission should be opaque"
    dim = render_bubble(dark, daylight=True, shine=0.0)
    bright = render_bubble(dark, daylight=True, shine=2.0)
    difference = np.abs(bright[8:58, 35:157, :3].astype(int)
                        - dim[8:58, 35:157, :3].astype(int))
    assert difference.max() > 4, "bubble shine has no visible effect"


if __name__ == "__main__":
    for blur in (False, True):
        check_light(blur)
        check_legend_edges(blur)
        check_candidate_colour(blur)
        check_composition(blur, apostrophe=False)
        check_composition(blur, apostrophe=True)
    check_dark()
    check_dark_portrait()
    check_portrait_cap()
    check_daylight()
    check_style_controls()
    check_toolbar_scroll()
    check_sheet_range()
    check_gradients()
    check_key_bubbles()
    print("Passed: glass, fallback, w/apostrophe, bounds, portrait cap, daylight, style controls, toolbar scrolling, gradients, highlights, legend edges, green candidates, artwork, action colour and key bubbles")
