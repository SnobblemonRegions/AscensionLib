#!/usr/bin/env node
// Table-driven tests of the star engine against the REAL Showdown simulator, in singles and in a two-player raid. Every turn is played
// synchronously, so the whole table runs in seconds. Each test asserts what the simulator did, never what the engine says it asked for.
//
//   node validation/showdown/star_fx_test.js --showdown-dir <unbundled Showdown with CobbleRaids' raid-patch.js> [--only <prefix>]
//
// Not part of CI, for the same reason as ascension_fx_test.js: it needs the simulator from a server directory.

const assert = require('assert');
const fs = require('fs');
const path = require('path');

const args = process.argv.slice(2);
const dirArg = args.indexOf('--showdown-dir');
const SHOWDOWN = path.resolve(dirArg >= 0 ? args[dirArg + 1] : (process.env.SHOWDOWN_DIR || 'showdown'));
const RESOURCES = path.resolve(__dirname, '../../ascensionlib/src/main/resources/assets/ascensionlib/showdown');
if (!fs.existsSync(path.join(SHOWDOWN, 'raid-patch.js'))) {
  console.error('no Showdown simulator with raid-patch.js at ' + SHOWDOWN + ' (pass --showdown-dir)');
  process.exit(2);
}

globalThis.__ASCENSION_FX_TEST__ = true;
globalThis.__TOWER_FX_TEST__ = true;
require(path.join(SHOWDOWN, 'raid-patch.js'));
const {Battle} = require(path.join(SHOWDOWN, 'sim/battle'));
const fx = require(path.join(RESOURCES, 'ascension-fx.js'));
const stars = require(path.join(RESOURCES, 'ext-ascensionlib-stars.js'));
fx.install({Battle});

const CATALOG = JSON.parse(fs.readFileSync(path.resolve(__dirname, '../../design/star-catalog.json'), 'utf8'));
const FORMATS = ['singles', 'raid'];
const id = n => `${String(n).repeat(8)}-0000-0000-0000-000000000000`;
const HOLDER = id(1), PARTNER = id(2), FOE = id(3), BENCH = id(4);

/** Cobblemon's packed team: name|species|uuid|currentHealth|status|statusDuration|item|ability|moves|pp|nature|... */
function pack(species, uuid, moves = ['splash'], {level = 50, hp = '', item = 'none', ability = 'noability'} = {}) {
  return [species, species, uuid, hp, '', '', item, ability, moves.join(','), moves.map(() => '16/16').join(','), 'Hardy', '', '', '', '', String(level), ''].join('|');
}

/** A started battle. `teams` are the sides in order; in a raid the last one is the boss. */
function start(format, teams, rule, seed = [1, 2, 3, 4]) {
  const ascensionFx = rule ? {v: 1, mons: {[HOLDER]: rule.map(star => ({i: 'star_' + star, p: 1}))}} : undefined;
  let battle;
  const settings = {mod: 'gen9', gameType: 'singles', gen: 9, ruleset: [], effectType: 'Format', ascensionFx};
  battle = new Battle({format: settings, seed});
  if (format === 'raid') {
    // as CobbleRaids builds one: a side per player and the boss last, with no team preview
    battle.sides.length = teams.length;
    battle.sides.fill(null);
    battle.gameType = 'raid';
  }
  teams.forEach((team, i) => battle.setPlayer('p' + (i + 1), {name: 'P' + (i + 1), team}));
  return battle;
}
/** One turn: a choice for each side, "move 1" where none is given. */
function turn(battle, ...choices) {
  battle.sides.forEach((side, i) => { if (!battle.ended) battle.choose(side.id, choices[i] || 'move 1'); });
}

/** Holder, foe and (in a raid) a partner standing next to the holder. */
function field(format, rule, {holder = {}, partner = {}, foe = {}, holderMoves, foeMoves, seed} = {}) {
  const teams = [pack('Blastoise', HOLDER, holderMoves, holder)];
  if (format === 'raid') teams.push(pack('Snorlax', PARTNER, ['splash'], partner));
  teams.push(pack('Snorlax', FOE, foeMoves, foe));
  const battle = start(format, teams, rule, seed);
  const at = i => battle.sides[i].active[0];
  return {battle, holder: at(0), partner: format === 'raid' ? at(1) : null, foe: at(battle.sides.length - 1)};
}

const lights = battle => battle.log.filter(line => /constellation lights up/.test(line)).length;
const LOW = {hp: '60'};   // of 154: below half from the start, so "I drop below half HP" fires on the first action

