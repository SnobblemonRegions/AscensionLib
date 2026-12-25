"""Draws the 64x64 skins the people of the expeditions and the laboratories wear.

    py -3 tools/trainer_skins.py [--sheet out.png]

They go into the mod itself (assets are read on the server, see TrainerLooks.java), not into the resource pack.
Eyes sit on row 4 of the face, columns 1-2 and 5-6, and the mouth on row 6: Cobblemon's person model puts its blinking lids and its mouth there.
"""
import sys, pathlib, zlib
import numpy as np
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parents[1] / "ascensionlib/src/main/resources/ascensionlib/trainer_skins"
# part: (u, v, width, height, depth) of the base layer, then of the layer worn over it
PARTS = {"head": ((0, 0, 8, 8, 8), (32, 0, 8, 8, 8)), "body": ((16, 16, 8, 12, 4), (16, 32, 8, 12, 4)),
         "arm_r": ((40, 16, 4, 12, 4), (40, 32, 4, 12, 4)), "arm_l": ((32, 48, 4, 12, 4), (48, 48, 4, 12, 4)),
         "leg_r": ((0, 16, 4, 12, 4), (0, 32, 4, 12, 4)), "leg_l": ((16, 48, 4, 12, 4), (0, 48, 4, 12, 4))}
SIDES = ("right", "front", "left", "back")


def rgb(c):
    return np.array([int(c[i:i + 2], 16) for i in (1, 3, 5)], float) if isinstance(c, str) else np.array(c, float)


class Skin:
    def __init__(self, name):
        self.name, self.px = name, np.zeros((64, 64, 4))
        self.rng = np.random.default_rng(zlib.crc32(name.encode()))

    def face(self, part, side, over=False):
        """The pixels of one face, as a view that can be painted (row 0 at the top)."""
        u, v, w, h, d = PARTS[part][over]
        x, y, fw, fh = {"right": (u, v + d, d, h), "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h),
                        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d)}[side]
        return self.px[y:y + fh, x:x + fw]

    def fill(self, part, color, sides=SIDES + ("top", "bottom"), rows=slice(None), cols=slice(None), over=False, noise=5):
        for side in sides:
            cells = self.face(part, side, over)[rows, cols]
            if not cells.size: continue
            shade = {"right": 0.94, "left": 0.94, "back": 0.9, "bottom": 0.72, "top": 1.06}.get(side, 1.0)
            grain = self.rng.integers(-noise, noise + 1, cells.shape[:2])[..., None] if noise else 0
            cells[..., :3] = np.clip(rgb(color) * shade + grain, 0, 255)
            cells[..., 3] = 255

    def dot(self, part, side, x, y, color, over=False):
        self.face(part, side, over)[y, x] = [*rgb(color), 255]

    def fold(self, part, side, x, y0, y1, amount, over=False):
        """A crease or a highlight: darkens (or lightens) a run of pixels already painted."""
        cells = self.face(part, side, over)[y0:y1, x]
        cells[..., :3] = np.clip(cells[..., :3] * amount, 0, 255)


def person(name, skin, hair, eyes, long_hair=False, beard=None):
    s = Skin(name)
    s.fill("head", skin, noise=3)
    dark = rgb(skin) * 0.82
    s.fill("head", hair, ("top",), noise=8)
    s.fill("head", hair, ("back",), slice(0, 8 if long_hair else 6), noise=8)
    for side in ("right", "left"):
        s.fill("head", hair, (side,), slice(0, 3), noise=8)
        s.fill("head", hair, (side,), slice(3, 7 if long_hair else 5), slice(0, 4) if side == "right" else slice(4, 8), noise=8)
    s.fill("head", hair, ("front",), slice(0, 2), noise=8)
    for x in (0, 7): s.dot("head", "front", x, 2, rgb(hair) * 0.9)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 3, rgb(hair) * 0.45 + rgb(skin) * 0.5)     # brows, soft enough not to run into dark eyes
    for x, c in ((1, "#f4f4f0"), (2, eyes), (5, eyes), (6, "#f4f4f0")): s.dot("head", "front", x, 4, c)
    for x in (3, 4): s.dot("head", "front", x, 5, dark)
    for x in (3, 4): s.dot("head", "front", x, 6, rgb(skin) * (0.62, 0.5, 0.5))
    if beard:
        s.fill("head", beard, ("front",), slice(7, 8), slice(1, 7))
        for x in (1, 6): s.dot("head", "front", x, 6, beard)
        for x in (2, 3, 4, 5): s.dot("head", "front", x, 5, rgb(beard) * 1.1) if x in (2, 5) else None
    # the lids and the mouth of the model take their colour from this corner
    s.px[0:4, 0:6] = [*(rgb(skin) * 0.9), 255]
    s.px[4:6, 0:6] = [*(rgb(skin) * (0.6, 0.45, 0.45)), 255]
    return s


def clothes(s, top, legs, boots, gloves=None, sleeves=None, skin=None):
    s.fill("body", top)
    for x, side in ((1, "front"), (6, "front"), (2, "back"), (5, "back")): s.fold("body", side, x, 6, 11, 0.88)
    s.fold("body", "front", 3, 1, 5, 1.08)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, sleeves or top)
        for side in SIDES:
            s.fold(arm, side, 1, 3, 6, 0.88)
            s.fold(arm, side, 2, 5, 7, 1.08)
        s.fill(arm, gloves or skin, rows=slice(9, 12), sides=SIDES)
        s.fill(arm, gloves or skin, ("bottom",))
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, legs)
        for side in SIDES: s.fold(leg, side, 1, 3, 7, 0.86)
        s.fill(leg, boots, SIDES, slice(8, 12))
        s.fill(leg, rgb(boots) * 1.25, SIDES, slice(8, 9), noise=2)
        s.fill(leg, rgb(boots) * 0.6, SIDES + ("bottom",), slice(11, 12), noise=2)
    for side in SIDES: s.fill("body", "#23201f", (side,), slice(10, 11), noise=2)               # belt
    for x in (3, 4): s.dot("body", "front", x, 10, "#c9a24a")


def ball_badge(s, x, y, over=False, side="front", part="body"):
    for dx, dy, c in ((0, 0, "#d8332c"), (1, 0, "#b42822"), (0, 1, "#f2f2ee"), (1, 1, "#cfcfca")): s.dot(part, side, x + dx, y + dy, c, over)


def cap(s, color, badge=True, peak=None):
    s.fill("head", color, ("top",), over=True)
    s.fill("head", color, SIDES, slice(0, 3), over=True)
    s.fill("head", peak or rgb(color) * 0.6, SIDES, slice(2, 3), over=True, noise=2)
    if badge: ball_badge(s, 3, 0, True, part="head")


def gate_guard(n, skin, hair, eyes, **kw):
    """The Gate's own people: soot-black gear with the ring's verdigris on it and rift-violet goggles."""
    s = person(f"gate_guard_{n}", skin, hair, eyes, **kw)
    clothes(s, "#34323d", "#2a2933", "#1b1a20", gloves="#4b463f")
    s.fill("body", "#4a5b57", ("front", "back"), slice(1, 8), slice(1, 7), True)                  # plate
    s.fill("body", "#5fa58c", ("front", "back"), slice(1, 2), slice(1, 7), True, 3)
    s.fill("body", "#3a4744", ("front", "back"), slice(7, 8), slice(1, 7), True, 3)
    for y in range(3, 6): s.dot("body", "front", 5, y, "#b06cf0", True)
    s.dot("body", "front", 5, 4, "#e3c4ff", True)
    ball_badge(s, 2, 3, True)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#4a5b57", SIDES + ("top",), slice(0, 3), over=True)
        s.fill(arm, "#5fa58c", SIDES, slice(2, 3), over=True, noise=3)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#4a5b57", ("front",), slice(4, 7), slice(0, 4), True)
    s.fill("head", "#3b4a47", ("top",), over=True)                                                # helmet
    s.fill("head", "#4a5b57", SIDES, slice(0, 2), over=True)
    s.fill("head", "#5fa58c", SIDES, slice(2, 3), over=True, noise=3)
    s.fill("head", "#4a5b57", ("right", "left", "back"), slice(3, 6), over=True)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 1, "#8f4fd6", True)                          # goggles pushed up
    for x in (2, 6): s.dot("head", "front", x, 1, "#dcb8ff", True)
    return s


def gate_technician(n, skin, hair, eyes, **kw):
    """Whoever keeps the generators running: copper-orange overalls, a tool belt, sleeves rolled up."""
    s = person(f"gate_technician_{n}", skin, hair, eyes, **kw)
    clothes(s, "#3f4654", "#b5652f", "#2c2420", gloves="#5a4632")
    for side in ("front", "back"):
        s.fill("body", "#b5652f", (side,), slice(4, 12), slice(1, 7))                             # bib
        for x in (1, 6): s.fill("body", "#9a5225", (side,), slice(0, 4), slice(x, x + 1), noise=3)
        s.fill("body", "#e7c65a", (side,), slice(8, 9), noise=3)                                   # reflective band
    for side in ("right", "left"): s.fill("body", "#b5652f", (side,), slice(6, 12))
    for x in (2, 3, 4, 5): s.dot("body", "front", x, 6, "#8d4a20")
    ball_badge(s, 2, 4)
    s.fill("body", "#4d3522", SIDES, slice(10, 12), over=True, noise=4)                            # tool belt
    for x, c in ((1, "#9aa3a8"), (5, "#5fa58c"), (6, "#c94b3a")): s.dot("body", "front", x, 11, c, True)
    for x in (3, 4): s.dot("body", "front", x, 10, "#d4a94e", True)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#e7c65a", SIDES, slice(5, 6), noise=3)
        s.fill(leg, "#8d4a20", ("front",), slice(2, 5), slice(1, 3), noise=3)
    for arm in ("arm_r", "arm_l"): s.fill(arm, skin, SIDES, slice(6, 9), noise=3)
    s.fill("head", "#6b4a2b", SIDES, slice(1, 2), over=True, noise=3)                              # goggles on the forehead
    for x, c in ((1, "#7fe0d0"), (2, "#c9fff4"), (5, "#7fe0d0"), (6, "#c9fff4")): s.dot("head", "front", x, 1, c, True)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 2, "#b87333", True)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 0, "#b87333", True)
    return s


def gate_director():
    """Director Voss: a long black coat lined with the rift's violet, silver hair, and one eye that has looked into it."""
    skin = "#c99b7d"
    s = person("gate_director", skin, "#c9ccd6", "#4b3a6e", long_hair=True, beard="#a9adb9")
    clothes(s, "#e6e2da", "#23222b", "#121116", gloves="#17161c", sleeves="#1c1b24")
    s.fill("body", "#6b2fa8", ("front",), slice(0, 6), slice(3, 5), noise=4)                       # tie
    s.fill("body", "#1c1b24", ("right", "left", "back", "bottom", "top"), over=True)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#1c1b24", ("front",), cols=cols, over=True)
    for x in (2, 5):
        s.fill("body", "#7a3cc0", ("front",), slice(1, 12), slice(x, x + 1), True, 5)              # lining turned out
    for y in (3, 6, 9): s.dot("body", "front", 1, y, "#c9a24a", True); s.dot("body", "front", 6, y, "#c9a24a", True)
    s.fill("body", "#2b2938", ("back",), slice(0, 1), over=True)
    for y in range(2, 10): s.dot("body", "back", 3 + (y % 2), y, "#7a3cc0", True)                  # a tear, in thread
    for leg in ("leg_r", "leg_l"):                                                                 # the coat's skirts
        s.fill(leg, "#1c1b24", ("right", "left", "back"), slice(0, 9), over=True)
        s.fill(leg, "#7a3cc0", ("right", "left", "back"), slice(8, 9), over=True, noise=4)
    s.fill("leg_r", "#1c1b24", ("front",), slice(0, 9), slice(0, 2), True)
    s.fill("leg_l", "#1c1b24", ("front",), slice(0, 9), slice(2, 4), True)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#c9a24a", SIDES + ("top",), slice(0, 1), over=True, noise=5)
        s.fill(arm, "#7a3cc0", SIDES, slice(8, 9), over=True, noise=4)
    s.fill("head", "#1c1b24", ("right", "left", "back"), slice(6, 8), over=True)                   # high collar
    for x in (0, 7): s.fill("head", "#1c1b24", ("front",), slice(7, 8), slice(x, x + 1), True)
    s.dot("head", "front", 5, 4, "#d48bff"); s.dot("head", "front", 6, 4, "#f3dcff")               # the violet eye, and the scar through it
    for y in (2, 3, 5): s.dot("head", "front", 6, y, "#8a5a4a")
    return s


