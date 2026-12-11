#!/usr/bin/env python3
"""
Genera los recursos de la mascota (app/src/main/res/drawable-nodpi/mascot_*.webp) a partir de
los dibujos originales y del video de la caminata.

    python3 tools/mascot_assets.py <carpeta_origen> [--out <carpeta_destino>]

La carpeta de origen debe contener los estados (PNG 1024×1024 con fondo blanco, aunque la
extensión sea .jpeg) con los nombres de STATES, y el video `animation.mp4` (osita caminando de
perfil sobre fondo blanco). Requiere Python 3 con Pillow (con soporte WebP) y numpy, y `ffmpeg`
en el PATH.

Qué hace:
1. Quita el fondo blanco de cada estado: inunda desde los bordes y elimina también los huecos
   cerrados entre brazo y cuerpo (fondo rodeado sobre todo por el contorno oscuro). El cuerpo es
   blanco azulado, así que no se confunde con el fondo.
2. Recorta al contenido y escala para que la osita de pie mida STAND_PX de alto (la app la dibuja
   a 96 dp; si cambias STAND_PX, cambia STATE_PX_PER_DP en MascotOverlay).
3. Del video extrae un ciclo de caminar de WALK_FRAMES fotogramas, con una ventana que avanza a la
   velocidad media de la osita para que quede quieta en el fotograma, y lo guarda como una tira
   horizontal a resolución nativa. La velocidad medida se imprime: la app la usa (convertida a dp)
   en MascotSprites.WALK_DP_PER_FRAME para que los pies no patinen.
"""
import argparse
import os
import subprocess
import sys
import tempfile
from collections import deque

import numpy as np
from PIL import Image, ImageFilter

# Archivo de origen → nombre del recurso (mascot_<clave>.webp).
STATES = {
    'reina_mascota_2d.jpeg': 'idle',
    'reina_2d_saludando.jpeg': 'wave',
    'reina_2d_usando_lupa.jpeg': 'search',
    'reina_2d_asom_ndose.jpeg': 'peek',
    'reina_2d_durmiendo.jpeg': 'sleep',
    'reina_2d_despertando.jpeg': 'wake',
    'reina_2d_sorpresa.jpeg': 'surprise',
    'reina_2d_enojado.jpeg': 'angry',
    'reina_2d_carcajadas.jpeg': 'laugh',
    'reina_2d_c_mara.jpeg': 'camera',
    'reina_2d_cobija_corregido.jpeg': 'blanket',
    'reina_2d_comiendo_helado.jpeg': 'icecream',
    'reina_2d_helado_ca_do.jpeg': 'icecream_drop',
    'reina_2d_espaldas_mirando_arriba.jpeg': 'back_up',
    'reina_2d_espaldas_mirando_abajo.jpeg': 'back_down',
    'reina_2d_espiando_paso_2_40.jpeg': 'edge_1',
    'reina_2d_espiando_paso_3_70.jpeg': 'edge_2',
    'reina_2d_espiando_borde.jpeg': 'edge_3',
}
# Estados cortados abajo (plano de medio cuerpo) cuya base se funde en blanco: se recorta recta,
# porque en la app ese borde queda tras la barra.
FLAT_BASE = {'surprise'}
# Estados asimétricos (cobija, cono en el suelo): se centran en la cabeza para que la osita no
# salte de lado al cambiar de dibujo (la app dibuja cada estado centrado en su posición).
CENTER_ON_HEAD = {'blanket', 'icecream_drop'}
# Estados con algo por debajo de los pies (el cono): la base se corta a la altura de los pies,
# y lo que sobra queda tras la barra igual que en la app.
FEET_BASE = {'icecream_drop'}
# Asomándose por el borde: el dibujo trae una línea vertical (el borde) y la mano por delante.
# Se recorta en la línea (o antes, si la mano tapa el cuerpo) y se quita todo lo de su derecha:
# en la app ese corte coincide con el borde derecho de la pantalla (y se voltea para el izquierdo).
EDGE_CUT = {'edge_1', 'edge_2', 'edge_3'}
# Distancia máxima (px del original) a la izquierda de la línea en la que se busca el contorno
# de una mano suelta.
PAW_SCAN = 60
# Columnas que se quitan antes del corte: el antialias de la línea o del contorno de la mano.
LINE_MARGIN = 6
# Estado de referencia: osita de pie, de la corona a los pies.
STANDING = 'idle'
STAND_PX = 384
STATE_QUALITY = 88

VIDEO = 'animation.mp4'
WALK_FRAMES = 18          # un ciclo completo de pasos (1 s a 18 fps en el video original)
WALK_START = 100          # primer fotograma del ciclo, en plena caminata hacia la derecha
WALK_RANGE = (73, 241)    # tramo de caminata continua para medir la velocidad
WALK_CROP = (175, 455)    # franja vertical (y) donde camina la osita en el video
WALK_WINDOW = 210         # ancho de la ventana que la sigue
WALK_QUALITY = 85


