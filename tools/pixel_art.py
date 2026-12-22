"""The art for AscensionLib's reskinned items, drawn in code: 32x32 pixel art for the wallet currencies, the Tower Mark and the AscensionDex.

Used by tools/build_resourcepack.py (pure Python, no libraries, so a clean checkout reproduces the same pictures byte for byte). Each icon is a function
that draws on a Canvas; nothing is random except seeded grain, so the output never changes between runs. The look is shared: a dark warm outline
(the same 1b120d as the old art), a five-step colour ramp per material lit from the top left, a light rim and a few bright specular pixels.

usage (preview): python -I tools/pixel_art.py out.png     writes every icon side by side at 8x for a quick look
"""
import math
import random
import struct
import sys
import zlib

SIZE = 32
OUTLINE = (0x1b, 0x12, 0x0d, 255)


def rgb(hex_text):
    return (int(hex_text[0:2], 16), int(hex_text[2:4], 16), int(hex_text[4:6], 16), 255)


def ramp(*hexes):
    """Dark to light."""
    return [rgb(h) for h in hexes]


class Canvas:
    def __init__(self):
        self.px = [[None] * SIZE for _ in range(SIZE)]

    def set(self, x, y, color):
        if 0 <= x < SIZE and 0 <= y < SIZE:
            self.px[y][x] = color

    def get(self, x, y):
        return self.px[y][x] if 0 <= x < SIZE and 0 <= y < SIZE else None

    def poly(self, points, color):
        """Fills a polygon (even-odd), sampling at pixel centres."""
        ys = [p[1] for p in points]
        for y in range(max(0, int(min(ys))), min(SIZE, int(math.ceil(max(ys))) + 1)):
            cy = y + 0.5
            xs = []
            for i in range(len(points)):
                (x1, y1), (x2, y2) = points[i], points[(i + 1) % len(points)]
                if (y1 <= cy < y2) or (y2 <= cy < y1):
                    xs.append(x1 + (cy - y1) * (x2 - x1) / (y2 - y1))
            xs.sort()
            for i in range(0, len(xs) - 1, 2):
                for x in range(int(math.floor(xs[i] + 0.5)), int(math.floor(xs[i + 1] + 0.5))):
                    self.set(x, y, color)

    def sphere(self, cx, cy, r, colors, light=(-0.55, -0.65), ry=None):
        """A lit ball: five quantised tones by a simple lambert term, so it reads as round."""
        ry = ry or r
        lx, ly = light
        lz = math.sqrt(max(0.0, 1 - lx * lx - ly * ly))
        for y in range(SIZE):
            for x in range(SIZE):
                dx, dy = (x + 0.5 - cx) / r, (y + 0.5 - cy) / ry
                d2 = dx * dx + dy * dy
                if d2 > 1:
                    continue
                nz = math.sqrt(1 - d2)
                lam = max(0.0, dx * lx + dy * ly + nz * lz)
                tone = min(len(colors) - 1, int(lam * len(colors) * 0.95 + 0.15))
                self.set(x, y, colors[tone])

    def disc(self, cx, cy, r, color, ry=None):
        ry = ry or r
        for y in range(SIZE):
            for x in range(SIZE):
                if ((x + 0.5 - cx) / r) ** 2 + ((y + 0.5 - cy) / ry) ** 2 <= 1:
                    self.set(x, y, color)

    def ring(self, cx, cy, r, thickness, color, ry=None, only=None):
        """An annulus; `only` is a function (x, y) -> bool to draw just a part of it (the half behind a ball, say)."""
        ry = ry or r
        for y in range(SIZE):
            for x in range(SIZE):
                d = math.sqrt(((x + 0.5 - cx) / r) ** 2 + ((y + 0.5 - cy) / ry) ** 2)
                if 1 - thickness / r <= d <= 1 and (only is None or only(x, y)):
                    self.set(x, y, color)

    def line(self, x1, y1, x2, y2, color):
        steps = int(max(abs(x2 - x1), abs(y2 - y1))) * 2 + 1
        for i in range(steps + 1):
            t = i / steps
            self.set(int(round(x1 + (x2 - x1) * t)), int(round(y1 + (y2 - y1) * t)), color)

    def sparkle(self, x, y, color, arm=2, core=None):
        self.set(x, y, core or color)
        for i in range(1, arm + 1):
            for dx, dy in ((i, 0), (-i, 0), (0, i), (0, -i)):
                self.set(x + dx, y + dy, color)

    def outline(self, color=OUTLINE):
        """A one pixel dark edge around everything drawn, so every icon reads against any background."""
        marks = []
        for y in range(SIZE):
            for x in range(SIZE):
                if self.px[y][x] is None:
                    if any(self.get(x + dx, y + dy) is not None and self.get(x + dx, y + dy) != color for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                        marks.append((x, y))
        for x, y in marks:
            self.px[y][x] = color

    def rows(self):
        return [[p if p is not None else (0, 0, 0, 0) for p in row] for row in self.px]


# ---- shared helpers ----------------------------------------------------------------------------------------------------------------------

def speckle(c, seed, region, light, dark, count):
    """A few grains of lighter and darker colour inside what is already drawn, for a worked, grainy surface."""
    rnd = random.Random(seed)
    x0, y0, x1, y1 = region
    for _ in range(count):
        x, y = rnd.randint(x0, x1), rnd.randint(y0, y1)
        if c.get(x, y) is not None and c.get(x, y) != OUTLINE:
            c.set(x, y, light if rnd.random() < 0.5 else dark)


# ---- the icons ---------------------------------------------------------------------------------------------------------------------------

GOLD = ramp('7a4f12', 'b07a1e', 'd9a441', 'f2c765', 'fff3b0')


def resonance_dust():
    c = Canvas()
    rnd = random.Random(101)
    # a low, wide mound of glowing grains, each grain lit by its height and by how far left it sits
    for row in range(7):
        width = 20 - row * 3
        for i in range(width):
            x = 16 - width // 2 + i
            y = 26 - row * 2 + rnd.choice((0, 0, 1))
            lit = 2 + (1 if row >= 2 else 0) + (1 if x < 13 else 0) - (1 if x > 19 else 0) - (1 if row == 0 else 0)
            c.set(x, y, GOLD[max(0, min(4, lit))])
            c.set(x, y + 1, GOLD[max(0, min(4, lit - 1))])
    # a scatter of loose grains around the base
    for (x, y, t) in [(5, 27, 2), (27, 26, 2), (8, 28, 1), (24, 28, 1), (11, 29, 2)]:
        c.set(x, y, GOLD[t])
    # motes rising from the top, and two small sparkles
    for (x, y, t) in [(12, 12, 3), (20, 11, 4), (15, 7, 3), (23, 16, 3), (9, 17, 2), (18, 15, 4)]:
        c.set(x, y, GOLD[t])
    c.sparkle(16, 10, GOLD[3], arm=2, core=GOLD[4])
    c.sparkle(24, 6, GOLD[3], arm=1, core=GOLD[4])
    c.outline()
    return c


BLUE = ramp('1d3f6e', '2f6fb5', '4f9ad9', '8cc6f2', 'e6f6ff')


def facet():
    c = Canvas()
    # a brilliant cut seen from the side: table and crown on top, pavilion below the girdle
    crown = [
        ([(11, 7), (21, 7), (19, 12), (13, 12)], 3),
        ([(8, 12), (11, 7), (13, 12)], 2),
        ([(21, 7), (24, 12), (19, 12)], 1),
    ]
    for pts, tone in crown:
        c.poly(pts, BLUE[tone])
    pav = [
        ([(8, 12), (13, 12), (16, 27)], 1),
        ([(13, 12), (16, 12), (16, 27)], 3),
        ([(16, 12), (19, 12), (16, 27)], 2),
        ([(19, 12), (24, 12), (16, 27)], 0),
    ]
    for pts, tone in pav:
        c.poly(pts, BLUE[tone])
    # girdle line and facet edges
    for x in range(8, 25):
        c.set(x, 12, BLUE[1])
    c.line(13, 12, 11, 7, BLUE[1]); c.line(19, 12, 21, 7, BLUE[0])
    # light along the table and a glint
    for x in range(12, 21):
        c.set(x, 8, BLUE[4])
    c.set(10, 10, BLUE[4]); c.set(9, 11, BLUE[3])
    c.sparkle(23, 5, BLUE[3], arm=2, core=BLUE[4])
    c.outline()
    return c


CORE = ramp('5b140c', '8f2f1c', 'c9501f', 'e8793c', 'ffb98a')


def ascension_core():
    c = Canvas()
    ring_col = ramp('7a4f12', 'b07a1e', 'd9a441', 'f2c765', 'fff3b0')

    def behind(x, y):
        return y < 16.5

    def front(x, y):
        return y >= 16.5

    # the orbit ring: its far half goes behind the ball, its near half in front
    c.ring(16, 16, 14, 1.6, ring_col[1], ry=5, only=behind)
    c.sphere(16, 16, 9.5, CORE)
    # a hot heart showing through, and a light rim
    c.sphere(14.5, 14.5, 3.4, ramp('ffb98a', 'ffd2ae', 'ffe6cc', 'fff3e4', 'ffffff'))
    c.ring(16, 16, 9.5, 1.0, CORE[2], only=lambda x, y: x > 17 and y > 17)
    c.ring(16, 16, 14, 1.8, ring_col[3], ry=5, only=front)
    c.ring(16, 16, 14, 0.9, ring_col[4], ry=5, only=lambda x, y: front(x, y) and x < 14)
    c.sparkle(25, 8, ring_col[3], arm=2, core=ring_col[4])
    c.outline()
    return c


PURPLE = ramp('2b1850', '4d2f7a', '8c63c7', 'b690ea', 'efe0ff')


def unique_fragment():
    c = Canvas()

    def shard(cx, top, bottom, half, tones):
        mid = top + (bottom - top) * 0.28
        c.poly([(cx, top), (cx - half, mid), (cx, mid + 2)], PURPLE[tones[0]])
        c.poly([(cx, top), (cx, mid + 2), (cx + half, mid)], PURPLE[tones[1]])
        c.poly([(cx - half, mid), (cx, mid + 2), (cx, bottom)], PURPLE[tones[2]])
        c.poly([(cx, mid + 2), (cx + half, mid), (cx, bottom)], PURPLE[tones[3]])
        c.line(cx, top, cx, bottom, PURPLE[tones[1]])

    shard(21, 10, 29, 4.5, (3, 2, 1, 0))      # the small shard behind, right
    shard(13, 3, 28, 6.5, (4, 3, 2, 1))        # the big one in front, left
    c.line(11, 8, 10, 14, PURPLE[4])
    c.sparkle(23, 7, PURPLE[3], arm=2, core=PURPLE[4])
    c.set(18, 18, PURPLE[4])
    c.outline()
    return c


MAGENTA = ramp('5a1e55', '8e2f86', 'c64fb8', 'ec86dd', 'ffd6f6')


def unique_catalyst():
    c = Canvas()
    # an eight pointed star with a bright heart, a small cage of light around it
    def star(r_out, r_in, points=8, rot=-math.pi / 2):
        pts = []
        for i in range(points * 2):
            r = r_out if i % 2 == 0 else r_in
            a = rot + i * math.pi / points
            pts.append((16 + r * math.cos(a), 16 + r * math.sin(a)))
        return pts

    c.poly(star(14, 5.2), MAGENTA[1])
    c.poly(star(12, 4.4), MAGENTA[2])
    c.poly(star(9.5, 3.8, rot=-math.pi / 2 + math.pi / 8), MAGENTA[3])
    c.sphere(16, 16, 5.2, ramp('ffd6f6', 'ffe6fa', 'fff0fc', 'fff8fe', 'ffffff'))
    # lit edges on the upper left arms, shaded lower right
    for (x, y) in [(16, 3), (15, 4), (6, 8), (5, 9), (3, 15), (4, 14)]:
        c.set(x, y, MAGENTA[4])
    c.sparkle(25, 6, MAGENTA[3], arm=2, core=MAGENTA[4])
    c.sparkle(7, 25, MAGENTA[3], arm=1, core=MAGENTA[4])
    c.outline()
    return c


STEEL = ramp('3a4a52', '5d7480', '8ca2ad', 'bccdd6', 'f2f8fb')
LENS = ramp('1f4a2a', '2f6f3f', '4f9a52', '8fd18a', 'dcffd2')


def scouter():
    c = Canvas()
    # the earpiece the lens hangs from: a small steel box with a lamp, and a stem up to the bezel
    c.poly([(2, 22), (9, 22), (9, 29), (2, 29)], STEEL[1])
    for x in range(2, 10): c.set(x, 22, STEEL[3])
    for y in range(22, 30): c.set(2, y, STEEL[3])
    for x in range(2, 10): c.set(x, 29, STEEL[0])
    c.disc(5.5, 25.5, 1.6, LENS[1]); c.set(5, 25, LENS[4])
    c.poly([(8, 20), (12, 19), (14, 23), (10, 24)], STEEL[2])
    c.line(9, 23, 13, 20, STEEL[0])
    # lens: a steel bezel, the glass lit green, a reticle and glare
    c.sphere(19, 14, 11, STEEL)
    c.sphere(19, 14, 8, LENS, light=(-0.45, -0.7))
    c.ring(19, 14, 5.2, 0.9, LENS[0])
    c.line(19, 8, 19, 20, LENS[0]); c.line(13, 14, 25, 14, LENS[0])
    c.disc(19, 14, 1.6, LENS[4])
    c.poly([(14, 9), (17, 7), (18, 8), (15, 11)], LENS[4])
    c.set(15, 8, (255, 255, 255, 255))
    for (x, y) in [(19, 4), (19, 24), (9, 14), (29, 14)]:
        c.set(x, y, STEEL[4]); c.set(x, y + 1, STEEL[0])
    c.sparkle(27, 5, LENS[3], arm=2, core=LENS[4])
    c.outline()
    return c


def ascension_sigil():
    c = Canvas()
    c.sphere(16, 16, 13.5, GOLD, light=(-0.4, -0.7))
    c.disc(16, 16, 10.8, GOLD[0])
    c.sphere(16, 16, 10, ramp('6a420e', '8a5a14', 'a8741c', 'c4902b', 'd9a441'), light=(0.4, 0.7))
    c.ring(16, 16, 10, 0.9, GOLD[3], only=lambda x, y: x + y < 32)

    def star(outer, inner):
        pts = []
        for i in range(8):
            r = outer if i % 2 == 0 else inner
            a = -math.pi / 2 + i * math.pi / 4
            pts.append((16 + r * math.cos(a), 16 + r * math.sin(a)))
        return pts

    c.poly(star(9, 3.2), GOLD[0])           # a dark engraved edge
    c.poly(star(7.6, 2.8), GOLD[3])         # the star itself, bright
    # the lit top-left arms and shaded lower-right ones
    for (x, y) in [(16, 9), (16, 10), (9, 16), (10, 16), (11, 11), (12, 12)]:
        c.set(x, y, GOLD[4])
    for (x, y) in [(16, 22), (16, 23), (22, 16), (23, 16), (20, 20), (21, 21)]:
        c.set(x, y, GOLD[2])
    c.sphere(16, 16, 2.8, ramp('7a2a12', 'b0501f', 'e8793c', 'ffb98a', 'ffffff'))
    for k in range(12):
        a = k * math.pi / 6
        x, y = 16 + 12.2 * math.cos(a), 16 + 12.2 * math.sin(a)
        c.set(int(x), int(y), GOLD[0] if k % 2 else GOLD[4])
    c.outline()
    return c


STONE = ramp('6e6648', 'a89f7e', 'c9c19f', 'e8e1c9', 'fffbe8')


def tower_mark():
    c = Canvas()
    # a bevelled stone seal: light along the top and left, shadow along the bottom and right
    c.poly([(4, 7), (7, 4), (25, 4), (28, 7), (28, 25), (25, 28), (7, 28), (4, 25)], STONE[2])
    c.poly([(5, 8), (8, 5), (24, 5), (27, 8), (27, 24), (24, 27), (8, 27), (5, 24)], STONE[3])
    for i in range(8, 25): c.set(i, 5, STONE[4])
    for i in range(8, 25): c.set(i, 27, STONE[1])
    for j in range(8, 25): c.set(5, j, STONE[4]); c.set(27, j, STONE[1])
    c.set(8, 6, STONE[4]); c.set(6, 8, STONE[4]); c.set(24, 26, STONE[0]); c.set(26, 24, STONE[0])
    # the tower, engraved: battlements, tower body, a window and a door, on a base
    ink = STONE[0]
    for (x0, x1) in [(10, 12), (14, 16), (18, 20), (22, 24)]:
        for x in range(x0, x1 + 1):
            for y in range(9, 12): c.set(x, y, ink)
    for x in range(10, 25):
        for y in range(12, 14): c.set(x, y, ink)
    for x in range(11, 24):
        for y in range(14, 24): c.set(x, y, ink)
    for x in range(14, 20):
        for y in range(16, 20): c.set(x, y, STONE[3])   # window
    c.set(14, 16, STONE[4]); c.set(15, 16, STONE[4])
    for x in range(14, 20):
        for y in range(20, 24): c.set(x, y, STONE[3])
    for x in range(14, 20): c.set(x, 20, STONE[4])    # door
    for x in range(9, 26):
        for y in range(24, 26): c.set(x, y, ink)
    # a worn, grainy stone
    speckle(c, 7, (6, 6, 26, 26), STONE[4], STONE[1], 26)
    c.outline()
    return c


def ascension_dex():
    c = Canvas()
    RED = ramp('5c1620', '8a1f2b', 'b72e3d', 'd23a46', 'ff9aa0')
    SCR = ramp('1a3e5c', '2a79a8', '56c1f4', '9ee0ff', 'eaf8ff')
    # body: a rounded handheld, lit from the top left
    c.poly([(4, 4), (28, 4), (29, 5), (29, 27), (28, 28), (4, 28), (3, 27), (3, 5)], RED[3])
    for x in range(4, 29): c.set(x, 5, RED[4]); c.set(x, 27, RED[1])
    for y in range(5, 28): c.set(4, y, RED[4]); c.set(28, y, RED[1])
    for x in range(4, 29): c.set(x, 28, RED[0])
    # the lens (top left): a ring and a glowing blue light
    c.disc(9, 9, 3.6, (60, 60, 75, 255))
    c.sphere(9, 9, 2.8, SCR)
    c.set(8, 8, SCR[4])
    # three lamps
    for x, col in ((16, 'f2cf3a'), (20, 'ff5a4a'), (24, '52c24a')):
        c.disc(x, 8, 1.6, rgb('2c2c3a')); c.disc(x, 8, 1.0, rgb(col))
    # the screen: dark frame, glass, a glare and a star
    c.poly([(7, 13), (25, 13), (25, 24), (7, 24)], rgb('1b2330'))
    for y in range(14, 23):
        for x in range(8, 25):
            t = 2 + (1 if y < 17 else 0) - (1 if y > 20 else 0)
            c.set(x, y, SCR[max(0, min(4, t))])
    c.poly([(8, 14), (13, 14), (9, 19), (8, 19)], SCR[4])
    c.sparkle(19, 17, SCR[4], arm=2)
    for x in range(8, 25): c.set(x, 22, SCR[1])
    # d-pad and two keys under the screen
    for (x, y) in [(10, 26), (9, 26), (11, 26)]: c.set(x, y, RED[0])
    c.set(10, 25, RED[0]); c.set(10, 27, RED[0])
    c.disc(20, 26, 1.1, rgb('2c2c3a')); c.disc(24, 26, 1.1, rgb('2c2c3a'))
    c.outline()
    return c


VIOLET = ramp('3a1f6b', '6a3fb0', '9b6bd9', 'c9a2ff', 'f3eaff')
GLASS = ramp('4a6a86', '7fa3c4', 'aecbe3', 'd8ebf7', 'ffffff')
BRASS = ramp('5a3c10', '8a5a14', 'b98a2c', 'e3b84f', 'fff0b0')


def rank_respec():
    c = Canvas()
    # The Hourglass of Undoing: brass caps, a glass body, and violet sand that rises: a full upper bulb, a thin stream
    # going up through the neck, and grains lifting off a nearly empty lower bulb.
    top = [(9, 6), (23, 6), (17.5, 15), (14.5, 15)]
    bottom = [(14.5, 17), (17.5, 17), (23, 26), (9, 26)]
    c.poly(top, GLASS[2]); c.poly(bottom, GLASS[2])
    c.poly([(10, 7), (14, 7), (14.5, 14), (13.5, 14)], GLASS[4])           # a lit strip down the left of the upper bulb
    # sand in the upper bulb (lit from the left, shaded to the right)
    for y in range(8, 15):
        half = 6.0 - (y - 6) * 0.65
        for x in range(int(16 - half), int(16 + half) + 1):
            tone = 3 if x < 14 else 2 if x < 18 else 1
            if y > 9 or (x > 12 and x < 20): c.set(x, y, VIOLET[tone])
    # the stream through the neck and the lower bulb: a little sand, and grains rising
    c.line(16, 15, 16, 17, VIOLET[3])
    for (x, y, t) in [(14, 24, 2), (15, 24, 3), (16, 24, 3), (17, 24, 2), (18, 24, 1), (15, 23, 3), (16, 23, 3), (17, 23, 2), (16, 22, 3)]:
        c.set(x, y, VIOLET[t])
    for (x, y, t) in [(12, 21, 3), (19, 20, 4), (14, 19, 4), (18, 18, 3)]:
        c.set(x, y, VIOLET[t])
    # brass caps and two posts
    for y in range(3, 6):
        for x in range(8, 25): c.set(x, y, BRASS[3 if y == 3 else 2 if y == 4 else 1])
    for y in range(27, 30):
        for x in range(8, 25): c.set(x, y, BRASS[3 if y == 27 else 2 if y == 28 else 1])
    for y in range(6, 27):
        c.set(8, y, BRASS[1]); c.set(24, y, BRASS[0])
    for x in range(9, 24): c.set(x, 3, BRASS[4]) if x < 13 else None
    c.sparkle(26, 7, VIOLET[3], arm=2, core=VIOLET[4])
    c.outline()
    return c


PRISM = ramp('7a5a14', 'b98a2c', 'e3b84f', 'ffe08a', 'fffbe0')
SPEC = [rgb('ff5a4a'), rgb('ff9a3c'), rgb('f2d83a'), rgb('52c24a'), rgb('4ab8f0'), rgb('9b6bd9')]


def unique_respec():
    c = Canvas()
    # The Unbinding Prism: a triangular prism cracked down the middle, the halves a pixel apart, a spectrum fanning out of the right side.
    left = [(14, 4), (14, 27), (4, 27)]
    right = [(16, 3), (28, 27), (16, 27)]
    c.poly([(14.5, 4), (14.5, 27), (4, 27)], PRISM[3])
    c.poly([(14.5, 4), (14.5, 27), (9, 27)], PRISM[4])
    c.poly([(5, 27), (9, 27), (14.5, 12)], PRISM[2])
    c.poly([(16.5, 3), (28, 27), (16.5, 27)], PRISM[1])
    c.poly([(16.5, 3), (22, 27), (16.5, 27)], PRISM[2])
    # the crack: a dark zigzag between the halves
    for (x, y) in [(15, 4), (15, 5), (16, 6), (15, 7), (15, 8), (16, 9), (16, 10), (15, 11), (15, 12), (16, 13), (16, 14), (15, 15), (15, 16),
                   (16, 17), (16, 18), (15, 19), (15, 20), (16, 21), (16, 22), (15, 23), (15, 24), (16, 25), (16, 26)]:
        c.set(x, y, PRISM[0])
    # a spectrum leaving the right face, one thin line per colour, fanning out
    for i, col in enumerate(SPEC):
        c.line(22, 18 + (i - 2.5) * 0.6, 30, 10 + i * 3, col)
    c.sparkle(7, 8, PRISM[3], arm=2, core=PRISM[4])
    c.set(13, 10, PRISM[4]); c.set(12, 14, PRISM[4]); c.set(11, 18, PRISM[4])
    c.outline()
    return c


PUMPKIN = ramp('5a2408', '9a4310', 'd8701c', 'ff9a3c', 'ffd08a')
WISP = ramp('3a1f6b', '6a3fb0', '9b6bd9', 'c9a2ff', 'f3eaff')
LEAF = ramp('1f3d12', '2f5a1c', '4a8a2c')


def spooky_essence():
    c = Canvas()
    # Spooky Essence: a small carved pumpkin lantern with a ghost-violet flame curling up out of its stem.
    c.sphere(16, 20, 10.5, PUMPKIN, ry=8.8)
    for x in (9, 12, 16, 20, 23):                                   # the ribs: darker vertical bands
        for y in range(14, 27):
            if c.get(x, y) is not None: c.set(x, y, PUMPKIN[1] if x < 16 else PUMPKIN[0])
    # the carved face: two triangle eyes and a jagged smile, glowing from within
    for (x, y) in [(11, 17), (10, 18), (11, 18), (12, 18), (20, 17), (19, 18), (20, 18), (21, 18)]:
        c.set(x, y, PUMPKIN[0])
    for (x, y) in [(11, 19), (20, 19)]: c.set(x, y, PUMPKIN[4])
    for (x, y) in [(11, 22), (12, 23), (13, 22), (14, 23), (15, 22), (16, 23), (17, 22), (18, 23), (19, 22), (20, 22)]:
        c.set(x, y, PUMPKIN[0]); c.set(x, y + 1, PUMPKIN[4]) if y == 23 else None
    # the stem
    for y in range(10, 13):
        for x in (15, 16, 17): c.set(x, y, LEAF[1] if x == 16 else LEAF[0])
    c.set(15, 10, LEAF[2]); c.set(17, 11, LEAF[0])
    # the ghost flame: a wavering violet ribbon rising from the stem, fading to white at the tip
    for (x, y, t) in [(16, 9, 1), (17, 8, 2), (17, 7, 2), (16, 6, 3), (16, 5, 3), (17, 4, 4), (18, 3, 4), (17, 3, 3), (16, 4, 2)]:
        c.set(x, y, WISP[t])
    c.set(15, 8, WISP[0]); c.set(18, 6, WISP[1])
    c.sparkle(24, 8, WISP[3], arm=2, core=WISP[4])
    c.set(7, 10, WISP[4]); c.set(26, 14, WISP[3])
    c.outline()
    return c


BERRY = ramp('5e1018', '8f1f2a', 'c0303b', 'e24a52', 'ffb3b6')
PINE = ramp('16301c', '24502c', '2f6b3f', '4f9a5a', '9fd8a3')


def tinsel():
    c = Canvas()
    # Tinsel: a loop of gold garland swagged across the icon, its strands fluffed out above and below, a red bauble hanging from the dip
    # and a pine sprig where the swag is tied. Event material of Snobblemas 2026.
    def swag(x):
        return 11 + 7 * math.sin((x - 3) / 25 * math.pi)            # one long dip, lowest in the middle
    for x in range(2, 30):
        y = swag(x)
        for dy in (-1, 0, 1):
            c.set(x, int(round(y + dy)), GOLD[2 + dy])
        # the fluff: strands sticking out, alternating bright and shaded so the band shimmers
        up, down = int(round(y - 2)), int(round(y + 2))
        c.set(x, up, GOLD[4] if x % 3 == 0 else GOLD[3] if x % 3 == 1 else None)
        c.set(x, down, GOLD[1] if x % 2 == 0 else GOLD[0])
        if x % 4 == 1: c.set(x, up - 1, GOLD[4])
        if x % 5 == 2: c.set(x, down + 1, GOLD[1])
    c.px = [[p for p in row] for row in c.px]
    for x, y in ((6, 12), (12, 17), (19, 17), (25, 12)):         # glints on the band
        c.set(x, y, GOLD[4])
    # the bauble: a cap and loop at the swag's lowest point, the ball below
    c.set(16, 20, GOLD[1]); c.set(15, 20, GOLD[3])
    c.set(15, 21, GOLD[2]); c.set(16, 21, GOLD[2]); c.set(17, 21, GOLD[1])
    c.sphere(16, 25.5, 4.6, BERRY)
    c.set(14, 23, BERRY[4]); c.set(13, 24, BERRY[3])
    # the pine sprig tying the left end
    for (x, y, t) in [(2, 5, 2), (3, 4, 3), (4, 5, 2), (3, 6, 1), (5, 4, 3), (5, 6, 1), (6, 5, 2), (4, 3, 4), (1, 6, 1)]:
        c.set(x, y, PINE[t])
    c.set(4, 6, BERRY[3]); c.set(5, 7, BERRY[2])               # two holly berries
    # glints as single dots: a four-armed sparkle is a plus, which the owner bans on the event's art
    c.set(26, 4, GOLD[4]); c.set(27, 5, GOLD[3]); c.set(24, 7, GOLD[3])
    c.set(29, 20, GOLD[4]); c.set(8, 24, GOLD[3])
    c.outline()
    return c


# Crowned Crest (balance phase 1): three teal crystals in a gold crown with a red gem. Drawn as a palette and a pixel map rather than
# primitives because it is the owner-approved concept art pixel for pixel; 'O' is the shared outline.
APEX_PALETTE = {'a': '9ff0e0', 'b': '0f4a50', 'c': 'f0fffb', 'd': '3cc2b2', 'e': '208a86', 'f': 'fff0b0', 'g': 'f2c765', 'h': 'b07a1e', 'i': 'ff6a7a', 'j': 'd6334a', 'k': 'ffd0d6', 'l': '7a1424', 'm': 'd9a441', 'n': '7a4f12'}
APEX_PIXELS = [
    '............................O...',
    '................O..........OaO..',
    '...............ObO........OOcOO.',
    '..............OcdbO......OacccaO',
    '..............OcdbO.......OOcOO.',
    '.............OdcdebO.......OaO..',
    '............OdacdeebO.......O...',
    '............OdacdeebO...........',
    '.......O...OdaacdeeebO...O......',
    '......ObO..OdaacdeeebO..ObO.....',
    '......OdbO.OdaacdeeebO.OcbO.....',
    '.....OcdebOOdaacdeeebOOcddbO....',
    '.....OcdebOOdaacdeeebOOcddbO....',
    '....OdcddebOdaacdeeebOdcddebO...',
    '....OdcddeebdaacOeeebdacdeebO...',
    '...OdaOddeebdaaOfOeebdacdeOebO..',
    '...OdOfOdeebdaOfffOebdacdOfObO..',
    '...OOfffOeebdaOfffOebdacOfffOO..',
    '...OOgfgOeebdOggfggObdacOgfhOO..',
    '...OggfggOOOOOggfggOOOOOggfhhO..',
    '..OgggfgggggggggfgggggggggfhhhO.',
    '..OffffffffffffOOfffffffffffhfO.',
    '..OgggggggggggOijOggggggggghhhO.',
    '..OggggggggggOikijOgggggggghhhO.',
    '..OgggaeggggOikijjlOggggggaehhO.',
    '..OmmmmmmmmmmOjjjlOmmmmmmmmhhhO.',
    '..OmmmmmmmmmmmOllOmmmmmmmmmhhhO.',
    '..OnnnnnnnnnnnnOOnnnnnnnnnnnnnO.',
    '..OhhhhhhhhhhhhhhhhhhhhhhhhhhhO.',
    '...OOOOOOOOOOOOOOOOOOOOOOOOOOO..',
    '................................',
    '................................',
]


def apex_shard():
    c = Canvas()
    for y, row in enumerate(APEX_PIXELS):
        for x, ch in enumerate(row):
            if ch != '.':
                c.set(x, y, OUTLINE if ch == 'O' else rgb(APEX_PALETTE[ch]))
    return c


GLASS = ramp('3c5866', '6f95a6', 'a9cbd6', 'd8eef3', 'ffffff')
CORK = ramp('4a2e17', '6e4524', '94612f', 'b98243', 'd9a868')


def serum(liquid, bands, star=False):
    """A Field Research serum: a stoppered glass vial of coloured liquid. Floor, Focus and Prime differ in colour, in the number of white
    measuring bands on the glass (one, two, three) and Prime's sparkle, so they stay apart even for a colour-blind player."""
    c = Canvas()
    # the vial: a slim neck over a rounded body
    c.poly([(13, 5), (19, 5), (19, 10), (13, 10)], GLASS[1])                          # neck
    c.poly([(10, 10), (22, 10), (24, 14), (24, 25), (21, 28), (11, 28), (8, 25), (8, 14)], GLASS[1])   # body
    # the liquid, filling the body to just below the shoulder, lit from the upper left
    c.poly([(9, 15), (23, 15), (23, 25), (20.5, 27), (11.5, 27), (9, 25)], liquid[2])
    c.poly([(9, 15), (23, 15), (23, 17), (9, 17)], liquid[3])                         # the meniscus catches the light
    c.poly([(19, 18), (23, 18), (23, 25), (20.5, 27), (17, 27)], liquid[1])            # the shaded side
    c.poly([(10, 25), (22, 25), (20.5, 27), (11.5, 27)], liquid[0])
    for x, y in ((12, 20), (15, 22), (13, 24), (17, 19)): c.set(x, y, liquid[4])       # bubbles
    # glass highlights over everything: a bright stripe down the left and a glint on the shoulder
    for y in range(11, 25): c.set(10, y, GLASS[3])
    for y in range(12, 22): c.set(11, y, GLASS[4] if y % 3 else GLASS[3])
    c.set(14, 11, GLASS[4]); c.set(15, 11, GLASS[3])
    for y in range(6, 10): c.set(14, y, GLASS[3])
    # measuring bands: one for Floor, two for Focus, three for Prime
    for i in range(bands):
        y = 26 - 3 * i
        for x in range(18, 23): c.set(x, y, GLASS[4])
    # the cork
    c.poly([(12, 2), (20, 2), (20, 6), (12, 6)], CORK[2])
    for x in range(12, 20): c.set(x, 2, CORK[4]); c.set(x, 5, CORK[0])
    c.set(13, 3, CORK[3]); c.set(17, 4, CORK[1])
    if star:
        c.sparkle(26, 6, rgb('fff3b0'), arm=2, core=rgb('ffffff'))
        c.sparkle(6, 22, rgb('ffd6f2'), arm=1, core=rgb('ffffff'))
    c.outline()
    return c


def floor_serum():
    return serum(ramp('1f5c3d', '33895c', '4fb57f', '6fd3a0', 'c8f5dc'), 1)


def focus_serum():
    return serum(ramp('163a73', '2a62b0', '3f86e0', '5aa9ff', 'cfe6ff'), 2)


def prime_serum():
    return serum(ramp('6a1650', '9c2a7b', 'd04aa8', 'ff7ad9', 'ffd6f2'), 3, star=True)


PAPER = ramp('8f8668', 'c4bb9b', 'e8e1c9', 'f6f1df', 'ffffff')
WAX = ramp('5e1018', '8a1f2b', 'b72e3d', 'd23a46', 'ff9aa0')


def voucher(name):
    """A tradable item's voucher: its icon with a folded paper tag and a red seal, so a voucher is never mistaken for loot that joins the wallet."""
    c = ICONS[name]()
    # clear a little room so the tag sits in front of the icon with its own dark edge
    c.poly([(16, 20), (31, 20), (31, 31), (16, 31)], PAPER[2])
    for x in range(16, 31): c.set(x, 20, PAPER[4]); c.set(x, 30, PAPER[0])
    for y in range(20, 31): c.set(16, y, PAPER[3]); c.set(30, y, PAPER[0])
    c.poly([(26, 20), (31, 20), (31, 25)], PAPER[1])              # a folded corner
    for x in (18, 19, 20, 21, 22, 23): c.set(x, 23, PAPER[0])      # ruled lines
    for x in (18, 19, 20, 21): c.set(x, 26, PAPER[0])
    c.sphere(25, 26, 3.6, WAX, light=(-0.5, -0.6))                   # the wax seal
    c.set(24, 25, WAX[4])
    # a dark edge round the tag
    for x in range(15, 32):
        c.set(x, 19, OUTLINE); c.set(x, 31, OUTLINE)
    for y in range(19, 32):
        c.set(15, y, OUTLINE); c.set(31, y, OUTLINE) if y > 25 else None
    c.set(31, 25, OUTLINE)
    c.outline()
    return c


def render_voucher(name):
    if name in ('surveyors_ink', 'cartographers_seal', 'black_ink', 'cosmic_candy'):   # only ever voucher items: a tag would hide the picture
        return render(name)
    return voucher(name).rows()


COVER = ramp('7a2e14', 'c95a35', 'ff8a5c', 'ffab80', 'ffd9c2')
PAGE = ramp('b89a6a', 'd9c49a', 'f2e6c6', 'fff7e6', 'ffffff')
MINT = ramp('1d6b52', '2f9c78', '3ccf91', '8fe8c0', 'e6fff4')


def research_journal():
    """The Research Journal: a chunky orange field notebook, cream pages showing at the edge, a yellow elastic strap and a pink ribbon, with a
    specimen jar on a cream label: the same jar the journal's page is built around."""
    c = Canvas()
    # the page block behind the cover, peeking out on the right and at the bottom, with ruled edges
    c.poly([(7, 5), (27, 5), (28, 6), (28, 27), (27, 28), (7, 28)], PAGE[2])
    for y in range(7, 27, 2): c.set(27, y, PAGE[1]); c.set(26, y, PAGE[1])
    for x in range(9, 27, 2): c.set(x, 27, PAGE[1])
    for y in range(6, 27): c.set(25, y, PAGE[3])
    # the cover, rounded at the corners, lit from the top left; the spine is a darker band on the left
    c.poly([(5, 3), (24, 3), (25, 4), (25, 25), (24, 26), (5, 26), (4, 25), (4, 4)], COVER[2])
    for x in range(5, 25): c.set(x, 4, COVER[3])
    for y in range(5, 26): c.set(24, y, COVER[1])
    for x in range(5, 25): c.set(x, 25, COVER[1])
    for y in range(4, 26):
        c.set(4, y, COVER[1]); c.set(5, y, COVER[0] if y % 4 == 1 else COVER[1]); c.set(6, y, COVER[3])
    c.set(5, 3, COVER[3])
    # the label: a cream card with a specimen jar on it
    c.poly([(9, 7), (20, 7), (21, 8), (21, 21), (20, 22), (9, 22), (8, 21), (8, 8)], PAGE[3])
    for x in range(9, 21): c.set(x, 21, PAGE[1])
    for y in range(8, 22): c.set(20, y, PAGE[2])
    # the jar: a pink lid wider than the glass, rounded glass, mint liquid with a tiny sleeping critter floating in it, and a glint
    c.poly([(11, 12), (18, 12), (18, 19), (17, 20), (12, 20), (11, 19)], rgb('d6f6ff'))
    c.poly([(11, 14), (18, 14), (18, 19), (17, 20), (12, 20), (11, 19)], MINT[2])
    for x in range(11, 18): c.set(x, 14, MINT[3])
    for y in range(15, 20): c.set(17, y, MINT[1])
    c.disc(14.5, 17.2, 2.6, MINT[4], ry=2.1)                          # the critter: a round little blob
    c.set(13, 17, OUTLINE); c.set(16, 17, OUTLINE)                     # two dot eyes
    c.set(12, 18, rgb('ff9aa8')); c.set(17, 18, rgb('ff9aa8'))         # blush
    c.set(14, 18, MINT[1]); c.set(15, 18, MINT[1])                     # a small smile
    for y in range(12, 16): c.set(12, y, PAGE[4])
    for y in range(12, 20): c.set(10, y, OUTLINE); c.set(19, y, OUTLINE)
    c.set(11, 20, OUTLINE); c.set(18, 20, OUTLINE)
    for x in range(12, 18): c.set(x, 21, OUTLINE)
    c.poly([(10, 9), (20, 9), (20, 12), (10, 12)], rgb('ff5d73'))
    for x in range(10, 20): c.set(x, 9, rgb('ff9aa8')); c.set(x, 11, rgb('d6334a'))
    for x in range(10, 20): c.set(x, 8, OUTLINE)
    c.set(9, 9, OUTLINE); c.set(9, 10, OUTLINE); c.set(9, 11, OUTLINE); c.set(20, 9, OUTLINE); c.set(20, 10, OUTLINE); c.set(20, 11, OUTLINE)
    # the elastic strap across the right edge of the cover
    for y in range(3, 27):
        c.set(22, y, rgb('ffd166')); c.set(23, y, rgb('d9a441'))
    c.set(22, 3, rgb('fff3b0'))
    # the ribbon bookmark hanging out of the bottom, notched at its end
    for y in range(26, 31):
        c.set(12, y, rgb('ff5d73')); c.set(13, y, rgb('d6334a'))
    c.set(13, 30, None)
    # a little sparkle: the journal is new and full of promise
    c.sparkle(28, 3, rgb('fff3b0'), arm=2, core=rgb('ffffff'))
    c.outline()
    return c


BENCH_STEEL = ramp('2b3440', '4a5868', '74879b', 'a9bccc', 'e3eef5')
BENCH_GLASS = ramp('5aa9c9', '8fd3ec', 'c4ecf8', 'e6f9ff', 'ffffff')


def research_bench():
    """The Research Bench: a squat steel incubator with a rounded glass capsule on top, a sleeping mint critter curled inside it, a pink cap,
    a small mint read-out on the front and a green READY lamp: the Bench the journal's incubator is drawn after."""
    c = Canvas()
    # the base: a steel block, lit from the top left, with a darker plinth and two feet
    c.poly([(5, 19), (26, 19), (27, 20), (27, 27), (26, 28), (5, 28), (4, 27), (4, 20)], BENCH_STEEL[2])
    for x in range(5, 27): c.set(x, 20, BENCH_STEEL[3]); c.set(x, 27, BENCH_STEEL[1])
    for y in range(21, 27): c.set(26, y, BENCH_STEEL[1]); c.set(5, y, BENCH_STEEL[3])
    for x in (6, 7, 24, 25): c.set(x, 29, BENCH_STEEL[0])
    # the read-out: a dark screen with a mint bar half full, and the READY lamp beside it
    c.poly([(8, 22), (19, 22), (19, 26), (8, 26)], rgb('16202b'))
    for x in range(9, 15): c.set(x, 24, MINT[3])
    for x in range(15, 19): c.set(x, 24, rgb('2a3a48'))
    c.set(9, 23, MINT[4])
    c.disc(22.5, 24, 1.6, MINT[2]); c.set(22, 23, MINT[4])
    # the collar the capsule sits in
    c.poly([(6, 17), (25, 17), (25, 19), (6, 19)], BENCH_STEEL[1])
    for x in range(6, 26): c.set(x, 17, BENCH_STEEL[3])
    # the capsule: rounded glass, a mint glow at its foot, and the critter asleep inside
    c.poly([(8, 9), (23, 9), (24, 10), (24, 17), (7, 17), (7, 10)], BENCH_GLASS[2])
    c.disc(15.5, 9.5, 8.5, BENCH_GLASS[2], ry=4.5)
    for x in range(8, 24): c.set(x, 16, MINT[3])
    c.disc(15.5, 13.6, 3.6, MINT[2], ry=2.8)                          # the critter: a round sleeping blob
    c.disc(14.6, 12.6, 1.6, MINT[3], ry=1.1)
    c.set(14, 13, OUTLINE); c.set(17, 13, OUTLINE)                     # closed eyes
    c.set(13, 14, rgb('ff9aa8')); c.set(18, 14, rgb('ff9aa8'))         # blush
    c.set(19, 10, BENCH_GLASS[4]); c.set(20, 11, BENCH_GLASS[4]); c.set(20, 12, BENCH_GLASS[3])   # a glint on the glass
    for y in range(8, 17): c.set(9, y, BENCH_GLASS[3])
    # the pink cap on top of the dome with a little vent
    c.poly([(12, 3), (19, 3), (20, 4), (20, 6), (11, 6), (11, 4)], rgb('ff5d73'))
    for x in range(12, 20): c.set(x, 3, rgb('ff9aa8')); c.set(x, 6, rgb('d6334a'))
    c.set(15, 2, BENCH_STEEL[3]); c.set(16, 2, BENCH_STEEL[3])
    # a sparkle: research in progress
    c.sparkle(27, 6, rgb('fff3b0'), arm=2, core=rgb('ffffff'))
    c.outline()
    return c



TEAL = ramp('1d4f4a', '2f7f76', '4fb3a6', '7fd3c4', 'd6fff7')


def reclaimer():
    """The Reclaimer: a squat teal machine with a steel hopper on top taking a Pokemon in, and a chute at its foot pouring a little heap of
    gold Resonance Dust: what goes in comes out as dust."""
    c = Canvas()
    # the hopper: a steel funnel, wide at the top, with a dark mouth
    c.poly([(5, 4), (26, 4), (22, 11), (9, 11)], STEEL[2])
    for x in range(6, 26): c.set(x, 4, STEEL[4])
    for x in range(7, 25): c.set(x, 5, STEEL[3])
    c.poly([(8, 6), (23, 6), (21, 8), (10, 8)], rgb('16202b'))
    c.line(9, 10, 22, 10, STEEL[1])
    # a small round critter-shape dropping in: only its top shows above the funnel's mouth
    c.disc(15.5, 6.6, 2.4, rgb('ff9aa8'), ry=1.4)
    c.set(15, 6, rgb('ffd6dc'))
    # the body: a teal block lit from the top left, a steel band and a read-out
    c.poly([(6, 11), (25, 11), (26, 12), (26, 24), (25, 25), (6, 25), (5, 24), (5, 12)], TEAL[2])
    for x in range(6, 26): c.set(x, 12, TEAL[3])
    for y in range(13, 24): c.set(6, y, TEAL[3]); c.set(25, y, TEAL[1])
    for x in range(6, 26): c.set(x, 24, TEAL[1])
    c.poly([(5, 16), (26, 16), (26, 18), (5, 18)], STEEL[2])
    for x in range(5, 27): c.set(x, 16, STEEL[3])
    c.poly([(9, 19), (16, 19), (16, 22), (9, 22)], rgb('16202b'))
    for x in range(10, 14): c.set(x, 20, TEAL[4])
    c.disc(20.5, 20.5, 1.4, rgb('ffd166'))
    # feet
    for x in (7, 8, 23, 24): c.set(x, 26, STEEL[0])
    # the chute on the right and the dust it pours
    c.poly([(24, 20), (29, 20), (29, 23), (27, 23)], STEEL[2])
    c.set(28, 21, STEEL[4])
    for x, y in ((28, 24), (29, 25), (27, 26)): c.set(x, y, GOLD[3])
    c.disc(27.5, 28.4, 3.2, GOLD[2], ry=1.6)
    for x, y in ((26, 28), (28, 27), (29, 28)): c.set(x, y, GOLD[4])
    c.sparkle(29, 15, rgb('fff3b0'), arm=1, core=rgb('ffffff'))
    c.outline()
    return c


OBSIDIAN = ramp('120c1c', '22163a', '35265a', '4f3a80', '7a63b0')


def wager_altar():
    """The Wager Altar: a dark stone altar banded in gold, two short candles, and a glowing gold orb above it that holds the prize."""
    c = Canvas()
    # the plinth and the altar block
    c.poly([(4, 25), (27, 25), (28, 26), (28, 29), (3, 29), (3, 26)], OBSIDIAN[1])
    for x in range(4, 28): c.set(x, 25, OBSIDIAN[3])
    c.poly([(7, 15), (24, 15), (25, 16), (25, 25), (6, 25), (6, 16)], OBSIDIAN[2])
    for x in range(7, 25): c.set(x, 15, OBSIDIAN[4])
    for y in range(16, 25): c.set(7, y, OBSIDIAN[3]); c.set(24, y, OBSIDIAN[1])
    # the gold band and its gem
    c.poly([(6, 19), (25, 19), (25, 21), (6, 21)], GOLD[2])
    for x in range(6, 26): c.set(x, 19, GOLD[4])
    for x in range(6, 26): c.set(x, 21, GOLD[1])
    c.disc(15.5, 20, 1.6, rgb('ff5d73'))
    c.set(15, 19, rgb('ffd6dc'))
    # the candles at the corners, flames lit
    for x in (8, 23):
        c.poly([(x - 1, 10), (x + 1, 10), (x + 1, 15), (x - 1, 15)], PAPER[3])
        c.set(x, 9, rgb('ffb02e')); c.set(x, 8, rgb('fff0b0'))
    # the orb floating over the altar, gold and glowing
    c.sphere(15.5, 8.5, 4.6, GOLD)
    c.ring(15.5, 8.5, 6.2, 0.7, rgb('fff3b0'), only=lambda x, y: y < 8)
    c.sparkle(25, 4, rgb('fff3b0'), arm=2, core=rgb('ffffff'))
    c.sparkle(5, 5, rgb('fff3b0'), arm=1, core=rgb('ffffff'))
    c.outline()
    return c


def charting_atlas():
    """The Charting Atlas: a brass-rimmed table of night sky on a stone foot, three stars joined by a route, and two brass rings above it."""
    c = Canvas()
    brass = ramp('5a3a0e', '8a5f1c', 'c08a2e', 'e8b84e', 'fde39a')
    stone = ramp('1c1a2c', '2b2842', '3d3960', '57527f', '7a74a6')
    sky = ramp('0d0a26', '18113f', '251b5e', '382a82', '5443a8')
    # the foot and the pillar
    c.poly([(8, 27), (24, 27), (25, 30), (7, 30)], stone[1])
    for x in range(8, 24): c.set(x, 27, stone[3])
    c.poly([(12, 20), (20, 20), (21, 27), (11, 27)], stone[2])
    for y in range(21, 27): c.set(12, y, stone[3]); c.set(19, y, stone[1])
    # the table top, seen a little from above
    c.disc(16, 17.5, 14, brass[2], ry=6.5)
    c.disc(16, 16.8, 14, brass[3], ry=6)
    c.disc(16, 16.8, 11.6, sky[1], ry=4.6)
    c.disc(15, 16.2, 8, sky[2], ry=3)
    c.line(10, 18, 15, 15, brass[4]); c.line(15, 15, 22, 17, brass[4])
    for x, y in ((10, 18), (15, 15), (22, 17)):
        c.sparkle(x, y, rgb('bfe0ff'), arm=1, core=rgb('ffffff'))
    # the armillary rings floating over it, with a star at their heart
    c.ring(16, 8, 6.6, 1.2, brass[3])
    c.ring(16, 8, 6.6, 1.1, brass[4], ry=2.4)
    c.ring(16, 8, 2.8, 1.0, brass[2], ry=6.6)
    c.sparkle(16, 8, rgb('9fd0ff'), arm=2, core=rgb('ffffff'))
    c.sparkle(27, 5, rgb('fff3b0'), arm=1, core=rgb('ffffff'))
    c.outline()
    return c


TICKET_BANDS = {'rare': ramp('1d3f6e', '2f6fb5', '5aa9ff', '9fd0ff', 'e6f6ff'),
                'epic': ramp('3a1f6b', '6a3fb0', 'af69ff', 'd2aaff', 'f3eaff'),
                'legendary': ramp('7a4f12', 'b07a1e', 'ffb02e', 'ffd27a', 'fff3b0')}


def capture_ticket(floor):
    """A capture ticket: a paper ticket with a perforated stub, a band in its floor's colour and a sparkle stamped on it."""
    band = TICKET_BANDS[floor]
    c = Canvas()
    # the ticket, tilted a little by stepping its edges
    c.poly([(3, 9), (28, 6), (29, 22), (4, 25)], PAPER[2])
    c.line(3, 9, 28, 6, PAPER[4])
    c.line(4, 25, 29, 22, PAPER[0])
    # the coloured band on the left, a third of the ticket
    c.poly([(3, 9), (11, 8), (12, 24), (4, 25)], band[2])
    c.line(3, 9, 11, 8, band[3])
    # the perforation between the band and the body
    for y in range(9, 24, 2): c.set(12, y, PAPER[0])
    # the stamp on the band: the set's four-point sparkle, the shape every reward in this pack shines with
    c.sparkle(7, 16, band[4], arm=3, core=rgb('ffffff'))
    c.set(6, 15, band[4]); c.set(8, 17, band[4]); c.set(6, 17, band[4]); c.set(8, 15, band[4])
    # print lines on the body
    for row, (x1, x2) in enumerate(((15, 26), (15, 23), (15, 25))):
        y = 12 + row * 4
        for x in range(x1, x2): c.set(x, y - (x - 15) // 9, PAPER[0] if row else band[1])
    c.outline()
    return c


IMPRINT_TEAL = ramp('0f3a42', '1f6f78', '3fb0ad', '7fd6d0', 'e6fffb')


def imprint_shard():
    c = Canvas()
    # Imprint Shard: a long teal crystal sliver, lit from the top left, with three gold dots pressed into its face like a tiny constellation
    # (the mark a prestige leaves). Facets: a bright top, a light left face, a darker right face and a shaded foot, split along the ridge.
    top, ul, ll, foot, lr, ur = (16, 2), (9, 10), (9, 22), (16, 30), (23, 22), (23, 10)
    c.poly([top, ul, (16, 12), ur], IMPRINT_TEAL[4])                                    # the lit top facet
    c.poly([ul, (16, 12), (16, 30), ll], IMPRINT_TEAL[3])                               # left face
    c.poly([(16, 12), ur, lr, (16, 30)], IMPRINT_TEAL[1])                               # right face, in shade
    c.poly([(16, 22), lr, foot], IMPRINT_TEAL[0])                                       # the shaded foot
    for y in range(13, 26):                                                             # a thin rim light down the left edge
        c.set(10, y, IMPRINT_TEAL[4])
    for y in range(13, 22):                                                             # the ridge catches a little light
        c.set(16, y, IMPRINT_TEAL[2])
    for i in range(5):                                                                  # a soft diagonal glint across the left face
        c.set(12 + i // 2, 15 + i, IMPRINT_TEAL[4])
    # the constellation: three gold dots joined by a faint line
    for (x, y) in ((12, 20), (15, 16), (19, 21)):                                      # each dot is a lit 2x2 gold bead
        c.set(x, y, GOLD[4]); c.set(x + 1, y, GOLD[3]); c.set(x, y + 1, GOLD[3]); c.set(x + 1, y + 1, GOLD[2])
    c.set(14, 19, IMPRINT_TEAL[4]); c.set(14, 18, IMPRINT_TEAL[2])                      # the faint lines joining them
    c.set(17, 18, IMPRINT_TEAL[4]); c.set(18, 19, IMPRINT_TEAL[2]); c.set(18, 20, IMPRINT_TEAL[2])
    # two small bright chips floating off the crystal, as single dots (no plus-shaped sparkle)
    c.set(26, 6, IMPRINT_TEAL[4]); c.set(27, 7, IMPRINT_TEAL[3]); c.set(5, 24, IMPRINT_TEAL[3])
    c.outline()
    return c


VOID_VIOLET = ramp('120a24', '2a1650', '5a35a8', '9b78ff', 'e6dcff')
VOID_GLASS = ramp('07050f', '15102a', '2a2150', '463a7e', '7a6cc0')


def voidglass():
    c = Canvas()
    # Voidglass: a shard of near-black glass, lit from the upper left, with one violet fracture running through it that glows from inside.
    top, ul, ll, foot, lr, ur = (17, 2), (9, 11), (10, 23), (15, 30), (23, 21), (24, 10)
    c.poly([top, ul, (16, 13), ur], VOID_GLASS[4])                                      # the lit top facet
    c.poly([ul, (16, 13), (15, 30), ll], VOID_GLASS[3])                                 # left face
    c.poly([(16, 13), ur, lr, (15, 30)], VOID_GLASS[1])                                 # right face, in shade
    c.poly([(15, 22), lr, foot], VOID_GLASS[0])                                         # the shaded foot
    for y in range(13, 25):                                                             # a thin rim light down the left edge
        c.set(10, y, VOID_GLASS[4])
    # the fracture: a jagged violet seam, bright at its heart, with a faint halo either side
    seam = [(19, 6), (18, 9), (16, 12), (17, 15), (15, 18), (16, 21), (14, 24), (14, 27)]
    for (x, y) in seam:
        c.set(x, y, VOID_VIOLET[3]); c.set(x, y + 1, VOID_VIOLET[3])
        c.set(x - 1, y, VOID_VIOLET[1]); c.set(x + 1, y, VOID_VIOLET[1])
    for (x, y) in ((16, 12), (17, 15), (15, 18)):
        c.set(x, y, VOID_VIOLET[4]); c.set(x, y + 1, VOID_VIOLET[4])
    # two violet motes drifting off the glass, as single dots
    c.set(27, 8, VOID_VIOLET[3]); c.set(28, 9, VOID_VIOLET[2]); c.set(5, 22, VOID_VIOLET[2])
    c.outline()
    return c


STAR_EMBER = ramp('3a1204', '8a3a0a', 'd9822a', 'ffc34d', 'fff2c4')
STAR_ROCK = ramp('0d0a0c', '211a1c', '3a2e30', '5a4a48', '8a766c')


def star_core():
    c = Canvas()
    # Star Core: a scorched, cracked shell of fallen rock with the molten heart of the star glowing through it, lit from the upper left.
    shell = [(16, 3), (24, 7), (28, 15), (26, 24), (18, 29), (9, 26), (4, 17), (8, 8)]
    c.poly(shell, STAR_ROCK[2])
    c.poly([(16, 3), (8, 8), (4, 17), (12, 14), (16, 9)], STAR_ROCK[4])                 # the lit upper-left plates
    c.poly([(4, 17), (9, 26), (18, 29), (14, 21), (11, 17)], STAR_ROCK[1])              # the shaded underside
    c.poly([(18, 29), (26, 24), (28, 15), (21, 20)], STAR_ROCK[0])
    # the molten heart showing through a split in the shell
    c.disc(16, 16, 6, STAR_EMBER[1])
    c.disc(16, 16, 5, STAR_EMBER[2])
    c.disc(15, 15, 3, STAR_EMBER[3])
    c.disc(14, 14, 1, STAR_EMBER[4])
    for (x, y) in ((16, 9), (17, 10), (22, 12), (23, 13), (21, 22), (20, 23), (10, 21), (11, 22)):   # cracks leaking light
        c.set(x, y, STAR_EMBER[2]); c.set(x + 1, y, STAR_EMBER[1])
    # sparks thrown off the core
    c.set(27, 5, STAR_EMBER[3]); c.set(28, 4, STAR_EMBER[4]); c.set(5, 5, STAR_EMBER[2]); c.set(29, 27, STAR_EMBER[2])
    c.outline()
    return c


INK_GLASS = ramp('0b1f26', '14404a', '2a6f7c', '57a7b0', 'bdeef0')
INK_TEAL = ramp('052a30', '0a4a52', '0f6c73', '1f9a98', '6fe0d0')
CHARTER_BRASS = ramp('3a2408', '6b4712', 'a8761f', 'd9a93c', 'ffe08a')
CHARTER_CORK = ramp('3b2413', '6a4423', '96683a', 'bd8e58', 'dcb684')
PARCHMENT = ramp('6b4f2a', 'a8864f', 'cdae74', 'e8d3a0', 'fbefc9')
SEAL_RED = ramp('3a0608', '6e0f12', 'a81d1f', 'd9433a', 'ff8b72')
NIGHT_INK = ramp('050308', '100a18', '211533', '3c2a63', '8d6fd6')


BALL_RED = ramp('5c0b10', '96161c', 'cc2830', 'ee4a45', 'ff8f7a')
BALL_WHITE = ramp('8d8fa0', 'b4b7c6', 'd8dbe6', 'f1f3f8', 'ffffff')
CHARTER_LEAF = ramp('17321a', '27562a', '3f8438', '66ad45', 'a9dc6b')
CHARTER_WATER = ramp('14406a', '1d5f95', '2f83c0', '55abdc', 'a6dcf2')
SHINE = rgb('ffffff')


def _over(base, layer):
    """Gives a part its own dark edge, then lays it on top."""
    layer.outline()
    for y in range(SIZE):
        for x in range(SIZE):
            if layer.px[y][x] is not None:
                base.px[y][x] = layer.px[y][x]


def surveyors_ink():
    c = Canvas()
    # Surveyor's Ink: a plump round flask of teal ink with a cork hat and a sparkle.
    c.disc(16, 20, 11, INK_GLASS[2], ry=10)
    c.poly([(12, 7), (20, 7), (20, 12), (12, 12)], INK_GLASS[2])
    for y in range(16, 32):                                            # the ink: a wavy surface, shaded to the lower right
        for x in range(SIZE):
            wave = 16 + (1 if (x // 3) % 2 else 0)
            if y >= wave and ((x + 0.5 - 16) / 10) ** 2 + ((y + 0.5 - 20) / 9) ** 2 <= 1:
                lit = ((x + 0.5 - 12) ** 2 + (y + 0.5 - 19) ** 2) ** 0.5
                c.set(x, y, INK_TEAL[4] if y == wave else INK_TEAL[3] if lit < 8 else INK_TEAL[2] if lit < 13 else INK_TEAL[1])
    for x, y in ((7, 16), (7, 17), (8, 14), (8, 15), (9, 13), (10, 12), (7, 18)):
        c.set(x, y, INK_GLASS[4])                                      # the glass catches the light
    c.set(9, 15, SHINE); c.set(24, 25, INK_TEAL[3]); c.set(23, 26, INK_TEAL[3])
    c.poly([(11, 9), (21, 9), (21, 11), (11, 11)], INK_GLASS[3]); c.poly([(18, 9), (21, 9), (21, 11), (18, 11)], INK_GLASS[1])
    cork = Canvas()
    cork.disc(16, 6, 4.5, CHARTER_CORK[2], ry=4)
    cork.poly([(12, 6), (20, 6), (19, 9), (13, 9)], CHARTER_CORK[2])
    cork.disc(14.5, 4.5, 2, CHARTER_CORK[3], ry=1.5); cork.set(13, 4, CHARTER_CORK[4]); cork.set(14, 3, CHARTER_CORK[4])
    cork.poly([(17, 6), (20, 6), (19, 9), (17, 9)], CHARTER_CORK[1])
    _over(c, cork)
    for x, y in ((27, 5), (27, 6), (27, 7), (26, 6), (28, 6)):         # a sparkle
        c.set(x, y, INK_TEAL[4])
    c.set(27, 6, SHINE)
    c.outline()
    return c


def cartographers_seal():
    c = Canvas()
    # Cartographer's Seal: a chubby stamp with a round wooden head, having just pressed a heart into its wax.
    c.disc(16, 26, 12, SEAL_RED[2], ry=5)
    c.disc(11, 25, 4, SEAL_RED[3], ry=2)
    for x, y, r in ((6, 27, 2), (26, 27, 2.2), (21, 29, 2), (11, 29, 1.6)):
        c.disc(x, y, r, SEAL_RED[2])                                   # soft, rounded drips
    for x, y in ((24, 28), (25, 28), (26, 28), (22, 29), (21, 30)):
        c.set(x, y, SEAL_RED[1])
    base = Canvas()
    base.disc(16, 22.5, 8.5, CHARTER_BRASS[2], ry=3)
    base.disc(14, 21.5, 5, CHARTER_BRASS[3], ry=1.6); base.set(10, 21, CHARTER_BRASS[4]); base.set(11, 20, CHARTER_BRASS[4]); base.set(12, 20, CHARTER_BRASS[4])
    base.poly([(13, 16), (19, 16), (20, 21), (12, 21)], CHARTER_BRASS[2]); base.poly([(13, 16), (15, 16), (14, 21), (12, 21)], CHARTER_BRASS[3])
    _over(c, base)
    heart = ('.XX.XX.', 'XXXXXXX', '.XXXXX.', '..XXX..', '...X...')
    for dy, row in enumerate(heart):
        for dx, mark in enumerate(row):
            if mark == 'X':
                c.set(13 + dx, 26 + dy, SEAL_RED[4])
    head = Canvas()
    wood = ramp('8a5a2e', 'b67d45', 'd9a666', 'f0c88c', 'ffe6bd')              # pale wood
    head.sphere(16, 10, 9, wood, ry=8)
    head.set(12, 4, SHINE); head.set(12, 5, SHINE); head.set(13, 4, SHINE)
    _over(c, head)
    c.outline()
    return c


def black_ink():
    c = Canvas()
    # Black Ink: a squat little inkwell with a curl of ink for hair and a droplet for company.
    c.disc(14, 21, 11.5, NIGHT_INK[2], ry=9)
    c.disc(14, 23, 9, NIGHT_INK[1], ry=6.5)
    for x, y in ((4, 19), (4, 20), (4, 21), (5, 17), (5, 18), (6, 16), (7, 15), (8, 14)):
        c.set(x, y, NIGHT_INK[4])
    for x, y in ((22, 25), (21, 27), (23, 23)):
        c.set(x, y, NIGHT_INK[3])
    rim = Canvas()
    rim.disc(14, 11.5, 7, NIGHT_INK[3], ry=2.6)
    rim.disc(14, 11, 5, NIGHT_INK[0], ry=1.4)
    rim.set(9, 11, NIGHT_INK[4]); rim.set(10, 12, NIGHT_INK[4])
    _over(c, rim)
    curl = Canvas()                                                    # the curl of ink standing up out of the neck
    for x, y in ((13, 10), (14, 10), (13, 9), (14, 9), (13, 8), (14, 8), (13, 7), (14, 6), (14, 7), (15, 5), (16, 4), (17, 4), (15, 6), (18, 5),
                 (16, 5), (17, 5), (18, 6), (17, 7)):
        curl.set(x, y, NIGHT_INK[3])
    curl.set(15, 5, NIGHT_INK[4]); curl.set(16, 4, NIGHT_INK[4])
    _over(c, curl)
    drop = Canvas()
    drop.disc(27, 26, 3.4, NIGHT_INK[3])
    drop.poly([(25, 25), (27.5, 19), (30, 25)], NIGHT_INK[3])
    drop.set(26, 24, NIGHT_INK[4]); drop.set(26, 23, NIGHT_INK[4])
    _over(c, drop)
    c.outline()
    return c


COSMOS = ramp('1a0f3a', '35207a', '5a37b8', '8a5fe0', 'd9b8ff')
WRAPPER = ramp('5a2a08', '9a5a12', 'd9962a', 'ffcf5a', 'fff3bd')


def cosmic_candy():
    c = Canvas()
    # Cosmic Candy: a round sweet of night sky, striped like a boiled one, with a gold star in it and a gold twist of wrapper at each end.
    fan = [(21, 11), (24, 3), (27, 5.5), (31, 5), (29.5, 8.5), (31, 13), (25, 14)]       # the upper right end; the other is the same, turned round
    for turned in (False, True):
        end = Canvas()
        at = (lambda x, y: (32 - x, 32 - y)) if turned else (lambda x, y: (x, y))
        end.poly([at(*point) for point in fan], WRAPPER[2])
        for (x, y), tone in (((25, 4), 4 if not turned else 1), ((27, 7), 3), ((29, 9), 1 if not turned else 4), ((29, 12), 1 if not turned else 3)):
            far = at(x, y)
            near = at(22, 12)
            end.line(near[0], near[1], far[0], far[1], WRAPPER[tone])
        _over(c, end)
    sweet = Canvas()
    sweet.sphere(16, 16, 10.5, COSMOS)
    for y in range(SIZE):                                              # the stripes: one tone lighter, bent round the ball
        for x in range(SIZE):
            dx, dy = x + 0.5 - 16, y + 0.5 - 16
            if sweet.get(x, y) in COSMOS and int((dx + dy + 0.035 * (dx - dy) ** 2 + 40) // 4) % 3 == 0:
                sweet.set(x, y, COSMOS[min(4, COSMOS.index(sweet.get(x, y)) + 1)])
    for x, y in ((11, 21), (22, 10), (23, 19)):                        # far stars
        sweet.set(x, y, SHINE)
    _over(c, sweet)
    star = Canvas()
    star.poly([(16, 9), (18.2, 13.4), (23, 14), (19.5, 17.3), (20.5, 22), (16, 19.7), (11.5, 22), (12.5, 17.3), (9, 14), (13.8, 13.4)], WRAPPER[3])
    star.poly([(16, 9), (18.2, 13.4), (16, 16), (13.8, 13.4)], WRAPPER[4]); star.poly([(9, 14), (13.8, 13.4), (16, 16), (12.5, 17.3)], WRAPPER[4])
    star.poly([(20.5, 22), (16, 19.7), (16, 16), (19.5, 17.3)], WRAPPER[2])
    star.outline(COSMOS[0])
    for y in range(SIZE):
        for x in range(SIZE):
            if star.get(x, y) is not None:
                c.set(x, y, star.get(x, y))
    c.set(15, 13, SHINE); c.set(15, 14, SHINE)
    for x, y in ((8, 11), (9, 10), (10, 9), (9, 9), (8, 12)):          # the gloss of the glaze
        c.set(x, y, SHINE if (x, y) == (9, 9) else COSMOS[4])
    c.outline()
    return c


CROWN_GOLD = ramp('9c4f08', 'e8901a', 'ffc02e', 'ffe066', 'fffbe0')       # light, as the game shades a star that faces the viewer by a third
CROWN_ASH = ramp('16141d', '24212e', '383446', '504b60', '6f6a80')


def crown_star(lit=True):
    """One star of a Starcrowned boss's crown, cut in ten facets: gold while it burns, cold slag with a dying crack once it is out."""
    tones = CROWN_GOLD if lit else CROWN_ASH
    c = Canvas()
    middle, turn = (16, 16.6), math.pi / 5
    rim = [(middle[0] + math.sin(i * turn) * (15 if i % 2 == 0 else 5.8), middle[1] - math.cos(i * turn) * (15 if i % 2 == 0 else 5.8)) for i in range(10)]
    # each point is two facets, the left one lit; the points at the upper left are lighter than those at the lower right
    for i, tone in enumerate((2, 3, 1, 2, 0, 1, 1, 2, 3, 4)):
        c.poly([middle, rim[i], rim[(i + 1) % 10]], tones[tone])
    if lit:
        c.disc(16, 16.4, 3.4, tones[4]); c.disc(15.5, 16, 1.6, SHINE)
        for x, y in ((14, 6), (14, 7), (6, 13), (7, 13)): c.set(x, y, SHINE)
    else:
        for x, y in ((15, 11), (15, 12), (16, 13), (16, 14), (15, 15), (16, 16), (17, 17), (18, 18), (18, 19), (14, 16), (13, 17)):
            c.set(x, y, CROWN_GOLD[0])
        c.set(16, 15, CROWN_GOLD[1]); c.set(16, 16, CROWN_GOLD[1])
    c.outline(CROWN_GOLD[0] if lit else OUTLINE)
    return c


def _ball(c, cx, cy, r):
    """A Poke Ball lit from the upper left."""
    lx, ly = -0.55, -0.65
    lz = math.sqrt(1 - lx * lx - ly * ly)
    for y in range(SIZE):
        for x in range(SIZE):
            dx, dy = (x + 0.5 - cx) / r, (y + 0.5 - cy) / r
            d2 = dx * dx + dy * dy
            if d2 <= 1:
                tone = min(4, int(max(0.0, dx * lx + dy * ly + math.sqrt(1 - d2) * lz) * 4.75 + 0.15))
                color = BALL_RED[tone] if y + 0.5 < cy else BALL_WHITE[max(1, tone)]
                c.set(x, y, OUTLINE if abs(y + 0.5 - cy) <= 1.0 else color)
            elif math.hypot(x + 0.5 - cx, y + 0.5 - cy) <= r + 0.9:
                c.set(x, y, OUTLINE)
    c.disc(cx, cy, r * 0.38, OUTLINE)
    c.disc(cx, cy, max(0.8, r * 0.2), SHINE)
    c.set(int(cx - r * 0.5), int(cy - r * 0.6), SHINE)


def charter(type_name=None):
    c = Canvas()
    # Route Charter: a map between two rollers with water, grass and a route to a cross, sealed with a Poke Ball. With a type, a ribbon in that
    # type's colour hangs from the top roller.
    c.poly([(6, 7), (26, 7), (25, 25), (7, 25)], PARCHMENT[3])
    c.poly([(6, 7), (16, 7), (15, 25), (7, 25)], PARCHMENT[4])
    c.poly([(22, 7), (26, 7), (25, 25), (21, 25)], PARCHMENT[2])
    for y0, shades in ((4, (PARCHMENT[4], PARCHMENT[3], PARCHMENT[1])), (25, (PARCHMENT[1], PARCHMENT[3], PARCHMENT[2]))):
        for i, shade in enumerate(shades):
            for x in range(5, 27):
                c.set(x, y0 + i, shade)
        for x in (3, 4, 27, 28):                                       # the roller knobs
            for i in range(3):
                c.set(x, y0 + i, CHARTER_CORK[3] if x in (3, 27) else CHARTER_CORK[1])
    c.poly([(8, 9), (13, 8), (16, 11), (13, 14), (9, 13)], CHARTER_WATER[2])
    c.set(10, 10, CHARTER_WATER[4]); c.set(11, 10, CHARTER_WATER[4]); c.set(12, 12, CHARTER_WATER[3])
    for tx, ty in ((8, 18), (18, 10)):                                 # tufts of tall grass
        for dx, dy, shade in ((0, 0, 1), (1, -1, 3), (2, 0, 2), (3, -2, 3), (4, 0, 1), (1, 0, 2), (3, 0, 2), (3, -1, 2)):
            c.set(tx + dx, ty + dy, CHARTER_LEAF[shade])
    for x, y in ((9, 22), (11, 21), (13, 20), (14, 18), (16, 17), (18, 16), (20, 15), (21, 13)):
        c.set(x, y, SEAL_RED[1]); c.set(x + 1, y, SEAL_RED[2])
    for d in range(-2, 3):
        c.set(23 + d, 11 + d, SEAL_RED[2]); c.set(23 + d, 11 - d, SEAL_RED[2])
    if type_name:
        base = rgb(charter_types()[type_name])
        def toward(target, amount):
            return tuple(int(base[i] + (target - base[i]) * amount) for i in range(3)) + (255,)
        ribbon = Canvas()
        ribbon.poly([(5, 6), (11, 6), (11, 20), (8, 17), (5, 20)], base)
        ribbon.poly([(5, 6), (7, 6), (7, 18), (5, 20)], toward(255, 0.35))
        ribbon.poly([(9, 6), (11, 6), (11, 20), (9, 18)], toward(0, 0.25))
        _over(c, ribbon)
    _ball(c, 22, 22, 6)
    c.outline()
    return c


def charter_types():
    """The type colours, shared with the affix art, in the order of Rules.TYPES (a Charter's model number is its place in this list)."""
    import affix_art
    order = ('normal', 'fire', 'water', 'electric', 'grass', 'ice', 'fighting', 'poison', 'ground', 'flying', 'psychic', 'bug', 'rock',
             'ghost', 'dragon', 'dark', 'steel', 'fairy')
    return {name: affix_art.TYPE_COLOR[name] for name in order}


ICONS = {
    'resonance_dust': resonance_dust,
    'facet': facet,
    'ascension_core': ascension_core,
    'unique_fragment': unique_fragment,
    'unique_catalyst': unique_catalyst,
    'scouter': scouter,
    'ascension_sigil': ascension_sigil,
    'tower_mark': tower_mark,
    'ascension_dex': ascension_dex,
    'rank_respec': rank_respec,
    'unique_respec': unique_respec,
    'spooky_essence': spooky_essence,
    'apex_shard': apex_shard,
    'tinsel': tinsel,
    'floor_serum': floor_serum,
    'focus_serum': focus_serum,
    'prime_serum': prime_serum,
    'research_journal': research_journal,
    'research_bench': research_bench,
    'reclaimer': reclaimer,
    'wager_altar': wager_altar,
    'charting_atlas': charting_atlas,
    'capture_ticket_rare': lambda: capture_ticket('rare'),
    'capture_ticket_epic': lambda: capture_ticket('epic'),
    'capture_ticket_legendary': lambda: capture_ticket('legendary'),
    'imprint_shard': imprint_shard,
    'voidglass': voidglass,
    'star_core': star_core,
    'surveyors_ink': surveyors_ink,
    'cartographers_seal': cartographers_seal,
    'black_ink': black_ink,
    'cosmic_candy': cosmic_candy,
    'charter': charter,
}


VOUCHER_OFFSET = 1000   # a voucher's custom model number is its loot-form number plus this (CurrencyItems.VOUCHER_MODEL_OFFSET)


def render(name):
    return ICONS[name]().rows()


def mod_icon(scale=4):
    """128x128: the Ascension Sigil enlarged on the dark tablet colour with a one-pixel bezel, for fabric.mod.json."""
    sigil = render('ascension_sigil')
    size = SIZE * scale
    back = (0x07, 0x13, 0x1c, 255)
    bezel = (0x1f, 0x6b, 0x86, 255)
    out = []
    for y in range(size):
        row = []
        for x in range(size):
            edge = x < 4 or y < 4 or x >= size - 4 or y >= size - 4
            pixel = sigil[y // scale][x // scale]
            row.append(bezel if edge else (pixel if pixel[3] else back))
        out.append(row)
    return out


def png_bytes(pixels):
    """A PNG of an RGBA grid, with no libraries."""
    h, w = len(pixels), len(pixels[0])
    raw = bytearray()
    for row in pixels:
        raw.append(0)
        for r, g, b, a in row:
            raw += bytes((r, g, b, a))

    def chunk(kind, data):
        body = kind + data
        return struct.pack('>I', len(data)) + body + struct.pack('>I', zlib.crc32(body) & 0xFFFFFFFF)

    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0))
            + chunk(b'IDAT', zlib.compress(bytes(raw), 9)) + chunk(b'IEND', b''))


if __name__ == '__main__':
    scale = 8
    names = list(ICONS)
    sheet = []
    for y in range(SIZE * scale):
        row = []
        for n in names:
            grid = render(n)
            for x in range(SIZE * scale):
                p = grid[y // scale][x // scale]
                row.append(p if p[3] else (40, 70, 45, 255))
        sheet.append(row)
    open(sys.argv[1] if len(sys.argv) > 1 else 'icons-preview.png', 'wb').write(png_bytes(sheet))
