#!/usr/bin/env python3
"""Builds the star data of the battle module from design/star-catalog.json.

Every star and every corrupted version has a "behaviour": what it does in battle. This checks each against the vocabulary the engine
understands (ascensionlib/src/main/resources/assets/ascensionlib/showdown/ext-ascensionlib-stars.js) and writes them into it, so a typo
fails here instead of a star quietly doing nothing.

    python tools/build_stars.py            rewrite the generated block
    python tools/build_stars.py --check    fail if it is out of date (CI)
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CATALOG = ROOT / 'design' / 'star-catalog.json'
MODULE = ROOT / 'ascensionlib' / 'src' / 'main' / 'resources' / 'assets' / 'ascensionlib' / 'showdown' / 'ext-ascensionlib-stars.js'
BEGIN = '// BEGIN GENERATED STARS (tools/build_stars.py; do not edit by hand)\n'
END = '// END GENERATED STARS'

KINDS = ('warped', 'inverted', 'ascended')
STATS = {'atk', 'def', 'spa', 'spd', 'spe', 'accuracy', 'evasion'}
TARGETS = {'self', 'foe', 'team', 'allies'}
EVENTS = {
    # read from the battle's own actions
    'ko', 'faint', 'in', 'out', 'low', 'turn_end',
    # read from its log
    'took_super', 'dealt_super', 'took_resisted', 'dealt_resisted', 'took_crit', 'dealt_crit', 'miss', 'dodged', 'status', 'confused',
    'raised', 'lowered', 'healed', 'item_used', 'weather', 'weather_end', 'terrain', 'terrain_end', 'hit', 'move',
}
NO_SUBJECT = {'turn_end', 'weather', 'weather_end', 'terrain', 'terrain_end'}   # nobody does these, so they are for "any"


def need(condition, message):
    if not condition:
        raise ValueError(message)


def number(value, low, high, where):
    need(isinstance(value, int) and not isinstance(value, bool) and low <= value <= high, f'{where}: {value!r} is not {low}..{high}')


def keys(value, required, optional, where):
    need(isinstance(value, dict), f'{where}: expected an object')
    missing, unknown = set(required) - value.keys(), value.keys() - set(required) - set(optional)
    need(not missing and not unknown, f'{where}: missing {sorted(missing)}, unknown {sorted(unknown)}')


def check_when(when, where):
    keys(when, ['on', 'who'], ['at', 'turn', 'every', 'move'], where)
    need(isinstance(when['on'], list) and when['on'] and set(when['on']) <= EVENTS, f'{where}: unknown event in {when["on"]}')
    need(when['who'] in ('me', 'ally', 'foe', 'any'), f'{where}: unknown "who" {when["who"]!r}')
    need(when['who'] == 'any' or not set(when['on']) & NO_SUBJECT, f'{where}: {when["on"]} has no subject, so "who" must be "any"')
    need(('low' in when['on']) == ('at' in when), f'{where}: "low" needs "at", and only it')
    if 'at' in when:
        need(when['at'] in (0.25, 0.5, 0.75), f'{where}: "at" is a quarter, a half or three quarters')
    for field in ('turn', 'every'):
        if field in when:
            number(when[field], 1, 20, where)
            need(when['on'] == ['turn_end'], f'{where}: "{field}" only goes with "turn_end"')
    if 'move' in when:
        keys(when['move'], [], ['category', 'priority', 'own', 'contact'], where)
        need(set(when['on']) <= {'move', 'hit'}, f'{where}: "move" only goes with "move" or "hit"')


def check_then(ops, where):
    need(isinstance(ops, list) and 1 <= len(ops) <= 4, f'{where}: one to four operations')
    shapes = {
        'weather': (['id'], ['whileIn']), 'clearWeather': ([], []), 'stage': (['to', 'stat', 'by'], []), 'clearBoosts': (['to'], ['only']),
        'flipBoosts': (['to'], []), 'heal': (['to', 'pct'], []), 'hurt': (['to', 'pct'], []), 'status': (['to', 'id'], []),
    }
    for op in ops:
        need(isinstance(op, dict) and op.get('op') in shapes, f'{where}: unknown operation {op!r}')
        required, optional = shapes[op['op']]
        keys(op, ['op', *required], optional, where)
        if 'to' in op:
            need(op['to'] in TARGETS, f'{where}: unknown target {op["to"]!r}')
        if op['op'] == 'stage':
            need(op['stat'] in STATS, f'{where}: unknown stat {op["stat"]!r}')
            number(op['by'], -3, 3, where)
        if 'pct' in op:
            number(op['pct'], 1, 50, where)
        if 'only' in op:
            need(op['only'] in ('drops', 'raises'), f'{where}: "only" is drops or raises')
        if op['op'] == 'status':
            need(op['id'] in ('brn', 'psn', 'tox', 'par', 'slp', 'frz'), f'{where}: unknown status {op["id"]!r}')


def check_twist(twist, where):
    keys(twist, ['self'], ['inherit', 'foeInherits', 'echoes', 'every'], where)
    if 'inherit' in twist:
        number(twist['inherit'], 1, 6, where)
    for echo in twist.get('echoes', []):
        keys(echo, ['in'], ['cost'], where)
        number(echo['in'], 1, 5, where)
        if 'cost' in echo:
            number(echo['cost'], 1, 50, where)


def check_crown(crown, where):
    keys(crown, ['limit'], ['repeatCost', 'forFoe'], where)
    number(crown['limit'], 1, 12, where)
    if 'repeatCost' in crown:
        number(crown['repeatCost'], 1, 50, where)


CHECKS = {'when': check_when, 'then': check_then, 'twist': check_twist, 'crown': check_crown}


def table(catalog):
    """star id -> {socket, base, warped, inverted, ascended}, validated."""
    stars = {}
    for star in catalog['stars']:
        entry = {'socket': star['socket']}
        CHECKS[star['socket']](star.get('behaviour'), star['id'])
        entry['base'] = star['behaviour']
        for variant in star['variants']:
            kind = variant['kind']
            # the engine finds a version by its id, so there is one of each kind, named for it
            need(variant['id'] == f'{star["id"]}_{kind}' and kind in KINDS and kind not in entry,
                 f'{variant["id"]}: a version is <star>_<kind>, one of each kind')
            CHECKS[star['socket']](variant.get('behaviour'), variant['id'])
            entry[kind] = variant['behaviour']
        need(star['id'] not in stars and not star['id'].endswith(KINDS), f'{star["id"]}: duplicate, or ends like a version')
        stars[star['id']] = entry
    return stars


def block(stars):
    lines = [f'  {key}: {json.dumps(entry, separators=(",", ":"))},' for key, entry in stars.items()]
    return BEGIN + 'const STARS = {\n' + '\n'.join(lines) + '\n};\n'


def main():
    wanted = block(table(json.loads(CATALOG.read_text(encoding='utf-8'))))
    source = MODULE.read_bytes().decode('utf-8')
    eol = '\r\n' if '\r\n' in source else '\n'
    text = source.replace('\r\n', '\n')
    start, end = text.index(BEGIN), text.index(END)
    updated = text[:start] + wanted + text[end:]
    if updated == text:
        print('Star data is up to date.')
        return 0
    if '--check' in sys.argv[1:]:
        print('Star data is out of date: run python tools/build_stars.py', file=sys.stderr)
        return 1
    MODULE.write_bytes(updated.replace('\n', eol).encode('utf-8'))
    print('Star data rebuilt.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
