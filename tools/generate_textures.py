#!/usr/bin/env python3
"""Generates all 16x16 block/item textures for Mikiya Classic (stdlib only).

Usage: python3 tools/generate_textures.py
Outputs to common/src/main/resources/assets/mikiya/textures/{block,item}.
"""
import os
import random
import struct
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..",
                    "common", "src", "main", "resources", "assets", "mikiya", "textures")
SIZE = 16


def write_png(path, pixels):
    """pixels: list of 16*16 (r,g,b,a) tuples."""
    raw = b"".join(
        b"\x00" + b"".join(bytes(pixels[y * SIZE + x]) for x in range(SIZE)) for y in range(SIZE)
    )

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", SIZE, SIZE, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)


class Img:
    def __init__(self, fill=(0, 0, 0, 0)):
        fill = tuple(fill) + ((255,) if len(fill) == 3 else ())
        self.p = [fill] * (SIZE * SIZE)

    def set(self, x, y, c):
        if 0 <= x < SIZE and 0 <= y < SIZE:
            if len(c) == 3:
                c = c + (255,)
            self.p[y * SIZE + x] = tuple(c)

    def get(self, x, y):
        return self.p[y * SIZE + x]

    def rect(self, x0, y0, x1, y1, c):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, c)

    def border(self, c, w=1):
        for i in range(w):
            for k in range(SIZE):
                self.set(k, i, c)
                self.set(k, SIZE - 1 - i, c)
                self.set(i, k, c)
                self.set(SIZE - 1 - i, k, c)

    def disc(self, cx, cy, r, c):
        for y in range(SIZE):
            for x in range(SIZE):
                if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
                    self.set(x, y, c)

    def line(self, x0, y0, x1, y1, c):
        n = max(abs(x1 - x0), abs(y1 - y0), 1)
        for i in range(n + 1):
            self.set(round(x0 + (x1 - x0) * i / n), round(y0 + (y1 - y0) * i / n), c)

    def noise(self, seed, amount, box=None):
        rnd = random.Random(seed)
        for y in range(SIZE):
            for x in range(SIZE):
                r, g, b, a = self.get(x, y)
                if a == 0:
                    continue
                d = rnd.randint(-amount, amount)
                self.set(x, y, (clamp(r + d), clamp(g + d), clamp(b + d), a))

    def save(self, kind, name):
        write_png(os.path.join(ROOT, kind, name + ".png"), self.p)


def clamp(v):
    return max(0, min(255, v))


def shade(c, d):
    return (clamp(c[0] + d), clamp(c[1] + d), clamp(c[2] + d)) + tuple(c[3:])


# ---------------------------------------------------------------- blocks

def solid(color, seed, amount=6):
    im = Img(color)
    im.noise(seed, amount)
    return im


def shabu_wall():
    im = solid((24, 24, 28), 1, 4)
    for x in range(0, SIZE, 4):  # subtle vertical panel lines
        for y in range(SIZE):
            im.set(x, y, (16, 16, 20))
    for y in range(0, SIZE, 8):
        for x in range(SIZE):
            im.set(x, y, (36, 36, 42))
    return im


def cherry_accent():
    im = solid((236, 150, 176), 2, 8)
    for y in range(0, SIZE, 4):
        for x in range(SIZE):
            im.set(x, y, (214, 120, 152))
    # tiny blossoms
    for cx, cy in ((4, 6), (11, 11), (12, 3)):
        im.set(cx, cy, (255, 220, 232))
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            im.set(cx + dx, cy + dy, (250, 190, 210))
    return im


def gold_trim():
    im = solid((236, 190, 40), 3, 10)
    im.border((176, 130, 20))
    im.rect(2, 2, 13, 3, (255, 232, 110))
    im.rect(2, 12, 13, 13, (200, 150, 25))
    return im


def white_tile():
    im = solid((238, 238, 240), 4, 3)
    grout = (176, 176, 184)
    for k in range(SIZE):
        for g in (0, 8):
            im.set(k, g, grout)
            im.set(g, k, grout)
    return im


def red_seat():
    im = solid((176, 24, 30), 5, 8)
    im.border((120, 14, 20))
    im.rect(3, 3, 12, 12, (196, 40, 46))
    im.noise(55, 6)
    # button tufts
    for x, y in ((5, 5), (10, 5), (5, 10), (10, 10)):
        im.set(x, y, (110, 12, 18))
    return im


def iron_pot():
    im = solid((92, 94, 100), 6, 8)
    im.border((52, 54, 60), 2)
    im.rect(4, 4, 11, 11, (60, 62, 68))
    im.rect(5, 5, 10, 6, (118, 120, 128))
    return im


