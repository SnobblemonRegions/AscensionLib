'use strict';
// Stars in battle (Season Design Bible, "Stars: sockets, meteors and corruption"): the crafted stars in a prestiged Pokemon's constellation sockets
// make one rule, "When <trigger>, <effect>, <twist>, <crown>". The payload carries one effect per working star, as star_<id> (or
// star_<id>_<warped|inverted|ascended> after a corruption). A rule needs a When and a Then; Twist and Crown only add to it. Without a Crown a
// rule fires once per battle.
//
// What each star does is DATA, generated from design/star-catalog.json by tools/build_stars.py; this file is the engine that reads it:
//   When  a clause, or a list of clauses any of which will do:
//         {on: [event], who: me|ally|foe|any, at?, turn?, every?, notEvery?, from?, turns?, arrived?, statused?, left?, first?, boss?, move?,
//          by?, taken?, dealt?, while?}
//   Then  [{op, to?, ...}]. An op a boss shrugs off can carry `resisted`, the ops that happen to the boss instead.
//   Twist {self, times?, cost?, foe?, coin?, after?, next?, arrivals?, inherit?, foeInherits?, echoes?: [{in, times?, cost?}], every?,
//          limit?, ramp?, linger?: {on, every?, cost?}, boost?: {when, at?, times}, prelude?: {start?, foe?, faint?, arrivals?}}
//   Crown {limit, repeatCost?, forFoe?}
// An effect runs at a strength: 1 as written, 2 or 3 multiplies its amounts and durations, 0.5 halves them. An effect with no amount to halve
// (a status, a cure, clearing something, a boost of one stage) lands half the time instead.
// Every firing is bounded (STAR_MAX_FIRES a battle, chains STAR_MAX_DEPTH deep) and every hook fails open.
//
// Installed by CobbleRaids' extension loader as showdown/ext-ascensionlib-stars.js, beside ascension-fx, which require()s it. It does nothing on load.