def lab_guard(n, skin, hair, eyes, **kw):
    """The Institute's security: navy uniform, cap with the ball on it, white belts."""
    s = person(f"lab_guard_{n}", skin, hair, eyes, **kw)
    clothes(s, "#2f4468", "#26324a", "#1a1b20", skin=skin)
    for y in range(0, 10):
        for side in ("front", "back"): s.dot("body", side, min(7, y * 8 // 10), y, "#d9d9d2")       # shoulder belt
    s.fill("body", "#d9d9d2", SIDES, slice(10, 11), noise=3)
    ball_badge(s, 5, 2)
    for x in (3, 4): s.dot("body", "front", x, 0, "#d9d9d2")
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#c23a32", SIDES, slice(2, 3), noise=3)
        s.fill(arm, "#223352", SIDES, slice(8, 9), noise=3)
    cap(s, "#2f4468", peak="#14161c")
    return s


def lab_lieutenant(n, skin, hair, eyes, **kw):
    """One step up: grey combat vest over navy, a red beret."""
    s = person(f"lab_lieutenant_{n}", skin, hair, eyes, **kw)
    clothes(s, "#2f4468", "#3a3d45", "#1a1b20", gloves="#22242a")
    s.fill("body", "#565b66", ("front", "back", "right", "left"), slice(1, 9), over=True)
    for x in (1, 3, 5): s.fill("body", "#454953", ("front",), slice(5, 8), slice(x, x + 2 if x == 5 else x + 1), True, 3)
    ball_badge(s, 5, 2, True)
    for y in (2, 3): s.dot("body", "front", 1, y, "#d8b04c", True); s.dot("body", "front", 2, y, "#d8b04c", True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#c23a32", SIDES, slice(2, 4), noise=3)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#565b66", ("front",), slice(4, 7), over=True)
    s.fill("head", "#a92e29", ("top",), over=True)
    s.fill("head", "#a92e29", SIDES, slice(0, 2), over=True)
    s.fill("head", "#7d211d", ("left",), slice(2, 3), over=True)
    ball_badge(s, 5, 0, True, part="head")
    return s


def lab_head():
    """Head of Security Hale: the Institute's white coat over armour, a grey crop and glasses."""
    s = person("lab_head", "#8a5a3e", "#4a4a50", "#2c2018", beard="#55555c")
    clothes(s, "#2b3a59", "#2a2c33", "#15161a", gloves="#22242a", sleeves="#e4e6e6")
    s.fill("body", "#c23a32", ("front",), slice(0, 6), slice(3, 5), noise=4)
    s.fill("body", "#e4e6e6", ("right", "left", "back"), over=True)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#e4e6e6", ("front",), cols=cols, over=True)
    for x in (2, 5): s.fill("body", "#c3c8ca", ("front",), slice(0, 7), slice(x, x + 1), True, 3)
    ball_badge(s, 6, 2, True)
    s.fold("body", "back", 3, 4, 12, 0.86, True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#d9dcdc", ("right", "left", "back"), slice(0, 6), over=True)
    s.fill("leg_r", "#d9dcdc", ("front",), slice(0, 6), slice(0, 2), True)
    s.fill("leg_l", "#d9dcdc", ("front",), slice(0, 6), slice(2, 4), True)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#d8b04c", SIDES + ("top",), slice(0, 1), over=True)
        s.fill(arm, "#c23a32", SIDES, slice(3, 4), over=True, noise=3)
    for x in (0, 3, 4, 7): s.dot("head", "front", x, 4, "#20242c", True)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 3, "#20242c", True)
    return s


def moon_raider(n, skin, hair, eyes, **kw):
    """Whoever came through the crack for the moonstones: dusty plum work clothes, a scarf over the mouth, a miner's lamp."""
    s = person(f"moon_raider_{n}", skin, hair, eyes, **kw)
    clothes(s, "#5a4a63", "#3d3a45", "#2a2220", gloves="#6b5236")
    s.fill("body", "#6b5236", ("front", "back"), slice(1, 9), slice(1, 7), True)                   # leather jerkin
    for x in (3, 4): s.fill("body", "#5a4a63", ("front",), slice(1, 9), slice(x, x + 1), True, 3)
    for y in (3, 5, 7): s.dot("body", "front", 2, y, "#c9a24a", True); s.dot("body", "front", 5, y, "#c9a24a", True)
    s.fill("body", "#b8405e", SIDES, slice(0, 1), over=True)                                       # scarf
    s.fill("head", "#b8405e", ("front",), slice(6, 8), over=True, noise=6)
    s.fill("head", "#9c3450", ("right", "left", "back"), slice(6, 8), over=True, noise=6)
    s.fill("head", "#4a4038", ("top",), over=True)                                                 # cap with a lamp
    s.fill("head", "#4a4038", SIDES, slice(0, 2), over=True)
    for x in (3, 4): s.dot("head", "front", x, 0, "#ffe9a0", True); s.dot("head", "front", x, 1, "#e2b84e", True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#c9a8e8", SIDES, slice(2, 3), noise=8)             # stone dust
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#6b5236", ("front",), slice(4, 7), over=True)
    return s


def moon_captain(n, skin, hair, eyes, **kw):
    """A raider captain: a long plum coat with a crimson lining, and amethyst on the shoulders."""
    s = person(f"moon_captain_{n}", skin, hair, eyes, **kw)
    clothes(s, "#d9cfc0", "#2f2a38", "#1d181c", gloves="#2a2220", sleeves="#4b2f5e")
    s.fill("body", "#4b2f5e", ("right", "left", "back"), over=True)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#4b2f5e", ("front",), cols=cols, over=True)
    for x in (2, 5): s.fill("body", "#b8405e", ("front",), slice(0, 12), slice(x, x + 1), True, 4)
    for y in range(1, 9): s.dot("body", "front", min(7, y), y, "#6b5236")                          # strap across the shirt
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#4b2f5e", ("right", "left", "back"), slice(0, 7), over=True)
        s.fill(leg, "#b8405e", ("right", "left", "back"), slice(6, 7), over=True, noise=4)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#b58be0", SIDES + ("top",), slice(0, 2), over=True, noise=14)
        s.fill(arm, "#b8405e", SIDES, slice(8, 9), over=True, noise=4)
    s.fill("head", "#2f2136", ("top",), over=True)                                                 # a wide hat, turned up
    s.fill("head", "#2f2136", SIDES, slice(0, 3), over=True)
    s.fill("head", "#b8405e", SIDES, slice(2, 3), over=True, noise=4)
    for x in (5, 6): s.dot("head", "left", x, 1, "#e8d9ff", True)
    return s


def moon_guardian():
    """Guardian Selene: midnight robes with silver moons on them, white hair, a crescent on the brow."""
    s = person("moon_guardian", "#d9b79a", "#e8ecf5", "#5b7bd0", long_hair=True)
    clothes(s, "#27356b", "#27356b", "#c9cede", gloves="#c9cede")
    s.fill("body", "#1f2a57", SIDES, slice(6, 12), noise=4)
    s.fill("body", "#c9cede", SIDES, slice(10, 11), noise=3)
    s.fill("body", "#33468a", ("front",), slice(0, 10), slice(3, 5), noise=4)
    for x, y in ((3, 2), (2, 3), (2, 4), (3, 5)): s.dot("body", "front", x, y, "#f3e7a8")           # a crescent on the chest
    for x, y in ((2, 3), (3, 2), (2, 5), (3, 6), (1, 4), (5, 3), (6, 7), (5, 8)): s.dot("body", "back", x, y, "#f3e7a8" if x < 4 and y < 7 else "#dfe6ff")
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#27356b", SIDES, slice(0, 11), over=True, noise=4)                           # the robe falls to the ankles
        s.fill(leg, "#c9cede", SIDES, slice(10, 11), over=True, noise=3)
        for x, y in ((1, 3), (2, 7)): s.dot(leg, "front", x, y, "#dfe6ff", True)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#33468a", SIDES + ("top",), slice(0, 2), over=True, noise=4)
        s.fill(arm, "#c9cede", SIDES, slice(7, 8), over=True, noise=3)
    s.fill("head", "#f3e7a8", SIDES, slice(2, 3), over=True, noise=5)                              # circlet
    for x in (3, 4): s.dot("head", "front", x, 1, "#fff8d0", True)
    s.dot("head", "front", 2, 2, "#fff8d0", True); s.dot("head", "front", 5, 2, "#fff8d0", True)
    s.fill("body", "#e8ecf5", ("back",), slice(0, 4), slice(1, 7), True, 8)                        # hair down the back
    return s


def moon_baker():
    """Odile: flour on everything, a cream apron over a rose dress, a kerchief."""
    s = person("moon_baker", "#c68e63", "#6b3a22", "#4a3220", long_hair=True)
    clothes(s, "#c4697c", "#a85468", "#5a3a2a", skin="#c68e63")
    s.fill("body", "#f2ead8", ("front",), slice(2, 12), slice(1, 7), True, 6)
    for x in (1, 6): s.fill("body", "#f2ead8", ("front", "back"), slice(0, 2), slice(x, x + 1), True, 4)
    s.fill("body", "#e0d4bc", ("front",), slice(7, 9), slice(2, 6), True, 4)
    s.fill("body", "#f2ead8", ("back", "right", "left"), slice(8, 9), over=True, noise=4)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#a85468", SIDES, slice(0, 8), over=True)
        s.fill(leg, "#f2ead8", ("front",), slice(0, 6), over=True, noise=6)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#c68e63", SIDES, slice(5, 9), noise=3)
        s.fill(arm, "#f2ead8", SIDES, slice(4, 5), noise=5)
    s.fill("head", "#f2ead8", ("top",), over=True)
    s.fill("head", "#f2ead8", SIDES, slice(0, 2), over=True, noise=6)
    s.dot("head", "front", 6, 5, "#fbf6ea")
    return s


def moon_lamplighter():
    """Tobin: an old hand in a teal coat, a flat cap, soot on the gloves and a lit lamp on the belt."""
    s = person("moon_lamplighter", "#8d5a3b", "#8f8a86", "#2e2018", beard="#a09a94")
    clothes(s, "#2f6b6a", "#4a4038", "#2a2220", gloves="#3a3432")
    s.fill("body", "#3b7f7c", ("front", "back", "right", "left"), slice(0, 9), over=True)
    for x in (3, 4): s.fill("body", "#e6d9b8", ("front",), slice(0, 4), slice(x, x + 1), True, 3)
    for y in (5, 7): s.dot("body", "front", 4, y, "#d4a94e", True)
    for x, y, c in ((6, 9, "#5a4632"), (6, 10, "#ffd76a"), (7, 10, "#ffb84a"), (6, 11, "#5a4632")): s.dot("body", "front", x, y, c, True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#3b7f7c", ("right", "left", "back"), slice(0, 4), over=True)
    s.fill("head", "#4a4038", ("top",), over=True)
    s.fill("head", "#4a4038", SIDES, slice(0, 2), over=True)
    s.fill("head", "#38302a", ("front",), slice(2, 3), over=True, noise=2)
    return s


def moon_child():
    """Wren: a Clefairy-pink hood with little ears, and mittens."""
    s = person("moon_child", "#f0c8a8", "#b0562c", "#3f6f5a")
    clothes(s, "#f0a8bf", "#7a86b8", "#f2ead8", gloves="#f2ead8")
    s.fill("body", "#f7c9d6", ("front",), slice(5, 9), slice(2, 6), noise=4)
    for y in (1, 3): s.dot("body", "front", 4, y, "#8a4a5c")
    s.fill("head", "#f0a8bf", ("top",), over=True)
    s.fill("head", "#f0a8bf", ("right", "left", "back"), over=True)
    s.fill("head", "#f0a8bf", ("front",), slice(0, 1), over=True)
    for x in (0, 7):
        s.fill("head", "#f0a8bf", ("front",), slice(0, 8), slice(x, x + 1), True)
        s.dot("head", "front", x, 0, "#6b3d3a", True)
        s.dot("head", "top", x, 6, "#6b3d3a", True); s.dot("head", "top", x, 7, "#6b3d3a", True)
    for x in (1, 6): s.dot("head", "front", x, 5, "#f09a92")
    return s


def cup_fighter(n, skin, hair, eyes, **kw):
    """Whoever still trains at the old arena: a sleeveless charcoal gi with an ember belt, wrapped hands and shins, a headband."""
    s = person(f"cup_fighter_{n}", skin, hair, eyes, **kw)
    clothes(s, "#3b3536", "#3b3536", "#e6dcc8", gloves="#e6dcc8", sleeves=skin, skin=skin)
    for y in range(0, 5): s.fill("body", skin, ("front",), slice(y, y + 1), slice(3 if y > 2 else 2, 5 if y > 2 else 6), noise=4)      # open collar
    s.fill("body", "#e0662a", SIDES, slice(8, 10), over=True, noise=6)                                # belt
    for y in (10, 11): s.dot("body", "front", 5, y, "#e0662a", True)
    s.fill("head", "#c93a2c", SIDES, slice(2, 3), over=True, noise=5)
    for y in (3, 4): s.dot("head", "back", 3, y, "#c93a2c", True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#e6dcc8", SIDES, slice(7, 12), over=True, noise=7)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#e6dcc8", SIDES, slice(7, 11), over=True, noise=7)
    ball_badge(s, 1, 4)
    return s


def cup_duelist(name, skin, hair, eyes, main, trim, dark, **kw):
    """The cup's three duelists: a League jacket in their own colours, with the round's stripes on the arm."""
    s = person(name, skin, hair, eyes, **kw)
    clothes(s, dark, dark, trim, gloves=trim, sleeves=main)
    s.fill("body", main, ("right", "left", "back"), slice(0, 10), over=True)
    for cols in (slice(0, 3), slice(5, 8)): s.fill("body", main, ("front",), slice(0, 10), cols, True)
    for x in (2, 5): s.fill("body", trim, ("front",), slice(0, 10), slice(x, x + 1), True, 4)
    s.fill("body", trim, SIDES, slice(9, 10), over=True, noise=4)
    s.fill("body", trim, ("back",), slice(2, 7), slice(2, 6), True, 4)                               # a big ball on the back
    s.fill("body", "#c93a2c", ("back",), slice(2, 4), slice(2, 6), True, 4)
    s.fill("body", "#231f20", ("back",), slice(4, 5), slice(2, 6), True, 3)
    for leg in ("leg_r", "leg_l"): s.fill(leg, main, ("right", "left"), slice(0, 8), slice(1, 3), True, 4)
    stripes = {"cup_kell": 1, "cup_amara": 2, "cup_rusk": 3}[name]
    for arm in ("arm_r", "arm_l"):
        for k in range(stripes): s.fill(arm, trim, SIDES, slice(2 + 2 * k, 3 + 2 * k), over=True, noise=3)
    return s


def cup_champion():
    """Champion Vesna: a white coat scorched to orange at the hem, gold on the shoulders, flame-red hair and a champion's belt."""
    s = person("cup_champion", "#b9825c", "#d2452a", "#e8a33a", long_hair=True)
    clothes(s, "#2b2426", "#2b2426", "#d9a93f", gloves="#2b2426", sleeves="#f1ebe0")
    s.fill("body", "#f1ebe0", ("right", "left", "back"), over=True)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#f1ebe0", ("front",), cols=cols, over=True)
    for x in (2, 5): s.fill("body", "#d9a93f", ("front",), slice(0, 12), slice(x, x + 1), True, 5)
    s.fill("body", "#d9a93f", SIDES, slice(8, 10), over=True, noise=9)                                # the belt, a ball on its plate
    s.fill("body", "#c93a2c", ("front",), slice(8, 9), slice(3, 5), True, 3); s.fill("body", "#f4f0e8", ("front",), slice(9, 10), slice(3, 5), True, 3)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#f1ebe0", ("right", "left", "back"), slice(0, 6), over=True)
        for y, c in ((6, "#f0b45a"), (7, "#e0662a"), (8, "#a83a1e")): s.fill(leg, c, ("right", "left", "back"), slice(y, y + 1), over=True, noise=12)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#d9a93f", SIDES + ("top",), slice(0, 2), over=True, noise=9)
        s.fill(arm, "#e0662a", SIDES, slice(7, 8), over=True, noise=10)
    s.fill("body", "#d2452a", ("back",), slice(0, 5), slice(1, 7), True, 14)                           # hair down the back
    s.fill("body", "#f0803a", ("back",), slice(5, 6), slice(2, 6), True, 14)
    s.dot("head", "front", 3, 1, "#f0b45a", True); s.dot("head", "front", 4, 1, "#f0b45a", True)
    return s


def cup_herald():
    """Pip, who announces the rounds: a red and white striped waistcoat, a straw boater and a bow tie."""
    s = person("cup_herald", "#e8b48c", "#8a5a30", "#3f6b3a")
    clothes(s, "#f4f0e8", "#33405e", "#5a3a2a", skin="#e8b48c")
    for x in range(8): s.fill("body", "#c93a2c" if x % 2 else "#f4f0e8", ("front", "back"), slice(1, 10), slice(x, x + 1), True, 4)
    s.fill("body", "#c93a2c", ("right", "left"), slice(1, 10), over=True)
    for x in (3, 4): s.dot("body", "front", x, 0, "#d9a93f", True)
    s.fill("head", "#e3c878", ("top",), over=True, noise=9)
    s.fill("head", "#e3c878", SIDES, slice(0, 2), over=True, noise=9)
    s.fill("head", "#c93a2c", SIDES, slice(1, 2), over=True, noise=3)
    return s


def rest_poacher(n, skin, hair, eyes, main, **kw):
    """The poachers of the Dragon's Rest: a dusty shirt, a bone-buttoned vest, a neckerchief over the chin and a wide hat."""
    s = person(f"rest_poacher_{n}", skin, hair, eyes, **kw)
    clothes(s, "#b7a27c", "#4f4234", "#2f2620", gloves="#6a4a30")
    s.fill("body", main, ("right", "left", "back"), slice(0, 10), over=True)
    for cols in (slice(0, 3), slice(5, 8)): s.fill("body", main, ("front",), slice(0, 10), cols, True)
    for y in (2, 5, 8): s.dot("body", "front", 2, y, "#efe6cf", True)
    for i in range(9): s.dot("body", "front", 7 - min(i, 7), i, "#3a2c20", True)                      # the strap of a net
    s.fill("body", "#a8322c", SIDES, slice(0, 1), over=True, noise=4)
    for x in (3, 4): s.dot("body", "front", x, 1, "#a8322c", True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#6a5238", ("front",), slice(5, 7), over=True, noise=4)
    s.fill("head", "#5a4430", ("top",), over=True, noise=6)
    s.fill("head", "#5a4430", SIDES, slice(0, 2), over=True, noise=6)
    s.fill("head", "#2f2218", SIDES, slice(2, 3), over=True, noise=3)
    s.dot("head", "front", 6, 1, "#efe6cf", True); s.dot("head", "front", 6, 0, "#efe6cf", True)      # a fang in the hatband
    return s


def rest_thorne():
    """Trapper Thorne: a fur collar, green hunting leathers, coils of rope and trophies on the belt."""
    s = person("rest_thorne", "#e0ac86", "#6b2f1c", "#3f6f3a", beard="#7a3820")
    clothes(s, "#4f5f38", "#3d3328", "#241c16", gloves="#4a3424")
    s.fill("body", "#5f7044", SIDES, slice(2, 9), over=True, noise=6)
    s.fill("body", "#c9b48c", SIDES + ("top",), slice(0, 2), over=True, noise=16)                    # fur
    for i in range(9): s.dot("body", "front", i if i < 8 else 7, i, "#cdb27a", True); s.dot("body", "back", 7 - min(i, 7), i, "#cdb27a", True)
    for x in (1, 3, 6): s.dot("body", "front", x, 11, "#efe6cf", True)
    s.fill("body", "#2a2018", SIDES, slice(9, 11), over=True, noise=3)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#c9b48c", SIDES + ("top",), slice(0, 2), over=True, noise=16)
        s.fill(arm, "#2a2018", SIDES, slice(8, 9), over=True, noise=3)
    s.fill("head", "#6a4a2c", ("top",), over=True, noise=14)                                          # a fur cap
    s.fill("head", "#6a4a2c", SIDES, slice(0, 3), over=True, noise=14)
    s.fill("head", "#6a4a2c", ("right", "left"), slice(3, 6), slice(3, 5), True, 14)
    return s


def rest_gall():
    """Digger Gall: a yellow helmet with a lamp, a dust mask round the neck, mud to the knees."""
    s = person("rest_gall", "#8d5a3b", "#1f1814", "#2e2018", long_hair=True)
    clothes(s, "#d8c7a0", "#4a5a74", "#5a4632", gloves="#c98a3a")
    for side in ("front", "back"):
        s.fill("body", "#4a5a74", (side,), slice(4, 12), slice(1, 7))
        for x in (1, 6): s.fill("body", "#3a4760", (side,), slice(0, 4), slice(x, x + 1), noise=3)
    for x, y in ((2, 6), (5, 8), (3, 9), (6, 5)): s.dot("body", "front", x, y, "#7a5a3a")
    s.fill("body", "#efe6cf", ("front",), slice(0, 2), slice(2, 6), True, 4)
    s.fill("body", "#6a4a30", SIDES, slice(10, 11), over=True, noise=4)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#7a5a3a", SIDES, slice(5, 9), over=True, noise=14)
    s.fill("head", "#e0b02c", ("top",), over=True)
    s.fill("head", "#e0b02c", SIDES, slice(0, 2), over=True)
    s.fill("head", "#a87c18", SIDES, slice(2, 3), over=True, noise=3)
    for x in (3, 4): s.dot("head", "front", x, 0, "#fff6c8", True); s.dot("head", "front", x, 1, "#8b8f98", True)
    return s


def rest_varga():
    """Boss Varga: a long coat of dark scales with a crimson lining, a collar of teeth, and white hair swept back."""
    s = person("rest_varga", "#c99570", "#d9d4ca", "#b8322c", long_hair=True)
    clothes(s, "#2a2024", "#2b2528", "#151113", gloves="#151113", sleeves="#3a4038")
    s.fill("body", "#3a4038", ("right", "left", "back"), over=True, noise=9)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#3a4038", ("front",), cols=cols, over=True, noise=9)
    for side in SIDES:                                                                                # scales
        for y in range(2, 12, 3):
            for x in range((y // 3) % 2, s.face("body", side, True).shape[1], 2):
                if side != "front" or x < 2 or x > 5: s.dot("body", side, x, y, "#566052", True)
    for x in (2, 5): s.fill("body", "#9c2438", ("front",), slice(0, 12), slice(x, x + 1), True, 5)
    s.fill("body", "#2a2024", SIDES, slice(0, 1), over=True, noise=2)
    for side in SIDES:
        for x in range(0, s.face("body", side, True).shape[1], 2): s.dot("body", side, x, 1, "#efe6cf", True)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#3a4038", ("right", "left", "back"), slice(0, 8), over=True, noise=9)
        s.fill(leg, "#9c2438", ("right", "left", "back"), slice(7, 8), over=True, noise=5)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#566052", SIDES + ("top",), slice(0, 2), over=True, noise=9)
        for x in (0, 2): s.dot(arm, "front", x, 2, "#efe6cf", True)
        s.fill(arm, "#9c2438", SIDES, slice(8, 9), over=True, noise=5)
    s.dot("head", "front", 5, 3, "#8a4a40"); s.dot("head", "front", 5, 5, "#8a4a40")                  # a scar through one brow
    s.fill("body", "#c9a24a", ("front",), slice(9, 11), slice(3, 5), True, 5)
    return s


def rest_professor():
    """Professor Odell: a white lab coat gone sandy at the hem, a teal shirt, glasses, and a sun hat with the ball on it."""
    s = person("rest_professor", "#f0c8a8", "#8b8f98", "#3f6f8a", beard="#9aa0a8")
    clothes(s, "#2f8f8a", "#7a6a4c", "#4a3424", skin="#f0c8a8", sleeves="#eeeae0")
    s.fill("body", "#eeeae0", ("right", "left", "back"), over=True, noise=4)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#eeeae0", ("front",), cols=cols, over=True, noise=4)
    s.dot("body", "front", 1, 3, "#3f6fb0", True); s.dot("body", "front", 1, 4, "#c9c4b8", True)      # a pen
    ball_badge(s, 6, 3, True)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#eeeae0", ("right", "left", "back"), slice(0, 6), over=True, noise=4)
        s.fill(leg, "#c9ac7c", ("right", "left", "back"), slice(5, 6), over=True, noise=10)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 5, "#d9d4ca", True)
    for x in (0, 3, 4, 7): s.dot("head", "front", x, 4, "#4a4152", True)
    s.fill("head", "#d9c08a", ("top",), over=True, noise=8)
    s.fill("head", "#d9c08a", SIDES, slice(0, 2), over=True, noise=8)
    s.fill("head", "#2f8f8a", SIDES, slice(2, 3), over=True, noise=4)
    ball_badge(s, 3, 0, True, part="head")
    return s


def feathers(s, part, colours, first=0, last=12, sides=SIDES):
    """Rows of overlapping feathers, the colours from the top down."""
    for y in range(first, last):
        colour = colours[(y - first) * len(colours) // (last - first)]
        shade = "#" + "".join(f"{int(int(colour[i:i + 2], 16) * 0.74):02x}" for i in (1, 3, 5))
        s.fill(part, colour, sides, slice(y, y + 1), over=True, noise=7)
        if (y - first) % 2:
            for side in sides:
                for x in range(y // 2 % 2, 8 if part == "body" and side in ("front", "back") else 4, 2): s.dot(part, side, x, y, shade, True)


def roost_guard(n, skin, hair, eyes, **kw):
    """The Emberwing Roost's wingguards: dark leather under a short cape of red feathers, and a beaked hood pushed back."""
    s = person(f"roost_guard_{n}", skin, hair, eyes, **kw)
    clothes(s, "#4a2f28", "#33262a", "#1e1816", gloves="#5a3a24")
    s.fill("body", "#2a1a16", SIDES, slice(9, 11), over=True, noise=3)
    ball_badge(s, 3, 9, True)
    for part in ("body", "arm_r", "arm_l"): feathers(s, part, ["#a92e29", "#c8501f", "#e08a2a"], 0, 5)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#e08a2a", SIDES, slice(6, 7), over=True, noise=5)
    s.fill("head", "#a92e29", ("top",), over=True, noise=7)
    s.fill("head", "#a92e29", SIDES, slice(0, 2), over=True, noise=7)
    for x in (3, 4): s.dot("head", "front", x, 1, "#e0a92c", True); s.dot("head", "front", x, 2, "#e0a92c", True)
    return s


def roost_petra():
    """Warden Petra: slate-blue and white feathers, a short dark crop, an orange headband and a falconer's glove."""
    s = person("roost_petra", "#8d5a3b", "#241a16", "#c47a1f")
    clothes(s, "#3f5a78", "#2f3a4a", "#1f1c1a", gloves="#c5ccd0", sleeves="#3f5a78")
    feathers(s, "body", ["#dfe5e8", "#8fa6b8", "#4f6f90"], 0, 7)
    s.fill("body", "#6a3f22", SIDES, slice(9, 11), over=True, noise=4)
    s.dot("body", "front", 3, 9, "#e0a92c", True); s.dot("body", "front", 4, 9, "#e0a92c", True)
    for arm in ("arm_r", "arm_l"): feathers(s, arm, ["#dfe5e8", "#8fa6b8", "#4f6f90"], 0, 5)
    s.fill("arm_r", "#6a3f22", SIDES, slice(6, 11), over=True, noise=7)
    s.fill("head", "#c8501f", SIDES, slice(1, 2), over=True, noise=5)
    return s


def roost_corin():
    """Warden Corin: gold and orange like a mane, a full copper beard, bare forearms and bracers."""
    s = person("roost_corin", "#e0ac86", "#c8702a", "#5a4632", long_hair=True, beard="#d9812f")
    clothes(s, "#d9641f", "#5a2a1e", "#241814", gloves="#e0a92c", sleeves="#e0ac86")
    feathers(s, "body", ["#f0c040", "#e08a2a", "#c8401f"], 0, 6)
    s.fill("body", "#5a2a1e", SIDES, slice(9, 11), over=True, noise=4)
    ball_badge(s, 3, 9, True)
    for arm in ("arm_r", "arm_l"):
        feathers(s, arm, ["#f0c040", "#e08a2a"], 0, 3)
        s.fill(arm, "#e0a92c", SIDES, slice(7, 9), over=True, noise=5)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#c8401f", SIDES, slice(0, 3), over=True, noise=6)
    return s


def roost_isolde():
    """Warden Isolde: near-black feathers with ember tips, a pale face and long black hair."""
    s = person("roost_isolde", "#f0d5c0", "#1c1820", "#b8401f", long_hair=True)
    clothes(s, "#2a2430", "#221d28", "#141216", gloves="#141216", sleeves="#2a2430")
    feathers(s, "body", ["#3a3240", "#2a2430", "#2a2430", "#c8401f"], 0, 9)
    for leg in ("leg_r", "leg_l"): feathers(s, leg, ["#2a2430", "#c8401f"], 0, 5)
    for arm in ("arm_r", "arm_l"): feathers(s, arm, ["#3a3240", "#2a2430", "#c8401f"], 0, 6)
    s.fill("body", "#e08a2a", ("front",), slice(9, 10), over=True, noise=4)
    s.dot("body", "front", 3, 1, "#ff9a3c", True); s.dot("body", "front", 4, 1, "#ff9a3c", True)
    s.fill("head", "#c8401f", SIDES, slice(1, 2), over=True, noise=5)
    return s


def roost_solenne():
    """Keeper Solenne: a white and gold robe under a mantle of burning feathers, silver hair, and the bird's crest as a crown."""
    fire = ["#f0c040", "#e88a2a", "#d9501f", "#a92e29"]
    s = person("roost_solenne", "#a8704a", "#dcd6cc", "#e08a2a", long_hair=True)
    clothes(s, "#efe6d2", "#d9cfb8", "#8a5a30", gloves="#e0a92c", sleeves="#efe6d2")
    feathers(s, "body", fire, 0, 12, ("back", "left", "right"))
    feathers(s, "body", fire[:2], 0, 3, ("front",))
    s.fill("body", "#e0a92c", ("front",), slice(3, 12), slice(3, 5), True, 5)
    ball_badge(s, 3, 4, True)
    for arm in ("arm_r", "arm_l"): feathers(s, arm, fire, 0, 7)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#efe6d2", SIDES, slice(0, 8), over=True, noise=4)
        s.fill(leg, "#e0a92c", SIDES, slice(8, 9), over=True, noise=4)
    s.fill("head", "#e0a92c", SIDES, slice(1, 2), over=True, noise=4)
    for x, c in ((1, "#d9501f"), (3, "#f0c040"), (4, "#f0c040"), (6, "#d9501f")): s.dot("head", "front", x, 0, c, True)
    return s


def roost_fenn():
    """Fenn the pilgrim: a patched brown travelling cloak, a white beard, a straw hat and one red feather."""
    s = person("roost_fenn", "#e0ac86", "#d9d5cc", "#4f6f8f", beard="#d9d5cc")
    clothes(s, "#8a7a5a", "#5a4a3a", "#3a2a20", sleeves="#7a5a3a", skin="#e0ac86")
    s.fill("body", "#7a5a3a", ("right", "left", "back"), over=True, noise=8)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#7a5a3a", ("front",), cols=cols, over=True, noise=8)
    for x, y in ((1, 6), (6, 9)): s.dot("body", "front", x, y, "#a98a5a", True)
    s.dot("body", "front", 5, 2, "#c8401f", True); s.dot("body", "front", 5, 3, "#e08a2a", True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#7a5a3a", SIDES + ("top",), slice(0, 8), over=True, noise=8)
    s.fill("head", "#d9b86a", ("top",), over=True, noise=9)
    s.fill("head", "#d9b86a", SIDES, slice(0, 2), over=True, noise=9)
    s.fill("head", "#8a4a2a", SIDES, slice(2, 3), over=True, noise=4)
    return s


def stars(s, part, sides, spots, color="#fff2b8"):
    """Single stars on a dark cloth."""
    for x, y in spots:
        for side in sides: s.dot(part, side, x, y, color, True)


def robe(s, cloth, trim, long=9):
    """An open astronomer's coat down to the shins, with a trim along its edges."""
    s.fill("body", cloth, ("right", "left", "back"), over=True, noise=5)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", cloth, ("front",), cols=cols, over=True, noise=5)
    for x in (2, 5): s.fill("body", trim, ("front",), cols=slice(x, x + 1), over=True, noise=4)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, cloth, SIDES + ("top",), slice(0, 10), over=True, noise=5)
        s.fill(arm, trim, SIDES, slice(9, 10), over=True, noise=4)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, cloth, SIDES, slice(0, long), over=True, noise=5)
        s.fill(leg, trim, SIDES, slice(long - 1, long), over=True, noise=4)


def observatory_stargazer(n, skin, hair, eyes, **kw):
    """The Starfall Observatory's stargazers: a short night-blue cape with stars, copper buttons and a flat cap."""
    s = person(f"observatory_stargazer_{n}", skin, hair, eyes, **kw)
    clothes(s, "#d9d3c4", "#3a3560", "#1d1a2c", gloves="#6a5a3a", sleeves="#d9d3c4")
    s.fill("body", "#2a2752", SIDES + ("top",), slice(0, 6), over=True, noise=6)
    s.fill("body", "#c77b45", SIDES, slice(6, 7), over=True, noise=4)
    stars(s, "body", ("front", "back"), ((1, 2), (4, 4), (6, 1)))
    ball_badge(s, 3, 1, True)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#2a2752", SIDES + ("top",), slice(0, 5), over=True, noise=6)
        s.fill(arm, "#c77b45", SIDES, slice(5, 6), over=True, noise=4)
    cap(s, "#2a2752", False, "#c77b45")
    s.dot("head", "front", 3, 1, "#fff2b8", True)
    return s


def observatory_lyra():
    """Astronomer Lyra: a rose and gold coat like a dawn sky, a star in long fair hair."""
    s = person("observatory_lyra", "#f0c8a8", "#e8c878", "#6a4fa0", long_hair=True)
    clothes(s, "#f4e6dc", "#6a3f6a", "#3a2440", gloves="#e0a92c", sleeves="#c0567a")
    robe(s, "#c0567a", "#f0c040")
    stars(s, "body", ("back",), ((2, 3), (5, 5), (3, 8)))
    ball_badge(s, 3, 4, True)
    for x, y in ((5, 1), (6, 1), (5, 0), (5, 2)): s.dot("head", "front", x, y, "#ffe27a", True)
    return s


def observatory_castor():
    """Astronomer Castor: a violet coat with a high collar, round spectacles and a grey beard."""
    s = person("observatory_castor", "#8d5a3b", "#6f6a72", "#3a2a5a", beard="#8a858c")
    clothes(s, "#2c2440", "#241d34", "#141020", gloves="#241d34", sleeves="#5a3a8a")
    robe(s, "#5a3a8a", "#b9a0e8", 11)
    s.fill("body", "#b9a0e8", SIDES, slice(0, 1), over=True, noise=4)
    stars(s, "body", ("back",), ((1, 4), (4, 2), (6, 7), (3, 9)), "#d8c8ff")
    ball_badge(s, 3, 5, True)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 3, "#e0a92c", True)
    for x in (3, 4): s.dot("head", "front", x, 4, "#e0a92c", True)
    return s


def observatory_mira():
    """Astronomer Mira: verdigris and copper, a tool belt, goggles on the forehead and short dark hair."""
    s = person("observatory_mira", "#c99570", "#241f28", "#2f7f6a")
    clothes(s, "#e0d8c8", "#33504a", "#1c2624", gloves="#8a5a30", sleeves="#3f8f7a")
    robe(s, "#3f8f7a", "#c77b45", 6)
    s.fill("body", "#6a4326", SIDES, slice(9, 11), over=True, noise=4)
    for x, c in ((1, "#9aa3a8"), (6, "#c94b3a")): s.dot("body", "front", x, 11, c, True)
    ball_badge(s, 3, 9, True)
    s.fill("head", "#6a4326", SIDES, slice(1, 2), over=True, noise=3)
    for x, c in ((1, "#7fe0d0"), (2, "#c9fff4"), (5, "#7fe0d0"), (6, "#c9fff4")): s.dot("head", "front", x, 1, c, True)
    return s


def observatory_altair():
    """Head Astronomer Altair: a white robe under a mantle of night sky, silver hair and the sun on a golden circlet."""
    s = person("observatory_altair", "#e0ac86", "#d9dde6", "#d08a1f", long_hair=True, beard="#d9dde6")
    clothes(s, "#efeadc", "#d9d2c0", "#8a6a2a", gloves="#e0a92c", sleeves="#efeadc")
    robe(s, "#1f1d42", "#e0a92c", 11)
    s.fill("body", "#1f1d42", SIDES + ("top",), slice(0, 2), over=True, noise=5)
    s.fill("body", "#e0a92c", SIDES, slice(2, 3), over=True, noise=4)
    stars(s, "body", ("back",), ((1, 4), (3, 5), (4, 7), (6, 8), (2, 10), (5, 4)))
    for leg in ("leg_r", "leg_l"): stars(s, leg, ("right", "left", "back"), ((1, 2), (2, 6)))
    ball_badge(s, 3, 3, True)
    s.fill("head", "#e0a92c", SIDES, slice(1, 2), over=True, noise=4)
    for x, y, c in ((3, 0, "#ffb63c"), (4, 0, "#ffd86a"), (3, 1, "#ffe9a0"), (4, 1, "#ffd86a"), (3, 2, "#ffb63c"), (4, 2, "#ffb63c")): s.dot("head", "front", x, y, c, True)
    return s


def observatory_tycho():
    """Tycho the student: a yellow scarf, a satchel strap, a blue school jumper and untidy red hair."""
    s = person("observatory_tycho", "#f0c8a8", "#c0522a", "#4f7f5a")
    clothes(s, "#3f5a8a", "#6a5a4a", "#2c2420", sleeves="#3f5a8a", skin="#f0c8a8")
    s.fill("body", "#f0c040", SIDES + ("top",), slice(0, 2), over=True, noise=6)
    s.fill("body", "#f0c040", ("front",), slice(2, 6), slice(5, 7), True, 6)
    for i in range(8): s.dot("body", "front", min(7, i), 3 + i, "#6a4326", True)
    stars(s, "body", ("front",), ((2, 8),))
    return s


def leaves(s, part, color, sides=SIDES, row=0, long=2):
    """A hem of leaves: every other column hangs lower."""
    s.fill(part, color, sides, slice(row, row + long), over=True, noise=9)
    for side in sides:
        for x in range(s.face(part, side, True).shape[1]):
            if x % 3 != 1: s.dot(part, side, x, row + long, rgb(color) * (0.85 if x % 3 else 0.95), True)


def blossom(s, part, side, x, y, color, heart="#fff2b8"):
    """A small flower, three across."""
    for dx, dy in ((1, 0), (0, 1), (2, 1), (1, 2)): s.dot(part, side, x + dx, y + dy, color, True)
    s.dot(part, side, x + 1, y + 1, heart, True)


def mirror_acolyte(side, n, skin, hair, eyes, **kw):
    """The Mirrored Temple's acolytes: the same hooded robe, white and gold above, black and green copper below."""
    cloth, trim, under, hood = ("#eeeae0", "#e0b23c", "#cfc7b6", "#e2dccd") if side == "light" else ("#2b2a33", "#4f9a86", "#1b1a21", "#35333f")
    s = person(f"mirror_{side}_{n}", skin, hair, eyes, **kw)
    clothes(s, under, under, "#8a6a4a" if side == "light" else "#15141a", gloves=trim, sleeves=cloth)
    robe(s, cloth, trim, 10)
    ball_badge(s, 3, 3, True)
    s.fill("body", trim, SIDES, slice(8, 9), over=True, noise=4)
    s.fill("head", hood, ("top", "back"), over=True, noise=6)
    s.fill("head", hood, ("right", "left"), slice(0, 7), over=True, noise=6)
    s.fill("head", hood, ("front",), slice(0, 1), over=True, noise=5)
    for x in (0, 7): s.fill("head", hood, ("front",), slice(1, 6), slice(x, x + 1), True, 5)
    for x in (1, 6): s.dot("head", "front", x, 0, trim, True)
    return s


def mirror_aviva():
    """Guardian Aviva: white and gold plate over a cream robe, auburn hair and a golden sun on the brow."""
    s = person("mirror_aviva", "#c98f6a", "#8a3f22", "#c98a1f", long_hair=True)
    clothes(s, "#f4f0e6", "#e6dfcc", "#d9a93a", gloves="#d9a93a", sleeves="#f4f0e6")
    robe(s, "#f7f4ec", "#e0b23c", 10)
    s.fill("body", "#e0b23c", ("front",), slice(1, 6), slice(2, 6), True, 6)
    s.fill("body", "#f6d87a", ("front",), slice(2, 5), slice(3, 5), True, 5)
    ball_badge(s, 3, 7, True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#e0b23c", SIDES + ("top",), slice(0, 3), over=True, noise=6)
    s.fill("head", "#e0b23c", SIDES, slice(1, 2), over=True, noise=5)
    for x, y in ((3, 0), (4, 0), (3, 1), (4, 1), (2, 1), (5, 1)): s.dot("head", "front", x, y, "#ffe9a0", True)
    return s


def mirror_natan():
    """Guardian Natan: black plate with green copper on it, a violet robe, silver hair and a dark half moon on the brow."""
    s = person("mirror_natan", "#7a4e36", "#c9cede", "#8f5fd0", beard="#c9cede")
    clothes(s, "#24222b", "#1d1b23", "#3f7a6b", gloves="#3f7a6b", sleeves="#24222b")
    robe(s, "#33263f", "#4f9a86", 10)
    s.fill("body", "#3f7a6b", ("front",), slice(1, 6), slice(2, 6), True, 6)
    s.fill("body", "#6fc2ac", ("front",), slice(2, 5), slice(3, 5), True, 5)
    ball_badge(s, 3, 7, True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#3f7a6b", SIDES + ("top",), slice(0, 3), over=True, noise=6)
    s.fill("head", "#3f7a6b", SIDES, slice(1, 2), over=True, noise=5)
    for x, y in ((3, 0), (2, 1), (3, 1), (3, 2)): s.dot("head", "front", x, y, "#b9a0e8", True)
    return s


def mirror_hannah():
    """Oracle Hannah: one half white and gold, the other black and copper, down to the hair and the eyes."""
    s = person("mirror_hannah", "#e0b493", "#f1eef2", "#e0a92c", long_hair=True)
    clothes(s, "#f4f0e6", "#f4f0e6", "#d9a93a", gloves="#d9a93a", sleeves="#f4f0e6")
    robe(s, "#f7f4ec", "#e0b23c", 11)
    dark, trim = "#26242e", "#4f9a86"
    half = {"front": slice(4, 8), "back": slice(0, 4)}
    for part in ("body", "head"):                                      # the left half of the Oracle, seen from the front on the right
        for side, cols in half.items():
            if part == "body": s.fill(part, dark, (side,), cols=cols, over=True, noise=5)
            elif side == "back": s.fill(part, dark, (side,), cols=cols, over=True, noise=6)
        s.fill(part, dark, ("left",), over=True, noise=5) if part == "body" else s.fill(part, dark, ("left",), slice(0, 6), over=True, noise=6)
    s.fill("head", dark, ("top",), cols=slice(4, 8), over=True, noise=6)
    s.fill("head", dark, ("front",), slice(0, 2), slice(4, 8), True, 6)
    s.fill("head", dark, ("front",), slice(2, 7), slice(7, 8), True, 6)
    s.fill("body", trim, ("front",), cols=slice(5, 6), over=True, noise=4)
    for part in ("arm_l", "leg_l"):
        s.fill(part, dark, SIDES + ("top",), slice(0, 11), over=True, noise=5)
        s.fill(part, trim, SIDES, slice(9, 10), over=True, noise=4)
    ball_badge(s, 3, 4, True)
    s.dot("head", "front", 5, 4, "#8f5fd0")
    s.fill("head", "#e0b23c", ("front",), slice(1, 2), slice(0, 4), True, 4)
    s.fill("head", trim, ("front",), slice(1, 2), slice(4, 8), True, 4)
    for x, c in ((3, "#ffe9a0"), (4, "#b9a0e8")): s.dot("head", "front", x, 0, c, True); s.dot("head", "front", x, 1, c, True)
    return s


def mirror_otto():
    """Otto, the scholar at the road: a brown travelling coat, a green scarf, round spectacles and a full notebook on the belt."""
    s = person("mirror_otto", "#d9a27c", "#7a4a2a", "#3f5a3a", beard="#7a4a2a")
    clothes(s, "#e3d6b4", "#5a5348", "#3f2c1e", gloves="#d9a27c", sleeves="#8a6440")
    robe(s, "#8a6440", "#5f4428", 6)
    s.fill("body", "#5f8a4a", SIDES, slice(0, 2), over=True, noise=6)
    s.fill("body", "#5f8a4a", ("front",), slice(2, 5), slice(4, 5), True, 6)
    s.fill("body", "#f3ecd8", ("left",), slice(8, 11), slice(1, 3), True, 3)
    ball_badge(s, 2, 6, True)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 3, "#d9b45a", True)
    for x in (0, 3, 4, 7): s.dot("head", "front", x, 4, "#d9b45a", True)
    return s


def tide_wrecker(n, skin, hair, eyes, scarf, **kw):
    """The wreckers: a tarred black smock with a rope for a belt, a scarf over the chin and a knitted cap."""
    s = person(f"tide_wrecker_{n}", skin, hair, eyes, **kw)
    clothes(s, "#2b3036", "#3f4a55", "#1d1b1c", skin=skin)
    s.fill("body", "#353c44", SIDES, slice(0, 12), over=True, noise=7)
    s.fill("body", "#23272d", ("front",), slice(2, 12), slice(3, 5), True, 3)
    s.fill("body", "#cdb27a", SIDES, slice(9, 10), over=True, noise=9)
    for y in (10, 11): s.dot("body", "front", 5, y, "#cdb27a", True)
    s.fill("body", scarf, SIDES, slice(0, 2), over=True, noise=6)
    for y in (2, 3, 4): s.dot("body", "front", 1, y, scarf, True)
    ball_badge(s, 5, 4, True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#353c44", SIDES, slice(0, 7), over=True, noise=7)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#23272d", SIDES, slice(7, 10), over=True, noise=5)
    s.fill("head", scarf, ("top",), over=True, noise=8)
    s.fill("head", scarf, SIDES, slice(0, 2), over=True, noise=8)
    s.fill("head", rgb(scarf) * 0.72, SIDES, slice(2, 3), over=True, noise=5)
    return s


def tide_gannet():
    """Mate Gannet: a white and slate jacket like a sea bird's back, a yellow sash and hair cropped the colour of straw."""
    s = person("tide_gannet", "#e8bd98", "#e3c25c", "#4f8fb0")
    clothes(s, "#eef1f2", "#4b5866", "#2a2a2e", gloves="#e8b23a")
    s.fill("body", "#5d6b79", ("right", "left", "back"), slice(0, 9), over=True, noise=6)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#5d6b79", ("front",), slice(0, 9), cols, True, 6)
    s.fill("body", "#e8b23a", SIDES, slice(9, 11), over=True, noise=4)
    ball_badge(s, 3, 3, True)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#5d6b79", SIDES + ("top",), slice(0, 5), over=True, noise=6)
        for y, x in ((5, 0), (5, 2), (6, 1), (6, 3)): s.dot(arm, "front", x, y, "#5d6b79", True)                          # feathered cuffs
    for x in (2, 5): s.dot("head", "front", x, 0, "#f2d880", True)
    s.fill("head", "#e3c25c", ("top",), slice(0, 8), slice(3, 5), True, 10)
    return s


def tide_hollis():
    """Mate Hollis: the keeper's own dressing gown over a wrecker's trousers, a nightcap, and a thick red beard."""
    s = person("tide_hollis", "#d99f7c", "#a3472a", "#3f6f5a", beard="#a3472a")
    clothes(s, "#d8d3c4", "#39424d", "#8a4a3a", skin="#d99f7c")
    s.fill("body", "#4f6fa3", SIDES, over=True, noise=4)
    s.fill("body", "#d8d3c4", ("front",), slice(0, 6), slice(3, 5), True, 4)
    for x in range(0, 8, 2):
        for side in SIDES:
            if side in ("front", "back") or x < 4: s.fill("body", "#7f9cc7", (side,), slice(6, 12), slice(x, x + 1), True, 3)
    s.fill("body", "#c0392f", SIDES, slice(7, 8), over=True, noise=4)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#4f6fa3", SIDES, slice(0, 5), over=True, noise=4)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#4f6fa3", SIDES + ("top",), slice(0, 8), over=True, noise=4)
        s.fill(arm, "#c0392f", SIDES, slice(7, 8), over=True, noise=4)
    s.fill("head", "#e9e4d6", ("top",), over=True, noise=5)
    s.fill("head", "#e9e4d6", SIDES, slice(0, 2), over=True, noise=5)
    s.fill("head", "#c0392f", SIDES, slice(1, 2), over=True, noise=4)
    s.fill("head", "#e9e4d6", ("left",), slice(2, 6), slice(4, 6), True, 5)
    s.dot("head", "left", 5, 6, "#c0392f", True)
    s.fill("head", "#a3472a", ("front",), slice(6, 8), slice(1, 7), True, 10)
    for x in (3, 4): s.dot("head", "front", x, 6, "#6a2a1a", True)
    return s


def tide_dredge():
    """Mate Dredge: a diver's canvas suit with a brass collar and lead soles, dark skin and a shaved head."""
    s = person("tide_dredge", "#6b4531", "#2a1c16", "#c9a23a")
    clothes(s, "#b79f6d", "#a88f60", "#4a4d52", gloves="#5a4030", sleeves="#b79f6d")
    s.fill("body", "#c98a35", SIDES + ("top",), slice(0, 3), over=True, noise=9)
    for x in (1, 3, 4, 6): s.dot("body", "front", x, 1, "#f2cc70", True)
    s.fill("body", "#5a4030", SIDES, slice(8, 10), over=True, noise=4)
    for x in (2, 5): s.fill("body", "#6b6f76", ("front",), slice(4, 7), slice(x, x + 1), True, 4)                         # lead weights
    ball_badge(s, 3, 4, True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#c98a35", SIDES, slice(8, 9), over=True, noise=8)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#c98a35", SIDES, slice(7, 8), over=True, noise=8)
        s.fill(leg, "#6b6f76", SIDES, slice(10, 12), over=True, noise=4)
    s.fill("head", "#6b4531", ("top",), noise=4)
    s.fill("head", "#5e3c2a", ("back", "right", "left"), slice(0, 3), noise=4)
    s.fill("head", "#6b4531", ("front",), slice(0, 2), noise=4)
    for side in ("right", "left"): s.dot("head", side, 4, 5, "#f2cc70", True)
    return s


def tide_morwen():
    """Captain Morwen: a long sea-green coat with pearl buttons and a collar of net, black hair with a white streak, and a captain's hat with a coral feather."""
    s = person("tide_morwen", "#e2c4ae", "#17181d", "#3fb0a0", long_hair=True)
    clothes(s, "#1c2b30", "#20242b", "#121317", gloves="#1c1d22", sleeves="#1f5a5c")
    s.fill("body", "#1f5a5c", ("right", "left", "back"), over=True, noise=5)
    for cols in (slice(0, 3), slice(5, 8)): s.fill("body", "#1f5a5c", ("front",), cols=cols, over=True, noise=5)
    for y in (2, 4, 6, 8): s.dot("body", "front", 2, y, "#f3ecf4", True); s.dot("body", "front", 5, y, "#f3ecf4", True)
    s.fill("body", "#c9bfa4", SIDES, slice(0, 1), over=True, noise=12)
    for x in range(0, 8, 2): s.dot("body", "front", x, 1, "#c9bfa4", True); s.dot("body", "back", x, 1, "#c9bfa4", True)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#f3ecf4", SIDES, slice(7, 8), over=True, noise=4)
        s.fill(arm, "#164144", SIDES, slice(8, 9), over=True, noise=4)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#1f5a5c", ("right", "left", "back"), slice(0, 8), over=True, noise=5)
        s.fill(leg, "#f3ecf4", ("right", "left", "back"), slice(7, 8), over=True, noise=4)
    for x, y in ((1, 0), (1, 1), (0, 2), (0, 3)): s.dot("head", "front", x, y, "#eef0f2")                                # the white streak
    s.fill("head", "#eef0f2", ("right",), slice(0, 7), slice(5, 7), noise=5)
    s.fill("head", "#14262a", ("top",), over=True, noise=4)
    s.fill("head", "#14262a", SIDES, slice(0, 2), over=True, noise=4)
    s.fill("head", "#c9a24a", SIDES, slice(1, 2), over=True, noise=6)
    ball_badge(s, 3, 0, True, part="head")
    s.fill("head", "#ff7f7a", ("left",), slice(0, 4), slice(2, 4), True, 9)
    s.fill("body", "#17181d", ("back",), slice(0, 6), slice(1, 7), True, 6)
    return s


def tide_cora():
    """Cora, keeper of the light: a yellow oilskin, a navy jumper with a white stripe, grey hair and a lantern on the belt."""
    s = person("tide_cora", "#c98f6b", "#b9bcc2", "#3f6fa8", long_hair=True)
    clothes(s, "#26406b", "#3b4657", "#e2b52c", skin="#c98f6b")
    s.fill("body", "#f1efe6", ("front",), slice(4, 6), noise=3)
    s.fill("body", "#f0c232", ("right", "left", "back"), over=True, noise=5)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#f0c232", ("front",), cols=cols, over=True, noise=5)
    for y in (2, 5, 8): s.dot("body", "front", 1, y, "#8a6a1c", True)
    ball_badge(s, 3, 2, True)
    for x, y, c in ((5, 9, "#5a5f66"), (5, 10, "#ffe58a"), (5, 11, "#5a5f66")): s.dot("body", "front", x, y, c, True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#f0c232", SIDES + ("top",), slice(0, 8), over=True, noise=5)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#f0c232", ("right", "left", "back"), slice(0, 4), over=True, noise=5)
    s.fill("head", "#f0c232", ("top",), over=True, noise=5)
    s.fill("head", "#f0c232", SIDES, slice(0, 2), over=True, noise=5)
    s.fill("head", "#cf9f22", SIDES, slice(2, 3), over=True, noise=4)
    s.fill("head", "#f0c232", ("back",), slice(3, 5), over=True, noise=5)
    return s


def relic_hunter(n, skin, hair, eyes, scarf, **kw):
    """The relic hunters: dusty khaki, a leather harness with a rope over the shoulder, and a wide hat."""
    s = person(f"relic_hunter_{n}", skin, hair, eyes, **kw)
    clothes(s, "#b59a68", "#6b5a3e", "#3a2c20", gloves="#5a4030", sleeves="#c9b080")
    s.fill("body", "#5a4030", SIDES, slice(9, 10), over=True, noise=4)
    for side in ("front", "back"):
        for i in range(8): s.dot("body", side, i if side == "front" else 7 - i, 1 + i, "#dcc794", True)                  # the rope
    ball_badge(s, 5, 2, True)
    s.fill("body", scarf, SIDES, slice(0, 1), over=True, noise=6)
    for y in (1, 2): s.dot("body", "front", 3, y, scarf, True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#5a4030", ("front",), slice(4, 6), slice(1, 3), True, 5)                 # knee pads
    straw_hat(s, scarf)
    return s


def relic_brannoc():
    """Hunter Brannoc: a broad camper in a red checked shirt with braces, a brown beard and a headband."""
    s = person("relic_brannoc", "#e0ab86", "#6b3f22", "#4a6b3a", beard="#6b3f22")
    clothes(s, "#a8322c", "#4b5238", "#33271d", skin="#e0ab86")
    for part in ("body", "arm_r", "arm_l"):
        for side in SIDES:
            for x in range(1, s.face(part, side).shape[1], 3): s.fill(part, "#6e1f1c", (side,), slice(0, 9), slice(x, x + 1), noise=4)
            for y in (2, 6): s.fill(part, "#6e1f1c", (side,), slice(y, y + 1), noise=4)
    for x in (1, 6): s.fill("body", "#4a3526", ("front", "back"), slice(0, 9), slice(x, x + 1), True, 4)
    s.fill("body", "#4a3526", SIDES, slice(9, 10), over=True, noise=4)
    ball_badge(s, 3, 9, True)
    s.fill("head", "#e8842c", SIDES, slice(1, 2), over=True, noise=5)
    s.fill("head", "#6b3f22", ("front",), slice(6, 8), slice(1, 7), True, 10)
    for x in (3, 4): s.dot("head", "front", x, 6, "#4a2418", True)
    return s


def relic_tamsin():
    """Hunter Tamsin: a climber in a teal jacket with an orange harness and coiled rope, black hair tied back, and a helmet with a lamp."""
    s = person("relic_tamsin", "#8a5a3c", "#1c1614", "#5a3a1f", long_hair=True)
    clothes(s, "#1f7a78", "#30363d", "#4a4d52", gloves="#2a2c30")
    s.fill("body", "#e8842c", SIDES, slice(8, 10), over=True, noise=4)
    for x in (2, 5): s.fill("body", "#e8842c", ("front", "back"), slice(0, 8), slice(x, x + 1), True, 4)
    s.fill("body", "#dcc794", ("left",), slice(5, 10), slice(0, 4), True, 12)
    ball_badge(s, 3, 3, True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#e8842c", SIDES, slice(1, 2), over=True, noise=4)
    s.fill("head", "#e9e7df", ("top",), over=True, noise=4)
    s.fill("head", "#e9e7df", SIDES, slice(0, 2), over=True, noise=4)
    s.fill("head", "#e8842c", SIDES, slice(1, 2), over=True, noise=4)
    for x in (3, 4): s.dot("head", "front", x, 0, "#ffe58a", True)
    return s


def relic_hedda():
    """Hunter Hedda: the scholar among them, in a moss green waistcoat over a cream shirt, grey hair, round spectacles and white gloves."""
    s = person("relic_hedda", "#efcfb4", "#a9a7a2", "#55707f", long_hair=True)
    clothes(s, "#efe8d6", "#5b4a3a", "#3a2c20", gloves="#f6f4ee")
    s.fill("body", "#5b7042", ("right", "left", "back"), slice(0, 10), over=True, noise=5)
    for cols in (slice(0, 3), slice(5, 8)): s.fill("body", "#5b7042", ("front",), slice(0, 10), cols, True, 5)
    for y in (3, 5, 7): s.dot("body", "front", 2, y, "#d9b24a", True)
    ball_badge(s, 5, 2, True)
    s.fill("body", "#9c3f3a", ("front",), slice(0, 2), slice(3, 5), True, 4)
    for x in (0, 3, 4, 7): s.dot("head", "front", x, 4, "#c9a24a", True)                                                 # spectacles, clear of the eyes
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 5, "#c9a24a", True)
    s.fill("head", "#a9a7a2", ("back",), slice(1, 5), slice(2, 6), True, 8)
    return s


def relic_dagmar():
    """Chief Dagmar: a long rust-red coat with a fur collar and fossil clasps, a copper gauntlet, white hair shorn at one side."""
    s = person("relic_dagmar", "#c98d68", "#ece9e2", "#c9732c")
    clothes(s, "#3a3230", "#2f2a28", "#1f1a18", gloves="#2a2220", sleeves="#8a3a22")
    s.fill("body", "#8a3a22", ("right", "left", "back"), over=True, noise=6)
    for cols in (slice(0, 3), slice(5, 8)): s.fill("body", "#8a3a22", ("front",), cols=cols, over=True, noise=6)
    s.fill("body", "#d9cbb0", SIDES + ("top",), slice(0, 2), over=True, noise=16)
    for y in (4, 6, 8): s.dot("body", "front", 2, y, "#efe6cc", True); s.dot("body", "front", 5, y, "#efe6cc", True)
    s.fill("arm_r", "#4fa08c", SIDES, slice(6, 12), over=True, noise=10)
    s.fill("arm_r", "#c9803f", SIDES, slice(6, 7), over=True, noise=6)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#8a3a22", ("right", "left", "back"), slice(0, 8), over=True, noise=6)
    ball_badge(s, 3, 9, True)
    s.fill("body", "#c9803f", SIDES, slice(9, 10), noise=5)
    s.fill("head", rgb("#c98d68") * 0.9, ("left",), slice(0, 4), noise=6)
    s.fill("head", "#ece9e2", ("top",), slice(0, 8), slice(0, 5), True, 8)
    s.fill("head", "#ece9e2", ("right",), slice(0, 5), over=True, noise=8)
    s.dot("head", "front", 6, 5, "#8f5a3f"); s.dot("head", "front", 6, 6, "#8f5a3f")                                     # a scar
    return s


def relic_nesta():
    """Nesta the explorer: a sky blue jacket, a yellow neckerchief, curly red hair, freckles and a satchel full of notes."""
    s = person("relic_nesta", "#f0c7a6", "#c2562c", "#3f8a5a", long_hair=True)
    clothes(s, "#5aa3cf", "#c9b48a", "#5a4030", skin="#f0c7a6")
    s.fill("body", "#f2c230", SIDES, slice(0, 1), over=True, noise=5)
    for x, y in ((3, 1), (4, 1), (3, 2)): s.dot("body", "front", x, y, "#f2c230", True)
    for i in range(8): s.dot("body", "front", 7 - i, 1 + i, "#6b4a2c", True)
    s.fill("body", "#7a5532", ("left",), slice(7, 11), over=True, noise=5)
    s.fill("body", "#f4f0e2", ("left",), slice(6, 7), slice(1, 3), True, 3)
    ball_badge(s, 5, 5, True)
    for x in (1, 6): s.dot("head", "front", x, 5, "#d99b74")
    s.fill("head", "#c2562c", ("top",), over=True, noise=16)
    for side in ("right", "left", "back"): s.fill("head", "#c2562c", (side,), slice(0, 6), slice(0, 4) if side == "right" else slice(4, 8) if side == "left" else slice(0, 8), True, 16)
    return s


def stripes(s, part, a, b, sides=SIDES, rows=slice(None), over=True, wide=2):
    """Candy stripes down a part, two colours in turn."""
    for side in sides:
        for x in range(s.face(part, side, over).shape[1]): s.fill(part, a if x // wide % 2 else b, (side,), rows, slice(x, x + 1), over, 4)


def fair_clown(n, wig, suit, dots, eyes):
    """The Carnival's clowns: a white face with a red nose, a round wig and a spotted suit with a ruff."""
    s = person(f"fair_clown_{n}", "#f3ece4", wig, eyes)
    clothes(s, suit, suit, "#c9302c", gloves="#f4f4f0", sleeves=suit)
    for x, y in ((1, 3), (5, 4), (3, 6), (6, 8), (2, 9)): s.dot("body", "front", x, y, dots); s.dot("body", "back", x, y, dots)
    for part in ("arm_r", "arm_l", "leg_r", "leg_l"):
        for side in SIDES:
            for x, y in ((1, 2), (3, 5)): s.dot(part, side, x, y, dots)
    s.fill("body", "#f4f4f0", SIDES, slice(0, 2), over=True, noise=3)
    for x in range(0, 8, 2): s.dot("body", "front", x, 2, "#f4f4f0", True)
    ball_badge(s, 3, 4, True)
    s.fill("head", wig, ("top", "back"), over=True, noise=12)
    s.fill("head", wig, ("right", "left"), slice(0, 5), over=True, noise=12)
    s.fill("head", wig, ("front",), slice(0, 1), over=True, noise=12)
    for x in (0, 7): s.fill("head", wig, ("front",), slice(1, 4), slice(x, x + 1), True, 12)
    for x in (3, 4): s.dot("head", "front", x, 5, "#d8332c", True)
    for x in (2, 5): s.dot("head", "front", x, 6, "#c9302c")
    for x in (3, 4): s.dot("head", "front", x, 6, "#8f1f1c")
    for x in (1, 6): s.dot("head", "front", x, 3, dots)
    return s


def straw_hat(s, band):
    s.fill("head", "#e6cf8a", ("top",), over=True, noise=7)
    s.fill("head", "#e6cf8a", SIDES, slice(0, 1), over=True, noise=7)
    s.fill("head", band, SIDES, slice(1, 2), over=True, noise=3)
    s.fill("head", "#cdb26a", SIDES, slice(2, 3), over=True, noise=5)


def stallholder(name, skin, hair, eyes, colour, apron, **kw):
    """A stall keeper: a shirt in the stall's stripes, an apron with a full pocket, and a straw hat with a band to match."""
    s = person(name, skin, hair, eyes, **kw)
    clothes(s, "#f4f4f0", "#3d4152", "#2b2320", sleeves="#f4f4f0", skin=skin)
    stripes(s, "body", colour, "#f4f4f0", over=False)
    for arm in ("arm_r", "arm_l"): stripes(s, arm, colour, "#f4f4f0", rows=slice(0, 7), over=False)
    s.fill("body", apron, ("front",), slice(4, 12), slice(1, 7), True, 4)
    for x in (1, 6): s.fill("body", apron, ("front",), slice(0, 4), slice(x, x + 1), True, 4)
    s.fill("body", rgb(apron) * 0.8, ("front",), slice(8, 9), slice(2, 6), True, 3)
    for leg in ("leg_r", "leg_l"): s.fill(leg, apron, ("front",), slice(0, 3), over=True, noise=4)
    ball_badge(s, 3, 5, True)
    straw_hat(s, colour)
    return s


def fair_milo():
    s = stallholder("fair_milo", "#8d5a3b", "#1d1512", "#4a2f1c", "#e8b92c", "#7a4a2a")
    for x, c in ((2, "#d8332c"), (3, "#f2f2ee"), (4, "#3f78d8"), (5, "#f2f2ee")): s.dot("body", "front", x, 8, c, True)       # balls in the pocket
    return s


def fair_roxy():
    s = stallholder("fair_roxy", "#efc3a0", "#c8452e", "#3f8a4a", "#6fbf3a", "#4a3526", long_hair=True)
    s.fill("arm_r", "#b98a4a", SIDES, slice(7, 9), over=True, noise=6)                                                    # a wrist guard for the mallet
    for x in (2, 3): s.dot("body", "front", x, 7, "#8a5a3a", True)
    return s


def fair_trixie():
    s = stallholder("fair_trixie", "#d9a27c", "#2c4f8f", "#2f6fa8", "#3f78d8", "#e07a2c", long_hair=True)
    for x, y in ((2, 7), (3, 6), (4, 7), (5, 6)): s.dot("body", "front", x, y, "#f6d87a", True)                            # a Magikarp's crown on the bib
    return s


def fair_barnaby():
    """Ringmaster Barnaby: a scarlet tailcoat with gold frogging, a white waistcoat, a top hat with a gold band and a waxed moustache."""
    s = person("fair_barnaby", "#e6b48f", "#2a1d18", "#7a3f9a")
    clothes(s, "#f4f0e6", "#f1ece0", "#1a1718", gloves="#f4f4f0", sleeves="#c0242a")
    s.fill("body", "#c0242a", ("right", "left", "back"), over=True, noise=5)
    for x in (0, 1, 6, 7): s.fill("body", "#c0242a", ("front",), slice(0, 10), slice(x, x + 1), True, 5)
    for y in (2, 4, 6, 8):
        for x in (1, 6): s.dot("body", "front", x, y, "#f0c446", True)
    for x in (2, 5): s.fill("body", "#1a1718", ("front",), slice(0, 5 - (x == 5)), slice(x, x + 1), True, 3)
    for x in (3, 4): s.dot("body", "front", x, 0, "#1a1718", True)                                                       # a bow tie
    ball_badge(s, 3, 5, True)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#f0c446", SIDES + ("top",), slice(0, 1), over=True, noise=6)
        s.fill(arm, "#f0c446", SIDES, slice(8, 9), over=True, noise=5)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#c0242a", ("back",), slice(0, 6), over=True, noise=5)                     # its tails
    s.fill("head", "#1c1a20", ("top",), over=True, noise=3)
    s.fill("head", "#1c1a20", SIDES, slice(0, 2), over=True, noise=3)
    s.fill("head", "#f0c446", SIDES, slice(2, 3), over=True, noise=5)
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 5, "#2a1d18")
    for x in (0, 7): s.dot("head", "front", x, 4, "#2a1d18")
    return s


def fair_penny():
    """Penny from the ticket booth: a violet usher's jacket with two rows of buttons, a pillbox hat, and a roll of tickets at the belt."""
    s = person("fair_penny", "#b67a55", "#3a231a", "#8a5fc0", long_hair=True)
    clothes(s, "#7a3f9a", "#33263f", "#221a24", gloves="#f4f4f0", sleeves="#7a3f9a")
    for y in range(1, 9, 2):
        for x in (2, 5): s.dot("body", "front", x, y, "#f0c446", True)
    s.fill("body", "#f0c446", SIDES, slice(0, 1), over=True, noise=5)
    ball_badge(s, 3, 3, True)
    for x in (5, 6): s.dot("body", "front", x, 9, "#f6e6b0", True); s.dot("body", "front", x, 11, "#f6e6b0", True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#f0c446", SIDES, slice(7, 8), over=True, noise=5)
    s.fill("head", "#7a3f9a", ("top",), over=True, noise=5)
    s.fill("head", "#7a3f9a", SIDES, slice(0, 1), over=True, noise=5)
    s.fill("head", "#f0c446", SIDES, slice(1, 2), over=True, noise=5)
    return s


def tree_scout(n, skin, hair, eyes, **kw):
    """The Worldtree's scouts: a plum tunic, a collar of leaves, bark-brown leggings and a pointed purple hood."""
    s = person(f"tree_scout_{n}", skin, hair, eyes, **kw)
    clothes(s, "#8a4f8f", "#5d4a3c", "#3a2a22", gloves="#6b4c34", sleeves="#c9b98f")
    leaves(s, "body", "#6f9a45", row=0, long=2)
    ball_badge(s, 3, 5, True)
    for i in range(7): s.dot("body", "front", 7 - i, 3 + i, "#4a3324", True)
    for arm in ("arm_r", "arm_l"): leaves(s, arm, "#6f9a45", row=0, long=2)
    s.fill("head", "#7a4384", ("top", "back"), over=True, noise=7)
    s.fill("head", "#7a4384", ("right", "left"), slice(0, 6), over=True, noise=7)
    s.fill("head", "#7a4384", ("front",), slice(0, 1), over=True, noise=5)
    for x in (0, 7): s.fill("head", "#7a4384", ("front",), slice(1, 5), slice(x, x + 1), True, 5)
    return s


def tree_hazel():
    """Ranger Hazel: moss green and brown, a leaf mantle, freckles and long chestnut hair with a pink blossom."""
    s = person("tree_hazel", "#d9a27c", "#6e3f22", "#5a7a2f", long_hair=True)
    clothes(s, "#5f7d3a", "#6b5236", "#3f2c1e", gloves="#7a5a3a", sleeves="#e3d6b4")
    leaves(s, "body", "#86b34d", row=0, long=3)
    leaves(s, "body", "#4f6b30", row=8, long=2)
    ball_badge(s, 3, 5, True)
    for arm in ("arm_r", "arm_l"): leaves(s, arm, "#86b34d", row=0, long=3)
    for x in (1, 6): s.dot("head", "front", x, 5, "#b87a55")
    blossom(s, "head", "front", 5, 0, "#f29ac0")
    return s


def tree_linden():
    """Ranger Linden: a beekeeper's cream coat, honey and black stripes, short black hair and a broad straw hat."""
    s = person("tree_linden", "#6e4630", "#1b1512", "#c98a1f", beard="#1b1512")
    clothes(s, "#efe4c4", "#5a4a38", "#2c2119", gloves="#d99a26", sleeves="#efe4c4")
    for y in (5, 7, 9): s.fill("body", "#e0a92c", SIDES, slice(y, y + 1), over=True, noise=4)
    for y in (6, 8): s.fill("body", "#2a2320", SIDES, slice(y, y + 1), over=True, noise=3)
    ball_badge(s, 3, 2, True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#e0a92c", SIDES, slice(8, 9), over=True, noise=4)
    s.fill("head", "#dcb65a", ("top",), over=True, noise=9)
    s.fill("head", "#dcb65a", SIDES, slice(0, 2), over=True, noise=9)
    s.fill("head", "#2a2320", SIDES, slice(2, 3), over=True, noise=3)
    return s


def tree_bramble():
    """Ranger Bramble: a dark violet coat with thorns down the arms, red berries, and a shock of white hair."""
    s = person("tree_bramble", "#f0d5c0", "#ece8ee", "#a02a4a")
    clothes(s, "#3a2446", "#2a1f30", "#17111a", gloves="#2a1f30", sleeves="#3a2446")
    robe(s, "#4b2c5e", "#7f9a3a", 6)
    for i in range(10):
        s.dot("body", "back", 1 + (i * 3) % 6, 1 + i, "#7f9a3a", True)
    for arm in ("arm_r", "arm_l"):
        for side in SIDES:
            for x, y in ((0, 2), (2, 4), (1, 6), (3, 8)): s.dot(arm, side, x, y, "#cfe08a", True)
    ball_badge(s, 3, 3, True)
    for x, y in ((3, 7), (4, 8), (3, 9)): s.dot("body", "front", x, y, "#d3324a", True)
    for x, y in ((2, 0), (5, 0), (1, 1), (6, 1)): s.dot("head", "front", x, y, "#d3324a" if x in (2, 5) else "#7f9a3a", True)
    return s


def tree_yarrow():
    """Elder Yarrow: a long robe in the tree's pink and purple, a mantle of petals, white braids and a crown of blossoms."""
    s = person("tree_yarrow", "#b98060", "#f1eef2", "#7a3f9a", long_hair=True)
    clothes(s, "#f3e6f0", "#b06ab3", "#5d3a66", gloves="#e7a0d0", sleeves="#c77fd0")
    robe(s, "#a04fa8", "#ffc0e4", 11)
    leaves(s, "body", "#e67fc4", row=0, long=2)
    leaves(s, "body", "#ffc0e4", row=2, long=1)
    for x, y in ((1, 5), (4, 8)): blossom(s, "body", "back", x, y, "#ffc0e4")
    for arm in ("arm_r", "arm_l"): leaves(s, arm, "#e67fc4", row=0, long=2)
    ball_badge(s, 3, 6, True)
    for side in ("right", "left"): s.fill("body", "#f1eef2", (side,), slice(0, 6), slice(1, 2), True, 5)
    for side in SIDES:
        s.fill("head", "#7f9a3a", (side,), slice(1, 2), over=True, noise=6)
        for x, c in ((0, "#ff9ad0"), (2, "#fff2b8"), (4, "#d56be0"), (6, "#ffc0e4")): s.dot("head", side, x, 1, c, True); s.dot("head", side, x, 0, c, True)
    return s


def tree_clover():
    """Clover: a child of the village in a yellow pinafore, green stockings and a four-leafed clover in red-brown bunches."""
    s = person("tree_clover", "#f0c8a8", "#9a4f2c", "#3f7f4a", long_hair=True)
    clothes(s, "#f2cf5a", "#6f9a45", "#6b4c34", sleeves="#fbf3df", skin="#f0c8a8")
    s.fill("body", "#fbf3df", ("front",), slice(0, 3), slice(2, 6), True, 4)
    for x in (1, 6): s.fill("body", "#e0a92c", ("front", "back"), slice(0, 6), slice(x, x + 1), True, 4)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#f2cf5a", SIDES, slice(0, 4), over=True, noise=6)
    blossom(s, "body", "front", 2, 6, "#6fbf4a", "#dff0a0")
    blossom(s, "head", "front", 0, 0, "#6fbf4a", "#dff0a0")
    return s


def foundry_smelter(n, skin, hair, eyes, main, **kw):
    """The Hanging Foundry's smelters: a leather apron over a rolled-up shirt, thick gloves, and a copper helmet with a dark visor pushed up."""
    s = person(f"foundry_smelter_{n}", skin, hair, eyes, **kw)
    clothes(s, main, "#3b3f4a", "#241f1d", gloves="#8a5a30")
    s.fill("body", "#7a4a2a", ("front",), slice(2, 12), slice(1, 7), True, 8)
    s.fill("body", "#5a351d", ("front",), slice(0, 2), slice(1, 2), True); s.fill("body", "#5a351d", ("front",), slice(0, 2), slice(6, 7), True)
    s.fill("body", "#5a351d", SIDES, slice(8, 9), over=True, noise=4)
    for x, y in ((2, 5), (5, 10), (4, 6)): s.dot("body", "front", x, y, "#2a1a12", True)              # burns
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#7a4a2a", ("front",), slice(0, 4), over=True, noise=8)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#8a5a30", SIDES, slice(7, 9), over=True, noise=5)
    s.fill("head", "#c56f45", ("top",), over=True, noise=7)
    s.fill("head", "#c56f45", SIDES, slice(0, 2), over=True, noise=7)
    s.fill("head", "#8f4a2c", SIDES, slice(2, 3), over=True, noise=3)
    for x in range(1, 7): s.dot("head", "front", x, 1, "#2a2f38" if x not in (2, 5) else "#ff9a3c", True)
    return s


def foundry_bessa():
    """Foreman Bessa: a singed crimson vest, bare arms, bellows straps across the back and flame-red hair tied up."""
    s = person("foundry_bessa", "#8d5a3b", "#c8401f", "#c47a1f", long_hair=True)
    clothes(s, "#8f2a20", "#3a2a26", "#1e1816", gloves="#6a3f22", skin="#8d5a3b", sleeves="#8d5a3b")
    s.fill("body", "#8f2a20", SIDES, slice(0, 10), over=True, noise=6)
    s.fill("body", "#e08a2a", ("front",), slice(0, 10), slice(3, 5), True, 5)
    for i in range(8): s.dot("body", "back", i, i, "#5a351d", True); s.dot("body", "back", 7 - i, i, "#5a351d", True)
    s.fill("body", "#5a351d", SIDES, slice(10, 12), over=True, noise=4)
    s.dot("body", "front", 3, 10, "#f0c040", True); s.dot("body", "front", 4, 10, "#f0c040", True)  # her key
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#e08a2a", SIDES, slice(7, 8), over=True, noise=5)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#8f2a20", SIDES + ("top",), slice(0, 2), over=True, noise=5)
    s.fill("head", "#e08a2a", SIDES, slice(1, 2), over=True, noise=4)
    return s


def foundry_tarn():
    """Foreman Tarn: a heavy grey smock full of plaster, a wide grey beard and a flat cap."""
    s = person("foundry_tarn", "#f0c8a8", "#8b8f98", "#3f5a78", beard="#a7abb2")
    clothes(s, "#6f7680", "#4a4f58", "#2a2c30", gloves="#d9d6cc")
    s.fill("body", "#7f8790", SIDES, over=True, noise=9)
    for x, y in ((1, 4), (6, 7), (2, 9), (5, 3), (4, 10)): s.dot("body", "front", x, y, "#e8e5dc", True)
    s.fill("body", "#4f3a28", SIDES, slice(8, 9), over=True, noise=4)
    s.dot("body", "front", 5, 8, "#f0c040", True); s.dot("body", "front", 5, 9, "#f0c040", True)
    ball_badge(s, 2, 4, True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#7f8790", SIDES, slice(0, 4), over=True, noise=9)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#7f8790", SIDES + ("top",), slice(0, 8), over=True, noise=9)
    s.fill("head", "#3d4148", ("top",), over=True, noise=6)
    s.fill("head", "#3d4148", SIDES, slice(0, 2), over=True, noise=6)
    s.fill("head", "#2a2c30", ("front",), slice(2, 3), over=True, noise=3)
    return s


def foundry_pike():
    """Foreman Pike: a yellow safety jacket with pale stripes, ear protectors and a harness."""
    s = person("foundry_pike", "#c99570", "#2b211b", "#4f7f5a")
    clothes(s, "#e0a92c", "#2f3a52", "#1f1c1a", gloves="#2a2c30", sleeves="#e0a92c")
    s.fill("body", "#e0a92c", SIDES, over=True, noise=6)
    for y in (4, 8): s.fill("body", "#efe9cf", SIDES, slice(y, y + 1), over=True, noise=3)
    for x in (2, 5): s.fill("body", "#3a3f48", ("front", "back"), slice(0, 10), slice(x, x + 1), True, 3)
    s.fill("body", "#3a3f48", SIDES, slice(10, 11), over=True, noise=3)
    s.dot("body", "front", 3, 10, "#f0c040", True)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#efe9cf", SIDES, slice(5, 6), over=True, noise=3)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#efe9cf", SIDES, slice(6, 7), over=True, noise=3)
    s.fill("head", "#e0a92c", ("top",), over=True, noise=5)
    s.fill("head", "#e0a92c", SIDES, slice(0, 2), over=True, noise=5)
    s.fill("head", "#a8322c", ("right", "left"), slice(3, 6), slice(3, 6), True, 4)
    return s


def foundry_hild():
    """Forgemaster Hild: a long black coat edged in glowing copper, a steel collar, one burnt glove, and white hair in a braid."""
    s = person("foundry_hild", "#e0ac86", "#e6e2da", "#d9641f", long_hair=True)
    clothes(s, "#2b2624", "#26282e", "#141212", gloves="#6a2a18", sleeves="#1f1d20")
    s.fill("body", "#1f1d20", SIDES, over=True, noise=5)
    s.fill("body", "#5a2f22", ("front",), slice(2, 12), slice(3, 5), True, 6)
    for x in (2, 5): s.fill("body", "#e07a34", ("front",), slice(1, 12), slice(x, x + 1), True, 8)
    s.fill("body", "#9aa3ad", SIDES + ("top",), slice(0, 1), over=True, noise=8)
    s.fill("body", "#e07a34", SIDES, slice(11, 12), over=True, noise=8)
    ball_badge(s, 6, 4, True)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#1f1d20", ("right", "left", "back"), slice(0, 8), over=True, noise=5)
        s.fill(leg, "#e07a34", ("right", "left", "back"), slice(7, 8), over=True, noise=8)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#9aa3ad", SIDES + ("top",), slice(0, 2), over=True, noise=8)
        s.fill(arm, "#e07a34", SIDES, slice(7, 8), over=True, noise=8)
    for y in range(6): s.dot("body", "back", 3 + y % 2, y, "#e6e2da", True)                            # the braid
    s.fill("head", "#e07a34", SIDES, slice(1, 2), over=True, noise=6)
    return s


def foundry_nell():
    """Apprentice Nell: overalls that are too big, a soot-smudged face, goggles in a mop of ginger hair, and a cap with the ball on it."""
    s = person("foundry_nell", "#f0c8a8", "#d0702a", "#4f8a5a", long_hair=True)
    clothes(s, "#efe6cf", "#4d6f9f", "#6a4a30", skin="#f0c8a8", sleeves="#efe6cf")
    s.fill("body", "#4d6f9f", ("front",), slice(4, 12), slice(1, 7), True, 5)
    s.fill("body", "#4d6f9f", ("right", "left", "back"), slice(7, 12), over=True, noise=5)
    for x in (1, 6): s.fill("body", "#3d5a84", ("front", "back"), slice(0, 5), slice(x, x + 1), True, 3)
    s.dot("body", "front", 3, 6, "#e0b02c", True); s.dot("body", "front", 4, 6, "#c9c4b8", True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#3d5a84", SIDES, slice(7, 9), over=True, noise=5)
    for x, y in ((1, 6), (6, 5)): s.dot("head", "front", x, y, "#5a4a44")
    s.fill("head", "#b8322c", ("top",), over=True, noise=5)
    s.fill("head", "#b8322c", SIDES, slice(0, 2), over=True, noise=5)
    ball_badge(s, 3, 0, True, part="head")
    return s


def ark_pirate(n, skin, hair, eyes, main, **kw):
    """The sky pirates: a striped shirt under an open vest, a bandana, and flying goggles pushed up on it."""
    s = person(f"ark_pirate_{n}", skin, hair, eyes, **kw)
    clothes(s, "#ece6d8", "#4a4152", "#3a2a22", skin=skin)
    for y in range(0, 10, 2): s.fill("body", "#4d6f8f", SIDES, slice(y, y + 1), noise=4)
    for arm in ("arm_r", "arm_l"):
        for y in range(0, 7, 2): s.fill(arm, "#4d6f8f", SIDES, slice(y, y + 1), noise=4)
        s.fill(arm, skin, SIDES, slice(7, 12), noise=3)
    s.fill("body", "#5b4030", ("right", "left", "back"), slice(0, 9), over=True)                   # vest
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#5b4030", ("front",), slice(0, 9), cols, True)
    s.fill("body", main, SIDES, slice(9, 11), over=True)                                           # sash
    s.fill("head", main, ("top",), over=True)
    s.fill("head", main, SIDES, slice(0, 2), over=True)
    s.fill("head", main, ("back",), slice(2, 5), slice(3, 5), True)                                # its knot
    for x in (1, 2, 5, 6): s.dot("head", "front", x, 1, "#8fd0e0", True)
    for x in (0, 3, 4, 7): s.dot("head", "front", x, 1, "#7a5a34", True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#3a2a22", SIDES, slice(7, 9), over=True)
    return s


def ark_brine():
    """Boatswain Brine: a sea-green oilskin with brass buttons, a rope over the shoulder and a whistle."""
    s = person("ark_brine", "#8d5a3b", "#1f1814", "#2e2018", beard="#2a1d17")
    clothes(s, "#2f7f78", "#2b3a48", "#2a2220", gloves="#d9c08a")
    s.fill("body", "#2f7f78", SIDES, slice(0, 12), over=True)
    s.fill("body", "#256660", ("front",), slice(0, 12), slice(3, 5), True, 3)
    for y in (1, 4, 7): s.dot("body", "front", 2, y, "#d9a93f", True); s.dot("body", "front", 5, y, "#d9a93f", True)
    for i in range(8): s.dot("body", "front", i, i, "#cdb27a", True); s.dot("body", "back", 7 - i, i, "#cdb27a", True)
    s.dot("body", "front", 3, 3, "#f0d060", True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#2f7f78", ("right", "left", "back"), slice(0, 4), over=True)
    s.fill("head", "#e8c23a", ("top",), over=True)                                                 # a sou'wester
    s.fill("head", "#e8c23a", SIDES, slice(0, 2), over=True)
    s.fill("head", "#c9a22c", SIDES, slice(2, 3), over=True, noise=3)
    s.fill("head", "#e8c23a", ("back",), slice(3, 5), over=True)
    return s


def ark_flint():
    """Gunner Flint: a soot-stained leather apron, red hair, ear guards and burnt gloves."""
    s = person("ark_flint", "#f0c8a8", "#b0462c", "#3f6f5a", long_hair=True)
    clothes(s, "#8f3f34", "#3d3a45", "#2a2220", gloves="#3a3432")
    s.fill("body", "#6b4a30", ("front",), slice(1, 12), slice(1, 7), True, 8)
    for x in (1, 6): s.fill("body", "#4a3424", ("front", "back"), slice(0, 2), slice(x, x + 1), True, 3)
    s.fill("body", "#4a3424", SIDES, slice(8, 9), over=True, noise=3)
    for x, y in ((2, 4), (5, 6), (3, 10)): s.dot("body", "front", x, y, "#2a2220", True)           # soot
    for x in (2, 3): s.dot("body", "front", x, 7, "#d8332c" if x == 2 else "#f2f2ee", True)
    for leg in ("leg_r", "leg_l"): s.fill(leg, "#6b4a30", ("front",), slice(0, 5), over=True, noise=8)
    for arm in ("arm_r", "arm_l"): s.fill(arm, "#c98a3a", SIDES, slice(8, 9), over=True, noise=6)
    for side in ("right", "left"):
        s.fill("head", "#e0a030", (side,), slice(3, 6), slice(3, 6), True, 4)
        s.dot("head", side, 4, 4, "#5a4632", True)
    s.fill("head", "#5a4632", ("top",), cols=slice(3, 5), over=True)
    s.dot("head", "front", 6, 5, "#6a5a50"); s.dot("head", "front", 1, 6, "#6a5a50")
    return s


def ark_captain():
    """Captain Sable: a long black coat edged in gold, a crimson sash, a tricorne, and a patch over one eye."""
    s = person("ark_captain", "#c99570", "#1d1a22", "#d9a93f", long_hair=True)
    clothes(s, "#efe6d2", "#2b2730", "#17141a", gloves="#17141a", sleeves="#23202a")
    s.fill("body", "#23202a", ("right", "left", "back"), over=True)
    for cols in (slice(0, 2), slice(6, 8)): s.fill("body", "#23202a", ("front",), cols=cols, over=True)
    for x in (2, 5): s.fill("body", "#d9a93f", ("front",), slice(0, 12), slice(x, x + 1), True, 6)
    s.fill("body", "#9c2438", ("front",), slice(8, 10), slice(2, 6), True, 4)
    for leg in ("leg_r", "leg_l"):
        s.fill(leg, "#23202a", ("right", "left", "back"), slice(0, 8), over=True)
        s.fill(leg, "#d9a93f", ("right", "left", "back"), slice(7, 8), over=True, noise=6)
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#d9a93f", SIDES + ("top",), slice(0, 1), over=True, noise=8)
        s.fill(arm, "#9c2438", SIDES, slice(7, 9), over=True, noise=4)
        s.fill(arm, "#d9a93f", SIDES, slice(7, 8), over=True, noise=6)
    s.fill("head", "#1a171f", ("top",), over=True)
    s.fill("head", "#1a171f", SIDES, slice(0, 3), over=True)
    s.fill("head", "#d9a93f", SIDES, slice(2, 3), over=True, noise=6)
    ball_badge(s, 3, 0, True, part="head")
    for x, y in ((4, 3), (5, 4), (6, 4), (5, 3), (6, 3), (5, 5)): s.dot("head", "front", x, y, "#17141a", True)
    s.fill("body", "#1d1a22", ("back",), slice(0, 4), slice(2, 6), True, 6)                        # hair down the back
    return s


def ark_mate():
    """Marin, first mate: the Ark's own white and sky-blue uniform, worn thin, a captain's cap with the ball on it."""
    s = person("ark_mate", "#7a4a30", "#2a1d17", "#3f7fb0", long_hair=True)
    clothes(s, "#e9eef2", "#3b6fa0", "#5a4632", skin="#7a4a30")
    s.fill("body", "#3b6fa0", ("front",), slice(0, 3), slice(2, 6), noise=4)
    for x in (3, 4): s.dot("body", "front", x, 3, "#d8332c")
    s.fill("body", "#3b6fa0", ("back",), slice(0, 3), noise=4)
    for y in (5, 8): s.dot("body", "front", 4, y, "#d9a93f")
    s.dot("body", "front", 6, 8, "#a8adb0"); s.dot("body", "back", 2, 6, "#a8adb0")                # patched
    for arm in ("arm_r", "arm_l"):
        s.fill(arm, "#d9a93f", SIDES, slice(0, 1), over=True, noise=6)
        s.fill(arm, "#3b6fa0", SIDES, slice(7, 9), over=True, noise=4)
    cap(s, "#f2f2ee", peak="#26364a")
    return s


def everyone():
    tones = [("#e0ac86", "#5a3a22", "#4a6b8a"), ("#8d5a3b", "#1f1814", "#2e2018"), ("#c68e63", "#2a1d17", "#3d5a34"), ("#f0c8a8", "#b0562c", "#3f6f5a")]
    for n, t in enumerate(tones, 1): yield gate_guard(n, *t, long_hair=n in (2, 4))
    for n, t in enumerate((tones[2], tones[3], tones[1]), 1): yield gate_technician(n, *t, long_hair=n == 2, beard="#2a1d17" if n == 1 else None)
    yield gate_director()
    for n, t in enumerate(tones, 1): yield lab_guard(n, *t, long_hair=n in (1, 3))
    for n, t in enumerate((tones[1], tones[3], tones[2]), 1): yield lab_lieutenant(n, *t, long_hair=n == 2)
    yield lab_head()
    for n, t in enumerate((tones[1], tones[3], tones[2]), 1): yield moon_raider(n, *t, long_hair=n == 2)
    for n, t in enumerate((("#e0ac86", "#1f1814", "#7a3b2e"), ("#8d5a3b", "#7a2f3a", "#2e2018")), 1): yield moon_captain(n, *t, long_hair=n == 1, beard="#2a1712" if n == 2 else None)
    yield moon_guardian()
    yield moon_baker()
    yield moon_lamplighter()
    yield moon_child()
    yield cup_fighter(1, "#d9a57c", "#2b2220", "#5a3a22")
    yield cup_fighter(2, "#8a5a3c", "#1c1716", "#3a2618", long_hair=True)
    yield cup_fighter(3, "#efc6a4", "#b8702e", "#4a7a3a", beard="#a8642a")
    yield cup_duelist("cup_kell", "#e6b48e", "#e8c04a", "#3f7fb0", "#d8572a", "#f4f0e8", "#2b2a30")
    yield cup_duelist("cup_amara", "#7a4a30", "#1d1a22", "#6a4a2a", "#2f8f9a", "#e8d9a0", "#26313a", long_hair=True)
    yield cup_duelist("cup_rusk", "#c99570", "#8b8f98", "#59606c", "#5a2730", "#c9a24a", "#1f1c20", beard="#7c8088")
    yield cup_champion()
    yield cup_herald()
    yield ark_pirate(1, "#e0ac86", "#5a3a22", "#4a6b8a", "#b8322c")
    yield ark_pirate(2, "#8d5a3b", "#1f1814", "#2e2018", "#3f7f6a", long_hair=True)
    yield ark_pirate(3, "#f0c8a8", "#b0562c", "#3f6f5a", "#c98a2a", beard="#a0502a")
    yield ark_brine()
    yield ark_flint()
    yield ark_captain()
    yield ark_mate()
    yield rest_poacher(1, "#c99570", "#3a2a1e", "#5a4632", "#7a5a3a")
    yield rest_poacher(2, "#e0ac86", "#8f4a26", "#3f6f5a", "#5f6a42", long_hair=True)
    yield rest_poacher(3, "#7a4a30", "#17120f", "#2e2018", "#6b4048", beard="#1f1814")
    yield rest_thorne()
    yield rest_gall()
    yield rest_varga()
    yield rest_professor()
    yield foundry_smelter(1, "#c99570", "#3a2a1e", "#5a4632", "#8f8a7c")
    yield foundry_smelter(2, "#f0c8a8", "#8f4a26", "#3f6f8a", "#6f7f8f", long_hair=True)
    yield foundry_smelter(3, "#7a4a30", "#17120f", "#2e2018", "#9a5a3a", beard="#1f1814")
    yield foundry_bessa()
    yield foundry_tarn()
    yield foundry_pike()
    yield foundry_hild()
    yield foundry_nell()
    yield roost_guard(1, "#c99570", "#2b211b", "#6a4a2a")
    yield roost_guard(2, "#f0c8a8", "#c8702a", "#4f7f5a", long_hair=True)
    yield roost_guard(3, "#7a4a30", "#17120f", "#3a2418")
    yield roost_petra()
    yield roost_corin()
    yield roost_isolde()
    yield roost_solenne()
    yield roost_fenn()
    yield observatory_stargazer(1, "#e0ac86", "#3a2a20", "#4f6f8f")
    yield observatory_stargazer(2, "#8d5a3b", "#17120f", "#3a2418", long_hair=True)
    yield observatory_stargazer(3, "#f0d5c0", "#a9adb9", "#5a4632")
    yield observatory_lyra()
    yield observatory_castor()
    yield observatory_mira()
    yield observatory_altair()
    yield observatory_tycho()
    yield tree_scout(1, "#e0ac86", "#6e3f22", "#4f7f5a")
    yield tree_scout(2, "#8d5a3b", "#17120f", "#5a3a8a", long_hair=True)
    yield tree_scout(3, "#f0d5c0", "#c9a24a", "#4f6f8f")
    yield tree_hazel()
    yield tree_linden()
    yield tree_bramble()
    yield tree_yarrow()
    yield tree_clover()
    yield mirror_acolyte("light", 1, "#e0ac86", "#c9a24a", "#4f6f8f")
    yield mirror_acolyte("light", 2, "#8d5a3b", "#17120f", "#7a5a2f", long_hair=True)
    yield mirror_acolyte("dark", 1, "#d9a27c", "#2b2230", "#7a3f9a", long_hair=True)
    yield mirror_acolyte("dark", 2, "#6e4630", "#d9dde6", "#4f9a86")
    yield mirror_aviva()
    yield mirror_natan()
    yield mirror_hannah()
    yield mirror_otto()
    yield fair_clown(1, "#e8542c", "#f2c230", "#3f78d8", "#2f6fa8")
    yield fair_clown(2, "#3fae5a", "#8f4fd6", "#f2c230", "#3f7a4a")
    yield fair_clown(3, "#e056a0", "#3fa8c9", "#f4f4f0", "#7a3f9a")
    yield fair_milo()
    yield fair_roxy()
    yield fair_trixie()
    yield fair_barnaby()
    yield fair_penny()
    yield tide_wrecker(1, "#e6b48f", "#4a3020", "#3f6f8a", "#a8322c")
    yield tide_wrecker(2, "#7a4a30", "#1d1512", "#4a2f1c", "#3f7a6a", long_hair=True)
    yield tide_wrecker(3, "#d9a27c", "#8a8d92", "#5a6a72", "#c98a35", beard="#8a8d92")
    yield tide_gannet()
    yield tide_hollis()
    yield tide_dredge()
    yield tide_morwen()
    yield tide_cora()
    yield relic_hunter(1, "#e0b48f", "#5a3a22", "#4a6b8a", "#c0563a")
    yield relic_hunter(2, "#7d5236", "#1d1512", "#3f2a18", "#3f8a86", long_hair=True)
    yield relic_hunter(3, "#cf9b74", "#b98a45", "#4f7a4a", "#8a5fa0", beard="#b98a45")
    yield relic_brannoc()
    yield relic_tamsin()
    yield relic_hedda()
    yield relic_dagmar()
    yield relic_nesta()


def figure(px, back=False):
    """A flat picture of the figure from the front (or the back), both layers."""
    s = Skin("x"); s.px = px
    out = np.zeros((32, 16, 4))
    def put(part, x, y):
        for over in (False, True):
            f = s.face(part, "back" if back else "front", over); m = f[..., 3] > 0
            out[y:y + f.shape[0], x:x + f.shape[1]][m] = f[m]
    r, l = (12, 0) if back else (0, 12)
    put("head", 4, 0); put("body", 4, 8); put("arm_r", r, 8); put("arm_l", l, 8); put("leg_r", 8 if back else 4, 20); put("leg_l", 4 if back else 8, 20)
    return out


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    made = list(everyone())
    for old in OUT.glob("*.png"): old.unlink()
    for s in made: Image.fromarray(s.px.round().astype(np.uint8), "RGBA").save(OUT / f"{s.name}.png", optimize=True)
    print(len(made), "skins,", sum(p.stat().st_size for p in OUT.glob("*.png")), "bytes")
    if "--sheet" in sys.argv:
        half = (len(made) + 1) // 2
        sheet = np.zeros((2 * 2 * 34, half * 18, 4)); sheet[...] = [58, 62, 72, 255]
        for i, s in enumerate(made):
            for b in (0, 1):
                f, y, x = figure(s.px, b), (i // half) * 68 + b * 34 + 1, (i % half) * 18 + 1
                m = f[..., 3] > 0; sheet[y:y + 32, x:x + 16][m] = f[m]
        Image.fromarray(sheet.astype(np.uint8), "RGBA").resize((sheet.shape[1] * 9, sheet.shape[0] * 9), 0).save(sys.argv[sys.argv.index("--sheet") + 1])
