#!/usr/bin/env node
// The six constellation bosses' fights against the REAL Showdown simulator, turn by turn. Asserts what the simulator did, not what the module says.
//   node validation/showdown/boss_fights_test.js --showdown-dir <Showdown with raid-patch.js> --moves-dir <folder with the six moves' .js files> [--only <prefix>]
// Not part of CI: it needs the simulator from a server directory. Stand-in species are used; the rules never look at the species.
const assert = require('assert'), fs = require('fs'), path = require('path');
const arg = name => { const i = process.argv.indexOf(name); return i < 0 ? null : process.argv[i + 1]; };
const SHOWDOWN = path.resolve(arg('--showdown-dir') || 'showdown'), MOVES = path.resolve(arg('--moves-dir') || 'moves');
const RES = path.resolve(__dirname, '../../ascensionlib/src/main/resources/assets/ascensionlib/showdown');
globalThis.__ASCENSION_FX_TEST__ = true;
globalThis.__TOWER_FX_TEST__ = true;
require(path.join(SHOWDOWN, 'raid-patch.js'));
const {Battle} = require(path.join(SHOWDOWN, 'sim/battle')), {Cobblemon} = require(path.join(SHOWDOWN, 'sim/cobblemon/cobblemon'));
const registry = Cobblemon.getRegistry('move');
for (const file of fs.readdirSync(MOVES)) registry.register(eval('(' + fs.readFileSync(path.join(MOVES, file), 'utf8') + ')'), path.basename(file, '.js'));
registry.invalidate();
const fx = require(path.join(RES, 'ascension-fx.js')), {RIDDLES} = require(path.join(RES, 'ext-ascensionlib-bosses.js'));
fx.install({Battle});
const errors = [], rawLog = console.log;
console.log = (...a) => { if (/'s fight:/.test(String(a[0]))) errors.push(a.join(' ')); };   // rules fail open, so a test must listen for it

const id = n => `${String(n).repeat(8)}-0000-0000-0000-000000000000`, BOSS = id(1), LEAD = id(2), SPARE = id(3), THIRD = id(4);
const pack = (species, uuid, moves, {level = 100, hp = '', ability = 'noability', name = species} = {}) =>
  [name, species, uuid, hp, '', '', 'none', ability, moves.join(','), moves.map(() => '30/30').join(','), 'Hardy', '', '', '', '', String(level), ''].join('|');
function begin(fightId, bossMoves, team, {boss = 'Metagross', seed = [1, 2, 3, 4], hide = false, calling = false} = {}) {
  const mons = fightId ? {[BOSS]: [...(hide ? [{i: 'boss_hide', p: 12}] : []), {i: 'fight_' + fightId, p: calling ? 2 : 1}]} : {[id(9)]: [{i: 'level_cap', p: 100}]};
  const battle = new Battle({format: {mod: 'gen9', gameType: 'singles', gen: 9, ruleset: [], effectType: 'Format', ascensionFx: {v: 1, mons}}, seed});
  battle.setPlayer('p1', {name: 'Player', team: team.join(']')});
  battle.setPlayer('p2', {name: 'Boss', team: pack(boss, BOSS, bossMoves)});
  return battle;
}
const go = (b, mine = 'move 1', theirs = 'move 1') => { b.choose('p1', mine); b.choose('p2', theirs); };
const boss = b => b.sides[1].pokemon[0], lead = b => b.sides[0].active[0];
const said = (b, text) => b.log.some(line => line.includes(text)), count = (b, text) => b.log.filter(line => line.includes(text)).length;
const meter = b => b.log.filter(line => line.startsWith('|-bossmeter|')).pop().split('|').slice(2);
/** Puts the boss just above a stage and lets one turn's hit carry it there. */
const drop = (b, part) => { boss(b).sethp(Math.floor(boss(b).maxhp * part) + 1); };
const wall = moves => [pack('Blissey', LEAD, moves), pack('Snorlax', SPARE, ['splash', 'tackle']), pack('Slowbro', THIRD, ['splash'])];
/** Damage of one hit of the same move with and without something done first, crits off. */
const same = seed => ({seed});

const T = {
  'any: no hit skips a stage, and no healing undoes one'() {
    const b = begin('anvilox', ['splash', 'recover'], [pack('Kyogre', LEAD, ['sheercold', 'surf'])]);
    boss(b).damage(boss(b).maxhp * 5, lead(b), b.dex.getActiveMove('surf'));
    assert.equal(boss(b).hp, Math.floor(boss(b).maxhp / 2));
    go(b, 'move 2', 'move 1');
    assert(said(b, '|-bossstage|anvilox|half'));
    boss(b).damage(20, lead(b), b.dex.getActiveMove('surf'));
    for (let i = 0; i < 30; i++) boss(b).heal(9999);
    assert.equal(boss(b).hp, Math.floor(boss(b).maxhp / 2));
    boss(b).damage(9999, lead(b), b.dex.getActiveMove('surf'));
    assert.equal(boss(b).hp, Math.floor(boss(b).maxhp * 0.3));
    go(b, 'move 2', 'move 1');
    assert(said(b, '|-bossstage|anvilox|last'));
    boss(b).damage(9999, lead(b), b.dex.getActiveMove('surf'));
    assert.equal(boss(b).hp, 0);
  },
  'any: a heal at the end of the turn does not lift it back over the stage it just reached'() {
    const b = begin('chronubis', ['splash'], wall(['splash', 'tackle']));
    for (let i = 0; i < 4; i++) go(b);
    drop(b, 0.5); go(b, 'move 2');                                // the glass flips in the turn that brings it to half
    assert(said(b, 'Turn the Glass')); assert(said(b, '|-bossstage|chronubis|half'));
    assert.equal(boss(b).hp, Math.floor(boss(b).maxhp / 2));
  },
  'any: a Calling has no last stand, bows at its last health and cannot be knocked out'() {
    for (const who of ['orrowl', 'rimewyrm', 'anvilox', 'pharolume', 'mycelune', 'chronubis']) {
      const b = begin(who, ['splash'], wall(['tackle']), {calling: true});
      drop(b, 0.5); go(b); assert(said(b, `|-bossstage|${who}|half`), who);
      for (let i = 0; i < 6 && !said(b, 'yield'); i++) { lead(b).sethp(lead(b).maxhp); boss(b).sethp(2); boss(b).damage(9999, lead(b), b.dex.getActiveMove('tackle')); go(b); }
      assert.equal(count(b, `|-bossstage|${who}|yield`), 1, who); assert(!said(b, '|last'), who);
      go(b); boss(b).damage(9999, lead(b), b.dex.getActiveMove('tackle'));
      assert.equal(boss(b).hp, 1, who); assert(!b.ended, who);
    }
  },
  'any: an unmarked battle has none of it'() {
    const b = begin(null, ['splash'], wall(['splash']));
    for (let i = 0; i < 6; i++) go(b);
    assert(!said(b, 'boss') && lead(b).hp === lead(b).maxhp && !b.glass);
  },
  'orrowl: planets shield, strong hits break them, weak ones do not'() {
    const b = begin('orrowl', ['splash'], wall(['tackle', 'earthquake']));
    go(b); assert.equal(meter(b)[1], '3');
    const first = boss(b).maxhp - boss(b).hp;
    for (let i = 0; i < 3; i++) go(b, 'move 2');
    assert.equal(meter(b)[1], '0');
    const before = boss(b).hp; go(b); const open = before - boss(b).hp;
    assert(open > first * 1.5, `${first} -> ${open}`);
  },
  'orrowl: half health speeds it up and brings planets back, last stand starts Grand Alignment'() {
    const b = begin('orrowl', ['splash', 'psyshock', 'flashcannon', 'airslash'], wall(['earthquake', 'softboiled']));
    drop(b, 0.5); go(b);
    assert.equal(boss(b).boosts.spe, 1); assert.equal(meter(b)[1], '3');
    drop(b, 0.25); go(b);
    assert.deepEqual(b.sides[1].activeRequest.active[0].moves.map(m => m.id), ['grandalignment']);
    const hp = lead(b).hp; go(b, 'move 2'); assert(said(b, '|-prepare|')); assert.equal(lead(b).hp, lead(b).maxhp);
    go(b, 'move 2'); assert(count(b, '|Grand Alignment|') >= 2, 'strikes'); assert(count(b, '|-damage|p1a') >= 1);
    assert.equal(b.sides[1].activeRequest.active[0].moves.length, 4);
    go(b, 'move 2'); assert.deepEqual(b.sides[1].activeRequest.active[0].moves.map(m => m.id), ['grandalignment']);
    assert(hp);
  },
  'rimewyrm: only Fire and Fighting crack the armor'() {
    const b = begin('rimewyrm', ['splash'], wall(['tackle', 'ember', 'rocksmash']));
    go(b); assert.equal(meter(b)[1], '3'); const a = boss(b).maxhp - boss(b).hp;
    go(b, 'move 2'); go(b, 'move 3'); assert.equal(meter(b)[1], '1'); go(b, 'move 2'); assert.equal(meter(b)[1], '0');
    const h = boss(b).hp; go(b); assert(h - boss(b).hp > a * 1.4);
  },
  'rimewyrm: dives, cannot be hit, bursts out; Protect holds it off'() {
    for (const [move, hurt] of [['tackle', true], ['protect', false]]) {
      const b = begin('rimewyrm', ['tackle'], wall(['tackle', 'protect']));
      drop(b, 0.5); go(b); assert(said(b, 'dives under'));
      const h = boss(b).hp, mine = lead(b).hp;
      go(b, move === 'tackle' ? 'move 1' : 'move 2');
      assert.equal(boss(b).hp, h); assert(said(b, 'Something moves'));
      assert.equal(mine - lead(b).hp, hurt ? Math.floor(lead(b).maxhp * 0.25) : 0);
      go(b); assert(boss(b).hp < h, 'can be hit again');
    }
  },
  'rimewyrm: the last stand grows colder, but not for Ice'() {
    for (const [who, felt] of [['Blissey', true], ['Regice', false]]) {
      const b = begin('rimewyrm', ['splash'], [pack(who, LEAD, ['tackle', 'splash'])]);
      drop(b, 0.5); go(b); go(b, 'move 2'); drop(b, 0.25); go(b); lead(b).sethp(lead(b).maxhp);
      const lost = []; for (let i = 0; i < 6; i++) { const h = lead(b).hp; go(b, 'move 2'); lost.push(Math.round((h - lead(b).hp) / lead(b).maxhp * 100)); }
      assert.deepEqual(lost, felt ? [4, 6, 8, 10, 12, 12] : [0, 0, 0, 0, 0, 0]);
    }
  },
  'anvilox: heat climbs to six and its hits grow; water cools it and steam hides it'() {
    const b = begin('anvilox', ['splash', 'dragonclaw'], wall(['splash', 'watergun', 'softboiled']));
    for (let i = 0; i < 8; i++) go(b);
    assert.equal(meter(b)[1], '6');
    go(b, 'move 2'); assert.equal(meter(b)[1], '5'); assert(said(b, 'Steam hides it'));   // -2, then +1 at the end of the turn
    let miss = 0; for (let i = 0; i < 60; i++) { const c = begin('anvilox', ['splash'], wall(['watergun', 'tackle']), same([i, 7, 9, i * 3])); go(c); go(c, 'move 2'); miss += said(c, '|-miss|') ? 1 : 0; }
    assert(miss > 8 && miss < 30, 'misses ' + miss);
    const hit = heat => { let sum = 0; for (let i = 0; i < 25; i++) { const c = begin('anvilox', ['splash', 'dragonclaw'], wall(['splash']), same([i, 2, 3, 4])); for (let k = 0; k < heat; k++) go(c); const h = lead(c).hp; go(c, 'move 1', 'move 2'); sum += h - lead(c).hp; } return sum; };
    const ratio = hit(6) / hit(0); assert(ratio > 1.35 && ratio < 1.6, 'heat ' + ratio);
  },
  'anvilox: the open furnace hurts both ways, from 30%'() {
    const b = begin('anvilox', ['splash'], wall(['tackle', 'splash']));
    drop(b, 0.5); go(b); drop(b, 0.3); go(b); assert(said(b, 'furnace door swings open')); assert(meter(b)[3].includes('open'));
  },
  'pharolume: the lamp goes round the team and the sea, and the lit one takes more'() {
    const b = begin('pharolume', ['splash'], wall(['splash']));
    const lit = [meter(b)[3]]; for (let i = 0; i < 4; i++) { go(b); lit.push(meter(b)[3]); }
    assert.deepEqual(lit, ['The lamp is on the open sea', 'The lamp is on Blissey', 'The lamp is on Snorlax', 'The lamp is on Slowbro', 'The lamp is on the open sea']);
    const deal = turns => { let sum = 0; for (let i = 0; i < 25; i++) { const c = begin('pharolume', ['splash', 'dragonclaw'], wall(['splash']), same([i, 2, 3, 4])); for (let k = 0; k < turns; k++) go(c); const h = lead(c).hp; go(c, 'move 1', 'move 2'); sum += h - lead(c).hp; } return sum; };
    const ratio = deal(1) / deal(0); assert(ratio > 1.35 && ratio < 1.65, 'lit ' + ratio);
    const alone = begin('pharolume', ['splash'], [pack('Blissey', LEAD, ['splash'])]); const seen = new Set(); for (let i = 0; i < 4; i++) { go(alone); seen.add(meter(alone)[3]); } assert.equal(seen.size, 2, 'one Pokemon is not always lit');
  },
  'pharolume: the lamp lights whoever it said was next, however the player switches'() {
    const b = begin('pharolume', ['splash'], wall(['splash'])), turns = () => b.log.filter(line => line.includes('The lamp turns to'));
    for (const mine of ['switch 2', 'move 1', 'switch 3', 'switch 2', 'move 1', 'switch 2', 'switch 3', 'move 1']) go(b, mine);
    const told = turns().map(line => /turns to (.*)\. Next: (.*)\./.exec(line));
    assert(told.length >= 9); for (let i = 1; i < told.length; i++) assert.equal(told[i][1], told[i - 1][2]);
  },
  'pharolume: sailors take its hits, then it surfaces; the last stand goes dark'() {
    const b = begin('pharolume', ['splash'], wall(['tackle', 'earthquake', 'splash']));
    drop(b, 0.5); go(b); assert.equal(meter(b)[0] === 'crew' || meter(b)[0] === 'lamp', true);
    const h = boss(b).hp, mine = lead(b).hp; go(b); assert.equal(boss(b).hp, h); assert(lead(b).hp < mine); go(b, 'move 2'); assert.equal(boss(b).hp, h); assert(said(b, 'last sailor sinks')); go(b); assert(boss(b).hp < h);
    const c = begin('pharolume', ['splash'], wall(['tackle', 'splash'])); drop(c, 0.5); go(c); for (let i = 0; i < 4; i++) go(c, 'move 2'); const hc = boss(c).hp; go(c); assert(boss(c).hp < hc, 'the sailors leave by themselves');
    drop(c, 0.25); go(c); assert(said(c, 'The lamp goes out')); const n = count(c, 'The lamp turns'); go(c, 'move 2'); assert.equal(count(c, 'The lamp turns'), n);
  },
  'mycelune: five spores bloom; fire, flying and wind clear them, others do not'() {
    const b = begin('mycelune', ['splash'], wall(['splash', 'ember', 'gust', 'tackle']));
    for (let i = 0; i < 4; i++) go(b); assert.equal(meter(b)[1], '4'); assert.equal(lead(b).hp, lead(b).maxhp);
    go(b); assert(said(b, 'spores bloom')); assert.equal(lead(b).hp, lead(b).maxhp - Math.floor(lead(b).maxhp * 0.25));
    go(b); go(b, 'move 4'); assert.equal(meter(b)[1], '2'); go(b, 'move 2'); assert.equal(meter(b)[1], '1'); go(b, 'move 3'); assert.equal(meter(b)[1], '1');
  },
  'mycelune: the cocoon costs it a turn, and the wings put a watcher to sleep'() {
    const b = begin('mycelune', ['tackle'], wall(['tackle', 'splash']));
    drop(b, 0.5); go(b); const hits = count(b, '|Tackle|'); go(b, 'move 2'); assert.equal(count(b, '|Tackle|'), hits); go(b, 'move 2'); assert.equal(count(b, '|Tackle|'), hits + 1);
    drop(b, 0.25); go(b); assert(said(b, 'The moon rises')); lead(b).sethp(lead(b).maxhp); go(b, 'move 2'); assert(lead(b).volatiles.yawn); lead(b).sethp(lead(b).maxhp); go(b, 'move 2'); go(b, 'move 2'); assert.equal(lead(b).status, 'slp');
  },
  'chronubis: the glass flips after five turns, brings both back, and limits what the boss regains'() {
    const b = begin('chronubis', ['splash'], wall(['splash', 'tackle']));
    go(b); go(b); const max = boss(b).maxhp; boss(b).sethp(max - 40); lead(b).sethp(100); go(b); go(b);
    assert.equal(meter(b)[1], '1'); go(b);
    assert.equal(meter(b)[1], '5'); assert(said(b, 'Turn the Glass')); assert.equal(lead(b).hp, lead(b).maxhp); assert.equal(boss(b).hp, Math.min(max, max - 40 + Math.floor(max * 0.08)));
    assert(!said(b, '-sethp'));
  },
  'chronubis: a right answer stuns it, a wrong one does not, and it only asks what the team can answer'() {
    for (let i = 0; i < 12; i++) {
      const b = begin('chronubis', ['tackle'], [pack('Blissey', LEAD, ['ember', 'watergun', 'splash'])], same([i, 5, 6, 7]));
      drop(b, 0.5); go(b); const asked = b.log.find(line => line.includes('What am I?')); assert(asked);
      const type = Object.keys(RIDDLES).find(t => asked.includes(RIDDLES[t])); assert(['Fire', 'Water', 'Normal'].includes(type), type);
      const wrong = type === 'Fire' ? 'move 2' : 'move 1', right = {Fire: 'move 1', Water: 'move 2', Normal: 'move 3'}[type];
      go(b, wrong); assert(!said(b, 'answer is right')); const n = count(b, '|Tackle|'); go(b, right); assert(said(b, 'answer is right')); go(b, wrong);
      assert.equal(count(b, '|Tackle|'), n + 1, 'loses exactly one turn');
    }
    const b = begin('chronubis', ['splash'], wall(['tackle'])); drop(b, 0.5); go(b); go(b); go(b);
    const c = begin('chronubis', ['splash'], [pack('Blissey', LEAD, ['ember', 'softboiled'])]); drop(c, 0.5); go(c); assert(said(c, 'riddle'));
  },
  'chronubis: in the last stand it moves twice and the sand runs double'() {
    const b = begin('chronubis', ['tackle'], wall(['tackle', 'softboiled']));
    drop(b, 0.5); go(b); go(b, 'move 2'); go(b, 'move 2'); go(b, 'move 2'); drop(b, 0.25); go(b); assert(said(b, 'Time runs double'));
    const n = count(b, '|Tackle|'), sand = +meter(b)[1]; go(b, 'move 2');
    assert.equal(count(b, '|Tackle|'), n + 2); assert([sand - 2, 5].includes(+meter(b)[1]));
  },
  'signature: used every fourth turn, by a boss that knows it'() {
    for (const [who, move, name] of [['anvilox', 'hammerfall', 'Hammerfall'], ['mycelune', 'midnightbloom', 'Midnight Bloom'], ['pharolume', 'lastbeacon', 'Last Beacon']]) {
      const b = begin(who, ['splash', move], wall(['splash']), {boss: 'Magikarp'});
      for (let i = 0; i < 8; i++) { lead(b).sethp(lead(b).maxhp); go(b); }
      assert.equal(count(b, `|${name}|p1a`), 2, who);
    }
  },
  'turn the glass: works for a caught one too, without a boss mark'() {
    const b = begin(null, ['splash'], [pack('Giratina', LEAD, ['splash', 'turntheglass'])]);
    go(b); go(b); go(b); lead(b).sethp(50); boss(b).sethp(60); go(b, 'move 2');
    assert.equal(lead(b).hp, lead(b).maxhp); assert.equal(boss(b).hp, boss(b).maxhp);
  },
};
let failed = 0;
for (const [name, test] of Object.entries(T)) {
  if (arg('--only') && !name.startsWith(arg('--only'))) continue;
  errors.length = 0;
  try { test(); assert.deepEqual(errors, []); rawLog('ok   ' + name); } catch (err) { failed++; rawLog('FAIL ' + name + '\n     ' + (err.stack || err).split('\n').slice(0, 7).join('\n     ') + (errors[0] ? '\n     ' + errors[0].slice(0, 400) : '')); }
}
rawLog(failed ? failed + ' failed' : 'all passed');
process.exit(failed ? 1 : 0);
