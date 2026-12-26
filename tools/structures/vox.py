"""A voxel builder for vanilla structure templates (.nbt) with 1.21.1 block states.

Coordinates are (x, y, z), y up; the template's origin is its min corner. A cell is unset (the template leaves that block alone), air (it clears it) or a
block-state string such as 'minecraft:oak_stairs[facing=north,half=bottom]'. Fences, walls, panes and bars get their connections from their neighbours.
"""
import math
import re

import numpy as np

import nbt

DATA_VERSION = 3955                                           # Minecraft 1.21.1
AIR = 'minecraft:air'
NORTH, EAST, SOUTH, WEST = 'north', 'east', 'south', 'west'
DIRV = {NORTH: (0, -1), EAST: (1, 0), SOUTH: (0, 1), WEST: (-1, 0)}
OPP = {NORTH: SOUTH, SOUTH: NORTH, EAST: WEST, WEST: EAST, 'up': 'down', 'down': 'up'}
LEFT_OF = {NORTH: WEST, WEST: SOUTH, SOUTH: EAST, EAST: NORTH}
RIGHT_OF = {v: k for k, v in LEFT_OF.items()}


def mc(name, **props):
    """'minecraft:name[a=b,...]' (a namespaced name is kept as it is)."""
    if ':' not in name:
        name = 'minecraft:' + name
    if props:
        return name + '[' + ','.join(f'{k}={str(v).lower() if isinstance(v, bool) else v}' for k, v in sorted(props.items())) + ']'
    return name


def split_state(state):
    m = re.fullmatch(r'([^\[]+)(?:\[(.*)\])?', state)
    props = {}
    if m.group(2):
        for kv in m.group(2).split(','):
            k, v = kv.split('=')
            props[k] = v
    return m.group(1), props


def stairs(material, facing, half='bottom', shape='straight', waterlogged=False):
    return mc(material + '_stairs', facing=facing, half=half, shape=shape, waterlogged=waterlogged)


def slab(material, kind='bottom'):
    return mc(material + '_slab', type=kind, waterlogged=False)


def log(material, axis='y'):
    return mc(material, axis=axis)


