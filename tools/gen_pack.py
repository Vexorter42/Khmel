"""Генератор ресурспака Khmel: рисует все 16x16 текстуры, модели, item-definitions и пакует zip.

Запуск: python tools/gen_pack.py
Формат ресурспака 88 соответствует Minecraft Java Edition 26.2 (resource_major из version.json).
"""
from __future__ import annotations

import json
import math
import pathlib
import re
import shutil
import zipfile
from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
PACK = ROOT / "resourcepack" / "khmel-pack"
ZIP_PATH = ROOT / "resourcepack" / "Khmel-ResourcePack.zip"
TEX = PACK / "assets" / "khmel" / "textures" / "item"
MODELS = PACK / "assets" / "khmel" / "models" / "item"
ITEMS = PACK / "assets" / "khmel" / "items"
FONT = PACK / "assets" / "khmel" / "font"
FONT_TEX = PACK / "assets" / "khmel" / "textures" / "font" / "guide"
FORMAT = 88

N = 16
OUTLINE = (34, 26, 22, 255)
GLASS = (196, 222, 230, 255)
GLASS_HI = (242, 251, 255, 255)
GLASS_SH = (142, 175, 186, 255)
CORK = (190, 146, 92, 255)
CORK_HI = (224, 186, 130, 255)
CORK_SH = (136, 98, 58, 255)


# ----------------------------------------------------------------------------- утилиты

def new_img() -> Image.Image:
    return Image.new("RGBA", (N, N), (0, 0, 0, 0))


def rgb(value) -> tuple[int, int, int]:
    if isinstance(value, (tuple, list)):
        return int(value[0]), int(value[1]), int(value[2])
    if isinstance(value, str):
        value = int(value.lstrip("#"), 16)
    return (value >> 16) & 255, (value >> 8) & 255, value & 255


def rgba(value, alpha=255):
    r, g, b = rgb(value)
    return (r, g, b, alpha)


def mix(c1, c2, t: float):
    r1, g1, b1 = rgb(c1)
    r2, g2, b2 = rgb(c2)
    return (round(r1 + (r2 - r1) * t), round(g1 + (g2 - g1) * t), round(b1 + (b2 - b1) * t), 255)


def darken(c, t=0.32):
    return mix(c, (18, 14, 12), t)


def lighten(c, t=0.32):
    return mix(c, (255, 255, 255), t)


def put(im: Image.Image, x: int, y: int, color):
    if not (0 <= x < N and 0 <= y < N):
        return
    color = rgba(color) if not isinstance(color, tuple) or len(color) == 3 else color
    if isinstance(color, tuple) and len(color) == 3:
        color = (*color, 255)
    r, g, b, a = color
    if a == 255:
        im.putpixel((x, y), color)
        return
    old = im.getpixel((x, y))
    if old[3] == 0:
        im.putpixel((x, y), color)
        return
    na = a / 255.0
    oa = old[3] / 255.0
    out_a = na + oa * (1 - na)
    rr = round((r * na + old[0] * oa * (1 - na)) / out_a)
    gg = round((g * na + old[1] * oa * (1 - na)) / out_a)
    bb = round((b * na + old[2] * oa * (1 - na)) / out_a)
    im.putpixel((x, y), (rr, gg, bb, round(out_a * 255)))


def put_shape(im, shape, color):
    for x, y in shape:
        if 0 <= x < N and 0 <= y < N:
            if isinstance(color, dict):
                put(im, x, y, color(x, y))
            else:
                put(im, x, y, color)


def boundary(shape: set[tuple[int, int]]) -> set[tuple[int, int]]:
    out = set()
    for x, y in shape:
        if any((x + dx, y + dy) not in shape for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            out.add((x, y))
    return out


def rect(x0, y0, x1, y1):
    return {(x, y) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1)}


def outlined(im: Image.Image, color=OUTLINE) -> Image.Image:
    """Добавляет тёмный контур вокруг непрозрачных пикселей (в свободные клетки)."""
    src = im.copy()
    res = im.copy()
    occ = {(x, y) for y in range(N) for x in range(N) if src.getpixel((x, y))[3] > 0}
    for x, y in occ:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if 0 <= nx < N and 0 <= ny < N and (nx, ny) not in occ:
                res.putpixel((nx, ny), color)
    return res


def art(lines: list[str], palette: dict[str, int]) -> Image.Image:
    """Рисует ASCII-арт по центру холста 16x16; '.' и ' ' прозрачны."""
    im = new_img()
    w = max(len(line) for line in lines)
    x0 = (N - w) // 2
    y0 = (N - len(lines)) // 2
    for ry, line in enumerate(lines):
        for rx, ch in enumerate(line):
            if ch in ". ":
                continue
            if ch not in palette:
                raise KeyError(f"нет цвета для символа {ch!r} в строке {line!r}")
            put(im, x0 + rx, y0 + ry, palette[ch])
    return im


def stamp_line(im, x0, y0, x1, y1, color, thickness=2):
    steps = max(abs(x1 - x0), abs(y1 - y0))
    for i in range(steps + 1):
        t = i / steps if steps else 0
        x = round(x0 + (x1 - x0) * t)
        y = round(y0 + (y1 - y0) * t)
        for dx in range(thickness):
            for dy in range(thickness):
                # толщина 2: смещение вниз-влево, чтобы палочка шла по диагонали
                put(im, x + dx - (thickness - 1), y + dy, color)


# ----------------------------------------------------------------------------- бутылки

# (y, x0, x1) — стеклянная часть бутылки (включительно)
SHAPES: dict[str, tuple[list[tuple[int, int, int]], tuple[int, int, int, int], int]] = {
    # style: (строки стекла, (cap_y0, cap_y1, cap_x0, cap_x1), fill_top)
    "beer": (
        [(3, 6, 9), (4, 6, 9), (5, 6, 9), (6, 5, 10), (7, 3, 12)]
        + [(y, 3, 12) for y in range(8, 14)] + [(14, 4, 11)],
        (0, 2, 6, 9), 8,
    ),
    "wine": (
        [(4, 6, 9), (5, 6, 9), (6, 6, 9), (7, 5, 10), (8, 4, 11)]
        + [(y, 4, 11) for y in range(9, 14)] + [(14, 5, 10)],
        (1, 3, 6, 9), 9,
    ),
    "spirit": (
        [(4, 6, 9), (5, 6, 9), (6, 6, 9), (7, 4, 11), (8, 2, 13)]
        + [(y, 2, 13) for y in range(9, 14)] + [(14, 3, 12)],
        (1, 3, 6, 9), 8,
    ),
    "liqueur": (
        [(5, 6, 9), (6, 6, 9), (7, 5, 10), (8, 4, 11), (9, 3, 12)]
        + [(y, 3, 12) for y in range(10, 14)] + [(14, 4, 11)],
        (2, 4, 6, 9), 9,
    ),
    "jar": (
        [(2, 5, 10), (3, 4, 11)] + [(y, 3, 12) for y in range(4, 14)] + [(14, 4, 11)],
        (0, 1, 5, 10), 4,
    ),
}


def cap_shape(style: str, cap_color=None) -> tuple[set[tuple[int, int]], int, int]:
    rows, cap, _ = SHAPES[style]
    y0, y1, x0, x1 = cap
    shape = rect(x0, y0, x1, y1)
    return shape, x0, x1


def draw_cap(im, style, color=None):
    shape, x0, x1 = cap_shape(style)
    b = boundary(shape)
    if color is None:
        base = CORK
        hi = CORK_HI
        sh = CORK_SH
    else:
        base = rgba(color)
        hi = lighten(base, 0.35)
        sh = darken(base, 0.32)
    for x, y in shape:
        if (x, y) in b:
            put(im, x, y, OUTLINE)
        elif x == x0 and y == min(p[1] for p in shape):
            put(im, x, y, hi)
        elif x == x1:
            put(im, x, y, sh)
        else:
            put(im, x, y, hi if y == min(p[1] for p in shape) else base)
    # блик на крышке
    y0 = min(p[1] for p in shape)
    if x0 + 1 <= x1 - 1:
        put(im, x0 + 1, y0, hi)
        if y0 + 1 <= max(p[1] for p in shape) - 1:
            put(im, x0 + 1, y0 + 1, lighten(hi, 0.35))


def draw_bottle(style, liquid_hex, cap_color=None, foam=False, label=False, bubbles=False, cover_cloth=False):
    im = new_img()
    rows, cap, fill_top = SHAPES[style]
    shape = {(x, y) for y, x0, x1 in rows for x in range(x0, x1 + 1)}
    b = boundary(shape)
    base = mix(liquid_hex, (0, 0, 0), 0.0)
    liq_hi = lighten(liquid_hex, 0.34)
    liq_sh = darken(liquid_hex, 0.34)
    surface = lighten(liquid_hex, 0.42)

    interior_rows: dict[int, list[int]] = {}
    for y, x0, x1 in rows:
        xs = [x for x in range(x0, x1 + 1) if (x, y) not in b]
        if xs:
            interior_rows[y] = xs

    for y, x0, x1 in rows:
        for x in range(x0, x1 + 1):
            if (x, y) in b:
                put(im, x, y, OUTLINE)
    for y, xs in interior_rows.items():
        left, right = xs[0], xs[-1]
        for x in xs:
            if y < fill_top:
                if x == left:
                    put(im, x, y, GLASS_HI)
                elif x == right:
                    put(im, x, y, GLASS_SH)
                else:
                    put(im, x, y, GLASS)
            else:
                if x == left:
                    put(im, x, y, liq_hi)
                elif x == right:
                    put(im, x, y, liq_sh)
                else:
                    put(im, x, y, base)

    # поверхность и блики жидкости
    if fill_top in interior_rows:
        xs = interior_rows[fill_top]
        for x in xs[1:-1]:
            put(im, x, fill_top, surface)
    for y in range(fill_top, 14):
        xs = interior_rows.get(y)
        if not xs or len(xs) < 3:
            continue
        if y in (fill_top + 1, fill_top + 2):
            put(im, xs[1], y, lighten(liquid_hex, 0.55))
    # вертикальный блик на стекле выше жидкости
    for y in range(3, fill_top):
        xs = interior_rows.get(y)
        if xs:
            put(im, xs[0], y, GLASS_HI)
            if len(xs) > 2:
                put(im, xs[0] + 1, y, mix(GLASS_HI, GLASS, 0.45))

    # пенная шапка (пиво, сидр)
    if foam:
        foam_base = rgba(0xFFF3D1)
        foam_hi = rgba(0xFFFBE8)
        foam_sh = rgba(0xE0C691)
        for y in (fill_top, fill_top + 1):
            xs = interior_rows.get(y)
            if not xs:
                continue
            for x in xs:
                if x == xs[-1]:
                    put(im, x, y, foam_sh)
                elif y == fill_top:
                    put(im, x, y, foam_hi if x in (xs[0], xs[0] + 2) else foam_base)
                else:
                    put(im, x, y, foam_sh if x in (xs[0] + 1, xs[0] + 4) else foam_base)
        # пузырьки пены чуть выше
        if fill_top - 1 in interior_rows:
            xs = interior_rows[fill_top - 1]
            put(im, xs[0] + 1 if len(xs) > 2 else xs[0], fill_top - 1, foam_base)

    # этикетка
    if label:
        if style == "wine":
            lx0, lx1, ly0, ly1 = 6, 9, fill_top + 1, fill_top + 3
        elif style == "spirit":
            lx0, lx1, ly0, ly1 = 5, 10, fill_top + 2, fill_top + 4
        else:
            lx0, lx1, ly0, ly1 = 5, 10, fill_top + 1, fill_top + 3
        label_base = rgba(0xEAD9AE)
        label_border = rgba(0xB5945E)
        for y in range(ly0, ly1 + 1):
            xs = interior_rows.get(y)
            if not xs:
                continue
            for x in range(lx0, lx1 + 1):
                if x not in xs:
                    continue
                if x in (lx0, lx1) or y in (ly0, ly1):
                    put(im, x, y, label_border)
                else:
                    put(im, x, y, label_base)
        # эмблема
        mx0, mx1 = lx0 + 1, lx1 - 1
        my = (ly0 + ly1) // 2
        if mx1 - mx0 >= 1:
            for x in range(mx0, mx1 + 1):
                if x in interior_rows.get(my, []):
                    put(im, x, my, lighten(liquid_hex, 0.08))
            if my - 1 >= ly0 + 1 and mx0 + 1 <= mx1:
                put(im, mx0 + 1, my - 1, darken(liquid_hex, 0.12))

    # пузырьки (сусло, брага, уксус)
    if bubbles:
        for dy, dx in ((fill_top + 2, 1), (fill_top + 4, 2), (fill_top + 5, 4), (fill_top + 3, 5)):
            y = dy
            xs = interior_rows.get(y)
            if not xs:
                continue
            if dx < len(xs):
                x = xs[dx]
                put(im, x, y, lighten(liquid_hex, 0.55))
                if dy + 1 <= 13:
                    put(im, x, dy + 1, darken(liquid_hex, 0.2))
                    put(im, x + 1 if x + 1 in xs else x, dy + 1, darken(liquid_hex, 0.2))

    # крышка / ткань
    if cover_cloth:
        y0, y1, x0, x1 = 0, 1, 4, 11
        cshape = rect(x0, y0, x1, y1)
        cb = boundary(cshape)
        for x, y in cshape:
            if (x, y) in cb:
                put(im, x, y, OUTLINE)
            elif (x + y) % 2 == 0:
                put(im, x, y, rgba(0xEFE2C2))
            else:
                put(im, x, y, rgba(0xD9C59A))
        put(im, 5, 2, rgba(0x8A5A36))
        put(im, 8, 2, rgba(0x8A5A36))
        put(im, 10, 2, rgba(0x8A5A36))
    else:
        draw_cap(im, style, cap_color)
    return im


def draw_mug(liquid_hex, accent_hex):
    im = new_img()
    body = {(x, y) for y in range(5, 14) for x in range(3, 11)} | {(x, 14) for x in range(4, 10)}
    b = boundary(body)
    base = rgba(0xB58A62)
    hi = rgba(0xD8B48C)
    sh = rgba(0x856044)
    accent = rgba(accent_hex)
    liq = rgba(liquid_hex)
    liq_hi = lighten(liquid_hex, 0.35)
    liq_sh = darken(liquid_hex, 0.3)

    for x, y in body:
        if (x, y) in b:
            put(im, x, y, OUTLINE)
    interior = sorted((p for p in body if p not in b), key=lambda p: (p[1], p[0]))
    by_row: dict[int, list[int]] = {}
    for x, y in interior:
        by_row.setdefault(y, []).append(x)
    for y, xs in by_row.items():
        xs.sort()
        for x in xs:
            if y == 5:
                put(im, x, y, liq_hi if x == xs[0] else (liq_sh if x == xs[-1] else liq))
            elif y == 6:
                put(im, x, y, lighten(liquid_hex, 0.15) if x in (xs[0], xs[-1]) else darken(liquid_hex, 0.1))
            elif y == 9:
                put(im, x, y, accent if x not in (xs[0], xs[-1]) else darken(accent_hex, 0.2))
            elif y == 10 and x not in (xs[0], xs[-1]):
                put(im, x, y, lighten(accent_hex, 0.25))
            elif x == xs[0]:
                put(im, x, y, hi)
            elif x == xs[-1]:
                put(im, x, y, sh)
            else:
                put(im, x, y, base)

    # ручка
    handle = {(11, 7), (12, 7), (13, 8), (13, 9), (13, 10), (12, 11), (11, 11)}
    hb = boundary(handle)
    for x, y in handle:
        if (x, y) in hb:
            put(im, x, y, OUTLINE)
        else:
            put(im, x, y, accent)

    # пар
    for x, y, a in ((5, 3, 150), (6, 2, 110), (8, 3, 140), (9, 1, 100)):
        put(im, x, y, (238, 240, 242, a))
    return im


