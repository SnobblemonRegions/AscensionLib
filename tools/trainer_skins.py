"""The skins of the trainers in the Laboratories and at the Meridian Gate, drawn in code: 64x64 player skins (the wide-armed model).

A pixel is kept as (material, light level) until the very end, so everything is shaded by the same rules: light from above and a little from the left, round
limbs, darker insides, creases at elbow and knee, and whatever lies on the second layer (cap, vest, coat) throws a shadow on what is under it. The faces,
fronts and badges are drawn by hand on top as small pixel maps. Nothing is random except seeded grain, so the output never changes between runs.

The server hands these to Cobblemon as an NPC's player texture (laboratory/TrainerSkins), so they need no client files. Keep each one small: the bytes
travel to every player who comes near a trainer.

usage:  python -I tools/trainer_skins.py                 writes data/ascensionlib/trainer_skins/*.png
        python -I tools/trainer_skins.py --sheet out.png  also draws every skin as a figure, front and back (needs Pillow)
"""
import os
import struct
import sys
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "ascensionlib", "src", "main", "resources", "data", "ascensionlib", "trainer_skins")


# ---------------------------------------------------------------- materials: seven shades, dark to light
def ramp(text):
    return [tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) for h in text.split()]


SLATE = ramp("12141d 1b1f2c 272d3e 353d53 465069 5b6783 7884a1")
NIGHT = ramp("0b0913 14101f 1e192f 2b2442 3b3258 504673 6d6293")
PLUM = ramp("1d1726 2c2439 3f3550 544868 6b5e82 85789d a59abb")
VIOLET = ramp("220d3b 38185c 532984 713fad 9361d3 b78bee e0c6ff")
COPPER = ramp("35170f 57291a 803f28 aa5e3c cd8055 e8a87b fbd6b2")
COAL = ramp("131110 1f1b1a 2d2827 3e3735 514945 685e58 857a71")
RED = ramp("26080c 440e14 68181d 8f2629 b53b35 d5614c f09a7d")
CREAM = ramp("4d4037 77675a a08e7c c4b39d ddd0bb eee5d5 fdf9f0")
LEATHER = ramp("180e0a 291811 3f271a 593a27 755035 946d4b b58e69")
STEEL = ramp("171b20 282e35 3e464f 5b656f 7f8a95 a9b4bd dde4e9")
RUBBER = ramp("3b1a06 63300a 904a10 bd6a18 de8c2b f2b152 ffd88c")
CYAN = ramp("07232b 0c3f4a 13616d 1f8a94 3fb5b8 7fdcd6 d2fbf4")
AMBER = ramp("4a2205 7a3d08 ad610d dc8c1b f6b63c ffd976 fff4c4")
WHITE = ramp("45425f 6a6786 908eac b5b4cd d5d5e6 eceef7 ffffff")

SKIN_FAIR = ramp("7c4636 a0614a c2805f d99d78 eab894 f6d0b0 ffe5cd")
SKIN_TAN = ramp("5c3122 7d4730 9d6040 b97a53 cf956b e0b088 efcaa7")
SKIN_DEEP = ramp("2b1611 40221a 573125 704334 885845 a0705a b98b73")

HAIR_BLACK = ramp("0d0c12 16151e 21202c 2f2e3d 41404f 575667 737286")
HAIR_BROWN = ramp("1c0f0a 2d1910 432718 5b3822 744c30 8f6443 ad8260")
HAIR_SAND = ramp("4a331b 6b4d29 8d6a3b ab8851 c6a56b dcc08a f0dcb0")
HAIR_RUST = ramp("33110a 541d0f 7a2f16 9f4720 bf6431 d9874e f0b07c")
HAIR_GREY = ramp("25262b 3a3c42 53565d 70737a 8f9298 aeb1b5 d0d2d4")
HAIR_NIGHT = ramp("0a0b10 131419 1e1f26 2c2d35 3e3f48 555660 72737e")

# ---------------------------------------------------------------- the canvas
PARTS = {   # name: (u, v of the base layer, u, v of the second layer, width, height, depth)
    "head": (0, 0, 32, 0, 8, 8, 8),
    "body": (16, 16, 16, 32, 8, 12, 4),
    "arm_r": (40, 16, 40, 32, 4, 12, 4),
    "arm_l": (32, 48, 48, 48, 4, 12, 4),
    "leg_r": (0, 16, 0, 32, 4, 12, 4),
    "leg_l": (16, 48, 0, 48, 4, 12, 4),
}
SIDES = "RFLB"          # the wearer's right, front, left, back: the order they stand in on the sheet, so a row of them is a ring round the limb


def grain(seed, x, y):
    """A steady value in -1..1 for a cell."""
    n = zlib.crc32(struct.pack("<3i", seed, x, y)) & 0xFFFFFFFF
    return n / 0x7FFFFFFF - 1.0


