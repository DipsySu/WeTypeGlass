"""Run with Python 3.10+ and skia-python. Synthetic colour patches, no device data."""
from pathlib import Path
import re

import numpy as np
import skia


ROOT = Path(__file__).resolve().parents[1]
SHADER_DIR = ROOT / "app/src/main/assets/shaders"
JAVA_DIR = ROOT / "app/src/main/java/io/github/wetypeglass"

GRID_W = 320
GRID_H = 160
CELL_PX = 10
TABLE_W = 256
TABLE_H = 2

KIND_LETTER = 1
KIND_MODIFIER = 2
KIND_ACTION = 3
KIND_TOOL = 4
KIND_DELETE = 5
KIND_SPACE = 6
KIND_PASSTHROUGH = 7

FLAG_PRESSABLE = 1 << 0
FLAG_SCROLLED_TOOL = 1 << 1


def shader_source(name):
    field = (SHADER_DIR / "palette_field.agsl").read_text(encoding="utf-8")
    source = (SHADER_DIR / name).read_text(encoding="utf-8")
    marker = "// @include palette_field.agsl"
    assert marker in source, name
    return source.replace(marker, field)


SOURCE = shader_source("glass_sheet.agsl")
BUBBLE_SOURCE = shader_source("key_bubble.agsl")
PLATE_SOURCE = shader_source("plate_backdrop.agsl")

EFFECT = skia.RuntimeEffect.MakeForShader(SOURCE)
BUBBLE_EFFECT = skia.RuntimeEffect.MakeForShader(BUBBLE_SOURCE)
PLATE_EFFECT = skia.RuntimeEffect.MakeForShader(PLATE_SOURCE)
assert EFFECT is not None, "glass_sheet.agsl failed to compile"
assert BUBBLE_EFFECT is not None, "key_bubble.agsl failed to compile"
assert PLATE_EFFECT is not None, "plate_backdrop.agsl failed to compile"

RGBA = dict(
    colorType=skia.ColorType.kRGBA_8888_ColorType,
    alphaType=skia.AlphaType.kUnpremul_AlphaType,
)
NEAREST = skia.SamplingOptions(skia.FilterMode.kNearest)


def luma(colour):
    return np.asarray(colour)[..., :3] @ np.array([0.25, 0.65, 0.10])


def corner_radius(width, sheet, density, floating=False):
    source = (JAVA_DIR / "GlassSession.java").read_text(encoding="utf-8")
    if floating:
        pattern = (
            r"floating\s*\?\s*Math\.min\(\s*([\d.]+)f\s*\*\s*density\s*,\s*"
            r"Math\.min\(\s*w\s*\*\s*([\d.]+)f\s*,\s*sheet\s*\*\s*([\d.]+)f\s*\)\s*\)"
        )
    else:
        pattern = (
            r":\s*Math\.min\(\s*([\d.]+)f\s*\*\s*density\s*,\s*"
            r"Math\.min\(\s*w\s*\*\s*([\d.]+)f\s*,\s*sheet\s*\*\s*([\d.]+)f\s*\)\s*\)"
        )
    limits = re.search(pattern, source)
    assert limits, "Update the fixture for the GlassSession corner calculation"
    dp, width_fraction, height_fraction = map(float, limits.groups())
    return min(dp * density, width * width_fraction, sheet * height_fraction)


def check_layout_constants_sync():
    java = (JAVA_DIR / "KeyLayoutMap.java").read_text(encoding="utf-8")
    for name, expected in (("CELL_PX", CELL_PX), ("GRID_W", GRID_W), ("GRID_H", GRID_H)):
        j = re.search(rf"{name}\s*=\s*(\d+)", java)
        a = re.search(rf"const\s+float\s+{name}\s*=\s*([\d.]+)", SOURCE)
        assert j and a, f"Missing {name} constant"
        assert int(j.group(1)) == int(float(a.group(1))) == expected, f"{name} drifted"


def gradient_colours():
    source = (JAVA_DIR / "GradientPalette.java").read_text(encoding="utf-8")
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
    style = (JAVA_DIR / "GlassStyle.java").read_text(encoding="utf-8")
    top, custom = map(int, re.search(r"MAX_GRADIENT\s*=\s*(\d+)\s*,\s*CUSTOM\s*=\s*(\d+)", style).groups())
    assert len(set(names)) == len(names) == len(rows) == top + 1
    assert custom == 8 and rows[custom] is None and rows.count(None) == 1
    return rows


GRADIENTS = gradient_colours()


