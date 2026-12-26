from __future__ import annotations

import math
import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'hamam'
OUT.mkdir(exist_ok=True)


def make_mosaic(size: int, seed: int = 20261226) -> Image.Image:
    rng = random.Random(seed)
    nrng = np.random.default_rng(seed)

    # --- сетка: ряды разной высоты, плитки в ряду разной ширины (со сдвигом «кирпичиком»)
    rows = 24
    row_edges = [0]
    weights = [rng.uniform(0.8, 1.25) for _ in range(rows)]
    acc = 0.0
    for w in weights:
        acc += w
        row_edges.append(int(round(size * acc / sum(weights))))
    row_edges[-1] = size

    # массивы пикселей
    rgb = np.zeros((size, size, 3), dtype=np.float32)
    tile_id = np.zeros((size, size), dtype=np.int32)
    local_u = np.zeros((size, size), dtype=np.float32)
    local_v = np.zeros((size, size), dtype=np.float32)
    edge = np.zeros((size, size), dtype=np.float32)
    tile_info = {}

    palette = np.array([
        [236, 226, 212],  # ivory
        [232, 219, 204],  # cream
        [225, 210, 198],  # pale rose
        [217, 209, 199],  # silver pearl
        [222, 207, 188],  # warm beige
        [205, 189, 170],  # taupe
        [213, 196, 174],  # light bronze
        [242, 234, 222],  # pearl white
        [227, 215, 207],  # pinkish grey
        [198, 183, 165],  # darker shell
    ], dtype=np.float32)

    tid = 0
    for r in range(rows):
        y0, y1 = row_edges[r], row_edges[r + 1]
        h = y1 - y0
        # 14-20 плиток в ряду
        count = rng.randint(14, 20)
        widths = [rng.uniform(0.55, 1.55) for _ in range(count)]
        total = sum(widths)
        edges = [0]
        accw = 0.0
        for w in widths:
            accw += w
            edges.append(int(round(size * accw / total)))
        edges[-1] = size
        # сдвиг ряда «кирпичиком»
        offset = int(rng.uniform(0, size)) if r % 2 else 0
        for i in range(count):
            x0 = (edges[i] + offset) % size
            x1 = (edges[i + 1] + offset) % size
            w = (edges[i + 1] - edges[i])
            xs = np.arange(x0, x0 + w) % size
            # заливка плитки
            col = palette[rng.randrange(len(palette))].copy()
            col *= rng.uniform(0.93, 1.06)
            col += nrng.normal(0, 3.0, 3)
            tid += 1
            # вертикальная и горизонтальная локальные координаты
            yy = np.arange(y0, y1)[:, None]
            xx = xs[None, :]
            mask = np.ones((h, w), dtype=np.bool_)
            rgb[y0:y1, xs] = col
            tile_id[y0:y1, xs] = tid
            local_u[y0:y1, xs] = (xx - x0) / max(1, w - 1)
            local_v[y0:y1, xs] = (yy - y0) / max(1, h - 1)
            # тонкая расшивка (1-2 px) и скос
            e = np.zeros((h, w), dtype=np.float32)
            bevel = np.zeros((h, w), dtype=np.float32)
            bw = min(2, max(1, w // 40))
            bh = min(2, max(1, h // 30))
            # левая/верхняя грань светлее, правая/нижняя темнее
            edge_mask = np.zeros((h, w), dtype=np.float32)
            edge_mask[:, :bw] = 0.65
            edge_mask[:bh, :] = 0.85
            edge_mask[:, -bw:] = 0.55
            edge_mask[-bh:, :] = 0.45
            # шов между плитками: тёмная линия
            grout = np.zeros((h, w), dtype=np.float32)
            grout[:bh, :] = 1.0
            grout[:, :bw] = 1.0
            rgb[y0:y1, xs] = rgb[y0:y1, xs] * (1.0 - 0.14 * grout[..., None]) + 25.0 * edge_mask[..., None] * (1 - grout[..., None])
            tile_info[tid] = {
                'w': w, 'h': h,
                'phase': rng.uniform(0, 6.28),
                'freq': rng.uniform(0.7, 2.6),
                'angle': rng.uniform(-0.9, 0.9),
                'sheen': rng.uniform(0.65, 1.35),
                'tint': rng.uniform(-1, 1),
            }

    # --- перламутровые слои: диагональные волны и блики, привязанные к плиткам
    yy, xx = np.mgrid[0:size, 0:size].astype(np.float32)
    u = local_u
    v = local_v
    # уникальные параметры на плитку через tile_id
    max_tid = tid
    phases = nrng.uniform(0, 6.28, max_tid + 1)
    freqs = nrng.uniform(0.7, 2.8, max_tid + 1)
    angles = nrng.uniform(-1.0, 1.0, max_tid + 1)
    sheens = nrng.uniform(0.55, 1.45, max_tid + 1)
    base_tint = nrng.uniform(-1, 1, max_tid + 1)
    ph = phases[tile_id]
    fr = freqs[tile_id]
    ang = angles[tile_id]
    sh = sheens[tile_id]
    cu = np.cos(ang)
    sv = np.sin(ang)
    # локальная координата вдоль блика внутри плитки + лёгкая глобальная волна
    s = u * cu + v * sv
    sheen = 0.5 + 0.5 * np.sin(s * fr * math.pi * 2.0 + ph + 0.35 * np.sin(yy / size * math.pi * 4.0))
    sheen = np.clip(sheen, 0.0, 1.0)
    # цветовой сдвиг перламутра (тёплый/холодный)
    tint = np.sin((xx / size) * math.pi * 2.0 * 2.0 + (yy / size) * math.pi * 2.0 * 3.0 + ph * 0.15)
    rgb += (sheen - 0.45)[..., None] * 28.0 * sh[..., None]
    rgb[..., 0] += 7.0 * tint * sh
    rgb[..., 1] += 2.5 * tint * sh
    rgb[..., 2] -= 4.0 * tint * sh
    # жемчужные прожилки (тонкие светлые штрихи внутри плиток)
    veins = np.power(np.clip(np.sin(s * fr * math.pi * 3.0 + ph * 2.1), 0, 1), 18)
    rgb += veins[..., None] * 22.0
    # мелкий шум/зерно
    noise = nrng.normal(0, 2.2, (size, size, 3)).astype(np.float32)
    rgb += noise

    # --- лёгкое размытие для мягкости и лёгкая резкость границ
    img = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8), 'RGB')
    img = img.filter(ImageFilter.GaussianBlur(0.6))
    arr = np.asarray(img).astype(np.float32)
    # вернуть немного резкости по краям (unsharp)
    img2 = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), 'RGB')
    img2 = img2.filter(ImageFilter.UnsharpMask(radius=1.2, percent=45, threshold=2))
    return img2


def preview_tile(img: Image.Image, out: Path, tiles=2, scale=0.5):
    w, h = img.size
    small = img.resize((int(w * scale), int(h * scale)), Image.Resampling.LANCZOS)
    canvas = Image.new('RGB', (small.width * tiles, small.height * tiles))
    for i in range(tiles):
        for j in range(tiles):
            canvas.paste(small, (i * small.width, j * small.height))
    canvas.save(out)


def main():
    for size in (1024, 2048):
        img = make_mosaic(size)
        path = OUT / f'perl_mosaic_{size}.png'
        img.save(path, optimize=True)
        print(path, path.stat().st_size)
    img = Image.open(OUT / 'perl_mosaic_2048.png')
    preview_tile(img, OUT / 'preview_tiled_2x2.png', tiles=2, scale=0.35)
    print('preview done')


if __name__ == '__main__':
    main()
