from __future__ import annotations

import math
import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'hamam'
OUT.mkdir(exist_ok=True)


def make_mosaic(w: int, h: int, rows: int, count_min: int, count_max: int, seed: int) -> Image.Image:
    rng = random.Random(seed)
    nrng = np.random.default_rng(seed)

    row_edges = [0]
    weights = [rng.uniform(0.82, 1.22) for _ in range(rows)]
    acc = 0.0
    for ww in weights:
        acc += ww
        row_edges.append(int(round(h * acc / sum(weights))))
    row_edges[-1] = h

    rgb = np.zeros((h, w, 3), dtype=np.float32)
    tile_id = np.zeros((h, w), dtype=np.int32)
    local_u = np.zeros((h, w), dtype=np.float32)
    local_v = np.zeros((h, w), dtype=np.float32)

    palette = np.array([
        [236, 226, 212], [232, 219, 204], [225, 210, 198], [217, 209, 199],
        [222, 207, 188], [205, 189, 170], [213, 196, 174], [242, 234, 222],
        [227, 215, 207], [198, 183, 165],
    ], dtype=np.float32)

    tid = 0
    for r in range(rows):
        y0, y1 = row_edges[r], row_edges[r + 1]
        rh = y1 - y0
        count = rng.randint(count_min, count_max)
        widths = [rng.uniform(0.55, 1.55) for _ in range(count)]
        total = sum(widths)
        edges = [0]
        accw = 0.0
        for ww in widths:
            accw += ww
            edges.append(int(round(w * accw / total)))
        edges[-1] = w
        offset = int(rng.uniform(0, w)) if r % 2 else 0
        for i in range(count):
            x0 = (edges[i] + offset) % w
            tw = edges[i + 1] - edges[i]
            if tw <= 2:
                continue
            xs = np.arange(x0, x0 + tw) % w
            col = palette[rng.randrange(len(palette))].copy()
            col *= rng.uniform(0.93, 1.06)
            col += nrng.normal(0, 3.0, 3)
            tid += 1
            yy = np.arange(y0, y1)[:, None]
            xx = xs[None, :]
            rgb[y0:y1, xs] = col
            tile_id[y0:y1, xs] = tid
            local_u[y0:y1, xs] = (xx - x0) / max(1, tw - 1)
            local_v[y0:y1, xs] = (yy - y0) / max(1, rh - 1)
            bw = 1
            bh = 1
            grout = np.zeros((rh, tw), dtype=np.float32)
            grout[:bh, :] = 1.0
            grout[:, :bw] = 1.0
            edge_mask = np.zeros((rh, tw), dtype=np.float32)
            edge_mask[:, :bw] = 0.65
            edge_mask[:bh, :] = 0.85
            edge_mask[:, -bw:] = 0.55
            edge_mask[-bh:, :] = 0.45
            rgb[y0:y1, xs] = rgb[y0:y1, xs] * (1.0 - 0.14 * grout[..., None]) + 25.0 * edge_mask[..., None] * (1 - grout[..., None])

    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = local_u
    v = local_v
    max_tid = tid
    phases = nrng.uniform(0, 6.28, max_tid + 1)
    freqs = nrng.uniform(0.7, 2.8, max_tid + 1)
    angles = nrng.uniform(-1.0, 1.0, max_tid + 1)
    sheens = nrng.uniform(0.55, 1.45, max_tid + 1)
    ph = phases[tile_id]
    fr = freqs[tile_id]
    ang = angles[tile_id]
    sh = sheens[tile_id]
    cu = np.cos(ang)
    sv = np.sin(ang)
    s = u * cu + v * sv
    sheen = 0.5 + 0.5 * np.sin(s * fr * math.pi * 2.0 + ph + 0.35 * np.sin(yy / h * math.pi * 4.0))
    sheen = np.clip(sheen, 0.0, 1.0)
    tint = np.sin((xx / w) * math.pi * 2.0 * 2.0 + (yy / h) * math.pi * 2.0 * 3.0 + ph * 0.15)
    rgb += (sheen - 0.45)[..., None] * 28.0 * sh[..., None]
    rgb[..., 0] += 7.0 * tint * sh
    rgb[..., 1] += 2.5 * tint * sh
    rgb[..., 2] -= 4.0 * tint * sh
    veins = np.power(np.clip(np.sin(s * fr * math.pi * 3.0 + ph * 2.1), 0, 1), 18)
    rgb += veins[..., None] * 22.0
    rgb += nrng.normal(0, 2.2, (h, w, 3)).astype(np.float32)

    img = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8))
    img = img.filter(ImageFilter.GaussianBlur(0.45))
    img = img.filter(ImageFilter.UnsharpMask(radius=1.0, percent=40, threshold=2))
    return img


def main():
    # 9×3 стены (9 карт в ширину, 3 в высоту = 1152×384)
    wall9 = make_mosaic(9 * 128, 3 * 128, rows=20, count_min=38, count_max=48, seed=20261227)
    wall9.save(OUT / 'wall_9x3_full.png', optimize=True)
    # дверная стена 9×3: проём 1×2 по центру (4 блока слева, 1 проём, 4 справа)
    wall9.crop((0, 0, 4 * 128, 3 * 128)).save(OUT / 'wall_9x3_door_left_4x3.png', optimize=True)
    wall9.crop((5 * 128, 0, 9 * 128, 3 * 128)).save(OUT / 'wall_9x3_door_right_4x3.png', optimize=True)
    wall9.crop((4 * 128, 0, 5 * 128, 128)).save(OUT / 'wall_9x3_door_top_1x1.png', optimize=True)

    # 3×3 стена (если нужна отдельная)
    wall3 = make_mosaic(3 * 128, 3 * 128, rows=20, count_min=13, count_max=18, seed=20261228)
    wall3.save(OUT / 'wall_3x3_full.png', optimize=True)
    wall3.crop((0, 0, 128, 3 * 128)).save(OUT / 'wall_3x3_door_left_1x3.png', optimize=True)
    wall3.crop((256, 0, 384, 3 * 128)).save(OUT / 'wall_3x3_door_right_1x3.png', optimize=True)
    wall3.crop((128, 0, 256, 128)).save(OUT / 'wall_3x3_door_top_1x1.png', optimize=True)

    # превью дверной стены (для проверки)
    preview = Image.new('RGB', (9 * 128, 3 * 128), (40, 40, 45))
    preview.paste(Image.open(OUT / 'wall_9x3_door_left_4x3.png'), (0, 0))
    preview.paste(Image.open(OUT / 'wall_9x3_door_top_1x1.png'), (4 * 128, 0))
    preview.paste(Image.open(OUT / 'wall_9x3_door_right_4x3.png'), (5 * 128, 0))
    preview.save(OUT / 'preview_door_wall.png')
    print('done')


if __name__ == '__main__':
    main()
