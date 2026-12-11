#!/usr/bin/env python3
"""
Fondos de la pantalla de inicio de Reina.

Convierte diseños (PNG, JPG, WebP) a WebP vertical listos para la app:
    python3 tools/home_backgrounds.py <carpeta_de_diseños> [carpeta_destino]

Destino por defecto: app/src/personal/assets/home_backgrounds (fuera de git). La app usa esa
carpeta si existe; si no, los fondos genéricos de app/src/generic/assets/home_backgrounds.

- Ancho máximo 1080 px (no se amplía); alto máximo 2400 px, recortando por el centro.
- Sin transparencia (se aplana sobre blanco).
- El orden de rotación no depende del nombre del archivo, pero el nombre sí identifica al fondo.

Fondos genéricos de ejemplo (degradados pastel, para el repositorio público):
    python3 tools/home_backgrounds.py --samples app/src/generic/assets/home_backgrounds

Requiere Pillow.
"""
import random
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

MAX_W, MAX_H = 1080, 2400
QUALITY = 85
INPUT_EXT = {".png", ".jpg", ".jpeg", ".webp"}
DEFAULT_OUT = Path(__file__).resolve().parent.parent / "app/src/personal/assets/home_backgrounds"


def safe_name(stem: str) -> str:
    name = re.sub(r"[^a-z0-9_]+", "_", stem.lower()).strip("_")
    return name or "fondo"


def convert(src: Path, out_dir: Path) -> Path:
    img = Image.open(src)
    if img.mode in ("RGBA", "LA", "P"):
        img = img.convert("RGBA")
        flat = Image.new("RGB", img.size, "white")
        flat.paste(img, mask=img.split()[-1])
        img = flat
    else:
        img = img.convert("RGB")
    if img.width > MAX_W:
        img = img.resize((MAX_W, round(img.height * MAX_W / img.width)), Image.LANCZOS)
    if img.height > MAX_H:
        top = (img.height - MAX_H) // 2
        img = img.crop((0, top, img.width, top + MAX_H))
    dest = out_dir / f"{safe_name(src.stem)}.webp"
    img.save(dest, "WEBP", quality=QUALITY, method=6)
    return dest


def sample(colors, seed: int, dest: Path) -> None:
    """Degradado vertical pastel con burbujas difuminadas."""
    w, h = MAX_W, MAX_H
    top, bottom, bubble = colors
    img = Image.new("RGB", (w, h))
    px = ImageDraw.Draw(img)
    for y in range(h):
        t = y / (h - 1)
        px.line([(0, y), (w, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip(top, bottom)))
    # Capa del color de las burbujas (transparente): el difuminado no mezcla negro en los bordes.
    layer = Image.new("RGBA", (w, h), bubble + (0,))
    draw = ImageDraw.Draw(layer)
    rnd = random.Random(seed)
    for _ in range(9):
        r = rnd.randint(90, 260)
        x, y = rnd.randint(0, w), rnd.randint(0, h)
        draw.ellipse((x - r, y - r, x + r, y + r), fill=bubble + (rnd.randint(50, 110),))
    layer = layer.filter(ImageFilter.GaussianBlur(40))
    img = Image.alpha_composite(img.convert("RGBA"), layer).convert("RGB")
    img.save(dest, "WEBP", quality=QUALITY, method=6)


SAMPLES = {
    "cielo": ((214, 233, 251), (246, 247, 250), (255, 255, 255)),
    "menta": ((213, 240, 227), (245, 248, 246), (255, 250, 214)),
    "durazno": ((249, 220, 208), (250, 247, 245), (230, 224, 247)),
}


def main(argv) -> int:
    if len(argv) >= 2 and argv[0] == "--samples":
        out = Path(argv[1])
        out.mkdir(parents=True, exist_ok=True)
        for i, (name, colors) in enumerate(SAMPLES.items()):
            sample(colors, i, out / f"ejemplo_{name}.webp")
            print(f"ejemplo_{name}.webp")
        return 0
    if not argv:
        print(__doc__)
        return 1
    src_dir = Path(argv[0])
    out = Path(argv[1]) if len(argv) > 1 else DEFAULT_OUT
    out.mkdir(parents=True, exist_ok=True)
    files = sorted(p for p in src_dir.iterdir() if p.suffix.lower() in INPUT_EXT)
    if not files:
        print(f"No hay imágenes en {src_dir}")
        return 1
    for f in files:
        dest = convert(f, out)
        print(f"{f.name} → {dest.name} ({dest.stat().st_size // 1024} KB)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
