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
  // one rule is the holder's; an object gives a rule to each Pokemon it names
  const byMon = Array.isArray(rule) ? {[HOLDER]: rule} : rule;
  const ascensionFx = rule ? {v: 1, mons: Object.fromEntries(Object.entries(byMon).map(([uuid, ids]) => [uuid, ids.map(star => ({i: 'star_' + star, p: 1}))]))}
    : undefined;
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

// ---- batch A's Thens -------------------------------------------------------------------------------------------------

const field_ = (kind, id, turnsLeft) => f => {
  assert.strictEqual(f.battle.field[kind], id);
  if (turnsLeft !== undefined) assert.strictEqual(f.battle.field[kind + 'State'].duration, turnsLeft, 'turns left');
};
const all = (...checks) => (f, hp) => checks.forEach(check => check(f, hp));
/** What happens to a lone foe, and what happens instead to a boss that a raid shares (the fields with a partner). */
const unlessShared = (open, boss) => (f, hp) => (f.partner ? boss : open)(f, hp);
const stat = (who, wanted) => f => { if (f[who]) boosts(f[who], wanted); };
const ailment = (who, wanted) => f => { if (f[who]) assert.strictEqual(f[who].status, wanted, who + ' status'); };
const hpOf = (who, percent) => (f, hp) => share(f[who], hp[who], percent);
/** The foe was hurt: a boss's damage is logged against the raid's pool rather than taken off the simulator's copy. */
const foeHurt = percent => (f, hp) => {
  if (f.partner) assert.ok(f.battle.log.some(line => line.startsWith('|-raiddamage|p3a')), 'the boss was hurt');
  else share(f.foe, hp.foe, -percent);
};
/** The holder gained this share of the FOE's max HP, or lost the drink to it. */
const drunk = percent => (f, hp) => assert.strictEqual(f.holder.hp - hp.holder, Math.floor(f.foe.maxhp * percent / 100), 'drunk');

for (const [star, weather, loss] of [
  ['set_sun', 'sunnyday', [hpOf('holder', -10), stat('foe', {spa: -1})]],
  ['set_sand', 'sandstorm', [stat('holder', {spd: -1}), stat('foe', {accuracy: -1})]],
  ['set_snow', 'snow', [stat('holder', {spe: -1}), null]],
]) {
  THEN[star] = field_('weather', weather, 4);
  THEN[star + '_warped'] = all(field_('weather', weather, 9), loss[0]);
  THEN[star + '_inverted'] = all(field_('weather', ''), loss[1] || hpOf('holder', 6));
  THEN[star + '_ascended'] = field_('weather', weather, 0);
}
for (const [star, terrain, loss] of [
  ['set_electric', 'electricterrain', [hpOf('holder', -10), stat('foe', {spe: -1})]],
  ['set_grass', 'grassyterrain', [stat('holder', {def: -1}), stat('foe', {def: -1})]],
  ['set_mist', 'mistyterrain', [stat('holder', {spa: -2}), stat('foe', {spd: -1})]],
  ['set_psychic', 'psychicterrain', [stat('holder', {spd: -1}), stat('foe', {spa: -1})]],
]) {
  THEN[star] = field_('terrain', terrain, 4);
  THEN[star + '_warped'] = all(field_('terrain', terrain, 9), loss[0]);
  THEN[star + '_inverted'] = all(field_('terrain', ''), loss[1]);
  THEN[star + '_ascended'] = field_('terrain', terrain, 0);
}
// the holder starts at -1 Special Attack, the foe at +2 Attack, the partner at +1 Attack
THEN.attack_up = all(stat('holder', {atk: 1}), stat('partner', {atk: 1}), stat('foe', {atk: 2}));
THEN.attack_up_warped = stat('holder', {atk: 2, spd: -1});
THEN.attack_up_inverted = all(stat('holder', {atk: 0}), stat('foe', {atk: 1}));
THEN.attack_up_ascended = all(stat('holder', {atk: 1}), stat('partner', {atk: 2}));
THEN.special_up = all(stat('holder', {spa: 0}), stat('partner', {spa: 0}));
THEN.special_up_warped = stat('holder', {spa: 1, def: -1});
THEN.special_up_inverted = all(stat('holder', {spa: -1}), stat('foe', {spa: -1}));
THEN.special_up_ascended = all(stat('holder', {spa: 0}), stat('partner', {spa: 1}));
THEN.defense_up = all(stat('holder', {def: 1}), stat('partner', {def: 0}));
THEN.defense_up_warped = stat('holder', {def: 2, spe: -1});
THEN.defense_up_inverted = all(stat('holder', {def: 0}), stat('foe', {def: -1}));
THEN.defense_up_ascended = all(stat('holder', {def: 1}), stat('partner', {def: 1}));
THEN.ward_up = all(stat('holder', {spd: 1}), stat('partner', {spd: 0}));
THEN.ward_up_warped = stat('holder', {spd: 2, atk: -1});
THEN.ward_up_inverted = all(stat('holder', {spd: 0}), stat('foe', {spd: -1}));
THEN.ward_up_ascended = all(stat('holder', {spd: 1}), stat('partner', {spd: 1}));

THEN.burn_foe = ailment('foe', 'brn');
THEN.burn_foe_warped = all(ailment('foe', 'brn'), hpOf('holder', -10), (f, hp) => {
  // the burn takes its own sixteenth at the end of the turn, on top of the star's 6%
  if (f.partner) return foeHurt(6)(f, hp);
  assert.strictEqual(hp.foe - f.foe.hp, Math.floor(f.foe.maxhp * 6 / 100) + Math.floor(f.foe.maxhp / 16), 'foe HP');
});
THEN.burn_foe_inverted = all(ailment('foe', ''), f => assert.strictEqual(f.holder.status, 'brn'));
THEN.burn_foe_ascended = ailment('foe', 'brn');
// a boss cannot be paralyzed, so in a raid only the rest of each version lands
const paralysed = f => {
  assert.strictEqual(f.foe.status, f.partner ? '' : 'par');
  boosts(f.foe, {spe: f.partner ? -1 : 0});   // a boss loses a Speed stage instead
};
THEN.paralyze_foe = paralysed;
THEN.paralyze_foe_warped = all(paralysed, foeHurt(6), stat('holder', {spe: -1}));
THEN.paralyze_foe_inverted = all(ailment('holder', ''), stat('holder', {spe: 1}), ailment('foe', ''));
THEN.paralyze_foe_ascended = paralysed;
THEN.poison_foe = all(ailment('foe', 'psn'), ailment('holder', ''));
THEN.poison_foe_warped = all(ailment('foe', 'tox'), ailment('holder', 'psn'));
THEN.poison_foe_inverted = all(ailment('foe', ''), ailment('holder', 'psn'));
THEN.poison_foe_ascended = ailment('foe', 'tox');
THEN.cleanse = ailment('holder', '');
THEN.cleanse_warped = all(ailment('holder', ''), unlessShared(ailment('foe', ''), ailment('foe', 'brn')));
THEN.cleanse_inverted = all(ailment('holder', ''), ailment('foe', 'brn'));
THEN.cleanse_ascended = all(ailment('holder', ''), ailment('partner', ''));
// 6% of Snorlax's 235 HP; the holder's own 9 when the foe does the drinking
THEN.drain = all(drunk(6), foeHurt(6));
THEN.drain_warped = all(drunk(12), foeHurt(12), stat('holder', {def: -1}));
THEN.drain_inverted = hpOf('holder', -6);
THEN.drain_ascended = all(drunk(6), (f, hp) => { if (f.partner) share(f.partner, hp.partner, 3); });

// ---- batch B's Thens -------------------------------------------------------------------------------------------------

const has = (who, id) => f => { if (f[who]) assert.ok(f[who].volatiles[id], who + ' has ' + id); };
const lacks = (who, id) => f => { if (f[who]) assert.ok(!f[who].volatiles[id], who + ' is free of ' + id); };
/** What a boss shrugs off leaves something else: `onFoe` in singles, `onBoss` in a raid. */
const orBoss = (onFoe, onBoss) => (f, hp) => (f.partner ? onBoss : onFoe)(f, hp);
const onSide = (who, id, there = true) => f => { if (f[who]) assert.strictEqual(!!f[who].side.sideConditions[id], there, `${id} on ${who}'s side`); };
const sideTurns = (id, turns) => f => assert.strictEqual(f.holder.side.sideConditions[id].duration, turns, id + ' turns');
const room = turns => f => {
  const state = f.battle.field.pseudoWeather.trickroom;
  if (turns === null) return assert.ok(!state, 'the room is square again');
  assert.strictEqual(state.duration, turns, 'trick room turns');
};
const said = pattern => f => assert.ok(f.battle.log.some(line => pattern.test(line)), 'the log says ' + pattern);
/** How much easier a critical hit comes to this Pokemon: the ratio it would roll with, starting from 1. */
const crit = (who, ratio) => f => {
  if (!f[who]) return;
  const other = who === 'foe' ? f.holder : f.foe;
  assert.strictEqual(f.battle.runEvent('ModifyCritRatio', f[who], other, f.battle.dex.getActiveMove('tackle'), 1), ratio, who + ' crit ratio');
};
const substitute = hp => f => assert.strictEqual(f.holder.volatiles.substitute && f.holder.volatiles.substitute.hp, hp, 'substitute');