class Skin:
    def __init__(self, seed, legend):
        self.seed = seed
        self.legend = legend
        self.px = {}                                        # (part, layer, face, x, y) -> [material, level]

    # ---- single cells
    def size(self, part, face):
        w, h, d = PARTS[part][4:]
        return {"R": (d, h), "L": (d, h), "F": (w, h), "B": (w, h), "T": (w, d), "D": (w, d)}[face]

    def put(self, part, layer, face, x, y, material, level):
        w, h = self.size(part, face)
        if 0 <= x < w and 0 <= y < h:
            self.px[part, layer, face, x, y] = [material, level]

    def nudge(self, part, layer, face, x, y, by):
        cell = self.px.get((part, layer, face, x, y))
        if cell:
            cell[1] += by

    def ring(self, part, r):
        """The face and column a step round the limb falls on."""
        w, _, d = PARTS[part][4:]
        r %= 2 * (w + d)
        for face, width in (("R", d), ("F", w), ("L", d), ("B", w)):
            if r < width:
                return face, r
            r -= width
        raise AssertionError

    # ---- shaded areas
    def cloth(self, part, layer, material, base=3.0, rows=None, faces="RFLB", ends="TD", fall=1.1, weave=0.45, stretch=2):
        """Lays a material over whole faces with the light of a round, hanging thing."""
        w, h, d = PARTS[part][4:]
        rows = rows or (0, h)
        inner = {"arm_r": "L", "arm_l": "R", "leg_r": "L", "leg_l": "R"}.get(part, "")
        for face in faces:
            width = self.size(part, face)[0]
            tone = {"F": 0.25, "B": -0.1, "R": -0.05, "L": -0.35}[face] - (0.75 if face == inner else 0)
            for x in range(width):
                t = (x + 0.5) / width
                round_ = 0.55 - 2.6 * abs(t - 0.44) ** 1.6      # brightest a little left of the middle
                for y in range(*rows):
                    level = base + tone + round_ + fall * (0.5 - (y + 0.5) / h)
                    level += weave * grain(self.seed + ord(face) * 31 + layer * 7 + len(part), x, y // stretch)
                    self.put(part, layer, face, x, y, material, level)
        for face in ends:
            for x in range(w):
                for y in range(d):
                    edge = min(x, w - 1 - x, y, d - 1 - y)
                    level = base + (1.1 if face == "T" else -1.9) + 0.3 * min(edge, 2) + weave * 0.7 * grain(self.seed + ord(face), x // 2, y)
                    self.put(part, layer, face, x, y, material, level)

    def crease(self, part, layer, r, y, length, slope=0, depth=1.2):
        """A fold: a dark line with a lit edge under it, running round the limb."""
        for i in range(length):
            face, x = self.ring(part, r + i)
            yy = y + round(i * slope)
            self.nudge(part, layer, face, x, yy, -depth * (0.65 if i in (0, length - 1) else 1))
            self.nudge(part, layer, face, x, yy + 1, depth * 0.6)

    def band(self, part, layer, y, material, base, height=1, faces="RFLB"):
        for face in faces:
            width = self.size(part, face)[0]
            for x in range(width):
                lit = 0.5 - 1.5 * abs((x + 0.5) / width - 0.44)
                for i in range(height):
                    shade = {"F": 0.3, "B": -0.1, "R": 0, "L": -0.4}[face]
                    self.put(part, layer, face, x, y + i, material, base + lit + shade + (0.4 if i == 0 else 0) - (0.6 if i == height - 1 and height > 1 else 0))

    def lid(self, part, layer, material, base, face="T"):
        w, d = self.size(part, face)
        for x in range(w):
            for y in range(d):
                edge = min(x, w - 1 - x, y, d - 1 - y)
                self.put(part, layer, face, x, y, material, base - 0.7 + 0.45 * min(edge, 2) + 0.35 * grain(self.seed, x, y))

    # ---- hand-drawn maps
    def draw(self, part, layer, face, x, y, rows):
        """Two letters a pixel: a material of the legend and its level; '..' leaves what is there, 'xx' clears it."""
        for j, row in enumerate(rows):
            for i, cell in enumerate(row.split()):
                if cell == "..":
                    continue
                if cell == "xx":
                    self.px.pop((part, layer, face, x + i, y + j), None)
                else:
                    self.put(part, layer, face, x + i, y + j, self.legend[cell[0]], float(cell[1]))

    def mirror(self, source, target, layers=(0, 1)):
        """The left limb from the right one."""
        for (part, layer, face, x, y), cell in list(self.px.items()):
            if part == source and layer in layers:
                width = self.size(part, face)[0]
                self.px[target, layer, {"R": "L", "L": "R"}.get(face, face), width - 1 - x, y] = list(cell)

    # ---- the last pass
    def relief(self):
        """Edges of the second layer catch light above and shade what lies below and beside them."""
        top = {k: v for k, v in self.px.items() if k[1] == 1}
        for (part, _, face, x, y) in top:
            if face in "TD":
                continue
            if y > 0 and (part, 1, face, x, y - 1) not in top:
                self.nudge(part, 1, face, x, y, 0.55)
            if y < self.size(part, face)[1] - 1 and (part, 1, face, x, y + 1) not in top:
                self.nudge(part, 1, face, x, y, -0.45)
                self.nudge(part, 0, face, x, y + 1, -1.15)
                self.nudge(part, 0, face, x, y + 2, -0.35)
            for side in (-1, 1):
                if (part, 1, face, x + side, y) not in top:
                    self.nudge(part, 0, face, x + side, y, -0.55)

    def image(self):
        grid = [[(0, 0, 0, 0)] * 64 for _ in range(64)]
        for (part, layer, face, x, y), (material, level) in self.px.items():
            u0, v0, u1, v1, w, h, d = PARTS[part]
            u, v = (u1, v1) if layer else (u0, v0)
            du, dv = {"R": (0, d), "F": (d, d), "L": (d + w, d), "B": (2 * d + w, d), "T": (d, 0), "D": (d + w, 0)}[face]
            colour = material[max(0, min(6, int(level + 0.5)))]
            grid[v + dv + y][u + du + x] = colour + (255,)
        return grid


# ---------------------------------------------------------------- pieces every figure shares
def head(s, skin, hair, face, side, back=8, shine=1.0):
    """Skin, hair and the hand-drawn face. ``side`` is the right side of the head from the back of the skull (x 0) to the cheek (x 7), mirrored for the left."""
    s.legend.update(s=skin, h=hair)
    s.cloth("head", 0, skin, 4.1, ends="D", fall=0.9, weave=0.2)
    for f in "RLB":
        width = 8
        for x in range(width):
            for y in range(back if f == "B" else 8):
                strand = 0.8 * grain(s.seed + 5 + ord(f), x, 0) + 0.3 * grain(s.seed + 9, x, y)
                gloss = shine * (1.0 if y in (1, 2) else 0.35 if y == 3 else 0)
                level = 2.6 + strand + gloss - 0.17 * y
                if f == "B" or side[y][x] == "h":
                    s.put("head", 0, f, x if f != "L" else 7 - x, y, hair, level)
                elif side[y][x] == "e":
                    s.put("head", 0, f, x if f != "L" else 7 - x, y, skin, 3.0 if y % 2 else 4.4)
                else:
                    s.nudge("head", 0, f, x if f != "L" else 7 - x, y, -0.7 if x < 6 else -0.2)
    for x in range(8):
        for y in range(8):
            s.put("head", 0, "T", x, y, hair, 3.1 + 0.8 * grain(s.seed + 5, x, 0) + (0.9 if y in (3, 4) else 0) - 0.1 * abs(y - 4))
    s.draw("head", 0, "F", 0, 0, face)
    # the corner no face uses is where Cobblemon's model finds the eyelids and the open mouth
    s.extra = [(0, 0, skin, 3), (0, 2, skin, 3), (0, 4, RED, 1)]


SHORT = ["hhhhhhhh", "hhhhhhhh", "hhhhhhhh", "hhhhhhhs", "hhheehss", "hhheesss", "hhhsssss", "hhssssss"]
LONG = ["hhhhhhhh", "hhhhhhhh", "hhhhhhhh", "hhhhhhhh", "hhhhhhhs", "hhhhhhss", "hhhhhhss", "hhhhhhss"]
CROPPED = ["hhhhhhhh", "hhhhhhhh", "hhhhhhhh", "hhhhhhss", "hhheehss", "hhseesss", "hsssssss", "ssssssss"]
BEARDED = ["hhhhhhhh", "hhhhhhhh", "hhhhhhhh", "hhhhhhss", "hhheehss", "hhheehss", "hhshhhhh", "sssshhhh"]


def trousers(s, material, base=2.9, boots=LEATHER, boot_rows=4):
    s.cloth("leg_r", 0, material, base, fall=1.3)
    s.crease("leg_r", 0, 3, 1, 5, 0.3, 0.9)
    s.crease("leg_r", 0, 2, 5, 7, 0.17)
    s.crease("leg_r", 0, 12, 5, 5, -0.2, 0.9)
    s.crease("leg_r", 0, 4, 7, 3, -0.4, 0.8)
    s.mirror("leg_r", "leg_l", (0,))
    s.crease("leg_l", 0, 4, 3, 4, 0.4, 0.8)
    for leg in ("leg_r", "leg_l"):
        top = 12 - boot_rows
        s.cloth(leg, 0, boots, 2.7, rows=(top, 12), ends="D", fall=2.4, weave=0.3)
        s.band(leg, 0, top, boots, 4.0)
        s.band(leg, 0, 11, boots, 0.6)
        for x in (1, 2):
            s.nudge(leg, 0, "F", x, 10, 1.0)                 # the toe cap


def sleeves(s, material, base=3.0, glove=None, glove_rows=3, skin=None):
    s.cloth("arm_r", 0, material, base, fall=1.3, weave=0.3)
    s.crease("arm_r", 0, 3, 5, 6, 0.2)
    s.crease("arm_r", 0, 12, 4, 5, 0.25, 0.9)
    s.crease("arm_r", 0, 1, 2, 4, 0.5, 0.7)
    s.mirror("arm_r", "arm_l", (0,))
    s.crease("arm_l", 0, 4, 7, 4, -0.3, 0.8)
    for arm in ("arm_r", "arm_l"):
        if glove or skin:
            s.cloth(arm, 0, glove or skin, 3.1, rows=(12 - glove_rows, 12), ends="D", fall=1.6, weave=0.3)
            for x in (1, 3):
                s.nudge(arm, 0, "F", x, 11, -0.8)            # between the fingers


def both(s, right, left, layer, face, x, y, rows):
    """The same map on two limbs, mirrored for the left one."""
    s.draw(right, layer, face, x, y, rows)
    width = s.size(right, face)[0]
    flipped = [" ".join(reversed(row.split())) for row in rows]
    s.draw(left, layer, {"R": "L", "L": "R"}.get(face, face), width - x - len(rows[0].split()), y, flipped)


# ---------------------------------------------------------------- the Meridian Gate: slate, violet and copper
FACE_A = [      # short dark fringe
    "h2 h3 h3 h2 h3 h3 h2 h2",
    "h2 h4 h3 h4 h4 h3 h3 h1",
    "h2 h3 h2 h3 h2 h3 h2 h1",
    "h1 h1 s3 s4 s4 s3 h1 h1",
    "s3 w5 i2 s4 s4 i2 w4 s2",
    "s4 s5 s5 s5 s4 s5 s4 s3",
    "s3 s4 s3 s1 s1 s3 s3 s2",
    "s2 s3 s4 s4 s4 s3 s3 s2",
]
FACE_B = [      # hair parted to the side and long
    "h3 h4 h4 h3 h2 h3 h3 h2",
    "h3 h4 h5 h4 h2 h3 h4 h2",
    "h2 h4 h3 s4 s5 h3 h3 h2",
    "h2 h1 h1 s4 s4 h1 h1 h2",
    "h1 w5 i2 s5 s4 i2 w4 h1",
    "h2 s5 s5 s5 s4 s5 s4 h1",
    "h1 s4 s4 s2 s2 s4 s3 h1",
    "h1 s2 s4 s4 s4 s3 s2 h1",
]
FACE_C = [      # cropped, with stubble
    "h3 h4 h4 h4 h4 h3 h3 h2",
    "h2 h3 h4 h4 h3 h3 h3 h2",
    "s3 h3 s4 s5 s5 s4 h2 s2",
    "s3 h1 h1 s4 s4 h1 h1 s2",
    "s3 w5 i2 s4 s4 i2 w4 s2",
    "s4 s5 s4 s5 s4 s4 s4 s3",
    "s2 s3 h2 s1 s1 h2 s2 s2",
    "s1 h2 s3 h2 s3 h2 h1 s1",
]


def cap(s, main, trim, badge, peak):
    """A soft-topped service cap: crown, band, peak over the brow."""
    s.cloth("head", 1, main, 3.6, rows=(0, 2), ends="", fall=0.6, weave=0.3)
    s.lid("head", 1, main, 3.7)
    s.band("head", 1, 2, trim, 3.4)
    s.legend.update(m=main, t=trim, b=badge, p=peak)
    s.draw("head", 1, "F", 0, 0, [
        "m3 m4 m5 b4 b3 m4 m4 m3",
        "m3 m4 b4 b6 b5 b2 m4 m2",
        "t2 t4 t5 b4 b3 t4 t3 t2",
        "p2 p4 p5 p5 p4 p4 p3 p1",
    ])
    for face, x in (("R", 7), ("L", 0)):
        s.put("head", 1, face, x, 3, peak, 1.6)


def gate_guard(variant):
    skin, hair, face, side = [(SKIN_FAIR, HAIR_BLACK, FACE_A, SHORT), (SKIN_DEEP, HAIR_NIGHT, FACE_B, LONG), (SKIN_TAN, HAIR_SAND, FACE_C, CROPPED)][variant]
    s = Skin(100 + variant, dict(w=WHITE, i=[VIOLET, NIGHT, CYAN][variant], n=SLATE, v=VIOLET, c=COPPER, l=LEATHER, g=NIGHT, e=STEEL))
    head(s, skin, hair, face, side)
    cap(s, SLATE, VIOLET, COPPER, NIGHT)
    if variant == 1:                                            # a tail of hair down the back
        s.draw("head", 1, "B", 2, 3, ["v3 v4 v3 v2", "h3 h4 h3 h2", "h3 h3 h4 h2", "h2 h4 h3 h2", ".. h3 h2 .."])
        s.draw("body", 1, "B", 3, 0, ["h3 h2", "h2 h1"])
    s.cloth("body", 0, SLATE, 3.1)
    s.crease("body", 0, 5, 8, 5, 0.3)
    s.crease("body", 0, 17, 7, 6, -0.2)
    s.draw("body", 0, "F", 1, 0, ["v3 v4 s2 s1 v3 v2", ".. v3 v4 v3 v2 .."])
    # the padded vest
    s.cloth("body", 1, NIGHT, 3.7, rows=(1, 8), ends="", fall=1.6, weave=0.25)
    s.draw("body", 1, "F", 0, 0, [
        ".. n4 .. .. .. .. n3 ..",
        ".. n4 n3 xx xx n4 n3 ..",
        "g3 g4 g4 g2 v5 g4 g4 g2",
        "g4 g5 g5 g2 v4 g4 g5 g2",
        "g2 g2 g2 g1 v3 g2 g2 g1",
        "n3 n5 n4 g2 v5 n5 n4 n2",
        "n3 c5 n3 g2 v4 n4 n3 n2",
        "n2 n2 n1 g1 v2 n2 n1 n1",
    ])
    s.draw("body", 1, "B", 0, 0, [
        ".. n3 .. .. .. .. n4 ..",
        "g3 n3 g3 g4 g4 g3 n4 g2",
        "g3 g4 v3 v4 v4 v3 g4 g2",
        "g3 g3 g3 g4 g3 g3 g3 g2",
        "g1 g2 g2 g2 g2 g2 g1 g1",
        "g3 g4 g4 g5 g4 g4 g3 g2",
        "g3 g3 g4 g4 g4 g3 g3 g2",
        "g1 g1 g2 g2 g2 g1 g1 g1",
    ])
    # belt and pouches
    s.band("body", 1, 9, LEATHER, 3.4)
    s.draw("body", 1, "F", 0, 9, ["l3 l4 l3 c4 c5 l3 l4 l2", "l4 l5 .. c2 c3 .. l4 l3", "l2 l2 .. .. .. .. l2 l1"])
    s.draw("body", 1, "R", 0, 9, ["l3 l4 l4 l3", "l3 l5 l4 ..", "l1 l2 l2 .."])
    # arms: a violet pad with a copper rim, dark gloves
    sleeves(s, SLATE, 3.1, NIGHT)
    for arm in ("arm_r", "arm_l"):
        s.cloth(arm, 1, VIOLET, 2.5, rows=(0, 3), ends="T", fall=1.6, weave=0.2)
        s.band(arm, 1, 3, COPPER, 2.8)
        s.band(arm, 1, 8, NIGHT, 3.6)
    both(s, "arm_r", "arm_l", 1, "R", 0, 0, ["v4 v5 v4 v3", "v2 v1 v1 v2", "v3 v4 v3 v2"])
    both(s, "arm_r", "arm_l", 1, "F", 0, 0, ["v3 v5 v4 v3", "v2 v1 v1 v1", "v3 v4 v3 v2"])
    both(s, "arm_r", "arm_l", 1, "B", 0, 0, ["v3 v4 v4 v3", "v1 v1 v1 v2", "v2 v3 v3 v3"])
    # legs: knee pads and boots
    trousers(s, SLATE, 2.7, NIGHT, 4)
    both(s, "leg_r", "leg_l", 1, "F", 0, 4, ["g3 g5 g4 g3", "g3 v4 v3 g2", "g1 g3 g2 g1"])
    both(s, "leg_r", "leg_l", 1, "R", 2, 4, ["g2 g3", "g2 g2", ".. g1"])
    both(s, "leg_r", "leg_l", 1, "R", 1, 0, ["l3 l4 l3", "l2 l3 l2", "l1 l1 l1"])
    return s


def gate_technician():
    s = Skin(140, dict(w=WHITE, i=CYAN, c=COPPER, y=CYAN, l=LEATHER, o=RUBBER, e=STEEL, p=PLUM, v=VIOLET, r=CREAM, g=NIGHT))
    head(s, SKIN_TAN, HAIR_RUST, [
        "h3 h4 h5 h3 h4 h5 h3 h2",
        "h4 h5 h3 h4 h5 h3 h4 h2",
        "h3 h2 h4 h2 h3 h4 h2 h2",
        "h2 h1 h1 s4 s4 h1 h1 h1",
        "s3 w5 i2 s4 s4 i2 w4 s2",
        "s4 s5 s5 s5 s4 s5 s4 s3",
        "s3 s4 s4 s1 s1 s2 s4 s2",
        "s2 g2 s4 s4 s4 s3 s2 s2",
    ], SHORT)
    # tufts standing off the head, and the goggles pushed up into them
    s.draw("head", 1, "T", 0, 0, [
        ".. h4 .. .. h3 .. .. ..", "h3 h5 h4 .. h4 h5 .. h3", ".. h4 .. h5 h4 .. h4 ..", ".. .. h5 h4 .. .. h5 h3",
        "h4 h5 .. .. h4 h5 h3 ..", ".. h4 .. h4 h5 .. .. ..", "h3 .. h5 h4 .. .. h4 h3", ".. .. h4 .. .. h4 h3 ..",
    ])
    s.draw("head", 1, "F", 0, 0, [
        "h4 .. h5 h4 .. h5 .. h3",
        "l3 c4 c5 c5 l3 c5 c4 c3",
        "l3 c4 y6 y4 c3 y5 y4 c2",
        "l1 c2 y4 y3 c2 y3 y2 c1",
    ])
    for f in "RL":
        order = (lambda row: row) if f == "R" else (lambda row: " ".join(reversed(row.split())))
        s.draw("head", 1, f, 0, 1, [order(r) for r in ("l2 l3 l3 l4 l4 l4 c4 c5", "l1 l2 l2 l3 l3 l3 c3 c4", ".. .. .. .. .. .. .. c2")])
    s.draw("head", 1, "B", 0, 1, ["l3 l3 l4 e5 e4 l3 l3 l2", "l2 l2 l3 e3 e2 l2 l2 l1"])
    s.draw("head", 1, "R", 2, 4, [".. g4 g3", "g3 y5 g2", ".. g2 g1"])           # a headset on the right ear
    s.draw("head", 1, "F", 0, 6, ["g3 g4"])
    s.draw("head", 1, "R", 4, 6, ["g2 g3 g3 g3"])
    # a jumpsuit, open at the neck, sleeves rolled into the gloves
    s.cloth("body", 0, PLUM, 3.3)
    s.crease("body", 0, 5, 4, 6, 0.3)
    s.crease("body", 0, 6, 7, 6, -0.2, 0.9)
    s.crease("body", 0, 17, 5, 6, 0.2)
    s.draw("body", 0, "F", 0, 0, [
        "p4 p5 r4 s3 s2 r3 p4 p3",
        "p3 p5 p4 r4 r3 p4 p4 p2",
        ".. .. p4 e4 p2 .. .. ..",
        ".. .. .. e2 p2 .. .. ..",
        ".. .. .. e4 p2 .. .. ..",
        ".. .. .. e2 p2 .. .. ..",
        ".. .. .. e3 p2 .. .. ..",
    ])
    # harness, a gauge on the chest, the cable over the shoulder
    s.draw("body", 1, "F", 0, 0, [
        ".. l4 .. .. .. .. l4 ..",
        ".. l4 .. .. .. .. l4 ..",
        ".. l3 .. .. .. c4 c5 c3",
        ".. l4 .. .. .. c4 y6 c2",
        ".. l3 .. .. .. c2 y3 c1",
        ".. l3 l4 l3 l3 l4 l3 ..",
        ".. .. l1 l1 l1 l1 .. ..",
    ])
    s.draw("body", 1, "B", 0, 0, [
        ".. l4 .. .. .. .. l4 ..",
        ".. l3 l4 .. .. l4 l3 ..",
        ".. .. l3 e5 e4 l3 .. ..",
        ".. o4 o5 o5 o4 o4 o3 ..",
        ".. o3 l2 l3 l3 l2 o3 ..",
        ".. o4 l3 l4 l3 l2 o3 ..",
        ".. o2 o3 o3 o3 o3 o2 ..",
        ".. .. o2 o2 o2 o1 .. ..",
    ])
    # the tool belt
    s.band("body", 1, 8, LEATHER, 3.9)
    s.draw("body", 1, "F", 0, 8, ["l4 l5 l4 c5 c4 l4 l5 l3", "e5 l4 .. c2 c2 .. l4 o5", "l4 l5 .. .. .. .. l5 l3", "l2 l3 .. .. .. .. l2 l1"])
    s.draw("body", 1, "R", 0, 8, ["l3 l4 l4 l4", "o5 l3 e6 l3", "l4 l3 l5 l4", "l2 l1 l2 l2"])
    s.draw("body", 1, "L", 0, 8, ["l4 l4 l4 l3", "l4 c5 l3 e5", "l4 l5 l3 l4", "l2 l2 l1 l2"])
    s.draw("body", 1, "B", 0, 8, ["l3 l4 l4 l4 l4 l4 l3 l3", ".. l4 l5 l3 .. e5 .. ..", ".. l2 l3 l2 .. e3 .. .."])
    sleeves(s, PLUM, 3.3, RUBBER, 6)
    for arm in ("arm_r", "arm_l"):
        s.cloth(arm, 1, RUBBER, 4.0, rows=(5, 7), ends="", fall=0.5, weave=0.2)
        s.band(arm, 1, 0, PLUM, 4.4)
    # cyan cable wound round the right glove; a clip on the left one
    for i in range(16):
        f, x = s.ring("arm_r", i)
        s.put("arm_r", 1, f, x, 8 + (i // 4) % 3, CYAN, 4.6 - (1.4 if f == "L" else 0) - (0.8 if x in (0, 3) else 0))
    s.draw("arm_l", 1, "F", 0, 8, [".. e4 e5 ..", ".. e2 e3 .."])
    both(s, "arm_r", "arm_l", 0, "F", 0, 9, ["o2 o3 o3 o2", "o3 o4 o4 o2", "o2 o4 o2 o3"])
    trousers(s, PLUM, 2.9, LEATHER, 4)
    both(s, "leg_r", "leg_l", 1, "F", 0, 4, [".. p5 p4 ..", "p3 p4 p3 p2", ".. p2 p2 .."])
    s.draw("leg_r", 1, "R", 0, 0, ["l3 l4 l4 l3", "l3 e5 l3 l2", "l2 e3 l3 l2", "l1 l1 l1 l1"])
    s.draw("leg_l", 1, "L", 0, 0, ["l3 l4 l4 l3", "l3 l4 c5 l2", "l1 l2 c3 l1"])
    return s


def director_voss():
    s = Skin(160, dict(w=WHITE, i=VIOLET, v=VIOLET, n=NIGHT, e=STEEL, c=COPPER, y=CYAN, p=PLUM, d=WHITE))
    head(s, SKIN_FAIR, WHITE, [
        "h4 h5 v4 h5 h6 h5 h4 h3",
        "h4 h5 v5 v4 h5 h6 h5 h3",
        "h3 h2 v3 s5 h4 h5 h5 h3",
        "h2 n3 n2 s4 s4 n2 n3 h3",
        "h2 w6 v4 s5 s4 v4 w5 h2",
        "s3 s3 s4 s6 s4 s4 s3 h2",
        "s2 s4 s3 s1 s1 s2 s3 s2",
        "s1 s2 s4 s4 s4 s3 s2 s1",
    ], ["hhhhhhhh", "hhhhhhhh", "hhhhhhhh", "hhhhhhhh", "hhheehhh", "hhheesss", "hhhsssss", "hhssssss"], shine=1.2)
    # hair swept over to one side
    s.draw("head", 1, "F", 0, 0, [
        ".. h5 v5 h5 h6 h6 h5 h4",
        ".. .. v4 v5 h5 h6 h6 h4",
        ".. .. .. .. .. h4 h5 h5",
        ".. .. .. .. .. .. .. h4",
    ])
    s.draw("head", 1, "L", 0, 0, ["h5 h5 h4 h5 h4 h4 h3 h3", "h5 h6 h5 h4 h5 h4 h4 h3", "h5 h5 h6 h5 h4 h4 h3 ..", "h4 h5 h4 h5 h4 h3 .. ..", "h4 h4 h3 .. .. .. .. ..", "h3 .. .. .. .. .. .. .."])
    s.draw("head", 1, "R", 0, 0, ["h3 h4 h4 h4 h5 h4 h5 ..", "h3 h4 h5 h4 h5 h5 .. ..", ".. h3 h4 h4 h4 .. .. .."])
    s.draw("head", 1, "T", 0, 0, [
        "h4 h4 h3 h4 h4 h4 h4 h3", "h4 h5 h4 h4 h5 h4 h5 h4", "h4 h5 h5 h4 h5 h5 h5 h4", "h5 h5 v4 h5 h5 h6 h5 h4",
        "h4 h5 v5 h5 h6 h6 h5 h5", "h5 h5 v5 v4 h5 h6 h6 h5", ".. h5 v5 v5 h5 h6 h5 h5", ".. h5 v4 v5 h6 h6 h5 h4",
    ])
    s.draw("head", 1, "B", 0, 0, ["h4 h4 h5 h4 h5 h4 h4 h3", "h4 h5 h5 h4 h5 h5 h4 h3", "h3 h4 h5 h4 h4 h5 h3 h3", ".. h4 h3 h4 h4 h3 h3 .."])
    # the high collar stands round the head
    s.draw("head", 1, "B", 0, 5, ["v4 v3 v3 v4 v4 v3 v3 v3", "n3 n4 n4 n4 n4 n4 n3 n2", "n3 n3 n4 n4 n4 n3 n3 n2"])
    s.draw("head", 1, "R", 0, 5, ["v3 v3 v4 v3 .. .. .. ..", "n3 n3 n4 n4 v4 v3 .. ..", "n2 n3 n3 n4 n4 n4 v4 v3"])
    s.draw("head", 1, "L", 0, 5, [".. .. .. .. v3 v4 v3 v3", ".. .. v3 v4 n4 n4 n3 n3", "v4 v4 n4 n4 n4 n3 n3 n2"])
    s.draw("head", 1, "F", 0, 7, ["v4 .. .. .. .. .. .. v3"])
    # waistcoat, scarf and the ring on its chain
    s.cloth("body", 0, VIOLET, 2.4, fall=1.0, weave=0.3)
    s.draw("body", 0, "F", 1, 0, [
        "d4 d5 d5 d4 d4 d3",
        "v1 d4 d5 d4 d3 v1",
        "v2 v2 d4 d3 v2 v1",
        "v2 c5 v3 v3 c4 v1",
        "v3 v3 v4 v3 v2 v1",
        "v2 v3 c5 v2 v2 v1",
        "v2 v3 v3 v2 v2 v1",
        "v2 v3 c5 v2 v2 v1",
        "n2 n3 c5 c4 n3 n1",
        "n2 n2 n3 n2 n2 n1",
        "n2 n3 n3 n2 n2 n1",
        "n1 n2 n2 n2 n1 n1",
    ])
    # the coat: open in front with violet facings
    s.cloth("body", 1, NIGHT, 3.2, ends="T", fall=1.0, weave=0.3)
    s.crease("body", 1, 16, 5, 6, 0.25)
    s.crease("body", 1, 18, 9, 5, -0.3, 0.9)
    s.draw("body", 1, "F", 0, 0, [
        "n4 v5 xx xx xx xx v5 n3",
        "n4 v5 v4 xx xx v4 v4 n3",
        "n4 n4 v5 xx xx v4 n4 n3",
        "n4 n5 v4 xx xx v3 n4 n2",
        "n3 n4 v4 xx xx v3 n4 n2",
        "n3 n4 v3 xx xx v3 n3 n2",
        "n3 c5 n4 xx xx n4 c4 n2",
        "n3 n4 v3 xx xx v3 n3 n2",
        "n2 n4 v3 xx xx v2 n3 n2",
        "n3 n4 v3 xx xx v2 n3 n1",
        "n3 n3 v3 xx xx v2 n3 n1",
        "n2 n3 v2 xx xx v2 n2 n1",
    ])
    s.draw("body", 1, "B", 0, 0, [
        "v3 v4 v4 v4 v4 v4 v4 v3",
        ".. .. .. n5 n4 .. .. ..",
        ".. .. n4 v5 v4 n4 .. ..",
        ".. .. v5 n1 n1 v4 .. ..",
        ".. .. v4 n1 n1 v3 .. ..",
        ".. .. n3 v4 v3 n3 .. ..",
        "n3 n4 n4 n4 n4 n4 n3 n2",
        "n3 n3 n4 n2 n3 n3 n3 n2",
        "c4 c5 c5 v5 v4 c5 c4 c3",
        "n2 n3 n3 n1 n2 n3 n2 n1",
    ])
    # sleeves with violet cuffs, dark gloves, shoulder boards with a copper edge
    sleeves(s, NIGHT, 3.1, NIGHT, 3)
    for arm in ("arm_r", "arm_l"):
        s.cloth(arm, 1, NIGHT, 3.9, rows=(0, 2), ends="T", fall=0.8, weave=0.2)
        s.band(arm, 1, 2, COPPER, 3.7)
        s.band(arm, 1, 8, VIOLET, 3.8)
        s.cloth(arm, 1, NIGHT, 3.6, rows=(6, 8), ends="", fall=1.0, weave=0.25)
    both(s, "arm_r", "arm_l", 1, "R", 0, 0, ["n4 v5 v4 n4", "n3 v3 v2 n3"])
    s.draw("arm_l", 0, "F", 0, 10, ["n3 v6 v5 n2"])
    s.draw("arm_l", 0, "L", 0, 10, ["n4 v5 v4 n2"])
    # trousers and boots under the coat's skirts
    trousers(s, SLATE, 2.0, NIGHT, 5)
    for leg in ("leg_r", "leg_l"):
        s.cloth(leg, 1, NIGHT, 3.0, rows=(0, 9), ends="", fall=1.5, weave=0.35)
        s.band(leg, 1, 9, VIOLET, 3.0)
    s.crease("leg_r", 1, 1, 2, 4, 0.6)
    s.crease("leg_r", 1, 12, 3, 4, 0.7)
    s.crease("leg_l", 1, 9, 1, 4, 0.6)
    s.crease("leg_l", 1, 12, 4, 4, -0.5)
    both(s, "leg_r", "leg_l", 1, "F", 2, 0, ["v3 xx", "v3 xx", "v3 xx", "v4 xx", "v3 xx", "v3 xx", "v3 xx", "v2 xx", "v2 xx", "v2 xx"])
    both(s, "leg_r", "leg_l", 1, "F", 1, 7, ["n3 v3", "n3 v2"])
    for y in range(10):                                         # the skirts are cut open between the legs
        s.px.pop(("leg_r", 1, "L", 3, y), None)
        s.px.pop(("leg_l", 1, "R", 0, y), None)
    both(s, "leg_r", "leg_l", 1, "B", 0, 4, ["v3", "v3", "v2", "v2", "v2", "v2"])
    return s


# ---------------------------------------------------------------- the Laboratories: coal, brick red, copper and cream
def helmet(s):
    s.cloth("head", 1, COAL, 3.9, rows=(0, 3), ends="", fall=1.2, weave=0.2)
    s.lid("head", 1, COAL, 4.2)
    s.draw("head", 1, "T", 3, 0, ["r3 r3", "r4 r4", "r4 r4", "r5 r4", "r5 r4", "r5 r4", "r4 r4", "r4 r3"])
    s.draw("head", 1, "F", 0, 0, [
        "k3 k4 k5 r5 r4 k4 k4 k3",
        "k3 a4 a6 a5 a4 a4 a3 k2",
        "k2 a2 a4 a3 a3 a2 a2 k1",
        "k2 k3 k3 k3 k2 k2 k2 k1",
    ])
    s.draw("head", 1, "B", 0, 0, ["k3 k4 k4 r5 r4 k4 k4 k3", "k3 k4 k5 r4 r4 k4 k4 k2", "k3 k3 k4 r4 r3 k4 k3 k2", "k2 k2 k3 k3 k3 k2 k2 k1"])
    for f in "RL":
        turn = (lambda row: row) if f == "R" else (lambda row: " ".join(reversed(row.split())))
        s.draw("head", 1, f, 0, 2, [turn(r) for r in ("k3 k3 k4 c5 c4 k4 k3 k3", "k2 k3 k4 c3 c2 k3 k2 k2", ".. k2 k3 k3 k2 k1 .. ..", ".. .. .. l3 l2 .. .. ..", ".. .. .. .. l3 l2 .. ..", ".. .. .. .. .. l3 l2 ..")])


def lab_guard(variant):
    skin, hair, face, side, eyes = [(SKIN_TAN, HAIR_BROWN, FACE_C, CROPPED, HAIR_BLACK), (SKIN_FAIR, HAIR_RUST, FACE_B, LONG, CYAN), (SKIN_DEEP, HAIR_BLACK, FACE_A, SHORT, NIGHT)][variant]
    s = Skin(200 + variant, dict(w=WHITE, i=eyes, k=COAL, r=RED, c=COPPER, l=LEATHER, m=CREAM, a=AMBER, e=STEEL))
    head(s, skin, hair, face, side)
    helmet(s)
    if variant == 1:
        s.draw("head", 1, "B", 2, 4, [".. h4 h3 ..", "h3 h5 h4 h2", "h3 h4 h4 h2", "h2 h3 h4 h2"])
        s.draw("body", 1, "B", 3, 0, ["h4 h3", "h3 h2"])
    s.cloth("body", 0, COAL, 3.4)
    s.crease("body", 0, 5, 9, 5, 0.2)
    s.draw("body", 0, "F", 1, 0, ["m4 m5 s2 s1 m4 m3", ".. m4 m3 m3 m2 .."])
    # breastplate: two brick-red plates over a cream band
    s.cloth("body", 1, RED, 3.3, rows=(1, 8), ends="", fall=1.6, weave=0.2)
    s.draw("body", 1, "F", 0, 0, [
        ".. l4 .. .. .. .. l3 ..",
        "r3 l4 r4 xx xx r4 l3 r2",
        "r4 r5 r5 r4 r3 r4 r4 r2",
        "r3 r5 r4 r4 r3 r4 r3 r2",
        "r2 r3 r3 r3 r2 r3 r2 r1",
        "m3 m5 m5 c5 c4 m4 m4 m2",
        "k3 k4 k4 c3 c2 k4 k3 k2",
        "k2 k3 k3 k3 k3 k3 k2 k1",
    ])
    s.draw("body", 1, "B", 0, 0, [
        ".. l3 .. .. .. .. l4 ..",
        "r3 l3 r4 r4 r4 r4 l4 r2",
        "r3 r4 r5 r5 r4 r4 r4 r2",
        "r3 r4 r4 r5 r4 r4 r3 r2",
        "r2 r2 r3 r3 r3 r3 r2 r1",
        "m3 m4 m4 m5 m4 m4 m4 m2",
        "k3 k4 k4 k4 k4 k4 k3 k2",
        "k2 k2 k3 k3 k3 k3 k2 k1",
    ])
    for f in "RL":
        s.draw("body", 1, f, 0, 1, ["xx xx xx xx", "r3 xx xx r3", "r3 l3 l3 r3", "r2 r2 r2 r2", "m3 m3 m3 m3", "k3 k3 k3 k2", "k2 k2 k2 k1"])
    s.band("body", 1, 9, LEATHER, 3.4)
    s.draw("body", 1, "F", 0, 9, ["l3 l4 l4 e5 e4 l4 l4 l2", ".. .. .. e3 e2 .. l5 l4", ".. .. .. .. .. .. l2 l2"])
    s.draw("body", 1, "L", 0, 9, ["l4 l4 l3 l3", "l5 k4 k3 ..", "l2 k3 k2 .."])
    s.draw("body", 1, "R", 0, 9, ["l3 l3 l4 l4", ".. e5 e4 ..", ".. e2 e2 .."])
    sleeves(s, COAL, 3.4, LEATHER, 3)
    for arm in ("arm_r", "arm_l"):
        s.cloth(arm, 1, RED, 2.9, rows=(0, 4), ends="T", fall=2.0, weave=0.2)
        s.band(arm, 1, 3, CREAM, 3.1)
        s.band(arm, 1, 8, LEATHER, 3.7)
    both(s, "arm_r", "arm_l", 1, "R", 0, 0, ["r4 r5 r4 r3", "r3 c5 c3 r2", "r2 r2 r2 r1"])
    both(s, "arm_r", "arm_l", 1, "F", 0, 0, ["r3 r5 r4 r3", "r3 r4 r3 r2", "r2 r2 r2 r1"])
    both(s, "arm_r", "arm_l", 1, "B", 0, 0, ["r3 r4 r4 r3", "r2 r3 r3 r3", "r1 r2 r2 r2"])
    trousers(s, COAL, 3.0, LEATHER, 4)
    both(s, "leg_r", "leg_l", 1, "F", 0, 4, ["r3 r4 r3 ..", "r2 r3 r2 ..", "k1 k2 k1 .."])
    both(s, "leg_r", "leg_l", 1, "R", 2, 4, ["k3 k3", "k2 k2"])
    return s


def lab_lieutenant():
    s = Skin(240, dict(w=WHITE, i=AMBER, k=COAL, r=RED, c=COPPER, l=LEATHER, m=CREAM, a=AMBER, e=STEEL, g=NIGHT))
    head(s, SKIN_DEEP, HAIR_NIGHT, [
        "h2 h3 h3 h2 h3 h3 h2 h2",
        "h2 h3 h4 h3 h2 h3 h3 h2",
        "h2 h3 s4 s5 s5 s4 h3 h1",
        "h2 h1 h1 s4 s4 h1 h1 h1",
        "h1 w5 i3 s5 s4 i3 w4 h1",
        "s3 s5 s5 s5 s4 s5 s4 s2",
        "s2 s4 s3 r1 r1 s2 s3 s2",
        "s1 s3 s4 s4 s4 s3 s2 s1",
    ], LONG)
    # the beret, pulled down on the left
    s.lid("head", 1, RED, 4.2)
    s.draw("head", 1, "T", 2, 2, ["r5 r5 r5 r4", "r5 r6 r5 r4", "r5 r5 r5 r5"])
    s.draw("head", 1, "F", 0, 0, ["r4 r5 r5 r5 r5 r4 r4 r3", "r2 r3 r4 c5 c4 r5 r4 r3", "l2 l3 l3 c3 c2 r4 r3 r3", ".. .. .. .. .. l3 l3 r2"])
    s.draw("head", 1, "L", 0, 0, ["r4 r5 r5 r5 r4 r4 r4 r3", "r4 r4 r5 r4 r5 r4 r3 r3", "r3 r4 r4 r5 r4 r3 r3 r2", "r3 r3 r4 r3 r3 r2 l2 l2", "l2 r2 r2 r2 l2 .. .. .."])
    s.draw("head", 1, "R", 0, 0, ["r3 r4 r4 r5 r4 r4 r5 r4", "r3 r3 r3 r4 r3 r3 r3 r3", "l2 l2 l3 l3 l3 l3 l3 l2"])
    s.draw("head", 1, "B", 0, 0, ["r4 r4 r5 r5 r4 r4 r4 r3", "r4 r4 r4 r5 r4 r4 r3 r3", "r2 r3 r3 l3 l3 l3 l2 l2"])
    s.draw("head", 1, "B", 2, 4, ["h3 h4 h4 h2", "h4 h5 h4 h3", "h3 h4 h3 h2"])                      # a knot of hair
    # a long cream officer's jacket, red facings, a cord on the shoulder
    s.cloth("body", 0, CREAM, 3.9)
    s.crease("body", 0, 5, 7, 6, 0.2, 1.0)
    s.crease("body", 0, 17, 5, 6, -0.2, 1.0)
    s.cloth("body", 1, CREAM, 4.1, ends="", fall=1.2, weave=0.3)
    s.crease("body", 1, 16, 4, 6, 0.3, 1.0)
    s.crease("body", 1, 17, 7, 5, -0.3, 0.9)
    s.draw("body", 0, "F", 2, 0, ["k3 k4 k3 k2", "k3 r4 r3 k2", "k3 r3 r2 k2"])
    s.draw("body", 1, "F", 0, 0, [
        "m4 r4 xx xx xx xx r4 m3",
        "m4 r5 r4 xx xx r4 r3 m3",
        "c5 m5 r5 r4 r3 r3 m4 m3",
        "m3 c5 m5 r4 m2 m4 a5 m3",
        "m4 m3 c5 c5 m2 m4 a3 m2",
        "m4 m5 m4 m4 m2 m5 m4 m2",
        "m3 m4 m5 c5 m2 m4 m3 m2",
        "k3 k4 k4 e5 e4 k4 k3 k2",
        "m2 m3 m3 e3 e2 m3 m2 m1",
        "m4 m5 m5 m3 m2 m5 m4 m3",
        "m3 m5 m4 m3 m2 m4 m4 m2",
        "r2 r3 r3 r3 r2 r3 r2 r1",
    ])
    s.band("body", 1, 7, COAL, 3.4, faces="RLB")
    s.band("body", 1, 11, RED, 2.7, faces="RLB")
    s.draw("body", 1, "B", 0, 0, ["r3 r4 r4 r4 r4 r4 r4 r3"])
    s.draw("body", 1, "B", 3, 8, ["m2", "m2", "m2"])
    s.draw("body", 1, "L", 1, 6, ["g4 g3", "g5 g3", "a5 g2", "g2 g1"])                              # the radio on the hip
    sleeves(s, CREAM, 3.9, LEATHER, 3)
    for arm in ("arm_r", "arm_l"):
        s.band(arm, 1, 0, RED, 4.2)
        s.lid(arm, 1, RED, 4.2)
        s.band(arm, 1, 1, COPPER, 3.6)
        s.cloth(arm, 1, RED, 3.4, rows=(7, 9), ends="", fall=0.6, weave=0.2)
        s.band(arm, 1, 6, COPPER, 3.6)
    s.draw("arm_l", 1, "L", 0, 3, [".. r4 r4 ..", ".. m5 m4 ..", ".. r3 r2 .."])
    trousers(s, COAL, 3.0, LEATHER, 5)
    for leg in ("leg_r", "leg_l"):                              # the jacket's skirt, and the red stripe down the leg
        s.cloth(leg, 1, CREAM, 3.7, rows=(0, 2), ends="", fall=0.5, weave=0.25)
        s.band(leg, 1, 2, RED, 2.7)
        outer = "R" if leg == "leg_r" else "L"
        for y in range(3, 7):
            s.put(leg, 0, outer, 1, y, RED, 3.6 - 0.2 * y)
            s.put(leg, 0, outer, 2, y, RED, 3.0 - 0.2 * y)
    both(s, "leg_r", "leg_l", 1, "F", 3, 0, ["xx", "xx", "xx"])
    return s


def lab_head():
    s = Skin(260, dict(w=WHITE, i=STEEL, k=COAL, r=RED, c=COPPER, l=LEATHER, m=CREAM, a=AMBER, e=STEEL))
    head(s, SKIN_TAN, HAIR_GREY, [
        "h4 h5 h5 h4 h5 h5 h4 h3",
        "h3 h4 h5 h5 h4 h4 h4 h3",
        "h3 s4 h4 s5 s5 s4 s5 h2",
        "s3 h2 h2 s3 s3 h2 s6 s2",
        "s3 w5 i1 s4 s3 i1 s6 s2",
        "s3 s4 s4 s5 s4 s6 s4 s2",
        "h3 h4 h3 h2 h2 h3 h4 h2",
        "h2 h3 h4 s2 s2 h4 h3 h1",
    ], BEARDED)
    s.draw("head", 1, "F", 0, 0, [".. h5 h6 h5 .. h5 h5 ..", ".. .. .. h4 .. .. .. .."])
    s.draw("head", 1, "T", 0, 3, ["h4 h5 .. h5 h5 .. h4 h4", ".. h5 h5 h4 h5 h5 h4 ..", "h4 .. h5 h6 h5 h5 .. h4", "h4 h5 h5 h5 h6 h5 h5 h4", ".. h5 h6 h5 .. h5 h5 .."])
    s.draw("head", 1, "F", 0, 6, ["h3 h4 .. .. .. .. h4 h2", "h2 h4 h4 h3 h3 h4 h3 h1"])
    s.draw("head", 1, "R", 5, 6, ["h3 h4 h4", ".. h3 h3"])
    s.draw("head", 1, "L", 0, 6, ["h4 h4 h3", "h3 h2 .."])
    # heavy plate: coal, edged in copper, a red core
    s.cloth("body", 0, COAL, 3.0)
    s.draw("body", 0, "F", 1, 0, ["r3 r4 r2 r2 r3 r2", "k3 r3 r4 r3 r2 k2"])
    s.cloth("body", 1, COAL, 4.0, rows=(1, 9), ends="", fall=2.0, weave=0.15)
    s.draw("body", 1, "F", 0, 0, [
        "c4 c5 .. .. .. .. c4 c3",
        "k4 k5 c5 xx xx c4 k4 k3",
        "k5 k6 k5 c5 c4 k5 k5 k3",
        "k4 k5 k4 r4 r3 k4 k5 k3",
        "k4 k5 r4 a6 a5 r3 k4 k2",
        "k3 k4 r3 a5 a4 r2 k3 k2",
        "c3 c5 c4 r3 r2 c4 c4 c2",
        "k3 k5 k4 k4 k3 k4 k4 k2",
        "k2 k3 k3 k2 k2 k3 k2 k1",
    ])
    s.draw("body", 1, "B", 0, 0, ["r4 r5 r5 r5 r5 r4 r4 r3"] + ["r4 r5 r4 r5 r5 r3 r5 r3", "r3 r5 r4 r4 r5 r3 r4 r3", "r3 r5 r3 r4 r5 r3 r4 r2", "r3 r4 r3 r4 r4 r2 r4 r2",
                                                                    "r3 r4 r3 r5 r4 r2 r4 r2", "r2 r4 r3 r4 r4 r2 r3 r2", "r3 r4 r2 r4 r3 r2 r3 r2", "r2 r4 r2 r4 r3 r2 r3 r1", "r2 r3 r2 r3 r3 r1 r3 r1",
                                                                    "r2 r3 r2 r3 r3 r1 r2 r1", "r2 r3 r2 r3 r2 r1 r2 r1"])
    s.draw("body", 1, "F", 0, 9, ["l3 l4 l4 c5 c4 l4 l4 l2", "l4 l5 l3 c3 c2 .. l5 l3", "l2 l2 .. .. .. .. l2 l1"])
    for f in "RL":
        s.draw("body", 1, f, 0, 9, ["l3 l4 l4 l3"])
    # great pauldrons; the red mantle hangs from the left shoulder
    sleeves(s, COAL, 2.9, LEATHER, 3)
    for arm in ("arm_r", "arm_l"):
        s.cloth(arm, 1, COAL, 4.2, rows=(0, 4), ends="T", fall=2.4, weave=0.15)
        s.band(arm, 1, 4, COPPER, 3.7)
        s.cloth(arm, 1, STEEL, 3.2, rows=(7, 9), ends="", fall=1.0, weave=0.15)
        s.band(arm, 1, 9, COPPER, 3.2)
    both(s, "arm_r", "arm_l", 1, "R", 0, 0, ["k5 k6 k5 k4", "c3 c5 c4 c3", "k4 k5 k5 k3", "k3 k4 k4 k2"])
    both(s, "arm_r", "arm_l", 1, "F", 0, 0, ["k4 k5 k5 k4", "c3 c5 c5 c3", "k4 k5 k4 k3", "k3 k4 k3 k2"])
    s.lid("arm_l", 1, RED, 4.2)
    for y in range(8):
        for f, tones in (("L", (4, 3, 5, 3)), ("B", (5, 3, 4, 3))):
            for x in range(4):
                s.put("arm_l", 1, f, x, y, RED, tones[x] - 0.22 * y + (0.5 if y == 0 else 0))
    s.band("arm_l", 1, 7, COPPER, 3.4, faces="LB")
    s.draw("arm_l", 1, "F", 2, 0, ["r5 r4", "c5 r4", "k4 r4", "k3 r3"])
    trousers(s, COAL, 2.8, LEATHER, 5)
    both(s, "leg_r", "leg_l", 1, "F", 0, 3, ["k3 k5 k4 k3", "k4 c5 c4 k3", "k3 k4 k4 k2", "k1 k2 k2 k1"])
    both(s, "leg_r", "leg_l", 1, "R", 0, 0, ["k3 k5 k4 k3", "k3 k4 k4 k2", "c3 c4 c4 c2"])
    for leg in ("leg_r", "leg_l"):                              # the mantle's tail
        for y in range(7):
            for x, tone in enumerate((3, 4, 2, 3) if leg == "leg_r" else (3, 2, 4, 2)):
                s.put(leg, 1, "B", x, y, RED, tone - 0.14 * y)
        s.band(leg, 1, 7, COPPER, 2.7, faces="B")
    return s


SKINS = {
    "gate_guard_1": lambda: gate_guard(0),
    "gate_guard_2": lambda: gate_guard(1),
    "gate_guard_3": lambda: gate_guard(2),
    "gate_technician": gate_technician,
    "gate_director": director_voss,
    "lab_guard_1": lambda: lab_guard(0),
    "lab_guard_2": lambda: lab_guard(1),
    "lab_guard_3": lambda: lab_guard(2),
    "lab_lieutenant": lab_lieutenant,
    "lab_head": lab_head,
}


def finished(name):
    skin = SKINS[name]()
    skin.relief()
    grid = skin.image()
    for u, v, material, level in skin.extra:
        for x in range(6):
            for y in range(2):
                grid[v + y][u + x] = material[level] + (255,)
    return grid


def png(grid):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)
    raw = b"".join(b"\0" + b"".join(bytes(p) for p in row) for row in grid)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">2I5B", 64, 64, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


# ---------------------------------------------------------------- the sheet: figures turned by a small painter
BOXES = {   # part: lowest corner x, y, z in model pixels; the wearer's right is at the viewer's left, the front is at z 0 side
    "head": (-4, 24, -4), "body": (-4, 12, -2), "arm_r": (-8, 12, -2), "arm_l": (4, 12, -2), "leg_r": (-4, 0, -2), "leg_l": (0, 0, -2),
}


def figure(draw, grid, cx, cy, scale, yaw, pitch):
    """Every pixel of the skin as a small four-cornered tile in space, painted from back to front."""
    import math
    sy, cyaw, sp, cp = math.sin(yaw), math.cos(yaw), math.sin(pitch), math.cos(pitch)

    def project(p):
        x, y, z = p[0], p[1] - 16, p[2]
        x, z = x * cyaw + z * sy, -x * sy + z * cyaw
        y, z = y * cp + z * sp, -y * sp + z * cp
        return cx + x * scale, cy - y * scale, z
    tiles = []
    for part, (u0, v0, u1, v1, w, h, d) in PARTS.items():
        bx, by, bz = BOXES[part]
        for layer in (0, 1):
            g = (0.5 if part == "head" else 0.25) if layer else 0
            u, v = (u1, v1) if layer else (u0, v0)
            kx, ky, kz = (w + 2 * g) / w, (h + 2 * g) / h, (d + 2 * g) / d

            def at(a, b, c):        # a from the wearer's right to left, b down from the top, c from the front to the back
                return bx - g + a * kx, by + h + g - b * ky, bz - g + c * kz
            faces = {
                "R": (0, d, d, h, (-1, 0, 0), 0.72, lambda i, j: at(0, j, d - i)),
                "F": (d, d, w, h, (0, 0, -1), 0.94, lambda i, j: at(i, j, 0)),
                "L": (d + w, d, d, h, (1, 0, 0), 0.72, lambda i, j: at(w, j, i)),
                "B": (2 * d + w, d, w, h, (0, 0, 1), 0.94, lambda i, j: at(w - i, j, d)),
                "T": (d, 0, w, d, (0, 1, 0), 1.0, lambda i, j: at(i, 0, d - j)),
                "D": (d + w, 0, w, d, (0, -1, 0), 0.5, lambda i, j: at(i, h, d - j)),
            }
            for du, dv, fw, fh, normal, light, spot in faces.values():
                nx, ny, nz = normal
                nz2 = -nx * sy + nz * cyaw
                facing = -ny * sp + nz2 * cp < -1e-6
                if not facing and not layer:
                    continue
                for i in range(fw):
                    for j in range(fh):
                        colour = grid[v + dv + j][u + du + i]
                        if not colour[3]:
                            continue
                        corners = [project(spot(i + a, j + b)) for a, b in ((0, 0), (1, 0), (1, 1), (0, 1))]
                        shade = light if facing else light * 0.6
                        depth = sum(c[2] for c in corners) / 4 - (0.02 if layer else 0)
                        tiles.append((depth, [(c[0], c[1]) for c in corners], tuple(int(k * shade) for k in colour[:3])))
    tiles.sort(key=lambda t: -t[0])
    for _, corners, colour in tiles:
        draw.polygon(corners, fill=colour, outline=colour)


def sheet(path, names=None, scale=9):
    from PIL import Image, ImageDraw
    names = names or list(SKINS)
    cell_w, cell_h = 21 * scale, 38 * scale
    per_row = 5 if len(names) > 3 else len(names)
    rows = (len(names) + per_row - 1) // per_row
    out = Image.new("RGB", (per_row * cell_w * 2, rows * (cell_h + 24)), (92, 98, 104))
    pen = ImageDraw.Draw(out)
    for n, name in enumerate(names):
        x, y = (n % per_row) * cell_w * 2, (n // per_row) * (cell_h + 24)
        pen.rectangle((x + 4, y + 4, x + cell_w * 2 - 4, y + cell_h + 20), fill=(112, 118, 124))
        grid = finished(name)
        figure(pen, grid, x + cell_w // 2 + 4, y + cell_h // 2 + 8, scale, 0.45, -0.22)
        figure(pen, grid, x + cell_w + cell_w // 2 - 4, y + cell_h // 2 + 8, scale, 3.14159 + 0.45, -0.22)
        pen.text((x + 12, y + cell_h + 4), name, fill=(240, 240, 240))
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    out.save(path)


def main():
    os.makedirs(OUT, exist_ok=True)
    for name in SKINS:
        data = png(finished(name))
        with open(os.path.join(OUT, name + ".png"), "wb") as file:
            file.write(data)
        print(f"{name}: {len(data)} bytes")
    if "--sheet" in sys.argv:
        rest = sys.argv[sys.argv.index("--sheet") + 1:]
        sheet(rest[0], rest[1:] or None, 9 if len(rest) < 2 else 16)


if __name__ == "__main__":
    main()