class Voxels:
    def __init__(self, sx, sy, sz):
        self.size = (sx, sy, sz)
        self.grid = np.full((sx, sy, sz), -1, np.int32)
        self.palette = [AIR]
        self.index = {AIR: 0}
        self.nbts = {}                                          # (x, y, z) -> block entity data
        self.stations = []                                      # {'kind', 'pos': (x, y, z), 'facing'}
        self.props = []                                         # {'kind', 'pos': (x, y, z), 'facing'}: model entities, not blocks
        self.rite = None                                        # the Wishing Shrine's offering stones and show positions (station/ShrineRite)

    # ---- cells -------------------------------------------------------------------------------------------------------------------------------

    def _id(self, state):
        if state is None:
            return -1
        if state == 'air':
            state = AIR
        if ':' not in state:
            state = 'minecraft:' + state
        i = self.index.get(state)
        if i is None:
            i = self.index[state] = len(self.palette)
            self.palette.append(state)
        return i

    def inside(self, x, y, z):
        return 0 <= x < self.size[0] and 0 <= y < self.size[1] and 0 <= z < self.size[2]

    def set(self, x, y, z, state, nbt_data=None):
        if not self.inside(x, y, z):
            raise IndexError(f'({x},{y},{z}) is outside {self.size}')
        self.grid[x, y, z] = self._id(state)
        if nbt_data:
            self.nbts[(x, y, z)] = nbt_data
        else:
            self.nbts.pop((x, y, z), None)

    def get(self, x, y, z):
        if not self.inside(x, y, z):
            return None
        i = self.grid[x, y, z]
        return None if i < 0 else self.palette[i]

    def fill(self, x1, y1, z1, x2, y2, z2, state):
        x1, x2 = sorted((x1, x2)); y1, y2 = sorted((y1, y2)); z1, z2 = sorted((z1, z2))
        for a in (x1, y1, z1):
            assert a >= 0, (x1, y1, z1)
        self.grid[x1:x2 + 1, y1:y2 + 1, z1:z2 + 1] = self._id(state)

    def hollow(self, x1, y1, z1, x2, y2, z2, state, inner=AIR):
        self.fill(x1, y1, z1, x2, y2, z2, state)
        if inner is not None:
            self.fill(x1 + 1, y1 + 1, z1 + 1, x2 - 1, y2 - 1, z2 - 1, inner)

    def where(self, mask, state):
        self.grid[mask] = self._id(state)

    def line(self, p, q, state):
        n = int(max(abs(q[i] - p[i]) for i in range(3)))
        for t in range(n + 1):
            f = t / n if n else 0
            self.set(*(round(p[i] + (q[i] - p[i]) * f) for i in range(3)), state)

    def disc(self, cx, cz, r, y, state, hollow=False, r2=None):
        for x in range(math.floor(cx - r), math.ceil(cx + r) + 1):
            for z in range(math.floor(cz - r), math.ceil(cz + r) + 1):
                d = math.hypot(x - cx, z - cz)
                if d <= r and (r2 is None or d >= r2) and self.inside(x, y, z):
                    self.set(x, y, z, state)

    def solid(self, x, y, z):
        s = self.get(x, y, z)
        return s is not None and s != AIR

    def is_set(self, x, y, z):
        return self.inside(x, y, z) and self.grid[x, y, z] >= 0

    # ---- editing in bulk ---------------------------------------------------------------------------------------------------------------------

    def sdf(self, fn, state, box):
        """Fill every cell (x, y, z) in box=(x1, y1, z1, x2, y2, z2) whose centre has fn(x, y, z) <= 0; state may be a function of the same."""
        x1, y1, z1, x2, y2, z2 = box
        for x in range(x1, x2 + 1):
            for y in range(y1, y2 + 1):
                for z in range(z1, z2 + 1):
                    if fn(x, y, z) <= 0:
                        s = state(x, y, z) if callable(state) else state
                        if s is not None:
                            self.set(x, y, z, s)

    def mirror_x(self, x_from, x_to, axis_x):
        """Copy the cells x_from..x_to (inclusive) across the vertical plane at x = axis_x (a half-integer or an integer centre), swapping east/west."""
        for x in range(x_from, x_to + 1):
            mx = int(round(2 * axis_x - x))
            if mx == x or not (0 <= mx < self.size[0]):
                continue
            for y in range(self.size[1]):
                for z in range(self.size[2]):
                    i = self.grid[x, y, z]
                    if i < 0:
                        continue
                    self.grid[mx, y, z] = self._id(_mirror_state(self.palette[i]))
                    if (x, y, z) in self.nbts:
                        self.nbts[(mx, y, z)] = self.nbts[(x, y, z)]

    # ---- finishing ---------------------------------------------------------------------------------------------------------------------------

    def connect(self):
        """Give every fence, wall, pane and bar the connections its neighbours call for."""
        changed = {}
        X, Y, Z = self.size
        for x in range(X):
            for y in range(Y):
                for z in range(Z):
                    i = self.grid[x, y, z]
                    if i < 0:
                        continue
                    name, props = split_state(self.palette[i])
                    kind = _connector(name)
                    if not kind:
                        continue
                    new = dict(props)
                    for d, (dx, dz) in DIRV.items():
                        n = self.get(x + dx, y, z + dz)
                        link = _links(kind, name, n, d)
                        if kind == 'wall':
                            new[d] = ('tall' if self._wall_tall(x, y, z, d) else 'low') if link else 'none'
                        else:
                            new[d] = 'true' if link else 'false'
                    if kind == 'wall':
                        n_links = [d for d in DIRV if new[d] != 'none']
                        straight = len(n_links) == 2 and OPP[n_links[0]] == n_links[1]
                        above = self.get(x, y + 1, z)
                        new['up'] = 'true' if (not straight or (above is not None and above != AIR)) else 'false'
                    new.setdefault('waterlogged', 'false')
                    state = name + '[' + ','.join(f'{k}={v}' for k, v in sorted(new.items())) + ']'
                    if state != self.palette[i]:
                        changed[(x, y, z)] = state
        for (x, y, z), s in changed.items():
            self.grid[x, y, z] = self._id(s)

    def _wall_tall(self, x, y, z, d):
        above = self.get(x, y + 1, z)
        if above is None or above == AIR:
            return False
        dx, dz = DIRV[d]
        a = self.get(x + dx, y + 1, z + dz)
        return a is not None and a != AIR

    def bounds(self):
        used = np.argwhere(self.grid >= 0)
        return used.min(axis=0), used.max(axis=0)

    def station(self, kind, x, y, z, facing=SOUTH):
        """A Reclaimer or Altar station at this cell: a barrier block here, registered by the build command."""
        self.set(x, y, z, 'minecraft:barrier')
        self.stations.append({'kind': kind, 'pos': [x, y, z], 'facing': facing})

    def prop(self, kind, x, y, z, facing=SOUTH):
        """A prop entity (a model display such as the Jirachi statue) over this cell: no block, only an entry in the sidecar for the build command."""
        self.props.append({'kind': kind, 'pos': [x, y, z], 'facing': facing})

    def write(self, path, stations_path=None, anchor=None):
        """The template as a gzip .nbt; with stations_path, the station list beside it as JSON."""
        X, Y, Z = self.size
        blocks = []
        for x in range(X):
            for y in range(Y):
                for z in range(Z):
                    i = int(self.grid[x, y, z])
                    if i < 0:
                        continue
                    entry = {'pos': nbt.IntList([x, y, z]), 'state': i}
                    if (x, y, z) in self.nbts:
                        entry['nbt'] = self.nbts[(x, y, z)]
                    blocks.append(entry)
        palette = []
        for state in self.palette:
            name, props = split_state(state)
            e = {'Name': name}
            if props:
                e['Properties'] = props
            palette.append(e)
        root = {'DataVersion': DATA_VERSION, 'size': nbt.IntList([X, Y, Z]), 'palette': palette, 'blocks': blocks, 'entities': []}
        with open(path, 'wb') as f:
            f.write(nbt.dumps(root))
        if stations_path:
            import json
            with open(stations_path, 'w', encoding='utf-8', newline='\n') as f:
                sidecar = {'size': [X, Y, Z], 'anchor': list(anchor) if anchor else [0, 0, 0], 'stations': self.stations, 'props': self.props}
                if self.rite:
                    sidecar['rite'] = self.rite
                json.dump(sidecar, f, indent=1)
                f.write('\n')
        return len(blocks)