def table_top():
    im = solid((164, 112, 64), 7, 7)
    for y in range(0, SIZE, 4):
        for x in range(SIZE):
            im.set(x, y, (140, 92, 50))
    im.border((120, 78, 40))
    return im


def table_side():
    im = solid((146, 98, 54), 8, 7)
    im.rect(0, 0, 15, 2, (170, 118, 68))
    for x in range(0, SIZE, 5):
        for y in range(3, SIZE):
            im.set(x, y, (124, 80, 42))
    return im


def station_base():
    im = solid((186, 190, 196), 9, 4)
    im.border((96, 100, 108))
    im.rect(2, 2, 13, 13, (222, 226, 230))
    im.rect(2, 2, 13, 2, (240, 242, 244))
    return im


def station_icon(kind):
    im = station_base()
    cx, cy = 8, 8
    if kind == "raw_beef":
        im.disc(cx, cy, 4, (196, 44, 56))
        for x, y in ((6, 7), (9, 6), (8, 10), (10, 9)):
            im.set(x, y, (248, 220, 220))
    elif kind == "raw_pork":
        im.disc(cx, cy, 4, (244, 168, 168))
        for x, y in ((6, 7), (9, 6), (8, 10)):
            im.set(x, y, (255, 230, 230))
    elif kind == "raw_chicken":
        im.disc(cx, cy, 4, (246, 214, 170))
        im.rect(11, 6, 13, 7, (240, 240, 232))
        im.set(7, 9, (255, 236, 200))
    elif kind == "seafood":
        im.disc(cx, cy, 4, (246, 126, 70))
        im.line(5, 5, 11, 11, (255, 190, 140))
        im.line(5, 11, 11, 5, (200, 80, 40))
        im.set(12, 8, (30, 30, 30))
    elif kind == "fried_buns":
        im.disc(cx, cy, 4, (226, 168, 66))
        im.disc(cx, cy - 1, 2, (244, 200, 110))
    elif kind == "sushi":
        im.rect(4, 6, 11, 10, (250, 250, 250))
        im.rect(4, 5, 11, 7, (244, 120, 90))
        im.rect(7, 10, 8, 11, (30, 60, 40))
    elif kind == "soup":
        im.disc(cx, cy, 4, (120, 70, 36))
        im.disc(cx, cy, 3, (214, 130, 40))
        im.set(7, 7, (255, 220, 120))
        im.set(9, 9, (255, 220, 120))
    elif kind == "utensils":
        im.line(5, 3, 5, 13, (150, 100, 50))
        im.line(8, 3, 8, 13, (150, 100, 50))
        im.line(11, 3, 11, 9, (170, 170, 178))
        im.rect(10, 9, 12, 11, (170, 170, 178))
    elif kind == "veggie_crate":
        im.rect(3, 6, 12, 12, (150, 100, 50))
        im.rect(4, 4, 6, 7, (60, 170, 60))
        im.rect(8, 3, 10, 7, (230, 120, 30))
        im.rect(11, 5, 12, 7, (100, 200, 80))
    elif kind == "drink_crate":
        im.rect(3, 6, 12, 12, (150, 100, 50))
        im.rect(4, 3, 6, 7, (60, 130, 220))
        im.rect(8, 3, 10, 7, (230, 200, 60))
        im.rect(11, 4, 12, 7, (200, 60, 60))
    return im


def veggie_bar():
    im = solid((96, 150, 80), 10, 8)
    im.border((60, 100, 50))
    im.rect(2, 2, 13, 5, (60, 170, 60))
    im.rect(3, 7, 5, 12, (230, 120, 30))
    im.rect(7, 7, 9, 12, (100, 200, 80))
    im.rect(11, 7, 13, 12, (200, 60, 60))
    return im


def drink_bar():
    im = solid((60, 110, 170), 11, 8)
    im.border((36, 70, 120))
    for i, col in enumerate(((220, 70, 70), (240, 200, 60), (80, 190, 110), (230, 230, 240))):
        x = 2 + i * 3
        im.rect(x, 4, x + 1, 12, col)
        im.rect(x, 3, x + 1, 3, (200, 200, 210))
    return im


