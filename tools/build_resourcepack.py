"""Builds the wallet currency items' resource pack and everything derived from design/currency-items.json.

usage: python -I tools/build_resourcepack.py

Writes (all committed, regenerate after editing the design file or the art (tools/pixel_art.py)):
  resourcepack/                                                  the pack sources (pack.mcmeta, textures, models, base-item overrides)
  art/icons/*.png   the same icons as source art (not shipped; tests check every currency and modifier has one)
  ascensionlib/src/main/resources/data/ascensionlib/loot_table/currency/*.json   one-item loot tables other mods and datapacks can reference
and a zip you can host for clients, in build/AscensionLib-resourcepack.zip, printing its sha1 (put both in server.properties:
resource-pack=<url>, resource-pack-sha1=<sha1>, require-resource-pack=true).
"""
import hashlib
import json
import pathlib
import sys
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
DESIGN = json.loads((ROOT / 'design' / 'currency-items.json').read_text(encoding='utf-8'))
NS = DESIGN['namespace']
PACK = ROOT / 'resourcepack'
ICONS = ROOT / 'art/icons'
LOOT = ROOT / 'ascensionlib/src/main/resources/data' / NS / 'loot_table/currency'
ICON = ROOT / 'ascensionlib/src/main/resources/assets/ascensionlib/icon.png'
AFFIX_ICONS = ICONS / 'affix'   # one crest per modifier (tools/affix_art.py), shown on the craft, inspect and overlay pages
PACK_FORMAT = 34  # Minecraft 1.21.1

# The pictures are drawn in code (tools/pixel_art.py, 32x32, no libraries) so a clean checkout reproduces the same pixels. Loaded by path because
# this script runs isolated (python -I), which does not put its own folder on the import path.
import importlib.util
_spec = importlib.util.spec_from_file_location('pixel_art', pathlib.Path(__file__).resolve().parent / 'pixel_art.py')
pixel_art = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(pixel_art)
_spec_affix = importlib.util.spec_from_file_location('affix_art', pathlib.Path(__file__).resolve().parent / 'affix_art.py')
affix_art = importlib.util.module_from_spec(_spec_affix)
_spec_affix.loader.exec_module(affix_art)
sys.modules['affix_art'] = affix_art   # pixel_art.charter_types() imports it by name, which -I would not find


_spec_dome = importlib.util.spec_from_file_location('dome_art', pathlib.Path(__file__).resolve().parent / 'dome_art.py')
dome_art = importlib.util.module_from_spec(_spec_dome)
_spec_dome.loader.exec_module(dome_art)
_spec_altar = importlib.util.spec_from_file_location('altar_art', pathlib.Path(__file__).resolve().parent / 'altar_art.py')
altar_art = importlib.util.module_from_spec(_spec_altar)
_spec_altar.loader.exec_module(altar_art)
_spec_desk = importlib.util.spec_from_file_location('desk_art', pathlib.Path(__file__).resolve().parent / 'desk_art.py')
desk_art = importlib.util.module_from_spec(_spec_desk)
_spec_desk.loader.exec_module(desk_art)
_spec_jirachi = importlib.util.spec_from_file_location('jirachi_art', pathlib.Path(__file__).resolve().parent / 'jirachi_art.py')
jirachi_art = importlib.util.module_from_spec(_spec_jirachi)
_spec_jirachi.loader.exec_module(jirachi_art)
_spec_trophy = importlib.util.spec_from_file_location('trophy_art', pathlib.Path(__file__).resolve().parent / 'trophy_art.py')
trophy_art = importlib.util.module_from_spec(_spec_trophy)
_spec_trophy.loader.exec_module(trophy_art)
_spec_tags = importlib.util.spec_from_file_location('wish_tag_art', pathlib.Path(__file__).resolve().parent / 'wish_tag_art.py')
wish_tag_art = importlib.util.module_from_spec(_spec_tags)
_spec_tags.loader.exec_module(wish_tag_art)
_spec_bench = importlib.util.spec_from_file_location('bench_art', pathlib.Path(__file__).resolve().parent / 'bench_art.py')
bench_art = importlib.util.module_from_spec(_spec_bench)
_spec_bench.loader.exec_module(bench_art)
_spec_bar = importlib.util.spec_from_file_location('bossbar_art', pathlib.Path(__file__).resolve().parent / 'bossbar_art.py')
bossbar_art = importlib.util.module_from_spec(_spec_bar)
_spec_bar.loader.exec_module(bossbar_art)
_spec_tip = importlib.util.spec_from_file_location('tooltip_art', pathlib.Path(__file__).resolve().parent / 'tooltip_art.py')
tooltip_art = importlib.util.module_from_spec(_spec_tip)
_spec_tip.loader.exec_module(tooltip_art)
BLOCKBENCH = ROOT / 'art/blockbench'
ATLAS_PART_BASE = 'leather_horse_armor'      # keep in step with ItemModelOverrides.ATLAS_PART_BASE, its first model number and its parts
ATLAS_PART_FIRST_MODEL = 8301
ATLAS_PARTS = ['atlas_isle', 'atlas_glow', 'atlas_water', 'atlas_lid', 'atlas_globe', 'atlas_orbit', 'atlas_stars', 'atlas_beam', 'atlas_gate',
               'atlas_gate_glow', 'atlas_gate_shards', 'atlas_gate_vortex', 'atlas_gate_window',
               'atlas_isle_side', 'atlas_lid_side', 'atlas_gate_side']