const tests = [];
const test = (name, run) => tests.push({name, run});

// ================================ every Then, in both formats =====================================================

const boosts = (mon, wanted) => {
  for (const [stat, value] of Object.entries(wanted)) assert.strictEqual(mon.boosts[stat], value, `${mon.species.name} ${stat}`);
};
const share = (mon, hp, percent) => assert.strictEqual(mon.hp - hp, Math.sign(percent) * Math.floor(mon.maxhp * Math.abs(percent) / 100), mon.species.name + ' HP');

/** What each Then does once it fires, starting from: the foe +2 Attack, the holder -1 Special Attack, the partner +1 Attack. */
const THEN = {
  set_rain: f => assert.strictEqual(f.battle.field.weather, 'raindance'),
  set_rain_warped: (f, hp) => { assert.strictEqual(f.battle.field.weather, 'primordialsea'); share(f.holder, hp.holder, -10); },
  set_rain_inverted: f => assert.strictEqual(f.battle.field.weather, ''),
  set_rain_ascended: f => { assert.strictEqual(f.battle.field.weather, 'raindance'); assert.strictEqual(f.battle.field.weatherState.duration, 0); },
  speed_up: f => { boosts(f.holder, {spe: 1}); boosts(f.foe, {spe: 0}); if (f.partner) boosts(f.partner, {spe: 0}); },
  speed_up_warped: f => boosts(f.holder, {spe: 2, def: -1}),
  speed_up_inverted: f => { boosts(f.holder, {spe: 0}); boosts(f.foe, {spe: -1}); if (f.partner) boosts(f.partner, {spe: 0}); },
  speed_up_ascended: f => { boosts(f.holder, {spe: 1}); boosts(f.foe, {spe: 0}); if (f.partner) boosts(f.partner, {spe: 1}); },
  wipe_boosts: f => { boosts(f.foe, {atk: 0}); boosts(f.holder, {spa: -1}); if (f.partner) boosts(f.partner, {atk: 1}); },
  wipe_boosts_warped: f => { boosts(f.foe, {atk: 0}); boosts(f.holder, {spa: 0}); if (f.partner) boosts(f.partner, {atk: 1}); },
  wipe_boosts_inverted: f => { boosts(f.foe, {atk: 2}); boosts(f.holder, {spa: 0}); },
  wipe_boosts_ascended: f => { boosts(f.foe, {atk: -2}); if (f.partner) boosts(f.partner, {atk: 1}); },
  heal_small: (f, hp) => share(f.holder, hp.holder, 8),
  heal_small_warped: (f, hp) => { share(f.holder, hp.holder, 16); boosts(f.holder, {def: -1}); },
  heal_small_inverted: (f, hp) => {
    // a boss's health lives in the raid's shared pool, so damage to it is logged as -raiddamage, not taken off the simulator's copy
    if (f.partner) {
      share(f.partner, hp.partner, 0);
      assert.ok(f.battle.log.some(line => line.startsWith('|-raiddamage|p3a')), 'the boss was hurt');
    } else share(f.foe, hp.foe, -8);
  },
  heal_small_ascended: (f, hp) => { share(f.holder, hp.holder, 8); if (f.partner) share(f.partner, hp.partner, 4); },
};

test('T0. every Then in the catalog has a row here', () => {
  const ids = CATALOG.stars.filter(s => s.socket === 'then').flatMap(s => [s.id, ...s.variants.map(v => v.id)]);
  assert.deepStrictEqual(ids.filter(star => !THEN[star]), []);
});

for (const format of FORMATS) {
  for (const [star, check] of Object.entries(THEN)) {
    test(`T1. ${format}: ${star}`, () => {
      const f = field(format, ['on_low_hp', star], {holder: LOW, partner: {hp: '100'}});
      assert.strictEqual(lights(f.battle), 0, 'nothing before the first turn');
      f.foe.boosts.atk = 2;
      f.holder.boosts.spa = -1;
      if (f.partner) f.partner.boosts.atk = 1;
      if (star === 'set_rain_inverted') f.battle.field.setWeather('raindance', f.foe);
      const hp = {holder: f.holder.hp, foe: f.foe.hp, partner: f.partner && f.partner.hp};
      turn(f.battle);
      assert.strictEqual(lights(f.battle), 1, 'fired once');
      check(f, hp);
    });
  }
}

// ================================ who is who =======================================================================

