"""The particles of signature moves: small original pixel pictures, drawn in code.

  resourcepack/assets/ascensionlib/textures/particle/fx/<shape>.png   what the game plays: 4 frames across (born, full, fading, last bit), one row per colour, 16 x 16 each
  <folder>/<shape>_<colour>.png                                       the same second frame alone, for the move maker's little stage (SnobbleGUIOverhaul, sig/fx)

Shapes and colours must match com.ascensionlib.signature.lua.Sprites (SpritesTest checks that). Needs Pillow. Deterministic.
Run: python tools/signature_fx_art.py [folder of the page's pictures] [preview.png]
"""
import math
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', 'resourcepack', 'assets', 'ascensionlib', 'textures', 'particle', 'fx')
COLORS = (('red', 0xE5383B), ('orange', 0xFF7B00), ('gold', 0xFFC300), ('yellow', 0xFFF05A), ('lime', 0x9EF01A), ('green', 0x38B000), ('teal', 0x2EC4B6), ('cyan', 0x48E5FF), ('blue', 0x2667FF), ('navy', 0x1B1F6B),
          ('purple', 0x7B2CBF), ('violet', 0xC77DFF), ('pink', 0xFF70A6), ('white', 0xFFFFFF), ('silver', 0xB8C0CC), ('brown', 0x7F5539), ('black', 0x141414),
          ('sky', 0x9DB7F5), ('sand', 0xB8A038), ('dusk', 0x735797), ('indigo', 0x6F35FC), ('iron', 0x8FA3B8), ('rose', 0xEE99AC))
N, K = 16, 8


def mix(a, b, f): return tuple(int(round(x + (y - x) * f)) for x, y in zip(a, b))


def ramp(rgb):
    """Deep rim, body, light side and glint. Fire-like colours lean to yellow where they are bright, cold ones to white; black gets a violet sheen so that it shows at night."""
    c = (rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255)
    if sum(c) < 90: return (12, 10, 20), (38, 32, 56), (92, 78, 130), (190, 170, 235)
    if c == (255, 255, 255): return (150, 190, 226), (226, 240, 252), (255, 255, 255), (255, 255, 255)
    warm = c[0] > 200 and c[2] < 90
    bright = (255, 236, 120) if warm else (255, 255, 255)
    return mix(c, (20, 8, 50), .42), c, mix(c, bright, .5), mix(c, (255, 255, 255) if not warm else (255, 252, 214), .88)


class Pen:
    """Paints with ramp steps 0-3, in units of the finished picture, around the middle, at a scale."""
    def __init__(self, s): self.s, self.im = s, Image.new('L', (N * K, N * K), 0); self.d = ImageDraw.Draw(self.im)
    def q(self, x, y): return ((x - 8) * self.s + 8) * K, ((y - 8) * self.s + 8) * K
    def poly(self, c, *p): self.d.polygon([self.q(*a) for a in p], fill=c + 1)
    def dot(self, c, x, y, r, ry=None):
        a, b = self.q(x - r, y - (ry or r)), self.q(x + r, y + (ry or r)); self.d.ellipse(a + b, fill=c + 1 if c >= 0 else 0)
    def line(self, c, w, *p):
        for a, b in zip(p, p[1:]): self.d.line(self.q(*a) + self.q(*b), fill=c + 1, width=max(1, int(w * self.s * K)))
    def star(self, c, r, n, inner, turn=-90, x=8, y=8): self.poly(c, *[(x + (r if i % 2 == 0 else r * inner) * math.cos(math.radians(turn + i * 180 / n)), y + (r if i % 2 == 0 else r * inner) * math.sin(math.radians(turn + i * 180 / n))) for i in range(2 * n)])
    def pixels(self):
        src, out = self.im.load(), {}
        for y in range(N):
            for x in range(N):
                seen = {}
                for j in range(1, K, 2):
                    for i in range(1, K, 2): v = src[x * K + i, y * K + j]; seen[v] = seen.get(v, 0) + 1
                v = max(seen, key=lambda q: (seen[q] + (2 if q else 0), q))
                if v: out[x, y] = v - 1
        return out