SKY_FIRST_MODEL = 8331                       # keep in step with ItemModelOverrides.SKY_FIRST_MODEL and its parts
SKY_SHAPE = ['sky_shape_body', 'sky_shape_left', 'sky_shape_right']
DIAL_BASE = 'snowball'                       # keep in step with ItemModelOverrides.DIAL_BASE, its first model number and MeridianGate.Symbol
DIAL_FIRST_MODEL = 8341
DIAL_BALLS = ['poke_ball', 'great_ball', 'ultra_ball', 'premier_ball', 'dusk_ball', 'luxury_ball']
CROWN_FIRST_MODEL = 8321                     # keep in step with ItemModelOverrides.CROWN_FIRST_MODEL: the star burning, then out
DOME_BASE = 'ender_eye'      # keep in step with ItemModelOverrides.DOME_BASE
DOME_FIRST_MODEL = 8201      # and ItemModelOverrides.DOME_FIRST_MODEL; variants 0 to 2 swirl, the last is the crossing flash


def icon_png(name):
    return pixel_art.png_bytes(pixel_art.render(name))


def sky_model(name):
    face = {'texture': '#0'}
    return json.dumps({'textures': {'0': f'{NS}:item/{name}', 'particle': f'{NS}:item/{name}'}, 'elements': [
        {'from': [0, 8, 0], 'to': [16, 8, 16], 'faces': {'up': {'uv': [0, 0, 16, 16], **face}, 'down': {'uv': [0, 16, 16, 0], **face}}}]}, indent=2) + '\n'


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(data, str):
        data = data.encode('utf-8')
    path.write_bytes(data)


def component_text(text, color):
    return json.dumps({'text': text, 'color': color, 'italic': False}, separators=(',', ':'))


# The stations' recipes: (pattern, key). The Request Desk is paper, a book and a lantern on a desk; the Altar is obsidian under an enchanting
# table between two gold blocks. Drafts: tune them here and rebuild.
STATION_RECIPES = ('reclaimer', 'altar', 'bench')       # no longer crafted: see below


