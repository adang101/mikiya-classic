#!/usr/bin/env python3
"""Generates the 64x64 chef overlay (white hat band + white coat/apron) in the vanilla villager UV layout.

Usage: python3 tools/generate_chef_texture.py   (needs Pillow)
"""
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "common", "src", "main", "resources",
                   "assets", "mikiya", "textures", "entity", "chef_overlay.png")

WHITE = (244, 244, 240, 255)
SHADE = (222, 222, 218, 255)
BUTTON = (120, 120, 120, 255)

img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
px = img.load()


def rect(x0, y0, x1, y1, c):
    for y in range(y0, y1):
        for x in range(x0, x1):
            px[x, y] = c


# hat box: texOffs(32,0), 8x10x8. top face and the upper 3 rows of every side face
rect(40, 0, 48, 8, WHITE)
for x0 in (32, 40, 48, 56):
    rect(x0, 8, x0 + 8, 11, WHITE)
    rect(x0, 10, x0 + 8, 11, SHADE)

# jacket box: texOffs(0,38), 8x18x6 -> coat covering the whole body
rect(6, 38, 22, 44, WHITE)  # top + bottom
rect(0, 44, 28, 62, WHITE)  # sides, front, back
rect(0, 44, 6, 62, SHADE)   # right side
rect(14, 44, 20, 62, SHADE)  # left side
# front buttons
for y in (47, 51, 55):
    px[9, y] = BUTTON
    px[10, y] = BUTTON
os.makedirs(os.path.dirname(OUT), exist_ok=True)
img.save(OUT)
print("wrote", OUT)