def marker(color, glyph):
    im = Img((0, 0, 0, 0))
    im.rect(0, 0, 15, 15, color + (150,))
    im.border(shade(color, -50) + (230,))
    if glyph == "entrance":
        im.line(8, 3, 8, 12, (255, 255, 255, 255))
        im.line(5, 9, 8, 12, (255, 255, 255, 255))
        im.line(11, 9, 8, 12, (255, 255, 255, 255))
    elif glyph == "restroom":
        im.disc(5, 5, 1, (255, 255, 255, 255))
        im.rect(4, 7, 6, 12, (255, 255, 255, 255))
        im.disc(11, 5, 1, (255, 255, 255, 255))
        im.rect(10, 7, 12, 12, (255, 255, 255, 255))
    else:
        im.rect(4, 4, 11, 11, (255, 255, 255, 255))
        im.rect(5, 5, 10, 10, color + (255,))
        im.set(8, 8, (255, 255, 255, 255))
    return im


def time_clock():
    im = solid((70, 74, 82), 12, 4)
    im.border((38, 40, 46), 2)
    im.disc(8, 8, 5, (240, 240, 236))
    im.disc(8, 8, 4, (252, 252, 250))
    im.line(8, 8, 8, 4, (30, 30, 30))
    im.line(8, 8, 11, 8, (30, 30, 30))
    im.set(8, 8, (200, 30, 30))
    return im


def spill():
    im = Img((0, 0, 0, 0))
    rnd = random.Random(13)
    cx, cy = 7.5, 7.5
    for y in range(SIZE):
        for x in range(SIZE):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5 + rnd.uniform(-1.2, 1.2)
            if d < 7.2:
                im.set(x, y, (96, 120, 150, 150) if d < 5 else (110, 84, 60, 130))
    im.set(5, 5, (200, 220, 240, 190))
    im.set(6, 5, (200, 220, 240, 190))
    return im


def mess_obstacle():
    im = solid((150, 104, 56), 14, 6)
    im.border((96, 64, 32), 1)
    im.line(0, 0, 15, 15, (110, 74, 38))
    im.line(0, 15, 15, 0, (110, 74, 38))
    im.rect(0, 7, 15, 8, (112, 76, 40))
    return im


def dirty_dishes():
    im = Img((0, 0, 0, 0))
    im.disc(5, 8, 4, (236, 236, 240, 255))
    im.disc(5, 8, 3, (250, 250, 252, 255))
    im.disc(11, 7, 4, (230, 230, 236, 255))
    im.disc(11, 7, 3, (246, 246, 250, 255))
    for x, y in ((4, 7), (5, 9), (11, 6), (10, 8), (12, 8)):
        im.set(x, y, (110, 70, 36, 255))
    im.set(6, 8, (150, 100, 50, 255))
    return im


# ---------------------------------------------------------------- items

def plate(food_fn):
    im = Img((0, 0, 0, 0))
    im.disc(7.5, 8.5, 6, (210, 214, 220, 255))
    im.disc(7.5, 8.5, 5, (246, 246, 250, 255))
    food_fn(im)
    return im


def item_beef():
    def f(im):
        im.rect(4, 6, 11, 11, (196, 44, 56))
        for x, y in ((5, 7), (8, 8), (10, 10), (6, 10)):
            im.set(x, y, (248, 220, 220))
    return plate(f)


def item_pork():
    def f(im):
        im.rect(4, 6, 11, 11, (244, 168, 168))
        for x, y in ((5, 7), (8, 8), (10, 10)):
            im.set(x, y, (255, 230, 230))
    return plate(f)


def item_chicken():
    def f(im):
        im.disc(7.5, 8.5, 3, (246, 214, 170, 255))
        im.rect(10, 5, 12, 6, (240, 240, 232, 255))
    return plate(f)


def item_seafood():
    def f(im):
        im.line(4, 5, 11, 11, (246, 126, 70, 255))
        im.line(4, 6, 11, 12, (246, 126, 70, 255))
        im.line(4, 11, 11, 5, (200, 80, 40, 255))
        im.set(12, 9, (30, 30, 30, 255))
    return plate(f)


def item_buns():
    def f(im):
        im.disc(6, 9, 2.5, (226, 168, 66, 255))
        im.disc(10, 8, 2.5, (214, 154, 54, 255))
        im.set(6, 8, (250, 214, 130, 255))
        im.set(10, 7, (250, 214, 130, 255))
    return plate(f)


def item_sushi():
    def f(im):
        for x0 in (4, 8):
            im.rect(x0, 8, x0 + 2, 10, (250, 250, 250, 255))
            im.rect(x0, 6, x0 + 2, 8, (244, 120, 90, 255))
    return plate(f)


def item_soup():
    im = Img((0, 0, 0, 0))
    im.rect(3, 7, 12, 8, (200, 60, 50, 255))
    im.rect(4, 9, 11, 12, (200, 60, 50, 255))
    im.rect(5, 13, 10, 13, (170, 40, 36, 255))
    im.rect(4, 6, 11, 6, (214, 130, 40, 255))
    im.set(6, 6, (255, 220, 120, 255))
    im.set(9, 6, (255, 220, 120, 255))
    for x, y in ((6, 3), (9, 2), (8, 4)):
        im.set(x, y, (230, 230, 236, 170))
    return im