def draw_hookah_empty(liquid_hex=0xCFE2E6):
    im = new_img()
    glass = new_img()
    bulb = {(x, y) for y in range(9, 15) for x in range(3, 10) if (x - 6.5) ** 2 / 12 + (y - 11.5) ** 2 / 7 <= 1.0}
    # основание-колба
    put_shape(glass, bulb, glass_color(0))
    draw_bottle_base(glass, bulb, liquid_hex)
    # шейка и соединитель
    put_shape(glass, rect(5, 7, 7, 8), rgba(0xC9973A))
    put(glass, 6, 7, rgba(0xF0CF7A))
    put(glass, 7, 8, rgba(0x8A6324))
    # ствол
    for y in range(5, 8):
        put(glass, 6, y, rgba(0xF0CF7A))
        put(glass, 7, y, rgba(0xC9973A))
    # тарелка
    put_shape(glass, rect(4, 4, 9, 4), rgba(0xC9973A))
    put(glass, 5, 4, rgba(0xF0CF7A))
    put(glass, 9, 4, rgba(0x8A6324))
    # чаша
    put_shape(glass, rect(5, 2, 8, 3), rgba(0xA8523A))
    put_shape(glass, rect(5, 1, 8, 1), rgba(0xC96A4A))
    put(glass, 6, 1, rgba(0xE69A70))
    put(glass, 5, 3, rgba(0x7A3628))
    put(glass, 8, 3, rgba(0x7A3628))
    # шланг
    hose = [(8, 8), (9, 9), (10, 9), (11, 10), (12, 10), (13, 11), (13, 12), (13, 13)]
    for i, (x, y) in enumerate(hose):
        put(glass, x, y, rgba(0x8A3A44) if i % 2 == 0 else rgba(0x6B2832))
        if x + 1 < 15:
            put(glass, x + 1, y, rgba(0x6B2832) if i % 2 == 0 else rgba(0x8A3A44))
    # мундштук
    put(glass, 13, 13, rgba(0xC9973A))
    put(glass, 14, 14, rgba(0xF0CF7A))
    put(glass, 13, 14, rgba(0x8A6324))
    return outlined(glass)


def glass_color(_):
    return GLASS


def draw_bottle_base(im, bulb, liquid_hex):
    """Заливает колбу кальяна: стекло + цветная вода."""
    b = boundary(bulb)
    # вода в нижней части
    ys = sorted({y for _, y in bulb})
    water_top = ys[len(ys) // 2]
    base = rgba(liquid_hex)
    for x, y in bulb:
        if (x, y) in b:
            put(im, x, y, OUTLINE if liquid_hex == 0xCFE2E6 else GLASS_SH)
        elif y >= water_top:
            if x == min(px for px, yy in bulb if yy == y):
                put(im, x, y, lighten(liquid_hex, 0.4))
            elif x == max(px for px, yy in bulb if yy == y):
                put(im, x, y, darken(liquid_hex, 0.3))
            else:
                put(im, x, y, base)
        else:
            put(im, x, y, GLASS_HI if x <= 4 else GLASS)
    # блик на стекле
    for y in ys[: len(ys) // 2]:
        xs = [px for px, yy in bulb if yy == y]
        if xs:
            put(im, min(xs) + 1, y, GLASS_HI)


HOOKAH_LIQUID = {
    "tobacco": 0xC58A3A, "mint": 0x4FC2A0, "berry": 0xC0407A, "honey": 0xE0A828,
    "apple": 0xE0C24A, "choco": 0x6B3F2A, "glow": 0x9BE36B, "juniper": 0x3F9A8A,
    "grape": 0x7A2E6E, "melon": 0xF08A5A,
}
HOOKAH_BOWL = {
    "tobacco": 0xB5651D, "mint": 0x63C9A8, "berry": 0xC75B8C, "honey": 0xE7B84A,
    "apple": 0xE8D070, "choco": 0x8A5A3A, "glow": 0xB8F07A, "juniper": 0x7FD0C0,
    "grape": 0xB85A9A, "melon": 0xF2A06A,
}


def draw_hookah(flavor: str):
    liquid = HOOKAH_LIQUID[flavor]
    im = draw_hookah_empty(liquid)
    # подсветка чаши вкусом
    bowl_tint = HOOKAH_BOWL[flavor]
    for x, y in [(5, 2), (6, 2), (7, 2), (8, 2)]:
        put(im, x, y, rgba(bowl_tint) if (x, y) not in {(5, 2)} else lighten(bowl_tint, 0.3))
    # угольки
    put(im, 6, 0, rgba(0x3A2A24))
    put(im, 7, 0, rgba(0xE0602A))
    put(im, 8, 0, rgba(0x3A2A24))
    return im


# ----------------------------------------------------------------------------- сырьё и курево

def tex_hops():
    return outlined(art([
        ".....ss.....",
        "....ss......",
        "...dggd.....",
        "..dgllgd....",
        ".dglgglgd...",
        ".dglgldgd...",
        ".dgdglggd...",
        "..dglggd....",
        "...dglgd....",
        "....dgd.....",
        ".....d......",
    ], {"s": 0x7A5A2A, "d": 0x3F6B2A, "g": 0x6FAA3A, "l": 0xB4DE62}))


def tex_grapes():
    return outlined(art([
        "....ss......",
        "...ss..gg...",
        "....s.gggg..",
        "...dddgggd..",
        "..dppddppd..",
        "..dppppppd..",
        ".dppllpppd..",
        ".dpplppppd..",
        ".dppppppd...",
        "..dppppd....",
        "..dpdppd....",
        "...dddd.....",
        "....dd......",
    ], {"s": 0x6B4A2A, "g": 0x5A9A3A, "d": 0x4A1A5A, "p": 0x8E3FA8, "l": 0xD4A0EA}))


def tex_tobacco_leaf():
    return outlined(art([
        ".........gg.",
        "........gg..",
        ".......ggg..",
        "......llg...",
        ".....lllg...",
        "....lvllg...",
        "...llvlgg...",
        "..llvlgg....",
        "..llvgg.....",
        "..lvgg......",
        "..vgg.......",
        "..gg........",
    ], {"g": 0x6B7A2A, "l": 0x9AA84A, "v": 0xD2C66A}))


def tex_hemp():
    return outlined(art([
        "......g......",
        ".....glg.....",
        "..g..glg..g..",
        "..gg.glg.gg..",
        "...ggglggg...",
        ".g..gglgg..g.",
        ".gg..glg..gg.",
        "..g..glg..g..",
        ".....glg.....",
        "......g......",
        "......s......",
        "......s......",
    ], {"g": 0x4F9A3A, "l": 0x8BD05E, "s": 0x5A7A2A}))


def tex_mint():
    return outlined(art([
        "......ll.....",
        ".....lggl....",
        "..l...gg...l.",
        ".llg.ggg.gll.",
        "..lgggggggl..",
        "...l.ggg.l...",
        "..l..ggg..l..",
        ".llg.ggg.gll.",
        "..lgggggggl..",
        "...l.ggg.l...",
        "......g......",
        "......g......",
    ], {"g": 0x3FAE6A, "l": 0x8FE8B0}))


def tex_wormwood():
    return outlined(art([
        ".......l.......",
        "......lgl......",
        ".....l.g.l.....",
        "....l.glg.l....",
        ".....l.g.l.....",
        "....l.glg.l....",
        ".....l.g.l.....",
        "......lgl......",
        ".......g.......",
        ".......g.......",
        ".......s.......",
    ], {"l": 0xC2D2B0, "g": 0x7C9A6A, "s": 0x5A6B45}))


def tex_juniper():
    return outlined(art([
        "......g.......",
        ".....ggg......",
        "....gg.gg.....",
        "...bbg.ggb....",
        "..bBBb.bbBb...",
        "..bBhb.bbBb...",
        "...bb..bb.....",
        "....gggg......",
        ".....gg.......",
        "......g.......",
        "......g.......",
    ], {"g": 0x4F7A5A, "b": 0x3A4F7A, "B": 0x6B86C2, "h": 0xA9C1E8}))


def grain_pile(dark, mid, light):
    return outlined(art([
        "................",
        "................",
        ".....mm.........",
        "....mllm..mm....",
        "...mlgmmlmmlm...",
        "..mllmlmmllmm...",
        "..mllmllmmlllm..",
        ".mllmllmllmllm..",
        ".mlgmllmllmlgm..",
        ".mllmllmllmllm..",
        "..mmmmmmmmmmm...",
    ], {"m": mid, "l": light, "g": dark}))


def tex_malt():
    return grain_pile(0xA87420, 0xC99A34, 0xF0CE68)


def tex_dark_malt():
    return grain_pile(0x2E1A10, 0x5A341E, 0x8A5630)


def tex_dried_tobacco():
    return outlined(art([
        "...bb....bb...",
        "..bBBb..bBBb..",
        "..bBBbbbbBBb..",
        ".bBBbBBBBbBBb.",
        ".bBbBBllBBbBb.",
        ".bBbBlBBBBbBb.",
        "..bbBBBBBBbb..",
        "...bBBBBBBb...",
        "....bBBBBb....",
        ".....bBBb.....",
    ], {"b": 0x5A2F18, "B": 0x8A4A26, "l": 0xC07A3A}))


def tex_tobacco_crumbs():
    return grain_pile(0x5A2F18, 0x9A5A2A, 0xD99A4A)


def tex_dried_herb():
    return outlined(art([
        "...gg....gg...",
        "..gllg..gllg..",
        "..gllggggllg..",
        ".gllgllllgllg.",
        ".glglhlllgglg.",
        ".glglhggllglg.",
        "..ggllllllgg..",
        "...gllllgg....",
        "....gllllg....",
        ".....gggg.....",
    ], {"g": 0x4F6B2A, "l": 0x8FA64A, "h": 0xC9C66A}))


def tex_yeast():
    return outlined(art([
        ".....gggggg.....",
        "....gllllllg....",
        "...gllhlllllg...",
        "...gllllllllg...",
        "...glglllgglg...",
        "...glllgllllg...",
        "...glllllllgg...",
        "....glllllg.....",
        ".....ggggg......",
    ], {"g": 0xB89B6A, "l": 0xEAD9B0, "h": 0xFFF6DD}))


def tex_thermometer():
    """Термометр-карта: стеклянная трубка с красной ртутью и колбой."""
    return art([
        "................",
        "......oooo......",
        ".....oWWWWo.....",
        ".....oWggWo.....",
        ".....oWggWo.....",
        ".....oWggWo.....",
        ".....oWggWo.....",
        ".....oWggWo.....",
        ".....oWggWo.....",
        ".....oWrrWo.....",
        ".....oWrrWo.....",
        "....ooWrrWoo....",
        "...oWWrrrrWWo...",
        "...oWrrRRrrWo...",
        "...oWrrRRrrWo...",
        "....oRRRRRRo....",
    ], {"o": 0x1E1714, "W": 0xE6F0F4, "g": 0xC4D8E0, "r": 0xD8423A, "R": 0xF58A72})


def _broom_leaf_poly(base, tip, width, lobes=3):
    bx, by = base
    tx, ty = tip
    dx, dy = tx - bx, ty - by
    length = math.hypot(dx, dy)
    nx, ny = -dy / length, dx / length
    steps = 120
    left, right = [], []
    for i in range(steps + 1):
        t = i / steps
        wave = 0.66 + 0.34 * abs(math.sin(math.pi * lobes * t + 0.5))
        w = width * (math.sin(math.pi * t) ** 0.55) * wave
        cx, cy = bx + dx * t, by + dy * t
        left.append(((cx + nx * w) * 32, (cy + ny * w) * 32))
        right.append(((cx - nx * w) * 32, (cy - ny * w) * 32))
    return left + right[::-1]


def _draw_broom(palette):
    """Банный веник: веер листьев, 4 прута-ручки и бечева поперёк. Рисуется 32x и усредняется до 16x16."""
    ld, lm, ll, lh, sd, sm, td, th, oc = [rgba(c) for c in palette]
    size = 512
    im = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(im)

    def p(x, y):
        return (x * 32, y * 32)

    bx, by = 5.2, 9.8
    for b, t, w in [
        ((bx, by), (9.8, 0.6), 2.35),
        ((bx, by), (14.3, 2.0), 2.55),
        ((bx, by), (15.1, 6.6), 2.35),
        ((bx, by), (12.2, 10.4), 2.05),
    ]:
        draw.polygon(_broom_leaf_poly(b, t, w), fill=ld)
        draw.polygon(_broom_leaf_poly(b, t, w - 0.45), fill=lm)
        dx, dy = t[0] - b[0], t[1] - b[1]
        draw.line([p(b[0] + dx * 0.12, b[1] + dy * 0.12), p(b[0] + dx * 0.85, b[1] + dy * 0.85)],
                  fill=ll, width=int(0.28 * 32))
    for b, t, w in [
        ((bx + 0.2, by - 0.1), (8.6, 2.4), 1.75),
        ((bx + 0.3, by - 0.1), (12.9, 4.6), 1.85),
        ((bx + 0.3, by + 0.2), (11.0, 8.5), 1.65),
        ((bx + 0.2, by + 0.2), (8.2, 9.8), 1.40),
    ]:
        draw.polygon(_broom_leaf_poly(b, t, w), fill=lm)
        draw.polygon(_broom_leaf_poly(b, t, w - 0.42), fill=ll)
        dx, dy = t[0] - b[0], t[1] - b[1]
        draw.line([p(b[0] + dx * 0.12, b[1] + dy * 0.12), p(b[0] + dx * 0.82, b[1] + dy * 0.82)],
                  fill=lh, width=int(0.24 * 32))

    small = im.resize((N, N), Image.Resampling.BOX)
    src = small.load()
    out = new_img()
    op = out.load()
    for y in range(N):
        for x in range(N):
            r, g, b, a = src[x, y]
            if a > 80:
                op[x, y] = (r, g, b, 255)

    def put_px(x, y, col):
        if 0 <= x < N and 0 <= y < N:
            op[x, y] = (*rgb(col), 255)

    def line(x0, y0, x1, y1, col):
        steps = max(abs(x1 - x0), abs(y1 - y0), 1)
        for i in range(steps + 1):
            t = i / steps
            put_px(round(x0 + (x1 - x0) * t), round(y0 + (y1 - y0) * t), col)

    for x0, y0, x1, y1, col in [
        (4, 12, 0, 15, sm),
        (5, 12, 2, 15, sd),
        (5, 11, 4, 15, sm),
        (6, 11, 6, 14, sm),
    ]:
        line(x0, y0, x1, y1, col)

    bx0, by0 = 2.4, 9.2
    for i in range(0, 7):
        for s in range(2):
            col = th if (i + s) % 2 == 0 else td
            if i == 0 or i == 6:
                col = td
            put_px(round(bx0 + i) + s, round(by0 + i) - s, col)
    for i in range(0, 7):
        for s in (-1, 2):
            x, y = round(bx0 + i) + s, round(by0 + i) - s
            if 0 <= x < N and 0 <= y < N and op[x, y][3] == 0:
                put_px(x, y, sd)

    occ = {(x, y) for y in range(N) for x in range(N) if op[x, y][3] > 0}
    res = out.copy()
    rp = res.load()
    for x, y in occ:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if 0 <= nx < N and 0 <= ny < N and (nx, ny) not in occ:
                rp[nx, ny] = oc
    return res


def tex_broom_oak():
    return _draw_broom((0x2F5A1E, 0x4E8A32, 0x78B84A, 0xB8E070, 0x5E3A1E, 0x8A5A30, 0xC79A54, 0xF0D28A, 0x2B1D12))


def tex_broom_birch():
    return _draw_broom((0x4E6A1E, 0x7E9A2E, 0xACCA4A, 0xE6F080, 0x6E4A24, 0xB08A5A, 0xD9B36C, 0xF4DE9A, 0x2B1D12))


def tex_broom_juniper():
    return _draw_broom((0x184A42, 0x2E7A68, 0x4FA890, 0x9AE0C8, 0x4E3A22, 0x7A5A32, 0xB08A54, 0xE8C67E, 0x1F1610))


def tex_okurok():
    """Окурок: смятый фильтр и пепел."""
    return art([
        "................",
        "................",
        "....oooooooo....",
        "...oBBBBBBBBo...",
        "..oBWWWWBBBBFo..",
        "..oBWWWWBBBBFo..",
        "..oBBBBBBBBBFo..",
        "..oKKKKKKKKKoo..",
        "...oooooooooo...",
        "................",
        "................",
    ], {"o": 0x1E1714, "B": 0xC99B6A, "W": 0xF2EFE6, "F": 0xE0903A, "K": 0x5A5854})


def tex_mouthpiece():
    """Мундштук для кальяна: стеклянный наконечник с медным колечком."""
    return art([
        ".....oooooo.....",
        "....oWWWWWWo....",
        "...oWLLLLLLo....",
        "...oWLCCCCLo....",
        "...oWLCooCLo....",
        "...oWLCooCLo....",
        "...oWLLCCLLo....",
        "...oWLCCCCLo....",
        "....oWCCCCo.....",
        ".....oWWWWo.....",
        ".....oCCCCo.....",
        ".....oCCCCo.....",
        ".....oCCCCo.....",
        "......oooo......",
    ], {"o": 0x1E1714, "W": 0xE6F0F4, "L": 0xF2C97A, "C": 0xC9973A})


def tex_cigarette():
    im = new_img()
    stamp_line(im, 3, 12, 6, 9, rgba(0xD99A4A), 2)
    stamp_line(im, 6, 9, 12, 3, rgba(0xF2EFE6), 2)
    put(im, 11, 4, rgba(0xF2EFE6))
    put(im, 2, 13, rgba(0xE0602A))
    put(im, 2, 12, rgba(0xC23A1A))
    put(im, 1, 14, rgba(0xE6E6E6, 130))
    put(im, 1, 13, rgba(0xE6E6E6, 90))
    put(im, 2, 15, rgba(0xE6E6E6, 70))
    return outlined(im)


def tex_joint():
    im = new_img()
    stamp_line(im, 3, 12, 11, 4, rgba(0xC9B37A), 2)
    # вкрапления травы
    for x, y in [(5, 10), (7, 9), (8, 7), (10, 6), (6, 12), (10, 3)]:
        put(im, x, y, rgba(0x6F9A3A))
    put(im, 2, 13, rgba(0xE0602A))
    put(im, 2, 12, rgba(0xC23A1A))
    put(im, 12, 3, rgba(0x8A6A3A))
    put(im, 13, 2, rgba(0x8A6A3A))
    put(im, 13, 1, rgba(0xB49ADE, 120))
    put(im, 14, 0, rgba(0xB49ADE, 80))
    return outlined(im)


def tex_cigar():
    im = new_img()
    # скрученные листья: толстая коричневая сигара по диагонали
    stamp_line(im, 3, 12, 11, 4, rgba(0x8A4A26), 3)
    stamp_line(im, 4, 12, 11, 5, rgba(0xC07A3A), 2)
    for x, y in ((6, 10), (8, 8), (10, 6)):
        put(im, x, y, rgba(0x6B3418))
    # кольцо-бант у головки
    put(im, 10, 4, rgba(0x6B2A1A))
    put(im, 11, 5, rgba(0x6B2A1A))
    # тлеющий кончик, пепел и дым
    put(im, 2, 13, rgba(0xE0602A))
    put(im, 1, 14, rgba(0xC23A1A))
    put(im, 2, 12, rgba(0x3A2A24))
    put(im, 3, 11, rgba(0x6B6B6B))
    put(im, 1, 12, rgba(0xE6E6E6, 130))
    put(im, 0, 13, rgba(0xE6E6E6, 90))
    put(im, 0, 11, rgba(0xE6E6E6, 70))
    return outlined(im)


def tex_must():
    return draw_bottle("jar", 0xD9C48A, foam=False, label=False, bubbles=True, cover_cloth=True)


def tex_braga():
    return draw_bottle("jar", 0x8A7A55, foam=False, label=False, bubbles=True)


def tex_vinegar():
    return draw_bottle("wine", 0xB8C4A0, cap_color=0x6B5A44, foam=False, label=True)


# ----------------------------------------------------------------------------- напитки

def parse_drinks():
    src = (ROOT / "src" / "main" / "java" / "ru" / "khmel" / "Drinks.java").read_text(encoding="utf-8")
    pattern = re.compile(r'add(?P<hot>Hot)?\("([a-z0-9_]+)",\s*"[^"]+",\s*(?:Category\.(?P<cat>[A-Z]+),\s*)?0x([0-9A-Fa-f]{6})')
    out = []
    for m in pattern.finditer(src):
        cat = "HOT" if m.group("hot") else m.group("cat")
        if cat is None:
            continue
        out.append((m.group(2), cat, int(m.group(4), 16)))
    if len(out) < 33:
        raise RuntimeError(f"распознано только {len(out)} напитков из Drinks.java")
    return out


def draw_drink(drink_id, category, color):
    if category == "SOFT":
        return draw_bottle("jar", color, cap_color=0x8FA8C8, foam=False, label=True)
    if category == "HOT":
        accent = {"glintwein": 0xB22222, "punch": 0xE07030, "grog": 0xC26A2A}.get(drink_id, 0xC26A2A)
        return draw_mug(color, accent)
    if category == "BEER":
        return draw_bottle("beer", color, cap_color=0xE0B43C, foam=True)
    if category == "CIDER":
        cap = {"cider_apple": 0xC9862A, "cider_berry": 0xB03050, "cider_honey": 0xE0A83C, "cider_glow": 0x7FBF3A}.get(drink_id, 0xC9862A)
        return draw_bottle("beer", color, cap_color=cap, foam=True)
    if category == "WINE":
        return draw_bottle("wine", color, foam=False, label=True)
    if category == "SPIRIT":
        return draw_bottle("spirit", color, foam=False, label=True)
    if category == "LIQUEUR":
        return draw_bottle("liqueur", color, foam=False, label=True)
    raise ValueError(category)


def tex_guide_book():
    """Подарочный том в зелёном переплёте с золотым хмелем и красной закладкой."""
    return art([
        "................",
        "....oooooooo....",
        "..ooYYYYYYYYoo..",
        ".oYYggggggggYYo.",
        ".oYlgggggggggyo.",
        ".oYgggggyygggyo.",
        ".oYggggyYyyggyo.",
        ".oYggggyyYyggyo.",
        ".oYgggggyYgggyo.",
        ".oYgggggyygggyo.",
        ".oYggggggggggpo.",
        ".oYggggggggggqo.",
        ".oyddddddddddso.",
        "..ooyyyyyyyyoo..",
        "....oooRRooo....",
        ".......Rr.......",
    ], {
        "o": 0x1E1714, "d": 0x173F35, "g": 0x256A52, "l": 0x3E9470,
        "y": 0xE0AE48, "Y": 0xFFE08A, "p": 0xEAD8AC, "q": 0xFFF4D2,
        "s": 0xBFA878, "R": 0xC2343C, "r": 0x7A1F2A,
    })


def frame(w, h):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))


