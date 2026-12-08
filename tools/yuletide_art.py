"""The ten Yuletide icons (Snobblemas 2026, CobbleTowers P60): one 32x32 crest per Yuletide.

Same toolkit and method as the Haunting crests (tools/haunting_art.py): smooth shapes lit as little reliefs at 4x, reduced to 32x32 by the most common
palette colour per 4x4 block. A Common Yuletide sits on a frost-blue medallion; a Rare one on a midnight-blue one ringed in gold with four small
five-pointed stars. No crosses anywhere (owner rule): stars have five points and no ribbon crosses a lid.
Writes art/icons/yuletide/<id>.png (ids are Yuletides.java's).
usage: python -I tools/yuletide_art.py            (writes the icons)
       python -I tools/yuletide_art.py preview.png (also writes a contact sheet, 8x)
"""

import importlib.util
import math
import os
import sys

_here = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location('haunting_art', os.path.join(_here, 'haunting_art.py'))
ha = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ha)   # by path: this runs isolated (python -I)
pa = ha.pa

OUT = os.path.join(_here, '..', 'art', 'icons', 'yuletide')
N = ha.N
Art, circle, ellipse, box, capsule, polygon = ha.Art, ha.circle, ha.ellipse, ha.box, ha.capsule, ha.polygon
union, sub, inter, outline, smooth_union = ha.union, ha.sub, ha.inter, ha.outline, ha.smooth_union

FROST = pa.ramp('16405e', '23608a', '3c86b4', '67b0dc', 'a9dcf6')
MIDNIGHT = pa.ramp('070d1f', '0e1934', '17264a', '223764', '33507f')
GOLD = ha.GOLD
SNOW = pa.ramp('7d93b2', 'a9bdd6', 'd2e0f0', 'ecf4fb', 'ffffff')
BERRY = pa.ramp('4a0a14', '86141f', 'c4222c', 'ee4a52', 'ff9aa0')
PINE = pa.ramp('10301c', '1d4f2c', '2f6b3f', '4f9a5a', '8fd39a')
FLAME = pa.ramp('9a3206', 'd8580e', 'f58a1c', 'ffc03a', 'fff0a8')
WOOD = ha.WOOD
COCOA = pa.ramp('2a140a', '4a2614', '6e3c22', '93583a', 'b87a58')
CREAM = pa.ramp('9a8f78', 'c6bba0', 'e6dcc4', 'f6efdd', 'ffffff')


def star_pts(cx, cy, r, inner=0.45, rot=-90):
    """A five-pointed star."""
    pts = []
    for i in range(10):
        rr = r if i % 2 == 0 else r * inner
        a = math.radians(rot + 36 * i)
        pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
    return pts


def small_star(a, cx, cy, size, ramp):
    a.layer(polygon(star_pts(cx, cy, size)), ramp, flat=4, box_hint=(int(cx - size) - 1, int(cy - size) - 1, int(cx + size) + 2, int(cy + size) + 2))


def medallion(rare):
    a = Art()
    a.layer(circle(64, 64, 60), GOLD if rare else FROST, depth=7)
    a.layer(circle(64, 64, 52), MIDNIGHT if rare else FROST, depth=16, inset=True)
    if rare:
        a.layer(outline(circle(64, 64, 47), 1.6), GOLD, flat=1)
        for x, y in ((12, 12), (116, 12), (12, 116), (116, 116)):
            small_star(a, x, y, 9, GOLD)
    return a


# ---- the glyphs (128 grid, 64,64 is the middle) ---------------------------------------------------------------------------------------------

def heart(cx, cy, s):
    lobes = union(circle(cx - s * .5, cy - s * .2, s * .55), circle(cx + s * .5, cy - s * .2, s * .55))
    point = polygon([(cx - s * 1.0, cy + s * .05), (cx + s * 1.0, cy + s * .05), (cx, cy + s * 1.15)])
    return smooth_union(lobes, point, s * .35)


def flame(cx, cy, w, h):
    """A teardrop flame: a round base drawn up to a point that leans a little to the right."""
    base = circle(cx, cy + h * .3, w)
    tip = polygon([(cx - w * .95, cy + h * .25), (cx + w * .95, cy + h * .25), (cx + w * .25, cy - h * .75)])
    return smooth_union(base, tip, w * .6)


def glyph_hearthglow(a):
    """A warm heart with a small flame glowing inside it."""
    a.layer(heart(64, 66, 34), BERRY, depth=22)
    a.layer(flame(64, 70, 11, 24), FLAME, depth=10)
    a.layer(flame(64, 76, 5, 11), FLAME, flat=4)


def glyph_cocoa(a):
    """A mug of cocoa with a marshmallow and a curl of steam."""
    mug = smooth_union(box(36, 52, 84, 100), circle(60, 100, 6), 6)
    handle = sub(circle(90, 74, 14), circle(90, 74, 7))
    a.layer(union(mug, handle), BERRY, depth=12)
    a.layer(box(40, 52, 80, 60), COCOA, flat=2)
    a.layer(box(52, 47, 66, 57), CREAM, depth=4)
    for i, (x, y) in enumerate(((56, 38), (62, 28), (56, 18))):
        a.layer(circle(x, y, 4.5 - i * .8), SNOW, flat=3)


def bell(cx, cy, s):
    dome = smooth_union(ellipse(cx, cy - s * .2, s * .62, s * .75), box(cx - s, cy + s * .35, cx + s, cy + s * .55), s * .4)
    return dome


def glyph_jingle(a):
    """A gold bell with a red bow on top and its clapper showing."""
    a.layer(bell(64, 70, 36), GOLD, depth=20)
    a.layer(circle(64, 102, 7), GOLD, depth=5)
    a.layer(union(ellipse(50, 30, 13, 8), ellipse(78, 30, 13, 8)), BERRY, depth=6)
    a.layer(circle(64, 31, 6), BERRY, flat=3)