def fire(p): p.poly(0, (8, .5), (11, 4), (13, 7), (13.5, 11), (11, 15), (5, 15), (2.5, 11), (3, 7), (5.5, 6)); p.poly(1, (8, 3), (10.5, 6), (12, 11), (10, 14), (6, 14), (4, 11), (5, 8)); p.poly(2, (8.2, 6), (10.5, 10.5), (9.5, 14), (6.5, 14), (5.5, 11)); p.poly(3, (8, 9.5), (9.5, 12), (8, 14), (6.6, 12))
def leaf(p): p.poly(0, (14.5, 1.5), (14, 8), (10.5, 13), (5, 13.5), (2.5, 10), (4, 5), (9, 2)); p.poly(1, (13, 3), (12.6, 7.5), (9.6, 11.6), (5.6, 12), (4, 9.6), (5, 6), (9, 3.4)); p.poly(2, (12.6, 3.2), (4.6, 10), (5, 6.4), (9, 3.4)); p.line(0, 1, (1.5, 14.5), (11, 5)); p.line(3, 1, (6, 6), (8.4, 4.4))
def petal(p): p.poly(0, (2, 15), (1.5, 9), (4.5, 3.5), (9.5, 1), (10.6, 4.6), (15, 5.6), (13.5, 10.6), (8.5, 14)); p.poly(1, (3.2, 13.6), (3, 9.4), (5.6, 4.8), (8.8, 2.8), (9.8, 5.8), (13.4, 6.8), (12, 10), (8, 12.8)); p.poly(2, (3.4, 13), (3.4, 9.6), (6, 5.2), (8.4, 3.8), (8, 7.6)); p.line(3, .9, (4.6, 11), (7.4, 6)); p.line(0, .8, (3, 14), (8.6, 8.2))
def snow(p):
    for a in (90, 30, 150):
        x, y = math.cos(math.radians(a)), math.sin(math.radians(a)); p.line(1, 1.7, (8 - 7 * x, 8 - 7 * y), (8 + 7 * x, 8 + 7 * y))
        for s in (1, -1): p.dot(2, 8 + s * 4.6 * x, 8 + s * 4.6 * y, 1.5); p.dot(3, 8 + s * 6.6 * x, 8 + s * 6.6 * y, .9)
    p.dot(3, 8, 8, 2)
def drop(p): p.poly(0, (8, .5), (13, 8.6), (3, 8.6)); p.dot(0, 8, 10, 5.4); p.poly(1, (8, 3), (11.8, 9), (4.2, 9)); p.dot(1, 8, 10, 4.2); p.dot(2, 7, 10.4, 2.8); p.dot(3, 6, 9.6, 1.2)
def bubble(p): p.dot(0, 8, 8, 6.8); p.dot(1, 8, 8, 5.9); p.dot(-1, 8, 8, 4.7); p.dot(2, 5.6, 5.4, 1.8); p.dot(3, 5.2, 5, 1.1); p.dot(2, 10.8, 10.6, 1.1)
def crystal(p): p.poly(0, (8, 0), (12.5, 5), (11, 12), (8, 16), (5, 12), (3.5, 5)); p.poly(1, (8, 2), (11, 5.4), (10, 11.4), (8, 14)); p.poly(2, (8, 2), (8, 14), (6, 11.4), (5, 5.4)); p.poly(3, (8, 2), (5, 5.4), (8, 6.6)); p.line(3, .8, (8, 6.6), (8, 11))
def stone(p): p.poly(0, (2, 12), (1.5, 7), (5, 2.5), (11, 2), (14.5, 6.5), (14, 12), (10, 14.5), (5, 14.5)); p.poly(1, (3.2, 11), (3, 7.4), (6, 3.8), (10.6, 3.4), (13, 7), (12.6, 11), (9.6, 13), (5.6, 13)); p.poly(2, (3.4, 8), (6, 3.8), (10.4, 3.6), (8, 7.4)); p.line(0, 1, (8, 7.6), (10, 10), (9, 12.6)); p.dot(3, 6.4, 5.4, 1)
def zap(p): p.poly(0, (6, 0), (13, 0), (10, 5.4), (14, 5.4), (4, 16), (6.6, 9), (2, 9)); p.poly(1, (7, 1.2), (11.2, 1.2), (8.6, 6.6), (11.6, 6.6), (6, 13), (8, 7.8), (4, 7.8)); p.poly(3, (7.6, 1.8), (9.8, 1.8), (7.4, 7), (5, 7)); p.line(3, .9, (9.6, 7.2), (7.4, 10))
def puff(p):
    for c, k in ((0, 1), (1, .8), (2, .5)):
        for x, y, r in ((5, 9.6, 4), (10.6, 10, 4.2), (8, 5.8, 4.4)): p.dot(c, x - (1 - k) * 1.6, y - (1 - k) * 1.6, r * k)
    p.dot(3, 6, 4.4, 1.2)