THEN.focus_up = all(crit('holder', 2), crit('partner', 1), crit('foe', 1));
THEN.focus_up_warped = all(crit('holder', 3), unlessShared(crit('foe', 3), crit('foe', 1)));
THEN.focus_up_inverted = all(onSide('holder', 'luckychant'), onSide('partner', 'luckychant'), onSide('foe', 'luckychant', false));
THEN.focus_up_ascended = all(crit('holder', 2), crit('partner', 2), crit('foe', 1));
THEN.snare = all(stat('foe', {spe: -1}), stat('holder', {spe: 0}));
THEN.snare_warped = all(stat('foe', {spe: -2}), stat('holder', {spe: -1}));
THEN.snare_inverted = all(stat('holder', {spe: 0, spa: -1}), stat('foe', {spe: 0}));
THEN.snare_ascended = stat('foe', {spe: -1});
// the seed's own drink comes at the end of the turn: an eighth of the foe's health, to the holder
THEN.leech_seed = all(has('foe', 'leechseed'), (f, hp) => assert.ok(f.holder.hp > hp.holder, 'the holder was fed'));
THEN.leech_seed_warped = all(has('foe', 'leechseed'), has('holder', 'leechseed'));
THEN.leech_seed_inverted = all(lacks('holder', 'leechseed'), lacks('foe', 'leechseed'));
THEN.leech_seed_ascended = has('foe', 'leechseed');
THEN.regrowth = hpOf('holder', 6);
THEN.regrowth_warped = all(hpOf('holder', 12), has('holder', 'trapped'));
THEN.regrowth_inverted = all(foeHurt(6), hpOf('holder', 6 - 6));
THEN.regrowth_ascended = hpOf('holder', 6);
THEN.slumber = orBoss(ailment('foe', 'slp'), all(ailment('foe', ''), stat('foe', {atk: 1})));
THEN.slumber_warped = all(orBoss(ailment('foe', 'slp'), all(ailment('foe', ''), stat('foe', {atk: 1}))), ailment('holder', 'slp'));
THEN.slumber_inverted = all(ailment('holder', 'slp'), hpOf('holder', 50), ailment('foe', ''));
THEN.slumber_ascended = all(stat('foe', {def: -1}), orBoss(ailment('foe', 'slp'), all(ailment('foe', ''), stat('foe', {atk: 1}))));
const frozen = orBoss(said(/^\|-status\|p2a.*\|frz/), all(ailment('foe', ''), stat('foe', {spa: -1})));
const stillFrozen = orBoss(ailment('foe', 'frz'), all(ailment('foe', ''), stat('foe', {spa: -1})));
THEN.deep_freeze = frozen;
THEN.deep_freeze_warped = all(stillFrozen, hpOf('holder', -20));
// a move still to come this turn is the one lost; otherwise it is the next turn's
THEN.deep_freeze_inverted = all(stat('holder', {def: 2}), ailment('foe', ''), f => {
  turn(f.battle);
  said(/^\|cant\|p1a[^|]*\|recharge/)(f);
});
THEN.deep_freeze_ascended = all(stillFrozen, hpOf('holder', 0));
THEN.daze = all(has('foe', 'confusion'), lacks('holder', 'confusion'));
THEN.daze_warped = all(has('foe', 'confusion'), has('holder', 'confusion'));
THEN.daze_inverted = all(lacks('holder', 'confusion'), stat('holder', {atk: 1}), lacks('foe', 'confusion'));
THEN.daze_ascended = has('foe', 'confusion');
THEN.jeer = all(has('foe', 'taunt'), lacks('holder', 'taunt'));
THEN.jeer_warped = all(has('foe', 'taunt'), has('holder', 'taunt'));
THEN.jeer_inverted = all(lacks('holder', 'taunt'), lacks('foe', 'taunt'));
THEN.jeer_ascended = f => assert.strictEqual(f.foe.volatiles.taunt.duration, 0, 'it does not wear off');
const encored = orBoss(all(has('foe', 'encore'), stat('foe', {spe: 0})), all(lacks('foe', 'encore'), stat('foe', {spe: -1})));
THEN.encore = encored;
THEN.encore_warped = all(encored, has('holder', 'encore'));
THEN.encore_inverted = all(has('foe', 'torment'), lacks('holder', 'torment'));
THEN.encore_ascended = orBoss(f => assert.strictEqual(f.foe.volatiles.encore.duration, 0), stat('foe', {spe: -1}));
const trapped = orBoss(all(has('foe', 'trapped'), stat('foe', {spe: 0})), all(lacks('foe', 'trapped'), stat('foe', {spe: -1})));
THEN.shackle = all(trapped, lacks('holder', 'trapped'));
THEN.shackle_warped = all(trapped, has('holder', 'trapped'));
THEN.shackle_inverted = all(lacks('holder', 'trapped'), stat('holder', {spe: 1}));
THEN.shackle_ascended = all(orBoss(has('foe', 'trapped'), lacks('foe', 'trapped')), foeHurt(6));
THEN.tailwind = all(onSide('holder', 'tailwind'), onSide('partner', 'tailwind'), onSide('foe', 'tailwind', false), sideTurns('tailwind', 3));
THEN.tailwind_warped = all(sideTurns('tailwind', 7), onSide('partner', 'tailwind'), hpOf('holder', -10));
THEN.tailwind_inverted = all(onSide('foe', 'tailwind', false), onSide('foe', 'reflect', false), onSide('holder', 'tailwind', false));
THEN.tailwind_ascended = all(onSide('holder', 'tailwind'), sideTurns('tailwind', 0));
THEN.slow_room = room(4);
THEN.slow_room_warped = all(room(9), hpOf('holder', -10));
THEN.slow_room_inverted = room(null);
THEN.slow_room_ascended = room(0);
// how much damage each wall takes off is measured below (A24): here, that it is up, and whose it is
THEN.iron_wall = all(onSide('holder', 'reflect'), onSide('partner', 'reflect', false), onSide('foe', 'reflect', false));
THEN.iron_wall_warped = said(/hardened against physical/);
THEN.iron_wall_inverted = said(/laid open to physical/);
THEN.iron_wall_ascended = all(onSide('holder', 'reflect'), sideTurns('reflect', 0));
THEN.smoked_glass = all(onSide('holder', 'lightscreen'), onSide('partner', 'lightscreen', false), onSide('foe', 'lightscreen', false));
THEN.smoked_glass_warped = said(/hardened against special/);
THEN.smoked_glass_inverted = said(/laid open to special/);
THEN.smoked_glass_ascended = all(onSide('holder', 'lightscreen'), sideTurns('lightscreen', 0));
const rocks = orBoss(all(onSide('foe', 'stealthrock'), stat('foe', {def: 0})), stat('foe', {def: -1}));
THEN.rockfall = all(rocks, onSide('holder', 'stealthrock', false));
THEN.rockfall_warped = all(rocks, onSide('holder', 'stealthrock'), onSide('partner', 'stealthrock'));
THEN.rockfall_inverted = orBoss(all(onSide('foe', 'stickyweb'), stat('foe', {spe: 0})), stat('foe', {spe: -1}));
// a boss never switches in, so nothing is laid on its side at all
THEN.rockfall_ascended = all(rocks, orBoss(onSide('foe', 'spikes'), all(stat('foe', {def: -1}), onSide('foe', 'spikes', false))));
THEN.sweep = all(onSide('holder', 'stealthrock', false), onSide('foe', 'stealthrock', false));
THEN.sweep_warped = all(onSide('holder', 'stealthrock', false), onSide('foe', 'stealthrock', false));
THEN.sweep_inverted = all(onSide('holder', 'stealthrock', false), orBoss(onSide('foe', 'stealthrock'), onSide('foe', 'stealthrock', false)));
THEN.sweep_ascended = all(onSide('holder', 'stealthrock', false), f => {
  f.holder.side.addSideCondition('spikes', f.foe);
  onSide('holder', 'spikes', false)(f);
});
THEN.decoy = all(substitute(38), hpOf('holder', -25));
THEN.decoy_warped = all(substitute(76), hpOf('holder', -35));
THEN.decoy_inverted = lacks('foe', 'substitute');
THEN.decoy_ascended = all(substitute(38), hpOf('holder', 0));

// ---- batch C's Thens -------------------------------------------------------------------------------------------------

/** These wait for something, so their rows play on: both sides know the whole list of moves. */
const BATCH_C = ['thick_hide', 'thorns', 'sap', 'pickpocket', 'nullify', 'heist', 'soak', 'haunt', 'brace', 'overcharge', 'true_aim'];
const inBatchC = star => BATCH_C.includes(star.replace(/_(warped|inverted|ascended)$/, ''));

/** One more turn: the holder's move and the foe's, by name. */
function trade(f, mine, theirs) {
  const sides = f.battle.sides, boss = sides.length - 1;
  if (!f.partner) return turn(f.battle, 'move ' + mine, 'move ' + theirs);
  sides[boss].clearChoice();
  f.battle.choose(sides[boss].id, 'move ' + theirs + (['splash', 'haze', 'raindance', 'swordsdance'].includes(theirs) ? '' : ' -2'));
  f.battle.choose(sides[0].id, 'move ' + mine);
  f.battle.choose(sides[1].id, 'move splash');
}
/** Four hits in a row, each weighed against the fourth, by when whatever was waiting has been spent. */
const weighs = (from, to, move, ...wanted) => f => {
  if (!f[to] || !f[from]) return;
  const rolls = [0, 1, 2, 3].map(() => f.battle.actions.modifyDamage(1000, f[from], f[to], f.battle.dex.getActiveMove(move)));
  wanted.forEach((want, i) => {
    const got = rolls[i] / rolls[3];
    assert.ok(got > want * 0.84 && got < want * 1.19, `${move} on ${to}, hit ${i + 1}: weighs ${got.toFixed(2)}, not ${want}`);
  });
};
/** What this Pokemon's next moves would need to roll, one after another, for a move that is 50% accurate. */
const rolls = (who, ...wanted) => f => {
  const other = who === 'foe' ? f.holder : f.foe;
  assert.deepStrictEqual(wanted.map(() => f.battle.runEvent('Accuracy', other, f[who], f.battle.dex.getActiveMove('inferno'), 50)), wanted, who + ' accuracy');
};
const count = (f, pattern) => f.battle.log.filter(line => pattern.test(line)).length;
const PRICK = /is pricked by the thorns/;
const item = (who, wanted) => f => assert.strictEqual(f[who].item, wanted, who + ' item');
const types = (who, wanted) => f => { if (f[who]) assert.deepStrictEqual(f[who].getTypes(), wanted, who + ' types'); };
const ability = (who, wanted) => f => assert.strictEqual(f[who].ability, wanted, who + ' ability');
/** Cobblemon moves a real item only when a message says one moved, so a star's doing is only ever told in words. */
const silent = f => assert.ok(!f.battle.log.some(line => /^\|-(end)?item\|/.test(line)), 'no item message');
/** The holder is left on 1 HP and takes a Seismic Toss. */
const tossed = f => { f.holder.hp = 1; trade(f, 'splash', 'seismictoss'); };
const stands = f => { tossed(f); assert.ok(f.holder.hp >= 1 && !f.holder.fainted, 'still standing'); };
const falls = f => { tossed(f); assert.ok(f.holder.fainted, 'it fell'); };

THEN.thick_hide = weighs('foe', 'holder', 'thundershock', 0.5, 1, 1);
THEN.thick_hide_warped = all(stat('holder', {spe: -1}), weighs('foe', 'holder', 'thundershock', 0.5, 0.5, 1));
THEN.thick_hide_inverted = all(weighs('foe', 'holder', 'thundershock', 1, 1, 1), weighs('holder', 'foe', 'aurasphere', 1.5, 1, 1));
THEN.thick_hide_ascended = all(weighs('foe', 'holder', 'thundershock', 0.5, 1, 1), weighs('foe', 'partner', 'aurasphere', 0.5, 1, 1));
const whole = f => { f.holder.hp = f.holder.maxhp; };
THEN.thorns = all(whole, f => {
  trade(f, 'splash', 'watergun');
  assert.strictEqual(count(f, PRICK), 0, 'water never touches');
  trade(f, 'splash', 'tackle');
  if (!f.partner) assert.strictEqual(f.foe.maxhp - f.foe.hp, Math.floor(f.foe.maxhp * 12 / 100), 'pricked for 12%');
  trade(f, 'splash', 'tackle');
  assert.strictEqual(count(f, PRICK), 1, 'only the next touch');
});
THEN.thorns_warped = all(hpOf('holder', -10), whole, f => {
  trade(f, 'splash', 'tackle');
  if (!f.partner) assert.strictEqual(f.foe.maxhp - f.foe.hp, Math.floor(f.foe.maxhp * 24 / 100), 'pricked for 24%');
  assert.strictEqual(count(f, PRICK), 1);
});
THEN.thorns_inverted = all(whole, f => {
  trade(f, 'splash', 'tackle');
  assert.strictEqual(count(f, PRICK), 0, 'being touched does nothing');
  trade(f, 'tackle', 'splash');
  assert.strictEqual(count(f, PRICK), 1, 'touching does');
});
THEN.thorns_ascended = all(whole, f => {
  trade(f, 'splash', 'tackle');
  whole(f);
  trade(f, 'splash', 'tackle');
  assert.strictEqual(count(f, PRICK), 2, 'every touch');
});

const pp = (who, id) => f => f[who].moveSlots.find(slot => slot.id === id).pp;
const left = (who, wanted) => f => assert.strictEqual(pp(who, 'splash')(f), wanted, who + ' Splash PP');
// 16 each, one spent on this turn's Splash
THEN.sap = all(left('foe', 7), left('holder', 15));
THEN.sap_warped = all(left('foe', 7), left('holder', 7));
THEN.sap_inverted = all(left('holder', 15), left('foe', 15));
THEN.sap_ascended = f => assert.deepStrictEqual(f.foe.moveSlots.filter(slot => slot.pp !== (slot.id === 'splash' ? 7 : 8)).map(slot => slot.id), []);

THEN.pickpocket = all(item('foe', ''), stat('foe', {def: 0}), said(/Leftovers is knocked away/), silent);
THEN.pickpocket_warped = all(item('foe', ''), item('holder', ''), silent);
THEN.pickpocket_inverted = all(item('holder', 'leftovers'), said(/Leftovers comes back/), silent);
THEN.pickpocket_ascended = all(item('holder', 'leftovers'), item('foe', ''), said(/takes .*Leftovers/), silent);

THEN.nullify = all(has('foe', 'gastroacid'), lacks('holder', 'gastroacid'), stat('foe', {def: 0}));
THEN.nullify_warped = all(has('foe', 'gastroacid'), has('holder', 'gastroacid'));
THEN.nullify_inverted = all(ability('holder', 'thickfat'), lacks('foe', 'gastroacid'));
THEN.nullify_ascended = all(has('foe', 'gastroacid'), stat('foe', {def: -1}));

THEN.heist = all(stat('holder', {atk: 2, spa: -1}), stat('foe', {atk: 0}));
THEN.heist_warped = all(stat('holder', {atk: 2, spa: 0}), stat('foe', {atk: 0, spa: -1}));
THEN.heist_inverted = all(stat('holder', {spa: 0}), stat('foe', {atk: 2, spa: -1}));
THEN.heist_ascended = all(stat('holder', {atk: 2, spd: 1}), stat('foe', {atk: 0}));

