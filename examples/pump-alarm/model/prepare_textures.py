# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
"""Prepares the pump model's textures from CC0 ambientCG material sets (see README.md in this directory).

Usage: python3 prepare_textures.py <ambientCG download dir> <output dir>

The download dir holds one directory per set, unzipped from https://ambientcg.com/get?file=<Set>_1K-JPG.zip:
PaintedMetal002, PaintedMetal004, Metal009, Rubber004 and Concrete031. Writes JPEGs: a colour map per paint, normal maps (OpenGL
convention, as glTF wants) and roughness-metallic maps (green: roughness, blue: metalness, as glTF wants).
Needs Pillow.
"""

import colorsys
import os
import sys

from PIL import Image, ImageEnhance


def load(src, name, kind):
    return Image.open(os.path.join(src, name, f"{name}_1K-JPG_{kind}.jpg"))


def save(img, out, name, size, quality=85):
    img = img.convert("RGB").resize((size, size), Image.LANCZOS)
    img.save(os.path.join(out, name), "JPEG", quality=quality, optimize=True, progressive=False)


def rough_metal(src, name, size, metal_default=0, min_rough=0):
    r = load(src, name, "Roughness").convert("L").resize((size, size), Image.LANCZOS)
    # Raise the floor of the roughness: factory paint is satin, not wet.
    r = r.point(lambda v: int(min_rough + v * (255 - min_rough) / 255))
    try:
        m = load(src, name, "Metalness").convert("L").resize((size, size), Image.LANCZOS)
    except FileNotFoundError:
        m = Image.new("L", (size, size), metal_default)
    return Image.merge("RGB", (Image.new("L", (size, size), 255), r, m))


def recolour(img, hue, sat_scale, value_scale, keep_below_sat=0.25):
    """Moves the paint's hue to [hue] (0-1) and scales its saturation and value; pixels with little saturation
    (bare metal in the chips, rust stays brown because it is checked by hue distance) are left alone."""
    px = img.convert("RGB").load()
    w, h = img.size
    out = Image.new("RGB", (w, h))
    po = out.load()
    for y in range(h):
        for x in range(w):
            r, g, b = (c / 255 for c in px[x, y])
            hh, s, v = colorsys.rgb_to_hsv(r, g, b)
            if s >= keep_below_sat and (abs(hh - SRC_HUE[0]) < 0.12 or abs(hh - SRC_HUE[0]) > 0.88):
                hh, s, v = hue, min(1.0, s * sat_scale), min(1.0, v * value_scale)
            po[x, y] = tuple(int(c * 255 + 0.5) for c in colorsys.hsv_to_rgb(hh, s, v))
    return out


SRC_HUE = [0.0]


def main(src, out):
    os.makedirs(out, exist_ok=True)
    # Blue paint (casing, motor, bracket): PaintedMetal002 as it is, a little darker and less saturated.
    blue = load(src, "PaintedMetal002", "Color").convert("RGB")
    blue_c = ImageEnhance.Color(ImageEnhance.Brightness(blue).enhance(0.8)).enhance(0.65)
    # Calm the wear down: most of the surface is the plain paint, the set's chips and scratches show through faintly.
    blue_c = Image.blend(Image.new("RGB", blue_c.size, (34, 62, 128)), blue_c, 0.45)
    save(blue_c, out, "paint_blue_color.jpg", 1024)
    save(load(src, "PaintedMetal002", "NormalGL"), out, "paint_normal.jpg", 512)
    save(rough_metal(src, "PaintedMetal002", 512, min_rough=90), out, "paint_rm.jpg", 512)
    # Grey paint (base plate): the same set without colour, darker.
    grey = ImageEnhance.Brightness(ImageEnhance.Color(blue).enhance(0.0)).enhance(0.75)
    grey = Image.blend(Image.new("RGB", grey.size, (58, 60, 62)), grey, 0.5)
    save(grey, out, "paint_grey_color.jpg", 512)
    # Safety orange (coupling guard): PaintedMetal004's red paint moved to orange.
    SRC_HUE[0] = 0.0
    red = load(src, "PaintedMetal004", "Color").convert("RGB").resize((512, 512), Image.LANCZOS)
    orange = recolour(red, 0.075, 1.0, 1.05)
    save(Image.blend(Image.new("RGB", orange.size, (214, 96, 24)), orange, 0.5), out, "paint_orange_color.jpg", 512)
    save(load(src, "PaintedMetal004", "NormalGL"), out, "paint_orange_normal.jpg", 512)
    save(rough_metal(src, "PaintedMetal004", 512, min_rough=90), out, "paint_orange_rm.jpg", 512)
    # Bare, brushed steel (shaft, flange faces, bolts, nameplate).
    save(load(src, "Metal009", "Color"), out, "steel_color.jpg", 512)
    save(load(src, "Metal009", "NormalGL"), out, "steel_normal.jpg", 512)
    save(rough_metal(src, "Metal009", 512, 255), out, "steel_rm.jpg", 512)
    # Rubber (coupling insert, vibration pads).
    save(load(src, "Rubber004", "Color"), out, "rubber_color.jpg", 256)
    save(load(src, "Rubber004", "NormalGL"), out, "rubber_normal.jpg", 256)
    save(rough_metal(src, "Rubber004", 256, 0), out, "rubber_rm.jpg", 256)
    # Weathered concrete (the pads), a little darker.
    save(ImageEnhance.Brightness(load(src, "Concrete031", "Color").convert("RGB")).enhance(0.85), out, "concrete_color.jpg", 512)
    save(load(src, "Concrete031", "NormalGL"), out, "concrete_normal.jpg", 256)
    save(rough_metal(src, "Concrete031", 256, 0), out, "concrete_rm.jpg", 256)
    # A soft contact shadow round a pad: black, its alpha falling off from the middle (made here, from no source).
    size = 128
    shadow = Image.new("RGBA", (size, size))
    px = shadow.load()
    for y in range(size):
        for x in range(size):
            # Distance outside an inner rectangle, as a fraction of the margin: 0 inside, 1 at the edge.
            dx = max(0.0, abs(x + 0.5 - size / 2) / (size / 2) - 0.6) / 0.4
            dy = max(0.0, abs(y + 0.5 - size / 2) / (size / 2) - 0.6) / 0.4
            d = min(1.0, (dx * dx + dy * dy) ** 0.5)
            px[x, y] = (0, 0, 0, int(200 * (1 - d) ** 2))
    shadow.save(os.path.join(out, "contact_shadow.png"), optimize=True)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