def main():
    items = DESIGN['items']
    # the pictures inside item tooltips (tools/tooltip_art.py): a font, and the widths charter/TooltipFont lines text up with
    textures, font, metrics = tooltip_art.build(NS, pixel_art.charter_types(), DESIGN['rarities'])
    for name, grid in textures.items():
        write(PACK / f'assets/{NS}/textures/font/tooltip/{name}.png', pixel_art.png_bytes(grid))
    write(PACK / f'assets/{NS}/font/tooltip.json', json.dumps(font, indent=1) + '\n')
    write(ROOT / 'ascensionlib/src/main/resources/data' / NS / 'tooltip/glyphs.json', json.dumps(metrics, indent=1) + '\n')

    def lore(item, words, held=None, fill=lambda text: text):
        return [json.dumps(line, separators=(',', ':')) for line in tooltip_art.item_lines(NS, metrics, item, words, held, fill)]

    # pack metadata
    write(PACK / 'pack.mcmeta', json.dumps({'pack': {'pack_format': PACK_FORMAT, 'description': 'AscensionLib wallet currency items'}}, indent=2) + '\n')
    overrides = {}
    for icon_id, grid in affix_art.render_all().items():
        write(AFFIX_ICONS / f'{icon_id}.png', pixel_art.png_bytes(grid))
    for material, spec in items.items():
        image = icon_png(material)
        write(PACK / f'assets/{NS}/textures/item/{material}.png', image)
        write(ICONS / f'{material}.png', image)
        write(PACK / f'assets/{NS}/models/item/{material}.json',
              json.dumps({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{material}'}}, indent=2) + '\n')
        base = spec['base'].split(':', 1)[1]
        overrides.setdefault(base, []).append({'predicate': {'custom_model_data': spec['model']}, 'model': f'{NS}:item/{material}'})
        # the voucher form: the same picture with a paper tag and a seal, under model number + VOUCHER_OFFSET (never made for a bound material)
        if spec.get('tradable', True):
            write(PACK / f'assets/{NS}/textures/item/{material}_voucher.png', pixel_art.png_bytes(pixel_art.render_voucher(material)))
            write(PACK / f'assets/{NS}/models/item/{material}_voucher.json',
                  json.dumps({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{material}_voucher'}}, indent=2) + '\n')
            overrides[base].append({'predicate': {'custom_model_data': spec['model'] + pixel_art.VOUCHER_OFFSET}, 'model': f'{NS}:item/{material}_voucher'})
        # the one-item loot table
        components = {
            'minecraft:custom_data': {NS: {'material': material}},
            'minecraft:custom_model_data': spec['model'],
            'minecraft:custom_name': component_text(spec['name'], spec['color']),
        }
        table = {'type': 'minecraft:generic', 'pools': [{'rolls': 1, 'entries': [
            {'type': 'minecraft:item', 'name': spec['base'], 'functions': [{'function': 'minecraft:set_components', 'components': components}]}]}]}
        # Charter materials and the candy have none: a loose item is absorbed into the wallet, and these are only ever voucher items
        if material not in ('surveyors_ink', 'cartographers_seal', 'black_ink', 'cosmic_candy'):
            components['minecraft:lore'] = lore(spec, spec, ('Tradable' if spec.get('tradable', True) else 'Bound to you') + ' \u00b7 joins your wallet')
            write(LOOT / f'{material}.json', json.dumps(table, indent=2) + '\n')
    # the tools: the AscensionDex and the Research Journal. Not currencies, so no icon list entry, but the same pack; each has a loot table
    # an operator can give (DexItem, ResearchJournal: the tag key is the item's identity, never rename it)
    for key, art, tag in (('dex', 'ascension_dex', 'dex'), ('journal', 'research_journal', 'research_journal'),
                          ('bench', 'research_bench', 'research_bench'), ('reclaimer', 'reclaimer', 'reclaimer'),
                          ('altar', 'wager_altar', 'wager_altar'), ('atlas', 'charting_atlas', 'charting_atlas')):
        tool = DESIGN[key]
        image = icon_png(art)
        write(ICONS / f'{art}.png', image)
        if key in ('reclaimer', 'bench', 'altar'):
            # the Professor's Request Desk (tools/desk_art.py), the Research Bench (tools/bench_art.py) and the Wager Altar (tools/altar_art.py) are 3D models: the item shows the model,
            # and the placed station draws it with one display of the item (station/StationDisplays, research/BenchDisplays). Their own textures
            # sit with the block textures; the wood and the copper are vanilla's.
            maker = {'reclaimer': desk_art, 'bench': bench_art, 'altar': altar_art}[key]
            (PACK / f'assets/{NS}/textures/item/{art}.png').unlink(missing_ok=True)
            if not getattr(maker, 'baked', lambda: False)():          # a baked model ships the bake's textures (files()) instead of the drawn ones
                for name, grid in maker.textures().items():
                    write(PACK / f'assets/{NS}/textures/block/{name}.png', pixel_art.png_bytes(grid))
            for name, data in getattr(maker, 'files', dict)().items():
                write(PACK / f'assets/{NS}/textures/block/{name}.png', data)
            for name, meta in getattr(maker, 'mcmetas', dict)().items():
                write(PACK / f'assets/{NS}/textures/block/{name}.png.mcmeta', json.dumps(meta, indent=2) + '\n')
            if key == 'altar' and altar_art.BAKE_MAP.exists():
                for name in altar_art.STALE:
                    (PACK / f'assets/{NS}/textures/block/{name}.png').unlink(missing_ok=True)
            write(PACK / f'assets/{NS}/models/item/{art}.json', json.dumps(maker.model(NS), indent=1) + '\n')
            if key == 'reclaimer' and desk_art.baked():
                for name in desk_art.STALE:                       # the baked strips replace the first version's palette
                    (PACK / f'assets/{NS}/textures/block/{name}.png').unlink(missing_ok=True)
                    (PACK / f'assets/{NS}/textures/block/{name}.png.mcmeta').unlink(missing_ok=True)
            elif key == 'reclaimer':
                # the desk's textures are animated (tools/desk_art.py): the same names, as strips of frames with a timing file
                for name, (frames, meta) in desk_art.animated().items():
                    write(PACK / f'assets/{NS}/textures/block/{name}.png', pixel_art.png_bytes(desk_art.strip(frames)))
                    write(PACK / f'assets/{NS}/textures/block/{name}.png.mcmeta', json.dumps(meta, indent=2) + '\n')
        elif key == 'atlas':
            # the Charting Atlas and its gate are modelled in Blockbench (tools/atlas_model.py, atlas_blockbench.py): the pack takes the
            # exports and their textures as they are
            (PACK / f'assets/{NS}/textures/item/{art}.png').unlink(missing_ok=True)
            write(PACK / f'assets/{NS}/models/item/{art}.json', (BLOCKBENCH / f'{art}.json').read_bytes())
        else:
            write(PACK / f'assets/{NS}/textures/item/{art}.png', image)
            write(PACK / f'assets/{NS}/models/item/{art}.json',
                  json.dumps({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{art}'}}, indent=2) + '\n')
        overrides.setdefault(tool['base'].split(':', 1)[1], []).append({'predicate': {'custom_model_data': tool['model']}, 'model': f'{NS}:item/{art}'})
        components = {
            'minecraft:custom_data': {NS: {tag: True}},
            'minecraft:custom_model_data': tool['model'],
            'minecraft:custom_name': component_text(tool['name'], tool['color']),
            'minecraft:lore': lore(tool, tool),
        }
        write(LOOT.parent / f'{art}.json', json.dumps({'type': 'minecraft:generic', 'pools': [{'rolls': 1, 'entries': [
            {'type': 'minecraft:item', 'name': tool['base'], 'functions': [{'function': 'minecraft:set_components', 'components': components}]}]}]}, indent=2) + '\n')
        if key in STATION_RECIPES:
            # the Request Desk, the Wager Altar and the Research Bench stand only at their landmarks (the Professor's facility and the Wishing Shrine), placed by an operator:
            # the crafting recipes the first versions shipped are gone
            (LOOT.parent.parent / 'recipe' / f'{art}.json').unlink(missing_ok=True)
    # the Route Charter: a plain picture, then one per type with a ribbon in its colour. No loot table: a Charter is made with its record (charter/CharterItems), never by /loot
    charter = DESIGN['charter']
    image = icon_png('charter')
    write(PACK / f'assets/{NS}/textures/item/charter.png', image)
    write(ICONS / 'charter.png', image)
    write(PACK / f'assets/{NS}/models/item/charter.json',
          json.dumps({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/charter'}}, indent=2) + '\n')
    overrides.setdefault(charter['base'].split(':', 1)[1], []).append({'predicate': {'custom_model_data': charter['model']}, 'model': f'{NS}:item/charter'})
    for number, type_name in enumerate(pixel_art.charter_types(), charter['model'] + 1):
        art = f'charter_{type_name}'
        write(PACK / f'assets/{NS}/textures/item/{art}.png', pixel_art.png_bytes(pixel_art.charter(type_name).rows()))
        write(PACK / f'assets/{NS}/models/item/{art}.json',
              json.dumps({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{art}'}}, indent=2) + '\n')
        overrides[charter['base'].split(':', 1)[1]].append({'predicate': {'custom_model_data': number}, 'model': f'{NS}:item/{art}'})
    # the capture tickets (Wager Altar prizes): one model and one loot table per floor, the lore shared with {floor} filled in (CaptureTickets
    # reads the tag; never rename it)
    tickets = DESIGN['capture_tickets']
    for floor in ('rare', 'epic', 'legendary'):
        ticket = tickets[floor]
        art = f'capture_ticket_{floor}'
        image = icon_png(art)
        write(PACK / f'assets/{NS}/textures/item/{art}.png', image)
        write(ICONS / f'{art}.png', image)
        write(PACK / f'assets/{NS}/models/item/{art}.json',
              json.dumps({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{art}'}}, indent=2) + '\n')
        overrides.setdefault(ticket['base'].split(':', 1)[1], []).append({'predicate': {'custom_model_data': ticket['model']}, 'model': f'{NS}:item/{art}'})
        word = {'legendary': 'Awakened'}.get(floor, floor.capitalize())   # the name players see (Rarity.displayName)
        components = {
            'minecraft:custom_data': {NS: {'capture_ticket': floor}},
            'minecraft:custom_model_data': ticket['model'],
            'minecraft:custom_name': component_text(ticket['name'], ticket['color']),
            'minecraft:lore': lore(ticket, tickets, fill=lambda text: text.replace('{floor}', word)),
            'minecraft:max_stack_size': 16,
        }
        write(LOOT.parent / f'{art}.json', json.dumps({'type': 'minecraft:generic', 'pools': [{'rolls': 1, 'entries': [
            {'type': 'minecraft:item', 'name': ticket['base'], 'functions': [{'function': 'minecraft:set_components', 'components': components}]}]}]}, indent=2) + '\n')
    # the World Boss dome's glass panels (CobbleRaids places them as display entities; the numbers are frozen, see WorldBossDome there)
    for variant in range(dome_art.VARIANTS):
        name = f'world_event_dome_{variant}'
        write(PACK / f'assets/{NS}/textures/item/{name}.png', pixel_art.png_bytes(dome_art.strip(variant)))
        write(PACK / f'assets/{NS}/textures/item/{name}.png.mcmeta', dome_art.mcmeta())
        write(PACK / f'assets/{NS}/models/item/{name}.json', dome_art.model(f'{NS}:item/{name}'))
        overrides.setdefault(DOME_BASE, []).append({'predicate': {'custom_model_data': DOME_FIRST_MODEL + variant}, 'model': f'{NS}:item/{name}'})
    # the World Boss bar: replaces vanilla's PINK boss bar sprites and the 20-notch overlay (CobbleRaids shows the World Boss as PINK, NOTCHED_20)
    for source in sorted((BLOCKBENCH / 'textures').glob('atlas_*')):
        write(PACK / f'assets/{NS}/textures/block/{source.name}', source.read_bytes())
    for number, name in enumerate(ATLAS_PARTS, ATLAS_PART_FIRST_MODEL):
        write(PACK / f'assets/{NS}/models/item/{name}.json', (BLOCKBENCH / f'{name}.json').read_bytes())
        overrides.setdefault(ATLAS_PART_BASE, []).append({'predicate': {'custom_model_data': number}, 'model': f'{NS}:item/{name}'})
    # the stars of a Starcrowned boss (atlas/ExpeditionCrown): flat pictures, which the game gives the thickness of a texel
    for number, name in enumerate(('crown_star', 'crown_star_out'), CROWN_FIRST_MODEL):
        write(PACK / f'assets/{NS}/textures/item/{name}.png', pixel_art.png_bytes(pixel_art.crown_star(name == 'crown_star').rows()))
        write(PACK / f'assets/{NS}/models/item/{name}.json',
              json.dumps({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{name}'}}, indent=2) + '\n')
        overrides[ATLAS_PART_BASE].append({'predicate': {'custom_model_data': number}, 'model': f'{NS}:item/{name}'})
    # the dark shape over the second torn Charter (atlas/TornShadow): one lying picture for each part, the same seen from above and below
    for number, name in enumerate(SKY_SHAPE, SKY_FIRST_MODEL):
        write(PACK / f'assets/{NS}/textures/item/{name}.png', (ROOT / f'art/sky_shape/{name}.png').read_bytes())
        write(PACK / f'assets/{NS}/models/item/{name}.json', sky_model(name))
        overrides[ATLAS_PART_BASE].append({'predicate': {'custom_model_data': number}, 'model': f'{NS}:item/{name}'})
    # the balls on the dials of the Meridian Gate (expedition/GateConsoleMenu): Cobblemon's own models, no files of ours
    for number, name in enumerate(DIAL_BALLS, DIAL_FIRST_MODEL):
        overrides.setdefault(DIAL_BASE, []).append({'predicate': {'custom_model_data': number}, 'model': f'cobblemon:item/{name}'})
    for name, grid in bossbar_art.sprites().items():
        write(PACK / 'assets/minecraft/textures/gui/sprites/boss_bar' / name, pixel_art.png_bytes(grid))
    # the mod's own icon (shown by mod menus and launchers): the Ascension Sigil at 128x128 on the dark tablet colour
    write(ICON, pixel_art.png_bytes(pixel_art.mod_icon()))
    # the placed Research Bench's three states (tools/bench_art.py): animated screen and glow textures in child models of the Bench's model.
    # Last on the Bench's base item: model numbers match as "at least", so the highest numbers go at the end (ItemModelOverrides, the same order)
    if bench_art.baked():                       # the baked strips were written with the model's other textures; the first versions' files are gone
        for name in bench_art.STALE:
            (PACK / f'assets/{NS}/textures/block/{name}.png').unlink(missing_ok=True)
            (PACK / f'assets/{NS}/textures/block/{name}.png.mcmeta').unlink(missing_ok=True)
    else:
        for name, (frames, meta) in bench_art.animated().items():
            write(PACK / f'assets/{NS}/textures/block/{name}.png', pixel_art.png_bytes(bench_art.strip(frames)))
            mcmeta = PACK / f'assets/{NS}/textures/block/{name}.png.mcmeta'
            if meta: write(mcmeta, json.dumps(meta, indent=2) + '\n')
            else: mcmeta.unlink(missing_ok=True)
    for i, state in enumerate(bench_art.STATES):
        write(PACK / f'assets/{NS}/models/item/research_bench_{state}.json', json.dumps(bench_art.state_model(NS, state), indent=1) + '\n')
        overrides.setdefault(DESIGN['bench']['base'].split(':', 1)[1], []).append(
            {'predicate': {'custom_model_data': bench_art.STATE_FIRST_MODEL + i}, 'model': f'{NS}:item/research_bench_{state}'})
    # the Jirachi statue of the Wishing Shrine (tools/jirachi_art.py): a model with no item of its own, drawn by an item display of the knowledge book
    # with this model number (station/LandmarkCommands); the number matches ItemModelOverrides.STATUE_MODEL
    if jirachi_art.baked():
        for name, data in jirachi_art.files().items():
            write(PACK / f'assets/{NS}/textures/block/{name}.png', data)
        for name in jirachi_art.STALE:
            (PACK / f'assets/{NS}/textures/block/{name}.png').unlink(missing_ok=True)
        for mood, number, name in (('calm', jirachi_art.MODEL_NUMBER, 'jirachi_statue'), ('happy', jirachi_art.HAPPY_MODEL_NUMBER, 'jirachi_statue_happy'),
                                   ('present', jirachi_art.PRESENT_MODEL_NUMBER, 'jirachi_statue_present'),
                                   ('cheer', jirachi_art.CHEER_MODEL_NUMBER, 'jirachi_statue_cheer')):
            write(PACK / f'assets/{NS}/models/item/{name}.json', json.dumps(jirachi_art.model(NS, mood), indent=1) + '\n')
            overrides.setdefault('knowledge_book', []).append({'predicate': {'custom_model_data': number}, 'model': f'{NS}:item/{name}'})
    # the wish tags that hang from the statue's hands while a wish turns (tools/wish_tag_art.py); station/ShrineRite draws them with item displays
    for paper, face in wish_tag_art.all_tags():
        name = wish_tag_art.name(paper, face)
        write(PACK / f'assets/{NS}/textures/item/{name}.png', pixel_art.png_bytes(wish_tag_art.texture(paper, face)))
        write(PACK / f'assets/{NS}/models/item/{name}.json', json.dumps(wish_tag_art.model(NS, paper, face), indent=1) + '\n')
        overrides.setdefault('knowledge_book', []).append(
            {'predicate': {'custom_model_data': wish_tag_art.number(paper, face)}, 'model': f'{NS}:item/{name}'})
    # the Regigigas trophy (tools/trophy_art.py): the item is the model, and a placed one (station/Station.TROPHY) has its eyes drawn once more, lit
    trophy = DESIGN['trophy']
    assert trophy['model'] == trophy_art.MODEL_NUMBER
    for name, data in trophy_art.files().items():
        write(PACK / f'assets/{NS}/textures/block/{name}.png', data)
    for number, name, make in ((trophy_art.MODEL_NUMBER, trophy_art.NAME, trophy_art.model), (trophy_art.EYES_MODEL_NUMBER, trophy_art.EYES, trophy_art.eyes_model)):
        write(PACK / f'assets/{NS}/models/item/{name}.json', json.dumps(make(NS), indent=1) + '\n')
        overrides.setdefault(trophy['base'].split(':', 1)[1], []).append({'predicate': {'custom_model_data': number}, 'model': f'{NS}:item/{name}'})
    # for an operator, to replace a lost one: it belongs to whoever places it first (station/Trophies)
    components = {
        'minecraft:custom_data': {NS: {trophy_art.NAME: True}},
        'minecraft:custom_model_data': trophy['model'],
        'minecraft:custom_name': component_text(trophy['name'], trophy['color']),
        'minecraft:lore': lore(trophy, trophy),
        'minecraft:max_stack_size': 1,
        'minecraft:fire_resistant': {},
    }
    write(LOOT.parent / f'{trophy_art.NAME}.json', json.dumps({'type': 'minecraft:generic', 'pools': [{'rolls': 1, 'entries': [
        {'type': 'minecraft:item', 'name': trophy['base'], 'functions': [{'function': 'minecraft:set_components', 'components': components}]}]}]}, indent=2) + '\n')
    # each base item's model gains the overrides; the base items are all plain generated items, so the override file is the whole model
    for base, entries in overrides.items():
        # Minecraft reads custom_model_data as "at least" and the last match wins, so the numbers must rise
        entries.sort(key=lambda e: e['predicate']['custom_model_data'])
        model = {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'minecraft:item/{base}'}, 'overrides': entries}
        write(PACK / f'assets/minecraft/models/item/{base}.json', json.dumps(model, indent=2) + '\n')
    # Cobblemon has no words for Slow Start in a battle and shows the bare key; language files of several packs are put together, so these are added.
    # tools/import_legends.py keeps the legendaries' names in the same file: what is there stays
    lang = PACK / 'assets/cobblemon/lang/en_us.json'
    words = json.loads(lang.read_text(encoding='utf-8')) if lang.exists() else {}
    words.update({
        'cobblemon.battle.start.slowstart': "%1$s can't get it going!",
        'cobblemon.battle.end.slowstart': '%1$s finally got its act together!'})
    write(lang, json.dumps(words, indent=2, ensure_ascii=False) + '\n')
    # a deterministic zip
    out = ROOT / 'build' / 'AscensionLib-resourcepack.zip'
    out.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as archive:
        # only pack files: a stray archive or scratch file left in the folder must not ship in the pack
        for path in sorted(p for p in PACK.rglob('*') if p.is_file() and p.suffix.lower() not in ('.rar', '.zip', '.7z')):
            info = zipfile.ZipInfo(path.relative_to(PACK).as_posix(), (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            archive.writestr(info, path.read_bytes())
    print('pack:', out)
    print('sha1:', hashlib.sha1(out.read_bytes()).hexdigest())


if __name__ == '__main__':
    sys.exit(main())