def _connector(name):
    n = name.split(':')[-1]
    if n.endswith('_wall'):
        return 'wall'
    if n.endswith('_fence'):
        return 'fence'
    if n.endswith('glass_pane') or n == 'iron_bars':
        return 'pane'
    return None


def _links(kind, name, other, d):
    if other is None or other == AIR:
        return False
    on, oprops = split_state(other)
    oshort = on.split(':')[-1]
    okind = _connector(on)
    if kind == 'fence':
        wood = 'nether' in name
        if okind == 'fence' and ('nether' in on) == wood:
            return True
        if oshort.endswith('_fence_gate'):
            return True
    if okind == kind or (kind != 'fence' and okind in ('wall', 'pane')):
        return True
    if oshort.endswith(('_stairs', '_slab', '_door', '_trapdoor', 'torch', 'lantern', 'carpet', 'button', 'pressure_plate', 'sign', 'banner', 'candle',
                        'rod', 'bars', 'pane', 'fence_gate', 'chain', 'bell', 'flower_pot', 'vine', 'leaves', 'ladder', 'scaffolding', 'bed', 'skull', 'head')):
        return oshort.endswith('_fence_gate') and kind == 'fence'
    if oshort in ('air', 'barrier', 'water', 'lava', 'light'):
        return False
    return not oshort.endswith('glass') or kind == 'pane'


_SWAP = {'east': 'west', 'west': 'east'}


def _mirror_state(state):
    if '[' not in state and not state.endswith(('_stairs',)):
        return state
    name, props = split_state(state)
    new = {}
    for k, v in props.items():
        if k == 'facing' and v in _SWAP:
            v = _SWAP[v]
        elif k == 'shape' and 'left' in v or k == 'shape' and 'right' in v:
            v = v.replace('left', 'TMP').replace('right', 'left').replace('TMP', 'right')
        elif k == 'hinge':
            v = 'right' if v == 'left' else 'left'
        elif k == 'type' and v in ('left', 'right'):
            v = 'right' if v == 'left' else 'left'
        elif k == 'rotation':
            v = str((16 - int(v)) % 16)
        new[k] = v
    for a, b in (('east', 'west'),):
        if a in new and b in new:
            new[a], new[b] = new[b], new[a]
    return name + ('[' + ','.join(f'{k}={v}' for k, v in sorted(new.items())) + ']' if new else '')
