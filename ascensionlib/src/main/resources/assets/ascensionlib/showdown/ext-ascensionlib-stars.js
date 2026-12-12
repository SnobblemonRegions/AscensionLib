'use strict';
// Stars in battle (Season Design Bible, "Stars: sockets, meteors and corruption"): the crafted stars in a prestiged Pokemon's constellation sockets
// make one rule, "When <trigger>, <effect>, <twist>, <crown>". The payload carries one effect per working star, as star_<id> (or
// star_<id>_<warped|inverted|ascended> after a corruption). A rule needs a When and a Then; Twist and Crown only add to it. Without a Crown a
// rule fires once per battle.
//
// What each star does is DATA, generated from design/star-catalog.json by tools/build_stars.py; this file is the engine that reads it:
//   When  {on: [event], who: me|ally|foe|any, at?, turn?, every?, move?}
//   Then  [{op, to?, ...}]
//   Twist {self, inherit?, foeInherits?, echoes?: [{in, cost?}], every?}
//   Crown {limit, repeatCost?, forFoe?}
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
const ACTION_EVENTS = new Set(['ko', 'faint', 'in', 'out', 'low', 'turn_end']);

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

function matches(when, holder, ev) {
  if (!when.on.includes(ev.type) || !WHO[when.who](holder, ev.mon)) return false;
  if (when.at !== undefined && ev.threshold !== when.at) return false;
  if (when.turn !== undefined && ev.turn !== when.turn) return false;
  if (when.every !== undefined && !(ev.turn % when.every === 0)) return false;
  for (const [field, wanted] of Object.entries(when.move || {})) if (!ev.move || ev.move[field] !== wanted) return false;
  return true;
}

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
    case '-start': return mon && String(second) === 'confusion' ? [{type: 'confused', mon}] : [];
    // the simulator also logs a change of 0 when a stat is already at its limit
    case '-boost': return mon && Number(parts[3]) !== 0 ? [{type: 'raised', mon, stat: String(second)}] : [];
    case '-unboost': return mon && Number(parts[3]) !== 0 ? [{type: 'lowered', mon, stat: String(second)}] : [];
    case '-setboost': return mon && Number(parts[3]) > 0 ? [{type: 'raised', mon, stat: String(second)}] : [];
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

const targets = (to, actor, foe) => {
  if (to === 'foe') return foe ? [foe] : [];
  if (to === 'allies') return alliesOf(actor);
  if (to === 'team') return [actor, ...alliesOf(actor)];
  return [actor];
};

