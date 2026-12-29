"""A 3D look at an assembled Abandoned Laboratory without a game client: writes the exposed block faces (scene_<seed>_<cut|whole>.json) and the
vanilla textures they use (tex/) into <out dir>, for tools/laboratory_view.html. "cut" lifts every underground ceiling and the hut off.
Run: python -I tools/laboratory_scene.py <seed> <out dir> <cut|whole> [<minecraft client jar>]
then copy tools/laboratory_view.html into <out dir>, serve it, and open laboratory_view.html?scene=scene_<seed>_cut.json"""
import importlib.util, sys, json, zipfile, os
spec = importlib.util.spec_from_file_location('lp', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'laboratory_preview.py'))
lp = importlib.util.module_from_spec(spec); spec.loader.exec_module(lp)
seed = int(sys.argv[1]); out = sys.argv[2]; cut = sys.argv[3] == 'cut'
JAR = sys.argv[4] if len(sys.argv) > 4 else os.path.expanduser('~/.gradle/caches/fabric-loom/1.21.1/minecraft-client.jar')
placed, world, _ = lp.assemble(seed)
under = [p for p in placed if p.t.name != 'hut']
# the cutaway drops each underground piece's top layer (its ceiling) so the rooms show from above
if cut:
    for p in under:
        (x0, y0, z0), (x1, y1, z1) = p.box()
        for k in list(world):
            if x0 <= k[0] <= x1 and z0 <= k[2] <= z1 and y0 <= k[1] <= y1 and k[1] == y1:
                world.pop(k)
    # and the hut and shaft, which would hide the hub
    hut = [p for p in placed if p.t.name == 'hut'][0]
    (x0, y0, z0), (x1, y1, z1) = hut.box()
    for k in list(world):
        if x0 <= k[0] <= x1 and z0 <= k[2] <= z1 and k[1] >= 0: world.pop(k)
SKIP = {'minecraft:air', 'minecraft:jigsaw', 'minecraft:structure_void'}
GLASSY = ('glass',)
def look(name, props):
    """(top, side, bottom textures, (lo, hi) shape or None for a full cube, kind) for a block."""
    n = name.split(':')[1].replace('waxed_', '')
    full = None
    if n.endswith('copper_bulb'): t = n + ('_lit' if props.get('lit') == 'true' else ''); return (t, t, t, full, 'solid')
    if n.endswith('_slab'):
        base = n[:-5]
        tex = {'smooth_quartz': 'quartz_block_bottom', 'spruce': 'spruce_planks', 'smooth_stone': 'smooth_stone', 'stone_brick': 'stone_bricks',
               'cobblestone': 'cobblestone'}.get(base, base)
        side = 'smooth_stone_slab_side' if base == 'smooth_stone' else tex
        lo, hi = ((0, .5, 0), (1, 1, 1)) if props.get('type') == 'top' else ((0, 0, 0), (1, .5, 1))
        return (tex, side, tex, (lo, hi), 'part')
    if n.endswith('_carpet'): t = n.replace('_carpet', '_wool'); return (t, t, t, ((0, 0, 0), (1, .0625, 1)), 'part')
    if n.endswith('_bed'): t = n.replace('_bed', '_wool'); return (t, t, 'oak_planks', ((0, 0, 0), (1, .56, 1)), 'part')
    if n.endswith('wall_sign'):
        wood = n.replace('_wall_sign', '_planks'); f = props['facing']
        box = {'south': ((0, .28, 0), (1, .78, .12)), 'north': ((0, .28, .88), (1, .78, 1)), 'east': ((0, .28, 0), (.12, .78, 1)),
               'west': ((.88, .28, 0), (1, .78, 1))}[f]
        return (wood, wood, wood, box, 'part')
    if n == 'iron_door':
        t = 'iron_door_bottom' if props.get('half') == 'lower' else 'iron_door_top'
        return (t, t, t, ((0, 0, 0), (1, 1, .19)), 'part')
    if n in ('lightning_rod', 'end_rod', 'chain'):
        axis = props.get('axis') or {'east': 'x', 'west': 'x', 'north': 'z', 'south': 'z'}.get(props.get('facing', 'up'), 'y')
        box = {'x': ((0, .44, .44), (1, .56, .56)), 'z': ((.44, .44, 0), (.56, .56, 1)), 'y': ((.44, 0, .44), (.56, 1, .56))}[axis]
        t = 'copper_block' if n == 'lightning_rod' else n
        return (t, t, t, box, 'part')
    if n == 'lantern': return ('lantern', 'lantern', 'lantern', ((.31, 0, .31), (.69, .5, .69)), 'part')
    if n == 'decorated_pot': return ('terracotta', 'terracotta', 'terracotta', ((.1, 0, .1), (.9, 1, .9)), 'part')
    if n == 'stone_button': return ('stone', 'stone', 'stone', ((.35, 0, .4), (.65, .12, .6)), 'part')
    if n in ('flower_pot', 'potted_dead_bush'): return ('flower_pot', 'flower_pot', 'flower_pot', ((.31, 0, .31), (.69, .38, .69)), 'part')
    if n == 'stonecutter': return ('stonecutter_top', 'stonecutter_side', 'stonecutter_bottom', ((0, 0, 0), (1, .56, 1)), 'part')
    if n == 'lever': return ('cobblestone', 'cobblestone', 'cobblestone', ((.31, 0, .25), (.69, .19, .75)), 'part')
    if n == 'lectern': return ('lectern_top', 'lectern_sides', 'oak_planks', ((0, 0, 0), (1, .9, 1)), 'part')
    if n == 'brewing_stand': return ('brewing_stand_base', 'brewing_stand', 'brewing_stand_base', ((.12, 0, .12), (.88, .9, .88)), 'part')
    if n == 'anvil': return ('anvil_top', 'anvil', 'anvil', ((.12, 0, .12), (.88, 1, .88)), 'part')
    if n == 'iron_trapdoor': return ('iron_trapdoor',) * 3 + (((0, .81, 0), (1, 1, 1)), 'part')
    if n == 'chest': return ('oak_planks', 'oak_planks', 'oak_planks', ((.06, 0, .06), (.94, .88, .94)), 'part')
    if n in ('cauldron', 'water_cauldron'): return ('water_still' if n == 'water_cauldron' else 'cauldron_top', 'cauldron_side', 'cauldron_bottom', full, 'part')
    if n == 'ladder': return None
    if n in ('iron_bars', 'cobweb'): return None
    named = {'barrel': ('barrel_top', 'barrel_side', 'barrel_bottom'), 'observer': ('observer_top', 'observer_side', 'observer_top'),
             'smooth_quartz': ('quartz_block_bottom',) * 3, 'stripped_spruce_log': ('stripped_spruce_log_top', 'stripped_spruce_log', 'stripped_spruce_log_top'),
             'stripped_spruce_wood': ('stripped_spruce_log',) * 3, 'hay_block': ('hay_block_top', 'hay_block_side', 'hay_block_top'),
             'bookshelf': ('oak_planks', 'bookshelf', 'oak_planks'), 'crafting_table': ('crafting_table_top', 'crafting_table_front', 'oak_planks'),
             'jukebox': ('jukebox_top', 'jukebox_side', 'jukebox_side'), 'sea_lantern': ('sea_lantern',) * 3}
    t = named.get(n, (n, n, n))
    return t + (full, 'glass' if 'glass' in n else 'solid')