// a boss keeps its types: a new immunity would wall the rest of the raid
const kept = all(types('foe', ['Normal']), stat('foe', {spd: -1}));
THEN.soak = orBoss(all(types('foe', ['Water']), stat('foe', {spd: 0})), kept);
THEN.soak_warped = all(orBoss(types('foe', ['Water']), kept), types('holder', ['Water']));
THEN.soak_inverted = all(types('holder', ['Water']), stat('holder', {spd: 1}), types('foe', ['Normal']));
THEN.soak_ascended = all(stat('foe', {spd: -1}), orBoss(types('foe', ['Water']), types('foe', ['Normal'])));
THEN.haunt = orBoss(all(types('foe', ['Normal', 'Ghost']), stat('foe', {spd: 0})), kept);
THEN.haunt_warped = all(orBoss(types('foe', ['Normal', 'Ghost']), kept), types('holder', ['Water', 'Ghost']));
THEN.haunt_inverted = all(types('holder', ['Water', 'Ghost']), types('foe', ['Normal']));
THEN.haunt_ascended = all(stat('foe', {spd: -1}), orBoss(types('foe', ['Normal', 'Ghost']), types('foe', ['Normal'])));

THEN.brace = all(stands, said(/holds on!/), falls);
THEN.brace_warped = all(item('holder', ''), silent, stands, stands, falls);
THEN.brace_inverted = (f, hp) => {
  falls(f);
  if (f.partner) assert.ok(f.battle.log.some(line => line.startsWith('|-raiddamage|p3a')), 'the boss was hurt');
  else share(f.foe, hp.foe, -25);
};
THEN.brace_ascended = f => {
  stands(f);
  assert.strictEqual(f.holder.hp, 1 + Math.floor(f.holder.maxhp * 8 / 100), 'recovered');
};

THEN.overcharge = weighs('holder', 'foe', 'watergun', 1.5, 1, 1);
THEN.overcharge_warped = all(hpOf('holder', -10), weighs('holder', 'foe', 'watergun', 2, 1, 1));
THEN.overcharge_inverted = weighs('foe', 'holder', 'watergun', 0.5, 1, 1);
THEN.overcharge_ascended = weighs('holder', 'foe', 'watergun', 1.5, 1.5, 1);

THEN.true_aim = all(rolls('holder', true, 50), rolls('foe', 50));
THEN.true_aim_warped = all(rolls('holder', true, 50), unlessShared(rolls('foe', true, 50), rolls('foe', 50, 50)));
THEN.true_aim_inverted = all(rolls('foe', 30, 50), rolls('holder', 50));
THEN.true_aim_ascended = rolls('holder', true, true, true);

/** What a Then needs in place before it can show anything. */
const burn = mon => mon.setStatus('brn');
const SETUP = {
  set_rain_inverted: f => f.battle.field.setWeather('raindance', f.foe),
  set_sun_inverted: f => f.battle.field.setWeather('raindance', f.foe),
  set_sand_inverted: f => f.battle.field.setWeather('raindance', f.foe),
  set_snow_inverted: f => f.battle.field.setWeather('raindance', f.foe),
  set_electric_inverted: f => f.battle.field.setTerrain('grassyterrain', f.foe),
  set_grass_inverted: f => f.battle.field.setTerrain('electricterrain', f.foe),
  set_mist_inverted: f => f.battle.field.setTerrain('electricterrain', f.foe),
  set_psychic_inverted: f => f.battle.field.setTerrain('electricterrain', f.foe),
  paralyze_foe_inverted: f => f.holder.setStatus('par'),
  cleanse: f => burn(f.holder),
  cleanse_warped: f => { burn(f.holder); burn(f.foe); },
  cleanse_inverted: f => burn(f.holder),
  cleanse_ascended: f => { burn(f.holder); if (f.partner) burn(f.partner); },
  snare_inverted: f => { f.holder.boosts.spe = -2; },
  leech_seed_inverted: f => f.holder.addVolatile('leechseed', f.foe),
  daze_inverted: f => f.holder.addVolatile('confusion', f.foe),
  jeer_inverted: f => f.holder.addVolatile('taunt', f.foe),
  // an encore repeats the last move, so both need one behind them
  encore: f => moved(f), encore_warped: f => moved(f), encore_ascended: f => moved(f),
  shackle_inverted: f => f.holder.addVolatile('trapped', f.foe),
  tailwind_inverted: f => { f.foe.side.addSideCondition('tailwind', f.foe); f.foe.side.addSideCondition('reflect', f.foe); },
  slow_room_inverted: f => f.battle.field.addPseudoWeather('trickroom', f.foe),
  sweep: f => hazard(f.holder, f.foe),
  sweep_warped: f => { hazard(f.holder, f.foe); hazard(f.foe, f.holder); },
  sweep_inverted: f => hazard(f.holder, f.foe),
  sweep_ascended: f => hazard(f.holder, f.foe),
  decoy_inverted: f => f.foe.addVolatile('substitute', f.foe),
  sap: f => moved(f), sap_warped: f => moved(f), sap_ascended: f => moved(f),
  sap_inverted: f => { moved(f); f.holder.moveSlots[0].pp = 4; },
  pickpocket: f => f.foe.setItem('leftovers'),
  pickpocket_warped: f => { f.foe.setItem('leftovers'); f.holder.setItem('leftovers'); },
  pickpocket_inverted: f => { f.holder.lastItem = 'leftovers'; },
  pickpocket_ascended: f => f.foe.setItem('leftovers'),
  nullify: f => f.foe.setAbility('thickfat'), nullify_warped: f => { f.foe.setAbility('thickfat'); f.holder.setAbility('torrent'); },
  nullify_inverted: f => f.foe.setAbility('thickfat'), nullify_ascended: f => f.foe.setAbility('thickfat'),
  brace_warped: f => f.holder.setItem('leftovers'),
};
const moved = f => { for (const mon of [f.holder, f.foe]) mon.lastMove = f.battle.dex.getActiveMove('splash'); };
const hazard = (on, by) => on.side.addSideCondition('stealthrock', by);

test('T0. every Then in the catalog has a row here', () => {
  const ids = CATALOG.stars.filter(s => s.socket === 'then').flatMap(s => [s.id, ...s.variants.map(v => v.id)]);
  assert.deepStrictEqual(ids.filter(star => !THEN[star]), []);
});

