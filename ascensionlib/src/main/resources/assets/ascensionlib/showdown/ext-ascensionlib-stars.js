'use strict';
// Stars in battle (Season Design Bible, "Stars: sockets, meteors and corruption"): the crafted stars in a prestiged Pokemon's constellation sockets
// make one rule, "When <trigger>, <effect>, <twist>, <crown>". The payload carries one effect per working star, as star_<id> (or
// star_<id>_<warped|inverted|ascended> after a corruption). A rule needs a When and a Then; Twist and Crown only add to it. Without a Crown a
// rule fires once per battle.
//
// What each star does is DATA, generated from design/star-catalog.json by tools/build_stars.py; this file is the engine that reads it:
//   When  a clause, or a list of clauses any of which will do:
//         {on: [event], who: me|ally|foe|any, at?, turn?, every?, notEvery?, from?, turns?, arrived?, statused?, left?, first?, boss?, move?}
//   Then  [{op, to?, ...}]
//   Twist {self, times?, cost?, foe?, coin?, after?, next?, arrivals?, inherit?, foeInherits?, echoes?: [{in, times?, cost?}], every?}
//   Crown {limit, repeatCost?, forFoe?}
// An effect runs at a strength: 1 as written, 2 or 3 multiplies its amounts and durations, 0.5 halves them. An effect with no amount to halve
// (a status, a cure, clearing something, a boost of one stage) lands half the time instead.
// Every firing is bounded (STAR_MAX_FIRES a battle, chains STAR_MAX_DEPTH deep) and every hook fails open.
//
// Installed by CobbleRaids' extension loader as showdown/ext-ascensionlib-stars.js, beside ascension-fx, which require()s it. It does nothing on load.

const STAR_PREFIX = 'star_';
const STAR_MAX_FIRES = 40;      // all rules together in one battle
const STAR_MAX_DEPTH = 2;       // an effect that causes another trigger may chain this far, no further
const STAR_MAX_EVERY = 10;      // how many turns running an "every turn" twist can repeat
const STAR_MAX_QUEUE = 100;     // events handled after one action
const STAR_VARIANTS = ['warped', 'inverted', 'ascended'];
const HARD_STATUSES = new Set(['slp', 'frz', 'par']);   // a raid boss shrugs these off: they would decide the fight
/** Events the engine reads straight from the battle's own actions; every other one is read from its log. */
const ACTION_EVENTS = new Set(['ko', 'faint', 'in', 'out', 'low', 'turn_end', 'start', 'stayed', 'stripped', 'team']);
const BOOSTABLE = ['atk', 'def', 'spa', 'spd', 'spe'];   // what "my best stat" chooses between
const BLOCKS = /^move: (Protect|Wide Guard|Quick Guard|Mat Block|Max Guard)$/;
/** Chance is the battle's own seeded generator, so a replay flips the same way; a test may replace it. */
const hooks = {coin: battle => battle.random(2) === 0};