/** For each When: which of me, partner and foe can be the subject of the event that fires it. */
const WHEN = {
  on_knockout: ['ko', 'me'], on_knockout_warped: ['faint', 'me partner foe'], on_knockout_inverted: ['faint', 'partner'],
  on_knockout_ascended: ['ko', 'me partner foe'],
  on_switch_in: ['in', 'me'], on_switch_in_warped: ['in', 'me'], on_switch_in_inverted: ['in', 'foe'], on_switch_in_ascended: ['in', 'me partner foe'],
  on_low_hp: ['low', 'me', 0.5], on_low_hp_warped: ['low', 'me', 0.75], on_low_hp_inverted: ['low', 'foe', 0.5],
  on_low_hp_ascended: ['low', 'me partner foe', 0.5],
};

test('W1. every When matches exactly its own subjects, and in a raid a partner is not a foe', () => {
  const f = field('raid', null);
  const who = {me: f.holder, partner: f.partner, foe: f.foe};
  for (const [star, [type, subjects, at]] of Object.entries(WHEN)) {
    const [key, variant] = /_(warped|inverted|ascended)$/.test(star) ? [star.replace(/_[a-z]+$/, ''), star.match(/[a-z]+$/)[0]] : [star, 'base'];
    const got = Object.keys(who).filter(name => stars.matches(stars.STARS[key][variant], f.holder, {type, mon: who[name], threshold: at}));
    assert.deepStrictEqual(got, subjects.split(' '), star);
  }
});

test('W2. raid: a partner below half HP is not "the foe drops below half HP"', () => {
  const f = field('raid', ['on_low_hp_inverted', 'speed_up'], {partner: {hp: '60'}});
  turn(f.battle);
  assert.strictEqual(lights(f.battle), 0);
});

test('W3. raid: a Crown that fires once for the foe fires for the boss, not the partner', () => {
  const f = field('raid', ['on_low_hp', 'speed_up', 'second_fire_inverted'], {holder: LOW});
  turn(f.battle);
  boosts(f.holder, {spe: 1});
  boosts(f.foe, {spe: 1});
  boosts(f.partner, {spe: 0});
});

// ================================ triggers read from the log =======================================================

/** Plays a few battles that between them do everything a star can watch for, and returns the event types seen (and on whom). */
function watch(format) {
  const seen = new Map();   // type -> Set of subject species
  const play = (mine, theirs, choices) => {
    for (let seed = 1; seed <= 4; seed++) {
      const teams = [mine, ...(format === 'raid' ? [pack('Pikachu', PARTNER)] : []), theirs];
      const battle = start(format, teams, null, [seed, 9, 9, 9]);
      stars.observe(battle, ev => {
        if (!seen.has(ev.type)) seen.set(ev.type, new Set());
        seen.get(ev.type).add(ev.mon ? ev.mon.species.name : '-');
      });
      for (const [a, b] of choices) turn(battle, 'move ' + a, ...(format === 'raid' ? ['move 1'] : []), 'move ' + b);
    }
  };
  play(pack('Blissey', HOLDER, ['thundershock', 'confuseray', 'softboiled', 'splash'], {item: 'sitrusberry'}),
    pack('Steelix', FOE, ['irontail', 'tackle', 'splash', 'headsmash'], {ability: 'sturdy'}),
    [[4, 2], [4, 1], [2, 3], [3, 4], [3, 1], [1, 2], [4, 4], [3, 3]]);
  play(pack('Lapras', HOLDER, ['waterpulse', 'frostbreath', 'recover', 'splash'], {item: 'sitrusberry'}),
    pack('Dragonite', FOE, ['dragonclaw', 'thunderpunch', 'roost', 'splash']), [[1, 4], [2, 4], [4, 2], [4, 2], [2, 3], [1, 1]]);
  play(pack('Pikachu', HOLDER, ['raindance', 'electricterrain', 'swordsdance', 'splash']),
    pack('Gyarados', FOE, ['growl', 'thunderwave', 'inferno', 'splash']),
    [[1, 1], [2, 2], [3, 3], [4, 4], [4, 4], [4, 4], [4, 3], [4, 3]]);
  return seen;
}

const LOG_EVENTS = ['move', 'hit', 'took_super', 'dealt_super', 'took_resisted', 'dealt_resisted', 'took_crit', 'dealt_crit', 'miss', 'dodged',
  'status', 'confused', 'raised', 'lowered', 'healed', 'item_used', 'weather', 'weather_end', 'terrain', 'terrain_end'];

for (const format of FORMATS) {
  test(`E1. ${format}: every trigger read from the log is seen`, () => {
    const seen = watch(format);
    assert.deepStrictEqual(LOG_EVENTS.filter(type => !seen.has(type)), []);
  });
}