def custom_recipe():
    style = (JAVA_DIR / "GlassStyle.java").read_text(encoding="utf-8")
    number = re.search(r"MAX_GRADIENT\s*=\s*(\d+)\s*,\s*CUSTOM\s*=\s*(\d+)", style)
    hues = re.search(r"DEFAULT_HUE1\s*=\s*(\d+)\s*,\s*DEFAULT_HUE2\s*=\s*(\d+)", style)
    tones = re.search(
        r"\{\s*0xffffffff\s*,\s*hsv\(hue1,\s*([\d.]+)f,\s*([\d.]+)f\)\s*,\s*"
        r"hsv\(middle,\s*([\d.]+)f,\s*([\d.]+)f\)\s*,\s*"
        r"hsv\(hue2,\s*([\d.]+)f,\s*([\d.]+)f\)\s*\}",
        style,
    )
    assert number and hues and tones, "Update custom_recipe for GlassStyle.customStops()"
    pairs = list(map(float, tones.groups()))
    return int(number[2]), tuple(map(int, hues.groups())), list(zip(pairs[::2], pairs[1::2]))


CUSTOM, DEFAULT_HUES, CUSTOM_TONES = custom_recipe()


def hsv(hue, saturation, value):
    f = np.float32
    h, c = f(hue) / f(60), f(value) * f(saturation)
    x, m = c * (f(1) - abs(h % f(2) - f(1))), f(value) - c
    rgb = [(c, x, 0), (x, c, 0), (0, c, x), (0, x, c), (x, 0, c), (c, 0, x)][int(h)]
    r, g, b = (int(np.floor((f(ch) + m) * f(255) + f(0.5))) for ch in rgb)
    return 0xFF000000 | r << 16 | g << 8 | b


def custom_stops(hue1, hue2):
    hue1, hue2 = (min(359, max(0, hue)) for hue in (hue1, hue2))
    arc = (hue2 - hue1 + 540) % 360 - 180
    middle = (hue1 + int(arc / 2) + 360) % 360
    return [0xFFFFFFFF] + [hsv(hue, *tone) for hue, tone in zip((hue1, middle, hue2), CUSTOM_TONES)]


def gradient_stops(gradient, hues):
    return custom_stops(*hues) if gradient == CUSTOM else GRADIENTS[gradient]


def check_custom_stops():
    table = (ROOT / "tests/GlassStyleTest.java").read_text(encoding="utf-8")
    rows = re.findall(
        r"\{\s*(\d+)\s*,\s*(\d+)\s*,\s*" + r"\s*,\s*".join([r"(0x[0-9a-fA-F]{8})"] * 4) + r"\s*\}",
        table,
    )
    assert len(rows) >= 4
    for hue1, hue2, *stops in rows:
        assert custom_stops(int(hue1), int(hue2)) == [int(s, 16) for s in stops]


def pack_pair12(a, b):
    ca = max(0, min(4095, int(a)))
    cb = max(0, min(4095, int(b)))
    return ((ca >> 4) & 0xFF, ((ca & 0xF) << 4) | ((cb >> 8) & 0xF), cb & 0xFF, 255)


