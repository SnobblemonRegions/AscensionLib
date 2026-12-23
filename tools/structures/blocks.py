"""What a block looks like to the previewer: which vanilla texture each face uses, its silhouette on a 4x4x4 grid, whether it is opaque, how much light it gives.

Textures come from the vanilla client jar (read locally for previews, never copied into the repo; set MC_CLIENT_JAR to point elsewhere).
"""
import os
import zipfile

import numpy as np
from PIL import Image

import vox
from vox import split_state

JAR = os.environ.get('MC_CLIENT_JAR', 'L:/cacheCodex/neoformruntime/artifacts/minecraft_1.21.1_client.jar')
FACES = ['east', 'west', 'up', 'down', 'south', 'north']       # +x -x +y -y +z -z
_zip = None
_tex_cache = {}
GRASS = (0.57, 0.74, 0.35)
FOLIAGE = (0.47, 0.75, 0.34)


def texture(name):
    """A 16x16 RGBA array of block/<name>.png (an animated sheet gives its first frame), or None."""
    global _zip
    if name in _tex_cache:
        return _tex_cache[name]
    if _zip is None:
        _zip = zipfile.ZipFile(JAR)
    path = f'assets/minecraft/textures/block/{name}.png'
    arr = None
    if path in _zip.namelist():
        with _zip.open(path) as f:
            img = Image.open(f).convert('RGBA')
        arr = np.array(img.crop((0, 0, img.width, img.width)).resize((16, 16), Image.NEAREST))
    _tex_cache[name] = arr
    return arr