def glyph_peppermint(a):
    """A round peppermint: red and white swirl, wrapped ends at the sides."""
    def swirl(x, y, tone, col):
        ang = math.atan2(y - 64, x - 64) + math.hypot(x - 64, y - 64) / 14
        return BERRY[max(1, tone)] if math.sin(ang * 3) > 0 else SNOW[max(2, tone)]
    for sx in (-1, 1):
        a.layer(polygon([(64 + sx * 34, 64), (64 + sx * 54, 48), (64 + sx * 54, 80)]), CREAM, depth=6)
    a.layer(circle(64, 64, 34), SNOW, depth=24, fn=swirl)


def glyph_mitten(a):
    """A red mitten with a thick white cuff and a thumb."""
    hand = smooth_union(ellipse(66, 52, 24, 32), ellipse(38, 60, 10, 16), 12)
    a.layer(hand, BERRY, depth=18)
    a.layer(box(42, 80, 90, 104), SNOW, depth=8)
    for x in (50, 62, 74, 84):
        a.layer(circle(x, 92, 3), SNOW, flat=1)


def glyph_snowball(a):
    """A big snowball in flight, two smaller ones behind it, with speed streaks."""
    for (x, y, r) in ((32, 44, 10), (44, 32, 7)):
        a.layer(circle(x, y, r), SNOW, depth=8)
    for i in range(3):
        a.layer(capsule(24 + i * 6, 74 + i * 12, 46 + i * 6, 66 + i * 12, 2.2), FROST, flat=4)
    a.layer(circle(74, 72, 30), SNOW, depth=24)


def glyph_fireside(a):
    """A crackling fire on two crossed-over logs seen side on (laid flat, not a cross), sparks rising."""
    a.layer(capsule(30, 96, 98, 96, 9), WOOD, depth=8)
    a.layer(capsule(38, 84, 90, 84, 8), WOOD, depth=8)
    a.layer(flame(64, 54, 22, 40), FLAME, depth=18)
    a.layer(flame(64, 64, 10, 20), FLAME, flat=4)
    for x, y in ((40, 30), (86, 24), (96, 44)):
        a.layer(circle(x, y, 3), FLAME, flat=3)


def glyph_sleigh(a):
    """Two gold bells side by side, tied together at the top with a red ribbon bow (no bar to hang from)."""
    for (x, y, tilt) in ((46, 74, -1), (82, 74, 1)):
        a.layer(bell(x, y, 22), GOLD, depth=14)
        a.layer(circle(x, y + 22, 4.5), GOLD, flat=1)
    a.layer(union(ellipse(52, 38, 12, 7), ellipse(76, 38, 12, 7)), BERRY, depth=6)
    a.layer(circle(64, 40, 6), BERRY, flat=3)
    a.layer(capsule(60, 44, 52, 54, 3), BERRY, flat=2)
    a.layer(capsule(68, 44, 76, 54, 3), BERRY, flat=2)


def glyph_north_star(a):
    """A large five-pointed gold star with a soft glow."""
    a.layer(circle(64, 64, 40), MIDNIGHT, flat=4)
    a.layer(polygon(star_pts(64, 66, 42, 0.46)), GOLD, depth=16)
    a.layer(polygon(star_pts(64, 66, 14, 0.46)), GOLD, flat=4)


def glyph_gift_of_snow(a):
    """A present seen from the front: frost-blue paper, one gold ribbon band, a bow, snow on the lid."""
    a.layer(box(30, 54, 98, 104), FROST, depth=14)
    a.layer(box(26, 44, 102, 58), FROST, depth=8)
    a.layer(box(58, 44, 70, 104), GOLD, depth=6)
    a.layer(union(ellipse(50, 36, 14, 9), ellipse(78, 36, 14, 9)), GOLD, depth=6)
    a.layer(circle(64, 38, 6), GOLD, flat=4)
    a.layer(smooth_union(ellipse(40, 45, 12, 4), ellipse(88, 45, 12, 4), 8), SNOW, flat=4)


GLYPHS = {
    'hearthglow': (False, glyph_hearthglow), 'cocoa_warmth': (False, glyph_cocoa), 'jingle': (False, glyph_jingle),
    'peppermint': (False, glyph_peppermint), 'mitten_guard': (False, glyph_mitten), 'snowball_volley': (False, glyph_snowball),
    'fireside': (False, glyph_fireside), 'sleigh_bells': (False, glyph_sleigh),
    'north_star': (True, glyph_north_star), 'gift_of_snow': (True, glyph_gift_of_snow),
}


def render(name):
    rare, glyph = GLYPHS[name]
    a = medallion(rare)
    glyph(a)
    for y in range(N):
        for x in range(N):
            if math.hypot(x + 0.5 - 64, y + 0.5 - 64) > 60:
                a.px[y][x] = None
    c = a.reduce()
    c.outline()
    return c.rows()


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    for name in GLYPHS:
        with open(os.path.join(OUT, name + '.png'), 'wb') as f:
            f.write(pa.png_bytes(render(name)))
    print('wrote', len(GLYPHS), 'icons to', os.path.normpath(OUT))
    if len(sys.argv) > 1:
        scale, names = 8, list(GLYPHS)
        grids = {n: render(n) for n in names}
        sheet = []
        for y in range(pa.SIZE * scale):
            row = []
            for n in names:
                for x in range(pa.SIZE * scale):
                    p = grids[n][y // scale][x // scale]
                    row.append(p if p[3] else (13, 34, 48, 255))
            sheet.append(row)
        with open(sys.argv[1], 'wb') as f:
            f.write(pa.png_bytes(sheet))