test('E3. one heal and one hit are each reported once', () => {
  const f = field('singles', null, {holder: {hp: '60'}, holderMoves: ['recover'], foeMoves: ['tackle']});
  const count = {};
  stars.observe(f.battle, ev => { count[ev.type] = (count[ev.type] || 0) + 1; });
  turn(f.battle);
  assert.deepStrictEqual([count.healed, count.hit], [1, 1]);
});

test('E2. raid: a hit on the boss is seen, though its damage goes to the shared pool', () => {
  const seen = watch('raid');
  assert.ok(seen.get('hit').has('Steelix') || seen.get('hit').has('Dragonite'), [...seen.get('hit')].join(', '));
});

// ================================ the new triggers driving a rule ==================================================
// The catalog's own stars do not use these yet, so a test lends one a different trigger or effect for its own length.

function lend(changes, run) {
  const kept = changes.map(([key]) => stars.STARS[key].base);
  changes.forEach(([key, data]) => { stars.STARS[key].base = data; });
  try { run(); } finally { changes.forEach(([key], i) => { stars.STARS[key].base = kept[i]; }); }
}

test('R1. a critical hit fires its rule after the damage has landed, not halfway through it', () => {
  lend([['on_knockout', {on: ['dealt_crit'], who: 'me'}]], () => {
    const f = field('singles', ['on_knockout', 'speed_up'], {holderMoves: ['frostbreath']});
    turn(f.battle);
    const at = pattern => f.battle.log.findIndex(line => pattern.test(line));
    assert.ok(at(/^\|-crit\|/) >= 0 && at(/^\|-damage\|p2a/) > at(/^\|-crit\|/), 'the log says critical before the damage');
    assert.ok(at(/constellation lights up/) > at(/^\|-damage\|p2a/), 'and the rule waited');
    boosts(f.holder, {spe: 1});
  });
});

test('R2. a rule that sets itself off stops after two links', () => {
  lend([['on_knockout', {on: ['healed'], who: 'me'}], ['speed_up', [{op: 'heal', to: 'self', pct: 8}]]], () => {
    const f = field('singles', ['on_knockout', 'speed_up', 'second_fire_ascended'], {holder: {hp: '20'}, holderMoves: ['recover']});
    turn(f.battle);
    assert.strictEqual(lights(f.battle), 2);
  });
});

test('R3. a move trigger can ask what kind of move it was', () => {
  for (const [category, wanted] of [['Status', 1], ['Physical', 0]]) {
    lend([['on_knockout', {on: ['move'], who: 'me', move: {category}}]], () => {
      const f = field('singles', ['on_knockout', 'speed_up']);
      turn(f.battle);
      assert.strictEqual(lights(f.battle), wanted, category);
    });
  }
});

test('R4. a turn-count trigger waits for its turn', () => {
  lend([['on_knockout', {on: ['turn_end'], who: 'any', every: 3}]], () => {
    const f = field('singles', ['on_knockout', 'speed_up']);
    turn(f.battle);
    turn(f.battle);
    assert.strictEqual(lights(f.battle), 0, 'not on turns one and two');
    turn(f.battle);
    assert.strictEqual(lights(f.battle), 1, 'on turn three');
  });
});

test('R5. raid: a boss shrugs off sleep from a star; a foe in singles does not', () => {
  lend([['speed_up', [{op: 'status', to: 'foe', id: 'slp'}]]], () => {
    for (const [format, wanted] of [['singles', 'slp'], ['raid', '']]) {
      const f = field(format, ['on_low_hp', 'speed_up'], {holder: LOW});
      turn(f.battle);
      assert.strictEqual(lights(f.battle), 1);
      assert.strictEqual(f.foe.status, wanted, format);
    }
  });
});

// ===================================================================================================================

test('Z. nothing was caught and swallowed along the way', () => assert.deepStrictEqual(stars.faults, []));

const only = args.indexOf('--only') >= 0 ? args[args.indexOf('--only') + 1] : null;
let failed = 0, ran = 0;
const realLog = console.log;
console.log = (...parts) => { if (!String(parts[0]).startsWith('[AscensionLib] Applied')) realLog(...parts); };
for (const {name, run} of tests) {
  if (only && !name.startsWith(only)) continue;
  ran++;
  try { run(); console.log('  ok   ' + name); } catch (err) { failed++; console.log('  FAIL ' + name + '\n       ' + (err && err.message)); }
}
console.log(failed ? `\n${failed} of ${ran} failed` : `\nall ${ran} passed`);
process.exit(failed ? 1 : 0);