WOODS = ('oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'mangrove', 'cherry', 'bamboo', 'crimson', 'warped')
PLURAL = {'stone_brick': 'stone_bricks', 'mossy_stone_brick': 'mossy_stone_bricks', 'brick': 'bricks', 'nether_brick': 'nether_bricks',
          'red_nether_brick': 'red_nether_bricks', 'end_stone_brick': 'end_stone_bricks', 'polished_blackstone_brick': 'polished_blackstone_bricks',
          'deepslate_tile': 'deepslate_tiles', 'deepslate_brick': 'deepslate_bricks', 'tuff_brick': 'tuff_bricks', 'mud_brick': 'mud_bricks',
          'smooth_quartz': 'quartz_block_bottom', 'quartz': 'quartz_block_side', 'smooth_sandstone': 'sandstone_top',
          'smooth_red_sandstone': 'red_sandstone_top', 'purpur': 'purpur_block', 'prismarine_brick': 'prismarine_bricks',
          'cracked_stone_brick': 'cracked_stone_bricks'}


def _specials():
    def six(up, down, side, front=None):
        d = {'up': up, 'down': down, 'side': side}
        if front:
            d['front'] = front
        return d
    return {
        'grass_block': six('grass_block_top', 'dirt', 'grass_block_side'),
        'quartz_block': six('quartz_block_top', 'quartz_block_bottom', 'quartz_block_side'),
        'chiseled_quartz_block': six('chiseled_quartz_block_top', 'chiseled_quartz_block_top', 'chiseled_quartz_block'),
        'quartz_pillar': six('quartz_pillar_top', 'quartz_pillar_top', 'quartz_pillar'),
        'bookshelf': six('oak_planks', 'oak_planks', 'bookshelf'),
        'chiseled_bookshelf': six('chiseled_bookshelf_top', 'chiseled_bookshelf_top', 'chiseled_bookshelf_side', 'chiseled_bookshelf_occupied'),
        'cartography_table': six('cartography_table_top', 'dark_oak_planks', 'cartography_table_side3', 'cartography_table_side1'),
        'smithing_table': six('smithing_table_top', 'smithing_table_bottom', 'smithing_table_side', 'smithing_table_front'),
        'fletching_table': six('fletching_table_top', 'birch_planks', 'fletching_table_side', 'fletching_table_front'),
        'crafting_table': six('crafting_table_top', 'oak_planks', 'crafting_table_side', 'crafting_table_front'),
        'loom': six('loom_top', 'loom_bottom', 'loom_side', 'loom_front'),
        'lectern': six('lectern_top', 'lectern_base', 'lectern_sides', 'lectern_front'),
        'barrel': six('barrel_top', 'barrel_bottom', 'barrel_side'),
        'composter': six('composter_top', 'composter_bottom', 'composter_side'),
        'stonecutter': six('stonecutter_top', 'stonecutter_bottom', 'stonecutter_side'),
        'lodestone': six('lodestone_top', 'lodestone_top', 'lodestone_side'),
        'hay_block': six('hay_block_top', 'hay_block_top', 'hay_block_side'),
        'sandstone': six('sandstone_top', 'sandstone_bottom', 'sandstone'),
        'chiseled_sandstone': six('sandstone_top', 'sandstone_top', 'chiseled_sandstone'),
        'cut_sandstone': six('sandstone_top', 'sandstone_top', 'cut_sandstone'),
        'smooth_sandstone': six('sandstone_top', 'sandstone_top', 'sandstone_top'),
        'enchanting_table': six('enchanting_table_top', 'enchanting_table_bottom', 'enchanting_table_side'),
        'jukebox': six('jukebox_top', 'jukebox_side', 'jukebox_side'),
        'furnace': six('furnace_top', 'furnace_top', 'furnace_side', 'furnace_front'),
        'dirt_path': six('dirt_path_top', 'dirt', 'dirt_path_side'),
        'podzol': six('podzol_top', 'dirt', 'podzol_side'),
        'ochre_froglight': six('ochre_froglight_top', 'ochre_froglight_top', 'ochre_froglight_side'),
        'pearlescent_froglight': six('pearlescent_froglight_top', 'pearlescent_froglight_top', 'pearlescent_froglight_side'),
        'verdant_froglight': six('verdant_froglight_top', 'verdant_froglight_top', 'verdant_froglight_side'),
        'target': six('target_top', 'target_top', 'target_side'),
        'dried_kelp_block': six('dried_kelp_top', 'dried_kelp_bottom', 'dried_kelp_side'),
        'bone_block': six('bone_block_top', 'bone_block_top', 'bone_block_side'),
    }


SPECIAL = _specials()
ALL = {'bell': 'bell_side', 'copper_bulb': 'copper_bulb', 'water': 'water_still', 'chain': 'chain', 'amethyst_cluster': 'amethyst_cluster',
       'large_amethyst_bud': 'large_amethyst_bud', 'medium_amethyst_bud': 'medium_amethyst_bud', 'small_amethyst_bud': 'small_amethyst_bud'}
SUFFIXES = ('_stairs', '_slab', '_wall', '_fence_gate', '_fence', '_button', '_pressure_plate')
LEAF_TINT = {'spruce_leaves': (0.38, 0.60, 0.38), 'birch_leaves': (0.50, 0.65, 0.33), 'cherry_leaves': None, 'azalea_leaves': None,
             'flowering_azalea_leaves': None}
EMIT = {'lantern': 15, 'sea_lantern': 15, 'glowstone': 15, 'end_rod': 14, 'shroomlight': 15, 'torch': 14, 'wall_torch': 14, 'soul_torch': 10, 'soul_lantern': 10,
        'jack_o_lantern': 15, 'lava': 15, 'campfire': 15, 'ochre_froglight': 15, 'verdant_froglight': 15, 'pearlescent_froglight': 15, 'magma_block': 3,
        'amethyst_cluster': 5, 'enchanting_table': 7, 'fire': 15}


def emit_level(state):
    name, props = split_state(state)
    short = name.split(':')[-1].replace('waxed_', '')
    if short == 'light':
        return int(props.get('level', '15'))
    if short.startswith('cave_vines'):
        return 14 if props.get('berries') == 'true' else 0
    if short == 'glow_lichen':
        return 7
    if short == 'beacon':
        return 15
    if short.endswith('copper_bulb'):
        aged = {'exposed': 12, 'weathered': 8, 'oxidized': 4}.get(short.split('_')[0], 15)
        return aged if props.get('lit', 'false') == 'true' else 0
    if short.endswith('candle'):
        return 3 * int(props.get('candles', '1')) if props.get('lit', 'false') == 'true' else 0
    if short == 'campfire' and props.get('lit', 'true') == 'false':
        return 0
    return EMIT.get(short, 0)


def _resolve(base):
    cands = ([PLURAL[base]] if base in PLURAL else []) + [base, base + '_planks', base + '_block', base + 's']
    for c in cands:
        if texture(c) is not None:
            return c
    return None


def block_textures(state):
    """{face: (texture name, tint or 'GRASS_SIDE' or None, rotate)} for a block-state string."""
    name, props = split_state(state)
    short = name.split(':')[-1]
    if short.startswith('waxed_'):
        short = short[6:]
    plain = lambda t, tint=None: {f: (t, tint, False) for f in FACES}
    if short.endswith('copper_bulb') and props.get('lit') == 'true':
        return plain(short + '_lit')
    front = props.get('facing')
    if short == 'water':
        return plain('water_still', (0.25, 0.46, 0.89))
    if short == 'bamboo':
        return plain('bamboo_stalk')
    if short.startswith('cave_vines'):
        return plain(short + '_lit' if props.get('berries') == 'true' else short)
    if short.endswith('_hanging_sign'):
        wood = short[:-len('_hanging_sign')]
        return plain('stripped_' + wood + ('_stem' if wood in ('warped', 'crimson') else '_log'))
    if short == 'lily_pad':
        return plain(short, FOLIAGE)
    if short in ALL:
        return plain(ALL[short])
    if short in ('short_grass', 'fern', 'tall_grass', 'large_fern'):
        t = {'tall_grass': 'tall_grass_bottom', 'large_fern': 'large_fern_bottom'}.get(short, short)
        return plain(t, GRASS)
    if short in ('moss_carpet',):
        return plain('moss_block')
    if short.endswith('_carpet') and short != 'moss_carpet':
        return plain(short[:-7] + '_wool')
    if short in ('azalea', 'flowering_azalea'):
        return plain(short + '_side')
    if short in ('water_cauldron', 'cauldron'):
        return plain('cauldron_side')
    if short.endswith('_stained_glass_pane'):
        return plain(short[:-5])
    if short in SPECIAL:
        sp = SPECIAL[short]
        out = {}
        for f in FACES:
            t = sp['up'] if f == 'up' else sp['down'] if f == 'down' else sp['side']
            if 'front' in sp and f == front:
                t = sp['front']
            tint = GRASS if short == 'grass_block' and f == 'up' else 'GRASS_SIDE' if short == 'grass_block' and f not in ('up', 'down') else None
            out[f] = (t, tint, False)
        return out
    if short.endswith('_leaves'):
        return plain(short, LEAF_TINT.get(short, FOLIAGE))
    stem = short
    for suf in SUFFIXES:
        if stem.endswith(suf):
            stem = stem[:-len(suf)]
            break
    if stem != short:
        if stem in SPECIAL:
            return block_textures('minecraft:' + stem)
        t = stem + '_planks' if stem in WOODS else (_resolve(stem) or 'stone')
        return plain(t)
    if short.endswith(('_log', '_wood', '_stem', '_hyphae')) or short == 'bamboo_block' or short == 'stripped_bamboo_block':
        side = short
        if short.endswith('_wood'):
            side = short[:-5] + '_log'
        if short.endswith('_hyphae'):
            side = short[:-7] + '_stem'
        top = side + '_top' if texture(side + '_top') is not None else side
        axis = props.get('axis', 'y')
        ends = {'y': ('up', 'down'), 'x': ('east', 'west'), 'z': ('south', 'north')}[axis]
        out = {}
        for f in FACES:
            is_end = f in ends
            rot = (not is_end) and ((axis == 'x' and f in ('up', 'down', 'south', 'north')) or (axis == 'z' and f in ('east', 'west')))
            out[f] = (top if is_end else side, None, rot)
        return out
    if short.endswith('_door'):
        return plain(short + '_bottom' if texture(short + '_bottom') is not None else short)
    t = _resolve(short) or ('stone' if texture(short) is None else short)
    out = {}
    for f in FACES:
        tt = t
        if f == 'up' and texture(t + '_top') is not None:
            tt = t + '_top'
        elif f == 'down' and texture(t + '_bottom') is not None:
            tt = t + '_bottom'
        elif f == 'down' and texture(t + '_top') is not None:
            tt = t + '_top'
        out[f] = (tt, None, False)
    return out


# ---- silhouettes on a 4x4x4 grid, indexed [x, y, z], z=0 is north ---------------------------------------------------------------------------------

def _box(m, x0, x1, y0, y1, z0, z1):
    m[x0:x1, y0:y1, z0:z1] = True


def _side_plane(m, side, thick=1):
    """A thin plane against one side of the cell."""
    {'north': lambda: _box(m, 0, 4, 0, 4, 0, thick), 'south': lambda: _box(m, 0, 4, 0, 4, 4 - thick, 4),
     'east': lambda: _box(m, 4 - thick, 4, 0, 4, 0, 4), 'west': lambda: _box(m, 0, thick, 0, 4, 0, 4)}[side]()


PLANTS = {'short_grass', 'tall_grass', 'fern', 'large_fern', 'dandelion', 'poppy', 'cornflower', 'allium', 'azure_bluet', 'lily_of_the_valley', 'peony', 'lilac',
          'rose_bush', 'oxeye_daisy', 'blue_orchid', 'red_tulip', 'pink_tulip', 'white_tulip', 'orange_tulip', 'sunflower', 'torchflower', 'sweet_berry_bush',
          'dead_bush', 'oak_sapling', 'cherry_sapling', 'spruce_sapling', 'bamboo_sapling', 'pitcher_plant', 'wither_rose'}


def shape_mask(state):
    name, props = split_state(state)
    short = name.split(':')[-1]
    m = np.zeros((4, 4, 4), bool)
    if short in ('air', 'cave_air', 'void_air', 'structure_void', 'light', 'barrier'):
        return m
    if short.endswith('_stairs'):
        facing, half, shape = props.get('facing', 'north'), props.get('half', 'bottom'), props.get('shape', 'straight')
        low, high = (slice(0, 2), slice(2, 4)) if half == 'bottom' else (slice(2, 4), slice(0, 2))
        m[:, low, :] = True
        f, lft = vox.DIRV[facing], vox.DIRV[vox.LEFT_OF[facing]]
        quads = {'straight': [(1, 1), (1, -1)], 'outer_left': [(1, 1)], 'outer_right': [(1, -1)],
                 'inner_left': [(1, 1), (1, -1), (-1, 1)], 'inner_right': [(1, 1), (1, -1), (-1, -1)]}[shape]
        for a, b in quads:
            vx, vz = a * f[0] + b * lft[0], a * f[1] + b * lft[1]
            m[slice(2, 4) if vx > 0 else slice(0, 2), high, slice(2, 4) if vz > 0 else slice(0, 2)] = True
        return m
    if short.endswith('_slab'):
        t = props.get('type', 'bottom')
        if t == 'double':
            m[:] = True
        elif t == 'bottom':
            m[:, :2, :] = True
        else:
            m[:, 2:, :] = True
        return m
    if short.endswith('_wall'):
        _box(m, 1, 3, 0, 4 if props.get('up', 'true') == 'true' else 3, 1, 3)
        for d in ('north', 'south', 'east', 'west'):
            v = props.get(d, 'none')
            if v != 'none':
                h = 4 if v == 'tall' else 3
                {'north': (1, 3, 0, 2), 'south': (1, 3, 2, 4), 'east': (2, 4, 1, 3), 'west': (0, 2, 1, 3)}
                x0, x1, z0, z1 = {'north': (1, 3, 0, 2), 'south': (1, 3, 2, 4), 'east': (2, 4, 1, 3), 'west': (0, 2, 1, 3)}[d]
                _box(m, x0, x1, 0, h, z0, z1)
        return m
    if short.endswith('_fence') or short.endswith('_pane') or short == 'iron_bars':
        fence = short.endswith('_fence')
        w0, w1 = (1, 3) if fence else (1, 2)
        _box(m, w0, w1, 0, 4, w0, w1)
        y0, y1 = (1, 3) if fence else (0, 4)
        for d in ('north', 'south', 'east', 'west'):
            if props.get(d) == 'true':
                x0, x1, z0, z1 = {'north': (w0, w1, 0, w1), 'south': (w0, w1, w0, 4), 'east': (w0, 4, w0, w1), 'west': (0, w1, w0, w1)}[d]
                _box(m, x0, x1, y0, y1, z0, z1)
        return m
    if short.endswith('_fence_gate'):
        if props.get('facing', 'north') in ('north', 'south'):
            _box(m, 0, 4, 1, 4, 1, 2)
        else:
            _box(m, 1, 2, 1, 4, 0, 4)
        return m
    if short.endswith('_trapdoor'):
        half, op, facing = props.get('half', 'bottom'), props.get('open', 'false') == 'true', props.get('facing', 'north')
        if not op:
            m[:, 0 if half == 'bottom' else 3, :] = True
        else:
            _side_plane(m, vox.OPP[facing])               # the game's model: the panel stands on the side opposite the facing
        return m
    if short.endswith('_door'):
        facing, op, hinge = props.get('facing', 'north'), props.get('open', 'false') == 'true', props.get('hinge', 'left')
        side = facing if not op else (vox.LEFT_OF[facing] if hinge == 'right' else vox.RIGHT_OF[facing])
        _side_plane(m, vox.OPP[side])
        return m
    if short.endswith('_carpet') or short in ('moss_carpet', 'pink_petals'):
        m[:, 0, :] = True
        return m
    if short.endswith('pressure_plate'):
        m[1:3, 0, 1:3] = True
        return m
    if short.endswith('_button'):
        face = props.get('face', 'wall')
        if face == 'floor':
            _box(m, 1, 3, 0, 1, 1, 3)
        elif face == 'ceiling':
            _box(m, 1, 3, 3, 4, 1, 3)
        else:
            _side_plane(m, vox.OPP[props.get('facing', 'north')])
            keep = np.zeros_like(m)
            keep[1:3, 1:3, :] = m[1:3, 1:3, :]
            m = keep
        return m
    if short in ('lantern', 'soul_lantern'):
        if props.get('hanging', 'false') == 'true':
            _box(m, 1, 3, 1, 3, 1, 3)
            m[1, 3, 1] = True
        else:
            _box(m, 1, 3, 0, 2, 1, 3)
        return m
    if short in ('torch', 'soul_torch', 'redstone_torch'):
        _box(m, 1, 2, 0, 3, 1, 2)
        return m
    if short in ('wall_torch', 'soul_wall_torch'):
        off = {'north': (1, 2, 2, 3), 'south': (1, 2, 1, 2), 'east': (1, 2, 1, 2), 'west': (2, 3, 1, 2)}[props.get('facing', 'north')]
        _box(m, off[0], off[1], 1, 3, off[2], off[3])
        return m
    if short in ('end_rod', 'lightning_rod', 'chain'):
        ax = props.get('facing', 'up') if short != 'chain' else props.get('axis', 'y')
        if ax in ('up', 'down', 'y'):
            _box(m, 1, 2, 0, 4, 1, 2)
        elif ax in ('east', 'west', 'x'):
            _box(m, 0, 4, 1, 2, 1, 2)
        else:
            _box(m, 1, 2, 1, 2, 0, 4)
        return m
    if short.endswith('candle'):
        _box(m, 1, 2, 0, 2, 1, 2)
        if int(props.get('candles', '1')) > 1:
            _box(m, 2, 3, 0, 1, 2, 3)
        return m
    if short == 'flower_pot' or short.startswith('potted_'):
        _box(m, 1, 3, 0, 2, 1, 3)
        return m
    if short in PLANTS:
        for i in range(4):
            m[i, :, i] = True
            m[i, :, 3 - i] = True
        return m
    if short == 'bamboo':
        _box(m, 1, 2, 0, 4, 1, 2)
        return m
    if short == 'glow_lichen':
        for d in ('north', 'south', 'east', 'west'):
            if props.get(d) == 'true':
                _side_plane(m, d)
        return m
    if short == 'spore_blossom':
        m[:, 3, :] = True
        return m
    if short in ('cave_vines', 'cave_vines_plant'):
        for i in range(4):
            m[i, :, i] = True
        return m
    if short == 'lily_pad':
        m[:, 0, :] = True
        return m
    if short == 'vine':
        for d in ('north', 'south', 'east', 'west'):
            if props.get(d) == 'true':
                _side_plane(m, d)
        if props.get('up') == 'true':
            m[:, 3, :] = True
        return m
    if short.endswith('_sign') or short.endswith('_hanging_sign'):
        if 'wall' in short:
            _side_plane(m, vox.OPP[props.get('facing', 'north')])
            m[:, [0, 3], :] = False
        else:
            _box(m, 1, 3, 2, 4, 1, 2)
            m[1, 0:2, 1] = True
        return m
    if short.endswith('_banner'):
        if 'wall' in short:
            _side_plane(m, vox.OPP[props.get('facing', 'north')])
        else:
            _box(m, 1, 3, 1, 4, 1, 2)
            m[1, 0, 1] = True
        return m
    if short == 'ladder':
        _side_plane(m, vox.OPP[props.get('facing', 'north')])
        return m
    if short == 'lectern':
        _box(m, 1, 3, 0, 2, 1, 3)
        _box(m, 0, 4, 2, 3, 0, 4)
        return m
    if short == 'bell':
        _box(m, 1, 3, 1, 3, 1, 3)
        return m
    if short == 'enchanting_table':
        m[:, :3, :] = True
        return m
    if short in ('chest', 'ender_chest', 'trapped_chest'):
        _box(m, 0, 4, 0, 3, 0, 4)
        return m
    if short == 'brewing_stand':
        _box(m, 1, 3, 0, 4, 1, 3)
        return m
    if short in ('cauldron', 'water_cauldron'):
        m[:] = True
        m[1:3, 3, 1:3] = False
        return m
    if short.endswith('_bed'):
        _box(m, 0, 4, 0, 2, 0, 4)
        return m
    if short.endswith(('_head', '_skull')):
        _box(m, 1, 3, 0, 2, 1, 3)
        return m
    if short == 'campfire':
        m[:, :2, :] = True
        return m
    if short in ('grindstone', 'anvil'):
        _box(m, 0, 4, 0, 4, 1, 3)
        return m
    if short in ('dirt_path', 'farmland'):
        m[:, :3, :] = True
        return m
    if short.endswith('_bud') or short == 'amethyst_cluster':
        _box(m, 1, 3, 0, 3, 1, 3)
        return m
    m[:] = True
    return m


TRANSPARENT = ('azalea', 'glow_lichen', 'cave_vines', 'spore', 'lily', 'glass', 'leaves', 'ice', '_pane', 'iron_bars', 'lantern', 'torch', 'candle', 'end_rod', 'chain', 'grass', 'fern', 'flower', 'door', 'trapdoor',
               'sapling', 'tulip', 'allium', 'bluet', 'cornflower', 'dandelion', 'poppy', 'peony', 'lilac', 'rose_bush', 'sign', 'banner', 'ladder', 'vine',
               'bamboo', 'carpet', 'rod', 'petals', 'bell', 'fence', 'wall', 'slab', 'stairs', 'button', 'plate', 'bud', 'cauldron', 'brewing', 'light', 'air',
               'pot', 'scaffolding', 'daisy', 'orchid', 'sunflower', 'pitcher', 'berry_bush', 'lectern', 'head', 'skull', 'bed', 'chest', 'campfire', 'anvil',
               'grindstone', 'enchanting_table', 'water', 'barrier', 'dead_bush', 'fire', 'amethyst_cluster')


def opaque(state):
    short = state.split(':')[-1].split('[')[0]
    return not any(t in short for t in TRANSPARENT)