def item_utensils():
    im = Img((0, 0, 0, 0))
    im.line(4, 2, 7, 13, (150, 100, 50, 255))
    im.line(6, 2, 9, 13, (170, 116, 60, 255))
    im.line(12, 3, 12, 9, (190, 192, 200, 255))
    im.rect(11, 9, 13, 12, (190, 192, 200, 255))
    im.set(11, 3, (220, 222, 228, 255))
    return im


def item_crate(c1, c2, c3):
    im = Img((0, 0, 0, 0))
    im.rect(2, 7, 13, 14, (150, 100, 50, 255))
    im.rect(2, 7, 13, 7, (176, 124, 66, 255))
    im.rect(2, 10, 13, 10, (116, 76, 38, 255))
    im.rect(3, 3, 5, 7, c1 + (255,))
    im.rect(7, 2, 9, 7, c2 + (255,))
    im.rect(10, 4, 12, 7, c3 + (255,))
    return im


def item_mop():
    im = Img((0, 0, 0, 0))
    im.line(12, 1, 6, 11, (146, 98, 54, 255))
    im.line(13, 1, 7, 11, (120, 78, 42, 255))
    im.rect(2, 11, 9, 14, (236, 236, 240, 255))
    for x in range(2, 10, 2):
        im.rect(x, 14, x, 15, (200, 200, 208, 255))
    im.rect(2, 11, 9, 11, (180, 60, 60, 255))
    return im


def item_deed():
    im = Img((0, 0, 0, 0))
    im.rect(3, 1, 12, 14, (240, 226, 190, 255))
    im.border((0, 0, 0, 0), 0)
    for x in range(3, 13):
        im.set(x, 1, (196, 170, 120, 255))
        im.set(x, 14, (196, 170, 120, 255))
    for y in range(1, 15):
        im.set(3, y, (196, 170, 120, 255))
        im.set(12, y, (196, 170, 120, 255))
    for y in (4, 6, 8):
        im.rect(5, y, 10, y, (110, 90, 60, 255))
    im.disc(8, 11.5, 1.6, (200, 30, 40, 255))
    return im


# ---------------------------------------------------------------- v2 front-of-house blocks / items

def host_stand():
    im = solid((120, 24, 36), 21, 5)
    im.border((236, 190, 40))
    im.rect(3, 3, 12, 6, (250, 244, 230))
    for x in range(4, 12, 2):
        im.set(x, 4, (60, 40, 30))
    im.rect(4, 9, 11, 12, (236, 190, 40))
    im.rect(5, 10, 10, 11, (120, 24, 36))
    return im


def pos_terminal():
    im = solid((40, 44, 52), 22, 4)
    im.border((90, 96, 108))
    im.rect(2, 2, 13, 8, (70, 200, 120))
    im.rect(3, 3, 12, 7, (30, 90, 60))
    for x in range(4, 12, 2):
        im.set(x, 5, (160, 255, 190))
    for y in (10, 12):
        for x in range(3, 13, 3):
            im.rect(x, y, x + 1, y, (200, 204, 212))
    return im


def counter_top(accent):
    im = solid((232, 228, 220), 23, 3)
    im.border(accent)
    im.rect(2, 2, 13, 13, (244, 240, 232))
    im.disc(7.5, 7.5, 3.2, (214, 218, 224))
    im.disc(7.5, 7.5, 2.2, (246, 246, 250))
    return im


def counter_side(accent):
    im = solid((60, 40, 32), 24, 4)
    im.rect(0, 0, 15, 2, accent)
    im.rect(0, 13, 15, 15, (30, 22, 20))
    return im


def dish_return():
    im = solid((150, 156, 164), 25, 4)
    im.border((90, 96, 106))
    im.rect(2, 2, 13, 13, (120, 126, 136))
    for k in range(3):
        im.disc(5 + 3 * k, 7, 2.2, (210, 214, 220))
        im.disc(5 + 3 * k, 7, 1.2, (150, 154, 160))
    im.rect(3, 11, 12, 12, (70, 120, 200))
    return im


def tray_rack():
    im = solid((110, 74, 44), 26, 5)
    im.border((70, 46, 28))
    for y in (3, 7, 11):
        im.rect(2, y, 13, y + 1, (200, 204, 212))
        im.rect(2, y + 1, 13, y + 1, (140, 144, 152))
    return im