def label(mask):
    """Componentes conexas (4-vecindad) de una máscara booleana."""
    h, w = mask.shape
    lab = np.zeros((h, w), np.int32)
    n = 0
    for y0, x0 in zip(*np.nonzero(mask)):
        if lab[y0, x0]:
            continue
        n += 1
        lab[y0, x0] = n
        q = deque([(y0, x0)])
        while q:
            y, x = q.popleft()
            for yy, xx in ((y - 1, x), (y + 1, x), (y, x - 1), (y, x + 1)):
                if 0 <= yy < h and 0 <= xx < w and mask[yy, xx] and not lab[yy, xx]:
                    lab[yy, xx] = n
                    q.append((yy, xx))
    return lab, n


def grow(mask):
    out = mask.copy()
    out[1:] |= mask[:-1]
    out[:-1] |= mask[1:]
    out[:, 1:] |= mask[:, :-1]
    out[:, :-1] |= mask[:, 1:]
    return out


def remove_background(image, tolerance=6, min_level=246):
    """RGBA con el fondo blanco transparente (mismo tamaño que [image])."""
    rgb = np.asarray(image.convert('RGB')).astype(np.int16)
    lo = rgb.min(axis=2)
    hi = rgb.max(axis=2)
    # Fondo: casi blanco y neutro. El cuerpo es blanco azulado (R≈235-241), así que no entra.
    bg = (lo >= min_level) & (hi - lo <= tolerance)
    lab, n = label(bg)
    border = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))) - {0}
    dark = rgb.sum(axis=2) < 300  # contorno
    remove = np.isin(lab, list(border))
    # Huecos cerrados (entre brazo y cuerpo): fondo grande rodeado sobre todo por contorno oscuro.
    # Los brillos del cuerpo también son blancos, pero los rodea cuerpo, no contorno.
    for k in range(1, n + 1):
        if k in border:
            continue
        comp = lab == k
        if comp.sum() < 400:
            continue
        ring = grow(comp) & ~comp
        for _ in range(2):  # 3 px más allá, para saltar el antialias
            ring = grow(ring) & ~comp
        if dark[ring].mean() > 0.35:
            remove |= comp
    alpha = Image.fromarray(np.where(remove, 0, 255).astype(np.uint8))
    alpha = alpha.filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(0.8))
    out = Image.fromarray(rgb.astype(np.uint8)).convert('RGBA')
    out.putalpha(alpha)
    return out


def flatten_base(image, look=80, keep=0.97):
    """Corta las filas de abajo donde la silueta se estrecha al fundirse con el blanco."""
    a = np.asarray(image)[..., 3] > 200
    widths = a.sum(axis=1)
    h = len(widths)
    target = widths[h - look:].max() * keep
    last = max(i for i in range(h - look, h) if widths[i] >= target)
    return image.crop((0, 0, image.width, last + 1))


def head_columns(image, top=0.3):
    """Columnas de la corona: marca el centro de la cabeza aunque la cobija o un brazo tapen los
    lados. Es la mayor mancha azul oscura del [top] superior (los contornos, del mismo color,
    son líneas finas y quedan en manchas pequeñas una vez separadas del relleno)."""
    rgba = np.asarray(image).astype(np.int16)[: int(image.height * top)]
    r, g, b, a = rgba[..., 0], rgba[..., 1], rgba[..., 2], rgba[..., 3]
    crown = (a > 200) & (b - r > 50) & (r + g + b < 450)
    # Se erosiona para separar el relleno de los contornos que lo tocan.
    core = crown.copy()
    for _ in range(3):
        core = core & ~grow(~core)
    lab, n = label(core)
    sizes = np.bincount(lab.ravel())[1:]
    cols = np.nonzero((lab == int(np.argmax(sizes)) + 1).any(axis=0))[0]
    return int(cols.min()), int(cols.max())


def center_on_head(image):
    """Rellena con transparente a un lado para que la cabeza quede en el centro."""
    lo, hi = head_columns(image)
    center = (lo + hi) / 2
    half = int(np.ceil(max(center, image.width - center)))
    out = Image.new('RGBA', (2 * half, image.height))
    out.paste(image, (int(round(half - center)), 0))
    return out


def cut_at_feet(image):
    """Corta por debajo de los pies: lo más bajo del contenido en la franja central, bajo la
    corona (la mitad de su ancho, para no tocar lo que haya al lado de los pies)."""
    lo, hi = head_columns(image)
    quarter = (hi - lo) // 4
    a = np.asarray(image)[..., 3] > 200
    rows = np.nonzero(a[:, lo + quarter:hi - quarter + 1].any(axis=1))[0]
    return image.crop((0, 0, image.width, int(rows.max()) + 1))


