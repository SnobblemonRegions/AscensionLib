"""Copies the six legendaries and their islands from the art folder into the mod and the resource pack.

    python tools/import_legends.py <fakemon-build folder>

Mod: species, signature moves and their action effects (data/cobblemon). AscensionCharters, in the checkout beside this one or at ASCENSIONCHARTERS_DIR:
island pieces, their manifests, colours and the two worlds (data/ascensionlib).
Resource pack: models, textures, animations, particles, sounds and names (resourcepack/assets/cobblemon). Safe to run again; it replaces what it made.
"""
import json, os, shutil, sys

F = sys.argv[1].rstrip('/\\') + '/'
HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__))).replace('\\', '/') + '/'
DATA = HERE + 'ascensionlib/src/main/resources/data/'
CHARTERS = os.environ.get('ASCENSIONCHARTERS_DIR') or HERE + '../AscensionCharters'
if not os.path.isdir(CHARTERS): sys.exit('The islands need an AscensionCharters checkout: set ASCENSIONCHARTERS_DIR to it.')
ISLES = CHARTERS.replace('\\', '/').rstrip('/') + '/src/main/resources/data/ascensionlib/'
PACK = HERE + 'resourcepack/assets/cobblemon/'
BOSSES = dict(orrowl=('observatory', 'grandalignment'), rimewyrm=('crown', 'auroracollapse'), anvilox=('caldera', 'hammerfall'),
              pharolume=('wreckwater', 'lastbeacon'), mycelune=('moonspore', 'midnightbloom'), chronubis=('hourglass', 'turntheglass'))
colour = lambda text: int(text[1:], 16)


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf8', newline='\n') as out:
        json.dump(data, out, indent=2, ensure_ascii=False)
        out.write('\n')


def copy(source, target):
    os.makedirs(os.path.dirname(target), exist_ok=True)
    shutil.copyfile(source, target)


def merge(path, new):
    old = json.load(open(path, encoding='utf8')) if os.path.exists(path) else {}
    old.update(new)
    write(path, old)


for boss, (island, move) in BOSSES.items():
    species = json.load(open(F + f'{boss}/{boss}.species.json', encoding='utf8'))
    species.pop('_draft', None)
    write(DATA + f'cobblemon/species/custom/{boss}.json', species)
    copy(F + f'moves-check/moves/{move}.js', DATA + f'cobblemon/moves/{move}.js')
    copy(F + f'{boss}/draft_action_effects/{move}.json', DATA + f'cobblemon/action_effects/{move}.json')
    source = F + f'{boss}/pack/assets/cobblemon/'
    for folder, _, files in os.walk(source):
        for name in files:
            path = os.path.join(folder, name).replace('\\', '/')
            inside = path[len(source):]
            if inside in ('lang/en_us.json', 'sounds.json'):
                merge(PACK + inside, json.load(open(path, encoding='utf8')))
            else:
                copy(path, PACK + inside)

    pieces = F + f'islands/{island}/structures/'
    m = json.load(open(pieces + 'manifest.json', encoding='utf8'))
    kept = ISLES + f'structure/legends/{island}/'
    shutil.rmtree(kept, ignore_errors=True)
    for piece in m['pieces']:
        copy(pieces + piece['file'], kept + piece['file'])
    write(ISLES + f'legends/{island}.json', {
        'name': m['name'], 'sky': m['biome']['sky'], 'arrival': m['entrance']['at'], 'gate': m['gate_home'], 'boss': m['boss_anchor']['at'], 'box': m['checks']['box'],
        'pieces': [{'file': p['file'], 'offset': p['offset']} for p in m['pieces']]})
    dusk = m['biome']['sky'] == 'dusk'
    write(ISLES + f'worldgen/biome/legend_{island}.json', {
        'has_precipitation': False, 'temperature': 0.7, 'downfall': 0.0,
        'effects': {'sky_color': colour('#a8603c' if dusk else '#3b3f9a'), 'fog_color': colour('#7a4a3a' if dusk else '#2a2768'), 'water_fog_color': colour('#1c2a6a'),
                    **{key: colour(m['biome'][key]) for key in ('water_color', 'grass_color', 'foliage_color')}},
        'spawners': {}, 'spawn_costs': {}, 'carvers': {}, 'features': []})

base = json.load(open(ISLES + 'dimension_type/atlas.json'))
for world, time, light in (('legends', 18000, 0.3), ('legends_dusk', 12800, 0.12)):
    write(ISLES + f'dimension_type/{world}.json', {**base, 'fixed_time': time, 'ambient_light': light})
    generator = json.load(open(ISLES + 'dimension/atlas.json'))
    write(ISLES + f'dimension/{world}.json', {**generator, 'type': f'ascensionlib:{world}'})
print('imported', ', '.join(BOSSES))
