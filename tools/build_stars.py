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
    'raised', 'lowered', 'healed', 'item_used', 'item_lost', 'weather', 'weather_end', 'terrain', 'terrain_end', 'hit', 'move',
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
    keys(when, ['on', 'who'], ['at', 'turn', 'every', 'notEvery', 'from', 'turns', 'arrived', 'statused', 'left', 'first', 'boss', 'move',
                          'by', 'taken', 'dealt', 'while'], where)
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
    for field in ('by', 'taken', 'dealt'):
        if field in when:
            need(when['on'] == ['hit'], f'{where}: "{field}" only goes with "hit"')
    if 'by' in when:
        need(when['by'] in ('me', 'ally', 'foe'), f'{where}: unknown "by" {when["by"]!r}')
    for field in ('taken', 'dealt'):
        if field in when:
            number(when[field], 1, 5, where)
    if 'while' in when:
        need(when['while'] in ('weather', 'terrain') and when['on'] == ['in'], f'{where}: "while" is weather or terrain, of a switch in')
    if 'move' in when:
        keys(when['move'], [], ['category', 'priority', 'own', 'theirs', 'contact'], where)
        need(set(when['on']) <= {'move', 'hit'}, f'{where}: "move" only goes with "move" or "hit"')


SHAPES = {
    'weather': (['id'], ['whileIn', 'long']), 'terrain': (['id'], ['whileIn', 'long']),
    'clearWeather': ([], []), 'clearTerrain': ([], []),
    'stage': (['to', 'stat', 'by'], []), 'clearBoosts': (['to'], ['only', 'stat']), 'flipBoosts': (['to'], []),
    'heal': (['to', 'pct'], []), 'hurt': (['to', 'pct'], []), 'drain': (['from', 'pct'], []),
    'status': (['to', 'id'], ['twice', 'andNext', 'resisted', 'hold']), 'cure': (['to'], ['id', 'twice']), 'pass': (['to'], []),
    'volatile': (['to', 'id'], ['turns', 'twice', 'resisted', 'stays']), 'unvolatile': (['to', 'ids'], []),
    'hide': (['to', 'hit', 'factor'], []), 'thorns': (['to', 'touch', 'pct'], ['every']), 'pp': (['to'], ['amount', 'all', 'restore']),
    'item': (['to', 'do'], ['twice', 'resisted']), 'copyAbility': (['to'], ['resisted']), 'heist': (['mode'], ['resisted']),
    'type': (['to', 'id'], ['add', 'stays', 'twice', 'resisted']), 'brace': (['to'], ['saves', 'revenge', 'heal']),
    'surge': (['to', 'factor'], ['moves']), 'aim': (['to'], ['blur', 'stay', 'moves']),
    'side': (['on', 'id'], ['long', 'whileIn', 'twice', 'resisted']), 'clearSide': (['on', 'what'], ['move', 'twice']),
    'room': ([], ['long', 'whileIn']), 'clearRoom': ([], []), 'damage': (['on', 'category', 'factor', 'turns'], ['whileIn']),
    'tick': (['to'], ['heal', 'hurt', 'follow']), 'arrivals': (['ops'], []), 'nextArrival': (['ops'], []),
    'hazardBlock': (['turns'], []), 'substitute': (['cost'], ['sturdy']), 'crit': (['to', 'by'], []), 'trapImmune': ([], []),
}
VOLATILES = ('leechseed', 'taunt', 'encore', 'torment', 'trapped', 'confusion', 'mustrecharge', 'substitute', 'partiallytrapped',
             'gastroacid')
SIDES = ('tailwind', 'reflect', 'lightscreen', 'luckychant', 'stealthrock', 'spikes', 'stickyweb')
STATUSES = ('brn', 'psn', 'tox', 'par', 'slp', 'frz')
IDS = {
    'weather': ('raindance', 'sunnyday', 'sandstorm', 'snow', 'primordialsea'),
    'terrain': ('electricterrain', 'grassyterrain', 'mistyterrain', 'psychicterrain'),
    'status': STATUSES, 'cure': STATUSES,
}
TWICE = {'status': ('hurt', 'tox', 'hold', 'longer'), 'cure': ('guard',), 'volatile': ('drain', 'sap'), 'side': ('spikes',),
         'clearSide': ('move',), 'item': ('heal',), 'type': ('stays',)}
TYPES = ('Water', 'Ghost')
# operation -> field -> the words it may carry
WORDS = {'hide': {'hit': ('taken', 'dealt')}, 'thorns': {'touch': ('me', 'them')}, 'item': {'do': ('knock', 'back', 'take')},
         'heist': {'mode': ('steal', 'swap', 'hand', 'plus')}}
