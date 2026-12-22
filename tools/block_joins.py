"""Works out which sides of panes, bars, fences and walls join their neighbours, the way Minecraft 1.21.1 does.

World generation places a jigsaw piece exactly as its file says ("known shape"): it never asks a pane or a bar to look at its neighbours, so a plain
iron_bars stays a lone spike. The joins therefore have to be in the file. Piece.to_nbt applies this, and the previews draw the same result.
"""
DIRS = {"east": (1, 0), "north": (0, -1), "south": (0, 1), "west": (-1, 0)}
OPP = {"east": "west", "west": "east", "north": "south", "south": "north"}
# blocks without a full side; anything else counts as a whole cube
NOT_FULL = ("air", "water", "lava", "_stairs", "_slab", "_wall", "_fence", "_gate", "_pane", "iron_bars", "door", "chain", "lantern", "ladder", "vine", "lichen",
            "cobweb", "sign", "button", "lever", "lectern", "carpet", "candle", "_rod", "rail", "torch", "chest", "bed", "pot", "detector", "anvil", "hopper",
            "campfire", "cauldron", "composter", "brewing", "bell", "azalea", "fern", "grass", "bush", "roots", "flower", "mushroom", "dripstone", "dripleaf", "banner", "head",
            "skull", "enchanting", "stonecutter", "grindstone", "pressure_plate", "tripwire", "redstone_wire", "repeater", "comparator", "conduit", "cluster", "_bud", "egg",
            "light", "sapling", "petals", "blossom", "cake", "scaffolding", "bamboo", "sculk_vein", "sculk_sensor", "jigsaw", "structure_void", "petal", "snow", "coral")
WHOLE = ("sea_lantern", "redstone_lamp", "bedrock", "dripstone_block", "mushroom_block", "mushroom_stem", "snow_block", "coral_block", "grass_block", "glowstone", "shroomlight",
         "froglight", "stripped_bamboo", "bamboo_planks", "bamboo_mosaic", "bamboo_block")
NEVER = ("leaves", "barrier", "pumpkin", "jack_o_lantern", "melon", "shulker_box")          # full cubes that nothing joins


def split(state):
    name, _, rest = state.partition("[")
    return name.split(":", 1)[-1], dict(q.split("=") for q in rest[:-1].split(",")) if rest else {}


def kind(name):
    if name == "iron_bars" or name.endswith("_pane"): return "pane"
    if name.endswith("_fence"): return "fence"
    if name.endswith("_wall"): return "wall"
    return None


def full_side(state, side):
    """Whether this block shows a whole square face on that side."""
    name, props = split(state)
    if any(k in name for k in NEVER): return False
    if name.endswith("_stairs"): return props.get("facing") == side and props.get("shape", "straight") == "straight"
    if name.endswith("_slab"): return props.get("type") == "double"
    if name in WHOLE or any(name.endswith(k) for k in WHOLE): return True
    return not any(k in name for k in NOT_FULL)


def joins(own, state, d):
    """Whether a block of kind `own` joins the neighbour `state` that lies in direction d."""
    if state is None: return False
    name, props = split(state)
    other = kind(name)
    if own in ("pane", "wall") and other in ("pane", "wall"): return True
    if own == "fence" and other == "fence": return True
    if name.endswith("_fence_gate") and own in ("fence", "wall"):
        across = props.get("facing") in ("north", "south")
        return across == (d in ("east", "west"))
    return full_side(state, OPP[d])


def joined(cells):
    """{position: state} for every cell whose state changes once its joins are worked out. `cells` maps position to state."""
    out = {}
    for (x, y, z), state in sorted(cells.items(), key=lambda c: -c[0][1]):        # from the top down: a wall looks at what stands on it
        name, props = split(state)
        own = kind(name)
        if not own: continue
        new = dict(props)
        new.setdefault("waterlogged", "false")
        links = {d: joins(own, cells.get((x + ax, y, z + az)), d) for d, (ax, az) in DIRS.items()}
        if own != "wall":
            for d in DIRS: new[d] = "true" if links[d] else "false"
        else:
            above = out.get((x, y + 1, z), cells.get((x, y + 1, z), "minecraft:air"))
            up_name, up = split(above)
            lid = full_side(above, "north") and full_side(above, "east") or up_name.endswith("_stairs") and up.get("half") == "bottom" or up_name.endswith("_slab") and up.get("type") == "bottom"
            for d in DIRS:
                covered = lid or up_name.endswith("_wall") and up.get(d, "none") != "none"
                new[d] = "none" if not links[d] else "tall" if covered else "low"
            n, s, e, w = (new[d] for d in ("north", "south", "east", "west"))
            if up_name.endswith("_wall") and up.get("up") == "true": post = True
            elif (n, s, e, w) == ("none",) * 4 or (n == "none") != (s == "none") or (e == "none") != (w == "none"): post = True
            elif n == s == "tall" or e == w == "tall": post = False
            else: post = lid or up_name in ("lantern", "soul_lantern", "chain") or up_name.endswith(("torch", "sign", "_fence", "_pane", "iron_bars"))
            new["up"] = "true" if post else "false"
        result = "minecraft:" + name + "[" + ",".join(f"{k}={v}" for k, v in sorted(new.items())) + "]"
        if result != state: out[(x, y, z)] = result
    return out