def item_order_slip():
    im = Img((0, 0, 0, 0))
    im.rect(4, 1, 11, 14, (252, 250, 240, 255))
    for x in range(4, 12):
        im.set(x, 1, (210, 206, 190, 255))
    for y in (3, 5, 7, 9):
        im.rect(5, y, 10, y, (120, 110, 100, 255))
    im.rect(5, 11, 7, 12, (200, 40, 50, 255))
    return im


def item_plated_dish():
    im = Img((0, 0, 0, 0))
    im.disc(7.5, 8.5, 7, (180, 186, 196, 255))
    im.disc(7.5, 8.5, 6, (250, 250, 252, 255))
    im.disc(7.5, 8.5, 4, (226, 232, 238, 255))
    im.rect(5, 3, 10, 4, (240, 190, 60, 255))
    return im


def item_dirty_stack():
    im = Img((0, 0, 0, 0))
    for i, y in enumerate((11, 8, 5)):
        im.rect(2, y, 13, y + 2, (214, 218, 224, 255))
        im.rect(3, y + 1, 12, y + 1, (160, 164, 172, 255))
    for x, y in ((5, 6), (9, 9), (7, 12), (11, 6)):
        im.set(x, y, (120, 80, 40, 255))
    return im


def item_tray():
    im = Img((0, 0, 0, 0))
    im.rect(1, 6, 14, 12, (196, 200, 208, 255))
    im.rect(2, 7, 13, 11, (226, 230, 236, 255))
    im.rect(1, 6, 14, 6, (150, 154, 162, 255))
    im.rect(5, 4, 10, 5, (110, 114, 124, 255))
    return im


def item_cake():
    im = Img((0, 0, 0, 0))
    im.rect(3, 8, 12, 13, (250, 224, 230, 255))
    im.rect(3, 8, 12, 9, (255, 255, 250, 255))
    im.rect(3, 13, 12, 13, (190, 120, 140, 255))
    for x in (5, 8, 11):
        im.rect(x, 4, x, 7, (240, 60, 70, 255))
        im.set(x, 3, (255, 210, 60, 255))
    return im


def main():
    blocks = {
        "shabu_wall": shabu_wall(), "cherry_accent": cherry_accent(), "gold_trim": gold_trim(),
        "white_tile": white_tile(), "red_seat": red_seat(), "iron_hot_pot": iron_pot(),
        "shabu_table_top": table_top(), "shabu_table_side": table_side(),
        "veggie_bar": veggie_bar(), "drink_bar": drink_bar(),
        "restroom_marker": marker((80, 160, 230), "restroom"),
        "entrance_marker": marker((70, 190, 100), "entrance"),
        "break_room_marker": marker((230, 190, 50), "break"),
        "time_clock": time_clock(), "spill": spill(), "mess_obstacle": mess_obstacle(),
        "dirty_dishes": dirty_dishes(),
        "host_stand": host_stand(), "pos_terminal": pos_terminal(), "dish_return": dish_return(),
        "tray_rack": tray_rack(),
        "pass_counter_top": counter_top((236, 190, 40)), "pass_counter_side": counter_side((236, 190, 40)),
        "service_counter_top": counter_top((70, 160, 230)), "service_counter_side": counter_side((70, 160, 230)),
    }
    for kind in ("soup", "utensils", "veggie_crate", "drink_crate"):
        blocks["food_station_" + kind] = station_icon(kind)
    for name, im in blocks.items():
        im.save("block", name)

    items = {
        "raw_beef_plate": item_beef(), "raw_pork_plate": item_pork(), "raw_chicken_plate": item_chicken(),
        "seafood_plate": item_seafood(), "fried_buns": item_buns(), "sushi_plate": item_sushi(),
        "soup_refill": item_soup(), "utensils": item_utensils(),
        "veggie_crate": item_crate((60, 170, 60), (230, 120, 30), (100, 200, 80)),
        "drink_crate": item_crate((60, 130, 220), (230, 200, 60), (200, 60, 60)),
        "mop": item_mop(), "restaurant_deed": item_deed(),
        "order_slip": item_order_slip(), "plated_dish": item_plated_dish(),
        "dirty_plate_stack": item_dirty_stack(), "serving_tray": item_tray(), "birthday_cake": item_cake(),
    }
    for name, im in items.items():
        im.save("item", name)
    # mod icon (reuses the deed)
    icon = item_deed()
    write_png(os.path.join(ROOT, "icon.png"), icon.p)
    print("wrote %d block and %d item textures" % (len(blocks), len(items)))


if __name__ == "__main__":
    main()