def sparkle(p): p.star(0, 8, 4, .3); p.star(1, 7, 4, .32); p.star(2, 4.8, 4, .4); p.dot(3, 8, 8, 1.7); p.line(3, .8, (8, 4), (8, 12)); p.line(3, .8, (4, 8), (12, 8))
def star(p): p.star(0, 8, 5, .52); p.star(1, 6.5, 5, .5); p.star(2, 4.4, 5, .5); p.dot(3, 6.8, 6.8, 1.2)
def love(p):
    for c, k in ((0, 1), (1, .8)): p.dot(c, 8 - 3.2 * k, 8 - 2.8 * k, 3.9 * k); p.dot(c, 8 + 3.2 * k, 8 - 2.8 * k, 3.9 * k); p.poly(c, (8 - 6.6 * k, 8 - 1.2 * k), (8 + 6.6 * k, 8 - 1.2 * k), (8, 8 + 7 * k))
    p.dot(2, 5.6, 5.6, 1.8); p.dot(3, 5, 5, 1)
def skull(p): p.dot(0, 8, 6.8, 6.6); p.poly(0, (4, 10), (12, 10), (12, 15.5), (4, 15.5)); p.dot(2, 8, 6.8, 5.6); p.poly(2, (5, 10), (11, 10), (11, 14.5), (5, 14.5)); p.dot(3, 6, 4, 1.8); p.dot(0, 5.4, 7.4, 1.7); p.dot(0, 10.6, 7.4, 1.7); p.poly(0, (7.4, 9), (8.6, 9), (9, 10.6), (7, 10.6)); p.line(0, .9, (7, 12), (7, 14.6)); p.line(0, .9, (9, 12), (9, 14.6))
def dot(p): p.dot(0, 8, 8, 7.4); p.dot(1, 8, 8, 6); p.dot(2, 7, 7, 3.6); p.dot(3, 6.4, 6.4, 1.6)


SHAPES = (fire, leaf, petal, snow, drop, bubble, crystal, stone, zap, puff, sparkle, star, love, skull)


def frame(shape, f, rgb):
    r = ramp(rgb); im = Image.new('RGBA', (N, N)); px = im.load()
    grow = shape in (bubble, puff)                   # these swell and tear, the others burn down
    pen = Pen((.55, .8, 1, 1)[f] if grow else (.8, 1, .75, .45)[f]); shape(pen); got = pen.pixels()
    for (x, y), v in got.items():
        if grow and f == 3 and (x * 7 + y * 5 + x * y) % 3: continue
        if grow and f == 2 and (x * 3 + y * 7) % 5 == 0 and v == 1: continue
        px[x, y] = r[min(3, v + 1) if f == 0 else max(0, v - 1) if f == 3 and not grow and v < 3 else v] + (255,)
    return im


def main():
    os.makedirs(OUT, exist_ok=True); sheets = []
    for s in SHAPES:
        im = Image.new('RGBA', (4 * N, len(COLORS) * N))
        for j, (_, c) in enumerate(COLORS):
            for f in range(4): im.paste(frame(s, f, c), (f * N, j * N))
        im.save(os.path.join(OUT, s.__name__ + '.png'), optimize=True); sheets.append(im)
    if len(sys.argv) > 1 and sys.argv[1] != '-':
        os.makedirs(sys.argv[1], exist_ok=True)
        for s in SHAPES + (dot,):
            for n, c in COLORS: frame(s, 1, c).save(os.path.join(sys.argv[1], '%s_%s.png' % (s.__name__, n)), optimize=True)
    if len(sys.argv) > 2:
        w = Image.new('RGBA', (len(SHAPES) * 4 * N, 8 * N), (52, 38, 84, 255))
        for i, im in enumerate(sheets):
            for j, k in enumerate((0, 2, 5, 7, 10, 12, 13, 16)): r = im.crop((0, k * N, 4 * N, k * N + N)); w.paste(r, (i * 4 * N, j * N), r)
        h = Image.new('RGBA', (w.width // 2, w.height * 2)); h.paste(w.crop((0, 0, w.width // 2, w.height)), (0, 0)); h.paste(w.crop((w.width // 2, 0, w.width, w.height)), (0, w.height)); h.resize((h.width * 4, h.height * 4), 0).save(sys.argv[2])


if __name__ == '__main__': main()
