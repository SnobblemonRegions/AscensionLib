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
STATS = {'atk', 'def', 'spa', 'spd', 'spe', 'accuracy', 'evasion', 'best'}
TARGETS = {'self', 'foe', 'team', 'allies', 'party'}
EVENTS = {
    # read from the battle's own actions
    'ko', 'faint', 'in', 'out', 'low', 'turn_end',
    # read from its log
    'took_super', 'dealt_super', 'took_resisted', 'dealt_resisted', 'took_crit', 'dealt_crit', 'miss', 'dodged', 'status', 'confused',
    'raised', 'lowered', 'healed', 'item_used', 'weather', 'weather_end', 'terrain', 'terrain_end', 'hit', 'move',
    'cured', 'raise_tried', 'failed', 'blocked', 'heal_tried',
    # worked out by the engine rather than read from the log
    'start', 'stayed', 'stripped', 'team',
}
NO_SUBJECT = {'turn_end', 'start', 'weather', 'weather_end', 'terrain', 'terrain_end'}   # nobody does these, so they are for "any"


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
    clauses = when if isinstance(when, list) else [when]
    need(1 <= len(clauses) <= 3, f'{where}: one to three clauses')
    for clause in clauses:
        check_clause(clause, where)


def check_clause(when, where):
    keys(when, ['on', 'who'], ['at', 'turn', 'every', 'notEvery', 'from', 'turns', 'arrived', 'statused', 'left', 'first', 'boss', 'move'], where)
    need(isinstance(when['on'], list) and when['on'] and set(when['on']) <= EVENTS, f'{where}: unknown event in {when["on"]}')
    need(when['who'] in ('me', 'ally', 'foe', 'any'), f'{where}: unknown "who" {when["who"]!r}')
    need(when['who'] == 'any' or not set(when['on']) & NO_SUBJECT, f'{where}: {when["on"]} has no subject, so "who" must be "any"')
    need(('low' in when['on']) == ('at' in when), f'{where}: "low" needs "at", and only it')
    if 'at' in when:
        need(when['at'] in (0.25, 0.3333, 0.5, 0.75), f'{where}: "at" is a quarter, a third, a half or three quarters')
    for field, event in (('turn', 'turn_end'), ('every', 'turn_end'), ('notEvery', 'turn_end'), ('from', 'turn_end'),
                         ('turns', 'stayed'), ('left', 'team')):
        if field in when:
            number(when[field], 1, 20, where)
            need(when['on'] == [event], f'{where}: "{field}" only goes with "{event}"')
    need(('team' in when['on']) == ('left' in when), f'{where}: "team" needs "left", and only it')
    for field, event in (('arrived', 'stayed'), ('statused', 'stayed'), ('first', 'hit')):
        if field in when:
            need(when[field] is True and when['on'] == [event], f'{where}: "{field}" is true, and only goes with "{event}"')
    if 'boss' in when:
        need(isinstance(when['boss'], bool) and not set(when['on']) & NO_SUBJECT, f'{where}: "boss" is true or false, of a subject')
    if 'move' in when:
        keys(when['move'], [], ['category', 'priority', 'own', 'contact'], where)
        need(set(when['on']) <= {'move', 'hit'}, f'{where}: "move" only goes with "move" or "hit"')


SHAPES = {
    'weather': (['id'], ['whileIn', 'long']), 'terrain': (['id'], ['whileIn', 'long']),
    'clearWeather': ([], []), 'clearTerrain': ([], []),
    'stage': (['to', 'stat', 'by'], []), 'clearBoosts': (['to'], ['only']), 'flipBoosts': (['to'], []),
    'heal': (['to', 'pct'], []), 'hurt': (['to', 'pct'], []), 'drain': (['from', 'pct'], []),
    'status': (['to', 'id'], ['twice', 'andNext', 'resisted']), 'cure': (['to'], ['id', 'twice']), 'pass': (['to'], []),
}
STATUSES = ('brn', 'psn', 'tox', 'par', 'slp', 'frz')
IDS = {
    'weather': ('raindance', 'sunnyday', 'sandstorm', 'snow', 'primordialsea'),
    'terrain': ('electricterrain', 'grassyterrain', 'mistyterrain', 'psychicterrain'),
    'status': STATUSES, 'cure': STATUSES,
}
TWICE = {'status': ('hurt', 'tox'), 'cure': ('guard',)}


def check_then(ops, where):
    need(isinstance(ops, list) and 1 <= len(ops) <= 4, f'{where}: one to four operations')
    for op in ops:
        need(isinstance(op, dict) and op.get('op') in SHAPES, f'{where}: unknown operation {op!r}')
        required, optional = SHAPES[op['op']]
        keys(op, ['op', *required], optional, where)
        if 'to' in op:
            need(op['to'] in TARGETS, f'{where}: unknown target {op["to"]!r}')
        if 'from' in op:
            need(op['from'] in ('self', 'foe'), f'{where}: a drain is from self or foe')
        if op['op'] == 'stage':
            need(op['stat'] in STATS, f'{where}: unknown stat {op["stat"]!r}')
            number(op['by'], -3, 3, where)
        if 'pct' in op:
            number(op['pct'], 1, 50, where)
        if 'long' in op:
            number(op['long'], 2, 3, where)
        if 'only' in op:
            need(op['only'] in ('drops', 'raises'), f'{where}: "only" is drops or raises')
        if 'id' in op:
            need(op['id'] in IDS[op['op']], f'{where}: unknown {op["op"]} {op["id"]!r}')
        if 'twice' in op:
            need(op['twice'] in TWICE[op['op']], f'{where}: unknown "twice" {op["twice"]!r}')
        if 'resisted' in op:
            check_then(op['resisted'], where)


def strength(value, where):
    need(value in (0.5, 1, 2, 3), f'{where}: a strength is a half, 1, 2 or 3, not {value!r}')


def check_twist(twist, where):
    keys(twist, ['self'], ['times', 'cost', 'foe', 'coin', 'after', 'next', 'arrivals', 'inherit', 'foeInherits', 'echoes', 'every'], where)
    for field in ('times', 'foe'):
        if field in twist:
            strength(twist[field], where)
    if 'cost' in twist:
        number(twist['cost'], 1, 50, where)
    if 'coin' in twist:
        keys(twist['coin'], ['heads', 'tails'], [], where)
        for face in twist['coin'].values():
            keys(face, [], ['self', 'foe', 'cost'], where)
            for field in ('self', 'foe'):
                if field in face:
                    strength(face[field], where)
            if 'cost' in face:
                number(face['cost'], 1, 50, where)
    for field in ('after', 'next', 'arrivals'):
        if field in twist:
            check_then(twist[field], where)
    if 'inherit' in twist:
        number(twist['inherit'], 1, 6, where)
    for echo in twist.get('echoes', []):
        keys(echo, ['in'], ['cost', 'times'], where)
        number(echo['in'], 1, 5, where)
        if 'times' in echo:
            strength(echo['times'], where)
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