def solid(entry):
    if entry is None or entry[0] in SKIP: return False
    l = look(entry[0], entry[1])
    return l is not None and l[4] == 'solid'
faces, needed = [], set()
D = {'up': (0, 1, 0), 'down': (0, -1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1), 'east': (1, 0, 0), 'west': (-1, 0, 0)}
for (x, y, z), (name, props, nbt) in world.items():
    if name in SKIP: continue
    short = name.split(':')[1]
    if name == 'minecraft:ladder':
        f = props.get('facing', 'north'); needed.add('ladder')
        a, b = {'north': ((x, y, z + .94), (x + 1, y + 1, z + .94)), 'south': ((x, y, z + .06), (x + 1, y + 1, z + .06)),
                'east': ((x + .06, y, z), (x + .06, y + 1, z + 1)), 'west': ((x + .94, y, z), (x + .94, y + 1, z + 1))}[f]
        faces.append({'b': name, 't': 'ladder', 'a': a, 'c': b, 'two': True}); continue
    if short in ('iron_bars', 'cobweb'):
        needed.add(short)
        faces.append({'b': name, 't': short, 'a': (x, y, z + .5), 'c': (x + 1, y + 1, z + .5), 'two': True})
        faces.append({'b': name, 't': short, 'a': (x + .5, y, z), 'c': (x + .5, y + 1, z + 1), 'two': True}); continue
    top, side, bottom, shape, kind = look(name, props)
    lo, hi = shape or ((0, 0, 0), (1, 1, 1))
    for f, d in D.items():
        n = world.get((x + d[0], y + d[1], z + d[2]))
        if shape is None:
            if solid(n): continue
            if kind == 'glass' and n is not None and n[0] == name: continue
        t = top if f == 'up' else bottom if f == 'down' else side
        needed.add(t)
        faces.append({'b': name, 't': t, 'f': f, 'lo': (x + lo[0], y + lo[1], z + lo[2]), 'hi': (x + hi[0], y + hi[1], z + hi[2])})
os.makedirs(os.path.join(out, 'tex'), exist_ok=True)
with zipfile.ZipFile(JAR) as jar:
    have = set(jar.namelist())
    for t in needed:
        p = f'assets/minecraft/textures/block/{t}.png'
        if p in have: open(os.path.join(out, 'tex', t + '.png'), 'wb').write(jar.read(p))
        else: print('missing texture', t)
xs = [k[0] for k in world]; ys = [k[1] for k in world]; zs = [k[2] for k in world]
json.dump({'faces': faces, 'centre': [(min(xs) + max(xs) + 1) / 2, (min(ys) + max(ys) + 1) / 2, (min(zs) + max(zs) + 1) / 2],
           'pieces': [p.t.name for p in placed]}, open(os.path.join(out, f'scene_{seed}_{"cut" if cut else "whole"}.json'), 'w'))
print('faces', len(faces), [p.t.name for p in placed])