const OPS = {
  weather: (api, op, actor) => {
    const field = api.battle.field;
    if (!op.whileIn) { field.setWeather(op.id, actor); return; }
    if (field.setWeather(op.id, actor) || field.weather === op.id) {
      field.weatherState.duration = 0;   // no countdown: it lasts until the holder leaves
      api.lasting.set(actor, op.id);
    }
  },
  clearWeather: api => { api.battle.field.clearWeather(); },
  stage: (api, op, actor, foe) => { for (const mon of targets(op.to, actor, foe)) api.stage(mon, op.stat, op.by); },
  clearBoosts: (api, op, actor, foe) => {
    const which = op.only === 'drops' ? stage => stage < 0 : op.only === 'raises' ? stage => stage > 0 : () => true;
    for (const mon of targets(op.to, actor, foe)) api.clear(mon, which);
  },
  flipBoosts: (api, op, actor, foe) => { for (const mon of targets(op.to, actor, foe)) api.flip(mon); },
  heal: (api, op, actor, foe) => { for (const mon of targets(op.to, actor, foe)) api.heal(mon, op.pct); },
  hurt: (api, op, actor, foe) => { for (const mon of targets(op.to, actor, foe)) api.hurt(mon, op.pct, actor); },
  status: (api, op, actor, foe) => {
    for (const mon of targets(op.to, actor, foe)) {
      if (isBoss(mon) && HARD_STATUSES.has(op.id)) api.note(`${mon.name} is too mighty for that!`);
      else mon.trySetStatus(op.id, actor);
    }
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
  const echoes = [];             // {holder, rule, dueTurn, cost, every}
  const lasting = new Map();     // holder -> weather that lasts while it stays in
  const queue = [];              // {ev, depth}: triggers read from the log, handled after the action that wrote them

  const api = {
    battle, lasting,
    note: text => note(battle, text),
    stage(mon, stat, delta) {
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

  const runThen = (rule, actor) => {
    if (!actor || !(actor.hp > 0)) return;
    const foe = foeOf(actor);
    for (const op of dataOf(rule.then)) OPS[op.op](api, op, actor, foe);
  };

  const fire = (holder, rule) => {
    const crown = rule.crown ? dataOf(rule.crown) : {limit: 1};
    const count = used.get(holder) || 0;
    if (count >= crown.limit || fires >= STAR_MAX_FIRES) return;
    used.set(holder, count + 1);
    fires++;
    note(battle, `${holder.name}'s constellation lights up!`);
    if (count > 0 && crown.repeatCost) api.hurt(holder, crown.repeatCost);
    if (!(holder.hp > 0)) return;
    const plan = rule.twist ? dataOf(rule.twist) : {self: true};
    if (plan.self) runThen(rule, holder);
    if (crown.forFoe && count === 0) runThen(rule, foeOf(holder));
    if (plan.inherit) {
      inherits.push({side: holder.side, rule, left: plan.inherit, source: holder});
      if (plan.foeInherits) {
        const foe = foeOf(holder);
        if (foe) inherits.push({side: foe.side, rule, left: 1, source: holder});
      }
    }
    for (const echo of plan.echoes || []) echoes.push({holder, rule, dueTurn: battle.turn + echo.in, cost: echo.cost || 0, every: false});
    if (plan.every) echoes.push({holder, rule, dueTurn: battle.turn + 1, cost: 0, every: true, ran: 0});
  };

  const dispatch = ev => {
    if (depth >= STAR_MAX_DEPTH) return;
    depth++;
    try {
      // A teammate arriving later inherits what an earlier firing left for their side.
      if (ev.type === 'in') {
        for (const entry of inherits) {
          if (entry.left > 0 && entry.side === ev.mon.side && entry.source !== ev.mon && ev.mon.hp > 0) {
            entry.left--;
            note(battle, `${ev.mon.name} inherits the star's effect!`);
            try { runThen(entry.rule, ev.mon); } catch (err) { fault(err); }
          }
        }
      }
      for (const [holder, rule] of rules) {
        try {
          const alive = holder.hp > 0 && (holder.isActive || (ev.type === 'out' && ev.mon === holder));
          if (alive && matches(dataOf(rule.when), holder, ev)) fire(holder, rule);
        } catch (err) { fault(err); }
      }
      // Weather that only lasts while its holder is in ends when the holder leaves or faints.
      if (ev.type === 'out' || ev.type === 'faint') {
        const weather = lasting.get(ev.mon);
        if (weather && lasting.delete(ev.mon) && battle.field.weather === weather) battle.field.clearWeather();
      }
    } finally {
      depth--;
    }
  };
  const safely = ev => { try { dispatch(ev); } catch (err) { fault(err); } };

  /** Handles the triggers noted during an action. They wait because the log says "critical hit" before the damage lands. */
  const drain = () => {
    for (let handled = 0; queue.length && handled < STAR_MAX_QUEUE; handled++) {
      const entry = queue.shift();
      depth = entry.depth;
      safely(entry.ev);
    }
    queue.length = 0;
    depth = 0;
  };

  // ---- the events ----
  const listening = new Set();
  for (const rule of rules.values()) for (const type of dataOf(rule.when).on) if (!ACTION_EVENTS.has(type)) listening.add(type);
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
      if (leaving) safely({type: 'out', mon: leaving});
      const result = rawSwitchIn.apply(this, arguments);
      try { if (result && pokemon.isActive && battle.turn > 0) dispatch({type: 'in', mon: pokemon}); } catch (err) { fault(err); }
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
  const thresholds = [...new Set([...rules.values()].map(rule => dataOf(rule.when).at).filter(at => at !== undefined))];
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
          if (holder.hp > 0) { fires++; note(battle, `${holder.name}'s constellation echoes!`); runThen(echo.rule, holder); }
          if (echo.every && ++echo.ran < STAR_MAX_EVERY) echo.dueTurn = battle.turn + 1;
          else echoes.splice(echoes.indexOf(echo), 1);
        } catch (err) { fault(err); }
      }
      safely({type: 'turn_end', mon: null, turn: battle.turn});
      return result;
    };
  }
}

module.exports = {STARS, STAR_IDS, starParts, apply, observe, matches, faults};
