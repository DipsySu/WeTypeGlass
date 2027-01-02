"""Generate the same shader inputs as build.ps1 for offline and device tests."""
import json
from pathlib import Path
import sys

SHADERS = Path(__file__).resolve().parents[1] / "app/src/main/assets/shaders"
INCLUDE = "// @include palette_field.agsl"


def shader_source(name: str) -> str:
    text = (SHADERS / name).read_text(encoding="utf-8")
    if name == "palette_field.agsl":
        return text
    if text.count(INCLUDE) != 1:
        raise ValueError(f"{name} must include the palette field exactly once")
    return text.replace(INCLUDE, shader_source("palette_field.agsl"))


def generate_shader_sources(work: Path) -> Path:
    # Avoid javac folding a large AGSL program into a single 64 KiB constant.
    lines = ["package io.github.wetypeglass;", "final class ShaderSources {",
             "    private ShaderSources() {}"]
    for name in ("palette_field", "glass_sheet", "key_bubble", "plate_backdrop"):
        source = shader_source(name + ".agsl")
        parts = [json.dumps(source[i:i+12000], ensure_ascii=False)
                 for i in range(0, len(source), 12000)]
        lines.append(f'    static final String {name.upper()} = String.join("", ' +
                     ",\n            ".join(parts) + ");")
    work.mkdir(parents=True, exist_ok=True)
    out = work / "ShaderSources.java"
    out.write_text("\n".join(lines) + "\n}\n", encoding="utf-8")
    return out


if __name__ == "__main__":
    generate_shader_sources(Path(sys.argv[1]))