def fput(im, x, y, color):
    if 0 <= x < im.width and 0 <= y < im.height:
        im.putpixel((x, y), rgba(color) if isinstance(color, int) else color)


def frect(im, x0, y0, x1, y1, color):
    for y in range(max(0, y0), min(im.height - 1, y1) + 1):
        for x in range(max(0, x0), min(im.width - 1, x1) + 1):
            fput(im, x, y, color)


def fmask(im, mask, color):
    for x, y in mask:
        fput(im, x, y, color)


def boundary_of(mask):
    out = set()
    for x, y in mask:
        if any((x + dx, y + dy) not in mask for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            out.add((x, y))
    return out


def chamfer_mask(x0, y0, x1, y1, cut):
    out = set()
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            dx = min(x - x0, x1 - x)
            dy = min(y - y0, y1 - y)
            if dx + dy >= cut:
                out.add((x, y))
    return out


COVER_LIGHT = (255, 250, 232, 255)
COVER_FOAM = (242, 226, 188, 255)
COVER_FOAM_SH = (202, 174, 126, 255)
COVER_GOLD = (224, 176, 78, 255)
COVER_GOLD_HI = (255, 226, 134, 255)
COVER_GOLD_SH = (150, 96, 36, 255)
COVER_GREEN = (38, 100, 76, 255)
COVER_GREEN_DK = (24, 66, 52, 255)
COVER_OUTLINE = (24, 16, 13, 255)
COVER_PAGE = (248, 234, 196, 255)
COVER_PAGE_HI = (255, 248, 224, 255)
COVER_PAGE_SH = (206, 180, 132, 255)
COVER_INK = (124, 88, 56, 255)


def draw_cover_mug(im):
    # ручка
    for y in range(18, 28):
        for x in range(9, 14):
            inner = 11 <= x <= 13 and 20 <= y <= 25
            if inner:
                continue
            fput(im, x, y, COVER_OUTLINE)
    for y in range(19, 27):
        for x in range(10, 13):
            inner = 11 <= x <= 13 and 20 <= y <= 25
            if not inner:
                fput(im, x, y, (188, 128, 48) if x <= 11 else (150, 96, 34))
    # корпус
    frect(im, 14, 15, 28, 28, COVER_OUTLINE)
    frect(im, 15, 16, 27, 27, (200, 132, 38))
    # стекло и пиво
    frect(im, 15, 19, 27, 27, (208, 140, 42))
    frect(im, 15, 16, 27, 18, (226, 238, 242))
    frect(im, 16, 20, 17, 26, (248, 200, 96))
    frect(im, 18, 22, 18, 26, (238, 178, 72))
    frect(im, 25, 19, 27, 27, (164, 98, 28))
    frect(im, 26, 26, 27, 27, (124, 70, 22))
    for x, y in ((21, 23), (23, 25), (20, 26), (24, 21)):
        fput(im, x, y, (255, 224, 142))
    # пенная шапка
    for x0, x1, y in ((19, 23, 12), (17, 25, 13), (15, 27, 14), (15, 27, 15), (15, 27, 16), (15, 27, 17)):
        for x in range(x0, x1 + 1):
            fput(im, x, y, COVER_FOAM)
    for x in range(19, 24):
        fput(im, x, 11, COVER_LIGHT if 20 <= x <= 22 else COVER_FOAM)
    for x in range(17, 26):
        fput(im, x, 12, COVER_LIGHT if 18 <= x <= 21 else COVER_FOAM)
    for x in range(15, 28):
        fput(im, x, 13, COVER_LIGHT if 19 <= x <= 23 else COVER_FOAM)
    for y in range(13, 17):
        fput(im, 14, y, COVER_FOAM_SH)
        fput(im, 28, y, COVER_FOAM_SH)
    fput(im, 16, 15, COVER_FOAM)
    fput(im, 16, 16, COVER_FOAM)
    fput(im, 27, 15, COVER_FOAM)
    fput(im, 27, 16, COVER_FOAM_SH)
    fput(im, 27, 17, COVER_FOAM_SH)
    fput(im, 26, 18, COVER_FOAM)
    fput(im, 15, 18, COVER_FOAM_SH)
    # контур пены сверху
    for x in range(19, 24):
        fput(im, x, 10, COVER_OUTLINE)
    fput(im, 17, 11, COVER_OUTLINE)
    fput(im, 25, 11, COVER_OUTLINE)
    fput(im, 16, 12, COVER_OUTLINE)
    fput(im, 28, 12, COVER_OUTLINE)
    fput(im, 14, 13, COVER_OUTLINE)
    fput(im, 29, 13, COVER_OUTLINE)


def draw_cover_glass(im):
    # бокал: чаша, вино, ножка, основание
    half = {10: 7, 11: 8, 12: 8, 13: 8, 14: 7, 15: 7, 16: 6, 17: 5, 18: 4, 19: 3, 20: 2}
    bowl = {(x, y) for y, hw in half.items() for x in range(91 - hw, 91 + hw + 1)}
    for x, y in boundary_of(bowl):
        fput(im, x, y, COVER_OUTLINE)
    for x, y in bowl:
        if (x, y) in boundary_of(bowl):
            continue
        if y <= 12:
            fput(im, x, y, (214, 232, 240))
        elif y == 13:
            fput(im, x, y, (226, 88, 98))
        else:
            fput(im, x, y, (152, 30, 56) if x >= 90 else (184, 48, 70))
    for x, y in ((87, 17), (88, 18), (89, 19), (86, 15), (87, 16)):
        fput(im, x, y, (226, 98, 108))
    for x, y in ((96, 18), (95, 19), (97, 16), (98, 14)):
        fput(im, x, y, (102, 18, 38))
    # верхний обод
    for x in range(83, 100):
        fput(im, x, 10, COVER_OUTLINE)
    for x in range(84, 99):
        fput(im, x, 9, COVER_OUTLINE if x in (84, 98) else (226, 240, 246))
    # ножка
    frect(im, 89, 21, 89, 26, COVER_OUTLINE)
    frect(im, 93, 21, 93, 26, COVER_OUTLINE)
    frect(im, 90, 21, 92, 25, (204, 224, 234))
    frect(im, 90, 21, 90, 25, (240, 248, 250))
    # основание
    frect(im, 85, 26, 97, 27, COVER_OUTLINE)
    frect(im, 86, 26, 96, 26, (222, 236, 242))
    frect(im, 86, 27, 96, 27, (160, 188, 204))
    fput(im, 84, 27, COVER_OUTLINE)
    fput(im, 98, 27, COVER_OUTLINE)
    fput(im, 85, 28, COVER_OUTLINE)
    fput(im, 97, 28, COVER_OUTLINE)


def draw_cover_book(im):
    # обложка
    frect(im, 36, 15, 75, 28, COVER_OUTLINE)
    frect(im, 37, 16, 74, 27, COVER_GREEN_DK)
    frect(im, 39, 17, 72, 25, COVER_GREEN)
    for x in range(40, 72):
        fput(im, x, 26, COVER_GOLD if 44 <= x <= 67 else COVER_GOLD_SH)
    for x in (37, 74):
        for y in range(17, 26):
            fput(im, x, y, COVER_GOLD_SH)
    for x, y in ((39, 17), (72, 17), (39, 25), (72, 25)):
        fput(im, x, y, COVER_GOLD)
    # страницы: ступенчатые края
    for y, (lx0, lx1, rx0, rx1) in {
        12: (43, 54, 58, 69),
        13: (41, 54, 58, 71),
        14: (40, 54, 58, 72),
        15: (39, 54, 58, 73),
        16: (39, 54, 58, 73),
        17: (39, 54, 58, 73),
        18: (39, 54, 58, 73),
        19: (39, 54, 58, 73),
        20: (39, 54, 58, 73),
        21: (39, 54, 58, 73),
        22: (40, 54, 58, 72),
        23: (41, 54, 58, 71),
        24: (43, 54, 58, 69),
    }.items():
        frect(im, lx0, y, lx1, y, COVER_PAGE)
        frect(im, rx0, y, rx1, y, COVER_PAGE)
    # блики и тени страниц
    for x in range(45, 54):
        fput(im, x, 12, COVER_PAGE_HI)
    for x in range(59, 69):
        fput(im, x, 12, COVER_PAGE_HI)
    for y in range(13, 23):
        fput(im, 54, y, COVER_PAGE_SH)
        fput(im, 58, y, COVER_PAGE_SH)
        fput(im, 39, y, COVER_PAGE_SH)
        fput(im, 73, y, COVER_PAGE_SH)
    for x in range(43, 54):
        fput(im, x, 24, COVER_PAGE_SH)
    for x in range(59, 70):
        fput(im, x, 24, COVER_PAGE_SH)
    # корешок
    for y in range(12, 25):
        fput(im, 55, y, COVER_OUTLINE if y in (12, 24) else (92, 58, 38))
        fput(im, 56, y, COVER_GOLD_SH if 14 <= y <= 22 else (64, 40, 28))
        fput(im, 57, y, COVER_OUTLINE if y in (12, 24) else (74, 46, 32))
    # хмель на левой странице
    for x, y, c in (
        (46, 14, COVER_GOLD_HI), (45, 15, COVER_GOLD), (46, 15, COVER_GOLD_HI), (47, 15, COVER_GOLD),
        (44, 16, COVER_GOLD), (45, 16, COVER_GOLD_HI), (46, 16, COVER_GOLD), (47, 16, COVER_GOLD_HI), (48, 16, COVER_GOLD),
        (44, 17, COVER_GOLD), (45, 17, COVER_GOLD), (46, 17, COVER_GOLD_HI), (47, 17, COVER_GOLD), (48, 17, COVER_GOLD),
        (45, 18, COVER_GOLD), (46, 18, COVER_GOLD_HI), (47, 18, COVER_GOLD),
        (46, 19, COVER_GOLD), (43, 17, (86, 154, 96)), (49, 17, (86, 154, 96)),
        (42, 16, (112, 178, 106)), (50, 16, (112, 178, 106)),
        (42, 20, COVER_INK), (44, 20, COVER_INK), (46, 20, COVER_INK), (48, 20, COVER_INK), (50, 20, COVER_INK),
        (43, 22, COVER_INK), (45, 22, COVER_INK), (47, 22, COVER_INK), (49, 22, COVER_INK),
    ):
        fput(im, x, y, c)
    # строки на правой странице
    for x in range(60, 71):
        fput(im, x, 14, COVER_GOLD_SH)
    for y, x0, x1 in ((16, 60, 70), (18, 60, 67), (20, 60, 70), (22, 61, 69)):
        for x in range(x0, x1 + 1):
            fput(im, x, y, COVER_INK)
    # красная закладка на правой странице
    for y in range(12, 17):
        fput(im, 70, y, (190, 50, 56))
        fput(im, 71, y, (132, 30, 40))


def draw_cover_leaves(im):
    # зелёные листья и золотые искры вокруг книги
    for bx, by, mirror in ((34, 9, False), (78, 9, True)):
        sign = -1 if mirror else 1
        leaves = [(0, 0), (1, -1), (2, -1), (3, -2), (1, 1), (2, 2), (3, 2), (4, 1), (2, 0), (1, 0)]
        for dx, dy in leaves:
            x = bx + sign * dx
            y = by + dy
            c = (72, 146, 92) if (dx + dy) % 2 == 0 else (112, 178, 106)
            if dx in (0, 1) and dy in (-1, 0):
                c = (44, 108, 74)
            fput(im, x, y, c)
        fput(im, bx + sign * 2, by + 1, (255, 220, 128))
    for x, y in ((31, 7), (80, 7), (55, 8), (48, 7), (63, 7)):
        fput(im, x, y, COVER_GOLD_HI)
        fput(im, x - 1, y, COVER_GOLD)
        fput(im, x + 1, y, COVER_GOLD)
        fput(im, x, y - 1, COVER_GOLD)
        fput(im, x, y + 1, COVER_GOLD)


def make_cover_banner():
    """Заглавная иллюстрация 112x38 для первой страницы книги."""
    im = frame(112, 38)
    outer = chamfer_mask(0, 0, 111, 37, 4)
    mid = chamfer_mask(2, 2, 109, 35, 3)
    panel = chamfer_mask(4, 4, 107, 33, 3)
    # рамка
    out_b = boundary_of(outer)
    for x, y in outer:
        if (x, y) in out_b:
            fput(im, x, y, COVER_OUTLINE)
        elif (x, y) not in mid:
            fput(im, x, y, COVER_GOLD_SH if (x + y) % 5 else (96, 60, 34))
    mid_b = boundary_of(mid)
    panel_inner = chamfer_mask(6, 6, 105, 31, 2)
    for x, y in mid:
        if (x, y) not in panel:
            fput(im, x, y, COVER_GOLD if (x, y) in mid_b else (120, 78, 38))
    # фон-панель: деревянная стена таверны
    for x, y in panel_inner:
        if y < 28:
            c = (56, 35, 24) if y % 7 not in (0, 1) else ((42, 26, 19) if y % 7 == 0 else (70, 44, 29))
            if x in (6, 105):
                c = (32, 20, 16)
            fput(im, x, y, c)
    # полка
    for x, y in panel_inner:
        if 28 <= y <= 31:
            c = (118, 74, 42) if y == 28 else ((86, 54, 32) if y == 29 else ((66, 40, 26) if y == 30 else (40, 24, 18)))
            fput(im, x, y, c)
    for x, y in ((8, 8), (103, 8), (8, 30), (103, 30), (56, 5)):
        fput(im, x, y, COVER_GOLD_HI)
        fput(im, x + 1, y, COVER_GOLD_SH)
    # тени на полке под предметами
    for x in range(15, 28):
        fput(im, x, 28, (58, 34, 22))
    for x in range(38, 75):
        fput(im, x, 28, (52, 31, 21))
    for x in range(86, 97):
        fput(im, x, 28, (58, 34, 22))
    draw_cover_leaves(im)
    draw_cover_mug(im)
    draw_cover_book(im)
    draw_cover_glass(im)
    return im


def make_ornament():
    """Золотой растительный орнамент 112x8 (рисуется на всю ширину страницы)."""
    im = frame(112, 8)
    gold = COVER_GOLD
    hi = COVER_GOLD_HI
    sh = COVER_GOLD_SH
    green = (86, 154, 96)
    # центральный ромб с хмелем
    for i, xs in enumerate(({56}, {55, 57}, {54, 58}, {53, 59}, {54, 58}, {55, 57}, {56})):
        y = i
        for x in xs:
            fput(im, x, y, hi if (x, y) in ((56, 0), (56, 6)) else gold)
    for x, y in ((52, 3), (60, 3), (56, 2), (56, 4)):
        fput(im, x, y, green)
    # линии влево и вправо с листочками
    for x in range(8, 52):
        fput(im, x, 4, gold)
        if x % 6 in (1, 2):
            fput(im, x, 3, hi)
        if x in (16, 28, 40):
            fput(im, x, 3, green)
            fput(im, x + 1, 2, green)
            fput(im, x - 1, 2, green)
    for x in range(61, 104):
        fput(im, x, 4, gold)
        if x % 6 in (1, 2):
            fput(im, x, 3, hi)
        if x in (72, 84, 96):
            fput(im, x, 3, green)
            fput(im, x + 1, 2, green)
            fput(im, x - 1, 2, green)
    for x, y, c in ((4, 4, sh), (5, 3, hi), (6, 4, gold), (7, 3, hi), (8, 4, gold),
                    (106, 4, sh), (105, 3, hi), (104, 4, gold), (103, 3, hi), (102, 4, gold)):
        fput(im, x, y, c)
    return im


def icon_barrel():
    return art([
        "................",
        "....oooooooo....",
        "...oBBBBBBBBo...",
        "..obBBllllBBbo..",
        "..obBBBBBBBBbo..",
        ".obbllllllllbbo.",
        ".obBBBBBBBBBBbo.",
        ".oooooooooooooo.",
        ".oyYYYYYYYYYYyo.",
        ".oooooooooooooo.",
        ".obBBBBBBBBBBbo.",
        ".obbBBBBBBBBbbo.",
        "..obBBBBBBBBbo..",
        "..obbbbbbbbbbo..",
        "...oobbbbbboo...",
        ".....oooooo.....",
    ], {"o": 0x1E1714, "b": 0x5A3620, "B": 0x8A5630, "l": 0xB87840,
        "y": 0xD9A24A, "Y": 0xF5CF78})


def icon_tap():
    return art([
        "................",
        ".....oooooo.....",
        "....oyYYYYyo....",
        "....oyYooYyo....",
        "....oyYooYyo....",
        "....oyyyyyyo....",
        ".....oyyyyo.....",
        ".ooooooyyooooo..",
        "oyYYYYYYYYYYYYo.",
        "oyyyyyyyyyyyyyo.",
        "oooooyyyyyyoooo.",
        ".....oyyyyo.....",
        ".....oyyyyo.....",
        ".....oyyyyo.....",
        "......oyyo......",
        ".......oo.......",
    ], {"o": 0x1E1714, "y": 0xC98E3A, "Y": 0xFFE08A})


def icon_cauldron():
    return art([
        ".....w..w..w....",
        "....w..w..w.....",
        "................",
        "..oooooooooooo..",
        ".oBBBBBBBBBBBBo.",
        ".obggllgglgggbo.",
        ".obglYggglYggbo.",
        "..obggllggggbo..",
        "...oBBBBBBBBo...",
        "....oooooooo....",
        ".....c.c.c......",
        "....cYcYcYc.....",
        "...cYccYccYc....",
        "....c.c.c.c.....",
        "................",
        "................",
    ], {"o": 0x1E1714, "B": 0x52505A, "b": 0x34323A, "g": 0x62A454,
        "l": 0xAAD86E, "Y": 0xFFE08A, "c": 0xEB6E26, "w": (224, 224, 228, 170)})


def icon_climate():
    return art([
        "............y...",
        ".....oo.....y...",
        "....oWWo...yYy..",
        "....oWwo.y.yYy.y",
        "....oWwo..yYYYy.",
        "....oRro...yYy..",
        "....oRro..y.y.y.",
        "....oRro....y...",
        "....oRro....y...",
        "...ooRroo.......",
        "..oRRRRRRo......",
        "..oRrRRrRo......",
        "..oRrRRrRo......",
        "...oRRRRo.......",
        "....oooo........",
        "................",
    ], {"o": 0x1E1714, "W": 0xE6F0F4, "w": 0xB8CCD6, "R": 0xD8423A,
        "r": 0xF58A72, "y": 0xC98E3A, "Y": 0xFFE08A})


def icon_quality():
    return art([
        ".......yY.......",
        ".......YY.......",
        "......yYYy......",
        "......yYYy......",
        ".....yYYYYy.....",
        ".y...yYYYYy...y.",
        "yYy.yYYYYYYy.yYy",
        "yYYyYYYYYYYYyYYy",
        ".yYYYYYYYYYYYYy.",
        "..yYYYYYYYYYYy..",
        "...yYYYYYYYYy...",
        "....yYYYYYYy....",
        "....yYYooYYy....",
        "....yYo..oYy....",
        "....oo....oo....",
        "................",
    ], {"y": 0xD9A23A, "Y": 0xFFE07A, "o": 0x8A5A24})


def icon_scroll():
    return art([
        "................",
        "..oooooooooooo..",
        ".oQQQQQQQQQQQQo.",
        ".oQPPPPPPPPPPQo.",
        ".oPPoooooooooPo.",
        ".oPPrrrrrrrrlPo.",
        ".oPPlrrrrrrrlPo.",
        ".oPPoooooooooPo.",
        ".oPPrrrrrrrrlPo.",
        ".oPPlrrrrllllPo.",
        ".oPPoooooooooPo.",
        ".oPPrrrrrrrrlPo.",
        ".oQPPPPPPPPPPQo.",
        ".oQQQQQQQQQQQQo.",
        "..oooooooooooo..",
        "................",
    ], {"o": 0x1E1714, "P": 0xF2E2B8, "Q": 0xFFF6DA, "l": 0xB98B52, "r": 0x9A4A32})


def guide_glyphs(textures: dict[str, Image.Image]):
    """Глифы шрифта khmel:guide: (символ, картинка, height, ascent)."""
    glyphs: list[tuple[str, Image.Image, int, int]] = []
    glyphs.append(("\uE000", make_cover_banner(), 38, 38))
    categories = {
        "\uE001": "drink_lager", "\uE002": "drink_cider_apple", "\uE003": "drink_wine_red",
        "\uE004": "drink_whisky", "\uE005": "drink_liqueur_berry", "\uE006": "drink_glintwein",
    }
    for ch, texture_id in categories.items():
        glyphs.append((ch, textures[texture_id], 16, 14))
    info = [
        ("\uE007", textures["guide_book"]),
        ("\uE008", icon_barrel()),
        ("\uE009", icon_tap()),
        ("\uE00A", icon_cauldron()),
        ("\uE00B", icon_climate()),
        ("\uE00C", icon_quality()),
        ("\uE00D", textures["hops"]),
        ("\uE00E", textures["hookah_tobacco"]),
        ("\uE00F", icon_scroll()),
    ]
    for ch, src in info:
        glyphs.append((ch, src, 16, 14))
    glyphs.append(("\uE010", make_ornament(), 8, 7))
    return glyphs


# ----------------------------------------------------------------------------- 3D-модель поставленного кальяна

HOOKAH_PLACED = {
    "empty": (0xCFE2E6, 0x9A553A),
    "tobacco": (0xC58A3A, 0xB5651D), "mint": (0x4FC2A0, 0x63C9A8), "berry": (0xC0407A, 0xC75B8C),
    "honey": (0xE0A828, 0xE7B84A), "apple": (0xE0C24A, 0xE8D070), "choco": (0x6B3F2A, 0x8A5A3A),
    "glow": (0x9BE36B, 0xB8F07A), "juniper": (0x3F9A8A, 0x7FD0C0),
    "grape": (0x7A2E6E, 0xB85A9A), "melon": (0xF08A5A, 0xF2A06A),
}

HOOKAH_DYE_COLORS = {
    "white": 0xF9FFFE, "orange": 0xF9801D, "magenta": 0xC74EBD, "light_blue": 0x3AB3DA,
    "yellow": 0xFED83D, "lime": 0x80C71F, "pink": 0xF38BAA, "gray": 0x474F52,
    "light_gray": 0x9D9D97, "cyan": 0x169C9C, "purple": 0x8932B8, "blue": 0x3C44AA,
    "brown": 0x835432, "green": 0x5E7C16, "red": 0xB02E26, "black": 0x1D1D21,
}

ATLAS_SIZE = 64
# области в пикселях 64x64: (x0, y0, x1, y1)
ATLAS = {
    "water": (0, 0, 24, 24),
    "glass": (24, 0, 40, 16),
    "brass": (40, 0, 64, 16),
    "brass_dark": (0, 24, 20, 36),
    "bowl": (20, 24, 40, 36),
    "foil": (24, 36, 44, 48),
    "coal": (40, 16, 64, 32),
    "hose": (0, 36, 24, 48),
}


def atlas_uv(region: str):
    x0, y0, x1, y1 = ATLAS[region]
    return [x0 / 4.0, y0 / 4.0, x1 / 4.0, y1 / 4.0]


def _fill(im: Image.Image, x0, y0, x1, y1, color):
    for y in range(y0, y1):
        for x in range(x0, x1):
            im.putpixel((x, y), rgba(color))


def _vgrad(im: Image.Image, x0, y0, x1, y1, top, bottom):
    h = max(1, y1 - y0 - 1)
    for y in range(y0, y1):
        c = mix(top, bottom, (y - y0) / h)
        for x in range(x0, x1):
            im.putpixel((x, y), c)


def hookah_atlas(water_hex: int, bowl_hex: int, hot: bool = True) -> Image.Image:
    """Детальный атлас 64×64: стекло с водой, латунь, чаша, фольга, угли, шланг."""
    im = Image.new("RGBA", (ATLAS_SIZE, ATLAS_SIZE), (0, 0, 0, 0))

    # вода в колбе
    x0, y0, x1, y1 = ATLAS["water"]
    _vgrad(im, x0, y0, x1, y1, lighten(water_hex, 0.25), darken(water_hex, 0.35))
    for x in range(x0 + 1, x1 - 1):
        wave = 4 + (1 if (x // 3) % 2 == 0 else 0)
        im.putpixel((x, y0 + wave), lighten(water_hex, 0.55))
        im.putpixel((x, y0 + wave + 1), lighten(water_hex, 0.35))
    for y in range(y0 + 2, y1 - 2):
        im.putpixel((x0 + 3, y), lighten(water_hex, 0.65))
        im.putpixel((x0 + 4, y), lighten(water_hex, 0.45))
    for bx, by in ((16, 10), (18, 15), (9, 16), (14, 20), (19, 8)):
        im.putpixel((x0 + bx, y0 + by), lighten(water_hex, 0.6))
        im.putpixel((x0 + bx + 1, y0 + by), lighten(water_hex, 0.45))
        im.putpixel((x0 + bx, y0 + by + 1), lighten(water_hex, 0.45))
    for y in range(y0, y1):
        im.putpixel((x0, y), darken(water_hex, 0.55))
        im.putpixel((x1 - 1, y), darken(water_hex, 0.5))
    _fill(im, x0, y1 - 2, x1, y1, darken(water_hex, 0.5))

    # стекло
    x0, y0, x1, y1 = ATLAS["glass"]
    _vgrad(im, x0, y0, x1, y1, 0xE8F4F7, 0xAFC6CF)
    for i in range(11):
        im.putpixel((x0 + 2 + i, y0 + 1 + i), 0xFFFFFF)
        if i < 9:
            im.putpixel((x0 + 3 + i, y0 + 1 + i), 0xDDF0F4)
    for y in range(y0, y1):
        im.putpixel((x0, y), 0x8FAAB5)
        im.putpixel((x1 - 1, y), 0x8FAAB5)

    # латунь
    x0, y0, x1, y1 = ATLAS["brass"]
    _vgrad(im, x0, y0, x1, y1, 0xE8BC62, 0x8A6324)
    _fill(im, x0, y0 + 3, x1, y0 + 4, 0x9A7030)
    _fill(im, x0, y1 - 4, x1, y1 - 3, 0x6E4C1C)
    _fill(im, x0 + 1, y0, x0 + 4, y1, 0xF2D182)
    for x in range(x0 + 5, x1 - 2, 5):
        im.putpixel((x, y0 + 7), 0x5E4218)
        im.putpixel((x, y0 + 8), 0xF6DE9A)

    # тёмная латунь
    x0, y0, x1, y1 = ATLAS["brass_dark"]
    _vgrad(im, x0, y0, x1, y1, 0xB08036, 0x4E3414)
    _fill(im, x0, y0, x1, y0 + 1, 0xD9AC54)
    _fill(im, x0, y1 - 2, x1, y1, 0x3A260E)
    for x in range(x0 + 3, x1, 6):
        for y in range(y0 + 2, y1 - 2):
            im.putpixel((x, y), darken(0x8A6324, 0.4))

    # чаша (глина + оттенок вкуса)
    x0, y0, x1, y1 = ATLAS["bowl"]
    clay = mix(0x9A553A, bowl_hex, 0.45)
    _vgrad(im, x0, y0, x1, y1, lighten(clay, 0.2), darken(clay, 0.35))
    _fill(im, x0, y0, x1, y0 + 2, darken(clay, 0.45))
    for i in range(0, 20, 3):
        im.putpixel((x0 + 2 + i, y0 + 5 + (i % 4)), darken(clay, 0.3))
        im.putpixel((x0 + 4 + i, y0 + 8 + (i % 3)), lighten(clay, 0.25))
    for y in range(y0, y1):
        im.putpixel((x0, y), darken(clay, 0.5))
        im.putpixel((x1 - 1, y), darken(clay, 0.55))

    # фольга
    x0, y0, x1, y1 = ATLAS["foil"]
    _fill(im, x0, y0, x1, y1, 0xB8BEC8)
    for y in range(y0, y1):
        for x in range(x0, x1):
            v = ((x * 7 + y * 13 + (x ^ y) * 3) % 7)
            if v == 0:
                im.putpixel((x, y), (226, 232, 240, 255))
            elif v == 1:
                im.putpixel((x, y), (144, 150, 160, 255))
    _fill(im, x0, y1 - 2, x1, y1, 0x808694)

    # угли: горячие (раскалённые) или остывшие
    x0, y0, x1, y1 = ATLAS["coal"]
    if hot:
        _fill(im, x0, y0, x1, y1, 0x221814)
        for y in range(y0, y1):
            for x in range(x0, x1):
                v = (x * 11 + y * 17) % 19
                if v in (0, 1):
                    im.putpixel((x, y), (255, 140, 40, 255))
                elif v == 2:
                    im.putpixel((x, y), (200, 70, 20, 255))
                elif v == 3:
                    im.putpixel((x, y), (90, 36, 20, 255))
        for cx in (x0 + 6, x0 + 15, x0 + 20):
            for cy in (y0 + 5, y1 - 7):
                im.putpixel((cx, cy), (255, 190, 70, 255))
                im.putpixel((cx + 1, cy), (240, 110, 30, 255))
                im.putpixel((cx, cy + 1), (220, 80, 20, 255))
    else:
        _fill(im, x0, y0, x1, y1, 0x3A3836)
        for y in range(y0, y1):
            for x in range(x0, x1):
                v = (x * 11 + y * 17) % 17
                if v == 0:
                    im.putpixel((x, y), (78, 76, 74, 255))
                elif v == 1:
                    im.putpixel((x, y), (48, 46, 44, 255))
                elif v == 2:
                    im.putpixel((x, y), (104, 100, 96, 255))
        _fill(im, x0, y0, x1, y0 + 2, 0x6B6864)

    # шланг (бархат с рёбрами)
    x0, y0, x1, y1 = ATLAS["hose"]
    _vgrad(im, x0, y0, x1, y1, 0x8A3542, 0x4E1C25)
    for x in range(x0, x1):
        if (x - x0) % 3 == 0:
            for y in range(y0, y1):
                im.putpixel((x, y), (74, 26, 34, 255))
        elif (x - x0) % 3 == 1:
            for y in range(y0 + 2, y1 - 2):
                im.putpixel((x, y), (168, 72, 84, 255))
    _fill(im, x0, y0, x1, y0 + 1, 0x5E222C)
    _fill(im, x0, y1 - 1, x1, y1, 0x3A141B)
    return im


def write_placed_hookahs():
    def faces(region):
        u = atlas_uv(region)
        return {side: {"uv": list(u), "texture": "#0"}
                for side in ("north", "south", "east", "west", "up", "down")}

    def box(x0, y0, z0, x1, y1, z1, region):
        return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces(region)}

    elements = [
        box(6.2, 0.0, 6.2, 9.8, 0.6, 9.8, "brass_dark"),      # подставка
        box(5.7, 0.6, 5.7, 10.3, 2.2, 10.3, "water"),         # низ колбы
        box(4.0, 2.2, 4.0, 12.0, 7.0, 12.0, "water"),         # колба с водой
        box(5.0, 7.0, 5.0, 11.0, 8.4, 11.0, "glass"),         # стеклянное плечо
        box(6.8, 8.4, 6.8, 9.2, 9.3, 9.2, "glass"),           # горлышко
        box(6.3, 9.3, 6.3, 9.7, 9.9, 9.7, "brass"),           # воротник
        box(7.4, 9.9, 7.4, 8.6, 15.6, 8.6, "brass"),          # ствол
        box(7.1, 10.8, 7.1, 8.9, 11.4, 8.9, "brass_dark"),    # кольцо
        box(6.9, 12.0, 6.9, 9.1, 13.3, 9.1, "brass_dark"),    # накладка ствола
        box(7.1, 13.9, 7.1, 8.9, 14.5, 8.9, "brass_dark"),    # кольцо
        box(4.4, 15.6, 4.4, 11.6, 16.0, 11.6, "brass_dark"),  # тарелка
        box(4.1, 16.0, 4.1, 11.9, 16.4, 11.9, "brass"),       # борт тарелки
        box(5.8, 16.4, 5.8, 10.2, 18.6, 10.2, "bowl"),        # чаша
        box(5.4, 18.6, 5.4, 10.6, 19.3, 10.6, "foil"),        # фольга
        box(6.0, 19.3, 6.0, 7.4, 20.4, 7.4, "coal"),          # уголь 1
        box(8.2, 19.3, 6.2, 9.6, 20.4, 7.6, "coal"),          # уголь 2
        box(7.0, 19.3, 8.2, 8.4, 20.4, 9.6, "coal"),          # уголь 3
        box(8.6, 11.8, 7.2, 11.8, 12.8, 8.8, "hose"),         # шланг от ствола
        box(11.0, 5.2, 7.2, 12.0, 12.8, 8.8, "hose"),         # шланг вниз
        box(11.0, 4.2, 7.2, 15.0, 5.2, 8.8, "hose"),          # шланг по полу
        box(14.7, 3.7, 6.8, 15.8, 5.7, 9.2, "brass"),         # мундштук шланга
    ]

    variants = {}
    for name, (water, bowl) in HOOKAH_PLACED.items():
        variants[f"hookah_placed_{name}"] = (water, bowl)
    for name, water in HOOKAH_DYE_COLORS.items():
        variants[f"hookah_placed_dye_{name}"] = (water, 0x9A553A)

    all_models = {}
    for model_id, (water, bowl) in variants.items():
        all_models[model_id] = (water, bowl, True)
        all_models["hookah_placed_cold_" + model_id.removeprefix("hookah_placed_")] = (water, bowl, False)
    for model_id, (water, bowl, hot) in all_models.items():
        hookah_atlas(water, bowl, hot).save(TEX / f"{model_id}.png")
        model = {
            "textures": {"0": f"khmel:item/{model_id}", "particle": f"khmel:item/{model_id}"},
            "elements": elements,
        }
        (MODELS / f"{model_id}.json").write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        (ITEMS / f"{model_id}.json").write_text(json.dumps({
            "model": {"type": "minecraft:model", "model": f"khmel:item/{model_id}"},
        }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


# ----------------------------------------------------------------------------- модели «в зубах»

def _mouth_atlas(body_hex, second_hex, ember_hex, accent_hex):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    _fill(im, 0, 0, 8, 8, body_hex)
    _vgrad(im, 0, 0, 8, 8, lighten(body_hex, 0.12), darken(body_hex, 0.12))
    _fill(im, 8, 0, 16, 8, second_hex)
    _vgrad(im, 8, 0, 16, 8, lighten(second_hex, 0.12), darken(second_hex, 0.15))
    _fill(im, 0, 8, 8, 16, ember_hex)
    im.putpixel((3, 11), (255, 210, 110, 255))
    im.putpixel((4, 11), (255, 170, 70, 255))
    im.putpixel((3, 12), (255, 150, 50, 255))
    _fill(im, 8, 8, 16, 16, accent_hex)
    if accent_hex:
        for y in range(9, 15):
            for x in range(9, 15):
                if (x + y) % 3 == 0:
                    im.putpixel((x, y), lighten(accent_hex, 0.35))
    return im


def write_mouth_models():
    def faces(uv):
        return {side: {"uv": list(uv), "texture": "#0"}
                for side in ("north", "south", "east", "west", "up", "down")}

    def box(x0, y0, z0, x1, y1, z1, uv):
        return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces(uv)}

    body = (0.0, 0.0, 8.0, 8.0)
    second = (8.0, 0.0, 16.0, 8.0)
    ember = (0.0, 8.0, 8.0, 16.0)
    accent = (8.0, 8.0, 16.0, 16.0)

    specs = {
        "cigarette_mouth": (
            _mouth_atlas(0xF2EFE6, 0xC99B6A, 0xE0602A, 0xD9B27A),
            [box(7.55, 7.55, 3.2, 8.45, 8.45, 8.0, body),
             box(7.6, 7.6, 7.0, 8.4, 8.4, 8.05, second),
             box(7.65, 7.65, 2.85, 8.35, 8.35, 3.3, ember)],
        ),
        "cigar_mouth": (
            _mouth_atlas(0x7A4A2A, 0x5A3520, 0xE0602A, 0xD9A24A),
            [box(7.2, 7.2, 2.2, 8.8, 8.8, 8.0, body),
             box(7.15, 7.15, 5.2, 8.85, 8.85, 5.9, accent),
             box(7.25, 7.25, 1.75, 8.75, 8.75, 2.3, ember)],
        ),
        "joint_mouth": (
            _mouth_atlas(0xE6D8A8, 0x8A6A3A, 0xE0602A, 0x6F9A3A),
            [box(7.35, 7.35, 2.8, 8.65, 8.65, 8.0, body),
             box(7.3, 7.3, 7.0, 8.7, 8.7, 8.05, second),
             box(7.45, 7.45, 2.4, 8.55, 8.55, 2.9, ember)],
        ),
    }
    for model_id, (atlas, elements) in specs.items():
        atlas.save(TEX / f"{model_id}.png")
        model = {
            "textures": {"0": f"khmel:item/{model_id}", "particle": f"khmel:item/{model_id}"},
            "elements": elements,
        }
        (MODELS / f"{model_id}.json").write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        (ITEMS / f"{model_id}.json").write_text(json.dumps({
            "model": {"type": "minecraft:model", "model": f"khmel:item/{model_id}"},
        }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


# ----------------------------------------------------------------------------- черпак, шапка и 3D-посуда

def tex_ladle(water: bool) -> Image.Image:
    im = new_img()
    copper_hi, copper, copper_sh = 0xE8A06A, 0xC4743A, 0x8A4A24
    wood_hi, wood, wood_sh = 0xA9783F, 0x7A5228, 0x4E3218
    for i in range(9):
        x, y = 7 + i, 8 - i
        put(im, x, y, wood_sh)
        put(im, x + 1, y, wood)
        if x + 2 <= 15:
            put(im, x + 2, y, wood_hi)
    for y in range(7, 15):
        for x in range(2, 11):
            dx = (x - 5.5) / 3.5
            dy = (y - 11.2) / 3.4
            d = dx * dx + dy * dy
            if d <= 1.0:
                if water and d <= 0.55:
                    put(im, x, y, 0x8FD0F5 if (x + y) % 3 == 0 else 0x3A8FD8)
                else:
                    put(im, x, y, copper_hi if y <= 10 else (copper if y <= 12 else copper_sh))
    return outlined(im)


def tex_banya_hat_worn() -> Image.Image:
    """Надеваемая шапка: 64x32 humanoid-слой (область головы), войлок с красной лентой."""
    im = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    W, L, D = (247, 242, 228, 255), (255, 251, 240, 255), (216, 205, 180, 255)
    R, RD = (178, 58, 58, 255), (138, 39, 39, 255)

    def px(x, y, c):
        if 0 <= x < 64 and 0 <= y < 32:
            im.putpixel((x, y), c)

    # верх головы (8..15, 0..7)
    for y in range(0, 8):
        for x in range(8, 16):
            if x in (8, 15) or y in (0, 7):
                c = D
            elif (x + y) % 5 == 0:
                c = L
            elif (x + y) % 7 == 0:
                c = D
            else:
                c = W
            px(x, y, c)
    for y in range(2, 6):
        for x in range(10, 14):
            px(x, y, L if (x + y) % 3 else W)

    def face(x0, x1, shade):
        for y in range(8, 12):
            for x in range(x0, x1):
                if y == 11:
                    c = RD if shade or x % 2 == 0 else R
                elif y == 8:
                    c = D if shade else W
                else:
                    c = W
                    if (x * 3 + y) % 7 == 0:
                        c = D
                    elif (x + y) % 5 == 0:
                        c = L
                    if shade and c == W:
                        c = D
                px(x, y, c)

    face(0, 8, True)    # правый бок
    face(8, 16, False)  # лицо (только лоб и лента, ниже — лицо игрока)
    face(16, 24, True)  # левый бок
    face(24, 32, False) # затылок
    for x in (2, 3, 4, 5, 18, 19, 20, 21):
        px(x, 12, D)
    return im


def write_worn_hat():
    """Ванильный слой шапки делаем прозрачным: объёмную модель рисует ItemDisplay на голове."""
    d = PACK / "assets" / "khmel" / "textures" / "entity" / "equipment" / "humanoid"
    d.mkdir(parents=True, exist_ok=True)
    Image.new("RGBA", (64, 32), (0, 0, 0, 0)).save(d / "banya_hat.png")
    eq = PACK / "assets" / "khmel" / "equipment"
    eq.mkdir(parents=True, exist_ok=True)
    (eq / "banya_hat.json").write_text(json.dumps(
        {"layers": {"humanoid": [{"texture": "khmel:banya_hat"}]}}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8")


HAT_STYLES = ("classic", "flaps", "pointed", "beret")
_HAT_REGIONS = {"felt": (0, 0, 8, 8), "band": (8, 0, 16, 8), "felt_sh": (0, 8, 8, 16), "fluff": (8, 8, 16, 16)}


def _hat_atlas() -> Image.Image:
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for (x0, y0, x1, y1), top, bottom in (
            (_HAT_REGIONS["felt"], 0xF7F2E4, 0xE4DAC2),
            (_HAT_REGIONS["band"], 0xC24747, 0x9A3030),
            (_HAT_REGIONS["felt_sh"], 0xD8CDB4, 0xB8A98C),
            (_HAT_REGIONS["fluff"], 0xFFFBF0, 0xE9E1D0)):
        for y in range(y0, y1):
            for x in range(x0, x1):
                t = (y - y0) / max(1, y1 - y0 - 1)
                c = mix(top, bottom, t)
                if (x * 5 + y * 3) % 11 == 0:
                    c = lighten(c, 0.25)
                elif (x * 3 + y * 7) % 13 == 0:
                    c = darken(c, 0.12)
                im.putpixel((x, y), (c[0], c[1], c[2], 255))
    return im


def _hat_box(x0, y0, z0, x1, y1, z1, side="felt", top=None, down=None):
    regions = _HAT_REGIONS
    faces = {}
    for name in ("north", "south", "east", "west"):
        faces[name] = {"uv": list(regions[side]), "texture": "#0"}
    faces["up"] = {"uv": list(regions[top or side]), "texture": "#0"}
    faces["down"] = {"uv": list(regions[down or side]), "texture": "#0"}
    return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces}


def _hat_elements(style: str):
    if style == "flaps":
        return [
            _hat_box(3.4, 8.0, 3.4, 12.6, 13.2, 12.6, "felt", "felt"),
            _hat_box(2.9, 7.0, 2.9, 13.1, 8.8, 13.1, "band", "band"),
            _hat_box(2.0, 3.6, 5.4, 3.4, 8.2, 10.6, "felt_sh", "felt"),
            _hat_box(12.6, 3.6, 5.4, 14.0, 8.2, 10.6, "felt_sh", "felt"),
            _hat_box(3.0, 13.2, 5.0, 5.6, 14.2, 11.0, "fluff", "fluff", "fluff"),
        ]
    if style == "pointed":
        return [
            _hat_box(3.6, 7.4, 3.6, 12.4, 12.0, 12.4, "felt", "felt"),
            _hat_box(3.0, 6.6, 3.0, 13.0, 8.4, 13.0, "band", "band"),
            _hat_box(5.0, 12.0, 5.0, 11.0, 14.2, 11.0, "felt", "felt"),
            _hat_box(6.3, 14.2, 6.3, 9.7, 16.0, 9.7, "felt", "felt"),
            _hat_box(7.2, 16.0, 7.2, 8.8, 17.0, 8.8, "felt", "felt"),
            _hat_box(6.6, 17.0, 6.6, 9.4, 19.4, 9.4, "fluff", "fluff", "fluff"),
        ]
    if style == "beret":
        return [
            _hat_box(2.0, 10.0, 2.0, 14.0, 13.2, 14.0, "felt", "felt"),
            _hat_box(3.6, 8.4, 3.6, 12.4, 10.2, 12.4, "band", "band"),
            _hat_box(4.4, 13.2, 4.4, 11.6, 14.6, 11.6, "felt", "felt"),
            _hat_box(10.2, 13.8, 5.2, 12.8, 16.4, 7.8, "fluff", "fluff", "fluff"),
        ]
    return [
        _hat_box(3.2, 7.6, 3.2, 12.8, 13.6, 12.8, "felt", "felt"),
        _hat_box(2.7, 6.6, 2.7, 13.3, 8.6, 13.3, "band", "band"),
        _hat_box(4.4, 13.6, 4.4, 11.6, 14.8, 11.6, "felt", "felt"),
    ]


def write_hat_models():
    """Четыре фасона объёмной войлочной шапки: модель для рук/сундука и для ItemDisplay на голове."""
    _hat_atlas().save(TEX / "banya_hat3d.png")
    display = {
        "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
    }
    for style in HAT_STYLES:
        model_id = f"banya_hat_{style}"
        model = {
            "parent": "minecraft:block/block",
            "gui_light": "front",
            "textures": {"0": "khmel:item/banya_hat3d", "particle": "khmel:item/banya_hat3d"},
            "elements": _hat_elements(style),
            "display": display,
        }
        (MODELS / f"{model_id}.json").write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        (ITEMS / f"{model_id}.json").write_text(json.dumps(
            {"model": {"type": "minecraft:model", "model": f"khmel:item/{model_id}"}}, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8")


def tex_banya_hat() -> Image.Image:
    return art([
        "................",
        ".....oooooo.....",
        "...ooWWWWWWoo...",
        "..oWWWWWWWWWWo..",
        "..oWWwwwwwwWWo..",
        "..oWwwWWWWwwWo..",
        "..oWwwWWWWwwWo..",
        "..oWWwwwwwwWWo..",
        "..oWWWWWWWWWWo..",
        ".ooWWRRRRRRWWoo.",
        "oWWWWWWWWWWWWWWo",
        "oWwwwwwwwwwwwwWo",
        ".oWwwwwwwwwwwwo.",
        "..oooooooooooo..",
        "................",
        "................",
    ], {"o": 0x4A4038, "W": 0xF7F2E4, "w": 0xD8CDB4, "R": 0xB23A3A})


_VESSEL_REGIONS = {"hi": (0, 0, 8, 8), "top": (8, 0, 16, 8), "body": (0, 8, 8, 16), "shade": (8, 8, 16, 16)}


def _vessel_box(x0, y0, z0, x1, y1, z1, side, top=None, down=None):
    faces = {}
    for name in ("north", "south", "east", "west"):
        faces[name] = {"uv": list(_VESSEL_REGIONS[side]), "texture": "#0"}
    faces["up"] = {"uv": list(_VESSEL_REGIONS[top or side]), "texture": "#0"}
    faces["down"] = {"uv": list(_VESSEL_REGIONS[down or side]), "texture": "#0"}
    return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces}


def _fill_alpha_quad(im, region, top, bottom, alpha=255):
    x0, y0, x1, y1 = region
    h = max(1, y1 - y0 - 1)
    for y in range(y0, y1):
        c = mix(top, bottom, (y - y0) / h)
        for x in range(x0, x1):
            im.putpixel((x, y), (c[0], c[1], c[2], alpha))


def _vessel_atlas_glass(im, color, alpha):
    r_hi, r_top, r_body, r_shade = (_VESSEL_REGIONS[k] for k in ("hi", "top", "body", "shade"))
    _fill_alpha_quad(im, r_body, lighten(color, 0.28), darken(color, 0.22), alpha)
    _fill_alpha_quad(im, r_shade, darken(color, 0.05), darken(color, 0.42), min(255, alpha + 15))
    _fill_alpha_quad(im, r_top, lighten(color, 0.45), lighten(color, 0.20), min(255, alpha + 25))
    _fill_alpha_quad(im, r_hi, 0xF6FCFF, 0xCFE7EE, 120)


def _vessel_atlas(vessel: str, color: int) -> Image.Image:
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    r_hi, r_top, r_body, r_shade = (_VESSEL_REGIONS[k] for k in ("hi", "top", "body", "shade"))
    if vessel == "mug":
        _fill_alpha_quad(im, r_body, 0xB98550, 0x7A4E28)
        stripe = mix(color, 0xA9743F, 0.25)
        for y in (11, 12):
            for x in range(0, 8):
                im.putpixel((x, y), (stripe[0], stripe[1], stripe[2], 255))
        _fill_alpha_quad(im, r_top, lighten(color, 0.62), mix(color, 0xFFFFFF, 0.45))
        _fill_alpha_quad(im, r_hi, 0xC7925A, 0x946234)
        _fill_alpha_quad(im, r_shade, 0x6E4622, 0x4A2E16)
    elif vessel == "jar":
        _vessel_atlas_glass(im, color, 220)
        _fill_alpha_quad(im, r_hi, 0xC9CDD1, 0x8A9096)
    else:
        _vessel_atlas_glass(im, color, 205 if vessel == "goblet" else 220)
    return im


def write_drink_models():
    """3D-посуда для напитков: кружка, бокал, рюмка или банка."""
    for drink_id, category, color in parse_drinks():
        if category in ("BEER", "CIDER", "HOT"):
            vessel = "mug"
        elif category in ("WINE", "LIQUEUR"):
            vessel = "goblet"
        elif category == "SPIRIT":
            vessel = "shot"
        else:
            vessel = "jar"
        atlas_id = f"drink3d_{drink_id}"
        _vessel_atlas(vessel, color).save(TEX / f"{atlas_id}.png")
        if vessel == "mug":
            elements = [
                _vessel_box(3.0, 0.0, 3.0, 13.0, 11.5, 13.0, "body", top="top"),
                _vessel_box(2.6, 11.5, 2.6, 13.4, 13.6, 13.4, "top", top="top"),
                _vessel_box(13.0, 7.6, 6.4, 15.6, 9.8, 9.6, "shade"),
                _vessel_box(13.0, 2.0, 6.4, 15.6, 4.2, 9.6, "shade"),
                _vessel_box(14.6, 4.2, 6.4, 15.8, 7.6, 9.6, "shade"),
            ]
        elif vessel == "goblet":
            elements = [
                _vessel_box(3.8, 7.0, 3.8, 12.2, 14.0, 12.2, "body", top="top"),
                _vessel_box(7.2, 2.0, 7.2, 8.8, 7.0, 8.8, "hi"),
                _vessel_box(4.4, 0.0, 4.4, 11.6, 1.5, 11.6, "body"),
            ]
        elif vessel == "shot":
            elements = [
                _vessel_box(4.4, 1.0, 4.4, 11.6, 9.5, 11.6, "body", top="top"),
                _vessel_box(4.0, 0.0, 4.0, 12.0, 1.0, 12.0, "shade"),
            ]
        else:
            elements = [
                _vessel_box(4.0, 1.0, 4.0, 12.0, 12.0, 12.0, "body", top="top"),
                _vessel_box(4.4, 12.0, 4.4, 11.6, 13.8, 11.6, "hi", top="hi"),
            ]
        model = {
            "parent": "minecraft:block/block",
            "gui_light": "front",
            "textures": {"0": f"khmel:item/{atlas_id}", "particle": f"khmel:item/{atlas_id}"},
            "elements": elements,
            "display": {
                "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]},
                "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
                "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
                "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
                "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
                "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
                "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
            },
        }
        (MODELS / f"drink_{drink_id}.json").write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


# ----------------------------------------------------------------------------- культуры (модели для ItemDisplay)

CROP_MODELS = {"hops": 7, "grapes": 4, "tobacco": 5, "hemp": 4, "mint": 5, "wormwood": 5, "juniper": 3}


def _blob(im: Image.Image, cx: float, cy: float, rx: float, ry: float, color, hi=None):
    for y in range(int(cy - ry) - 1, int(cy + ry) + 2):
        for x in range(int(cx - rx) - 1, int(cx + rx) + 2):
            dx = (x - cx) / max(0.5, rx)
            dy = (y - cy) / max(0.5, ry)
            if dx * dx + dy * dy <= 1.0:
                c = hi if (hi is not None and dx * 0.7 + dy < -0.55) else color
                put(im, x, y, c)


def _crop_hops(stage: int) -> Image.Image:
    im = new_img()
    stem, leaf, leaf_l, leaf_d = 0x4E7A2E, 0x4F8F3A, 0x7DBB4F, 0x35662A
    cone, cone_l, cone_d = 0xB7D36A, 0xE2F29A, 0x7E9B3E
    top = [13, 12, 10, 8, 6, 4, 2][stage]
    for y in range(15, top - 1, -1):
        x = 7 + (1 if (y + stage) % 4 == 0 else 0)
        put(im, x, y, stem)
        if y > 11:
            put(im, x + 1, y, stem)
    if stage >= 1:
        _blob(im, 4, 12, 2.2, 1.4, leaf, leaf_l)
        _blob(im, 11, 11, 2.2, 1.4, leaf, leaf_l)
    if stage >= 2:
        _blob(im, 4, 8, 2.0, 1.3, leaf if stage < 5 else leaf_d, leaf_l)
        _blob(im, 11, 7, 2.0, 1.3, leaf, leaf_l)
    if stage >= 3:
        _blob(im, 4, 5, 1.8, 1.2, leaf, leaf_l)
        _blob(im, 11, 4, 1.8, 1.2, leaf, leaf_l)
    if stage == 4:
        _blob(im, 7, top + 1, 1.2, 1.2, cone_d, cone)
    if stage >= 5:
        cones = [(4, 7), (11, 6)] if stage == 5 else [(3, 6), (11, 5), (7, top + 2)]
        for cx, cy in cones:
            _blob(im, cx, cy, 1.4, 2.0, cone, cone_l)
            put(im, cx, cy + 2, cone_d)
            put(im, cx - 1, cy + 1, cone_d)
            put(im, cx, cy - 1, cone_l)
    return im


def _crop_grapes(stage: int) -> Image.Image:
    im = new_img()
    wood, wood_l = 0x6B4A2E, 0x8A633F
    leaf, leaf_l, leaf_d = 0x4E8B35, 0x7DBA4F, 0x356326
    grape, grape_l, grape_d = 0x7B3FA8, 0xB57BE0, 0x55277A
    top = [13, 10, 7, 5][stage]
    points = [(8, 15), (8, 14), (7, 13), (7, 12), (8, 11), (8, 10), (9, 9), (8, 8), (8, 7), (7, 6), (8, 5), (8, 4), (9, 3)]
    for x, y in points:
        if y >= top:
            put(im, x, y, wood)
            if y % 3 == 0:
                put(im, x + 1, y, wood_l)
    _blob(im, 6, 14, 1.5, 0.9, leaf, leaf_l)
    if stage >= 1:
        _blob(im, 4, 11, 2.4, 1.8, leaf, leaf_l)
    if stage >= 2:
        _blob(im, 12, 9, 2.6, 2.0, leaf, leaf_l)
        _blob(im, 4, 7, 2.4, 1.8, leaf_d, leaf)
    if stage == 3:
        _blob(im, 12, 5, 2.2, 1.6, leaf, leaf_l)
        _blob(im, 5, 4, 2.0, 1.5, leaf_d, leaf)
    if stage == 2:
        _blob(im, 6, 9, 1.3, 1.6, 0x9BBF5A, 0xC7E38B)
        _blob(im, 11, 12, 1.2, 1.5, 0x9BBF5A, 0xC7E38B)
    if stage == 3:
        for cx, cy in [(5, 10), (11, 12)]:
            _blob(im, cx, cy, 1.8, 2.2, grape, grape_l)
            for dx, dy in [(-1, 0), (1, 1), (0, 2), (1, -1), (-1, 1)]:
                put(im, cx + dx, cy + dy, grape_d if (dx + dy) % 2 else grape_l)
    return im


def _crop_tobacco(stage: int) -> Image.Image:
    im = new_img()
    stem, leaf, leaf_l, leaf_d = 0x6B7A3A, 0x3F7F2E, 0x6FA845, 0x2A5A22
    flower, flower_l = 0xE27AA8, 0xF7B2CF
    top = [13, 11, 9, 6, 3][stage]
    for y in range(15, top - 1, -1):
        put(im, 7, y, stem)
        if y < 12:
            put(im, 8, y, stem)
    leaves = {
        0: [(8, 14, 1.8, 1.0)],
        1: [(5, 12, 2.2, 1.3), (10, 12, 2.2, 1.3), (7, 13, 1.6, 0.9)],
        2: [(4, 12, 2.6, 1.5), (11, 12, 2.6, 1.5), (5, 9, 2.4, 1.4), (10, 9, 2.4, 1.4)],
        3: [(4, 12, 2.8, 1.6), (11, 12, 2.8, 1.6), (5, 9, 2.6, 1.5), (10, 9, 2.6, 1.5), (5, 6, 2.4, 1.4), (10, 6, 2.4, 1.4)],
        4: [(4, 12, 2.8, 1.6), (11, 12, 2.8, 1.6), (5, 9, 2.6, 1.5), (10, 9, 2.6, 1.5), (5, 6, 2.4, 1.4), (10, 6, 2.4, 1.4), (6, 4, 2.0, 1.2), (9, 4, 2.0, 1.2)],
    }[stage]
    for i, (cx, cy, rx, ry) in enumerate(leaves):
        _blob(im, cx, cy, rx, ry, leaf_d if i % 2 else leaf, leaf_l)
    if stage == 3:
        put(im, 7, 2, 0xD7C65A)
        put(im, 8, 3, 0xD7C65A)
    if stage == 4:
        for cx, cy in [(5, 3), (6, 2), (9, 2), (10, 3), (8, 1), (7, 1)]:
            put(im, cx, cy, flower_l if cy == 2 else flower)
    return im


def _crop_hemp(stage: int) -> Image.Image:
    im = new_img()
    stem, stem_d = 0x5B8A33, 0x3C6222
    leaf, leaf_l, bud, bud_l = 0x4F9B3C, 0x86C95B, 0xC9CF6A, 0xE9EE9B
    top = [13, 10, 6, 2][stage]
    for y in range(15, top - 1, -1):
        put(im, 8, y, stem)
        if y % 4 == 1:
            put(im, 8, y, stem_d)
    _blob(im, 6, 14, 1.5, 0.9, leaf, leaf_l)
    _blob(im, 10, 14, 1.5, 0.9, leaf, leaf_l)
    if stage >= 1:
        _blob(im, 4, 12, 2.2, 1.4, leaf, leaf_l)
        _blob(im, 12, 12, 2.2, 1.4, leaf, leaf_l)
    if stage >= 2:
        _blob(im, 3, 8, 2.6, 1.7, leaf, leaf_l)
        _blob(im, 12, 8, 2.6, 1.7, leaf, leaf_l)
    if stage == 2:
        _blob(im, 8, 4, 1.2, 1.6, bud, bud_l)
    if stage == 3:
        _blob(im, 4, 4, 2.4, 1.5, leaf, leaf_l)
        _blob(im, 11, 4, 2.4, 1.5, leaf, leaf_l)
        _blob(im, 8, 2, 1.6, 2.2, bud, bud_l)
        _blob(im, 5, 6, 1.4, 1.2, bud, bud_l)
        _blob(im, 11, 6, 1.4, 1.2, bud, bud_l)
    return im


def _crop_mint(stage: int) -> Image.Image:
    im = new_img()
    stem, leaf, leaf_l, leaf_d = 0x3D8A55, 0x4FB56A, 0x8EE09C, 0x2F7D49
    flower, flower_l = 0xB58BE0, 0xE2C9F7
    top = [13, 11, 8, 6, 4][stage]
    _blob(im, 7, 14, 1.6, 1.0, leaf_d, leaf)
    for y in range(14, top - 1, -1):
        put(im, 8, y, stem)
    _blob(im, 6, 13, 1.6, 1.0, leaf, leaf_l)
    _blob(im, 10, 13, 1.6, 1.0, leaf, leaf_l)
    if stage >= 1:
        _blob(im, 5, 11, 2.2, 1.3, leaf, leaf_l)
        _blob(im, 11, 11, 2.2, 1.3, leaf, leaf_l)
    if stage >= 2:
        _blob(im, 5, 9 if stage >= 3 else 8, 2.0, 1.2, leaf_d, leaf_l)
        _blob(im, 11, 9 if stage >= 3 else 8, 2.0, 1.2, leaf, leaf_l)
    if stage >= 3:
        _blob(im, 8, top + 1, 1.8, 1.4, leaf, leaf_l)
    if stage == 3:
        for cx, cy in [(8, top - 1), (7, top), (9, top)]:
            put(im, cx, cy, flower)
        put(im, 8, top + 1, leaf_l)
    if stage == 4:
        for cx, cy in [(6, 5), (10, 5), (8, 4), (6, 3), (10, 3), (8, 2)]:
            put(im, cx, cy, flower_l if cy % 2 == 0 else flower)
    return im


def _crop_wormwood(stage: int) -> Image.Image:
    im = new_img()
    stem, leaf, leaf_l, leaf_d = 0x6E8268, 0x8FA99A, 0xC2D4C8, 0x5F7A6B
    bud, bud_d = 0xD8D27A, 0xA8A456
    top = [13, 11, 8, 6, 4][stage]
    for y in range(15, top - 1, -1):
        put(im, 8, y, stem)
        put(im, 7, y, stem)

    def sprig(cx, cy, rx, ry):
        _blob(im, cx, cy, rx, ry, leaf_d, leaf)
        _blob(im, cx, cy, max(1.0, rx - 0.9), max(0.8, ry - 0.5), leaf, leaf_l)

    sprig(7, 13, 1.8, 1.1)
    if stage >= 1:
        sprig(4, 12, 2.2, 1.3)
        sprig(12, 12, 2.2, 1.3)
    if stage >= 2:
        sprig(3, 9, 2.4, 1.5)
        sprig(13, 9, 2.4, 1.5)
        sprig(7, 10, 2.0, 1.2)
    if stage >= 3:
        sprig(4, 5, 2.0, 1.3)
        sprig(12, 5, 2.0, 1.3)
        sprig(8, 4, 1.8, 1.2)
    if stage == 3:
        for cx, cy in [(8, 2), (6, 3), (10, 3)]:
            put(im, cx, cy, bud_d)
    if stage == 4:
        for cx, cy in [(4, 3), (12, 3), (8, 2), (6, 2), (10, 2), (2, 7), (14, 7)]:
            put(im, cx, cy, bud)
            put(im, cx, cy + 1, bud_d)
    return im


def _crop_juniper(stage: int) -> Image.Image:
    im = new_img()
    needle, needle_l, needle_d, trunk = 0x2F6B4F, 0x5C9A75, 0x1E4A37, 0x5A4632
    berry, berry_l = 0x5B6BB5, 0x9CAEE6
    if stage == 0:
        put(im, 8, 15, trunk)
        put(im, 8, 14, trunk)
        _blob(im, 8, 13, 1.6, 1.2, needle, needle_l)
        _blob(im, 6, 14, 1.3, 0.9, needle, needle_l)
        _blob(im, 10, 14, 1.3, 0.9, needle, needle_l)
    elif stage == 1:
        for y in range(15, 11, -1):
            put(im, 8, y, trunk)
        _blob(im, 8, 11, 2.4, 1.8, needle, needle_l)
        _blob(im, 5, 12, 2.0, 1.4, needle_d, needle)
        _blob(im, 11, 12, 2.0, 1.4, needle_d, needle)
        _blob(im, 8, 8, 1.6, 1.3, needle, needle_l)
    else:
        for y in range(15, 10, -1):
            put(im, 8, y, trunk)
            put(im, 9, y, trunk)
        _blob(im, 8, 10, 4.0, 3.2, needle_d, needle)
        _blob(im, 8, 9, 3.4, 2.6, needle, needle_l)
        _blob(im, 4, 11, 2.6, 2.0, needle, needle_l)
        _blob(im, 12, 11, 2.6, 2.0, needle, needle_l)
        _blob(im, 8, 6, 2.4, 1.8, needle, needle_l)
        for cx, cy in [(5, 9), (10, 8), (7, 7), (11, 11), (4, 12), (8, 11)]:
            put(im, cx, cy, berry)
            if (cx + cy) % 2:
                put(im, cx, cy + 1, berry_l)
            else:
                put(im, cx + 1, cy, berry_l)
    return im


def crop_textures() -> dict[str, Image.Image]:
    builders = {
        "hops": _crop_hops, "grapes": _crop_grapes, "tobacco": _crop_tobacco, "hemp": _crop_hemp,
        "mint": _crop_mint, "wormwood": _crop_wormwood, "juniper": _crop_juniper,
    }
    out: dict[str, Image.Image] = {}
    for crop, count in CROP_MODELS.items():
        for v in range(count):
            out[f"crop_{crop}_{v}"] = builders[crop](v)
    return out


def write_crop_models():
    """Крестовые модели культур по стадиям для ItemDisplay."""
    for crop, count in CROP_MODELS.items():
        for v in range(count):
            name = f"crop_{crop}_{v}"
            rot = {"angle": 45, "axis": "y", "origin": [8, 8, 8]}
            model = {
                "parent": "minecraft:block/block",
                "textures": {"0": f"khmel:item/{name}", "particle": f"khmel:item/{name}"},
                "elements": [
                    {"from": [0.8, 0, 8], "to": [15.2, 16, 8], "rotation": rot, "shade": False,
                     "faces": {"north": {"uv": [0, 0, 16, 16], "texture": "#0"},
                               "south": {"uv": [0, 0, 16, 16], "texture": "#0"}}},
                    {"from": [8, 0, 0.8], "to": [8, 16, 15.2], "rotation": rot, "shade": False,
                     "faces": {"west": {"uv": [0, 0, 16, 16], "texture": "#0"},
                               "east": {"uv": [0, 0, 16, 16], "texture": "#0"}}},
                ],
            }
            (MODELS / f"{name}.json").write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


# ----------------------------------------------------------------------------- закуски и белочка

def tex_pickles() -> Image.Image:
    return outlined(art([
        "................",
        "......gg........",
        "....ggGGgg......",
        "...gGGddGGg.....",
        "..gGGd..dGGg....",
        "..gGGg..gGGg....",
        ".gGGdGGGGdGGg...",
        ".gGGggggggGGg...",
        "..gGGdGGdGGg....",
        "...gGGggGGg.....",
        "....ggGGgg......",
        "......gg........",
        "................",
        "................",
        "................",
        "................",
    ], {"g": 0x4E8B2E, "G": 0x8CC63F, "d": 0x3C6E22}))


def tex_pickle_juice() -> Image.Image:
    return outlined(art([
        ".......cc.......",
        "......cCCc......",
        "......cCCc......",
        ".....ggGGgg.....",
        "....gGGGGGGg....",
        "....gGGggGGg....",
        "....gGggggGg....",
        "....gGGGGGGg....",
        "....gGddddGg....",
        "....gGGGGGGg....",
        "....gGGGGGGg....",
        "....gGGGGGGg....",
        ".....gGGGGg.....",
        "......gggg......",
        "................",
        "................",
    ], {"c": 0xB98A4A, "C": 0xD9B070, "g": 0x3C6E22, "G": 0x9CCB4A, "d": 0x6E9A34}))


def tex_salo() -> Image.Image:
    return outlined(art([
        "................",
        "................",
        "..WWWWWWWWWW....",
        ".WwwwwwwwwwwW...",
        ".WwwpPppPppwW...",
        ".WwpPppPppppW...",
        ".WwwppppppwwW...",
        ".WwwPppPppwwW...",
        ".WwwwwwwwwwwW...",
        "..WWWWWWWWWW....",
        "....WwwwwW......",
        "....WwppwW......",
        ".....WWWW.......",
        "................",
        "................",
        "................",
    ], {"W": 0xF2E6DA, "w": 0xF7D9C9, "p": 0xE89A8A, "P": 0xB85C4A}))


def tex_croutons() -> Image.Image:
    return outlined(art([
        "................",
        "..BBBB...bbbb...",
        ".BbbbbB..bBBb...",
        ".BbbbbB...bb....",
        "..BBBB..........",
        "........BBBB....",
        ".......BbbbbB...",
        ".......BbbbbB...",
        "........BBBB....",
        "....bbbb........",
        "...BbbbbB..BBBB.",
        "...BbbbbB.BbbbbB",
        "...BbbbbB.BbbbbB",
        "....BBBB...BBBB.",
        "................",
        "................",
    ], {"B": 0x8B5A2B, "b": 0xD9A55C}))


def tex_smoked_meat() -> Image.Image:
    return outlined(art([
        "................",
        "....RRRRRR......",
        "...RrrrrrrR.....",
        "..RrrRRRRrrR....",
        "..RrRrrrrRrrR...",
        "..RrRrpprRrrR...",
        "..RrRrpprRrrR...",
        "..RrRrrrrRrrR...",
        "..RrrRRRRrrR....",
        "...RrrrrrrR.....",
        "....RRRRRR......",
        "................",
        "................",
        "................",
        "................",
        "................",
    ], {"R": 0x4A2418, "r": 0x8B3A2A, "p": 0xD98A6A}))


def tex_shashlik() -> Image.Image:
    return outlined(art([
        "................",
        "..........SS....",
        ".........SS.....",
        "........mm......",
        ".......mMMm.....",
        "......nmmMm.....",
        ".....nNNNNn.....",
        "....mmnnmm......",
        "...mMMmmMm......",
        "..nNNn..nn......",
        ".SS.............",
        "SS..............",
        "................",
        "................",
        "................",
        "................",
    ], {"S": 0xC9A36B, "m": 0x8B3A2A, "M": 0xB85C3A, "n": 0xF2E6C8, "N": 0xD9C48A}))


def tex_fish_soup() -> Image.Image:
    return outlined(art([
        "................",
        ".......ff.......",
        "......fFFf..s...",
        "..s...fFFf..s...",
        "...s..fFFf.s....",
        "....s.BBBB.s....",
        ".......BBBB.....",
        "....BBBBBBBB....",
        "...BbbbbbbbbB...",
        "...BbFbbbbFbB...",
        "...BbbbbbbbbB...",
        "....BbbbbbbB....",
        ".....BBBBBB.....",
        "................",
        "................",
        "................",
    ], {"B": 0x8B5A2B, "b": 0xD9B070, "f": 0x6FA8C9, "F": 0xBFE3F2, "s": 0xE8F2F7}))


def tex_still_coil() -> Image.Image:
    return outlined(art([
        "................",
        "......CCCC......",
        "....CCccccCC....",
        "...Cc......cC...",
        "..Cc..CCCC..cC..",
        "..Cc.CccccC.cC..",
        "..Cc.Cc..cC.cC..",
        "..Cc.Cc..cC.cC..",
        "..Cc.CccccC.cC..",
        "..Cc..CCCC..cC..",
        "...Cc......cC...",
        "....CCccccCC....",
        "......CCCC......",
        ".......cc.......",
        "......cc........",
        "................",
    ], {"C": 0xE08A4A, "c": 0xB8642A}))


def tex_bath_scrub() -> Image.Image:
    return outlined(art([
        "................",
        ".....LLLLL......",
        "....LlllllL.....",
        ".....CCCC.......",
        "....HhhhhH......",
        "...HhHHHHhH.....",
        "...HhHHHHhH.....",
        "...HhHHHHhH.....",
        "...HhHHHHhH.....",
        "....HhhhhH......",
        ".....HHHH.......",
        "....gGgGg.......",
        "................",
        "................",
        "................",
        "................",
    ], {"L": 0x8B5A2B, "l": 0xB98A4A, "C": 0xE8C86A, "H": 0xB8862A, "h": 0xE8B84B, "g": 0x4E8B2E, "G": 0x8CC63F}))


_BELOCHKA_REGIONS = {"fur": (0, 0, 8, 8), "cream": (8, 0, 16, 8), "dark": (0, 8, 8, 16), "pink": (8, 8, 16, 16)}


def _belochka_atlas() -> Image.Image:
    im = Image.new("RGBA", (16, 16), (255, 255, 255, 255))
    colors = {"fur": (247, 247, 242), "cream": (232, 228, 216), "dark": (42, 38, 34), "pink": (232, 160, 160)}
    for key, (x0, y0, x1, y1) in _BELOCHKA_REGIONS.items():
        r, g, b = colors[key]
        for y in range(y0, y1):
            for x in range(x0, x1):
                tone = ((x * 7 + y * 5) % 9 - 4) * 3
                im.putpixel((x, y), (max(0, min(255, r + tone)), max(0, min(255, g + tone)), max(0, min(255, b + tone)), 255))
    return im


def _belochka_box(x0, y0, z0, x1, y1, z1, side, top=None, down=None):
    faces = {}
    for name in ("north", "south", "east", "west"):
        faces[name] = {"uv": list(_BELOCHKA_REGIONS[side]), "texture": "#0"}
    faces["up"] = {"uv": list(_BELOCHKA_REGIONS[top or side]), "texture": "#0"}
    faces["down"] = {"uv": list(_BELOCHKA_REGIONS[down or side]), "texture": "#0"}
    return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces}


_STILL_REGIONS = {"cu": (0, 0, 8, 8), "cu_l": (8, 0, 16, 8), "cu_d": (0, 8, 8, 16), "brass": (8, 8, 16, 16)}


def _still_atlas() -> Image.Image:
    im = Image.new("RGBA", (16, 16), (255, 255, 255, 255))
    colors = {"cu": ((201, 118, 58), (154, 82, 38)), "cu_l": ((232, 163, 106), (201, 118, 58)),
              "cu_d": ((138, 74, 36), (94, 48, 22)), "brass": ((224, 184, 74), (168, 122, 42))}
    for key, (x0, y0, x1, y1) in _STILL_REGIONS.items():
        top, bottom = colors[key]
        for y in range(y0, y1):
            t = (y - y0) / 7.0
            c = [round(top[i] + (bottom[i] - top[i]) * t) for i in range(3)]
            for x in range(x0, x1):
                if (x * 5 + y * 3) % 11 == 0:
                    c2 = [min(255, v + 22) for v in c]
                elif (x * 3 + y * 7) % 13 == 0:
                    c2 = [max(0, v - 20) for v in c]
                else:
                    c2 = c
                im.putpixel((x, y), (c2[0], c2[1], c2[2], 255))
    return im


def _still_box(x0, y0, z0, x1, y1, z1, side, top=None, down=None):
    faces = {}
    for name in ("north", "south", "east", "west"):
        faces[name] = {"uv": list(_STILL_REGIONS[side]), "texture": "#0"}
    faces["up"] = {"uv": list(_STILL_REGIONS[top or side]), "texture": "#0"}
    faces["down"] = {"uv": list(_STILL_REGIONS[down or side]), "texture": "#0"}
    return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces}


def write_still_model():
    """3D-модель медного змеевика на котле (для ItemDisplay)."""
    _still_atlas().save(TEX / "still_coil3d.png")
    elements = [
        _still_box(3.5, 0.0, 3.5, 12.5, 1.4, 12.5, "cu_d", "cu", "cu_d"),
        _still_box(7.2, 1.4, 7.2, 8.8, 6.0, 8.8, "cu", "cu_l", "cu_d"),
    ]
    for y0 in (5.0, 7.0, 9.0):
        y1 = y0 + 1.4
        elements.extend([
            _still_box(4.0, y0, 4.0, 12.0, y1, 6.4, "cu", "cu_l", "cu_d"),
            _still_box(4.0, y0, 9.6, 12.0, y1, 12.0, "cu", "cu_l", "cu_d"),
            _still_box(4.0, y0, 6.4, 6.4, y1, 9.6, "cu_l", "cu_l", "cu_d"),
            _still_box(9.6, y0, 6.4, 12.0, y1, 9.6, "cu", "cu_l", "cu_d"),
        ])
    elements.extend([
        _still_box(11.0, 10.4, 7.2, 13.2, 11.4, 8.8, "cu", "cu_l", "cu_d"),
        _still_box(12.0, 6.5, 7.2, 13.2, 11.4, 8.8, "brass", "brass", "cu_d"),
        _still_box(7.4, 10.4, 7.4, 8.6, 12.0, 8.6, "brass", "brass", "cu_d"),
    ])
    model = {
        "parent": "minecraft:block/block",
        "gui_light": "front",
        "textures": {"0": "khmel:item/still_coil3d", "particle": "khmel:item/still_coil3d"},
        "elements": elements,
    }
    (MODELS / "still_coil_3d.json").write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (ITEMS / "still_coil_3d.json").write_text(json.dumps(
        {"model": {"type": "minecraft:model", "model": "khmel:item/still_coil_3d"}}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8")


def write_belochka_model():
    _belochka_atlas().save(TEX / "belochka_atlas.png")
    elements = [
        _belochka_box(6.0, 5.2, 5.4, 10.0, 9.0, 10.0, "fur", "fur"),
        _belochka_box(6.3, 5.4, 5.0, 9.7, 8.2, 5.6, "cream", "cream"),
        _belochka_box(6.2, 8.6, 4.6, 9.8, 11.6, 8.2, "fur", "fur"),
        _belochka_box(6.3, 11.6, 5.2, 7.3, 13.2, 6.2, "fur", "pink"),
        _belochka_box(8.7, 11.6, 5.2, 9.7, 13.2, 6.2, "fur", "pink"),
        _belochka_box(6.7, 10.2, 4.5, 7.3, 10.8, 4.7, "dark"),
        _belochka_box(8.7, 10.2, 4.5, 9.3, 10.8, 4.7, "dark"),
        _belochka_box(7.7, 9.4, 4.4, 8.3, 9.9, 4.65, "dark"),
        _belochka_box(7.4, 7.4, 9.8, 11.2, 12.8, 11.6, "cream", "fur"),
        _belochka_box(8.6, 12.8, 10.0, 10.8, 14.6, 11.8, "fur", "fur"),
        _belochka_box(6.0, 4.4, 4.8, 7.4, 5.4, 6.6, "cream", "cream"),
        _belochka_box(8.6, 4.4, 4.8, 10.0, 5.4, 6.6, "cream", "cream"),
        _belochka_box(6.0, 7.2, 4.6, 6.8, 8.0, 5.4, "fur", "fur"),
        _belochka_box(9.2, 7.2, 4.6, 10.0, 8.0, 5.4, "fur", "fur"),
    ]
    model = {
        "parent": "minecraft:block/block",
        "gui_light": "front",
        "textures": {"0": "khmel:item/belochka_atlas", "particle": "khmel:item/belochka_atlas"},
        "elements": elements,
    }
    (MODELS / "belochka.json").write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (ITEMS / "belochka.json").write_text(json.dumps(
        {"model": {"type": "minecraft:model", "model": "khmel:item/belochka"}}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8")


# ----------------------------------------------------------------------------- запись

def write_assets(textures: dict[str, Image.Image], glyphs):
    for d in (TEX, MODELS, ITEMS, FONT_TEX, FONT):
        if d.exists():
            shutil.rmtree(d)
    for d in (TEX, MODELS, ITEMS, FONT_TEX, FONT):
        d.mkdir(parents=True, exist_ok=True)

    for model_id, im in textures.items():
        if im.size != (N, N):
            raise ValueError(f"текстура {model_id} не 16x16: {im.size}")
        im.save(TEX / f"{model_id}.png")
        (MODELS / f"{model_id}.json").write_text(json.dumps({
            "parent": "minecraft:item/generated",
            "textures": {"layer0": f"khmel:item/{model_id}"},
        }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        (ITEMS / f"{model_id}.json").write_text(json.dumps({
            "model": {"type": "minecraft:model", "model": f"khmel:item/{model_id}"},
        }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    providers = []
    for i, (ch, im, height, ascent) in enumerate(glyphs):
        name = "cover" if ch == "\uE000" else ("ornament" if ch == "\uE010" else f"glyph_{i:02d}")
        im.save(FONT_TEX / f"{name}.png")
        providers.append({
            "type": "bitmap",
            "file": f"khmel:font/guide/{name}.png",
            "height": height,
            "ascent": ascent,
            "chars": [ch],
        })
    (FONT / "guide.json").write_text(json.dumps({"providers": providers}, ensure_ascii=False, indent=2) + "\n",
                                      encoding="utf-8")

    # 3D-модели кальянов и предметов во рту для ItemDisplay (не 2D-иконки) и их текстуры-атласы
    write_placed_hookahs()
    write_mouth_models()
    write_drink_models()
    write_crop_models()
    write_worn_hat()
    write_hat_models()
    write_still_model()
    write_belochka_model()
    # Звуки курения (нужны numpy/scipy/ffmpeg; если недоступны — остаётся уже собранный sounds/)
    try:
        import gen_sounds
        gen_sounds.build_sounds(PACK / "assets" / "khmel" / "sounds")
    except Exception as exc:
        print("sounds generation skipped:", exc)

    meta = {
        "pack": {
            "description": "§6Хмель§r — напитки, сырьё и курение",
            "min_format": FORMAT,
            "max_format": FORMAT,
        }
    }
    (PACK / "pack.mcmeta").write_text(json.dumps(meta, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    if ZIP_PATH.exists():
        ZIP_PATH.unlink()
    with zipfile.ZipFile(ZIP_PATH, "w", zipfile.ZIP_DEFLATED) as z:
        z.write(PACK / "pack.mcmeta", "pack.mcmeta")
        for p in sorted((PACK / "assets").rglob("*")):
            if p.is_file():
                z.write(p, p.relative_to(PACK).as_posix())


def contact_sheet(textures: dict[str, Image.Image], cols=8, scale=4):
    tiles = list(textures.items())
    rows = (len(tiles) + cols - 1) // cols
    cell = N * scale + 8
    sheet = Image.new("RGBA", (cols * cell, rows * cell), (52, 52, 56, 255))
    for i, (_, im) in enumerate(tiles):
        cx = (i % cols) * cell + 4
        cy = (i // cols) * cell + 4
        # шахматный фон
        for y in range(N):
            for x in range(N):
                c = (96, 96, 102, 255) if (x + y) % 2 == 0 else (84, 84, 90, 255)
                for sy in range(scale):
                    for sx in range(scale):
                        sheet.putpixel((cx + x * scale + sx, cy + y * scale + sy), c)
        big = im.resize((N * scale, N * scale), Image.Resampling.NEAREST)
        sheet.alpha_composite(big, (cx, cy))
    out = ROOT / "resourcepack" / "contact-sheet.png"
    sheet.save(out)
    return out


def main():
    textures: dict[str, Image.Image] = {}

    # сырьё
    for raw_id, fn in {
        "hops": tex_hops, "grapes": tex_grapes, "tobacco_leaf": tex_tobacco_leaf,
        "hemp": tex_hemp, "mint": tex_mint, "wormwood": tex_wormwood,
        "juniper": tex_juniper, "malt": tex_malt, "dark_malt": tex_dark_malt,
        "dried_tobacco": tex_dried_tobacco, "tobacco_crumbs": tex_tobacco_crumbs,
        "dried_herb": tex_dried_herb, "yeast": tex_yeast,
    }.items():
        textures[raw_id] = fn()

    # полуфабрикаты
    textures["must"] = tex_must()
    textures["braga"] = tex_braga()
    textures["vinegar"] = tex_vinegar()

    # курение и приборы
    textures["thermometer"] = tex_thermometer()
    textures["mouthpiece"] = tex_mouthpiece()
    textures["okurok"] = tex_okurok()
    textures["broom_oak"] = tex_broom_oak()
    textures["broom_birch"] = tex_broom_birch()
    textures["broom_juniper"] = tex_broom_juniper()
    textures["ladle"] = tex_ladle(False)
    textures["ladle_water"] = tex_ladle(True)
    textures["banya_hat"] = tex_banya_hat()
    textures["pickles"] = tex_pickles()
    textures["pickle_juice"] = tex_pickle_juice()
    textures["salo"] = tex_salo()
    textures["croutons"] = tex_croutons()
    textures["smoked_meat"] = tex_smoked_meat()
    textures["shashlik"] = tex_shashlik()
    textures["fish_soup"] = tex_fish_soup()
    textures["still_coil"] = tex_still_coil()
    textures["bath_scrub"] = tex_bath_scrub()
    textures["cigarette"] = tex_cigarette()
    textures["joint"] = tex_joint()
    textures["cigar"] = tex_cigar()
    textures["hookah_empty"] = draw_hookah_empty()
    for flavor in HOOKAH_LIQUID:
        textures[f"hookah_{flavor}"] = draw_hookah(flavor)

    # книга хмелевара
    textures["guide_book"] = tex_guide_book()

    # напитки
    for drink_id, category, color in parse_drinks():
        textures[f"drink_{drink_id}"] = draw_drink(drink_id, category, color)

    # культуры по стадиям роста (для ItemDisplay)
    textures.update(crop_textures())

    glyphs = guide_glyphs(textures)
    write_assets(textures, glyphs)
    sheet = contact_sheet(textures)
    print(f"textures: {len(textures)}; glyphs: {len(glyphs)}; pack: {ZIP_PATH}; sheet: {sheet}")


if __name__ == "__main__":
    main()
