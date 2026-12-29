#!/usr/bin/env node
// How hard the six constellation bosses are: plays each one many times against set teams and ways of playing, in the REAL Showdown simulator.
//   node validation/showdown/boss_balance.js --showdown-dir <Showdown with raid-patch.js> --moves-dir <folder with the six moves' .js files>
//        [--only orrowl,anvilox] [--teams casual,good] [--policies sensible,ai] [--fights 200] [--more 600] [--jobs 4] [--knob name=value ...]
//        [--potions 5] [--boss-ai strong|random] [--json <file>]
//   ... --show <boss>:<team>:<policy>:<seed>    prints one fight's log
//   ... --check                                 checks every set against the simulator's learnsets
//
// A measuring tool, not a test. It changes no rule: a --knob swaps one number in a copy of the rules held in memory.
//
// What is copied from the server: the boss's species file (types, base stats, first ability, weight), its level, moves and marks (BossFights.java), base PP,
// no held item, no EVs, a random nature and random IVs, and its AI. That AI is Cobblemon's StrongBattleAI at skill 5, which for four damaging moves and
// nobody to switch to comes down to "the most damage by its own rough sum": base stats only, no items, the listed power (0 for Heat Crash) and the foe's
// first ability. The rules' locked moves (Grand Alignment, every fourth turn's signature) come from the simulator.
// What is not modelled: ascension affixes and stars on the player's Pokemon, Terastallization, Mega Evolution, and players better than these policies.
const fs = require('fs'), path = require('path'), Module = require('module'), {fork} = require('child_process');
const argAll = name => process.argv.flatMap((a, i) => a === name ? [process.argv[i + 1]] : []), arg = name => argAll(name)[0] || null;
const SHOWDOWN = path.resolve(arg('--showdown-dir') || 'showdown'), MOVES = path.resolve(arg('--moves-dir') || 'moves');
const MAIN = path.resolve(__dirname, '../../ascensionlib/src/main'), RES = path.join(MAIN, 'resources/assets/ascensionlib/showdown');
const FEW = +(arg('--fights') || 200), MORE = +(arg('--more') || 600), POTIONS = +(arg('--potions') || 0), RANDOM_AI = arg('--boss-ai') === 'random';
const TURN_LIMIT = 200;