// BEGIN GENERATED STARS (tools/build_stars.py; do not edit by hand)
const STARS = {
  on_knockout: {"socket":"when","base":{"on":["ko"],"who":"me"},"warped":{"on":["faint"],"who":"any"},"inverted":{"on":["faint"],"who":"ally"},"ascended":{"on":["ko"],"who":"any"}},
  on_switch_in: {"socket":"when","base":{"on":["in"],"who":"me"},"warped":{"on":["in","out"],"who":"me"},"inverted":{"on":["in"],"who":"foe"},"ascended":{"on":["in"],"who":"any"}},
  on_low_hp: {"socket":"when","base":{"on":["low"],"who":"me","at":0.5},"warped":{"on":["low"],"who":"me","at":0.75},"inverted":{"on":["low"],"who":"foe","at":0.5},"ascended":{"on":["low"],"who":"any","at":0.5}},
  set_rain: {"socket":"then","base":[{"op":"weather","id":"raindance"}],"warped":[{"op":"weather","id":"primordialsea"},{"op":"hurt","to":"self","pct":10}],"inverted":[{"op":"clearWeather"}],"ascended":[{"op":"weather","id":"raindance","whileIn":true}]},
  speed_up: {"socket":"then","base":[{"op":"stage","to":"self","stat":"spe","by":1}],"warped":[{"op":"stage","to":"self","stat":"spe","by":2},{"op":"stage","to":"self","stat":"def","by":-1}],"inverted":[{"op":"stage","to":"foe","stat":"spe","by":-1}],"ascended":[{"op":"stage","to":"team","stat":"spe","by":1}]},
  wipe_boosts: {"socket":"then","base":[{"op":"clearBoosts","to":"foe"}],"warped":[{"op":"clearBoosts","to":"self"},{"op":"clearBoosts","to":"foe"}],"inverted":[{"op":"clearBoosts","to":"self","only":"drops"}],"ascended":[{"op":"flipBoosts","to":"foe"}]},
  heal_small: {"socket":"then","base":[{"op":"heal","to":"self","pct":8}],"warped":[{"op":"heal","to":"self","pct":16},{"op":"stage","to":"self","stat":"def","by":-1}],"inverted":[{"op":"hurt","to":"foe","pct":8}],"ascended":[{"op":"heal","to":"self","pct":8},{"op":"heal","to":"allies","pct":4}]},
  pass_on: {"socket":"twist","base":{"self":true,"inherit":1},"warped":{"self":true,"inherit":1,"foeInherits":true},"inverted":{"self":false,"inherit":1},"ascended":{"self":true,"inherit":6}},
  echo: {"socket":"twist","base":{"self":true,"echoes":[{"in":1}]},"warped":{"self":true,"echoes":[{"in":1,"cost":10},{"in":2,"cost":10}]},"inverted":{"self":false,"echoes":[{"in":1}]},"ascended":{"self":true,"every":true}},
  second_fire: {"socket":"crown","base":{"limit":2},"warped":{"limit":3,"repeatCost":20},"inverted":{"limit":1,"forFoe":true},"ascended":{"limit":12}},
  on_switch_out: {"socket":"when","base":{"on":["out"],"who":"me"},"warped":{"on":["out","faint"],"who":"me"},"inverted":[{"on":["out"],"who":"foe"},{"on":["low"],"who":"foe","at":0.5}],"ascended":{"on":["out","faint"],"who":"any"}},
  on_first_turn: {"socket":"when","base":{"on":["turn_end"],"who":"any","turn":1},"warped":[{"on":["turn_end"],"who":"any","turn":1},{"on":["hit"],"who":"me","first":true}],"inverted":[{"on":["stayed"],"who":"foe","turns":1,"arrived":true},{"on":["hit"],"who":"foe","first":true}],"ascended":{"on":["start"],"who":"any"}},
  on_third_turn: {"socket":"when","base":{"on":["turn_end"],"who":"any","every":3},"warped":{"on":["turn_end"],"who":"any","every":2},"inverted":{"on":["turn_end"],"who":"any","notEvery":3},"ascended":{"on":["turn_end"],"who":"any","from":3}},
  on_fifth_turn: {"socket":"when","base":{"on":["turn_end"],"who":"any","turn":5},"warped":{"on":["turn_end"],"who":"any","turn":3},"inverted":{"on":["stayed"],"who":"foe","turns":5},"ascended":{"on":["turn_end"],"who":"any","from":5}},
  on_weakness_hit: {"socket":"when","base":{"on":["took_super"],"who":"me"},"warped":{"on":["took_super","took_resisted"],"who":"me"},"inverted":{"on":["took_resisted"],"who":"me"},"ascended":{"on":["took_super"],"who":"any"}},
  on_weakness_found: {"socket":"when","base":{"on":["dealt_super"],"who":"me"},"warped":{"on":["dealt_super","dealt_resisted"],"who":"me"},"inverted":{"on":["dealt_resisted"],"who":"me"},"ascended":{"on":["dealt_super"],"who":"any"}},
  on_crit: {"socket":"when","base":{"on":["dealt_crit"],"who":"me"},"warped":{"on":["dealt_crit","miss"],"who":"me"},"inverted":{"on":["took_crit"],"who":"me"},"ascended":{"on":["dealt_crit"],"who":"any"}},
  on_crit_taken: {"socket":"when","base":{"on":["took_crit"],"who":"me"},"warped":{"on":["took_crit","took_super"],"who":"me"},"inverted":{"on":["dealt_crit"],"who":"me"},"ascended":{"on":["took_crit"],"who":"any"}},
  on_miss: {"socket":"when","base":{"on":["miss"],"who":"me"},"warped":{"on":["miss","failed"],"who":"me"},"inverted":{"on":["miss"],"who":"foe"},"ascended":{"on":["miss","failed"],"who":"any"}},
  on_dodge: {"socket":"when","base":{"on":["dodged"],"who":"me"},"warped":{"on":["dodged","blocked"],"who":"me"},"inverted":{"on":["miss"],"who":"me"},"ascended":{"on":["miss"],"who":"any"}},
  on_status: {"socket":"when","base":{"on":["status"],"who":"me"},"warped":{"on":["status","confused"],"who":"me"},"inverted":{"on":["cured"],"who":"me"},"ascended":{"on":["status"],"who":"any"}},
  on_foe_status: {"socket":"when","base":{"on":["status"],"who":"foe"},"warped":[{"on":["status"],"who":"foe"},{"on":["status"],"who":"me"}],"inverted":{"on":["cured"],"who":"foe"},"ascended":{"on":["stayed"],"who":"foe","statused":true}},
  on_stat_drop: {"socket":"when","base":{"on":["lowered"],"who":"me"},"warped":[{"on":["lowered"],"who":"me"},{"on":["raised"],"who":"foe"}],"inverted":{"on":["lowered"],"who":"foe"},"ascended":{"on":["lowered"],"who":"any"}},
  on_foe_raise: {"socket":"when","base":{"on":["raised"],"who":"foe"},"warped":[{"on":["raised"],"who":"foe"},{"on":["raised"],"who":"me"}],"inverted":{"on":["stripped"],"who":"foe"},"ascended":{"on":["raise_tried"],"who":"foe"}},
  on_stat_raise: {"socket":"when","base":{"on":["raised"],"who":"me"},"warped":{"on":["raised","lowered"],"who":"me"},"inverted":{"on":["stripped"],"who":"me"},"ascended":{"on":["raised"],"who":"any"}},
  on_heal: {"socket":"when","base":{"on":["healed"],"who":"me"},"warped":[{"on":["healed"],"who":"me"},{"on":["healed"],"who":"foe"}],"inverted":{"on":["healed"],"who":"foe"},"ascended":{"on":["healed","heal_tried"],"who":"me"}},
  on_quarter_hp: {"socket":"when","base":{"on":["low"],"who":"me","at":0.25},"warped":{"on":["low"],"who":"me","at":0.3333},"inverted":{"on":["low"],"who":"foe","at":0.25},"ascended":{"on":["low"],"who":"any","at":0.25}},
  on_last_stand: {"socket":"when","base":{"on":["team"],"who":"me","left":1},"warped":{"on":["team"],"who":"me","left":2},"inverted":[{"on":["team"],"who":"foe","left":1,"boss":false},{"on":["low"],"who":"foe","at":0.25,"boss":true}],"ascended":[{"on":["team"],"who":"me","left":1},{"on":["team"],"who":"foe","left":1,"boss":false},{"on":["low"],"who":"foe","at":0.25,"boss":true}]},
  set_sun: {"socket":"then","base":[{"op":"weather","id":"sunnyday"}],"warped":[{"op":"weather","id":"sunnyday","long":2},{"op":"hurt","to":"self","pct":10}],"inverted":[{"op":"clearWeather"},{"op":"stage","to":"foe","stat":"spa","by":-1}],"ascended":[{"op":"weather","id":"sunnyday","whileIn":true}]},
  set_sand: {"socket":"then","base":[{"op":"weather","id":"sandstorm"}],"warped":[{"op":"weather","id":"sandstorm","long":2},{"op":"stage","to":"self","stat":"spd","by":-1}],"inverted":[{"op":"clearWeather"},{"op":"stage","to":"foe","stat":"accuracy","by":-1}],"ascended":[{"op":"weather","id":"sandstorm","whileIn":true}]},
  set_snow: {"socket":"then","base":[{"op":"weather","id":"snow"}],"warped":[{"op":"weather","id":"snow","long":2},{"op":"stage","to":"self","stat":"spe","by":-1}],"inverted":[{"op":"clearWeather"},{"op":"heal","to":"self","pct":6}],"ascended":[{"op":"weather","id":"snow","whileIn":true}]},
  set_electric: {"socket":"then","base":[{"op":"terrain","id":"electricterrain"}],"warped":[{"op":"terrain","id":"electricterrain","long":2},{"op":"hurt","to":"self","pct":10}],"inverted":[{"op":"clearTerrain"},{"op":"stage","to":"foe","stat":"spe","by":-1}],"ascended":[{"op":"terrain","id":"electricterrain","whileIn":true}]},
  set_grass: {"socket":"then","base":[{"op":"terrain","id":"grassyterrain"}],"warped":[{"op":"terrain","id":"grassyterrain","long":2},{"op":"stage","to":"self","stat":"def","by":-1}],"inverted":[{"op":"clearTerrain"},{"op":"stage","to":"foe","stat":"def","by":-1}],"ascended":[{"op":"terrain","id":"grassyterrain","whileIn":true}]},
  set_mist: {"socket":"then","base":[{"op":"terrain","id":"mistyterrain"}],"warped":[{"op":"terrain","id":"mistyterrain","long":2},{"op":"stage","to":"self","stat":"spa","by":-1}],"inverted":[{"op":"clearTerrain"},{"op":"stage","to":"foe","stat":"spd","by":-1}],"ascended":[{"op":"terrain","id":"mistyterrain","whileIn":true}]},
  set_psychic: {"socket":"then","base":[{"op":"terrain","id":"psychicterrain"}],"warped":[{"op":"terrain","id":"psychicterrain","long":2},{"op":"stage","to":"self","stat":"spd","by":-1}],"inverted":[{"op":"clearTerrain"},{"op":"stage","to":"foe","stat":"spa","by":-1}],"ascended":[{"op":"terrain","id":"psychicterrain","whileIn":true}]},
  attack_up: {"socket":"then","base":[{"op":"stage","to":"self","stat":"atk","by":1}],"warped":[{"op":"stage","to":"self","stat":"atk","by":2},{"op":"stage","to":"self","stat":"spd","by":-1}],"inverted":[{"op":"stage","to":"foe","stat":"atk","by":-1}],"ascended":[{"op":"stage","to":"team","stat":"atk","by":1}]},
  special_up: {"socket":"then","base":[{"op":"stage","to":"self","stat":"spa","by":1}],"warped":[{"op":"stage","to":"self","stat":"spa","by":2},{"op":"stage","to":"self","stat":"def","by":-1}],"inverted":[{"op":"stage","to":"foe","stat":"spa","by":-1}],"ascended":[{"op":"stage","to":"team","stat":"spa","by":1}]},
  defense_up: {"socket":"then","base":[{"op":"stage","to":"self","stat":"def","by":1}],"warped":[{"op":"stage","to":"self","stat":"def","by":2},{"op":"stage","to":"self","stat":"spe","by":-1}],"inverted":[{"op":"stage","to":"foe","stat":"def","by":-1}],"ascended":[{"op":"stage","to":"team","stat":"def","by":1}]},
  ward_up: {"socket":"then","base":[{"op":"stage","to":"self","stat":"spd","by":1}],"warped":[{"op":"stage","to":"self","stat":"spd","by":2},{"op":"stage","to":"self","stat":"atk","by":-1}],"inverted":[{"op":"stage","to":"foe","stat":"spd","by":-1}],"ascended":[{"op":"stage","to":"team","stat":"spd","by":1}]},
  burn_foe: {"socket":"then","base":[{"op":"status","to":"foe","id":"brn","twice":"hurt"}],"warped":[{"op":"status","to":"foe","id":"brn"},{"op":"hurt","to":"foe","pct":6},{"op":"hurt","to":"self","pct":10}],"inverted":[{"op":"status","to":"self","id":"brn"}],"ascended":[{"op":"status","to":"foe","id":"brn","andNext":true}]},
  paralyze_foe: {"socket":"then","base":[{"op":"status","to":"foe","id":"par","twice":"hurt","resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]}],"warped":[{"op":"status","to":"foe","id":"par","resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]},{"op":"hurt","to":"foe","pct":6},{"op":"stage","to":"self","stat":"spe","by":-1}],"inverted":[{"op":"cure","to":"self","id":"par"},{"op":"stage","to":"self","stat":"spe","by":1}],"ascended":[{"op":"status","to":"foe","id":"par","andNext":true,"resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]}]},
  poison_foe: {"socket":"then","base":[{"op":"status","to":"foe","id":"psn","twice":"tox"}],"warped":[{"op":"status","to":"foe","id":"tox"},{"op":"status","to":"self","id":"psn"}],"inverted":[{"op":"status","to":"self","id":"psn"}],"ascended":[{"op":"status","to":"foe","id":"tox","andNext":true}]},
  cleanse: {"socket":"then","base":[{"op":"cure","to":"self","twice":"guard"}],"warped":[{"op":"cure","to":"self"},{"op":"cure","to":"foe"}],"inverted":[{"op":"pass","to":"foe"}],"ascended":[{"op":"cure","to":"party"}]},
  drain: {"socket":"then","base":[{"op":"drain","from":"foe","pct":6}],"warped":[{"op":"drain","from":"foe","pct":12},{"op":"stage","to":"self","stat":"def","by":-1}],"inverted":[{"op":"drain","from":"self","pct":6}],"ascended":[{"op":"drain","from":"foe","pct":6},{"op":"heal","to":"allies","pct":3}]},
  slow_fuse: {"socket":"twist","base":{"self":false,"echoes":[{"in":2,"times":2}]},"warped":{"self":false,"echoes":[{"in":3,"times":3}]},"inverted":{"self":false,"foe":1,"echoes":[{"in":2,"times":2}]},"ascended":{"self":true,"echoes":[{"in":2,"times":2}]}},
  coin_flip: {"socket":"twist","base":{"self":false,"coin":{"heads":{"self":2},"tails":{}}},"warped":{"self":false,"coin":{"heads":{"self":3},"tails":{"cost":10}}},"inverted":{"self":false,"coin":{"heads":{"self":1},"tails":{"foe":1}}},"ascended":{"self":true,"coin":{"heads":{"self":1},"tails":{}}}},
  sweet_finish: {"socket":"twist","base":{"self":true,"after":[{"op":"stage","to":"self","stat":"best","by":1}]},"warped":{"self":true,"after":[{"op":"stage","to":"self","stat":"best","by":2},{"op":"stage","to":"self","stat":"spe","by":-1}]},"inverted":{"self":true,"after":[{"op":"stage","to":"foe","stat":"best","by":-1}]},"ascended":{"self":true,"after":[{"op":"stage","to":"team","stat":"best","by":1}]}},
  blood_price: {"socket":"twist","base":{"self":true,"cost":15,"times":2},"warped":{"self":true,"cost":30,"times":3},"inverted":{"self":true,"times":0.5,"after":[{"op":"heal","to":"self","pct":8}]},"ascended":{"self":true,"cost":5,"times":2}},
  aftercare: {"socket":"twist","base":{"self":true,"after":[{"op":"heal","to":"self","pct":6}]},"warped":{"self":true,"after":[{"op":"heal","to":"self","pct":12},{"op":"stage","to":"self","stat":"def","by":-1}]},"inverted":{"self":true,"next":[{"op":"heal","to":"self","pct":6}]},"ascended":{"self":true,"after":[{"op":"heal","to":"team","pct":6}]}},
  backlash: {"socket":"twist","base":{"self":true,"after":[{"op":"hurt","to":"foe","pct":6}]},"warped":{"self":true,"after":[{"op":"hurt","to":"foe","pct":12},{"op":"hurt","to":"self","pct":12}]},"inverted":{"self":true,"after":[{"op":"hurt","to":"self","pct":6},{"op":"stage","to":"self","stat":"atk","by":1}]},"ascended":{"self":true,"after":[{"op":"hurt","to":"foe","pct":6}],"arrivals":[{"op":"hurt","to":"self","pct":6}]}},
};
// END GENERATED STARS

const STAR_IDS = new Set();
for (const key of Object.keys(STARS)) {
  STAR_IDS.add(STAR_PREFIX + key);
  for (const variant of STAR_VARIANTS) if (STARS[key][variant]) STAR_IDS.add(STAR_PREFIX + key + '_' + variant);
}

/** star_set_rain_warped -> {socket: 'then', key: 'set_rain', variant: 'warped'}; null for anything that is not a known star. */
function starParts(id) {
  if (typeof id !== 'string' || !STAR_IDS.has(id)) return null;
  let key = id.slice(STAR_PREFIX.length);
  let variant = 'base';
  for (const kind of STAR_VARIANTS) {
    if (!STARS[key] && key.endsWith('_' + kind)) { variant = kind; key = key.slice(0, -kind.length - 1); }
  }
  return {socket: STARS[key].socket, key, variant};
}

/** What the engine caught and swallowed, newest last. Battles never stop for a star; the tests read this to see that nothing did. */
const faults = [];
const fault = err => { faults.push(String((err && err.stack) || err)); if (faults.length > 20) faults.shift(); };

// ---- who is who ------------------------------------------------------------------------------------------------------
// In a raid every side but the last is a player and the last is the boss, so "not my side" does not mean "against me".

const isRaid = battle => battle.gameType === 'raid';
const isBoss = mon => isRaid(mon.battle) && mon.side === mon.battle.sides[mon.battle.sides.length - 1];
const isFoe = (a, b) => (isRaid(a.battle) ? isBoss(a) !== isBoss(b) : a.side !== b.side);
const activeMons = battle => {
  const mons = [];
  for (const side of battle.sides) if (side) for (const mon of side.active) if (mon && mon.hp > 0) mons.push(mon);
  return mons;
};
const foeOf = mon => activeMons(mon.battle).find(other => isFoe(mon, other)) || null;
const alliesOf = mon => activeMons(mon.battle).filter(other => other !== mon && !isFoe(mon, other));

// ---- When ------------------------------------------------------------------------------------------------------------

const WHO = {
  me: (holder, mon) => mon === holder,
  ally: (holder, mon) => !!mon && mon !== holder && !isFoe(holder, mon),
  foe: (holder, mon) => !!mon && isFoe(holder, mon),
  any: () => true,
};

const clausesOf = when => (Array.isArray(when) ? when : [when]);

function clauseMatches(when, holder, ev) {
  if (!when.on.includes(ev.type) || !WHO[when.who](holder, ev.mon)) return false;
  if (when.at !== undefined && ev.threshold !== when.at) return false;
  if (when.turn !== undefined && ev.turn !== when.turn) return false;
  if (when.every !== undefined && ev.turn % when.every !== 0) return false;
  if (when.notEvery !== undefined && ev.turn % when.notEvery === 0) return false;
  if (when.from !== undefined && !(ev.turn >= when.from)) return false;
  if (when.turns !== undefined && ev.turns !== when.turns) return false;
  if (when.arrived && !ev.arrived) return false;
  if (when.statused && !ev.statused) return false;
  if (when.first && !ev.first) return false;
  if (when.boss !== undefined && !(ev.mon && isBoss(ev.mon) === when.boss)) return false;
  if (when.left !== undefined && !(ev.left <= when.left)) return false;
  for (const [field, wanted] of Object.entries(when.move || {})) if (!ev.move || ev.move[field] !== wanted) return false;
  return true;
}
const matches = (when, holder, ev) => clausesOf(when).some(clause => clauseMatches(clause, holder, ev));

// ---- reading triggers from the log -----------------------------------------------------------------------------------

const isMon = value => !!value && typeof value === 'object' && !!value.side && value.maxhp !== undefined;
const HIT_TAGS = {'-supereffective': 'super', '-resisted': 'resisted', '-crit': 'crit'};

function moveFacts(mon, move) {
  return {category: move.category, priority: move.priority > 0, type: move.type, contact: !!(move.flags && move.flags.contact),
    own: !!(mon && mon.hasType && mon.hasType(move.type))};
}

/** The star events one log line stands for. `parts` is what battle.add was given, so Pokemon arrive as objects. */
function eventsOf(battle, parts) {
  const [tag, first, second] = parts;
  const mon = isMon(first) ? first : null;
  if (HIT_TAGS[tag]) {
    if (!mon) return [];
    const user = battle.activePokemon;
    const events = [{type: 'took_' + HIT_TAGS[tag], mon, other: user || null}];
    if (user && user !== mon) events.push({type: 'dealt_' + HIT_TAGS[tag], mon: user, other: mon});
    return events;
  }
  switch (tag) {
    case '-miss': {
      if (!mon) return [];
      const events = [{type: 'miss', mon, other: isMon(second) ? second : null}];
      if (isMon(second)) events.push({type: 'dodged', mon: second, other: mon});
      return events;
    }
    case '-status': return mon ? [{type: 'status', mon, status: String(second)}] : [];
    case '-curestatus': return mon ? [{type: 'cured', mon}] : [];
    case '-start': return mon && String(second) === 'confusion' ? [{type: 'confused', mon}] : [];
    // the simulator also logs a change of 0 when a stat is already at its limit: a raise tried, not a stat raised
    case '-boost':
    case '-setboost': {
      if (!mon) return [];
      const events = [{type: 'raise_tried', mon, stat: String(second)}];
      if (tag === '-boost' ? Number(parts[3]) !== 0 : Number(parts[3]) > 0) events.push({type: 'raised', mon, stat: String(second)});
      return events;
    }
    case '-unboost': return mon && Number(parts[3]) !== 0 ? [{type: 'lowered', mon, stat: String(second)}] : [];
    case '-fail': {
      const user = battle.activeMove && String(second) !== 'unboost' ? battle.activePokemon : null;
      const events = user ? [{type: 'failed', mon: user}] : [];
      if (mon && String(second) === 'heal') events.push({type: 'heal_tried', mon});
      return events;
    }
    case '-immune':
    case '-activate': {
      const user = battle.activePokemon;
      if (!mon || !battle.activeMove || mon === user || (tag === '-activate' && !BLOCKS.test(String(second)))) return [];
      return [{type: 'blocked', mon, other: user}];
    }
    case '-heal': return mon ? [{type: 'healed', mon}] : [];
    case '-enditem': return mon ? [{type: 'item_used', mon}] : [];
    case '-weather':
      if (parts.includes('[upkeep]')) return [];
      return [{type: String(first) === 'none' ? 'weather_end' : 'weather', mon: null}];
    case '-fieldstart': return String(first).includes('Terrain') ? [{type: 'terrain', mon: null}] : [];
    case '-fieldend': return String(first).includes('Terrain') ? [{type: 'terrain_end', mon: null}] : [];
    case '-damage': {
      // a hit: damage a move did to someone else, not recoil, weather or a status (those lines say where they are from)
      const user = battle.activePokemon;
      const move = battle.activeMove;
      if (!mon || !move || !user || user === mon || parts.some(p => typeof p === 'string' && p.startsWith('[from]'))) return [];
      return [{type: 'hit', mon, other: user, move: moveFacts(user, move)}];
    }
    default: return [];
  }
}

/** Calls emit(event) for every trigger the battle writes to its log. Moves have their own writer, battle.addMove. */
function observe(battle, emit) {
  const rawAdd = battle.add;
  let inside = false;   // add calls itself twice more for a line that carries HP (the private and public copies): one line, one event
  battle.add = function (...parts) {
    if (inside) return rawAdd.apply(this, parts);
    let result;
    inside = true;
    try {
      result = rawAdd.apply(this, parts);
    } finally {
      inside = false;
    }
    try { for (const ev of eventsOf(this, parts)) emit(ev); } catch (err) { fault(err); }
    return result;
  };
  const rawMove = battle.addMove;
  battle.addMove = function (...parts) {
    const result = rawMove.apply(this, parts);
    try {
      const [, user, name] = parts;
      if (isMon(user)) {
        const move = this.activeMove && this.activeMove.name === String(name) ? this.activeMove : this.dex.moves.get(String(name));
        emit({type: 'move', mon: user, move: moveFacts(user, move)});
      }
    } catch (err) { fault(err); }
    return result;
  };
}

// ---- Then ------------------------------------------------------------------------------------------------------------

/** Everyone on the actor's side of the fight who can still fight, on the bench too. */
const partyOf = actor => actor.battle.sides.filter(side => side && side.pokemon.length && !isFoe(actor, side.pokemon[0]))
  .flatMap(side => side.pokemon.filter(mon => mon.hp > 0 && !mon.fainted));

const targets = (to, actor, foe) => {
  if (to === 'foe') return foe ? [foe] : [];
  if (to === 'allies') return alliesOf(actor);
  if (to === 'team') return [actor, ...alliesOf(actor)];
  if (to === 'party') return partyOf(actor);
  return [actor];
};

const bestStat = mon => BOOSTABLE.reduce((best, stat) => (mon.storedStats[stat] > mon.storedStats[best] ? stat : best), BOOSTABLE[0]);
/** False when an effect with no amount to halve misses its half chance. */
const lands = (api, times) => times >= 1 || hooks.coin(api.battle);

/** Weather and terrain share their rules: a duration that strength stretches, or one that lasts while the actor stays in. */
function cover(api, kind, op, actor, times) {
  const field = api.battle.field;
  const set = kind === 'weather' ? field.setWeather(op.id, actor) : field.setTerrain(op.id, actor);
  if (!set && field[kind] !== op.id) return;
  const state = kind === 'weather' ? field.weatherState : field.terrainState;
  // Someone on their way out cannot keep anything up by staying, so theirs runs the usual length.
  if (op.whileIn && actor.hp > 0 && api.parting !== actor) {
    state.duration = 0;                                 // no countdown: it lasts until the holder leaves
    api.lasting.set(actor, Object.assign(api.lasting.get(actor) || {}, {[kind]: op.id}));
  } else if (set && state.duration > 0) {
    state.duration = Math.max(1, Math.round(state.duration * (op.long || 1) * times));
  }
}

const OPS = {
  weather: (api, op, actor, foe, times) => cover(api, 'weather', op, actor, times),
  terrain: (api, op, actor, foe, times) => cover(api, 'terrain', op, actor, times),
  clearWeather: (api, op, actor, foe, times) => { if (lands(api, times)) api.battle.field.clearWeather(); },
  clearTerrain: (api, op, actor, foe, times) => { if (lands(api, times)) api.battle.field.clearTerrain(); },
  stage: (api, op, actor, foe, times) => {
    let by = op.by * times;
    if (Math.abs(by) < 1) by = lands(api, times) ? op.by : 0;
    for (const mon of targets(op.to, actor, foe)) api.stage(mon, op.stat === 'best' ? bestStat(mon) : op.stat, Math.trunc(by));
  },
  clearBoosts: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    const which = op.only === 'drops' ? stage => stage < 0 : op.only === 'raises' ? stage => stage > 0 : () => true;
    for (const mon of targets(op.to, actor, foe)) api.clear(mon, which);
  },
  flipBoosts: (api, op, actor, foe, times) => { if (lands(api, times)) for (const mon of targets(op.to, actor, foe)) api.flip(mon); },
  heal: (api, op, actor, foe, times) => { for (const mon of targets(op.to, actor, foe)) api.heal(mon, op.pct * times); },
  hurt: (api, op, actor, foe, times) => { for (const mon of targets(op.to, actor, foe)) api.hurt(mon, op.pct * times, actor); },
  /** `from: 'foe'` drinks the foe's HP; `from: 'self'` is the drawback, the foe drinking mine. */
  drain: (api, op, actor, foe, times) => {
    const [from, into] = op.from === 'foe' ? [foe, actor] : [actor, foe];
    if (!from || !(from.hp > 0)) return;
    const percent = op.pct * times;
    api.hurt(from, percent, into);
    if (into) api.heal(into, percent * from.maxhp / into.maxhp);
  },
  status: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    const id = times >= 2 && op.twice === 'tox' ? 'tox' : op.id;
    for (const mon of targets(op.to, actor, foe)) {
      // what a boss shrugs off can leave something else behind: in these, "foe" is the one that resisted
      if (!api.afflict(mon, id, actor)) for (const other of op.resisted || []) OPS[other.op](api, other, actor, mon, times);
      if (times >= 2 && op.twice === 'hurt') api.hurt(mon, 6, actor);
      if (op.andNext) api.awaitArrival(mon.side, [{op: 'status', to: 'self', id}], mon);
    }
  },
  cure: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    for (const mon of targets(op.to, actor, foe)) {
      if (mon.status && (!op.id || mon.status === op.id)) mon.cureStatus();
      if (times >= 2 && op.twice === 'guard') api.guard(mon);
    }
  },
  /** The actor's status condition moves to the target. */
  pass: (api, op, actor, foe, times) => {
    const [to] = targets(op.to, actor, foe);
    const id = actor.status;
    if (!id || !to || !lands(api, times)) return;
    actor.cureStatus();
    api.afflict(to, id, actor);
  },
};