for (const format of FORMATS) {
  for (const [star, check] of Object.entries(THEN)) {
    test(`T1. ${format}: ${star}`, () => {
      const moves = inBatchC(star) ? {holderMoves: EVERY, foeMoves: EVERY} : {};
      const f = field(format, ['on_low_hp', star], {holder: LOW, partner: {hp: '100'}, ...moves});
      assert.strictEqual(lights(f.battle), 0, 'nothing before the first turn');
      f.foe.boosts.atk = 2;
      f.holder.boosts.spa = -1;
      if (f.partner) f.partner.boosts.atk = 1;
      if (SETUP[star]) SETUP[star](f);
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

test('W3. raid: a Crown that fires once for the foe raises neither the shared boss nor the partner', () => {
  const f = field('raid', ['on_low_hp', 'speed_up', 'second_fire_inverted'], {holder: LOW});
  turn(f.battle);
  boosts(f.holder, {spe: 1});
  boosts(f.foe, {spe: 0});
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

// ================================ batch A: every When, set off by real moves =======================================

const EVERY = ['splash', 'tackle', 'thundershock', 'aurasphere', 'watergun', 'frostbreath', 'inferno', 'recover', 'protect', 'glare',
  'confuseray', 'refresh', 'growl', 'swordsdance', 'haze', 'seismictoss', 'quickattack', 'knockoff', 'raindance', 'electricterrain'];

/**
 * A battle described by what happens in it. `mine` and `theirs` are the holder and the foe (with `bench` teammates behind them), `turns` are
 * [holder's choice, foe's choice] pairs, and a faint is answered by sending in the next in line.
 */
function scene(format, rule, {mine = {}, theirs = {}, bench = [], foeBench = [], setup, seed = [1, 2, 3, 4]} = {}) {
  const member = (species, uuid, opts) => pack(species, uuid, EVERY, opts);
  const teams = [[member('Blastoise', HOLDER, mine), ...bench.map((opts, i) => member('Pikachu', id(5 + i), opts))].join(']')];
  if (format === 'raid') teams.push(pack('Snorlax', PARTNER, EVERY));
  teams.push([member(theirs.species || 'Snorlax', FOE, theirs), ...foeBench.map((opts, i) => member('Snorlax', id(7 + i), opts))].join(']'));
  const battle = start(format, teams, rule, seed);
  const sides = battle.sides;
  const holder = sides[0].active[0], foe = sides[sides.length - 1].active[0];
  if (format === 'raid' && theirs.hp) {   // a boss's health comes from the raid's pool
    battle.raidPool = {current: Number(theirs.hp), max: foe.maxhp};
    foe.hp = Number(theirs.hp);
  }
  if (setup) setup({battle, holder, foe});
  const play = (mineChoice, foeChoice) => {
    if (battle.ended) return;
    // in a raid the boss has to say which player it means; -2 is the first, the holder
    const aimed = ['tackle', 'thundershock', 'aurasphere', 'watergun', 'frostbreath', 'inferno', 'glare', 'confuseray', 'seismictoss', 'quickattack', 'knockoff'];
    const word = (c, boss) => (c.startsWith('switch') ? c : 'move ' + c + (boss && aimed.includes(c) ? ' -2' : ''));
    const boss = format === 'raid' ? sides.length - 1 : -1;
    const choose = i => {
      if (battle.ended) return;
      const choice = i === 0 ? mineChoice : i === sides.length - 1 ? foeChoice : 'splash';
      battle.choose(sides[i].id, word(choice, i === boss));
    };
    // a boss's move is picked for it as the turn opens and the last player's choice commits the turn, so its own goes in first
    if (boss >= 0) { sides[boss].clearChoice(); choose(boss); }
    sides.forEach((side, i) => { if (i !== boss) choose(i); });
    for (let again = 0; again < 3 && !battle.ended && battle.requestState === 'switch'; again++)
      sides.forEach(side => { if (side.activeRequest && side.activeRequest.forceSwitch) battle.choose(side.id, 'switch 2'); });
  };
  return {battle, holder, foe, play};
}

const two = [{}], idle = ['splash', 'splash'];
/** name -> [how the battle is set up, the turns, whether the last turn may be repeated until a move lands or misses] */
const SCENES = {
  idle: [{}, [idle]],
  idle3: [{bench: [{}, {}], foeBench: two}, [idle]],
  meOut: [{bench: two}, [['switch 2', 'splash']]],
  meFaint: [{mine: {hp: '1'}, bench: two}, [['splash', 'seismictoss']]],
  foeOut: [{foeBench: two}, [['splash', 'switch 2']]],
  firstHit: [{}, [['splash', 'tackle']]],
  foeFirstHit: [{}, [['tackle', 'splash']]],
  // from 140 of 235 (above half) Seismic Toss takes the foe below it
  toHalf: [{theirs: {hp: '140'}}, [['seismictoss', 'splash']]],
  superOnMe: [{}, [['splash', 'thundershock']]],
  superByMe: [{}, [['aurasphere', 'splash']]],
  resistOnMe: [{}, [['splash', 'watergun']]],
  resistByMe: [{theirs: {species: 'Lapras'}}, [['watergun', 'splash']]],
  critByMe: [{}, [['frostbreath', 'splash']], true],
  critOnMe: [{}, [['splash', 'frostbreath']], true],
  myMiss: [{}, [['inferno', 'splash']], true],
  foeMiss: [{}, [['splash', 'inferno']], true],
  myFail: [{}, [['recover', 'splash']]],
  blocked: [{}, [['protect', 'tackle']]],
  statusMe: [{}, [['splash', 'glare']]],
  statusFoe: [{}, [['glare', 'splash']]],
  confusedMe: [{}, [['splash', 'confuseray']]],
  cureMe: [{}, [['splash', 'glare'], ['refresh', 'splash']], true],
  cureFoe: [{}, [['glare', 'splash'], ['splash', 'refresh']], true],
  lowerMe: [{}, [['splash', 'growl']]],
  lowerFoe: [{}, [['growl', 'splash']]],
  raiseMe: [{}, [['swordsdance', 'splash']]],
  raiseFoe: [{}, [['splash', 'swordsdance']]],
  stripMe: [{}, [['swordsdance', 'splash'], ['splash', 'haze']]],
  stripFoe: [{}, [['splash', 'swordsdance'], ['haze', 'splash']]],
  tryFoe: [{setup: f => { f.foe.boosts.atk = 6; }}, [['splash', 'swordsdance']]],
  healMe: [{mine: {hp: '90'}}, [['recover', 'splash']]],
  healFoe: [{theirs: {hp: '120'}}, [['splash', 'recover']]],
  tryHeal: [{}, [['recover', 'splash']]],
  // Seismic Toss takes 50 HP: from 80 of 154 that is under a quarter, from 95 only under a third
  toQuarter: [{mine: {hp: '80'}}, [['splash', 'seismictoss']]],
  toThird: [{mine: {hp: '95'}}, [['splash', 'seismictoss']]],
  foeToQuarter: [{theirs: {hp: '100'}}, [['seismictoss', 'splash']]],
  lastMe: [{bench: [{hp: '1'}]}, [['switch 2', 'seismictoss']]],
  twoLeft: [{bench: [{hp: '1'}, {}]}, [['switch 2', 'seismictoss']]],
  lastFoe: [{theirs: {hp: '1'}, foeBench: two}, [['seismictoss', 'splash']]],
  trade: [{}, [['tackle', 'tackle']]],
  prioMe: [{}, [['quickattack', 'tackle']]],
  prioFoe: [{}, [['tackle', 'quickattack']]],
  rain: [{}, [['raindance', 'splash']]],
  terrain: [{}, [['electricterrain', 'splash']]],
  rainEnds: [{setup: f => { f.battle.field.setWeather('raindance', f.foe); f.battle.field.weatherState.duration = 1; }}, [idle]],
  terrainEnds: [{setup: f => { f.battle.field.setTerrain('electricterrain', f.foe); f.battle.field.terrainState.duration = 1; }}, [idle]],
  // out and back again, with and without something on the field that was there all along (set quietly: no line says it appeared)
  backIn: [{bench: two}, [['switch 2', 'splash'], ['switch 2', 'splash']]],
  backInRain: [{bench: two, setup: f => { f.battle.field.weather = 'raindance'; f.battle.field.weatherState = {id: 'raindance', duration: 9}; }},
    [['switch 2', 'splash'], ['switch 2', 'splash']]],
  backOnTerrain: [{bench: two, setup: f => {
    f.battle.field.terrain = 'electricterrain';
    f.battle.field.terrainState = {id: 'electricterrain', duration: 9};
  }}, [['switch 2', 'splash'], ['switch 2', 'splash']]],
  berryMe: [{mine: {hp: '80', item: 'sitrusberry'}}, [['splash', 'seismictoss']]],
  berryFoe: [{theirs: {hp: '140', item: 'sitrusberry'}}, [['seismictoss', 'splash']]],
  knockMe: [{mine: {item: 'leftovers'}}, [['splash', 'knockoff']]],
  knockFoe: [{theirs: {item: 'leftovers'}}, [['knockoff', 'splash']]],
  hurtTwice: [{}, [['splash', 'tackle'], ['splash', 'tackle']]],
  hitTwice: [{}, [['tackle', 'splash'], ['tackle', 'splash']]],
};

/** How often the rule lit in a scene. A move that only sometimes does the thing is used again until it has. */
function lit(format, star, name) {
  const [setup, turns, repeat] = SCENES[name];
  const s = scene(format, [star, 'speed_up'], setup);
  turns.forEach(t => s.play(...t));
  for (let i = 0; repeat && i < 25 && !lights(s.battle); i++) s.play(...turns[turns.length - 1]);
  return {count: lights(s.battle), battle: s.battle};
}

/** star -> [a scene that must light it, a scene that must not, the formats if not both] */
const ONLY = ['singles'];   // a lone boss never switches, and is its team's last Pokemon from the start
const RAID = ['raid'];
const LIGHTS = {
  on_switch_out: ['meOut', 'idle'], on_switch_out_warped: ['meFaint', 'idle'],
  on_switch_out_inverted: ['toHalf', 'meOut'], on_switch_out_ascended: ['meFaint', 'idle'],
  on_first_turn_warped: ['firstHit', null], on_first_turn_inverted: ['foeFirstHit', 'idle'],
  on_weakness_hit: ['superOnMe', 'resistOnMe'], on_weakness_hit_warped: ['resistOnMe', 'idle'],
  on_weakness_hit_inverted: ['resistOnMe', 'superOnMe'], on_weakness_hit_ascended: ['superByMe', 'idle'],
  on_weakness_found: ['superByMe', 'resistByMe'], on_weakness_found_warped: ['resistByMe', 'idle'],
  on_weakness_found_inverted: ['resistByMe', 'superByMe'], on_weakness_found_ascended: ['superOnMe', 'idle'],
  on_crit: ['critByMe', 'critOnMe'], on_crit_warped: ['myMiss', 'idle'],
  on_crit_inverted: ['critOnMe', 'critByMe'], on_crit_ascended: ['critOnMe', 'idle'],
  on_crit_taken: ['critOnMe', 'critByMe'], on_crit_taken_warped: ['superOnMe', 'idle'],
  on_crit_taken_inverted: ['critByMe', 'critOnMe'], on_crit_taken_ascended: ['critByMe', 'idle'],
  on_miss: ['myMiss', 'foeMiss'], on_miss_warped: ['myFail', 'idle'], on_miss_inverted: ['foeMiss', 'myMiss'],
  on_miss_ascended: ['myFail', 'idle'],
  on_dodge: ['foeMiss', 'myMiss'], on_dodge_warped: ['blocked', 'idle'], on_dodge_inverted: ['myMiss', 'foeMiss'],
  on_dodge_ascended: ['foeMiss', 'idle'],
  on_status: ['statusMe', 'statusFoe'], on_status_warped: ['confusedMe', 'idle'], on_status_inverted: ['cureMe', 'statusMe'],
  on_status_ascended: ['statusFoe', 'idle'],
  on_foe_status: ['statusFoe', 'statusMe'], on_foe_status_warped: ['statusMe', 'idle'],
  on_foe_status_inverted: ['cureFoe', 'statusFoe'], on_foe_status_ascended: ['statusFoe', 'statusMe'],
  on_stat_drop: ['lowerMe', 'lowerFoe'], on_stat_drop_warped: ['raiseFoe', 'raiseMe'],
  on_stat_drop_inverted: ['lowerFoe', 'lowerMe'], on_stat_drop_ascended: ['lowerFoe', 'idle'],
  on_foe_raise: ['raiseFoe', 'tryFoe'], on_foe_raise_warped: ['raiseMe', 'idle'], on_foe_raise_inverted: ['stripFoe', 'raiseFoe'],
  on_foe_raise_ascended: ['tryFoe', 'raiseMe'],
  on_stat_raise: ['raiseMe', 'raiseFoe'], on_stat_raise_warped: ['lowerMe', 'idle'], on_stat_raise_inverted: ['stripMe', 'raiseMe'],
  on_stat_raise_ascended: ['raiseFoe', 'idle'],
  on_heal: ['healMe', 'healFoe'], on_heal_warped: ['healFoe', 'idle'], on_heal_inverted: ['healFoe', 'healMe'],
  on_heal_ascended: ['tryHeal', 'idle'],
  on_quarter_hp: ['toQuarter', 'toThird'], on_quarter_hp_warped: ['toThird', 'idle'],
  on_quarter_hp_inverted: ['foeToQuarter', 'toQuarter'], on_quarter_hp_ascended: ['foeToQuarter', 'idle'],
  on_last_stand: ['lastMe', 'idle3'], on_last_stand_warped: ['twoLeft', 'idle3'],
  on_last_stand_inverted: ['lastFoe', 'idle3', ONLY], on_last_stand_ascended: ['lastFoe', 'idle3', ONLY],
  on_contact: ['firstHit', 'resistOnMe'], on_contact_warped: ['resistOnMe', 'idle'],
  on_contact_inverted: ['foeFirstHit', 'firstHit'], on_contact_ascended: ['firstHit', 'resistOnMe'],
  on_priority: ['prioMe', 'prioFoe'], on_priority_warped: ['prioMe', 'trade'], on_priority_inverted: ['prioFoe', 'prioMe'],
  on_priority_ascended: ['prioFoe', 'idle'],
  on_status_move: ['idle', 'trade'], on_status_move_warped: ['resistByMe', 'foeFirstHit'], on_status_move_inverted: ['foeFirstHit', 'trade'],
  on_status_move_ascended: ['idle', null],
  on_own_type: ['resistByMe', 'idle'], on_own_type_warped: ['idle', 'superByMe'], on_own_type_inverted: ['idle', 'resistByMe'],
  on_own_type_ascended: ['idle', null],
  on_weather: ['rain', 'idle'], on_weather_warped: ['terrain', 'idle'], on_weather_inverted: ['rainEnds', 'rain'],
  on_weather_ascended: ['backInRain', 'backIn'],
  on_terrain: ['terrain', 'rain'], on_terrain_warped: ['terrainEnds', 'idle'], on_terrain_inverted: ['terrainEnds', 'terrain'],
  on_terrain_ascended: ['backOnTerrain', 'backIn'],
  on_item_used: ['berryMe', 'knockMe'], on_item_used_warped: ['knockMe', 'berryFoe'], on_item_used_inverted: ['knockFoe', 'berryMe'],
  on_item_used_ascended: ['berryFoe', 'idle'],
  on_grudge: ['hurtTwice', 'firstHit'], on_grudge_warped: ['firstHit', 'idle'], on_grudge_inverted: ['hitTwice', 'foeFirstHit'],
  on_grudge_ascended: ['hurtTwice', 'firstHit'],
};
/** The same versions against a lone boss. */
const BOSS_LIGHTS = {
  on_last_stand_inverted: ['foeToQuarter', 'idle3', RAID], on_last_stand_ascended: ['foeToQuarter', 'idle3', RAID],
};
for (const [star, [yes, no, formats]] of [...Object.entries(LIGHTS), ...Object.entries(BOSS_LIGHTS)]) {
  for (const format of formats || FORMATS) {
    test(`A1. ${format}: ${star}`, () => {
      assert.strictEqual(lit(format, star, yes).count, 1, 'lights: ' + yes);
      if (no) assert.strictEqual(lit(format, star, no).count, 0, 'stays dark: ' + no);
    });
  }
}

/** star -> the turn at whose end it first lights in an uneventful battle (0: before the first turn; null: never) */
const ON_TURN = {
  on_first_turn: 1, on_first_turn_ascended: 0,
  on_third_turn: 3, on_third_turn_warped: 2, on_third_turn_inverted: 1, on_third_turn_ascended: 3,
  on_fifth_turn: 5, on_fifth_turn_warped: 3, on_fifth_turn_inverted: 5, on_fifth_turn_ascended: 5,
  on_roots: 3, on_roots_warped: 2, on_roots_inverted: 3, on_roots_ascended: 3,
};
for (const format of FORMATS) {
  for (const [star, wanted] of Object.entries(ON_TURN)) {
    test(`A2. ${format}: ${star}`, () => {
      const s = scene(format, [star, 'speed_up']);
      let seen = lights(s.battle) ? 0 : null;
      for (let t = 1; t <= 6 && seen === null; t++) {
        s.play(...idle);
        if (lights(s.battle)) seen = t;
      }
      assert.strictEqual(seen, wanted);
    });
  }
  test(`A3. ${format}: the first hit lights the warped bell before the turn is over`, () => {
    const {battle} = lit(format, 'on_first_turn_warped', 'firstHit');
    const at = pattern => battle.log.findIndex(line => pattern.test(line));
    assert.ok(at(/constellation lights up/) < at(/^\|upkeep/), 'it did not wait for the end of the turn');
  });
}

test('A0. every When in the catalog is tested', () => {
  const ids = CATALOG.stars.filter(s => s.socket === 'when').flatMap(s => [s.id, ...s.variants.map(v => v.id)]);
  assert.deepStrictEqual(ids.filter(star => !LIGHTS[star] && !(star in ON_TURN) && !WHEN[star]), []);
});

test('A4. a chosen switch: the one leaving acts before it goes', () => {
  const s = scene('singles', ['on_switch_out', 'set_sun'], {bench: two});
  s.play('switch 2', 'splash');
  assert.strictEqual(s.battle.field.weather, 'sunnyday');
});

test('A5. someone leaving cannot keep the weather up by staying: it runs its usual length', () => {
  const s = scene('singles', ['on_switch_out', 'set_sun_ascended'], {bench: two});
  s.play('switch 2', 'splash');
  assert.ok(s.battle.field.weather === 'sunnyday' && s.battle.field.weatherState.duration > 0);
});

test('A6. what lasts while I am in ends when I leave', () => {
  for (const [star, kind] of [['set_sun_ascended', 'weather'], ['set_mist_ascended', 'terrain']]) {
    const s = scene('singles', ['on_first_turn', star], {bench: two});
    s.play(...idle);
    assert.ok(s.battle.field[kind], star);
    s.play('switch 2', 'splash');
    assert.strictEqual(s.battle.field[kind], '', star);
  }
});

// ================================ batch A: every Twist =============================================================

/** Lights "+1 Speed" at once (the holder starts below half HP) with a twist, and plays quiet turns. */
function twisted(format, twist, {coin, hp = '60', turns = 1, then = 'speed_up', bench} = {}) {
  const real = stars.hooks.coin;
  if (coin !== undefined) stars.hooks.coin = () => coin;
  try {
    const s = scene(format, ['on_low_hp', then, twist], {mine: {hp}, bench});
    s.partner = format === 'raid' ? s.battle.sides[1].active[0] : null;
    for (let i = 0; i < turns; i++) s.play(...idle);
    return s;
  } finally {
    stars.hooks.coin = real;
  }
}
/** The holder's HP, having started at `from` of 154, moved by these percentages one after another. */
const holderHp = (s, ...percents) => assert.strictEqual(s.holder.hp,
  percents.reduce((hp, p) => hp + Math.sign(p) * Math.floor(154 * Math.abs(p) / 100), 60), 'holder HP');
const bossHurt = s => assert.ok(s.battle.log.some(line => line.startsWith('|-raiddamage|p3a')), 'the boss was hurt');
const foeLost = (s, percent) => (s.partner ? bossHurt(s) : assert.strictEqual(s.foe.hp, s.foe.maxhp - Math.floor(s.foe.maxhp * percent / 100), 'foe HP'));
// `theirs` is what a lone foe gains; a boss the raid shares (the scenes with a partner) is never raised
const spe = (s, mine, theirs = 0) => assert.deepStrictEqual([s.holder.boosts.spe, s.foe.boosts.spe], [mine, s.partner && theirs > 0 ? 0 : theirs], 'Speed');

const TWIST = {
  slow_fuse: f => { spe(twisted(f, 'slow_fuse', {turns: 2}), 0); spe(twisted(f, 'slow_fuse', {turns: 3}), 2); },
  slow_fuse_warped: f => { spe(twisted(f, 'slow_fuse_warped', {turns: 3}), 0); spe(twisted(f, 'slow_fuse_warped', {turns: 4}), 3); },
  slow_fuse_inverted: f => { spe(twisted(f, 'slow_fuse_inverted', {turns: 2}), 0, 1); spe(twisted(f, 'slow_fuse_inverted', {turns: 3}), 2, 1); },
  slow_fuse_ascended: f => { spe(twisted(f, 'slow_fuse_ascended'), 1); spe(twisted(f, 'slow_fuse_ascended', {turns: 3}), 3); },
  coin_flip: f => { spe(twisted(f, 'coin_flip', {coin: true}), 2); spe(twisted(f, 'coin_flip', {coin: false}), 0); },
  coin_flip_warped: f => {
    spe(twisted(f, 'coin_flip_warped', {coin: true}), 3);
    const s = twisted(f, 'coin_flip_warped', {coin: false});
    spe(s, 0); holderHp(s, -10);
  },
  coin_flip_inverted: f => { spe(twisted(f, 'coin_flip_inverted', {coin: true}), 1, 0); spe(twisted(f, 'coin_flip_inverted', {coin: false}), 0, 1); },
  coin_flip_ascended: f => { spe(twisted(f, 'coin_flip_ascended', {coin: true}), 2); spe(twisted(f, 'coin_flip_ascended', {coin: false}), 1); },
  sweet_finish: f => {
    const s = twisted(f, 'sweet_finish');
    boosts(s.holder, {spe: 1, spd: 1});   // Special Defense is Blastoise's best
  },
  sweet_finish_warped: f => boosts(twisted(f, 'sweet_finish_warped').holder, {spe: 0, spd: 2}),
  sweet_finish_inverted: f => { const s = twisted(f, 'sweet_finish_inverted'); boosts(s.foe, {atk: -1}); boosts(s.holder, {spd: 0}); },
  sweet_finish_ascended: f => {
    const s = twisted(f, 'sweet_finish_ascended');
    boosts(s.holder, {spd: 1});
    if (s.partner) boosts(s.partner, {atk: 1});
  },
  blood_price: f => { const s = twisted(f, 'blood_price'); spe(s, 2); holderHp(s, -15); },
  blood_price_warped: f => { const s = twisted(f, 'blood_price_warped'); spe(s, 3); holderHp(s, -30); },
  blood_price_inverted: f => {
    const s = twisted(f, 'blood_price_inverted', {coin: true});
    spe(s, 1); holderHp(s, 8);
    spe(twisted(f, 'blood_price_inverted', {coin: false}), 0);
  },
  blood_price_ascended: f => { const s = twisted(f, 'blood_price_ascended'); spe(s, 2); holderHp(s, -5); },
  aftercare: f => holderHp(twisted(f, 'aftercare'), 6),
  aftercare_warped: f => { const s = twisted(f, 'aftercare_warped'); holderHp(s, 12); boosts(s.holder, {def: -1}); },
  aftercare_inverted: f => {
    const s = twisted(f, 'aftercare_inverted', {bench: [{hp: '40'}]});
    holderHp(s);
    s.play('switch 2', 'splash');
    const next = s.battle.sides[0].active[0];
    assert.strictEqual(next.hp, 40 + Math.floor(next.maxhp * 6 / 100), 'the next one in recovers');
  },
  aftercare_ascended: f => {
    const s = twisted(f, 'aftercare_ascended');
    holderHp(s, 6);
  },
  backlash: f => foeLost(twisted(f, 'backlash'), 6),
  backlash_warped: f => { const s = twisted(f, 'backlash_warped'); foeLost(s, 12); holderHp(s, -12); },
  backlash_inverted: f => { const s = twisted(f, 'backlash_inverted'); holderHp(s, -6); boosts(s.holder, {atk: 1}); },
  backlash_ascended: f => foeLost(twisted(f, 'backlash_ascended'), 6),

  // a status move sets these off again and again, so what each firing is worth shows in the running total
  gathering: f => stages(repeating(f, 'gathering'), [1, 3, 6, 6]),
  gathering_warped: f => {
    const s = repeating(f, 'gathering_warped');
    stages(s, [1, 4, 6, 6]);
    assert.strictEqual(s.holder.hp, s.holder.maxhp - 3 * Math.floor(s.holder.maxhp / 10), 'paid three times');
  },
  gathering_inverted: f => withCoin(true, () => stages(repeating(f, 'gathering_inverted'), [2, 3, 4, 4])),
  gathering_ascended: f => stages(repeating(f, 'gathering_ascended'), [2, 5, 6, 6]),
  lingering: f => lingered(f, 'lingering', [0, 1, 1, 1]),
  lingering_warped: f => lingered(f, 'lingering_warped', [0, 1, 1, 2]),
  lingering_inverted: f => lingered(f, 'lingering_inverted', [0, 0, 1, 1]),
  lingering_ascended: f => lingered(f, 'lingering_ascended', [0, 1, 2, 3]),
  mirror: f => spe(twisted(f, 'mirror'), 1, 1),
  mirror_warped: f => spe(twisted(f, 'mirror_warped'), 2, 2),
  mirror_inverted: f => spe(twisted(f, 'mirror_inverted'), 0, 1),
  mirror_ascended: f => { spe(twisted(f, 'mirror_ascended', {coin: true}), 1, 1); spe(twisted(f, 'mirror_ascended', {coin: false}), 1, 0); },
  desperation: f => { at(f, 'desperation', '60', 2); at(f, 'desperation', '100', 1); },
  desperation_warped: f => { at(f, 'desperation_warped', '30', 3); at(f, 'desperation_warped', '60', 1); },
  desperation_inverted: f => { at(f, 'desperation_inverted', '100', 2); at(f, 'desperation_inverted', '60', 1); },
  desperation_ascended: f => { at(f, 'desperation_ascended', '60', 2); at(f, 'desperation_ascended', '', 1); },
  // no knockout happens in these, so whatever rises is the prelude's doing
  prelude: f => spe(opened(f, 'prelude'), 1, 0),
  prelude_warped: f => spe(opened(f, 'prelude_warped'), 1, 1),
  prelude_inverted: f => {
    const s = scene(f, ['on_knockout', 'speed_up', 'prelude_inverted'], {mine: {hp: '1'}, bench: two});
    s.play('splash', 'seismictoss');
    const next = s.battle.sides[0].active[0];
    assert.notStrictEqual(next, s.holder);
    boosts(next, {spe: 1});
  },
  prelude_ascended: f => {
    const s = scene(f, ['on_knockout', 'speed_up', 'prelude_ascended'], {foeBench: two});
    boosts(s.holder, {spe: 1});
    s.play('splash', f === 'raid' ? 'splash' : 'switch 2');
    boosts(s.holder, {spe: f === 'raid' ? 1 : 2});
  },
};

/** A real coin's face, fixed for the length of a check. */
function withCoin(face, run) {
  const real = stars.hooks.coin;
  stars.hooks.coin = () => face;
  try { run(); } finally { stars.hooks.coin = real; }
}
function repeating(format, twist) {
  return field(format, ['on_status_move', 'speed_up', twist]);
}
function stages(s, totals) {
  totals.forEach((total, i) => {
    turn(s.battle);
    assert.strictEqual(s.holder.boosts.spe, total, 'Speed after turn ' + (i + 1));
  });
}
/** "Lingers" counted after: the first turn, leaving, coming back, and leaving again. */
function lingered(format, twist, wanted) {
  const s = scene(format, ['on_first_turn', 'heal_small', twist], {mine: {hp: '100'}, bench: two});
  const count = () => s.battle.log.filter(line => /constellation lingers/.test(line)).length;
  [['splash'], ['switch 2'], ['switch 2'], ['switch 2']].forEach(([choice], i) => {
    s.play(choice, 'splash');
    assert.strictEqual(count(), wanted[i], `after turn ${i + 1}`);
  });
}
function at(format, twist, hp, speed) {
  const s = field(format, ['on_status_move', 'speed_up', twist], {holder: {hp}});
  turn(s.battle);
  assert.strictEqual(s.holder.boosts.spe, speed, `${twist} at ${hp || 'full'} HP`);
}
function opened(format, twist) {
  return field(format, ['on_knockout', 'speed_up', twist]);
}
// ---- batch C's Twists -------------------------------------------------------------------------------------------------

/** "+1 Speed" at once with this twist, against a foe with somebody behind it; the holder has two teammates. */
const paired = (format, twist, then = 'speed_up') => {
  const s = scene(format, ['on_low_hp', then, twist], {mine: {hp: '60'}, bench: [{}, {}], foeBench: two});
  s.spe = () => s.battle.sides[0].active[0].boosts.spe;
  s.foeSpe = () => s.battle.sides[s.battle.sides.length - 1].active[0].boosts.spe;
  return s;
};
/** Plays [holder's choice, foe's choice] turns and reads the holder's Speed after each. */
const speeds = (s, turns, wanted) => assert.deepStrictEqual(turns.map(([mine, theirs]) => { s.play(mine, theirs); return s.holder.boosts.spe; }), wanted);
const foeSwitches = f => ['splash', f === 'raid' ? 'splash' : 'switch 2'];

TWIST.relay = f => {
  const s = paired(f, 'relay');
  s.play(...idle);
  assert.strictEqual(s.spe(), 1);
  s.play('switch 2', 'splash');
  assert.strictEqual(s.spe(), 2, 'the effect and the extra boost');
};
TWIST.relay_warped = f => {
  const s = paired(f, 'relay_warped');
  s.play(...idle);
  s.play('switch 2', 'splash');
  boosts(s.battle.sides[0].active[0], {spe: 3, def: -1});
};
TWIST.relay_inverted = f => {
  const s = paired(f, 'relay_inverted');
  s.play(...idle);
  if (f === 'singles') s.play('splash', 'switch 2');
  assert.strictEqual(s.foeSpe(), -1);
};
TWIST.relay_ascended = f => {
  const s = paired(f, 'relay_ascended');
  s.play(...idle);
  for (let i = 0; i < 2; i++) {
    s.play(['switch 3', 'switch 2'][i], 'splash');   // two different teammates: the holder itself inherits nothing
    assert.strictEqual(s.spe(), 2, 'switch ' + (i + 1));
  }
};
TWIST.ricochet = f => {
  const s = paired(f, 'ricochet');
  if (f === 'raid') return speeds(s, [idle, idle, idle, idle], [1, 1, 2, 2]);
  speeds(s, [idle, foeSwitches(f), foeSwitches(f)], [1, 2, 2]);
};
TWIST.ricochet_warped = f => {
  const s = paired(f, 'ricochet_warped');
  if (f === 'raid') return speeds(s, [idle, idle, idle, idle, idle], [1, 1, 2, 2, 3]);
  speeds(s, [idle, foeSwitches(f), foeSwitches(f)], [1, 2, 3]);
  s.play('switch 2', 'splash');
  assert.strictEqual(s.spe(), 0, 'the holder is away');
};
TWIST.ricochet_inverted = f => {
  const s = paired(f, 'ricochet_inverted');
  if (f === 'raid') return speeds(s, [idle, idle, idle, idle], [0, 0, 1, 1]);
  speeds(s, [idle, foeSwitches(f), foeSwitches(f)], [0, 1, 1]);
};
TWIST.ricochet_ascended = f => {
  const s = paired(f, 'ricochet_ascended');
  if (f === 'raid') return speeds(s, [idle, idle, idle, idle, idle], [1, 1, 2, 2, 3]);
  speeds(s, [idle, foeSwitches(f), foeSwitches(f)], [1, 2, 3]);
};
const twin = twist => format => paired(format, twist, 'heal_small');
TWIST.twin = f => { const s = twin('twin')(f); s.play(...idle); holderHp(s, 8, 4); };
TWIST.twin_warped = f => { const s = twin('twin_warped')(f); s.play(...idle); holderHp(s, -15, 8, 8); };
TWIST.twin_inverted = f => {
  const s = twin('twin_inverted')(f);
  s.play(...idle);
  holderHp(s, 4);
  s.play(...idle);
  holderHp(s, 4, 8);
};
TWIST.twin_ascended = f => { const s = twin('twin_ascended')(f); s.play(...idle); holderHp(s, 16); };

for (const format of FORMATS)
  for (const [star, check] of Object.entries(TWIST)) test(`A7. ${format}: ${star}`, () => check(format));

test('A8. every Twist is tested', () => {
  const older = ['pass_on', 'echo'];
  const ids = CATALOG.stars.filter(s => s.socket === 'twist' && !older.includes(s.id)).flatMap(s => [s.id, ...s.variants.map(v => v.id)]);
  assert.deepStrictEqual(ids.filter(star => !TWIST[star]), []);
});

test('A9. the ascended Backlash catches whoever the foe sends in next', () => {
  const s = scene('singles', ['on_first_turn', 'speed_up', 'backlash_ascended'], {foeBench: two});
  s.play(...idle);
  s.play('splash', 'switch 2');
  const next = s.battle.sides[1].active[0];
  assert.strictEqual(next.hp, next.maxhp - Math.floor(next.maxhp * 6 / 100));
});

test('A10. an ascended status follows onto the replacement', () => {
  for (const [star, wanted] of [['burn_foe_ascended', 'brn'], ['paralyze_foe_ascended', 'par'], ['poison_foe_ascended', 'tox']]) {
    const s = scene('singles', ['on_first_turn', star], {foeBench: two});
    s.play(...idle);
    s.play('splash', 'switch 2');
    assert.strictEqual(s.battle.sides[1].active[0].status, wanted, star);
  }
});

test('A14. a parting boost goes to whoever comes in next, drawbacks and all', () => {
  for (const [when, mine, choice] of [['on_switch_out', {}, ['switch 2', 'splash']], ['on_switch_out_warped', {hp: '1'}, ['splash', 'seismictoss']]]) {
    const s = scene('singles', [when, 'attack_up_warped'], {mine, bench: two});
    s.play(...choice);
    const next = s.battle.sides[0].active[0];
    assert.notStrictEqual(next, s.holder, when);
    boosts(next, {atk: 2, spd: -1});
  }
});

test('A15. a switch still passes on what is not a stat change', () => {
  const s = scene('singles', ['on_switch_out', 'burn_foe'], {bench: two});
  s.play('switch 2', 'splash');
  assert.strictEqual(s.foe.status, 'brn');
  boosts(s.battle.sides[0].active[0], {atk: 0});
});

test('A16. a doubled Jolt on a boss slows it twice and still hurts', () => {
  const s = scene('raid', ['on_first_turn', 'paralyze_foe', 'blood_price']);
  s.play(...idle);
  boosts(s.foe, {spe: -2});
  assert.ok(s.battle.log.some(line => line.startsWith('|-raiddamage|p3a')), 'the boss was hurt');
});

test('A11. a doubled Then does what the sheet says doubling means', () => {
  const venom = scene('singles', ['on_first_turn', 'poison_foe', 'blood_price']);
  venom.play(...idle);
  assert.strictEqual(venom.foe.status, 'tox', 'badly poisoned');
  const cleanse = scene('singles', ['on_first_turn', 'cleanse', 'blood_price'], {setup: f => f.holder.setStatus('brn')});
  cleanse.play(...idle);
  assert.strictEqual(cleanse.holder.status, '');
  cleanse.play('splash', 'glare');
  assert.strictEqual(cleanse.holder.status, '', 'the next one is turned away');
  cleanse.play('splash', 'glare');
  assert.strictEqual(cleanse.holder.status, 'par', 'only the next one');
  const sun = scene('singles', ['on_first_turn', 'set_sun', 'blood_price']);
  sun.play(...idle);
  assert.strictEqual(sun.battle.field.weatherState.duration, 10, 'twice as long, from the end of the first turn');
});

test('A12. "whole team" reaches the raid partner and the bench', () => {
  const heal = scene('raid', ['on_first_turn', 'speed_up', 'aftercare_ascended']);
  const partner = heal.battle.sides[1].active[0];
  partner.hp = 100;
  heal.play(...idle);
  assert.strictEqual(partner.hp, 100 + Math.floor(partner.maxhp * 6 / 100), 'partner healed');

  const cure = scene('singles', ['on_first_turn', 'cleanse_ascended'], {bench: two});
  const benched = cure.battle.sides[0].pokemon[1];
  benched.setStatus('brn');
  cure.play(...idle);
  assert.strictEqual(benched.status, '', 'bench cured');
});

test('A13. the coin is the battle\'s own, and lands both ways', () => {
  const faces = new Set();
  for (let seed = 1; seed <= 12; seed++) {
    const s = scene('singles', ['on_first_turn', 'speed_up', 'coin_flip'], {seed: [seed, seed * 7, 3, 5]});
    s.play(...idle);
    faces.add(s.holder.boosts.spe);
  }
  assert.deepStrictEqual([...faces].sort(), [0, 2]);
});

// ================================ batch B: what only shows over more than one Pokemon or turn =====================

const arrived = battle => battle.sides[1].active[0];

test('A17. what waits for the next foe lands on it', () => {
  for (const [star, check] of [
    ['snare_ascended', mon => boosts(mon, {spe: -1})],
    ['leech_seed_ascended', mon => assert.ok(mon.volatiles.leechseed, 'seeded')],
    ['daze_ascended', mon => assert.ok(mon.volatiles.confusion, 'confused')],
  ]) {
    const s = scene('singles', ['on_first_turn', star], {foeBench: two});
    s.play(...idle);
    s.play('splash', 'switch 2');
    check(arrived(s.battle));
  }
});

test('A18. a star\'s deep cold holds on the first try, whatever the dice say', () => {
  for (let seed = 1; seed <= 20; seed++) {
    const s = scene('singles', ['on_first_turn', 'deep_freeze_ascended'], {seed: [seed, seed * 7, 3, 5]});
    s.play(...idle);
    assert.strictEqual(s.foe.status, 'frz', 'seed ' + seed);
  }
});

test('A19. regrowth ends when I leave, unless it follows the team', () => {
  for (const [star, again] of [['regrowth', false], ['regrowth_ascended', true]]) {
    const s = scene('singles', ['on_first_turn', star], {mine: {hp: '60'}, bench: [{hp: '40'}]});
    s.play(...idle);
    s.play('switch 2', 'splash');
    const next = s.battle.sides[0].active[0];
    assert.strictEqual(next.hp > 40, again, star);
  }
});

test('A20. what lasts while I stay in is gone when I leave', () => {
  for (const [star, there] of [
    ['tailwind_ascended', b => !!b.sides[0].sideConditions.tailwind],
    ['iron_wall_ascended', b => !!b.sides[0].sideConditions.reflect],
    ['smoked_glass_ascended', b => !!b.sides[0].sideConditions.lightscreen],
    ['slow_room_ascended', b => !!b.field.pseudoWeather.trickroom],
  ]) {
    const s = scene('singles', ['on_first_turn', star], {bench: two});
    s.play(...idle);
    assert.ok(there(s.battle), star + ' is up');
    s.play('switch 2', 'splash');
    assert.ok(!there(s.battle), star + ' is gone');
  }
});

test('A21. a shackled foe cannot switch, and the freed holder cannot be shackled again', () => {
  const held = scene('singles', ['on_first_turn', 'shackle'], {foeBench: two});
  held.play(...idle);
  assert.ok(held.foe.trapped, 'the foe is held');
  const slip = scene('singles', ['on_first_turn', 'shackle_inverted'], {bench: two});
  slip.play(...idle);
  slip.holder.addVolatile('trapped', slip.foe);
  slip.play(...idle);
  assert.ok(!slip.holder.trapped, 'the holder slips it');
});

test('A22. a doubled Then in batch B does what the sheet says doubling means', () => {
  const run = (star, opts, setup) => {
    const s = scene('singles', ['on_first_turn', star, 'blood_price'], opts);
    if (setup) setup(s);
    s.play(...idle);
    return s;
  };
  boosts(run('snare').foe, {spe: -2});
  assert.ok(run('rockfall').foe.side.sideConditions.spikes, 'spikes too');
  assert.strictEqual(run('decoy').holder.volatiles.substitute.hp % 2, 0);
  assert.ok(run('decoy').holder.volatiles.substitute.hp > run('decoy').holder.maxhp / 4, 'sturdier');
  assert.strictEqual(run('tailwind').holder.side.sideConditions.tailwind.duration, 8, 'twice as long, from the end of the first turn');
  const swept = run('sweep', {}, s => s.holder.side.addSideCondition('stealthrock', s.foe));
  assert.ok(!swept.holder.side.sideConditions.stealthrock && swept.foe.side.sideConditions.stealthrock, 'moved across');
});

test('A23. Encore slows a foe that has nothing to repeat yet', () => {
  const s = scene('singles', ['on_first_turn', 'encore']);
  s.play(...idle);
  if (s.foe.volatiles.encore) return;   // the foe moved first: it has a move to repeat
  boosts(s.foe, {spe: -1});
});

/** The damage a move would do, rolled the same way in a battle with the star and in one without it. */
function damage(format, star, attacker, move) {
  const s = scene(format, star ? ['on_first_turn', star] : ['on_knockout', 'speed_up']);
  s.play(...idle);
  const from = attacker === 'foe' ? s.foe : s.holder, to = attacker === 'foe' ? s.holder : s.foe;
  let total = 0;
  for (let i = 0; i < 8; i++) total += s.battle.actions.modifyDamage(1000, from, to, s.battle.dex.getActiveMove(move));
  return total;
}

for (const format of FORMATS) {
  test(`A24. ${format}: each wall changes the damage it says it does, and only that`, () => {
    const moves = {Physical: 'tackle', Special: 'watergun'};
    for (const [star, attacker, category, lowest, highest] of [
      ['iron_wall', 'foe', 'Physical', 0.45, 0.72], ['iron_wall', 'foe', 'Special', 0.99, 1.01],
      ['iron_wall_warped', 'foe', 'Physical', 0.38, 0.42], ['iron_wall_warped', 'foe', 'Special', 1.2, 1.3],
      ['iron_wall_inverted', 'holder', 'Physical', 1.3, 1.36], ['iron_wall_inverted', 'holder', 'Special', 0.99, 1.01],
      ['smoked_glass', 'foe', 'Special', 0.45, 0.72], ['smoked_glass', 'foe', 'Physical', 0.99, 1.01],
      ['smoked_glass_warped', 'foe', 'Special', 0.38, 0.42], ['smoked_glass_warped', 'foe', 'Physical', 1.2, 1.3],
      ['smoked_glass_inverted', 'holder', 'Special', 1.3, 1.36], ['smoked_glass_inverted', 'holder', 'Physical', 0.99, 1.01],
    ]) {
      const ratio = damage(format, star, attacker, moves[category]) / damage(format, null, attacker, moves[category]);
      assert.ok(ratio >= lowest && ratio <= highest, `${star} ${category}: ${ratio.toFixed(2)}`);
    }
  });
}

test('A25. raid: two players with the same wall get one wall, not two', () => {
  for (const [star, lowest, highest] of [['iron_wall', 0.45, 0.72], ['iron_wall_warped', 0.38, 0.42], ['iron_wall_inverted', 1.3, 1.36]]) {
    const measure = rules => {
      const f = field('raid', rules);
      turn(f.battle);
      const [from, to] = star.endsWith('inverted') ? [f.holder, f.foe] : [f.foe, f.holder];
      let total = 0;
      for (let i = 0; i < 8; i++) total += f.battle.actions.modifyDamage(1000, from, to, f.battle.dex.getActiveMove('tackle'));
      return total;
    };
    const wall = ['on_first_turn', star], plain = ['on_knockout', 'speed_up'];
    const ratio = measure({[HOLDER]: wall, [PARTNER]: wall}) / measure({[HOLDER]: plain, [PARTNER]: plain});
    assert.ok(ratio >= lowest && ratio <= highest, `${star}: ${ratio.toFixed(2)}`);
  }
});

test('A26. raid: a rule mirrored onto the boss never shields it', () => {
  for (const [star, up] of [
    ['iron_wall', boss => !!boss.side.sideConditions.reflect],
    ['smoked_glass', boss => !!boss.side.sideConditions.lightscreen],
    ['tailwind', boss => !!boss.side.sideConditions.tailwind],
    ['decoy', boss => !!boss.volatiles.substitute],
    ['iron_wall_warped', (boss, battle) => battle.log.some(line => /p3.*hardened|P3's side is hardened/.test(line))],
    ['brace', (boss, battle) => battle.log.some(line => /braces itself/.test(line))],
    ['thick_hide', (boss, battle) => battle.log.some(line => /shielded from its weak point/.test(line))],
    ['overcharge_inverted', (boss, battle) => battle.log.some(line => /strength is sapped/.test(line))],
    ['true_aim_inverted', (boss, battle) => battle.log.some(line => /aim is clouded/.test(line))],
  ]) {
    for (const [format, wanted] of [['singles', true], ['raid', false]]) {
      const f = field(format, ['on_low_hp', star, 'mirror_inverted'], {holder: LOW});
      turn(f.battle);
      assert.strictEqual(lights(f.battle), 1, star);
      const shown = star === 'iron_wall_warped' ? f.battle.log.some(line => /hardened against/.test(line)) : !!up(f.foe, f.battle);
      assert.strictEqual(shown, wanted, `${format}: ${star}`);
    }
  }
});

// ================================ the shared boss =================================================================

test('A34. raid: a rule turned on the boss never raises it, cures it or lets it drink', () => {
  for (const [star, opts, gained] of [
    ['speed_up', {}, f => f.foe.boosts.spe > 0],
    ['heal_small', {foe: {hp: '100'}}, f => f.battle.log.some(line => /\|-(raid)?heal\|p[23]a/.test(line))],
    ['leech_seed', {}, f => !!f.holder.volatiles.leechseed],
  ]) {
    for (const [format, wanted] of [['singles', true], ['raid', false]]) {
      const f = field(format, ['on_low_hp', star, 'mirror_inverted'], Object.assign({holder: LOW}, opts));
      turn(f.battle);
      assert.strictEqual(lights(f.battle), 1, star);
      assert.strictEqual(!!gained(f), wanted, `${format}: ${star}`);
    }
  }
});

test('A35. raid: a drawback that would help the boss does nothing', () => {
  for (const [format, cured] of [['singles', true], ['raid', false]]) {
    const f = field(format, ['on_low_hp', 'cleanse_warped'], {holder: LOW});
    f.foe.setStatus('brn');
    turn(f.battle);
    assert.strictEqual(lights(f.battle), 1);
    assert.strictEqual(f.foe.status, cured ? '' : 'brn', format);
  }
});

test('A36. raid: a rule turned on the boss answers its owner, not whoever stands first', () => {
  for (const [star, hit] of [
    ['burn_foe', mon => mon.status === 'brn'],
    ['rockfall', mon => !!mon.side.sideConditions.stealthrock],
  ]) {
    // the owner is the second raider, so "the first foe the boss has" is somebody else
    const teams = [pack('Snorlax', PARTNER), pack('Blastoise', HOLDER, ['splash'], LOW), pack('Snorlax', FOE)];
    const battle = start('raid', teams, {[HOLDER]: ['on_low_hp', star, 'mirror_inverted']});
    turn(battle);
    assert.strictEqual(lights(battle), 1, star);
    assert.strictEqual(hit(battle.sides[1].active[0]), true, `${star}: the owner`);
    assert.strictEqual(hit(battle.sides[0].active[0]), false, `${star}: the bystander`);
  }
});

test('A37. thorns and a last trick count double against a boss', () => {
  for (const [star, percent] of [['thorns', 12], ['brace_inverted', 25]]) {
    for (const [format, factor] of [['singles', 1], ['raid', 2]]) {
      const low = star === 'brace_inverted' ? {hp: '1'} : {};
      const f = field(format, ['on_first_turn', star], {holder: low, foeMoves: ['splash', 'tackle']});
      let before = f.foe.hp, taken = 0;
      for (let t = 0; t < 8 && !taken && !f.battle.ended; t++) {
        before = f.foe.hp;
        const seen = f.battle.log.length;
        // the boss waits out the first turn, so the rule is armed before anything touches its owner
        const choices = f.battle.sides.map((side, i) => (i === f.battle.sides.length - 1 && t > 0 ? 'move 2' : 'move 1'));
        turn(f.battle, ...choices);
        const lines = f.battle.log.slice(seen);
        if (format === 'raid') {
          const hit = lines.map(line => /\|-raiddamage\|p3a[^|]*\|(\d+)/.exec(line)).find(Boolean);
          if (hit) taken = Number(hit[1]);
        } else taken = before - f.foe.hp;
      }
      assert.strictEqual(taken, Math.floor(f.foe.maxhp * percent * factor / 100), `${format}: ${star}`);
    }
  }
});

test('A38. raid: what the shared boss cannot take, the owner pays for', () => {
  const paid = (twist, {hp = '60', then = 'speed_up', format = 'raid'} = {}) => {
    const f = field(format, ['on_low_hp', then, twist], {holder: {hp}});
    turn(f.battle);
    return {f, lost: Number(hp) - f.holder.hp, percent: n => Math.floor(f.holder.maxhp * n / 100)};
  };
  for (const [twist, share] of [['mirror', 10], ['mirror_warped', 20], ['mirror_ascended', 5], ['mirror_inverted', 10]]) {
    const run = paid(twist);
    assert.strictEqual(run.lost, run.percent(share), twist);
    assert.ok(count(run.f, /pays in HP/) === 1, twist);
  }
  // a drawback that lands anyway costs nothing extra, and nor does anything against a lone foe
  for (const run of [paid('mirror', {then: 'burn_foe'}), paid('mirror', {format: 'singles'})])
    assert.strictEqual(count(run.f, /pays in HP/), 0);
  // the toll never knocks out
  const low = paid('mirror_warped', {hp: '5'});
  assert.strictEqual(low.f.holder.hp, 1);
});

// ================================ what piles up across a raid =====================================================

test('A39. raid: stars stop at two stages down on a boss, and hit it instead', () => {
  for (const [format, before, after, spilled] of [['singles', -2, -3, 0], ['raid', -1, -2, 0], ['raid', -2, -2, 1], ['raid', -4, -4, 1]]) {
    const f = field(format, ['on_low_hp', 'pickpocket'], {holder: LOW});
    f.foe.boosts.def = before;
    turn(f.battle);
    assert.strictEqual(f.foe.boosts.def, after, `${format} from ${before}`);
    assert.strictEqual(count(f, /cannot be worn down further/), spilled, `${format} from ${before}`);
    const hit = f.battle.log.map(line => /\|-raiddamage\|p3a[^|]*\|(\d+)/.exec(line)).find(Boolean);
    assert.strictEqual(hit ? Number(hit[1]) : 0, spilled ? Math.floor(f.foe.maxhp * 6 / 100) : 0, `${format} from ${before}`);
  }
});

test('A40. raid: a teammate\'s star cannot raise you past two stages', () => {
  for (const rule of [['on_low_hp', 'attack_up_ascended'], ['on_low_hp', 'attack_up', 'chorus']]) {
    for (const [own, mate, holderAfter, mateAfter] of [[0, 0, 1, 1], [2, 2, 3, 2], [0, 1, 1, 2]]) {
      const f = field('raid', rule, {holder: LOW});
      f.holder.boosts.atk = own;
      f.partner.boosts.atk = mate;
      turn(f.battle);
      boosts(f.holder, {atk: holderAfter});
      boosts(f.partner, {atk: mateAfter});
    }
  }
});

test('A41. raid: a boss\'s own stat raises flipped by a star stop at two stages down', () => {
  for (const [format, after] of [['singles', -5], ['raid', -2]]) {
    const f = field(format, ['on_low_hp', 'wipe_boosts_ascended'], {holder: LOW});
    f.foe.boosts.atk = 5;
    turn(f.battle);
    assert.strictEqual(f.foe.boosts.atk, after, format);
  }
});

test('A42. raid: a rule handed down your own bench cannot pile a stat past two stages', () => {
  // one player's six, sent in one a turn; the first five carry the star and the sixth carries none. The lead is already out, so
  // its "I switch in" never comes. In singles the hand-downs add up; in a raid they stop at +2 and only the arrival's own star adds to that.
  const ids = [HOLDER, BENCH, id(5), id(6), id(7), id(8)];
  // Lingering's parting gift counts toward the same two stages: it lands first, and the hand-downs fill only what is left
  const plain = [['singles', [1, 2, 3, 4, 4], 0], ['raid', [1, 2, 3, 3, 2], 3]];
  // ascended Relay also sends Speed along, so three of those are turned away on top of the three Attack boosts
  const relayed = [plain[0], ['raid', [1, 2, 3, 3, 2], 6]];
  for (const [hand, cases] of [[['chorus'], plain], [['pass_on_ascended'], plain], [['relay_ascended'], relayed],
    [['lingering', 'chorus'], [['singles', [1, 3, 4, 5, 5], 0], ['raid', [1, 3, 3, 3, 2], 6]]]]) {
    for (const [format, wanted, refused] of cases) {
      const team = ids.map((uuid, i) => pack(i ? 'Pikachu' : 'Blastoise', uuid, EVERY)).join(']');
      const rule = Object.fromEntries(ids.slice(0, 5).map(uuid => [uuid, ['on_switch_in', 'attack_up', ...hand]]));
      const battle = start(format, [team, pack('Snorlax', FOE, EVERY)], rule);
      const [me, them] = battle.sides;
      const seen = wanted.map(() => {
        const next = me.pokemon.findIndex(mon => !mon.isActive && !mon.previouslySwitchedIn);
        if (format === 'raid') them.clearChoice();   // the boss picks first: the last player's choice commits the turn
        battle.choose('p2', 'move splash');
        battle.choose('p1', 'switch ' + (next + 1));
        return me.active[0].boosts.atk;
      });
      assert.deepStrictEqual(seen, wanted, `${hand.join(' + ')} in ${format}`);
      const told = battle.log.filter(line => /cannot be boosted any higher/.test(line)).length;
      assert.strictEqual(told, refused, `${hand.join(' + ')} in ${format}: refusals said`);
    }
  }
});

test('A43. raid: the Speed ascended Relay sends along stops at two stages too', () => {
  // ascended Relay gives every later arrival a boost, one per holder. Plain Relay's one-off extra for the next arrival still goes on top.
  const ids = [HOLDER, BENCH, id(5), id(6), id(7), id(8)];
  const every = ['chorus', 'relay_ascended', 'relay_ascended', 'relay_ascended', 'relay_ascended'];
  const mixed = ['chorus', 'relay_ascended', 'relay_ascended', 'relay', 'chorus'];
  for (const [hands, cases] of [[every, [['singles', [0, 1, 2, 3, 4]], ['raid', [0, 1, 2, 2, 2]]]],
    [mixed, [['singles', [0, 1, 2, 3, 2]], ['raid', [0, 1, 2, 3, 2]]]]]) {
    for (const [format, wanted] of cases) {
      const team = ids.map((uuid, i) => pack(i ? 'Pikachu' : 'Blastoise', uuid, EVERY)).join(']');
      const rule = Object.fromEntries(ids.slice(0, 5).map((uuid, i) => [uuid, ['on_switch_in', 'attack_up', hands[i]]]));
      const battle = start(format, [team, pack('Snorlax', FOE, EVERY)], rule);
      const [me, them] = battle.sides;
      const seen = wanted.map(() => {
        const next = me.pokemon.findIndex(mon => !mon.isActive && !mon.previouslySwitchedIn);
        if (format === 'raid') them.clearChoice();
        battle.choose('p2', 'move splash');
        battle.choose('p1', 'switch ' + (next + 1));
        return me.active[0].boosts.spe;
      });
      assert.deepStrictEqual(seen, wanted, `${hands.join(', ')} in ${format}`);
    }
  }
});

// ================================ batch C: the five new Crowns =====================================================

const last = s => s.battle.sides[s.battle.sides.length - 1].active[0];
const mine = s => s.battle.sides[0].active[0];
const logged = (s, pattern) => s.battle.log.some(line => pattern.test(line));
/** A Crown on "I drop below half HP, +1 Speed": the holder starts below half. */
const crowned = (format, crown, {when = 'on_low_hp', then = 'speed_up', hp = '60', bench = two} = {}) =>
  scene(format, [when, then, crown], {mine: {hp}, bench, foeBench: two});
/** Plays turns and reads one number after each. */
const after = (s, turns, read, wanted) => assert.deepStrictEqual(turns.map(([a, b]) => { s.play(a, b); return read(s); }), wanted);
const holderSpe = s => mine(s).boosts.spe;
const toss = ['splash', 'seismictoss'];
const partnerSpe = s => s.battle.sides[1].active[0].boosts.spe;

const CROWN = {
  undying: f => {
    const s = crowned(f, 'undying', {hp: '20'});
    s.play(...toss);
    assert.strictEqual(s.holder.hp, 1, 'held at 1 HP');
    s.play(...toss);
    assert.ok(s.holder.fainted, 'only that turn');
  },
  undying_warped: f => {
    const s = crowned(f, 'undying_warped', {hp: '75'});
    s.play(...idle);
    assert.strictEqual(s.holder.hp, 75, 'nothing is owed yet');
    s.play(...idle);
    assert.strictEqual(s.holder.hp, 75 - Math.floor(154 * 20 / 100), 'then it costs');
    const held = crowned(f, 'undying_warped', {hp: '20'});
    held.play(...toss);
    assert.strictEqual(held.holder.hp, 1, 'the first turn');
    assert.ok(!held.holder.fainted);
  },
  undying_inverted: f => {
    const s = crowned(f, 'undying_inverted', {then: 'snare', hp: '20'});
    s.play(...toss);
    assert.ok(s.holder.fainted, 'it does not protect');
    assert.ok(logged(s, /refuses to go out/));
    assert.strictEqual(s.foe.boosts.spe, -2, 'but it fires once more');
  },
  undying_ascended: f => {
    const s = crowned(f, 'undying_ascended', {bench: [{hp: '20'}]});
    s.play('switch 2', 'seismictoss');
    assert.strictEqual(mine(s).hp, 1, 'a teammate is protected too');
  },
  sovereign: f => {
    const s = crowned(f, 'sovereign');
    after(s, [idle, ['splash', 'haze']], holderSpe, [1, 1]);
  },
  sovereign_warped: f => {
    const s = crowned(f, 'sovereign_warped');
    after(s, [idle, ['splash', 'haze']], holderSpe, [1, 1]);
    assert.ok(s.holder.volatiles.trapped, 'it cannot switch out');
  },
  sovereign_inverted: f => {
    const s = crowned(f, 'sovereign_inverted');
    s.play(...idle);
    s.play('splash', 'swordsdance');
    assert.strictEqual(last(s).boosts.atk, 0, 'the foe keeps nothing');
    s.play('splash', 'haze');
    assert.strictEqual(holderSpe(s), 0, 'and it guards nothing of mine');
  },
  sovereign_ascended: f => {
    const s = crowned(f, 'sovereign_ascended', {when: 'on_first_turn', hp: ''});
    s.play(...idle);
    s.play('switch 2', 'splash');
    s.play('swordsdance', 'splash');
    s.play('splash', 'haze');
    assert.strictEqual(mine(s).boosts.atk, 2, "a teammate's cannot be stripped either");
  },
  chorus: f => {
    const s = crowned(f, 'chorus');
    s.play(...idle);
    assert.strictEqual(holderSpe(s), 1);
    if (f === 'raid') assert.strictEqual(partnerSpe(s), 1, 'the partner');
    assert.strictEqual(last(s).boosts.spe, 0, 'not the foe');
    s.play('switch 2', 'splash');
    assert.strictEqual(holderSpe(s), 1, 'and whoever comes off the bench');
  },
  chorus_warped: f => {
    const s = crowned(f, 'chorus_warped');
    s.play(...idle);
    assert.strictEqual(last(s).boosts.spe, f === 'raid' ? 0 : 1, 'a lone foe shares it, a boss does not');
    if (f === 'raid') assert.strictEqual(partnerSpe(s), 1);
  },
  chorus_inverted: f => {
    const s = crowned(f, 'chorus_inverted');
    s.play(...idle);
    assert.strictEqual(holderSpe(s), 0, 'not me');
    if (f === 'raid') assert.strictEqual(partnerSpe(s), 1);
    s.play('switch 2', 'splash');
    assert.strictEqual(holderSpe(s), 1, 'but my teammate');
  },
  chorus_ascended: f => {
    const s = crowned(f, 'chorus_ascended', {when: 'on_status_move', hp: ''});
    after(s, [idle, idle, idle], holderSpe, [1, 2, 2]);
    if (f === 'raid') assert.strictEqual(partnerSpe(s), 2, 'every firing is shared');
  },
  dragons_due: f => after(crowned(f, 'dragons_due'), [idle], holderSpe, [2]),
  dragons_due_warped: f => {
    const s = crowned(f, 'dragons_due_warped');
    after(s, [idle], holderSpe, [3]);
    holderHp(s, -20);
  },
  dragons_due_inverted: f => {
    const s = crowned(f, 'dragons_due_inverted', {when: 'on_status_move', hp: '100'});
    after(s, [idle], holderSpe, [0]);
    assert.ok(logged(s, /bides its time/));
    after(s, [toss, idle], holderSpe, [3, 3]);
  },
  dragons_due_ascended: f => after(crowned(f, 'dragons_due_ascended', {when: 'on_status_move', hp: ''}), [idle, idle, idle], holderSpe, [2, 4, 4]),
  perpetual: f => after(crowned(f, 'perpetual'), Array(9).fill(idle), holderSpe, [1, 1, 1, 1, 2, 2, 2, 2, 3]),
  perpetual_warped: f => {
    const s = crowned(f, 'perpetual_warped');
    after(s, [idle, idle, idle], holderSpe, [1, 1, 2]);
    holderHp(s, -10);
  },
  perpetual_inverted: f => {
    const s = crowned(f, 'perpetual_inverted');
    after(s, Array(4).fill(idle), holderSpe, [1, 1, 1, 1]);
    assert.strictEqual(last(s).boosts.spe, 0);
    after(s, [idle], holderSpe, [2]);
    assert.strictEqual(last(s).boosts.spe, f === 'raid' ? 0 : 1, 'a lone foe has it too, a boss does not');
  },
  perpetual_ascended: f => after(crowned(f, 'perpetual_ascended'), Array(7).fill(idle), holderSpe, [1, 1, 1, 2, 2, 2, 3]),
};
for (const format of FORMATS)
  for (const [star, check] of Object.entries(CROWN)) test(`C1. ${format}: ${star}`, () => check(format));

test('C2. every Crown is tested', () => {
  const older = ['second_fire'];
  const ids = CATALOG.stars.filter(s => s.socket === 'crown' && !older.includes(s.id)).flatMap(s => [s.id, ...s.variants.map(v => v.id)]);
  assert.deepStrictEqual(ids.filter(star => !CROWN[star]), []);
});

// ================================ batch C: what only shows over more than one Pokemon or turn =====================

test('A27. a knock, a take and a return are told in words only, and an empty hand costs a boss a boost', () => {
  for (const format of FORMATS) {
    for (const star of ['pickpocket', 'pickpocket_warped', 'pickpocket_ascended']) {
      const f = field(format, ['on_low_hp', star], {holder: LOW});
      turn(f.battle);
      boosts(f.foe, {def: -1});
      silent(f);
    }
    const none = field(format, ['on_low_hp', 'pickpocket_inverted'], {holder: LOW});
    turn(none.battle);
    share(none.holder, 60, 6);
  }
});

test('A28. a star never drains a boss past half a move\'s PP: out of moves it would Struggle itself to death', () => {
  for (const [format, taken] of [['singles', 3], ['raid', 0]]) {
    const f = field(format, ['on_low_hp', 'sap'], {holder: LOW, holderMoves: EVERY, foeMoves: EVERY});
    moved(f);
    f.foe.moveSlots[0].pp = 3;
    turn(f.battle);
    assert.strictEqual(f.battle.log.some(line => line.endsWith(`move: Spite|Splash|3`)), !!taken, format);
    assert.strictEqual(count(f, /cannot be worn down further/), taken ? 0 : 1, format);
  }
});

test('A29. what is silenced, soaked or haunted for good is so again when it comes back', () => {
  for (const [star, still] of [
    ['nullify_ascended', mon => !!mon.volatiles.gastroacid],
    ['soak_ascended', mon => mon.getTypes().join() === 'Water'],
    ['haunt_ascended', mon => mon.hasType('Ghost')],
  ]) {
    const s = scene('singles', ['on_first_turn', star], {foeBench: two, setup: f => f.foe.setAbility('thickfat')});
    s.play(...idle);
    assert.ok(still(s.foe), star);
    s.play('splash', 'switch 2');
    if (star !== 'nullify_ascended') assert.ok(still(s.battle.sides[1].active[0]), star + ': the replacement too');
    else {
      s.play('splash', 'switch 2');
      assert.ok(still(s.battle.sides[1].active[0]), star);
    }
  }
});

test('A30. an ability that cannot be silenced costs a Defense boost instead', () => {
  const f = field('singles', ['on_low_hp', 'nullify'], {holder: LOW, foe: {ability: 'multitype'}});
  turn(f.battle);
  boosts(f.foe, {def: -1});
});

test('A31. aim that lasts while I stay in ends when I leave', () => {
  const s = scene('singles', ['on_first_turn', 'true_aim_ascended'], {bench: two});
  s.play(...idle);
  rolls('holder', true)(s);
  s.play('switch 2', 'splash');
  s.play('switch 2', 'splash');
  rolls('holder', 50)(s);
});

test('A32. a sovereign keeps its weather until it leaves', () => {
  const s = scene('singles', ['on_first_turn', 'set_sun', 'sovereign'], {bench: two});
  s.play(...idle);
  s.play('splash', 'raindance');
  assert.strictEqual(s.battle.field.weather, 'sunnyday', 'the foe cannot replace it');
  s.play('switch 2', 'splash');
  s.play('splash', 'raindance');
  assert.strictEqual(s.battle.field.weather, 'raindance');
});

test('A33. a perpetual rule waits for a holder who steps out', () => {
  const s = scene('singles', ['on_first_turn', 'speed_up', 'perpetual_ascended'], {bench: two});
  s.play(...idle);
  s.play('switch 2', 'splash');
  for (let i = 0; i < 4; i++) s.play(...idle);
  s.play('switch 2', 'splash');
  s.play(...idle);
  assert.strictEqual(mine(s), s.holder);
  assert.ok(s.holder.boosts.spe >= 1, 'it fired again once back');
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