// ---- the numbers that can be tried out: where each stands in the rules, and what it becomes ----
const KNOBS = {
  'orrowl.shield': [/taking: \(\) => Math\.pow\(0\.8, planets\)/, v => `taking: () => Math.pow(${v}, planets)`],
  'orrowl.back': [/Math\.min\(3, planets \+ 2\)/, v => `Math.min(3, planets + ${v})`],
  'orrowl.speed': [/f\.boost\(\{spe: 1\}, 'Spinning Rings'\)/, v => `f.boost({spe: ${v}}, 'Spinning Rings')`],
  'rimewyrm.armor': [/1 - 0\.15 \* armor/, v => `1 - ${v} * armor`],
  'rimewyrm.burst': [/f\.hurt\(foe, 0\.25\);\s+braced/, v => `f.hurt(foe, ${v}); braced`],
  'rimewyrm.cold': [/0\.02 \+ 0\.02 \* cold/, v => `${v} + ${v} * cold`],
  'anvilox.heat': [/1 \+ 0\.08 \* heat/, v => `1 + ${v} * heat`],
  'anvilox.open': [/\(open \? 1\.3 : 1\),/, v => `(open ? ${v} : 1),`],
  'anvilox.takes': [/taking: \(\) => open \? 1\.3 : 1/, v => `taking: () => open ? 1.3 : ${v}`],
  'pharolume.lamp': [/lit === foe \? 1\.5 : 1/, v => `lit === foe ? ${v} : 1`],
  'mycelune.bloom': [/f\.hurt\(foe, 0\.25\);\s+if \(f\.boss\.hp/, v => `f.hurt(foe, ${v}); if (f.boss.hp`],
  'chronubis.regain': [/REGAIN = 0\.08/, v => `REGAIN = ${v}`],
  'chronubis.twice': [/twice === f\.battle\.turn \? 0\.5 : 1/, v => `twice === f.battle.turn ? ${v} : 1`],
};

// for any boss: .deals and .takes multiply what its moves do and what it takes (before the hide's 35%), .cap is the most of its health one hit may take, in percent
const EVERY = /if \(times !== 1\) return this\.chainModify\(times\);/;

// ---- the simulator, with the bosses' moves, species and (perhaps changed) rules ----
globalThis.__ASCENSION_FX_TEST__ = globalThis.__TOWER_FX_TEST__ = true;
const print = console.log, broken = [];
console.log = (...a) => { if (/'s fight:/.test(String(a[0]))) broken.push(a.join(' ')); };       // the rules fail open: count it when they do
require(path.join(SHOWDOWN, 'raid-patch.js'));
const {Battle} = require(path.join(SHOWDOWN, 'sim/battle')), {Cobblemon} = require(path.join(SHOWDOWN, 'sim/cobblemon/cobblemon')), {Dex} = require(path.join(SHOWDOWN, 'sim/dex'));
const RULES = path.join(RES, 'ext-ascensionlib-bosses.js');
let source = fs.readFileSync(RULES, 'utf8');
const caps = {};
for (const [name, value] of argAll('--knob').map(text => text.split('='))) {
  const [who, what] = name.split('.');
  if (what === 'cap') { caps[who] = +value; continue; }
  if (what === 'deals' || what === 'takes') {
    if (!EVERY.test(source)) throw new Error('The rules have changed: ' + name);
    source = source.replace(EVERY, `if (name === '${who}' && ${what === 'deals' ? 'isBoss(source) && target !== boss' : 'against(source, target)'}) this.chainModify(${+value}); $&`);
    continue;
  }
  if (!KNOBS[name] || !KNOBS[name][0].test(source) || !Number.isFinite(+value)) throw new Error('No such knob, or the rules have changed: ' + name);
  source = source.replace(KNOBS[name][0], KNOBS[name][1](+value));
}
const rules = new Module(RULES, module);
rules.filename = RULES; rules.paths = module.paths; rules._compile(source, RULES); rules.loaded = true;
require.cache[RULES] = rules;                                                                    // what ascension-fx requires
const {RIDDLES} = rules.exports;
require(path.join(RES, 'ascension-fx.js')).install({Battle});
const register = (kind, data, id) => Cobblemon.getRegistry(kind).register(data, id);
for (const file of fs.readdirSync(MOVES)) register('move', eval('(' + fs.readFileSync(path.join(MOVES, file), 'utf8') + ')'), path.basename(file, '.js'));
const cap = word => word[0].toUpperCase() + word.slice(1);
const JAVA = fs.readFileSync(path.join(process.env.ASCENSIONCHARTERS_DIR || path.resolve(__dirname, '../../../AscensionCharters'), 'src/main/java/com/ascensionlib/atlas/BossFights.java'), 'utf8');
const HIDE_CAP = +/int HIDE = (\d+)/.exec(fs.readFileSync(path.join(MAIN, 'java/com/ascensionlib/battle/BossCrown.java'), 'utf8'))[1];
const LEVEL = +/int LEVEL = (\d+)/.exec(JAVA)[1];
const BOSSES = {};
for (const [, name, moves] of JAVA.matchAll(/^\s{8}([A-Z]+)\([\d.]+f, List\.of\(([^)]+)\)/gm)) {
  const id = name.toLowerCase(), file = JSON.parse(fs.readFileSync(path.join(MAIN, `resources/data/cobblemon/species/custom/${id}.json`), 'utf8')), s = file.baseStats;
  const ability = Dex.abilities.get(file.abilities.find(a => !a.startsWith('h:'))).name;
  register('species', {name: file.name, types: [file.primaryType, file.secondaryType].filter(Boolean).map(cap), abilities: {0: ability}, weightkg: file.weight / 10, heightm: file.height / 10, gender: 'N',
    baseStats: {hp: s.hp, atk: s.attack, def: s.defence, spa: s.special_attack, spd: s.special_defence, spe: s.speed}}, id);
  BOSSES[id] = {id, species: file.name, ability, moves: moves.match(/[a-z]+/g), physical: s.attack > s.special_attack};
}
for (const kind of ['move', 'species']) Cobblemon.getRegistry(kind).invalidate();
register('bagItem', {use(battle, pokemon, itemId, data) { if (pokemon.heal(parseInt(data[0]))) battle.add('-heal', pokemon, pokemon.getHealth, '[from] bagitem: ' + itemId); pokemon.cureStatus(); }}, 'fullrestore');

// ---- the teams: species, ability, item, nature, EVs (HP Atk Def SpA SpD Spe), moves ----
const EVEN = '84,84,84,84,84,84', PHYS = '4,252,0,0,0,252', SPEC = '4,0,0,252,0,252', FATDEF = '252,0,252,0,4,0', FATSPD = '252,0,4,0,252,0', BULKATK = '252,252,0,0,4,0', BULKSPA = '252,0,0,252,4,0';
const CASUAL = [
  ['Charizard', 'blaze', 'charcoal', 'Hardy', EVEN, 'flamethrower,airslash,dragonpulse,slash'],
  ['Lucario', 'innerfocus', 'leftovers', 'Hardy', EVEN, 'aurasphere,flashcannon,darkpulse,extremespeed'],
  ['Gengar', 'cursedbody', 'spelltag', 'Hardy', EVEN, 'shadowball,sludgebomb,thunderbolt,darkpulse'],
  ['Gyarados', 'intimidate', 'mysticwater', 'Hardy', EVEN, 'waterfall,crunch,icefang,aquatail'],
  ['Snorlax', 'thickfat', 'leftovers', 'Hardy', EVEN, 'bodyslam,crunch,earthquake,icepunch'],
  ['Gardevoir', 'trace', 'twistedspoon', 'Hardy', EVEN, 'psychic,moonblast,thunderbolt,shadowball']];
const KINGAMBIT = ['Kingambit', 'defiant', 'leftovers', 'Adamant', BULKATK, 'kowtowcleave,ironhead,suckerpunch,protect'];
const ROTOM = ['Rotom-Wash', 'levitate', 'leftovers', 'Modest', BULKSPA, 'thunderbolt,hydropump,willowisp,protect'];
const HYDREIGON = ['Hydreigon', 'levitate', 'lifeorb', 'Timid', SPEC, 'darkpulse,fireblast,dragonpulse,roost'];
const CORVIKNIGHT = ['Corviknight', 'pressure', 'leftovers', 'Impish', FATDEF, 'bravebird,ironhead,roost,protect'];
// A team that was really played in game, to hold the numbers against; its EVs and items are not known, so it comes bare and trained.
const PLAYED = [['Gholdengo', 'goodasgold', SPEC, 'shadowball,makeitrain,recover,thunderbolt'], ['Kingambit', 'defiant', PHYS, 'kowtowcleave,ironhead,suckerpunch,swordsdance'],
  ['Dragapult', 'clearbody', SPEC, 'shadowball,dracometeor,flamethrower,thunderbolt'], ['Garchomp', 'roughskin', PHYS, 'earthquake,dragonclaw,stoneedge,swordsdance'],
  ['Volcarona', 'flamebody', SPEC, 'fierydance,bugbuzz,gigadrain,quiverdance'], ['Rotom', 'levitate', SPEC, 'thunderbolt,hydropump,willowisp,voltswitch']];
const TEAMS = {
  'played-bare': () => PLAYED.map(([who, ability, , moves]) => [who, ability, 'none', 'Hardy', '0,0,0,0,0,0', moves]),
  'played-itemless': () => PLAYED.map(([who, ability, evs, moves]) => [who, ability, 'none', 'Hardy', evs, moves]),
  'played-trained': () => PLAYED.map(([who, ability, evs, moves]) => [who, ability, 'leftovers', 'Hardy', evs, moves]),
  casual: () => CASUAL, underlevelled: () => CASUAL,
  good: () => [
    ['Corviknight', 'pressure', 'leftovers', 'Impish', FATDEF, 'bravebird,bodypress,roost,protect'],
    ['Garchomp', 'roughskin', 'lifeorb', 'Jolly', PHYS, 'earthquake,dragonclaw,stoneedge,protect'],
    ['Toxapex', 'regenerator', 'blacksludge', 'Bold', FATDEF, 'surf,toxic,recover,banefulbunker'],
    ['Dragapult', 'clearbody', 'lifeorb', 'Timid', SPEC, 'shadowball,dracometeor,flamethrower,thunderbolt'],
    KINGAMBIT,
    ['Clefable', 'magicguard', 'leftovers', 'Calm', FATSPD, 'moonblast,flamethrower,softboiled,protect']],
  counter: boss => ({
    orrowl: [KINGAMBIT, HYDREIGON,
      ['Incineroar', 'intimidate', 'assaultvest', 'Careful', FATSPD, 'flareblitz,darkestlariat,knockoff,earthquake'],
      ['Tyranitar', 'sandstream', 'leftovers', 'Adamant', BULKATK, 'crunch,firepunch,stoneedge,protect'],
      ['Volcarona', 'flamebody', 'leftovers', 'Timid', SPEC, 'fierydance,bugbuzz,morningsun,protect'],
      ['Ceruledge', 'flashfire', 'leftovers', 'Adamant', BULKATK, 'bitterblade,shadowclaw,closecombat,protect']],
    rimewyrm: [
      ['Blaziken', 'speedboost', 'leftovers', 'Adamant', PHYS, 'flareblitz,closecombat,stoneedge,protect'],
      ['Lucario', 'innerfocus', 'lifeorb', 'Timid', SPEC, 'aurasphere,flashcannon,vacuumwave,protect'],
      ['Sylveon', 'pixilate', 'leftovers', 'Modest', BULKSPA, 'moonblast,shadowball,wish,protect'],
      ['Scizor', 'technician', 'leftovers', 'Adamant', BULKATK, 'bulletpunch,closecombat,knockoff,protect'],
      ['Conkeldurr', 'guts', 'assaultvest', 'Adamant', BULKATK, 'drainpunch,machpunch,stoneedge,knockoff'],
      ['Ninetales-Alola', 'snowwarning', 'leftovers', 'Timid', SPEC, 'moonblast,blizzard,freezedry,protect']],
    anvilox: [ROTOM,
      ['Swampert', 'torrent', 'leftovers', 'Adamant', BULKATK, 'earthquake,liquidation,icepunch,protect'],
      ['Gastrodon', 'stormdrain', 'leftovers', 'Bold', FATDEF, 'earthpower,surf,recover,protect'],
      ['Quagsire', 'unaware', 'leftovers', 'Impish', FATDEF, 'earthquake,liquidation,recover,protect'],
      ['Gyarados', 'intimidate', 'leftovers', 'Adamant', BULKATK, 'waterfall,earthquake,crunch,protect'],
      ['Hippowdon', 'sandstream', 'leftovers', 'Impish', FATDEF, 'earthquake,crunch,slackoff,protect']],
    pharolume: [KINGAMBIT, HYDREIGON, ROTOM,
      ['Magnezone', 'sturdy', 'leftovers', 'Modest', BULKSPA, 'thunderbolt,flashcannon,voltswitch,protect'],
      ['Meowscarada', 'overgrow', 'lifeorb', 'Jolly', PHYS, 'flowertrick,knockoff,suckerpunch,protect'],
      ['Tyranitar', 'sandstream', 'assaultvest', 'Adamant', BULKATK, 'crunch,stoneedge,earthquake,icepunch']],
    mycelune: [CORVIKNIGHT,
      ['Metagross', 'clearbody', 'leftovers', 'Adamant', BULKATK, 'meteormash,psychicfangs,earthquake,protect'],
      ['Excadrill', 'moldbreaker', 'leftovers', 'Adamant', BULKATK, 'earthquake,ironhead,rapidspin,protect'],
      ['Gholdengo', 'goodasgold', 'leftovers', 'Modest', BULKSPA, 'flashcannon,psyshock,recover,protect'],
      ['Magnezone', 'sturdy', 'assaultvest', 'Modest', BULKSPA, 'flashcannon,thunderbolt,triattack,voltswitch'],
      ['Volcarona', 'flamebody', 'leftovers', 'Timid', SPEC, 'fierydance,psychic,morningsun,protect']],
    chronubis: [ROTOM,
      ['Milotic', 'marvelscale', 'leftovers', 'Bold', FATDEF, 'surf,icebeam,recover,protect'],
      ['Mandibuzz', 'overcoat', 'leftovers', 'Impish', FATDEF, 'foulplay,knockoff,roost,toxic'],
      ['Gyarados', 'intimidate', 'leftovers', 'Adamant', BULKATK, 'waterfall,crunch,icefang,protect'],
      ['Rillaboom', 'overgrow', 'leftovers', 'Adamant', BULKATK, 'drumbeating,knockoff,drainpunch,protect'],
      ['Weavile', 'pressure', 'lifeorb', 'Jolly', PHYS, 'knockoff,nightslash,iciclecrash,protect']],
  })[boss],
};
const POLICIES = ['one-move', 'sensible', 'knows'];
const NATURES = Dex.natures.all().map(n => n.name), OWN = {rimewyrm: 'auroracollapse', anvilox: 'hammerfall', pharolume: 'lastbeacon', mycelune: 'midnightbloom'};
const uuid = n => `${String(n).repeat(8)}-0000-0000-0000-000000000000`, BOSS = uuid(9);
const pack = (species, id, ability, item, nature, evs, ivs, moves, level) => {
  const pp = moves.map(move => Dex.moves.get(move).pp);
  return [species, species, id, '', '', '', item, ability, moves.join(','), pp.map(n => n + '/' + n).join(','), nature, evs, '', ivs, '', String(level), ''].join('|');
};

/** Numbers of its own, so that what a policy or the setup draws does not move the battle's. */
function dice(seed) { let a = (seed + 1) * 0x9E3779B1 >>> 0; return () => { a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; }; }

function begin(bossId, teamName, seed) {
  const roll = dice(seed), boss = BOSSES[bossId], upTo = n => Math.floor(roll() * n);
  const team = TEAMS[teamName](bossId), casual = team === CASUAL, level = teamName === 'underlevelled' ? 80 : 100;
  const order = teamName.startsWith('played') ? team : team.map((mon, i) => [roll(), i]).sort((a, b) => a[0] - b[0]).map(pair => team[pair[1]]);               // whoever happens to stand first
  const format = {mod: 'cobblemon', gameType: 'singles', gen: 9, ruleset: ['Obtainable', '+Past', '+Unobtainable'], effectType: 'Format',
    ascensionFx: {v: 1, mons: {[BOSS]: [{i: 'boss_hide', p: caps[bossId] || HIDE_CAP}, {i: 'fight_' + bossId, p: 1}]}}};
  const battle = new Battle({format, seed: [1, 2, 3, 4].map(() => upTo(65536))});
  battle.setPlayer('p1', {name: 'Player', team: order.map((mon, i) => pack(mon[0], uuid(i + 1), mon[1], mon[2], mon[3], mon[4], casual ? '20,20,20,20,20,20' : '31,31,31,31,31,31', mon[5].split(','), level)).join(']')});
  battle.setPlayer('p2', {name: 'Boss', team: pack(boss.species, BOSS, Dex.toID(boss.ability), 'none', NATURES[upTo(NATURES.length)], '0,0,0,0,0,0', [1, 2, 3, 4, 5, 6].map(() => upTo(32)).join(','), boss.moves, LEVEL)});
  battle.roll = roll;
  return battle;
}

// ---- sums both sides use ----
const IMMUNE = {levitate: 'Ground', flashfire: 'Fire', waterabsorb: 'Water', stormdrain: 'Water', eartheater: 'Ground', sapsipper: 'Grass', voltabsorb: 'Electric', motordrive: 'Electric', immunity: 'Poison'};
const stage = n => n >= 0 ? (2 + n) / 2 : 2 / (2 - n);
const typing = (battle, move, target) => battle.dex.getImmunity(move.type, target.types) ? 2 ** battle.dex.getEffectiveness(move.type, target.types) : 0;

/** StrongBattleAI.calculateDamage, quirks and all: a +1 counts as doubled, abilities are the species' first, and its own burn is not seen. */
function roughSum(battle, boss, moveId, foe) {
  const move = battle.dex.moves.get(moveId), first = battle.dex.toID(foe.species.abilities[0]);
  if (IMMUNE[first] === move.type && first !== 'waterbubble') return 0;
  const stat = (mon, s) => (2 * mon.species.baseStats[s] + 36) * (mon.boosts[s] > 1 ? (2 + mon.boosts[s]) / 2 : 2 / (2 - mon.boosts[s]));
  const physical = move.category === 'Physical', ratio = physical ? stat(boss, 'atk') / stat(foe, 'def') : stat(boss, 'spa') / stat(foe, 'spd');
  return ((2 * boss.level / 5 + 2 | 0) * move.basePower * ratio / 50 + 2) * (boss.species.types.includes(move.type) ? 1.5 : 1) * typing(battle, move, foe) * (foe.status === 'brn' && physical ? 0.5 : 1);
}
function bossChoice(battle) {
  const side = battle.sides[1], can = side.activeRequest.active[0].moves.map((move, i) => ({...move, slot: i + 1})).filter(move => !move.disabled && move.pp !== 0);
  if (can.length <= 1) return 'move ' + (can[0] ? can[0].slot : 1);
  if (RANDOM_AI) return 'move ' + can[Math.floor(battle.roll() * can.length)].slot;
  let best = can[0], most = -1;
  for (const move of can) { const sum = roughSum(battle, side.active[0], move.id, battle.sides[0].active[0]); if (sum > most) { most = sum; best = move; } }
  return 'move ' + best.slot;
}

/** What a player who knows the game expects of a hit, before anything of the boss's own: the usual formula at its average roll. */
function expected(battle, from, move, to) {
  if (move.category === 'Status') return 0;
  let types = typing(battle, move, to);
  if (move.id === 'freezedry' && to.types.includes('Water')) types *= 4;
  if (IMMUNE[to.ability] === move.type && from.ability !== 'moldbreaker') types = 0;
  if (!types) return 0;
  const physical = move.category === 'Physical', using = move.id === 'foulplay' ? to : from, stat = move.id === 'bodypress' ? 'def' : physical ? 'atk' : 'spa', against = move.overrideDefensiveStat || (physical ? 'def' : 'spd');
  let power = move.basePower;
  if (move.id === 'heatcrash') { const r = from.species.weightkg / to.species.weightkg; power = r >= 5 ? 120 : r >= 4 ? 100 : r >= 3 ? 80 : r >= 2 ? 60 : 40; }
  if (move.id === 'hammerfall') power += 20 * Math.max(0, from.boosts.atk);
  if (from.ability === 'technician' && power <= 60) power *= 1.5;
  let times = (from.types.includes(move.type) ? 1.5 : 1) * types * 0.925;
  if (from.item === 'lifeorb') times *= 1.3;
  if ({charcoal: 'Fire', mysticwater: 'Water', spelltag: 'Ghost', twistedspoon: 'Psychic'}[from.item] === move.type) times *= 1.2;
  if (from.status === 'brn' && physical && from.ability !== 'guts') times *= 0.5;
  if (to.ability === 'thickfat' && (move.type === 'Fire' || move.type === 'Ice')) times *= 0.5;
  if (to.item === 'assaultvest' && against === 'spd') times /= 1.5;
  if (move.willCrit) times *= 1.5;
  const attack = using.storedStats[stat] * stage(using.boosts[stat]), defence = to.storedStats[against] * stage(to.boosts[against]);
  return ((2 * from.level / 5 + 2 | 0) * power * attack / defence / 50 + 2) * times;
}
const sure = move => move.accuracy === true ? 1 : move.accuracy / 100;

// ---- the players ----
const RECOVER = new Set(['recover', 'roost', 'softboiled', 'slackoff', 'morningsun']), GUARD = new Set(['protect', 'banefulbunker']), SWEEP = new Set(['rapidspin', 'defog']);
const HIDE = 0.35;       // what the boss's hide lets through of a hit

/** What anyone watching the fight has been told so far, read from its log. */
function watch(battle, seen) {
  for (; seen.at < battle.log.length; seen.at++) {
    const line = battle.log[seen.at], part = line.split('|');
    if (part[1] === 'turn') seen.turn = +part[2];
    else if (part[1] === '-bossmeter') seen.meter = {kind: part[2], value: +part[3], label: part[5]};
    else if (part[1] === '-bossstage') seen.stage = part[3];
    else if (line.includes('dives under')) seen.dive = seen.turn + 1;
    else if (line.includes('Steam hides it')) seen.steam = seen.turn + 1;
    else if (line.includes('What am I?')) seen.riddle = {type: Object.keys(RIDDLES).find(type => line.includes(RIDDLES[type])), until: seen.turn + 2};
    else if (line.includes('answer is right') || line.includes('No answer.')) seen.riddle = null;
  }
}

function playerChoice(battle, policy, bossId, seen) {
  const side = battle.sides[0], boss = battle.sides[1].active[0], request = side.activeRequest, knows = policy === 'knows';
  watch(battle, seen);
  const {meter = {}} = seen, turn = battle.turn, me = side.active[0];
  const bench = side.pokemon.filter(mon => mon !== me && !mon.fainted && mon.hp > 0), slotOf = mon => side.pokemon.indexOf(mon) + 1;
  const movesOf = mon => mon.moveSlots.filter(slot => slot.pp > 0 && !slot.disabled).map(slot => battle.dex.moves.get(slot.id));
  const lit = mon => meter.kind === 'lamp' && meter.label.endsWith(' on ' + mon.name);
  /** The share of the boss's health a move is expected to take, and with "knows" what it is worth to the rule. */
  const worth = (mon, move) => {
    let damage = expected(battle, mon, move, boss);
    if (!damage) return 0;
    const strong = typing(battle, move, boss) > 1 || move.basePower >= 100 || move.willCrit;
    let bonus = 1;
    if (knows && bossId === 'orrowl' && meter.kind === 'planets' && meter.value) { damage *= 0.8 ** meter.value; if (strong) bonus = 1.6; }
    if (knows && bossId === 'rimewyrm' && meter.kind === 'armor' && meter.value) { damage *= 1 - 0.15 * meter.value; if (move.type === 'Fire' || move.type === 'Fighting') bonus = 1.4; }
    if (knows && bossId === 'anvilox' && move.type === 'Water' && meter.value >= 5) bonus = 1.3;
    if (knows && meter.kind === 'crew') return (strong ? 2 : 1) * sure(move);
    return Math.min((caps[bossId] || HIDE_CAP) / 100, damage * HIDE / boss.maxhp) * sure(move) * bonus;
  };
  const best = mon => movesOf(mon).reduce((top, move) => { const value = worth(mon, move); return value > top.value ? {move, value} : top; }, {move: null, value: 0});
  const force = mon => !knows ? 1 : bossId === 'anvilox' ? (1 + 0.08 * (meter.value || 0)) * (/open/.test(meter.label) ? 1.3 : 1) : bossId === 'chronubis' && seen.stage === 'last' ? 1.5 : 1;
  const hurts = BOSSES[bossId].moves.map(id => battle.dex.moves.get(id));
  /** The hit to expect from the boss against someone: its best, or for one who knows it, the move it is bound to use. */
  const threat = mon => {
    let hit = Math.max(...hurts.map(move => expected(battle, boss, move, mon))) * force(mon);
    if (knows && meter.kind === 'cold' && !mon.hasType('Ice')) hit += mon.maxhp * (0.02 + 0.02 * meter.value);
    return Math.max(1, hit);
  };
  const thisTurn = (mon, facing) => {
    if (knows && bossId === 'orrowl' && meter.kind === 'align') {
      const alignment = battle.dex.moves.get('grandalignment');
      if (boss.volatiles.twoturnmove) return expected(battle, boss, alignment, mon);
if (meter.value === 2) return 0;                      // it spends this turn charging
    }
    const move = knows && OWN[bossId] && turn % 4 === 0 ? battle.dex.moves.get(OWN[bossId]) : hurts.reduce((top, m) => expected(battle, boss, m, facing) > expected(battle, boss, top, facing) ? m : top);
    return expected(battle, boss, move, mon) * force(mon) * (knows && lit(mon) ? 1.5 : 1);
  };
  const first = mon => mon.storedStats.spe * stage(mon.boosts.spe) * (mon.status === 'par' ? 0.5 : 1) > boss.storedStats.spe * stage(boss.boosts.spe);
  /** What someone can still do before it falls. */
  const promise = (mon, hp) => hp <= 0 ? 0 : best(mon).value * Math.max(0.3, Math.min(10, Math.ceil(hp / threat(mon)) - (first(mon) ? 0 : 1)));
  const strongest = () => bench.reduce((top, mon) => { const value = promise(mon, mon.hp); return value > top.value ? {mon, value} : top; }, {mon: bench[0], value: -1}).mon;

  if (request.forceSwitch) return 'switch ' + slotOf(policy === 'one-move' || policy === 'ai' ? bench[0] : strongest());
  const active = request.active[0], open = active.moves.map((move, i) => ({id: move.id, slot: i + 1, off: move.disabled || move.pp === 0})).filter(move => !move.off);
  if (open.length <= 1) return 'move ' + (open[0] ? open[0].slot : 1);
  const use = move => 'move ' + open.find(each => each.id === move.id).slot, mine = open.map(each => battle.dex.moves.get(each.id));
  const attack = mine.reduce((top, move) => { const value = worth(me, move); return value > top.value ? {move, value} : top; }, {move: mine[0], value: 0});
  if (policy === 'ai') return use(mine.reduce((top, move) => roughSum(battle, me, move.id, boss) > roughSum(battle, me, top.id, boss) ? move : top));     // the boss's own way of choosing
  if (policy === 'one-move') {
    const last = mine.find(move => move.id === seen.repeat && seen.who === me);
    if (last) return use(last);
    seen.repeat = attack.move.id; seen.who = me;
    return use(attack.move);
  }

  const free = !active.trapped && bench.length > 0, share = me.hp / me.maxhp, incoming = thisTurn(me, me), usual = threat(me);
  const heal = mine.find(move => RECOVER.has(move.id)), guard = seen.guarded === turn - 1 ? null : mine.find(move => GUARD.has(move.id));
  const protect = () => { seen.guarded = turn; return use(guard); }, goTo = mon => { seen.switched = turn; return 'switch ' + slotOf(mon); };
  if (seen.potions > 0 && share < 0.4 && incoming < me.maxhp * 0.7) { seen.potions--; return `useitem ${me.uuid} full_restore fullrestore ${me.maxhp}`; }
  if (knows) {
    if (bossId === 'orrowl' && boss.volatiles.twoturnmove) {
      if (guard && !me.hasType('Dark')) return protect();
      const dark = bench.filter(mon => mon.hasType('Dark')).sort((a, b) => b.hp - a.hp)[0];
      if (free && dark && !me.hasType('Dark') && incoming > me.hp * 0.5) return goTo(dark);
    }
    if (bossId === 'rimewyrm' && seen.dive === turn) {
      if (guard) return protect();
      if (heal && share < 0.8) return use(heal);
      const other = free && bench.filter(mon => mon.hp > mon.maxhp * 0.3 && movesOf(mon).some(move => GUARD.has(move.id) || move.type === 'Fire')).sort((a, b) => promise(b, b.hp - b.maxhp / 4) - promise(a, a.hp - a.maxhp / 4))[0];
      if (other && me.hp <= me.maxhp * 0.25) return goTo(other);
    }
    if (bossId === 'pharolume' && lit(me)) {
      if (guard) return protect();
      if (free && incoming >= me.hp) { const shade = bench.filter(mon => thisTurn(mon, me) < mon.hp * 0.5).sort((a, b) => promise(b, b.hp) - promise(a, a.hp))[0]; if (shade) return goTo(shade); }
    }
    if (bossId === 'mycelune' && meter.kind === 'spores') {
      const clears = move => (move.type === 'Fire' || move.type === 'Flying' || move.flags.wind || SWEEP.has(move.id)) && (move.category === 'Status' ? move.id === 'defog' : typing(battle, move, boss) > 0);
      // a bloom costs a quarter of someone's health and heals the boss a little: worth a weaker hit, not worth a switch
      const sweep = meter.value === 4 && me.hp > incoming && mine.filter(clears).sort((a, b) => worth(me, b) - worth(me, a))[0];
      if (sweep && (worth(me, sweep) > attack.value * 0.4 || share > 0.5)) return use(sweep);
    }
    if (bossId === 'chronubis' && seen.riddle && turn <= seen.riddle.until) {
      const answer = mine.filter(move => move.type === seen.riddle.type).sort((a, b) => worth(me, b) - worth(me, a))[0];
      if (answer) return use(answer);
      if (turn < seen.riddle.until && free) { const sage = bench.filter(mon => movesOf(mon).some(move => move.type === seen.riddle.type) && thisTurn(mon, me) < mon.hp * 0.35).sort((a, b) => promise(b, b.hp) - promise(a, a.hp))[0]; if (sage) return goTo(sage); }
    }
  }
  const flips = knows && bossId === 'chronubis' && meter.value <= (seen.stage === 'last' ? 2 : 1), past = flips && (battle.glass || []).find(entry => entry.turn === turn - 3);
  const givenBack = past && past.hp[me.uuid] > me.hp && incoming < me.hp;         // the glass will heal it by itself
  if (heal && !givenBack && share <= 0.5 && usual < me.maxhp * 0.45 && (first(me) || incoming < me.hp)) return use(heal);
  if (!boss.status && incoming < me.hp) {
    const toxic = mine.find(move => move.id === 'toxic'), burn = mine.find(move => move.id === 'willowisp');
    if (toxic && !boss.hasType('Steel') && !boss.hasType('Poison')) return use(toxic);
    if (burn && BOSSES[bossId].physical && !boss.hasType('Fire')) return use(burn);
  }
  if (free && !givenBack && (seen.switched || -9) < turn - 1) {
    // Every switch gives the boss a free hit, so only out of a matchup that is bad for hitting it, to someone who can hold the line, or away from sleep.
    const drowsy = me.volatiles.yawn && !me.status, holds = mon => movesOf(mon).some(move => RECOVER.has(move.id)) && threat(mon) < mon.maxhp * 0.4;
    let better = null, most = drowsy ? attack.value : promise(me, me.hp) * 1.8;
    for (const mon of bench) {
      const hit = thisTurn(mon, me);
      if (hit > mon.maxhp * 0.4 || hit >= mon.hp || !drowsy && attack.value > best(mon).value * 0.6 && (holds(me) || !holds(mon))) continue;
      const value = promise(mon, mon.hp - hit);
      if (value > most) { most = value; better = mon; }
    }
    if (better) return goTo(better);
  }
  return use(attack.move);
}

// ---- one fight, and what ended it ----
function play(bossId, teamName, policy, seed) {
  const battle = begin(bossId, teamName, seed), seen = {at: 0, turn: 0, potions: POTIONS};
  let guard = 0;
  while (!battle.ended && battle.turn <= TURN_LIMIT && guard++ < TURN_LIMIT * 4) {
    const [mine, theirs] = battle.sides;
    const choices = [];
    if (mine.requestState && !mine.isChoiceDone()) choices.push(['p1', playerChoice(battle, policy, bossId, seen)]);
    if (theirs.requestState && !theirs.isChoiceDone()) choices.push(['p2', bossChoice(battle)]);
    for (const [who, what] of choices) if (!battle.choose(who, what) && !battle.sides[who === 'p1' ? 0 : 1].isChoiceDone()) { seen.refused = (seen.refused || 0) + 1; battle.choose(who, 'default'); }
  }
  return {battle, won: battle.winner === 'Player', turns: battle.turn, lost: battle.sides[0].pokemon.filter(mon => mon.fainted || !mon.hp).length, late: !battle.ended, refused: seen.refused || 0,
    left: battle.sides[1].pokemon[0].hp / battle.sides[1].pokemon[0].maxhp, causes: causes(battle.log)};
}
/** What gave each of the player's fallen its last blow. */
function causes(log) {
  const found = {};
  let last = '', now = '', residual = false;
  for (const line of log) {
    const part = line.split('|');
    if (line === '|') { residual = true; now = 'cold'; }
    else if (part[1] === 'turn') residual = false;
    else if (part[1] === 'move') { now = part[2].startsWith('p2') ? part[3] : 'own'; }
    else if (part[1] === '-message' && residual) now = /bursts through/.test(line) ? 'Ice burst' : /spores bloom/.test(line) ? 'Spore bloom' : /swing their lanterns/.test(line) ? 'Sailors' : now;
    else if (part[1] === '-damage' && part[2].startsWith('p1')) { const from = part.find(p => p.startsWith('[from]')); last = from ? from.slice(7).replace(/^item: |^ability: /, '') : now; }
    else if (part[1] === 'faint' && part[2].startsWith('p1')) { found[last] = (found[last] || 0) + 1; }
  }
  return found;
}

const median = list => { const sorted = [...list].sort((a, b) => a - b), half = sorted.length >> 1; return sorted.length % 2 ? sorted[half] : (sorted[half - 1] + sorted[half]) / 2; };
function cell([boss, team, policy]) {
  const fights = [];
  const run = upTo => { for (let seed = fights.length; seed < upTo; seed++) { const {battle, ...told} = play(boss, team, policy, seed); battle.destroy(); fights.push(told); } };
  run(FEW);
  const rate = () => fights.filter(f => f.won).length / fights.length;
  if (rate() > 0.25 && rate() < 0.75) run(Math.max(FEW, MORE));
  const blows = {};
  for (const f of fights) if (!f.won) for (const [why, n] of Object.entries(f.causes)) blows[why] = (blows[why] || 0) + n;
  const losses = fights.filter(f => !f.won);
  return {boss, team, policy, fights: fights.length, win: rate(), turns: median(fights.map(f => f.turns)), lost: median(fights.map(f => f.lost)), late: fights.filter(f => f.late).length,
    refused: fights.reduce((n, f) => n + f.refused, 0), left: losses.length ? median(losses.map(f => f.left)) : null, blows, broken: broken.length, firstBroken: broken[0]};
}

function check() {
  const {Learnsets} = require(path.join(SHOWDOWN, 'data/learnsets'));
  for (const name of Object.keys(TEAMS)) for (const boss of Object.keys(BOSSES)) for (const [species, ability, item, , , moves] of TEAMS[name](boss)) {
    const mon = Dex.species.get(species), known = new Set();
    for (let s = mon; s && s.exists; s = Dex.species.get(s.prevo || '')) for (const id of [s.id, Dex.toID(s.baseSpecies)]) Object.keys((Learnsets[id] || {}).learnset || {}).forEach(move => known.add(move));
    if (!mon.exists || item !== 'none' && !Dex.items.get(item).exists || !Object.values(mon.abilities).map(Dex.toID).includes(ability)) print('bad set', boss, species, ability, item);
    for (const move of moves.split(',')) if (!known.has(move)) print('not learned', name, boss, species, move);
  }
  print('sets checked');
}

if (process.send) {
  process.on('message', work => { if (!work) process.exit(0); process.send(cell(work)); });
  process.send(null);
} else if (process.argv.includes('--check')) check();
else if (arg('--show')) {
  const [boss, team, policy, seed] = arg('--show').split(':'), {battle, ...told} = play(boss, team, policy, +seed);
  print(battle.log.filter(line => !/^\|(pp_update|player|teamsize|gametype|gen|tier|rule|t:|split|upkeep|start|$)/.test(line)).map(line => line.replace(/, [\da-f-]{36}/g, '').replace(/: [\da-f-]{36}/g, '')).join('\n'));
  print(JSON.stringify(told), broken.slice(0, 2).join('\n'));
} else {
  const pick = (name, all) => arg(name) ? arg(name).split(',') : all, work = [], done = [], started = Date.now();
  for (const boss of pick('--only', Object.keys(BOSSES))) for (const team of pick('--teams', ['casual', 'good', 'counter', 'underlevelled'])) for (const policy of pick('--policies', POLICIES)) work.push([boss, team, policy]);
  const order = work.map(String), percent = n => (n * 100).toFixed(0).padStart(3) + '%';
  const finish = () => {
    done.sort((a, b) => order.indexOf(String([a.boss, a.team, a.policy])) - order.indexOf(String([b.boss, b.team, b.policy])));
    print('boss       team           policy     fights   win  3 tries  turns  lost  boss HP left when lost');
    for (const c of done) print([c.boss.padEnd(10), c.team.padEnd(14), c.policy.padEnd(9), String(c.fights).padStart(6), percent(c.win).padStart(6), percent(1 - (1 - c.win) ** 3).padStart(7), String(c.turns).padStart(6), String(c.lost).padStart(5),
      (c.left === null ? '-' : percent(c.left)).padStart(6), (c.late ? ` ${c.late} unfinished` : '') + (c.refused ? ` ${c.refused} refused choices` : '')].join(' '));
    print('\nLast blows in lost fights');
    for (const boss of [...new Set(done.map(c => c.boss))]) {
      const sum = {};
      for (const c of done) if (c.boss === boss) for (const [why, n] of Object.entries(c.blows)) sum[why] = (sum[why] || 0) + n;
      const all = Object.values(sum).reduce((a, b) => a + b, 0) || 1;
      print('  ' + boss.padEnd(10), Object.entries(sum).sort((a, b) => b[1] - a[1]).slice(0, 6).map(([why, n]) => `${why} ${percent(n / all).trim()}`).join(', '));
    }
    const wrong = done.find(c => c.firstBroken);
    if (wrong) print('\nA rule threw: ' + wrong.firstBroken.slice(0, 500));
    print(`\n${done.reduce((n, c) => n + c.fights, 0)} fights in ${((Date.now() - started) / 1000).toFixed(0)} s` + (argAll('--knob').length ? ', with ' + argAll('--knob').join(' ') : ''));
    if (arg('--json')) fs.writeFileSync(arg('--json'), JSON.stringify(done, null, 1));
  };
  const jobs = Math.max(1, Math.min(8, +(arg('--jobs') || 4), work.length)), total = work.length;
  for (let i = 0; i < jobs; i++) {
    const child = fork(__filename, process.argv.slice(2));
    child.on('message', result => {
      if (result) done.push(result);
      child.send(work.shift() || null);
      if (done.length === total) finish();
    });
    child.on('exit', code => { if (code) { print('A worker stopped with ' + code); process.exitCode = 1; } });
  }
}