const STAR_PREFIX = 'star_';
const BOSS_REPRISAL = 2;
const BOSS_TOLL = 10;           // % of HP, per strength, paid for a drawback the shared boss cannot take
const BOSS_TOLL_MOST = 25;
// A party brings a star per Pokemon, so what piles up in a raid has a limit. These bound stars only, never the battle's own moves.
const BOSS_DROP_FLOOR = -2;       // stars never push a boss stat below this, however many raiders try
const TEAM_GIFT_CEILING = 2;      // nor does another Pokemon's star raise a stat above this
const BOSS_PP_KEPT = 0.5;         // nor drain a boss move below this share of its PP
const BOSS_SPILL = 6;             // % HP: a drop or drain that is at its limit hits instead, so no star is wasted
const STAR_MAX_FIRES = 40;      // all rules together in one battle
const STAR_MAX_DEPTH = 2;       // an effect that causes another trigger may chain this far, no further
const STAR_MAX_EVERY = 10;      // how many turns running an "every turn" twist can repeat
const STAR_MAX_QUEUE = 100;     // events handled after one action
const STAR_VARIANTS = ['warped', 'inverted', 'ascended'];
const HARD_STATUSES = new Set(['slp', 'frz', 'par']);   // a raid boss shrugs these off: they would decide the fight
const BOSS_VOLATILES = new Set(['encore', 'trapped']);  // and these: one would lock its move, and it never switches anyway
const HAZARDS = ['stealthrock', 'spikes', 'toxicspikes', 'stickyweb'];
const SCREENS = ['reflect', 'lightscreen', 'auroraveil', 'tailwind'];
const TEAM_SCREENS = ['reflect', 'lightscreen'];   // in a raid every player is an ally, so one of these already covers them all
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
  on_contact: {"socket":"when","base":{"on":["hit"],"who":"me","move":{"contact":true}},"warped":{"on":["hit"],"who":"me"},"inverted":{"on":["hit"],"who":"foe","by":"me","move":{"contact":true}},"ascended":{"on":["hit"],"who":"any","move":{"contact":true}}},
  on_priority: {"socket":"when","base":{"on":["move"],"who":"me","move":{"priority":true}},"warped":[{"on":["move"],"who":"me","move":{"priority":true}},{"on":["move"],"who":"me","move":{"category":"Status"}}],"inverted":{"on":["move"],"who":"foe","move":{"priority":true}},"ascended":{"on":["move"],"who":"any","move":{"priority":true}}},
  on_status_move: {"socket":"when","base":{"on":["move"],"who":"me","move":{"category":"Status"}},"warped":[{"on":["move"],"who":"me","move":{"category":"Status"}},{"on":["dealt_resisted"],"who":"me"}],"inverted":{"on":["move"],"who":"foe","move":{"category":"Status"}},"ascended":{"on":["move"],"who":"any","move":{"category":"Status"}}},
  on_own_type: {"socket":"when","base":{"on":["move"],"who":"me","move":{"own":true}},"warped":[{"on":["move"],"who":"me","move":{"own":true}},{"on":["move"],"who":"me","move":{"theirs":true}}],"inverted":{"on":["move"],"who":"me","move":{"own":false}},"ascended":{"on":["move"],"who":"any","move":{"own":true}}},
  on_weather: {"socket":"when","base":{"on":["weather"],"who":"any"},"warped":{"on":["weather","terrain"],"who":"any"},"inverted":{"on":["weather_end"],"who":"any"},"ascended":[{"on":["weather"],"who":"any"},{"on":["in"],"who":"me","while":"weather"}]},
  on_terrain: {"socket":"when","base":{"on":["terrain"],"who":"any"},"warped":{"on":["terrain","terrain_end"],"who":"any"},"inverted":{"on":["terrain_end"],"who":"any"},"ascended":[{"on":["terrain"],"who":"any"},{"on":["in"],"who":"me","while":"terrain"}]},
  on_item_used: {"socket":"when","base":{"on":["item_used"],"who":"me"},"warped":{"on":["item_used","item_lost"],"who":"me"},"inverted":{"on":["item_used","item_lost"],"who":"foe"},"ascended":{"on":["item_used","item_lost"],"who":"any"}},
  on_grudge: {"socket":"when","base":{"on":["hit"],"who":"me","taken":2},"warped":{"on":["hit"],"who":"me","taken":1},"inverted":{"on":["hit"],"who":"foe","by":"me","dealt":2},"ascended":{"on":["hit"],"who":"any","taken":2}},
  on_roots: {"socket":"when","base":{"on":["stayed"],"who":"me","turns":3},"warped":{"on":["stayed"],"who":"me","turns":2},"inverted":{"on":["stayed"],"who":"foe","turns":3},"ascended":{"on":["stayed"],"who":"any","turns":3}},
  focus_up: {"socket":"then","base":[{"op":"crit","to":"self","by":1}],"warped":[{"op":"crit","to":"self","by":2},{"op":"crit","to":"foe","by":2}],"inverted":[{"op":"side","on":"mine","id":"luckychant"}],"ascended":[{"op":"crit","to":"party","by":1}]},
  snare: {"socket":"then","base":[{"op":"stage","to":"foe","stat":"spe","by":-1}],"warped":[{"op":"stage","to":"foe","stat":"spe","by":-2},{"op":"stage","to":"self","stat":"spe","by":-1}],"inverted":[{"op":"clearBoosts","to":"self","only":"drops","stat":"spe"}],"ascended":[{"op":"stage","to":"foe","stat":"spe","by":-1},{"op":"arrivals","ops":[{"op":"stage","to":"self","stat":"spe","by":-1}]}]},
  leech_seed: {"socket":"then","base":[{"op":"volatile","to":"foe","id":"leechseed","twice":"drain"}],"warped":[{"op":"volatile","to":"foe","id":"leechseed"},{"op":"volatile","to":"self","id":"leechseed"}],"inverted":[{"op":"unvolatile","to":"self","ids":["leechseed","partiallytrapped"]}],"ascended":[{"op":"volatile","to":"foe","id":"leechseed"},{"op":"nextArrival","ops":[{"op":"volatile","to":"self","id":"leechseed"}]}]},
  regrowth: {"socket":"then","base":[{"op":"tick","to":"self","heal":6}],"warped":[{"op":"tick","to":"self","heal":12},{"op":"volatile","to":"self","id":"trapped","turns":0}],"inverted":[{"op":"tick","to":"foe","hurt":6}],"ascended":[{"op":"tick","to":"self","heal":6,"follow":true}]},
  slumber: {"socket":"then","base":[{"op":"status","to":"foe","id":"slp","twice":"longer","resisted":[{"op":"stage","to":"foe","stat":"atk","by":-1}]}],"warped":[{"op":"status","to":"foe","id":"slp","resisted":[{"op":"stage","to":"foe","stat":"atk","by":-1}]},{"op":"status","to":"self","id":"slp"}],"inverted":[{"op":"cure","to":"self"},{"op":"status","to":"self","id":"slp"},{"op":"heal","to":"self","pct":50}],"ascended":[{"op":"status","to":"foe","id":"slp","resisted":[{"op":"stage","to":"foe","stat":"atk","by":-1}]},{"op":"stage","to":"foe","stat":"def","by":-1}]},
  deep_freeze: {"socket":"then","base":[{"op":"status","to":"foe","id":"frz","twice":"hold","resisted":[{"op":"stage","to":"foe","stat":"spa","by":-1}]}],"warped":[{"op":"status","to":"foe","id":"frz","hold":true,"resisted":[{"op":"stage","to":"foe","stat":"spa","by":-1}]},{"op":"hurt","to":"self","pct":20}],"inverted":[{"op":"stage","to":"self","stat":"def","by":2},{"op":"volatile","to":"self","id":"mustrecharge"}],"ascended":[{"op":"status","to":"foe","id":"frz","hold":true,"resisted":[{"op":"stage","to":"foe","stat":"spa","by":-1}]}]},
  daze: {"socket":"then","base":[{"op":"volatile","to":"foe","id":"confusion"}],"warped":[{"op":"volatile","to":"foe","id":"confusion"},{"op":"volatile","to":"self","id":"confusion"}],"inverted":[{"op":"unvolatile","to":"self","ids":["confusion"]},{"op":"stage","to":"self","stat":"atk","by":1}],"ascended":[{"op":"volatile","to":"foe","id":"confusion"},{"op":"nextArrival","ops":[{"op":"volatile","to":"self","id":"confusion"}]}]},
  jeer: {"socket":"then","base":[{"op":"volatile","to":"foe","id":"taunt"}],"warped":[{"op":"volatile","to":"foe","id":"taunt"},{"op":"volatile","to":"self","id":"taunt"}],"inverted":[{"op":"unvolatile","to":"self","ids":["taunt","encore"]}],"ascended":[{"op":"volatile","to":"foe","id":"taunt","turns":0}]},
  encore: {"socket":"then","base":[{"op":"volatile","to":"foe","id":"encore","resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]}],"warped":[{"op":"volatile","to":"foe","id":"encore","resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]},{"op":"volatile","to":"self","id":"encore"}],"inverted":[{"op":"volatile","to":"foe","id":"torment"}],"ascended":[{"op":"volatile","to":"foe","id":"encore","turns":0,"resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]}]},
  shackle: {"socket":"then","base":[{"op":"volatile","to":"foe","id":"trapped","turns":4,"resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]}],"warped":[{"op":"volatile","to":"foe","id":"trapped","turns":4,"resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]},{"op":"volatile","to":"self","id":"trapped","turns":4}],"inverted":[{"op":"trapImmune"},{"op":"stage","to":"self","stat":"spe","by":1}],"ascended":[{"op":"volatile","to":"foe","id":"trapped","turns":0},{"op":"tick","to":"foe","hurt":6}]},
  tailwind: {"socket":"then","base":[{"op":"side","on":"mine","id":"tailwind"}],"warped":[{"op":"side","on":"mine","id":"tailwind","long":2},{"op":"hurt","to":"self","pct":10}],"inverted":[{"op":"clearSide","on":"foes","what":"screens"}],"ascended":[{"op":"side","on":"mine","id":"tailwind","whileIn":true}]},
  slow_room: {"socket":"then","base":[{"op":"room"}],"warped":[{"op":"room","long":2},{"op":"hurt","to":"self","pct":10}],"inverted":[{"op":"clearRoom"}],"ascended":[{"op":"room","whileIn":true}]},
  iron_wall: {"socket":"then","base":[{"op":"side","on":"mine","id":"reflect"}],"warped":[{"op":"damage","on":"mine","category":"Physical","factor":0.4,"turns":5},{"op":"damage","on":"mine","category":"Special","factor":1.25,"turns":5}],"inverted":[{"op":"damage","on":"foes","category":"Physical","factor":1.33,"turns":5}],"ascended":[{"op":"side","on":"mine","id":"reflect","whileIn":true}]},
  smoked_glass: {"socket":"then","base":[{"op":"side","on":"mine","id":"lightscreen"}],"warped":[{"op":"damage","on":"mine","category":"Special","factor":0.4,"turns":5},{"op":"damage","on":"mine","category":"Physical","factor":1.25,"turns":5}],"inverted":[{"op":"damage","on":"foes","category":"Special","factor":1.33,"turns":5}],"ascended":[{"op":"side","on":"mine","id":"lightscreen","whileIn":true}]},
  rockfall: {"socket":"then","base":[{"op":"side","on":"foes","id":"stealthrock","twice":"spikes","resisted":[{"op":"stage","to":"foe","stat":"def","by":-1}]}],"warped":[{"op":"side","on":"foes","id":"stealthrock","resisted":[{"op":"stage","to":"foe","stat":"def","by":-1}]},{"op":"side","on":"mine","id":"stealthrock"}],"inverted":[{"op":"side","on":"foes","id":"stickyweb","resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]}],"ascended":[{"op":"side","on":"foes","id":"stealthrock","resisted":[{"op":"stage","to":"foe","stat":"def","by":-1}]},{"op":"side","on":"foes","id":"spikes"}]},
  sweep: {"socket":"then","base":[{"op":"clearSide","on":"mine","what":"hazards","twice":"move"}],"warped":[{"op":"clearSide","on":"both","what":"hazards"}],"inverted":[{"op":"clearSide","on":"mine","what":"hazards","move":true}],"ascended":[{"op":"clearSide","on":"mine","what":"hazards"},{"op":"hazardBlock","turns":5}]},
  decoy: {"socket":"then","base":[{"op":"substitute","cost":25}],"warped":[{"op":"substitute","cost":35,"sturdy":2}],"inverted":[{"op":"unvolatile","to":"foe","ids":["substitute"]}],"ascended":[{"op":"substitute","cost":0}]},
  gathering: {"socket":"twist","base":{"self":true,"limit":3,"ramp":[1,2,3]},"warped":{"self":true,"limit":3,"ramp":[1,3,3],"cost":10},"inverted":{"self":true,"limit":3,"ramp":[2,1,0.5]},"ascended":{"self":true,"limit":3,"ramp":[2,3,3]}},
  lingering: {"socket":"twist","base":{"self":true,"linger":{"on":["out"]}},"warped":{"self":true,"linger":{"on":["out"],"every":true,"cost":10}},"inverted":{"self":true,"linger":{"on":["in"]}},"ascended":{"self":true,"linger":{"on":["in","out"],"every":true}}},
  mirror: {"socket":"twist","base":{"self":true,"foe":1},"warped":{"self":true,"times":2,"foe":2},"inverted":{"self":false,"foe":1},"ascended":{"self":true,"foe":0.5}},
  desperation: {"socket":"twist","base":{"self":true,"boost":{"when":"below","at":0.5,"times":2}},"warped":{"self":true,"boost":{"when":"below","at":0.25,"times":3}},"inverted":{"self":true,"boost":{"when":"above","at":0.5,"times":2}},"ascended":{"self":true,"boost":{"when":"less","times":2}}},
  prelude: {"socket":"twist","base":{"self":true,"prelude":{"start":true}},"warped":{"self":true,"prelude":{"start":true,"foe":true}},"inverted":{"self":true,"prelude":{"faint":true}},"ascended":{"self":true,"prelude":{"start":true,"arrivals":true}}},
  thick_hide: {"socket":"then","base":[{"op":"hide","to":"self","hit":"taken","factor":0.5}],"warped":[{"op":"hide","to":"self","hit":"taken","factor":0.5},{"op":"hide","to":"self","hit":"taken","factor":0.5},{"op":"stage","to":"self","stat":"spe","by":-1}],"inverted":[{"op":"hide","to":"self","hit":"dealt","factor":1.5}],"ascended":[{"op":"hide","to":"party","hit":"taken","factor":0.5}]},
  thorns: {"socket":"then","base":[{"op":"thorns","to":"self","touch":"me","pct":12}],"warped":[{"op":"thorns","to":"self","touch":"me","pct":24},{"op":"hurt","to":"self","pct":10}],"inverted":[{"op":"thorns","to":"self","touch":"them","pct":12}],"ascended":[{"op":"thorns","to":"self","touch":"me","pct":12,"every":true}]},
  sap: {"socket":"then","base":[{"op":"pp","to":"foe","amount":8}],"warped":[{"op":"pp","to":"foe","amount":8},{"op":"pp","to":"self","amount":8}],"inverted":[{"op":"pp","to":"self","restore":true}],"ascended":[{"op":"pp","to":"foe","amount":8,"all":true}]},
  pickpocket: {"socket":"then","base":[{"op":"item","to":"foe","do":"knock","twice":"heal","resisted":[{"op":"stage","to":"foe","stat":"def","by":-1}]}],"warped":[{"op":"item","to":"foe","do":"knock","resisted":[{"op":"stage","to":"foe","stat":"def","by":-1}]},{"op":"item","to":"self","do":"knock"}],"inverted":[{"op":"item","to":"self","do":"back","resisted":[{"op":"heal","to":"self","pct":6}]}],"ascended":[{"op":"item","to":"foe","do":"take","resisted":[{"op":"stage","to":"foe","stat":"def","by":-1}]}]},
  nullify: {"socket":"then","base":[{"op":"volatile","to":"foe","id":"gastroacid","twice":"sap","resisted":[{"op":"stage","to":"foe","stat":"def","by":-1}]}],"warped":[{"op":"volatile","to":"foe","id":"gastroacid","resisted":[{"op":"stage","to":"foe","stat":"def","by":-1}]},{"op":"volatile","to":"self","id":"gastroacid"}],"inverted":[{"op":"copyAbility","to":"self","resisted":[{"op":"stage","to":"self","stat":"spa","by":1}]}],"ascended":[{"op":"volatile","to":"foe","id":"gastroacid","stays":true},{"op":"stage","to":"foe","stat":"def","by":-1}]},
  heist: {"socket":"then","base":[{"op":"heist","mode":"steal","resisted":[{"op":"stage","to":"self","stat":"best","by":1}]}],"warped":[{"op":"heist","mode":"swap","resisted":[{"op":"stage","to":"self","stat":"best","by":1}]}],"inverted":[{"op":"heist","mode":"hand","resisted":[{"op":"stage","to":"foe","stat":"spe","by":-1}]}],"ascended":[{"op":"heist","mode":"plus"}]},
  soak: {"socket":"then","base":[{"op":"type","to":"foe","id":"Water","twice":"stays","resisted":[{"op":"stage","to":"foe","stat":"spd","by":-1}]}],"warped":[{"op":"type","to":"foe","id":"Water","resisted":[{"op":"stage","to":"foe","stat":"spd","by":-1}]},{"op":"type","to":"self","id":"Water"}],"inverted":[{"op":"type","to":"self","id":"Water","resisted":[{"op":"stage","to":"self","stat":"spd","by":1}]}],"ascended":[{"op":"type","to":"foe","id":"Water"},{"op":"stage","to":"foe","stat":"spd","by":-1},{"op":"nextArrival","ops":[{"op":"type","to":"self","id":"Water"},{"op":"stage","to":"self","stat":"spd","by":-1}]}]},
  haunt: {"socket":"then","base":[{"op":"type","to":"foe","id":"Ghost","add":true,"twice":"stays","resisted":[{"op":"stage","to":"foe","stat":"spd","by":-1}]}],"warped":[{"op":"type","to":"foe","id":"Ghost","add":true,"resisted":[{"op":"stage","to":"foe","stat":"spd","by":-1}]},{"op":"type","to":"self","id":"Ghost","add":true}],"inverted":[{"op":"type","to":"self","id":"Ghost","add":true,"resisted":[{"op":"stage","to":"self","stat":"spd","by":1}]}],"ascended":[{"op":"type","to":"foe","id":"Ghost","add":true},{"op":"stage","to":"foe","stat":"spd","by":-1},{"op":"nextArrival","ops":[{"op":"type","to":"self","id":"Ghost","add":true},{"op":"stage","to":"self","stat":"spd","by":-1}]}]},
  brace: {"socket":"then","base":[{"op":"brace","to":"self"}],"warped":[{"op":"brace","to":"self","saves":2},{"op":"item","to":"self","do":"knock"}],"inverted":[{"op":"brace","to":"self","revenge":25}],"ascended":[{"op":"brace","to":"self","heal":8}]},
  overcharge: {"socket":"then","base":[{"op":"surge","to":"self","factor":1.5}],"warped":[{"op":"surge","to":"self","factor":2.0},{"op":"hurt","to":"self","pct":10}],"inverted":[{"op":"surge","to":"foe","factor":0.5}],"ascended":[{"op":"surge","to":"self","factor":1.5,"moves":2}]},
  true_aim: {"socket":"then","base":[{"op":"aim","to":"self"}],"warped":[{"op":"aim","to":"self"},{"op":"aim","to":"foe"}],"inverted":[{"op":"aim","to":"foe","blur":true}],"ascended":[{"op":"aim","to":"self","stay":true}]},
  relay: {"socket":"twist","base":{"self":true,"inherit":1,"next":[{"op":"stage","to":"self","stat":"spe","by":1}]},"warped":{"self":true,"inherit":1,"next":[{"op":"stage","to":"self","stat":"spe","by":2},{"op":"stage","to":"self","stat":"def","by":-1}]},"inverted":{"self":true,"nextFoe":[{"op":"stage","to":"self","stat":"spe","by":-1}]},"ascended":{"self":true,"inherit":6,"always":[{"op":"stage","to":"self","stat":"spe","by":1}]}},
  ricochet: {"socket":"twist","base":{"self":true,"bounce":{"on":"foes"}},"warped":{"self":true,"bounce":{"on":"both","every":true}},"inverted":{"self":false,"bounce":{"on":"foes"}},"ascended":{"self":true,"bounce":{"on":"foes","every":true}}},
  twin: {"socket":"twist","base":{"self":true,"twin":0.5},"warped":{"self":true,"twin":1,"cost":15},"inverted":{"self":true,"times":0.5,"echoes":[{"in":1}]},"ascended":{"self":true,"times":2}},
  undying: {"socket":"crown","base":{"limit":1,"undying":{}},"warped":{"limit":1,"undying":{"turns":2,"cost":20}},"inverted":{"limit":1,"onFaint":true},"ascended":{"limit":1,"undying":{"team":true}}},
  sovereign: {"socket":"crown","base":{"limit":1,"sovereign":{}},"warped":{"limit":1,"sovereign":{"all":true,"trap":true}},"inverted":{"limit":1,"sovereign":{"deny":true}},"ascended":{"limit":1,"sovereign":{"team":true}}},
  chorus: {"socket":"crown","base":{"limit":1,"chorus":{}},"warped":{"limit":1,"chorus":{"both":true}},"inverted":{"limit":1,"chorus":{"notMe":true}},"ascended":{"limit":2,"chorus":{"every":true}}},
  dragons_due: {"socket":"crown","base":{"limit":1,"due":{"times":2}},"warped":{"limit":1,"due":{"times":3,"cost":20}},"inverted":{"limit":1,"due":{"times":3,"below":true}},"ascended":{"limit":2,"due":{"times":2,"all":true}}},
  perpetual: {"socket":"crown","base":{"limit":1,"perpetual":{"every":4}},"warped":{"limit":1,"perpetual":{"every":2,"cost":10}},"inverted":{"limit":1,"perpetual":{"every":4,"foe":true}},"ascended":{"limit":1,"perpetual":{"every":3}}},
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
/** A raid pool is many Pokemon deep, and Thorns and a last trick wait for the boss to come to you: against it they count double. */
const reprisal = (victim, pct) => (isBoss(victim) ? pct * BOSS_REPRISAL : pct);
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
  if (when.by !== undefined && !WHO[when.by](holder, ev.other)) return false;
  if (when.taken !== undefined && !(ev.taken >= when.taken)) return false;
  if (when.dealt !== undefined && !(ev.dealt >= when.dealt)) return false;
  if (when.while !== undefined && !holder.battle.field[when.while]) return false;
  for (const [field, wanted] of Object.entries(when.move || {})) if (!ev.move || ev.move[field] !== wanted) return false;
  return true;
}
const matches = (when, holder, ev) => clausesOf(when).some(clause => clauseMatches(clause, holder, ev));

// ---- reading triggers from the log -----------------------------------------------------------------------------------

const isMon = value => !!value && typeof value === 'object' && !!value.side && value.maxhp !== undefined;
const HIT_TAGS = {'-supereffective': 'super', '-resisted': 'resisted', '-crit': 'crit'};

function moveFacts(mon, move, against) {
  return {category: move.category, priority: move.priority > 0, type: move.type, contact: !!(move.flags && move.flags.contact),
    own: !!(mon && mon.hasType && mon.hasType(move.type)), theirs: !!(against && against.hasType && against.hasType(move.type))};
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
    case '-enditem': {
      if (!mon) return [];
      // knocked off, burnt up or eaten by someone else says so; anything else is the holder using it
      const taken = parts.some(p => typeof p === 'string' && /^\[from\] (move:|stealeat)/.test(p));
      return [{type: taken ? 'item_lost' : 'item_used', mon}];
    }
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
      return [{type: 'hit', mon, other: user, move: moveFacts(user, move, mon)}];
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
        emit({type: 'move', mon: user, move: moveFacts(user, move, foeOf(user))});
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

/**
 * The boss is shared, so no star may make a raid worse for everyone: a boss is never raised or healed (stage, heal and clear
 * below), and these operations are dropped. A boss-turned rule (Mirror and its kin) neither protects nor strengthens the
 * boss; and a drawback that would help it, whoever throws it, does nothing.
 */
// good for the boss they land on, whoever throws them (clouding its aim or breaking its substitute is not)
const helpsBoss = op => op.op === 'cure' || op.op === 'crit' || op.op === 'heal' || (op.op === 'tick' && !!op.heal)
  || (op.op === 'stage' && op.by > 0) || (op.op === 'clearBoosts' && op.only === 'drops') || (op.op === 'aim' && !op.blur)
  || (op.op === 'unvolatile' && op.ids.some(id => id !== 'substitute'));
const BOSS_NEVER_CASTS = ['substitute', 'brace', 'thorns', 'hazardBlock', 'copyAbility', 'surge', 'aim', 'heist'];
const favoursBoss = (op, actor, foe) => {
  if (!isRaid(actor.battle)) return false;
  if (helpsBoss(op) && (op.to === 'foe' ? !!foe && isBoss(foe) : isBoss(actor))) return true;
  if (!isBoss(actor)) return false;
  return BOSS_NEVER_CASTS.includes(op.op) || (op.op === 'damage' && op.on === 'mine') || (op.op === 'side' && !HAZARDS.includes(op.id))
    || (op.op === 'hide' && (op.factor < 1 || op.hit === 'dealt')) || (op.op === 'pp' && !!op.restore) || (op.op === 'item' && op.do === 'back')
    || (op.op === 'volatile' && op.id === 'leechseed' && op.to === 'foe');   // it would drink a raider into the shared pool
};
/** The sides that fight beside this Pokemon, its own included ('mine'), or against it ('foes'). */
const sidesOf = (mon, whose) => mon.battle.sides.filter(side => side && side.pokemon.length && isFoe(mon, side.pokemon[0]) === (whose === 'foes'));
const isBossSide = side => !!side.pokemon.length && isBoss(side.pokemon[0]);
/** The sides an operation touches. A boss's answer to one raider stays with that raider: the others did not choose it. */
const reach = (api, actor, whose) => {
  const sides = sidesOf(actor, whose);
  return whose === 'foes' && api.against && isBoss(actor) ? sides.filter(side => side === api.against.side) : sides;
};
const bestStat = mon => BOOSTABLE.reduce((best, stat) => (mon.storedStats[stat] > mon.storedStats[best] ? stat : best), BOOSTABLE[0]);
/** False when an effect with no amount to halve misses its half chance. */
const lands = (api, times) => times >= 1 || hooks.coin(api.battle);

const longer = (turns, times) => Math.max(1, Math.round(turns * times));
/** How many times over an effect that waits is good for: a stronger one covers more, a weaker one may not take at all. */
const uses = (api, times, base = 1) => (lands(api, times) ? base * Math.max(1, Math.round(times)) : 0);
/** Who an effect that has to stay on somebody lands on: a holder on its way out leaves it to whoever comes next. */
const keepers = (api, op, actor, foe, times) => targets(op.to, actor, foe).filter(mon => {
  if (api.parting !== mon) return mon.hp > 0;
  api.awaitArrival(mon.side, [Object.assign({}, op, {to: 'self'})], mon, times);
  return false;
});
/** What a boss shrugged off can leave something else behind: in these, "foe" is the one that resisted. */
const instead = (api, op, actor, mon, times) => { for (const other of op.resisted || []) OPS[other.op](api, other, actor, mon, times); };

/** Weather and terrain share their rules: a duration that strength stretches, or one that lasts while the actor stays in. */
function cover(api, kind, op, actor, times) {
  const field = api.battle.field;
  const set = kind === 'weather' ? field.setWeather(op.id, actor) : field.setTerrain(op.id, actor);
  if (!set && field[kind] !== op.id) return;
  const state = kind === 'weather' ? field.weatherState : field.terrainState;
  // Someone on their way out cannot keep anything up by staying, so theirs runs the usual length.
  if ((op.whileIn || api.keeping) && actor.hp > 0 && api.parting !== actor) {
    state.duration = 0;                                 // no countdown: it lasts until the holder leaves
    api.lasting.set(actor, Object.assign(api.lasting.get(actor) || {}, {[kind]: op.id}));
  } else if (set && state.duration > 0) {
    state.duration = Math.max(1, Math.round(state.duration * (op.long || 1) * times));
  }
  if (api.keeping) api.hold(kind, op.id, actor);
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
    for (const mon of targets(op.to, actor, foe)) api.clear(mon, which, op.stat);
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
      if (!api.afflict(mon, id, actor)) instead(api, op, actor, mon, times);
      else if (mon.status === id) {
        if (id === 'frz' && (op.hold || (times >= 2 && op.twice === 'hold'))) mon.statusState.starHold = 1;
        if (id === 'slp' && times >= 2 && op.twice === 'longer') mon.statusState.time += 2;
      }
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
  /** A condition the simulator keeps on a Pokemon: a seed, a trap, a taunt. `turns: 0` lasts until it leaves. */
  volatile: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    for (const mon of targets(op.to, actor, foe)) {
      // what is put on the actor itself (a seed it shares) comes from the foe
      const source = mon === actor ? foe || actor : actor;
      const turns = op.turns === undefined ? undefined : op.turns && longer(op.turns, times);
      if (!api.attach(mon, op.id, source, turns, times)) { instead(api, op, actor, mon, times); continue; }
      if (op.stays) api.stay(mon, {op: 'volatile', to: 'self', id: op.id});
      if (times >= 2 && op.twice === 'sap') api.stage(mon, 'def', -1);
      if (times >= 2 && op.twice === 'drain' && mon.volatiles[op.id]) api.tick(mon, {kind: 'drain', pct: 12, into: source, needs: op.id});
    }
  },
  unvolatile: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    for (const mon of targets(op.to, actor, foe)) for (const id of op.ids) api.detach(mon, id);
  },
  side: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    let sides = reach(api, actor, op.on);
    if (isRaid(actor.battle) && TEAM_SCREENS.includes(op.id)) {
      if (sides.some(side => side.sideConditions[op.id])) return;   // a second one would cut the damage again
      sides = [actor.side];
    }
    for (const side of sides) {
      // a boss never switches in, so nothing waiting on its side would ever touch it
      if (op.resisted && isBossSide(side)) { for (const mon of side.active) if (mon && mon.hp > 0) instead(api, op, actor, mon, times); continue; }
      if (isBossSide(side) && HAZARDS.includes(op.id)) continue;
      api.cover(side, op, actor, times);
      if (times >= 2 && op.twice === 'spikes') side.addSideCondition('spikes', actor);
    }
  },
  clearSide: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    const ids = op.what === 'hazards' ? HAZARDS : SCREENS;
    const carry = op.move || (times >= 2 && op.twice === 'move');
    for (const whose of op.on === 'both' ? ['mine', 'foes'] : [op.on]) {
      for (const side of reach(api, actor, whose)) {
        for (const id of ids) {
          const state = side.sideConditions[id];
          if (!state) continue;
          const layers = state.layers || 1;
          const name = api.battle.dex.conditions.get(id).name;
          if (!side.removeSideCondition(id)) continue;   // a sovereign's cannot be taken away
          if (op.what === 'hazards') api.battle.add('-sideend', side, name);
          if (!carry) continue;
          for (const other of sidesOf(actor, whose === 'mine' ? 'foes' : 'mine'))
            if (!isBossSide(other)) for (let i = 0; i < layers; i++) other.addSideCondition(id, actor);
        }
      }
    }
  },
  room: (api, op, actor, foe, times) => { if (lands(api, times)) api.twist(op, actor, times); },
  clearRoom: (api, op, actor, foe, times) => { if (lands(api, times)) api.battle.field.removePseudoWeather('trickroom'); },
  damage: (api, op, actor, foe, times) => { if (lands(api, times)) api.ward(op, actor, times); },
  tick: (api, op, actor, foe, times) => {
    for (const mon of targets(op.to, actor, foe)) {
      const kind = op.heal ? 'heal' : 'hurt';
      api.tick(mon, {kind, pct: (op.heal || op.hurt) * times, follow: !!op.follow, into: actor});
      api.note(kind === 'heal' ? `${mon.name} will recover a little every turn.` : `${mon.name} is being worn down.`);
    }
  },
  arrivals: (api, op, actor, foe, times) => api.standing(actor, op.ops, times),
  nextArrival: (api, op, actor, foe, times) => { if (foe) api.awaitArrival(foe.side, op.ops, foe, times); },
  hazardBlock: (api, op, actor, foe, times) => { for (const side of sidesOf(actor, 'mine')) api.shield(side, longer(op.turns, times)); },
  substitute: (api, op, actor, foe, times) => {
    if (!lands(api, times) || !(actor.hp > 0) || actor.volatiles.substitute) return;
    if (op.cost) {
      if (actor.hp <= Math.floor(actor.maxhp * op.cost / 100)) { api.note(`${actor.name} has too little HP for a substitute.`); return; }
      api.hurt(actor, op.cost);
    }
    if (actor.addVolatile('substitute', actor)) actor.volatiles.substitute.hp *= Math.max(op.sturdy || 1, times);
  },
  crit: (api, op, actor, foe, times) => {
    let by = op.by * times;
    if (by < 1) by = lands(api, times) ? op.by : 0;
    if (by) for (const mon of targets(op.to, actor, foe)) api.sharpen(mon, Math.trunc(by), op.to === 'party');
  },
  trapImmune: (api, op, actor, foe, times) => { if (lands(api, times)) for (const mon of partyOf(actor)) api.slip(mon); },
  /** Waits for the next super effective hit, taken or dealt. */
  hide: (api, op, actor, foe, times) => {
    const count = uses(api, times);
    if (!count) return;
    for (const mon of keepers(api, op, actor, foe, times)) api.arm({mon, kind: 'hide', on: op.hit, factor: op.factor, count});
  },
  /** `touch: 'me'` pricks whoever touches it; `touch: 'them'` pricks whoever it touches. */
  thorns: (api, op, actor, foe, times) => {
    for (const mon of keepers(api, op, actor, foe, times)) api.arm({mon, kind: 'thorns', on: op.touch, pct: op.pct * times, count: op.every ? Infinity : 1});
  },
  pp: (api, op, actor, foe, times) => { for (const mon of targets(op.to, actor, foe)) api.spite(mon, op, times); },
  /** Held items move inside the simulated battle only: Cobblemon is told in words, so nobody's real item is taken or handed over. */
  item: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    for (const mon of targets(op.to, actor, foe)) if (mon.hp > 0 && !api.belongings(mon, op.do, actor)) instead(api, op, actor, mon, times);
    if (times >= 2 && op.twice === 'heal') api.heal(actor, 6);
  },
  copyAbility: (api, op, actor, foe, times) => {
    if (!foe || !lands(api, times)) return;
    for (const mon of keepers(api, op, actor, foe, times)) {
      const ability = foe.getAbility();
      if (mon.ability === ability.id || ability.flags.failroleplay || mon.setAbility(ability.id, mon) === false) instead(api, op, actor, foe, times);
      else api.note(`${mon.name} copies ${ability.name}!`);
    }
  },
  /** `steal` takes the foe's raised stats, `swap` trades every stage, `hand` gives away my drops, `plus` steals and adds one. */
  heist: (api, op, actor, foe, times) => {
    if (!foe || !lands(api, times)) return;
    const stats = Object.keys(actor.boosts);
    if (op.mode === 'swap') {
      const mine = Object.assign({}, actor.boosts), theirs = Object.assign({}, foe.boosts);
      if (stats.every(stat => mine[stat] === theirs[stat])) return instead(api, op, actor, foe, times);
      for (const stat of stats) { api.stage(actor, stat, theirs[stat] - mine[stat]); api.stage(foe, stat, mine[stat] - theirs[stat]); }
      return;
    }
    if (op.mode === 'hand') {
      const drops = stats.filter(stat => actor.boosts[stat] < 0);
      if (!drops.length) return instead(api, op, actor, foe, times);
      for (const stat of drops) { const by = actor.boosts[stat]; api.stage(foe, stat, by); api.stage(actor, stat, -by); }
      return;
    }
    const loot = stats.filter(stat => foe.boosts[stat] > 0);
    if (!loot.length && op.mode !== 'plus') return instead(api, op, actor, foe, times);
    for (const stat of loot) {
      const by = foe.boosts[stat];
      if (api.stage(foe, stat, -by)) api.stage(actor, stat, by * (times >= 2 ? 2 : 1));
    }
    if (op.mode === 'plus') api.stage(actor, bestStat(actor), 1);
  },
  type: (api, op, actor, foe, times) => {
    if (!lands(api, times)) return;
    for (const mon of keepers(api, op, actor, foe, times)) {
      if (!api.retype(mon, op)) instead(api, op, actor, mon, times);
      else if (op.stays || (times >= 2 && op.twice === 'stays')) api.stay(mon, {op: 'type', to: 'self', id: op.id, add: op.add});
    }
  },
  /** Holds a Pokemon up against the hit that would knock it out, or (with `revenge`) answers that hit. */
  brace: (api, op, actor, foe, times) => {
    const count = uses(api, times, op.saves || 1);
    if (!count) return;
    for (const mon of keepers(api, op, actor, foe, times)) {
      api.arm(op.revenge ? {mon, kind: 'revenge', pct: op.revenge * times, count: 1}
        : {mon, kind: 'brace', heal: (op.heal || 0) * times, count});
    }
  },
  /** The next move or two hit harder (factor above 1) or softer. */
  surge: (api, op, actor, foe, times) => {
    const factor = Math.max(0.25, 1 + (op.factor - 1) * times);
    for (const mon of keepers(api, op, actor, foe, times)) api.arm({mon, kind: 'surge', on: op.factor > 1 ? 'up' : 'down', factor, count: op.moves || 1});
  },
  /** The next move cannot miss, or (with `blur`) is likelier to. `stay` keeps it up for as long as the Pokemon is in. */
  aim: (api, op, actor, foe, times) => {
    const count = op.stay ? Infinity : uses(api, times, op.moves || 1);
    if (!count) return;
    for (const mon of keepers(api, op, actor, foe, times)) api.arm({mon, kind: 'aim', on: op.blur ? 'blur' : 'sure', stay: !!op.stay, count});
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
  const pending = [];            // {side, ops, source, times}: waiting for the next Pokemon to arrive on that side
  const standing = [];           // {holder, ops, times}: done to every foe that arrives for the rest of the battle
  const lasting = new Map();     // holder -> {weather?, terrain?, room?, sides?} that lasts while it stays in
  const wards = [];              // {key, sides, category, factor, until, holder}: damage taken more or less for a while
  const ticks = [];              // {mon, kind, pct, follow?, into?, needs?}: something done at every turn's end
  const crits = new Map();       // Pokemon -> {by, keep}: extra critical-hit stages
  const lingers = new Map();     // holder -> the rule that happens again when it moves in or out
  const openers = new Set();     // holders whose "as the battle begins" is still owed
  const dealt = new Map();       // Pokemon -> hits it has landed on a foe
  const taken = new Map();       // Pokemon -> hits a foe has landed on it
  const queue = [];              // {ev, depth, only?}: triggers handled after the action that raised them
  const turns = new Map();       // mon -> turn ends it has seen since it arrived
  const arrived = new Set();     // mons that came in after the battle began
  const struck = new Set();      // mons that have been hit
  const boostsSeen = new Map();  // mon -> the stats it had raised, to notice one being taken away
  const leftSeen = new Map();    // mon -> how many of its side could still fight
  const arms = [];               // {mon, kind, count, ...}: waiting for the hit or move it concerns
  const after = [];              // jobs a hit left behind, done once the action is over
  const staying = [];            // {mon, op}: put back on this Pokemon each time it returns
  const escorts = [];            // {holder, ops}: done to every teammate who arrives afterwards
  const bounces = [];            // {holder, rule, on, every}: a rule waiting to happen again when somebody arrives
  const sovereign = new Map();   // Pokemon -> {any}: its raised stats cannot be stripped, by a foe or by anyone
  const deniers = new Set();     // holders while whom their foes keep no raise
  const kept = [];               // {what, id, holder}: weather or terrain no foe can replace
  const keptSides = [];          // {side, id, holder}: side conditions no foe can remove
  const waiting = new Map();     // holder -> rule, held back until it is below half HP
  let resting = false;           // true between turns
  let started = false;

  const ARMED = {
    'hide:taken': name => `${name} is shielded from its weak point!`, 'hide:dealt': name => `${name}'s next telling blow is sharpened!`,
    'thorns:me': name => `${name} bristles with thorns!`, 'thorns:them': name => `${name}'s touch grows thorns!`,
    'brace:': name => `${name} braces itself!`, 'revenge:': name => `${name} has a last trick ready!`,
    'surge:up': name => `${name} gathers power!`, 'surge:down': name => `${name}'s strength is sapped!`,
    'aim:sure': name => `${name} takes careful aim!`, 'aim:blur': name => `${name}'s aim is clouded!`,
    'guard:': name => `${name} cannot be knocked out for now!`,
  };
  const protectedFrom = (mon, by) => { const mine = sovereign.get(mon); return !!mine && (mine.any || (!!by && isFoe(mon, by))); };
  const denied = mon => [...deniers].some(holder => holder.hp > 0 && holder.isActive && isFoe(holder, mon));
  const guarded = mon => arms.some(arm => arm.kind === 'guard' && arm.mon === mon);
  const wrapped = new WeakSet();   // Pokemon, sides and the field already taught to respect a sovereign

  const api = {
    battle, lasting,
    parting: null,               // the holder whose rule is firing as it leaves
    actor: null,                 // whose operations are running
    keeping: false,              // true while a sovereign's rule fires: what it raises stays
    note: text => note(battle, text),
    arm(entry) {
      const at = arms.findIndex(other => other.mon === entry.mon && other.kind === entry.kind && other.on === entry.on);
      if (at >= 0) {
        const before = arms.splice(at, 1)[0].count;
        entry.count = before === Infinity || entry.count === Infinity ? Infinity : Math.min(3, before + entry.count);
      }
      arms.push(entry);
      // a whole party can be armed at once: only those on the field are worth a line
      if (entry.mon.isActive) note(battle, ARMED[`${entry.kind}:${entry.on || ''}`](entry.mon.name));
    },
    stay(mon, op) {
      const key = JSON.stringify(op);
      if (!staying.some(entry => entry.mon === mon && entry.key === key)) staying.push({mon, op, key});
    },
    /** False when there was nothing of that kind to move. */
    belongings(mon, what, actor) {
      // an empty hand is written in more than one way, so only an item the simulator knows counts as one
      const held = item => !!item && battle.dex.items.get(item).exists;
      if (what === 'back') {
        const lost = !held(mon.item) && [mon.lastItem, battle.dex.items.get(mon.set.item).id].find(held);
        if (!lost || !mon.setItem(lost, actor)) return false;
        note(battle, `${mon.name}'s ${battle.dex.items.get(lost).name} comes back!`);
        return true;
      }
      // only someone who came into battle empty-handed takes it: Cobblemon can then never mistake it for their own item
      const taking = what === 'take' && !held(actor.item) && !held(actor.set.item);
      const item = held(mon.item) && mon.takeItem(actor);
      if (!item) return false;
      if (taking && actor.setItem(item.id, actor)) note(battle, `${actor.name} takes ${mon.name}'s ${item.name}!`);
      else note(battle, `${mon.name}'s ${item.name} is knocked away!`);
      return true;
    },
    /** False when its type cannot be changed, a boss's among them: a new immunity would wall the rest of a raid. */
    retype(mon, op) {
      if (isBoss(mon)) { note(battle, `${mon.name} is too mighty to be changed!`); return false; }
      if (op.add) {
        if (mon.hasType(op.id) || !mon.addType(op.id)) return false;
        battle.add('-start', mon, 'typeadd', op.id);
      } else {
        if (mon.getTypes().join() === op.id || !mon.setType(op.id)) return false;
        battle.add('-start', mon, 'typechange', op.id);
      }
      return true;
    },
    /** Takes PP from the last move (or all of them), or gives the last move its PP back. */
    spite(mon, op, times) {
      if (!mon || !(mon.hp > 0) || !mon.moveSlots.length) return;
      const last = mon.lastMove && mon.moveSlots.find(slot => slot.id === mon.lastMove.id);
      if (op.restore) {
        const spent = slot => slot.maxpp - slot.pp;
        const slot = last && spent(last) ? last : mon.moveSlots.reduce((best, other) => (spent(other) > spent(best) ? other : best));
        if (!spent(slot)) return note(battle, `${mon.name} has no PP to get back.`);
        slot.pp = slot.maxpp;
        return note(battle, `${mon.name}'s ${slot.move} gets its PP back!`);
      }
      const power = slot => battle.dex.moves.get(slot.id).basePower || 0;
      const hit = op.all ? mon.moveSlots : [last || mon.moveSlots.reduce((best, other) => (power(other) > power(best) ? other : best))];
      let drained = 0;
      for (const slot of hit) {
        // a boss is never emptied: out of moves it would Struggle itself to death in four turns
        const kept = isBoss(mon) ? Math.ceil(slot.maxpp * BOSS_PP_KEPT) : 0;
        const taken = Math.min(Math.max(0, slot.pp - kept), Math.max(1, Math.round(op.amount * times)));
        if (!taken) continue;
        drained += taken;
        slot.pp -= taken;
        battle.add('-activate', mon, 'move: Spite', slot.move, taken);
      }
      if (!drained && isBoss(mon)) spill(mon);
    },
    /** A sovereign's protection: raised stats that cannot be stripped, foes that keep no raise, a holder that stays. */
    enthrone(holder, rule) {
      if (rule.deny) return void deniers.add(holder);   // turned outward: it guards nothing of its own
      for (const mon of rule.team ? partyOf(holder) : [holder]) {
        sovereign.set(mon, {any: !!rule.all});
        if (wrapped.has(mon)) continue;
        wrapped.add(mon);
        const raw = mon.clearBoosts;
        mon.clearBoosts = function () {
          if (!protectedFrom(this, api.actor || battle.activePokemon)) return raw.apply(this, arguments);
          for (const stat of Object.keys(this.boosts)) if (this.boosts[stat] < 0) this.boosts[stat] = 0;
        };
      }
      if (rule.trap) api.attach(holder, 'trapped', holder, undefined, 1);
    },
    /** No foe may replace or end the weather or terrain a sovereign raised. */
    hold(what, id, holder) {
      if (!kept.some(entry => entry.what === what && entry.holder === holder && entry.id === id)) kept.push({what, id, holder});
      const field = battle.field;
      if (wrapped.has(field)) return;
      wrapped.add(field);
      const blocked = (kind, source) => {
        const by = source || api.actor || battle.activePokemon;
        return !!by && kept.some(entry => entry.what === kind && field[kind] === entry.id && entry.holder.hp > 0 && isFoe(entry.holder, by));
      };
      for (const [name, kind] of [['setWeather', 'weather'], ['clearWeather', 'weather'], ['setTerrain', 'terrain'], ['clearTerrain', 'terrain']]) {
        const raw = field[name];
        if (typeof raw !== 'function') continue;
        field[name] = function (status, source) { return blocked(kind, name.startsWith('set') ? source : null) ? false : raw.apply(this, arguments); };
      }
    },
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
    awaitArrival(side, ops, source, times = 1, parting = false) { pending.push({side, ops, source, times, parting}); },
    standing(holder, ops, times) {
      const key = JSON.stringify(ops);
      if (!standing.some(entry => entry.holder === holder && entry.key === key)) standing.push({holder, ops, times, key});
    },
    /** False when the target is too mighty for it; true when it took hold, or there was nothing for it to do. */
    attach(mon, id, source, turns, times) {
      if (!mon || !(mon.hp > 0)) return true;
      if (isBoss(mon) && BOSS_VOLATILES.has(id)) { note(battle, `${mon.name} is too mighty for that!`); return false; }
      if (id === 'encore' && !mon.lastMove) return false;   // nothing to repeat yet
      if (id === 'leechseed' && mon.hasType('Grass')) { note(battle, `${mon.name} cannot be seeded!`); return true; }
      if (id === 'trapped' && !mon.runStatusImmunity('trapped')) { note(battle, `${mon.name} slips any trap!`); return true; }
      if (id === 'gastroacid' && (mon.getAbility().flags.cantsuppress || mon.hasItem('abilityshield'))) return false;
      if (!mon.addVolatile(id, source)) return true;   // already there, or nothing to work on (an encore before any move)
      const state = mon.volatiles[id];
      if (!state) return true;
      if (turns !== undefined) state.duration = turns;
      else if (times >= 2 && state.duration > 0) state.duration *= times;
      if (id === 'confusion' && times >= 2) state.time += 2;
      return true;
    },
    detach(mon, id) {
      if (!mon || !mon.volatiles[id]) return;
      mon.removeVolatile(id);
      if (id === 'leechseed') battle.add('-end', mon, 'Leech Seed');
    },
    cover(side, op, actor, times) {
      const added = side.addSideCondition(op.id, actor);
      const state = side.sideConditions[op.id];
      if (!state) return;
      if ((op.whileIn || api.keeping) && actor.hp > 0 && api.parting !== actor) {
        state.duration = 0;
        const held = Object.assign(lasting.get(actor) || {}, {});
        held.sides = [...(held.sides || []), {side, id: op.id}];
        lasting.set(actor, held);
      } else if (added && state.duration > 0) {
        state.duration = longer(state.duration * (op.long || 1), times);
      }
      if (!api.keeping) return;
      keptSides.push({side, id: op.id, holder: actor});
      if (wrapped.has(side)) return;
      wrapped.add(side);
      const raw = side.removeSideCondition;
      side.removeSideCondition = function (status) {
        const id = typeof status === 'string' ? battle.dex.conditions.get(status).id : status.id;
        const by = api.actor || battle.activePokemon;
        if (by && keptSides.some(entry => entry.side === this && entry.id === id && entry.holder.hp > 0 && isFoe(entry.holder, by))) return false;
        return raw.apply(this, arguments);
      };
    },
    twist(op, actor, times) {
      const field = battle.field;
      // the move would undo a room already twisted, so one is only ever added or stretched
      if (!field.pseudoWeather.trickroom) field.addPseudoWeather('trickroom', actor);
      const state = field.pseudoWeather.trickroom;
      if (!state) return;
      if (op.whileIn && actor.hp > 0 && api.parting !== actor) {
        state.duration = 0;
        lasting.set(actor, Object.assign(lasting.get(actor) || {}, {room: true}));
      } else if (state.duration > 0) {
        state.duration = Math.max(state.duration, longer(5 * (op.long || 1), times));
      }
    },
    ward(op, actor, times) {
      const sides = reach(api, actor, op.on);
      if (!sides.length) return;
      const holder = op.whileIn ? actor : null;
      const key = `${actor.uuid}:${op.on}:${op.category}`;
      const at = wards.findIndex(ward => ward.key === key);
      if (at >= 0) wards.splice(at, 1);
      wards.push({key, sides, holder, category: op.category, factor: op.factor, until: holder ? Infinity : battle.turn + longer(op.turns, times)});
      const kind = op.category.toLowerCase();
      note(battle, op.factor < 1 ? `${sides[0].name}'s side is hardened against ${kind} moves!` : `${sides[0].name}'s side is laid open to ${kind} moves!`);
    },
    tick(mon, entry) {
      if (!mon) return;
      const at = ticks.findIndex(other => other.mon === mon && other.kind === entry.kind);
      if (at >= 0) ticks.splice(at, 1);
      ticks.push(Object.assign({mon}, entry));
    },
    shield(side, turns) {
      note(battle, `No hazards can be laid on ${side.name}'s side for a while.`);
      const guarded = side.starShieldUntil !== undefined;
      side.starShieldUntil = battle.turn + turns;
      if (guarded) return;
      const raw = side.addSideCondition;
      side.addSideCondition = function (status) {
        const id = typeof status === 'string' ? battle.dex.conditions.get(status).id : status.id;
        if (HAZARDS.includes(id) && battle.turn <= this.starShieldUntil) return false;
        return raw.apply(this, arguments);
      };
    },
    sharpen(mon, by, keep) {
      crits.set(mon, {by, keep});
      note(battle, `${mon.name}'s critical hits come easier!`);
    },
    slip(mon) {
      this.detach(mon, 'trapped');
      this.detach(mon, 'partiallytrapped');
      mon.tryTrap = () => false;
    },
    stage(mon, stat, delta) {
      // A stat change on someone leaving would vanish as they go, so whoever comes in next takes it over.
      if (api.parting === mon) {
        if (delta && mon.side.pokemon.some(other => other !== mon && other.hp > 0 && !other.fainted)) {
          note(battle, `${mon.name} leaves a star's parting gift for whoever comes next!`);
          api.awaitArrival(mon.side, [{op: 'stage', to: 'self', stat, by: delta}], mon, 1, true);
        }
        return;
      }
      if (!(mon.hp > 0)) return;
      if (delta < 0 ? protectedFrom(mon, api.actor) : denied(mon)) return false;
      if (delta > 0 && isBoss(mon)) return false;   // the shared boss is never raised
      if (delta < 0 && isBoss(mon)) {
        const room = (mon.boosts[stat] || 0) - BOSS_DROP_FLOOR;
        if (room <= 0) { spill(mon); return false; }
        delta = Math.max(delta, -room);
      }
      if (delta > 0 && gifted(mon)) {
        const room = TEAM_GIFT_CEILING - (mon.boosts[stat] || 0);
        if (room <= 0) {
          note(battle, `${mon.name} cannot be boosted any higher by another Pokemon's star!`);
          return false;
        }
        delta = Math.min(delta, room);
      }
      const before = mon.boosts[stat] || 0;
      const changed = Math.max(-6, Math.min(6, before + delta));
      if (changed === before) return false;
      mon.boosts[stat] = changed;
      battle.add(changed > before ? '-boost' : '-unboost', mon, stat, Math.abs(changed - before));
      return true;
    },
    clear(mon, which, only) {
      const keep = protectedFrom(mon, api.actor);
      const shared = isBoss(mon);                   // a boss keeps the drops the other raiders put on it
      for (const stat of Object.keys(mon.boosts)) {
        const stage = mon.boosts[stat];
        if ((!only || stat === only) && stage && which(stage) && !(keep && stage > 0) && !(shared && stage < 0)) mon.boosts[stat] = 0;
      }
      battle.add('-clearboost', mon);
    },
    flip(mon) {
      if (protectedFrom(mon, api.actor)) return;
      for (const stat of Object.keys(mon.boosts)) {
        if (mon.boosts[stat] > 0) mon.boosts[stat] = isBoss(mon) ? Math.max(BOSS_DROP_FLOOR, -mon.boosts[stat]) : -mon.boosts[stat];
      }
      battle.add('-invertboost', mon);
    },
    heal(mon, percent) {
      if (isBoss(mon)) return;   // a star never refills the shared pool
      if (mon.hp > 0 && mon.heal(Math.max(1, Math.floor(mon.maxhp * percent / 100)))) battle.add('-heal', mon, mon.getHealth);
    },
    hurt(mon, percent, source, spare) {
      if (!(mon.hp > 0)) return;
      let amount = Math.max(1, Math.floor(mon.maxhp * percent / 100));
      if (spare || guarded(mon)) amount = Math.min(amount, mon.hp - 1);
      if (amount <= 0) return;
      const before = quiet;
      quiet = true;
      try {
        battle.directDamage(amount, mon, source || mon, {id: 'constellation', effectType: 'Status', name: 'Constellation'});
      } finally {
        quiet = before;
      }
    },
  };

  /** A drop or drain the boss is already at its limit for becomes a hit. */
  const spill = mon => {
    note(battle, `${mon.name} cannot be worn down further, so it takes a hit instead!`);
    api.hurt(mon, BOSS_SPILL, api.actor);
  };
  /** Whether a stat raise comes from another Pokemon's star: a chorus or "my whole team" effect, or a rule handed down the bench.
   *  A raid puts one player in each battle, so the bench is where a star stacks. */
  const gifted = mon => {
    const giver = api.giver || api.actor;
    return isRaid(battle) && !isBoss(mon) && !!giver && !isBoss(giver) && giver !== mon;
  };

  /** What the boss could not be given, the owner pays for: a drawback stays a drawback. It never knocks anyone out. */
  const toll = (owner, times) => {
    if (!owner || !(owner.hp > 1)) return;
    note(battle, `The boss cannot take its side of the bargain, so ${owner.name} pays in HP!`);
    api.hurt(owner, Math.min(BOSS_TOLL_MOST, BOSS_TOLL * times), owner, true);
  };

  /** `against` is the holder whose rule was turned on `actor`: in a raid "the foe" is them, not whichever raider is first. */
  const runOps = (ops, actor, times = 1, against = null) => {
    if (!actor) return;
    const mark = against && isFoe(actor, against) ? (against.isActive ? against : against.side.active[0]) : null;
    const foe = mark ? (mark.hp > 0 ? mark : null) : foeOf(actor);
    const before = api.actor, turned = api.against;
    api.actor = actor;
    api.against = mark;
    let owed = false;
    try {
      for (const op of ops) {
        if (favoursBoss(op, actor, foe)) owed = true;
        else OPS[op.op](api, op, actor, foe, times);
      }
      if (owed) toll(isBoss(actor) ? mark : actor, times);
    } finally {
      api.actor = before;
      api.against = turned;
    }
  };
  const runThen = (rule, actor, times = 1, against = null) => runOps(dataOf(rule.then), actor, times, against);
  /** The holder's rule, done by the Pokemon across from them. */
  const runTurned = (rule, holder, times = 1) => runThen(rule, foeOf(holder), times, holder);

  /** Chorus: the holder's Then for everyone it fights beside, those on the bench when they arrive. */
  const share = (holder, rule, chorus) => {
    const giving = api.giver;
    api.giver = holder;   // the ally runs the rule, but it is the holder's gift
    try { for (const ally of alliesOf(holder)) runThen(rule, ally); } finally { api.giver = giving; }
    if (chorus.both) runTurned(rule, holder);
    if (!inherits.some(entry => entry.chorus && entry.source === holder))
      inherits.push({side: holder.side, rule, left: 6, source: holder, chorus: true});
  };

  /** Ricochet: the rule waits for somebody to arrive. A boss never switches, so against one it comes back by itself. */
  const bounce = (holder, rule, plan) => {
    const foe = foeOf(holder);
    const lone = !!foe && isBoss(foe);
    if (lone) for (const wait of plan.every ? [2, 4] : [2]) echoes.push({holder, rule, dueTurn: battle.turn + wait, cost: 0, times: 1, every: false});
    if ((!lone || plan.on === 'both') && !bounces.some(entry => entry.holder === holder)) bounces.push({holder, rule, on: plan.on, every: !!plan.every});
  };

  /** `gone`: the holder's rule fires as it leaves or is knocked out. */
  const fire = (holder, rule, gone) => {
    const crown = rule.crown ? dataOf(rule.crown) : {limit: 1};
    const plan = rule.twist ? dataOf(rule.twist) : {self: true};
    const count = used.get(holder) || 0;
    if (count >= Math.max(crown.limit, plan.limit || 0) || fires >= STAR_MAX_FIRES) return;
    // Dragon's Due, inverted: the first firing is held back until the holder is below half HP
    if (crown.due && crown.due.below && !count && !gone && holder.hp * 2 >= holder.maxhp) {
      if (!waiting.has(holder)) note(battle, `${holder.name}'s constellation bides its time.`);
      waiting.set(holder, rule);
      return;
    }
    waiting.delete(holder);
    used.set(holder, count + 1);
    fires++;
    note(battle, `${holder.name}'s constellation lights up!`);
    if (count > 0 && crown.repeatCost) api.hurt(holder, crown.repeatCost);
    if (!gone && !(holder.hp > 0)) return;
    let scale = plan.ramp ? plan.ramp[Math.min(count, plan.ramp.length - 1)] : 1;
    if (plan.boost && boosted(holder, plan.boost)) scale *= plan.boost.times;
    const first = !count;
    const due = crown.due && (first || crown.due.all) ? crown.due.times : 1;
    const mine = !(crown.chorus && crown.chorus.notMe && first);
    if (crown.undying && first) {
      // fired between turns, "that turn" is already over: the protection runs through the next one
      const until = (resting ? battle.turn + 1 : battle.turn) + (crown.undying.turns || 1) - 1;
      for (const mon of crown.undying.team ? partyOf(holder) : [holder]) api.arm({mon, kind: 'guard', count: Infinity, until, cost: crown.undying.cost || 0});
    }
    const before = api.parting;
    const keeping = api.keeping;
    api.parting = gone ? holder : null;
    try {
      if (crown.sovereign && !gone) api.enthrone(holder, crown.sovereign);
      api.keeping = !!crown.sovereign && !crown.sovereign.deny;
      if (plan.cost) api.hurt(holder, plan.cost);
      if (crown.due && crown.due.cost && first) api.hurt(holder, crown.due.cost);
      if (plan.self && mine) runThen(rule, holder, (plan.times || 1) * scale * due);
      if (plan.twin && mine) runThen(rule, holder, plan.twin * scale * due);
      if (plan.foe) runTurned(rule, holder, plan.foe * due);
      if (plan.coin) {
        const heads = hooks.coin(battle);
        note(battle, `The coin shows ${heads ? 'heads' : 'tails'}.`);
        const face = plan.coin[heads ? 'heads' : 'tails'];
        if (face.cost) api.hurt(holder, face.cost);
        if (face.self && mine) runThen(rule, holder, face.self * due);
        if (face.foe) runTurned(rule, holder, face.foe * due);
      }
      if (crown.chorus && (first || crown.chorus.every)) share(holder, rule, crown.chorus);
      if (crown.forFoe && first) runTurned(rule, holder);
      if (plan.after) runOps(plan.after, holder, 1);
    } finally {
      api.parting = before;
      api.keeping = keeping;
    }
    if (crown.perpetual && first) {
      const {every, cost = 0, foe = false} = crown.perpetual;
      echoes.push({holder, rule, dueTurn: battle.turn + every, cost, times: 1, every: true, ran: 0, period: every, keep: true, foe});
    }
    if (plan.nextFoe) {
      const foe = foeOf(holder);
      if (foe && isBoss(foe)) runOps(plan.nextFoe, foe, 1, holder);   // it will never switch, so it takes it now
      else if (foe) api.awaitArrival(foe.side, plan.nextFoe, foe);
    }
    if (plan.always && !escorts.some(entry => entry.holder === holder)) escorts.push({holder, ops: plan.always});
    if (plan.bounce) bounce(holder, rule, plan.bounce);
    if (plan.next) api.awaitArrival(holder.side, plan.next, holder);
    if (plan.arrivals) api.standing(holder, plan.arrivals, 1);
    if (plan.linger) lingers.set(holder, {rule, linger: plan.linger});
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

  const boosted = (holder, boost) => {
    const share = mon => mon.hp / mon.maxhp;
    if (boost.when === 'below') return share(holder) < boost.at;
    if (boost.when === 'above') return share(holder) > boost.at;
    const foe = foeOf(holder);
    return !!foe && share(holder) < share(foe);
  };

  /** A rule's Then happening outside its When: it spends the battle's firings, not the rule's. */
  const again = (holder, rule, words, gone, sides = {self: true}) => {
    if (fires >= STAR_MAX_FIRES) return;
    fires++;
    note(battle, `${holder.name}'s constellation ${words}`);
    const before = api.parting;
    api.parting = gone ? holder : null;
    try {
      if (sides.self) runThen(rule, holder);
      if (sides.foe) runTurned(rule, holder);
      const chorus = rule.crown && dataOf(rule.crown).chorus;
      if (sides.self && chorus && chorus.every) share(holder, rule, chorus);
    } finally {
      api.parting = before;
    }
  };

  /** "As the battle begins", for a holder that is in: one on the bench does it the first time it arrives. */
  const open = holder => {
    const rule = rules.get(holder);
    if (!openers.has(holder) || !rule || !(holder.hp > 0) || !holder.isActive) return;
    openers.delete(holder);
    again(holder, rule, 'opens the battle!', false, {self: true, foe: !!dataOf(rule.twist).prelude.foe});
  };

  /** What rides on a Pokemon moving: a lingering rule, an opening still owed, and the things that end when it leaves. */
  const moved = (ev, only) => {
    for (const [holder, rule] of rules) {
      try {
        if (only && !only(holder)) continue;
        const prelude = rule.twist && dataOf(rule.twist).prelude;
        const linger = lingers.get(holder);
        if (ev.mon === holder && linger && linger.linger.on.includes(ev.type)) {
          if (!linger.linger.every) lingers.delete(holder);
          if (linger.linger.cost) api.hurt(holder, linger.linger.cost);
          if (holder.hp > 0) again(holder, rule, 'lingers!', ev.type === 'out');
        }
        if (ev.type === 'in' && ev.mon === holder) open(holder);
        if (ev.type === 'faint' && ev.mon === holder && prelude && prelude.faint) again(holder, rule, 'sounds once more!', true);
        if (ev.type === 'in' && prelude && prelude.arrivals && isFoe(holder, ev.mon) && holder.hp > 0 && holder.isActive)
          again(holder, rule, 'greets the newcomer!', false);
        if (ev.type === 'faint' && ev.mon === holder && rule.crown && dataOf(rule.crown).onFaint) again(holder, rule, 'refuses to go out!', true);
        const waits = ev.type === 'in' && bounces.find(entry => entry.holder === holder && (entry.on === 'both' || isFoe(holder, ev.mon)));
        if (waits && holder.hp > 0 && holder.isActive) {
          if (!waits.every) bounces.splice(bounces.indexOf(waits), 1);
          again(holder, rule, 'ricochets!');
        }
      } catch (err) { fault(err); }
    }
  };

  /** Whatever was only true while this Pokemon was in ends here. */
  const gone = mon => {
    for (let i = ticks.length - 1; i >= 0; i--) if (ticks[i].mon === mon && !ticks[i].follow) ticks.splice(i, 1);
    for (let i = wards.length - 1; i >= 0; i--) if (wards[i].holder === mon) wards.splice(i, 1);
    if (crits.has(mon) && !crits.get(mon).keep) crits.delete(mon);
    for (let i = arms.length - 1; i >= 0; i--) if (arms[i].mon === mon && arms[i].stay) arms.splice(i, 1);
    for (const list of [kept, keptSides]) for (let i = list.length - 1; i >= 0; i--) if (list[i].holder === mon) list.splice(i, 1);
    const held = lasting.get(mon);
    if (!held || !lasting.delete(mon)) return;
    if (held.weather && battle.field.weather === held.weather) battle.field.clearWeather();
    if (held.terrain && battle.field.terrain === held.terrain) battle.field.clearTerrain();
    if (held.room) battle.field.removePseudoWeather('trickroom');
    for (const {side, id} of held.sides || []) side.removeSideCondition(id);
  };

  const prickle = (hit, toucher) => {
    for (let i = arms.length - 1; i >= 0; i--) {
      const arm = arms[i];
      if (arm.kind !== 'thorns') continue;
      const victim = arm.on === 'me' && arm.mon === hit ? toucher : arm.on === 'them' && arm.mon === toucher ? hit : null;
      if (!victim || !(victim.hp > 0)) continue;
      note(battle, `${victim.name} is pricked by the thorns!`);
      api.hurt(victim, reprisal(victim, arm.pct), arm.mon);
      if (--arm.count <= 0) arms.splice(i, 1);
    }
  };

  /** What a waiting star does to a hit: the next move's extra weight, and the guard or edge on a weak point. */
  const strike = (user, target, move, damage) => {
    for (let i = arms.length - 1; i >= 0; i--) {
      const arm = arms[i];
      if (arm.kind === 'surge' && arm.mon === user) {
        if (arm.move !== move) {                        // a new move: it counts once, however many times it hits
          if (!(arm.count > 0)) { arms.splice(i, 1); continue; }
          arm.move = move;
          arm.count--;
        }
        damage *= arm.factor;
      } else if (arm.kind === 'hide' && arm.mon === (arm.on === 'taken' ? target : user) && user && isFoe(user, target)
        && !(target.volatiles.substitute && !move.infiltrates && !(move.flags && move.flags.bypasssub)) && target.runEffectiveness(move) > 0) {
        damage *= arm.factor;
        note(battle, arm.on === 'taken' ? `${target.name}'s star softens the blow!` : `${user.name}'s star drives the blow home!`);
        if (--arm.count <= 0) arms.splice(i, 1);
      }
    }
    return Math.max(1, Math.floor(damage));
  };

  const aimed = (user, move, accuracy) => {
    if (accuracy === true || !move || move.ohko) return accuracy;   // a sure one-hit knockout would decide a raid
    for (const arm of arms) {
      if (arm.kind !== 'aim' || arm.mon !== user) continue;
      if (arm.move !== move) {
        if (!(arm.count > 0)) continue;
        arm.move = move;
        arm.count--;
      }
      if (arm.on === 'sure') return true;
      accuracy = Math.floor(accuracy * 0.6);
    }
    return accuracy;
  };

  /** A hit that would knock out somebody a star is holding up. */
  const braced = (target, user, effect, damage) => {
    if (typeof damage !== 'number' || !target || !(target.hp > 0) || damage < target.hp) return damage;
    if (guarded(target)) return target.hp - 1;          // a guard for the turn holds against anything
    if (!effect || effect.effectType !== 'Move' || user === target) return damage;
    const at = arms.findIndex(arm => arm.kind === 'brace' && arm.mon === target);
    if (at >= 0) {
      const arm = arms[at];
      if (--arm.count <= 0) arms.splice(at, 1);
      note(battle, `${target.name} holds on!`);
      if (arm.heal) after.push(() => api.heal(target, arm.heal));
      return target.hp - 1;
    }
    const answer = arms.findIndex(arm => arm.kind === 'revenge' && arm.mon === target);
    if (answer >= 0 && user && isFoe(target, user)) {
      const [arm] = arms.splice(answer, 1);
      after.push(() => { note(battle, `${target.name}'s last trick catches ${user.name}!`); api.hurt(user, reprisal(user, arm.pct), target); });
    }
    return damage;
  };

  /** `only` narrows which holders may answer: a switch is heard by the one leaving at once, by everyone else once it is done. */
  const dispatch = (ev, only) => {
    // what ends when a Pokemon leaves ends however deep the chain that sent it away
    if (ev.type === 'out' || ev.type === 'faint') gone(ev.mon);
    if (depth >= STAR_MAX_DEPTH) return;
    depth++;
    try {
      // Whoever arrives now receives what earlier firings left waiting.
      if (ev.type === 'in' && ev.mon.hp > 0) {
        for (const entry of staying) {
          try { if (entry.mon === ev.mon) runOps([entry.op], ev.mon); } catch (err) { fault(err); }
        }
        // runs as another Pokemon's gift, so the raid limit counts it
        const given = (giver, run) => {
          const giving = api.giver;
          api.giver = giver;
          try { run(); } catch (err) { fault(err); } finally { api.giver = giving; }
        };
        for (const entry of escorts) {
          if (entry.holder !== ev.mon && entry.holder.side === ev.mon.side) given(entry.holder, () => runOps(entry.ops, ev.mon));
        }
        // A stat left as a parting gift lands before the hand-downs, so those only fill what the raid limit still allows. Anything
        // else left waiting (Relay's own extra, say) lands after them.
        const receive = parting => {
          for (const entry of pending.slice()) {
            if (entry.side !== ev.mon.side || entry.source === ev.mon || entry.parting !== parting) continue;
            pending.splice(pending.indexOf(entry), 1);
            try { runOps(entry.ops, ev.mon, entry.times); } catch (err) { fault(err); }
          }
        };
        receive(true);
        for (const entry of inherits) {
          if (entry.left > 0 && entry.side === ev.mon.side && entry.source !== ev.mon) {
            entry.left--;
            note(battle, `${ev.mon.name} inherits the star's effect!`);
            given(entry.source, () => runThen(entry.rule, ev.mon));   // the arrival runs the rule, but the gift is not its own
          }
        }
        receive(false);
        for (const entry of standing) {
          try { if (isFoe(entry.holder, ev.mon)) runOps(entry.ops, ev.mon, entry.times); } catch (err) { fault(err); }
        }
      }
      if (ev.type === 'in' || ev.type === 'out' || ev.type === 'faint') moved(ev, only);
      if (ev.type === 'hit') {
        ev.first = !struck.has(ev.mon);
        struck.add(ev.mon);
        if (ev.other && isFoe(ev.mon, ev.other)) {
          taken.set(ev.mon, (taken.get(ev.mon) || 0) + 1);
          dealt.set(ev.other, (dealt.get(ev.other) || 0) + 1);
        }
        ev.taken = taken.get(ev.mon) || 0;
        ev.dealt = dealt.get(ev.other) || 0;
        // thorns already waiting answer this touch before a rule it sets off can grow new ones
        if (ev.move && ev.move.contact && ev.other && isFoe(ev.mon, ev.other)) prickle(ev.mon, ev.other);
      }
      for (const [holder, rule] of rules) {
        try {
          if (only && !only(holder)) continue;
          const leaving = ev.mon === holder && (ev.type === 'faint' || ev.type === 'out');
          const present = leaving || (holder.hp > 0 && holder.isActive);
          if (present && matches(dataOf(rule.when), holder, ev)) fire(holder, rule, leaving);
        } catch (err) { fault(err); }
      }
      // and anything this very event's firing put on a Pokemon that is leaving goes with it
      if (ev.type === 'out' || ev.type === 'faint') gone(ev.mon);
    } finally {
      depth--;
    }
  };
  const safely = (ev, only) => { try { dispatch(ev, only); } catch (err) { fault(err); } };

  /** Handles the triggers noted during an action. They wait because the log says "critical hit" before the damage lands. */
  const drain = () => {
    for (const job of after.splice(0)) {
      try { job(); } catch (err) { fault(err); }
    }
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
  // thorns answer a touch whatever the rules wait for
  if ([...rules.values()].some(rule => dataOf(rule.then).some(op => op.op === 'thorns'))) listening.add('hit');
  if (listening.size) observe(battle, ev => { if (!quiet && listening.has(ev.type)) queue.push({ev, depth}); });

  const actions = battle.actions;
  if (actions && typeof actions.modifyDamage === 'function') {
    const rawModify = actions.modifyDamage;
    actions.modifyDamage = function (base, pokemon, target, move) {
      let damage = rawModify.apply(this, arguments);
      try {
        if (typeof damage === 'number' && damage > 0 && target) {
          // walls do not stack: however many players hold one, the strongest of each kind is what counts
          let less = 1, more = 1;
          for (const ward of wards) {
            if (battle.turn > ward.until || ward.category !== move.category || !ward.sides.includes(target.side)) continue;
            if (ward.factor < 1) less = Math.min(less, ward.factor);
            else more = Math.max(more, ward.factor);
          }
          if (less !== 1 || more !== 1) damage = Math.max(1, Math.floor(damage * less * more));
          if (arms.length) damage = strike(pokemon, target, move, damage);
        }
      } catch (err) { fault(err); }
      return damage;
    };
  }
  const rawRunEvent = battle.runEvent;
  if (typeof rawRunEvent === 'function') {
    battle.runEvent = function (eventid, target, source, effect) {
      const result = rawRunEvent.apply(this, arguments);
      try {
        if (eventid === 'ModifyCritRatio') {
          const edge = crits.get(target);
          return edge && typeof result === 'number' ? result + edge.by : result;
        }
        if (eventid === 'Accuracy') return arms.length ? aimed(source, effect, result) : result;
        if (eventid === 'Damage') return arms.length ? braced(target, source, effect, result) : result;
        if (eventid === 'TryBoost' && result) {
          if (protectedFrom(target, source)) for (const stat of Object.keys(result)) if (result[stat] < 0) delete result[stat];
          if (denied(target)) for (const stat of Object.keys(result)) if (result[stat] > 0) delete result[stat];
        }
      } catch (err) { fault(err); }
      return result;
    };
  }
  // a star's ice does not give way on the first try: the thaw is a one-in-five roll made by the freeze itself
  const rawChance = battle.randomChance;
  if (typeof rawChance === 'function') {
    battle.randomChance = function (numerator, denominator) {
      const state = this.effectState;
      if (this.effect && this.effect.id === 'frz' && state && state.starHold > 0) {
        state.starHold--;
        return false;
      }
      return rawChance.apply(this, arguments);
    };
  }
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
    for (const [holder, rule] of waiting) {
      try { if (holder.hp > 0 && holder.isActive && holder.hp * 2 < holder.maxhp) fire(holder, rule, false); } catch (err) { fault(err); }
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
      for (let i = arms.length - 1; i >= 0; i--) {
        try {
          const arm = arms[i];
          const over = arm.kind === 'guard' && arm.until <= battle.turn;
          if (over || !(arm.count > 0)) arms.splice(i, 1);
          if (over && arm.cost) api.hurt(arm.mon, arm.cost);
        } catch (err) { fault(err); }
      }
      resting = true;
      try { poll(); } catch (err) { fault(err); }
      for (const entry of ticks.slice()) {
        try {
          let mon = entry.mon;
          if (!(mon.hp > 0) || !mon.isActive) {
            const next = entry.follow && mon.side.active[0];
            if (!next || !(next.hp > 0)) continue;
            mon = entry.mon = next;
          }
          if (entry.needs && !mon.volatiles[entry.needs]) { ticks.splice(ticks.indexOf(entry), 1); continue; }
          if (entry.kind === 'heal') api.heal(mon, entry.pct);
          else if (entry.kind === 'hurt') api.hurt(mon, entry.pct, entry.into);
          else {
            api.hurt(mon, entry.pct, entry.into);
            if (entry.into && entry.into.hp > 0) api.heal(entry.into, entry.pct * mon.maxhp / entry.into.maxhp);
          }
        } catch (err) { fault(err); }
      }
      for (const echo of echoes.slice()) {
        try {
          const holder = echo.holder;
          // an every-turn echo ends when its holder leaves; a perpetual one waits for it to come back
          if (!(holder.hp > 0) || !holder.isActive) { if (echo.every && !(echo.keep && holder.hp > 0)) echoes.splice(echoes.indexOf(echo), 1); continue; }
          if (battle.turn < echo.dueTurn || fires >= STAR_MAX_FIRES) continue;
          if (echo.cost) api.hurt(holder, echo.cost);
          if (holder.hp > 0) {
            fires++;
            note(battle, `${holder.name}'s constellation echoes!`);
            runThen(echo.rule, holder, echo.times);
            if (echo.foe) runTurned(echo.rule, holder);
            const chorus = echo.rule.crown && dataOf(echo.rule.crown).chorus;
            if (chorus && chorus.every) share(holder, echo.rule, chorus);
          }
          if (echo.every && ++echo.ran < STAR_MAX_EVERY) echo.dueTurn = battle.turn + (echo.period || 1);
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
      resting = false;
      return result;
    };
  }

  // The battle beginning: the first turn is announced and nobody has moved. Rules are usually applied just after that, so it is
  // said here when it has passed already, and waited for when a team preview is still in the way.
  const begin = () => {
    if (started || !(battle.turn >= 1)) return;
    started = true;
    safely({type: 'start', mon: null});
    for (const [holder, rule] of rules) {
      const prelude = rule.twist && dataOf(rule.twist).prelude;
      if (!prelude || !prelude.start) continue;
      openers.add(holder);
      try { open(holder); } catch (err) { fault(err); }
    }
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