def build_key_maps(keys, tool_clip=(0, 4096)):
    """Mirror KeyLayoutMap.java: 10px/cell grid + 12-bit exact pixel table + toolbar viewport clip."""
    if not keys:
        empty = np.zeros((1, 1, 4), np.uint8)
        empty[0, 0, 3] = 255
        img = skia.Image.fromarray(empty, **RGBA)
        sh = img.makeShader(skia.TileMode.kClamp, skia.TileMode.kClamp, NEAREST)
        return sh, sh, 0.0

    grid = np.zeros((GRID_H, GRID_W, 4), np.uint8)
    grid[:, :, 3] = 255
    table = np.zeros((TABLE_H, TABLE_W, 4), np.uint8)
    table[:, :, 3] = 255

    clip_l, clip_r = int(tool_clip[0]), int(tool_clip[1])
    # Pass 1: padded shadow halo + exact pixel coordinates
    for i, k in enumerate(keys):
        l, t, r, b, kind, pressable = k[:6]
        scrolled = bool(k[6]) if len(k) > 6 else False
        idx = i + 1
        flags = (FLAG_PRESSABLE if pressable else 0) | (FLAG_SCROLLED_TOOL if scrolled else 0)
        draw_l = max(clip_l, l) if scrolled else l
        draw_r = min(clip_r, r) if scrolled else r
        pad = 2 if scrolled else 8
        gl, gt = max(0, (draw_l - pad) // CELL_PX), max(0, (t - 8) // CELL_PX)
        gr, gb = min(GRID_W - 1, (draw_r + pad) // CELL_PX), min(GRID_H - 1, (b + 8) // CELL_PX)
        grid[gt : gb + 1, gl : gr + 1] = [idx, kind, flags, 255]
        table[0, idx] = pack_pair12(max(0, l), max(0, t))
        table[1, idx] = pack_pair12(max(0, r), max(0, b))

    # Pass 2: exact key interiors overwrite adjacent shadow halos
    for i, k in enumerate(keys):
        l, t, r, b, kind, pressable = k[:6]
        scrolled = bool(k[6]) if len(k) > 6 else False
        idx = i + 1
        flags = (FLAG_PRESSABLE if pressable else 0) | (FLAG_SCROLLED_TOOL if scrolled else 0)
        draw_l = max(clip_l, l) if scrolled else l
        draw_r = min(clip_r, r) if scrolled else r
        if draw_r <= draw_l:
            continue
        gl, gt = max(0, draw_l // CELL_PX), max(0, t // CELL_PX)
        gr, gb = min(GRID_W - 1, max(gl, (draw_r - 1) // CELL_PX)), min(GRID_H - 1, max(gt, (b - 1) // CELL_PX))
        grid[gt : gb + 1, gl : gr + 1] = [idx, kind, flags, 255]

    grid_img = skia.Image.fromarray(grid, **RGBA)
    table_img = skia.Image.fromarray(table, **RGBA)
    return (
        grid_img.makeShader(skia.TileMode.kClamp, skia.TileMode.kClamp, NEAREST),
        table_img.makeShader(skia.TileMode.kClamp, skia.TileMode.kClamp, NEAREST),
        1.0,
    )


def render(
    original,
    blur,
    inset,
    *,
    keys=None,
    clip=None,
    density=2.75,
    daylight=True,
    transparency=44,
    roundness=8,
    shine=50,
    accent=0xFF07C160,
    gradient=0,
    strength=75,
    hues=DEFAULT_HUES,
    press=(0.0, 0.0, 0.0),
    afterglow=(0.0, 0.0, 0.0),
    tilt=(0.0, 0.0),
    pattern=0,
    finish=0,
    warmth=0.0,
    backspace_icon=0.0,
    backspace_pose=(0.0, 0.0, 0.0, 0.0),
    tool_transition=0.0,
    round_bottom=0.0,
    tool_clip=None,
):
    height, width = original.shape[:2]
    image = skia.Image.fromarray(original, **RGBA)
    clip_bounds = tool_clip if tool_clip is not None else (0.0, float(width))
    grid_shader, table_shader, has_map = build_key_maps(keys, clip_bounds)

    builder = skia.RuntimeShaderBuilder(EFFECT)
    builder.setChild("content", image.makeShader())
    builder.setChild("keyGrid", grid_shader)
    builder.setChild("keyTable", table_shader)
    builder.setUniform("size", [float(width), float(height - inset)])
    builder.setUniform("origin", float(inset))
    builder.setUniform("corner", corner_radius(width, height - inset, density, floating=round_bottom > 0.5))
    builder.setUniform("frost", float(blur))
    builder.setUniform("daylight", float(daylight))
    builder.setUniform("backspaceIcon", float(backspace_icon))
    builder.setUniform("backspacePose", list(backspace_pose))
    builder.setUniform("transmission", transparency / 44.0)
    builder.setUniform("shine", shine / 50.0)
    builder.setUniform("keyRadius", roundness * 3.5)
    builder.setUniform("accentRgb", [((accent >> bit) & 255) / 255.0 for bit in (16, 8, 0)])
    builder.setUniform("press", list(press))
    builder.setUniform("afterglow", list(afterglow))
    builder.setUniform("hasKeyMap", float(has_map))
    builder.setUniform("toolTransition", float(tool_transition))
    builder.setUniform("roundBottom", float(round_bottom))
    builder.setUniform("toolClip", [float(clip_bounds[0]), float(clip_bounds[1])])
    builder.setUniform("gradient", float(gradient))
    builder.setUniform("strength", strength / 100.0)
    builder.setUniform("pattern", float(pattern))
    builder.setUniform("finish", float(finish))
    builder.setUniform("warmth", float(warmth))
    builder.setUniform("tilt", list(tilt))
    direction = np.array(tilt) / np.array([0.22, 0.18])
    norm = float(np.linalg.norm(direction))
    builder.setUniform("incident", list(direction / max(1.0, norm)))
    for index, colour in enumerate(gradient_stops(gradient, hues)):
        builder.setUniform("tint" + str(index), [((colour >> bit) & 255) / 255.0 for bit in (16, 8, 0)])

    surface = skia.Surface(width, height)
    canvas = surface.getCanvas()
    canvas.clear(skia.ColorTRANSPARENT)
    if clip is not None:
        if isinstance(clip[0], (tuple, list)):
            path = skia.Path()
            for r in clip:
                path.addRect(skia.Rect.MakeLTRB(*r))
            canvas.clipPath(path)
        else:
            canvas.clipRect(skia.Rect.MakeLTRB(*clip))
    canvas.drawPaint(skia.Paint(Shader=builder.makeShader()))
    return surface.makeImageSnapshot().toarray(**RGBA)


def render_plate(width, height, *, blur=True, daylight=True, gradient=4, strength=75, round_bottom=0.0, clip=None):
    pixels = np.full((height, width, 4), [220, 224, 232, 255], np.uint8)
    image = skia.Image.fromarray(pixels, **RGBA)
    builder = skia.RuntimeShaderBuilder(PLATE_EFFECT)
    builder.setChild("content", image.makeShader())
    builder.setUniform("size", [float(width), float(height)])
    builder.setUniform("origin", 0.0)
    builder.setUniform("corner", corner_radius(width, height, 2.75, floating=round_bottom > 0.5))
    builder.setUniform("frost", float(blur))
    builder.setUniform("daylight", float(daylight))
    builder.setUniform("transmission", 1.0)
    builder.setUniform("shine", 1.0)
    builder.setUniform("roundBottom", float(round_bottom))
    builder.setUniform("gradient", float(gradient))
    builder.setUniform("strength", strength / 100.0)
    builder.setUniform("pattern", 0.0)
    builder.setUniform("finish", 0.0)
    builder.setUniform("warmth", 0.0)
    builder.setUniform("tilt", [0.0, 0.0])
    builder.setUniform("incident", [0.0, 0.0])
    for index, colour in enumerate(gradient_stops(gradient, DEFAULT_HUES)):
        builder.setUniform("tint" + str(index), [((colour >> bit) & 255) / 255.0 for bit in (16, 8, 0)])
    surface = skia.Surface(width, height)
    canvas = surface.getCanvas()
    canvas.clear(skia.ColorTRANSPARENT)
    if clip is not None:
        if isinstance(clip[0], (tuple, list)):
            path = skia.Path()
            for r in clip:
                path.addRect(skia.Rect.MakeLTRB(*r))
            canvas.clipPath(path)
        else:
            canvas.clipRect(skia.Rect.MakeLTRB(*clip))
    canvas.drawPaint(skia.Paint(Shader=builder.makeShader()))
    return surface.makeImageSnapshot().toarray(**RGBA)


def draw_rect(img, l, t, r, b, rgba):
    img[t:b, l:r] = rgba


def check_generic_fallback():
    # No keyMap: top outside-origin pixels preserved, top corners rounded, fallback tiles & toolTransition work.
    img = np.full((360, 480, 4), [224, 226, 232, 255], np.uint8)
    img[:16] = [0, 0, 0, 0]
    img[:16, 20:80] = [60, 90, 180, 255]
    draw_rect(img, 30, 120, 140, 210, [252, 252, 252, 255])
    draw_rect(img, 75, 150, 95, 180, [25, 25, 25, 255])

    out = render(img, True, 16, daylight=True, gradient=4,
                 clip=[(0, 0, 100, 32), (30, 85, 140, 210)])
    assert np.array_equal(out[:16, :100], img[:16, :100]), "pixels above origin must stay untouched"
    assert out[16, 0, 3] == 0, "top-left corner must be transparent"
    assert luma(out[165, 85]) < 95, "dark glyph inside fallback tile must stay crisp"
    assert luma(out[135, 50]) > luma(out[95, 50]) + 10, "fallback cap must stand out from plate"

    tool_out = render(img, True, 16, daylight=False, gradient=4, tool_transition=1.0,
                      clip=(70, 150, 100, 180))
    assert tool_out[165, 85, 3] > 230, "toolTransition dark mode glyph must stay legible"


def check_dynamic_keymap_arbitrary_sizes():
    # Short portrait 1080x788, wide landscape 1600x560, and 4-corner rounded floating 720x560.
    for w, h, rb in ((1080, 788, 0.0), (1600, 560, 0.0), (720, 560, 1.0)):
        img = np.full((h, w, 4), [222, 225, 231, 255], np.uint8)
        letter = (40, 180, 220, 320, KIND_LETTER, True)
        mod = (250, 180, 430, 320, KIND_MODIFIER, True)
        action = (w - 220, h - 260, w - 20, h - 20, KIND_ACTION, True)
        keys = [letter, mod, action]

        draw_rect(img, 40, 180, 220, 320, [254, 254, 254, 255])
        draw_rect(img, 120, 230, 140, 270, [24, 24, 24, 255])  # letter glyph
        draw_rect(img, 250, 180, 430, 320, [185, 190, 198, 255])
        draw_rect(img, w - 220, h - 260, w - 20, h - 20, [7, 193, 96, 255])  # WeType green action key
        draw_rect(img, w - 130, h - 150, w - 110, h - 130, [255, 255, 255, 255])  # white action glyph

        clips = [
            (60, 195, 150, 265),
            (270, 195, 300, 220),
            (w - 190, h - 225, w - 105, h - 125),
            (0, h - 8, 8, h),
            (w - 8, h - 8, w, h),
        ]
        out = render(img, True, 0, keys=keys, daylight=True, gradient=4, round_bottom=rb, clip=clips)
        # Letter cap brighter than modifier cap on daylight glass
        assert luma(out[205, 70]) > luma(out[205, 280]) + 15, f"letter vs modifier contrast failed on {w}x{h}"
        # Letter glyph stays crisp dark ink
        assert luma(out[250, 130]) < 85, f"letter ink faded on {w}x{h}"
        # Green action key recoloured cleanly to blue glass with bright white label
        act_px = out[h - 210, w - 170]
        assert int(act_px[2]) > int(act_px[1]) + 40 and int(act_px[2]) > 200, f"action key not blue on {w}x{h}"
        assert luma(out[h - 140, w - 120]) > 220, f"action white label lost on {w}x{h}"
        # Floating 4-corner rounding cuts bottom corners; docked keeps bottom corners opaque
        if rb > 0.5:
            assert out[h - 1, 0, 3] == 0 and out[h - 1, w - 1, 3] == 0, "floating bottom corners must round"
        else:
            assert out[h - 1, 0, 3] > 100, "docked bottom corners must stay square"


def check_press_afterglow_and_backspace():
    w, h = 1080, 788
    img = np.full((h, w, 4), [32, 32, 34, 255], np.uint8)
    letter = (100, 200, 240, 340, KIND_LETTER, True)
    delete = (880, 200, 1060, 340, KIND_DELETE, True)
    draw_rect(img, 100, 200, 240, 340, [95, 95, 98, 255])
    draw_rect(img, 880, 200, 1060, 340, [65, 65, 68, 255])

    idle = render(img, True, 0, keys=[letter, delete], daylight=False, gradient=4,
                  clip=(155, 255, 185, 285))
    pressed = render(
        img, True, 0, keys=[letter, delete], daylight=False, gradient=4,
        press=(170.0, 270.0, 0.9), clip=(155, 255, 185, 285),
    )
    assert luma(pressed[270, 170]) < luma(idle[270, 170]) - 8, "pressed key should darken/sink"

    pac = render(
        img, True, 0, keys=[letter, delete], daylight=False, gradient=4,
        backspace_icon=1.0, backspace_pose=(0.0, 0.0, 0.0, 0.0), clip=(920, 240, 1020, 300),
    )
    # Pacman dot sits to the left of delete center: verify bright icon pixels rendered on delete key
    patch = pac[240:300, 920:1020]
    assert np.max(luma(patch)) > 190, "dynamic delete pacman icon not rendered"


def check_adaptive_skins_and_photo_guard():
    w, h = 800, 500
    keys = [
        (40, 120, 240, 280, KIND_LETTER, True),
        (280, 120, 480, 280, KIND_LETTER, True),
    ]
    key_clip = (55, 135, 165, 225)
    # 1. Custom pastel pink skin (non-default RGB, far from 0.96/0.373 grey!)
    pink = np.full((h, w, 4), [235, 196, 208, 255], np.uint8)
    draw_rect(pink, 40, 120, 240, 280, [252, 224, 232, 255])
    draw_rect(pink, 130, 185, 150, 215, [68, 24, 42, 255])  # plum glyph on pink cap
    out_pink = render(pink, True, 0, keys=keys, daylight=True, gradient=0, clip=key_clip)
    assert luma(out_pink[145, 70]) > 205, "custom pink skin cap should become clean glass"
    assert luma(out_pink[200, 140]) < 95, "custom pink skin glyph must remain crisp"

    # 2. Custom deep navy skin (non-default dark RGB)
    navy = np.full((h, w, 4), [18, 28, 52, 255], np.uint8)
    draw_rect(navy, 40, 120, 240, 280, [36, 54, 92, 255])
    draw_rect(navy, 130, 185, 150, 215, [235, 242, 255, 255])
    out_navy = render(navy, True, 0, keys=keys, daylight=False, gradient=0, clip=(125, 185, 155, 215))
    assert luma(out_navy[200, 140]) > 185, "custom navy skin white glyph must remain crisp"

    # 3. High-contrast photo wallpaper inside keycap -> photoBlend protects background & prevents false black ink
    photo = np.full((h, w, 4), [120, 130, 140, 255], np.uint8)
    draw_rect(photo, 40, 120, 140, 200, [230, 70, 50, 255])   # top-left bright red
    draw_rect(photo, 140, 120, 240, 200, [40, 170, 220, 255]) # top-right cyan
    draw_rect(photo, 40, 200, 140, 280, [240, 210, 60, 255])  # bottom-left yellow
    draw_rect(photo, 140, 200, 240, 280, [45, 65, 150, 255])  # bottom-right blue
    out_photo = render(photo, True, 0, keys=keys, daylight=True, gradient=0, clip=(70, 140, 100, 170))
    # Preserved quadrant should retain red dominance rather than turning into false black ink
    px_red = out_photo[155, 85]
    assert int(px_red[0]) > int(px_red[2]) + 40, "photo wallpaper guard must preserve high-variance key texture"


def check_candidate_no_ghost_and_tool_anti_black():
    # Regression for live device candidate bar & toolbar corner-hit bug.
    w, h = 1080, 788
    # 1. Candidate mode: NO KIND_TOOL in keys! Primary suggestion has white tile + green text;
    #    other candidates have bare dark text over light header background.
    cand = np.full((h, w, 4), [232, 235, 240, 255], np.uint8)
    draw_rect(cand, 20, 62, 220, 142, [252, 252, 252, 255])   # primary suggestion tile
    draw_rect(cand, 70, 86, 170, 118, [7, 193, 96, 255])      # green primary word
    draw_rect(cand, 320, 80, 460, 122, [24, 24, 24, 255])     # 2nd candidate dark strokes
    draw_rect(cand, 540, 80, 700, 122, [24, 24, 24, 255])     # 3rd candidate dark strokes
    kb_key = (40, 180, 220, 320, KIND_LETTER, True)
    draw_rect(cand, 40, 180, 220, 320, [254, 254, 254, 255])

    out_cand = render(
        cand, True, 0, keys=[kb_key], daylight=True, gradient=4, accent=0xFF07C160,
        clip=[(105, 85, 135, 115), (375, 62, 405, 78), (605, 62, 635, 78)],
    )
    # Surrounding area of 2nd/3rd candidate must stay bright frosted plate (NO black pill!)
    assert luma(out_cand[70, 390]) > 175, "candidate header must never turn into a black pill"
    assert luma(out_cand[70, 620]) > 175, "candidate header must never turn into a black pill"
    # Primary suggestion green accent preserved
    prim = out_cand[100, 120]
    assert int(prim[1]) > int(prim[0]) + 80, "primary suggestion accent must stay vivid"

    # 2. Toolbar button where bold dark icon strokes hit 3 of 4 interior corners on light background:
    #    anti-black guard must keep the button bright glass, NEVER inverted black pill!
    tool_img = np.full((h, w, 4), [228, 232, 238, 255], np.uint8)
    tool_key = (450, 40, 540, 130, KIND_TOOL, False)
    draw_rect(tool_img, 450, 40, 540, 130, [254, 254, 254, 255])
    # Deliberately paint heavy dark icon covering 3 corners while leaving 1 corner bright white
    draw_rect(tool_img, 460, 50, 530, 95, [22, 22, 22, 255])
    draw_rect(tool_img, 460, 95, 495, 122, [22, 22, 22, 255])
    out_tool = render(tool_img, True, 0, keys=[tool_key, kb_key], daylight=True, gradient=4,
                      clip=(505, 100, 535, 125))
    # Clean corner of tool button must remain bright white glass, never black!
    assert luma(out_tool[112, 520]) > 195, "toolbar button with corner-hitting dark icon must not invert to black"

    # 3. Candidate horizontal scroll anti-white-flash regression:
    #    When scrolling candidate strokes cross x=3px (0.003*w) and x=25px (0.023*w),
    #    neither suggestion() nor the header strip fallback may flash bright white across the bar!
    scroll_cand = np.full((h, w, 4), [232, 235, 240, 255], np.uint8)
    draw_rect(scroll_cand, 40, 180, 220, 320, [254, 254, 254, 255])
    # Dark scrolling character crossing the very left edge (x=0..40, y=68..126)
    draw_rect(scroll_cand, 0, 68, 40, 126, [22, 22, 22, 255])
    # Baseline without left-edge dark stroke vs with dark stroke at (500, 96)
    clean_cand = np.full((h, w, 4), [232, 235, 240, 255], np.uint8)
    draw_rect(clean_cand, 40, 180, 220, 320, [254, 254, 254, 255])
    ref_px = render(clean_cand, True, 0, keys=[kb_key], daylight=True, gradient=4,
                    clip=(485, 80, 515, 112))[96, 500]
    scr_px = render(scroll_cand, True, 0, keys=[kb_key], daylight=True, gradient=4,
                    clip=(485, 80, 515, 112))[96, 500]
    assert abs(luma(scr_px) - luma(ref_px)) < 3.0, (
        f"candidate scroll flashed white when glyph crossed left edge: ref={ref_px}, scr={scr_px}"
    )

    # 3b. Candidate horizontal scroll anti-dark-flash regression:
    #     When the white primary suggestion pill crosses x=3px (0.003*w), the rest of the strip must NOT darken!
    pill_edge = clean_cand.copy()
    draw_rect(pill_edge, 0, 62, 160, 142, [254, 254, 254, 255])
    edge_px = render(pill_edge, True, 0, keys=[kb_key], daylight=True, gradient=4,
                     clip=(485, 80, 515, 112))[96, 500]
    assert abs(luma(edge_px) - luma(ref_px)) < 3.0, (
        f"candidate strip flashed dark when white pill crossed x=3px: ref={ref_px}, edge={edge_px}"
    )

    # 3c. Candidate touch-down press-highlight isolation regression:
    #     Pressing a non-primary candidate on the right (x=840..940) while primary pill is on the left
    #     must NOT trigger suggestion() white glass brick on the pressed word.
    pressed_cand = cand.copy()
    draw_rect(pressed_cand, 840, 62, 940, 142, [254, 254, 254, 255])
    pressed_px = render(pressed_cand, True, 0, keys=[kb_key], daylight=True, gradient=4,
                        clip=(870, 80, 910, 112))[96, 890]
    assert luma(pressed_px) < luma(ref_px) + 18.0, (
        f"pressed right-side candidate flashed harsh white brick: ref={ref_px}, pressed={pressed_px}"
    )

    # 3d. Expanded candidate panel vertical-scroll anti-full-screen-white-flash regression:
    #     Both dark glyphs crossing center (0.50, 0.215) AND 1px horizontal divider lines simultaneously
    #     crossing right-margin sample rows (0.30 & 0.66) must NOT destabilize hostBase()!
    exp_clean = np.full((h, w, 4), [244, 246, 250, 255], np.uint8)
    draw_rect(exp_clean, 0, 140, 180, h, [230, 234, 240, 255])  # left pinyin sidebar
    exp_glyph = exp_clean.copy()
    draw_rect(exp_glyph, 500, 150, 580, 200, [20, 20, 20, 255])  # dark kanji crossing (0.50, 0.215)
    y_div1 = int(round(h * 0.233))
    y_div2 = int(round(h * 0.548))
    draw_rect(exp_glyph, 180, y_div1, w, y_div1 + 2, [214, 218, 224, 255])  # 2px row divider at 0.233
    draw_rect(exp_glyph, 180, y_div2, w, y_div2 + 2, [214, 218, 224, 255])  # 2px row divider at 0.548
    exp_ref = render(exp_clean, False, 0, keys=None, daylight=True, gradient=4,
                     clip=(640, 420, 680, 460))[440, 660]
    exp_scr = render(exp_glyph, False, 0, keys=None, daylight=True, gradient=4,
                     clip=(640, 420, 680, 460))[440, 660]
    assert abs(luma(exp_scr) - luma(exp_ref)) < 3.0, (
        f"expanded candidate panel flashed white on glyph/divider crossing: ref={exp_ref}, scr={exp_scr}"
    )

    # 3f. Settings menu (S10SettingsKeyboard) horizontal-swipe anti-flash regression:
    #     When two rows of white rounded menu cards (y=208..408 & y=456..656) sweep across x=1076 (0.996*w)
    #     and x=4 (0.004*w) during horizontal paging, hostBase() must remain stable so cards never flash!
    menu_rest = np.full((h, w, 4), [232, 235, 240, 255], np.uint8)
    for cx in (68, 316, 564, 812):
        draw_rect(menu_rest, cx, 208, cx + 200, 408, [254, 254, 254, 255])
        draw_rect(menu_rest, cx, 456, cx + 200, 656, [254, 254, 254, 255])
    menu_swipe = np.full((h, w, 4), [232, 235, 240, 255], np.uint8)
    for cx in (-40, 208, 456, 704, 952):
        draw_rect(menu_swipe, max(0, cx), 208, min(w, cx + 200), 408, [254, 254, 254, 255])
        draw_rect(menu_swipe, max(0, cx), 456, min(w, cx + 200), 656, [254, 254, 254, 255])
    m_rest_px = render(menu_rest, False, 0, keys=None, daylight=True, gradient=4,
                       clip=(360, 260, 400, 300))[280, 380]
    m_swipe_px = render(menu_swipe, False, 0, keys=None, daylight=True, gradient=4,
                        clip=(260, 260, 300, 300))[280, 280]
    assert luma(m_rest_px) > 220 and luma(m_swipe_px) > 220 and abs(luma(m_swipe_px) - luma(m_rest_px)) < 5.0, (
        f"settings menu cards flashed during horizontal swipe: rest={m_rest_px}, swipe={m_swipe_px}"
    )

    # 3e. Primary suggestion halo/white-bar bleed regression:
    #     A slightly brighter composing-bar background strip (+8 luma above base) extending across y=50..76
    #     must NEVER leave a faint rectangular white bar to the left/top/right of the primary suggestion pill.
    halo_cand = cand.copy()
    draw_rect(halo_cand, 0, 50, w, 76, [240, 243, 247, 255])  # slightly brighter upper strip
    draw_rect(halo_cand, 20, 62, 220, 142, [252, 252, 252, 255])  # primary suggestion pill on top
    draw_rect(halo_cand, 70, 86, 170, 118, [7, 193, 96, 255])
    halo_out = render(
        halo_cand, True, 0, keys=[kb_key], daylight=True, gradient=4, accent=0xFF07C160,
        clip=[(240, 52, 290, 74), (420, 52, 470, 74), (105, 85, 135, 115)],
    )
    # Right beside the pill (x=265, y=64) must match far-right clean background (x=445, y=64)
    assert abs(luma(halo_out[64, 265]) - luma(halo_out[64, 445])) < 3.0, (
        f"white bar bled right of primary suggestion pill: near={halo_out[64, 265]}, far={halo_out[64, 445]}"
    )
    assert int(halo_out[100, 120][1]) > int(halo_out[100, 120][0]) + 80, (
        "primary suggestion accent must remain intact after halo suppression"
    )

    # 4. Toolbar seamless viewport clip regression:
    #    A scrolled capsule [80..336] clipped to toolClip=(154, 1080) must render frosted glass at x=240
    #    while leaving the margin outside toolClip (x=135, next to left logo) completely untouched!
    clip_img = np.full((h, w, 4), [228, 232, 238, 255], np.uint8)
    draw_rect(clip_img, 154, 40, 336, 130, [254, 254, 254, 255])
    draw_rect(clip_img, 40, 180, 220, 320, [254, 254, 254, 255])
    scrolled_capsule = (80, 40, 336, 130, KIND_TOOL, False, True)
    out_clip = render(
        clip_img, True, 0, keys=[scrolled_capsule, kb_key], tool_clip=(154, 1080),
        daylight=True, gradient=4, clip=[(125, 75, 150, 95), (225, 75, 255, 95)],
    )
    out_plain = render(
        clip_img, True, 0, keys=[kb_key], tool_clip=(154, 1080),
        daylight=True, gradient=4, clip=(125, 75, 150, 95),
    )
    assert luma(out_clip[85, 240]) > 205, "visible half of scrolled toolbar capsule must stay frosted glass"
    assert abs(luma(out_clip[85, 135]) - luma(out_plain[85, 135])) < 2.0, (
        "scrolled toolbar capsule must never bleed outside toolClip onto logo margin"
    )


    # 5. Header photo thumbnail passthrough (KIND_PASSTHROUGH = 7):
    #    A synced screenshot thumbnail in the header bar (neutral light grey + dark text + blue accent)
    #    must pass through with exact original RGB colors even under strong gradient tint!
    thumb_img = np.full((h, w, 4), [232, 235, 240, 255], np.uint8)
    draw_rect(thumb_img, 40, 180, 220, 320, [254, 254, 254, 255])
    # Neutral light grey UI screenshot patch (210, 210, 210) that would otherwise get tinted by gradient=4!
    draw_rect(thumb_img, 30, 66, 104, 140, [210, 210, 210, 255])
    thumb_key = (30, 66, 104, 140, KIND_PASSTHROUGH, False)
    out_thumb = render(
        thumb_img, True, 0, keys=[thumb_key, kb_key], daylight=True, gradient=4, strength=90,
        clip=[(45, 80, 90, 125), (200, 80, 240, 125)],
    )
    px_thumb = out_thumb[100, 65]
    assert max(abs(int(px_thumb[0]) - 210), abs(int(px_thumb[1]) - 210), abs(int(px_thumb[2]) - 210)) <= 1, (
        f"header photo thumbnail must pass through un-tinted: got {px_thumb}"
    )
    # Adjacent non-thumbnail area still receives gradient tint (not grey 210)
    px_adj = out_thumb[100, 220]
    assert abs(int(px_adj[2]) - int(px_adj[0])) > 12, (
        f"non-thumbnail header area should still show glass gradient: got {px_adj}"
    )


def check_gradients_finishes_and_plate():
    w, h = 420, 320
    img = np.full((h, w, 4), [224, 226, 232, 255], np.uint8)
    key = (40, 80, 180, 200, KIND_LETTER, True)
    draw_rect(img, 40, 80, 180, 200, [252, 252, 252, 255])

    patch_clip = (50, 90, 170, 190)
    base = render(img, True, 0, keys=[key], daylight=True, gradient=0, clip=patch_clip)[90:190, 50:170]
    tinted = render(img, True, 0, keys=[key], daylight=True, gradient=4, strength=85, finish=2,
                    tilt=(0.15, -0.10), clip=patch_clip)[90:190, 50:170]
    assert np.mean(np.abs(base.astype(float) - tinted.astype(float))) > 8.0, "gradient + finish must visibly style glass"

    # Wallpaper dynamic Monet preset (gradient=19) renders cleanly in both light & dark modes
    wall_light = render(img, True, 0, keys=[key], daylight=True, gradient=19, strength=80, clip=patch_clip)[90:190, 50:170]
    wall_dark = render(img, True, 0, keys=[key], daylight=False, gradient=19, strength=80, clip=patch_clip)[90:190, 50:170]
    assert np.mean(np.abs(base.astype(float) - wall_light.astype(float))) > 5.0, "wallpaper preset must tint light glass"
    assert luma(wall_dark[40, 40]) < 150, "wallpaper preset dark mode must keep dark frosted glass"

    plate_dock = render_plate(420, 300, round_bottom=0.0)
    plate_float = render_plate(420, 300, round_bottom=1.0)
    assert plate_dock[0, 0, 3] == 0 and plate_dock[299, 0, 3] > 100
    assert plate_float[0, 0, 3] == 0 and plate_float[299, 0, 3] == 0 and plate_float[299, 419, 3] == 0


def main():
    check_layout_constants_sync()
    check_custom_stops()
    check_generic_fallback()
    check_dynamic_keymap_arbitrary_sizes()
    check_press_afterglow_and_backspace()
    check_adaptive_skins_and_photo_guard()
    check_candidate_no_ghost_and_tool_anti_black()
    check_gradients_finishes_and_plate()
    print(
        "Passed: shader compilation, layout constant sync, gradients, dynamic keymaps (portrait/landscape/floating), "
        "press/backspace, custom/photo skin guard, candidate anti-black regression, and plate backdrop"
    )


if __name__ == "__main__":
    main()
