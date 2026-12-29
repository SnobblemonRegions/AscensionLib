"""How blocks meet on the charter islands. The game sets the structures down as they are written, without working out what joins what, so fences would
stand as loose posts: every island is joined here as it is written (atlas_grass.write)."""
WAYS = {'north': (0, -1), 'east': (1, 0), 'south': (0, 1), 'west': (-1, 0)}
ORDER = ('north', 'east', 'south', 'west')
# what has no full face for a fence to reach for
OPEN = {'short_grass', 'tall_grass', 'fern', 'poppy', 'dandelion', 'cornflower', 'oxeye_daisy', 'allium', 'azure_bluet', 'pink_tulip', 'red_tulip', 'orange_tulip',
        'white_tulip', 'dead_bush', 'brown_mushroom', 'red_mushroom', 'amethyst_cluster', 'cobweb', 'crimson_roots', 'warped_roots', 'crimson_fungus',
        'warped_fungus', 'blue_orchid', 'lily_of_the_valley', 'wither_rose', 'nether_sprouts', 'kelp', 'kelp_plant', 'seagrass', 'tall_seagrass', 'sea_pickle',
        'turtle_egg', 'water', 'lava', 'moss_carpet', 'pink_petals', 'lily_pad', 'soul_fire', 'fire', 'wheat', 'sunflower', 'pumpkin_stem', 'snow', 'torch',
        'soul_torch', 'wall_torch', 'soul_wall_torch', 'redstone_torch', 'lightning_rod', 'pointed_dripstone', 'campfire', 'soul_campfire', 'candle',
        'sugar_cane', 'cactus', 'flower_pot', 'spore_blossom', 'hanging_roots', 'glow_lichen', 'air', 'conduit', 'dragon_egg', 'light'}
PARTIAL = ('_slab', '_stairs', '_fence', '_fence_gate', '_wall', '_pane', '_carpet', 'lantern', 'chain', 'iron_bars', 'end_rod', '_banner', '_leaves', 'bamboo',
           'bell', 'barrier', 'dirt_path', 'pumpkin', 'melon', 'ladder', 'vine', 'vines', '_door', '_trapdoor', '_sign', '_head', '_skull', '_button', 'rail',
           '_pressure_plate', '_candle', '_bed', 'chest', 'anvil', 'cauldron', 'grindstone', 'lectern', 'brewing_stand', 'hopper', 'cake', '_bud', '_fan',
           '_coral', 'stonecutter', 'scaffolding', '_plant', 'tripwire_hook', 'dripleaf', 'dripleaf_stem', 'wire', 'azalea')
POSTS = ('_fence', '_wall', '_pane', 'iron_bars')


def turned(way, by):
    return ORDER[(ORDER.index(way) + by) % 4]


def name_of(block):
    return block.partition('[')[0]


def props(block):
    name, _, rest = block.partition('[')
    return name, dict(p.split('=') for p in rest.rstrip(']').split(',') if p)


def written(name, state):
    return name + ('[' + ','.join(f'{k}={v}' for k, v in sorted(state.items())) + ']' if state else '')


def join(w):
    """Fences, walls, panes and bars reach for what stands beside them, and stairs turn their corners, as they would had a player built them."""
    def whole(at, toward):
        """Does the block here show a full face to a neighbour that lies {toward} it?"""
        block = w.get(at)
        if block is None or name_of(block) in OPEN:
            return False
        name, state = props(block)
        if name.endswith('_stairs'):
            return state.get('facing', 'north') == toward
        return state.get('type') == 'double' or not name.endswith(PARTIAL)

    for at, block in list(w.items()):
        name, state = props(block)
        x, y, z = at
        if name.endswith(POSTS) and not any(way in state for way in WAYS):
            reach = {}
            for way, (dx, dz) in WAYS.items():
                there = (x + dx, y, z + dz)
                other = name_of(w.get(there, ''))
                if name.endswith('_fence'):
                    same = other.endswith('_fence') and ('nether' in other) == ('nether' in name)
                else:
                    same = other.endswith(('_wall', '_pane', 'iron_bars')) and not (other.endswith('_wall_banner'))
                reach[way] = same or whole(there, turned(way, 2))
            if name.endswith('_wall'):
                above = w.get((x, y + 1, z))
                roofed = above is not None and name_of(above) not in OPEN
                straight = (reach['north'] and reach['south'] and not reach['east'] and not reach['west']) \
                    or (reach['east'] and reach['west'] and not reach['north'] and not reach['south'])
                state.update({way: ('tall' if roofed and not name_of(above).endswith(('_fence', 'lantern', 'chain')) else 'low') if on else 'none'
                              for way, on in reach.items()})
                state['up'] = 'false' if straight and not roofed else 'true'
            else:
                state.update({way: 'true' if on else 'false' for way, on in reach.items()})
            w[at] = written(name, state)
        elif name.endswith('_stairs') and 'shape' not in state:
            def flight(way):
                """The facing of a stair of the same half that lies {way} from this one."""
                dx, dz = WAYS[way]
                other, theirs = props(w.get((x + dx, y, z + dz), ''))
                return theirs.get('facing', 'north') if other.endswith('_stairs') and theirs.get('half', 'bottom') == state.get('half', 'bottom') else None
            here = state.get('facing', 'north')
            ahead, behind = flight(here), flight(turned(here, 2))
            shape = 'straight'
            if ahead in (turned(here, 1), turned(here, 3)) and flight(turned(ahead, 2)) != here:
                shape = 'outer_left' if ahead == turned(here, 3) else 'outer_right'
            elif behind in (turned(here, 1), turned(here, 3)) and flight(behind) != here:
                shape = 'inner_left' if behind == turned(here, 3) else 'inner_right'
            state['shape'] = shape
            w[at] = written(name, state)