FLAGS = ('every', 'all', 'restore', 'add', 'stays', 'blur', 'stay')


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
        if 'stat' in op:
            need(op['stat'] in STATS, f'{where}: unknown stat {op["stat"]!r}')
        if op['op'] == 'stage':
            number(op['by'], -3, 3, where)
        if op['op'] == 'crit':
            number(op['by'], 1, 3, where)
        if 'pct' in op:
            number(op['pct'], 1, 50, where)
        if 'long' in op:
            number(op['long'], 2, 3, where)
        if 'only' in op:
            need(op['only'] in ('drops', 'raises'), f'{where}: "only" is drops or raises')
        if 'id' in op:
            need(op['id'] in {**IDS, 'volatile': VOLATILES, 'side': SIDES, 'type': TYPES}[op['op']], f'{where}: unknown {op["op"]} {op["id"]!r}')
        for field, words in WORDS.get(op['op'], {}).items():
            need(op[field] in words, f'{where}: unknown "{field}" {op[field]!r}')
        for field in FLAGS:
            if field in op:
                need(op[field] is True, f'{where}: "{field}" is true or absent')
        if op['op'] in ('hide', 'surge'):
            need(isinstance(op['factor'], float) and 0.25 <= op['factor'] <= 2, f'{where}: bad factor')
        if op['op'] == 'pp':
            need(('amount' in op) != ('restore' in op), f'{where}: PP is taken by an amount or restored')
        for field, high in (('amount', 16), ('saves', 3), ('revenge', 50), ('moves', 3)):
            if field in op:
                number(op[field], 1, high, where)
        if op['op'] == 'brace' and 'heal' in op:
            number(op['heal'], 1, 25, where)
        if 'ids' in op:
            need(op['ids'] and set(op['ids']) <= set(VOLATILES), f'{where}: unknown condition in {op["ids"]}')
        if 'on' in op:
            need(op['on'] in ('mine', 'foes') or (op['on'] == 'both' and op['op'] == 'clearSide'), f'{where}: unknown side {op["on"]!r}')
        if 'what' in op:
            need(op['what'] in ('hazards', 'screens'), f'{where}: "what" is hazards or screens')
        if 'turns' in op:
            number(op['turns'], 0 if op['op'] == 'volatile' else 1, 8, where)
        if 'ops' in op:
            check_then(op['ops'], where)
        if op['op'] == 'tick':
            need(('heal' in op) != ('hurt' in op), f'{where}: a tick heals or hurts')
            number(op.get('heal', op.get('hurt')), 1, 25, where)
        if op['op'] == 'damage':
            need(op['category'] in ('Physical', 'Special') and isinstance(op['factor'], float) and 0.25 <= op['factor'] <= 2, f'{where}: bad damage change')
        if op['op'] == 'substitute':
            number(op['cost'], 0, 50, where)
        if 'sturdy' in op:
            number(op['sturdy'], 2, 3, where)
        if 'twice' in op:
            need(op['twice'] in TWICE[op['op']], f'{where}: unknown "twice" {op["twice"]!r}')
        if 'resisted' in op:
            check_then(op['resisted'], where)


def strength(value, where):
    need(value in (0.5, 1, 2, 3), f'{where}: a strength is a half, 1, 2 or 3, not {value!r}')


def check_twist(twist, where):
    keys(twist, ['self'], ['times', 'cost', 'foe', 'coin', 'after', 'next', 'arrivals', 'inherit', 'foeInherits', 'echoes', 'every',
                           'limit', 'ramp', 'linger', 'boost', 'prelude', 'twin', 'nextFoe', 'always', 'bounce'], where)
    if 'bounce' in twist:
        keys(twist['bounce'], ['on'], ['every'], where)
        need(twist['bounce']['on'] in ('foes', 'both') and twist['bounce'].get('every', True) is True, f'{where}: it bounces to foes or both')
    if 'limit' in twist:
        number(twist['limit'], 2, 6, where)
    if 'ramp' in twist:
        need('limit' in twist and len(twist['ramp']) == twist['limit'], f'{where}: one strength for each time it can fire')
        for value in twist['ramp']:
            strength(value, where)
    if 'linger' in twist:
        keys(twist['linger'], ['on'], ['every', 'cost'], where)
        need(twist['linger']['on'] and set(twist['linger']['on']) <= {'in', 'out'}, f'{where}: it lingers on "in" or "out"')
        if 'cost' in twist['linger']:
            number(twist['linger']['cost'], 1, 50, where)
    if 'boost' in twist:
        keys(twist['boost'], ['when', 'times'], ['at'], where)
        need(twist['boost']['when'] in ('below', 'above', 'less'), f'{where}: boosted below, above or with less HP')
        need((twist['boost']['when'] == 'less') != ('at' in twist['boost']), f'{where}: "below" and "above" need "at", and only they')
        strength(twist['boost']['times'], where)
    if 'prelude' in twist:
        keys(twist['prelude'], [], ['start', 'foe', 'faint', 'arrivals'], where)
        need(twist['prelude'] and all(v is True for v in twist['prelude'].values()), f'{where}: a prelude names what it adds')
    for field in ('times', 'foe', 'twin'):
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
    for field in ('after', 'next', 'arrivals', 'nextFoe', 'always'):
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
    keys(crown, ['limit'], ['repeatCost', 'forFoe', 'undying', 'onFaint', 'sovereign', 'chorus', 'due', 'perpetual'], where)
    number(crown['limit'], 1, 12, where)
    if 'repeatCost' in crown:
        number(crown['repeatCost'], 1, 50, where)
    for field, flags, counts in (('undying', ('team',), {'turns': 3, 'cost': 50}), ('sovereign', ('all', 'trap', 'deny', 'team'), {}),
                                 ('chorus', ('both', 'notMe', 'every'), {}), ('due', ('below', 'all'), {'times': 3, 'cost': 50}),
                                 ('perpetual', ('foe',), {'every': 8, 'cost': 50})):
        if field not in crown:
            continue
        rule = crown[field]
        keys(rule, [], [*flags, *counts], where)
        for flag in flags:
            need(rule.get(flag, True) is True, f'{where}: "{flag}" is true or absent')
        for count, high in counts.items():
            if count in rule:
                number(rule[count], 1, high, where)
    need('due' not in crown or 'times' in crown['due'], f'{where}: what is due needs "times"')
    need('perpetual' not in crown or 'every' in crown['perpetual'], f'{where}: a perpetual rule needs "every"')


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