def edge_cut_column(image):
    """Columna donde cortar un dibujo del borde (EDGE_CUT): la línea vertical guía o, si la mano
    es una bola suelta que tapa el cuerpo junto a la línea, el borde izquierdo de esa mano."""
    rgb = np.asarray(image.convert('RGB')).astype(np.int16)
    dark = rgb.sum(axis=2) < 300
    counts = dark.sum(axis=0)
    peak = int(counts.argmax())
    cols = [x for x in range(peak - 10, peak + 11) if counts[x] >= counts[peak] * 0.5]
    line_left = min(cols)
    rows = np.nonzero(dark[:, cols].any(axis=1))[0]
    # La mano pasa por delante de la línea: ahí la línea no se ve.
    covered = [y for y in range(rows.min(), rows.max()) if not dark[y, cols].any()]
    lefts = []
    for y in covered:
        xs = np.nonzero(dark[y, line_left - PAW_SCAN:line_left])[0]
        if len(xs):
            lefts.append(line_left - PAW_SCAN + int(xs.max()))
    # Contorno más cercano a la línea en cada fila (el de la mano, si la hay).
    # Mano suelta: su contorno aparece cerca de la línea en casi todas esas filas. Si la mano sale
    # de un brazo visible, no hay contorno cerca y basta con cortar en la línea.
    if covered and len(lefts) >= len(covered) * 0.8:
        return min(lefts) - LINE_MARGIN, 'mano suelta'
    return line_left - LINE_MARGIN, 'línea'


def export_states(src, out):
    cut = {}
    for name, key in STATES.items():
        path = os.path.join(src, name)
        if not os.path.exists(path):
            sys.exit(f'Falta {path}')
        im = remove_background(Image.open(path))
        if key in EDGE_CUT:
            cut_x, why = edge_cut_column(Image.open(path))
            alpha = np.asarray(im)[..., 3].copy()
            alpha[:, cut_x:] = 0
            im.putalpha(Image.fromarray(alpha))
            print(f'{key:9s} corte en x={cut_x} ({why})')
        im = im.crop(im.getbbox())
        if key in FLAT_BASE:
            im = flatten_base(im)
        if key in FEET_BASE:
            im = cut_at_feet(im)
        if key in CENTER_ON_HEAD:
            im = center_on_head(im)
        cut[key] = im
    scale = STAND_PX / cut[STANDING].height
    for key, im in cut.items():
        im = im.resize((round(im.width * scale), round(im.height * scale)), Image.LANCZOS)
        dest = os.path.join(out, f'mascot_{key}.webp')
        im.save(dest, quality=STATE_QUALITY, method=6)
        print(f'{key:9s} {im.width}×{im.height}  {os.path.getsize(dest) // 1024} KB')


def left_edge(frame):
    """Primer x con trazo oscuro (la osita) en la mitad superior del video."""
    gray = np.asarray(frame.convert('L'))[:600]
    xs = np.nonzero(gray < 200)[1]
    return int(xs.min())


def export_walk(src, out):
    video = os.path.join(src, VIDEO)
    if not os.path.exists(video):
        sys.exit(f'Falta {video}')
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', video, os.path.join(tmp, 'f%03d.png')], check=True)

        def frame(i):
            return Image.open(os.path.join(tmp, f'f{i:03d}.png'))

        first, last = WALK_RANGE
        speed = (left_edge(frame(last)) - left_edge(frame(first))) / (last - first)
        base = left_edge(frame(WALK_START)) - 25
        top, bottom = WALK_CROP
        frames = []
        for k in range(WALK_FRAMES):
            left = int(round(base + speed * k))
            crop = frame(WALK_START + k).convert('RGB').crop((left, top, left + WALK_WINDOW, bottom))
            frames.append(remove_background(crop, tolerance=8, min_level=243))

    # Caja común a todos los fotogramas, para que no tiemble.
    boxes = [f.getbbox() for f in frames]
    box = (min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes))
    frames = [f.crop(box) for f in frames]
    w, h = frames[0].size
    sheet = Image.new('RGBA', (w * WALK_FRAMES, h))
    for i, f in enumerate(frames):
        sheet.paste(f, (i * w, 0))
    dest = os.path.join(out, 'mascot_walk.webp')
    sheet.save(dest, quality=WALK_QUALITY, method=6)
    print(f'walk      {WALK_FRAMES} × {w}×{h}  {os.path.getsize(dest) // 1024} KB')
    print(f'velocidad {speed:.4f} px por fotograma a {h} px de alto '
          f'→ WALK_DP_PER_FRAME = {speed:.4f}f * 96f / {h}f')


def main():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    parser = argparse.ArgumentParser(description='Genera los WebP de la mascota.')
    parser.add_argument('source', help='carpeta con los estados y animation.mp4')
    parser.add_argument('--out', default=os.path.join(root, 'app', 'src', 'main', 'res', 'drawable-nodpi'))
    args = parser.parse_args()
    os.makedirs(args.out, exist_ok=True)
    export_states(args.source, args.out)
    export_walk(args.source, args.out)


if __name__ == '__main__':
    main()