// ---- the engine ------------------------------------------------------------------------------------------------------

/** Installs the rules of a battle: `byUuid` is the parsed payload, `note` writes a line players can read. */
function apply(battle, byUuid, note) {
  // The rule of each holder: its four stars, found by socket. A rule without both a When and a Then does nothing.
  const rules = new Map();
  for (const side of battle.sides) {
    if (!side) continue;
    for (const holder of side.pokemon) {
      const parts = (byUuid.get(holder.uuid) || []).map(fx => starParts(fx.i)).filter(Boolean);
      const pick = socket => parts.find(p => p.socket === socket) || null;
      const when = pick('when'), then = pick('then');
      if (when && then) rules.set(holder, {when, then, twist: pick('twist'), crown: pick('crown')});
    }
  }
  if (!rules.size) return;
  const dataOf = part => STARS[part.key][part.variant];

  let fires = 0;
  let depth = 0;
  let quiet = false;             // true while a star deals its own damage, which must not read as a hit
  const used = new Map();        // holder -> how many times its rule has fired this battle
  const inherits = [];           // {side, rule, left, source}: a teammate who switches in later gets the effect too
  const echoes = [];             // {holder, rule, dueTurn, cost, times, every}
  const pending = [];            // {side, ops, source}: waiting for the next Pokemon to arrive on that side
  const standing = [];           // {holder, ops}: done to every foe that arrives for the rest of the battle
  const lasting = new Map();     // holder -> {weather?, terrain?} that lasts while it stays in
  const queue = [];              // {ev, depth, only?}: triggers handled after the action that raised them
  const turns = new Map();       // mon -> turn ends it has seen since it arrived
  const arrived = new Set();     // mons that came in after the battle began
  const struck = new Set();      // mons that have been hit
  const boostsSeen = new Map();  // mon -> the stats it had raised, to notice one being taken away
  const leftSeen = new Map();    // mon -> how many of its side could still fight
  let started = false;

  const api = {
    battle, lasting,
    parting: null,               // the holder whose rule is firing as it leaves
    note: text => note(battle, text),
    /** False when the target is too mighty for it. */
    afflict(mon, status, source) {
      if (isBoss(mon) && HARD_STATUSES.has(status)) {
        note(battle, `${mon.name} is too mighty for that!`);
        return false;
      }
      mon.trySetStatus(status, source);
      return true;
    },
    /** Blocks the next status condition this Pokemon would get. */
    guard(mon) {
      if (mon.starGuard) return;
      mon.starGuard = true;
      const raw = mon.setStatus;
      mon.setStatus = function (status) {
        const wanted = typeof status === 'string' ? status : status && status.id;
        if (!wanted || this.status || !this.starGuard) return raw.apply(this, arguments);
        this.starGuard = false;
        note(battle, `${this.name}'s star turns the condition away!`);
        return false;
      };
    },
    awaitArrival(side, ops, source) { pending.push({side, ops, source}); },
    stage(mon, stat, delta) {
      // A stat change on someone leaving would vanish as they go, so whoever comes in next takes it over.
      if (api.parting === mon) {
        if (delta && mon.side.pokemon.some(other => other !== mon && other.hp > 0 && !other.fainted)) {
          note(battle, `${mon.name} leaves a star's parting gift for whoever comes next!`);
          api.awaitArrival(mon.side, [{op: 'stage', to: 'self', stat, by: delta}], mon);
        }
        return;
      }
      if (!(mon.hp > 0)) return;
      const before = mon.boosts[stat] || 0;
      const after = Math.max(-6, Math.min(6, before + delta));
      if (after === before) return;
      mon.boosts[stat] = after;
      battle.add(after > before ? '-boost' : '-unboost', mon, stat, Math.abs(after - before));
    },
    clear(mon, which) {
      for (const stat of Object.keys(mon.boosts)) if (mon.boosts[stat] && which(mon.boosts[stat])) mon.boosts[stat] = 0;
      battle.add('-clearboost', mon);
    },
    flip(mon) {
      for (const stat of Object.keys(mon.boosts)) if (mon.boosts[stat] > 0) mon.boosts[stat] = -mon.boosts[stat];
      battle.add('-invertboost', mon);
    },
    heal(mon, percent) {
      if (mon.hp > 0 && mon.heal(Math.max(1, Math.floor(mon.maxhp * percent / 100)))) battle.add('-heal', mon, mon.getHealth);
    },
    hurt(mon, percent, source) {
      if (!(mon.hp > 0)) return;
      const before = quiet;
      quiet = true;
      try {
        battle.directDamage(Math.max(1, Math.floor(mon.maxhp * percent / 100)), mon, source || mon, {id: 'constellation', effectType: 'Status', name: 'Constellation'});
      } finally {
        quiet = before;
      }
    },
  };

  const runOps = (ops, actor, times) => {
    if (!actor) return;
    const foe = foeOf(actor);
    for (const op of ops) OPS[op.op](api, op, actor, foe, times);
  };
  const runThen = (rule, actor, times = 1) => runOps(dataOf(rule.then), actor, times);

  /** `gone`: the holder's rule fires as it leaves or is knocked out. */
  const fire = (holder, rule, gone) => {
    const crown = rule.crown ? dataOf(rule.crown) : {limit: 1};
    const count = used.get(holder) || 0;
    if (count >= crown.limit || fires >= STAR_MAX_FIRES) return;
    used.set(holder, count + 1);
    fires++;
    note(battle, `${holder.name}'s constellation lights up!`);
    if (count > 0 && crown.repeatCost) api.hurt(holder, crown.repeatCost);
    if (!gone && !(holder.hp > 0)) return;
    const plan = rule.twist ? dataOf(rule.twist) : {self: true};
    const before = api.parting;
    api.parting = gone ? holder : null;
    try {
      if (plan.cost) api.hurt(holder, plan.cost);
      if (plan.self) runThen(rule, holder, plan.times || 1);
      if (plan.foe) runThen(rule, foeOf(holder), plan.foe);
      if (plan.coin) {
        const heads = hooks.coin(battle);
        note(battle, `The coin shows ${heads ? 'heads' : 'tails'}.`);
        const face = plan.coin[heads ? 'heads' : 'tails'];
        if (face.cost) api.hurt(holder, face.cost);
        if (face.self) runThen(rule, holder, face.self);
        if (face.foe) runThen(rule, foeOf(holder), face.foe);
      }
      if (crown.forFoe && count === 0) runThen(rule, foeOf(holder));
      if (plan.after) runOps(plan.after, holder, 1);
    } finally {
      api.parting = before;
    }
    if (plan.next) api.awaitArrival(holder.side, plan.next, holder);
    if (plan.arrivals && !standing.some(entry => entry.holder === holder)) standing.push({holder, ops: plan.arrivals});
    if (plan.inherit) {
      inherits.push({side: holder.side, rule, left: plan.inherit, source: holder});
      if (plan.foeInherits) {
        const foe = foeOf(holder);
        if (foe) inherits.push({side: foe.side, rule, left: 1, source: holder});
      }
    }
    for (const echo of plan.echoes || [])
      echoes.push({holder, rule, dueTurn: battle.turn + echo.in, cost: echo.cost || 0, times: echo.times || 1, every: false});
    if (plan.every) echoes.push({holder, rule, dueTurn: battle.turn + 1, cost: 0, times: 1, every: true, ran: 0});
  };

  /** `only` narrows which holders may answer: a switch is heard by the one leaving at once, by everyone else once it is done. */
  const dispatch = (ev, only) => {
    if (depth >= STAR_MAX_DEPTH) return;
    depth++;
    try {
      // Whoever arrives now receives what earlier firings left waiting.
      if (ev.type === 'in' && ev.mon.hp > 0) {
        for (const entry of inherits) {
          if (entry.left > 0 && entry.side === ev.mon.side && entry.source !== ev.mon) {
            entry.left--;
            note(battle, `${ev.mon.name} inherits the star's effect!`);
            try { runThen(entry.rule, ev.mon); } catch (err) { fault(err); }
          }
        }
        for (const entry of pending.slice()) {
          if (entry.side !== ev.mon.side || entry.source === ev.mon) continue;
          pending.splice(pending.indexOf(entry), 1);
          try { runOps(entry.ops, ev.mon, 1); } catch (err) { fault(err); }
        }
        for (const entry of standing) {
          try { if (isFoe(entry.holder, ev.mon)) runOps(entry.ops, ev.mon, 1); } catch (err) { fault(err); }
        }
      }
      if (ev.type === 'hit') {
        ev.first = !struck.has(ev.mon);
        struck.add(ev.mon);
      }
      for (const [holder, rule] of rules) {
        try {
          if (only && !only(holder)) continue;
          const gone = ev.mon === holder && (ev.type === 'faint' || ev.type === 'out');
          const present = gone || (holder.hp > 0 && holder.isActive);
          if (present && matches(dataOf(rule.when), holder, ev)) fire(holder, rule, gone);
        } catch (err) { fault(err); }
      }
      // What only lasts while its holder is in ends when the holder leaves or faints.
      if (ev.type === 'out' || ev.type === 'faint') {
        const held = lasting.get(ev.mon);
        if (held && lasting.delete(ev.mon)) {
          if (held.weather && battle.field.weather === held.weather) battle.field.clearWeather();
          if (held.terrain && battle.field.terrain === held.terrain) battle.field.clearTerrain();
        }
      }
    } finally {
      depth--;
    }
  };
  const safely = (ev, only) => { try { dispatch(ev, only); } catch (err) { fault(err); } };

  /** Handles the triggers noted during an action. They wait because the log says "critical hit" before the damage lands. */
  const drain = () => {
    for (let handled = 0; queue.length && handled < STAR_MAX_QUEUE; handled++) {
      const entry = queue.shift();
      depth = entry.depth;
      safely(entry.ev, entry.only);
    }
    queue.length = 0;
    depth = 0;
  };

  // ---- the events ----
  const listening = new Set();
  const clauses = [...rules.values()].flatMap(rule => clausesOf(dataOf(rule.when)));
  for (const clause of clauses) for (const type of clause.on) if (!ACTION_EVENTS.has(type)) listening.add(type);
  if (listening.size) observe(battle, ev => { if (!quiet && listening.has(ev.type)) queue.push({ev, depth}); });

  const actions = battle.actions;
  if (actions && typeof actions.switchIn === 'function') {
    const rawSwitchIn = actions.switchIn;
    actions.switchIn = function (pokemon, pos) {
      let leaving = null;
      try {
        const old = pokemon && pokemon.side && pokemon.side.active[pos];
        if (old && old.hp > 0 && battle.turn > 0) leaving = old;
      } catch (err) { fault(err); }
      if (leaving) {
        boostsSeen.delete(leaving);
        leftSeen.delete(leaving);
        safely({type: 'out', mon: leaving}, holder => holder === leaving);
        queue.push({ev: {type: 'out', mon: leaving}, depth: 0, only: holder => holder !== leaving});
      }
      const result = rawSwitchIn.apply(this, arguments);
      try {
        if (result && pokemon.isActive && battle.turn > 0) {
          turns.delete(pokemon);
          arrived.add(pokemon);
          dispatch({type: 'in', mon: pokemon});
        }
      } catch (err) { fault(err); }
      return result;
    };
  }
  const rawFaint = battle.faintMessages;
  if (typeof rawFaint === 'function') {
    battle.faintMessages = function () {
      const kos = [];
      try {
        for (const entry of this.faintQueue) {
          if (!entry || !entry.target) continue;
          const direct = entry.source && entry.effect && entry.effect.effectType === 'Move' && entry.source !== entry.target;
          kos.push({victim: entry.target, killer: direct ? entry.source : null});
        }
      } catch (err) { fault(err); }
      const result = rawFaint.apply(this, arguments);
      for (const ko of kos) {
        safely({type: 'faint', mon: ko.victim});
        if (ko.killer && ko.killer.hp > 0) safely({type: 'ko', mon: ko.killer});
      }
      return result;
    };
  }
  // HP thresholds: after every action and every end of turn, compare each active Pokemon's HP with where it was.
  const thresholds = [...new Set(clauses.map(clause => clause.at).filter(at => at !== undefined))];
  const last = new Map();
  const poll = () => {
    for (const side of battle.sides) {
      if (!side) continue;
      for (const mon of side.active) {
        if (!mon || !(mon.maxhp > 0)) continue;
        const now = mon.hp / mon.maxhp;
        const before = last.has(mon) ? last.get(mon) : 1;
        last.set(mon, now);
        if (!(mon.hp > 0)) continue;
        for (const threshold of thresholds) if (before >= threshold && now < threshold) safely({type: 'low', mon, threshold});
        // a raised stat that is no longer raised, however it went
        const raised = Object.keys(mon.boosts).filter(stat => mon.boosts[stat] > 0);
        const taken = (boostsSeen.get(mon) || []).some(stat => !(mon.boosts[stat] > 0));
        boostsSeen.set(mon, raised);
        if (taken) safely({type: 'stripped', mon});
        const left = side.pokemon.filter(other => other.hp > 0 && !other.fainted).length;
        if (leftSeen.get(mon) !== left) {
          leftSeen.set(mon, left);
          safely({type: 'team', mon, left});
        }
      }
    }
  };
  if (typeof battle.runAction === 'function') {
    const rawRun = battle.runAction;
    battle.runAction = function () {
      const result = rawRun.apply(this, arguments);
      try { poll(); drain(); } catch (err) { fault(err); }
      return result;
    };
  }
  // End of turn: poll, run the echoes that are due, then the turn-count triggers.
  if (typeof battle.residualEvent === 'function') {
    const rawResidual = battle.residualEvent;
    battle.residualEvent = function (eventid) {
      const result = rawResidual.apply(this, arguments);
      if (eventid !== 'Residual') return result;
      try { poll(); } catch (err) { fault(err); }
      for (const echo of echoes.slice()) {
        try {
          const holder = echo.holder;
          if (!(holder.hp > 0) || !holder.isActive) { if (echo.every) echoes.splice(echoes.indexOf(echo), 1); continue; }
          if (battle.turn < echo.dueTurn || fires >= STAR_MAX_FIRES) continue;
          if (echo.cost) api.hurt(holder, echo.cost);
          if (holder.hp > 0) { fires++; note(battle, `${holder.name}'s constellation echoes!`); runThen(echo.rule, holder, echo.times); }
          if (echo.every && ++echo.ran < STAR_MAX_EVERY) echo.dueTurn = battle.turn + 1;
          else echoes.splice(echoes.indexOf(echo), 1);
        } catch (err) { fault(err); }
      }
      try {
        for (const side of battle.sides) {
          for (const mon of (side && side.active) || []) {
            if (!mon || !(mon.hp > 0)) continue;
            const seen = (turns.get(mon) || 0) + 1;
            turns.set(mon, seen);
            safely({type: 'stayed', mon, turns: seen, arrived: arrived.has(mon), statused: !!mon.status});
          }
        }
      } catch (err) { fault(err); }
      safely({type: 'turn_end', mon: null, turn: battle.turn});
      return result;
    };
  }

  // The battle beginning: the first turn is announced and nobody has moved. Rules are usually applied just after that, so it is
  // said here when it has passed already, and waited for when a team preview is still in the way.
  const begin = () => {
    if (started || !(battle.turn >= 1)) return;
    started = true;
    safely({type: 'start', mon: null});
    drain();
  };
  const rawNextTurn = battle.nextTurn;
  if (typeof rawNextTurn === 'function') {
    battle.nextTurn = function () {
      const result = rawNextTurn.apply(this, arguments);
      try { begin(); } catch (err) { fault(err); }
      return result;
    };
  }
  begin();
}

module.exports = {STARS, STAR_IDS, starParts, apply, observe, matches, faults, hooks};
