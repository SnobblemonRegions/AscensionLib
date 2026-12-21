"""A top-down picture of the expedition islands, to look at a design before the game does: `python tools/atlas_preview.py fire out.png`
(or water, grass, electric, ice, ghost, dragon, fairy, rock, poison, steel). Each island is one tile, shaded by height; a red dot is a place a wild Pokemon may stand, a white one a dock or a
point of interest. It reads the same builders the structures are written from, so it needs no game."""
import hashlib
import struct
import sys
import zlib

COLOURS = {
    'grass_block': (96, 150, 62), 'dirt': (120, 85, 58), 'dirt_path': (150, 125, 80), 'coarse_dirt': (110, 80, 55), 'podzol': (92, 64, 36),
    'moss_block': (80, 120, 50), 'mycelium': (110, 95, 110), 'water': (50, 90, 200), 'lava': (255, 120, 20), 'magma_block': (190, 70, 20),
    'blackstone': (44, 40, 48), 'basalt': (64, 64, 70), 'smooth_basalt': (70, 70, 76), 'polished_basalt': (86, 86, 92), 'netherrack': (110, 50, 50),
    'soul_soil': (80, 62, 50), 'soul_sand': (90, 72, 58), 'crimson_nylium': (150, 30, 50), 'warped_nylium': (30, 120, 120), 'obsidian': (20, 12, 36),
    'sand': (225, 210, 150), 'red_sand': (190, 105, 50), 'sandstone': (215, 200, 140), 'prismarine': (90, 160, 140),
    'prismarine_bricks': (100, 175, 155), 'dark_prismarine': (50, 100, 85), 'stone': (125, 125, 125), 'gravel': (130, 125, 125),
    'tuff': (88, 88, 82), 'deepslate': (60, 60, 66), 'andesite': (130, 130, 128), 'calcite': (225, 225, 220), 'amethyst_block': (140, 100, 200),
    'waxed_exposed_cut_copper': (190, 140, 110), 'waxed_cut_copper': (200, 110, 80), 'waxed_copper_block': (210, 105, 75),
    'waxed_weathered_cut_copper': (100, 150, 120), 'waxed_oxidized_cut_copper': (60, 170, 150), 'light_gray_wool': (170, 170, 170),
    'gray_wool': (110, 110, 110), 'white_wool': (240, 240, 240), 'raw_iron_block': (190, 150, 120), 'raw_copper_block': (180, 100, 70),
    'yellow_concrete': (240, 190, 20), 'glowstone': (250, 210, 110), 'yellow_stained_glass': (240, 210, 90),
    'snow_block': (240, 245, 250), 'packed_ice': (150, 190, 240), 'blue_ice': (90, 150, 230), 'stone_bricks': (130, 130, 130),
    'smooth_quartz': (235, 230, 225), 'quartz_block': (235, 230, 225), 'bone_block': (225, 220, 195), 'spruce_planks': (110, 80, 50),
    'light_blue_stained_glass': (140, 200, 250), 'iron_block': (210, 210, 210), 'tuff': (88, 88, 82),
    'barrier': None,
}
LEAVES = ('_leaves', '_wart_block', '_planks', '_log', '_stem')


def colour(block):
    name = block.split('[')[0]
    if name in COLOURS:
        return COLOURS[name]
    if name.endswith(LEAVES):
        return (40, 110, 40) if 'wart' not in name else (160, 30, 30)
    if name.endswith('coral_block'):
        return (220, 70, 140)
    h = hashlib.md5(name.encode()).digest()
    return (90 + h[0] % 120, 90 + h[1] % 120, 90 + h[2] % 120)


def top_down(w, spots=(), pois=(), docks=(), size=56):
    """RGB rows for one island: the highest solid-looking block in each column, darker the lower it lies."""
    half = size // 2
    heights = {}
    for (x, y, z), b in w.items():
        if b == 'barrier' or abs(x) > half or abs(z) > half:
            continue
        if (x, z) not in heights or y > heights[(x, z)][0]:
            heights[(x, z)] = (y, b)
    rows = []
    for z in range(-half, half):
        row = []
        for x in range(-half, half):
            if (x, z) not in heights:
                row.append((18, 18, 28))
                continue
            y, b = heights[(x, z)]
            r, g, bl = colour(b)
            k = max(0.45, min(1.25, 0.8 + y * 0.025))
            row.append((min(255, int(r * k)), min(255, int(g * k)), min(255, int(bl * k))))
        rows.append(row)
    for x, z in spots:
        if -half <= x < half and -half <= z < half:
            rows[z + half][x + half] = (255, 40, 40)
    for point in list(pois) + list(docks):
        x, z = point[0], point[-1]
        if -half <= x < half and -half <= z < half:
            rows[z + half][x + half] = (255, 255, 255)
    return rows


def png(path, rows, scale=6):
    height, width = len(rows), len(rows[0])
    raw = bytearray()
    for row in rows:
        line = bytearray()
        for px in row:
            line += bytes(px) * scale
        for _ in range(scale):
            raw += b'\x00' + line
    def chunk(kind, data):
        body = kind + data
        return struct.pack('>I', len(data)) + body + struct.pack('>I', zlib.crc32(body))
    data = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width * scale, height * scale, 8, 2, 0, 0, 0))
            + chunk(b'IDAT', zlib.compress(bytes(raw), 6)) + chunk(b'IEND', b''))
    open(path, 'wb').write(data)


def sheet(tiles, columns=5, gap=2):
    """Tiles side by side, in rows of {columns}."""
    size = len(tiles[0])
    rows = []
    for start in range(0, len(tiles), columns):
        group = tiles[start:start + columns]
        for y in range(size):
            line = []
            for tile in group:
                line += tile[y] + [(0, 0, 0)] * gap
            rows.append(line)
        rows += [[(0, 0, 0)] * len(rows[-1])] * gap
    return rows


if __name__ == '__main__':
    import importlib
    kind, out = sys.argv[1], sys.argv[2]
    module = importlib.import_module({'grass': 'atlas_grass', 'fire': 'atlas_fire', 'water': 'atlas_water', 'electric': 'atlas_electric', 'ice': 'atlas_ice', 'ghost': 'atlas_ghost', 'dragon': 'atlas_dragon', 'fairy': 'atlas_fairy', 'rock': 'atlas_rock', 'poison': 'atlas_poison', 'steel': 'atlas_steel'}[kind])
    tiles = []
    for build in module.PIECES:
        w = build()
        reach = module.walkable(build.__name__, w) if build.__name__ != 'camp' else ()
        tiles.append(top_down(w, spots=[(x, z) for x, y, z in module.wild_spots(w, reach)] if reach else (), pois=w.pois, docks=[module.DOCKS[i] for i in w.docks]))
        print(build.__name__, 'ok')
    png(out, sheet(tiles), 4)
