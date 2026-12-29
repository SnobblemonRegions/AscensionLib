'use strict';
// The six constellation bosses' own fights (docs/FAKEMON-FIGHTS.md): a rule each that is always on, a change at half health and a last stand.
//
// Sent by the server for the one marked wild Pokemon, as the effect fight_<species>; a caught one never has it. Installed by CobbleRaids' extension
// loader beside ascension-fx, which require()s it and calls apply() before its own boss hide, so what arrives in damage() here is final.
//
// Two bounds hold for all six: no hit carries it past a stage before that stage has begun (stages begin at the end of a turn), and nothing heals it
// back over the stage it is in, or by more than a twentieth at a time. Every hook fails open: a rule that throws does nothing that once, and the battle goes on.
//
// Lines for the server (BossFights.java), never drawn as text:
//   |-bossmeter|<kind>|<value>|<max>|<label>      the bar over the battle
//   |-bossstage|<species>|half or last            its form changes
//   |-bossstage|rimewyrm|burst                     it comes back into sight
//   |-bossstage|<species>|yield                    a Calling is won: it can be caught
//
// Marked with 2 instead of 1 it is a Calling: no last stand, and it is worn down to its last health but never knocked out.

const HALF = 0.5, LAST = 0.25;
const MOST_HEALED = 0.05;     // of its health at a time: a drain is worth far more to something that takes a third of every hit
const PREFIX = 'fight_';
/** Every so many turns it uses its own move, which the AI would pass over for whatever hits hardest. Orrowl and Chronubis keep theirs for their rules. */
const OWN_EVERY = 4, OWN = {rimewyrm: 'auroracollapse', anvilox: 'hammerfall', pharolume: 'lastbeacon', mycelune: 'midnightbloom'};

const RIDDLES = {
  Normal: 'I am plain, and most of what you meet is like me.', Fire: 'I eat the wood and die in the rain.', Water: 'I have a bed but never sleep, a mouth but never speak.',
  Electric: 'I am seen before I am heard, and gone before both.', Grass: 'I drink with my feet and eat the light.', Ice: 'Hold me and I weep until I am gone.',
  Fighting: 'I speak with two hands and never say a word.', Poison: 'A drop of me in the cup, and the feast is over.', Ground: 'All walk on me, and all lie under me at last.',
  Flying: 'I have no hands, yet I carry leaves and close doors.', Psychic: 'I move the stone and never touch it.', Bug: 'I wear my bones outside, and I will outnumber you.',
  Rock: 'I was a mountain. One day I will be sand.', Ghost: 'I pass the wall and leave the candle shaking.', Dragon: 'Kings put me on their banners, and hoped never to meet me.',
  Dark: 'The more of me there is, the less you see.', Steel: 'Fire made me hard, and water makes me red.', Fairy: 'Never take my gift, and never tell me your name.',
};
const SPORE_CLEARERS = new Set(['rapidspin', 'mortalspin', 'defog', 'tidyup']);

/** What the rules share: the battle, the boss, its opponent and the small verbs. */
function fight(battle, boss, note) {
  const f = {
    battle, boss, stage: 'full', skip: null,
    say: text => note(battle, text),
    meter: (kind, value, max, label) => battle.add('-bossmeter', kind, Math.max(0, value), max, label),
    foe: () => boss.side.foe && boss.side.foe.active.find(mon => mon && !mon.fainted && mon.hp > 0) || null,
    party: () => boss.side.foe.pokemon.filter(mon => !mon.fainted && mon.hp > 0),
    /** Takes a share of the foe's health, by no move. */
    hurt: (mon, share) => { if (mon && mon.hp > 0) battle.directDamage(Math.max(1, Math.floor(mon.maxhp * share)), mon, boss); },
    boost: (stats, name) => battle.boost(stats, boss, boss, {id: 'ascensionfight', name, fullname: name, effectType: 'Status'}, false, true),
    /** The boss loses its next turn. */
    rest: why => { f.skip = {turn: battle.turn + 1, why}; },
  };
  return f;
}

const strong = (hit, move) => hit.typeMod > 0 || hit.crit || move.basePower >= 100;

const FIGHTS = {
  // Each planet is a shield; at half health the rings spin up; the last stand is Grand Alignment.
  orrowl(f) {
    let planets = 3, next = 0;
    const show = () => next ? f.meter('align', Math.max(1, 3 - Math.max(0, next - f.battle.turn)), 3, 'The planets are lining up') : f.meter('planets', planets, 3, planets ? `${planets} ${planets === 1 ? 'planet shields' : 'planets shield'} it` : 'No planets left');
    return {
      start() { f.say('Three planets shield Orrowl. Super effective, critical or very powerful hits break one.'); show(); },
      taking: () => Math.pow(0.8, planets),
      hit(hit, move) {
        if (!planets || !strong(hit, move)) return;
        planets--;
        f.say(planets ? 'A planet shatters!' : 'The last planet shatters! Orrowl is open.');
        show();
      },
      half() { planets = Math.min(3, planets + 2); f.say('The rings spin up, and planets swing back into place!'); f.boost({spe: 1}, 'Spinning Rings'); show(); },
      last() { next = f.battle.turn + 1; planets = 0; f.say('The star map lights up. The planets leave its side and start lining up!'); show(); },
      lock: () => next && f.battle.turn === next ? 'grandalignment' : null,
      turnEnd() { if (next && f.battle.turn >= next + 1) next = f.battle.turn + 2; if (next && f.boss.boosts.spa > 2) f.boss.setBoost({spa: 2}); if (next) show(); },
    };
  },

  // Ice armor that Fire and Fighting crack; at half health it dives and bursts out; in the last stand every turn is colder.
  rimewyrm(f) {
    let armor = 3, dive = 0, cold = 0, braced = false;
    const show = () => cold ? f.meter('cold', cold, 5, `The cold bites deeper: ${2 + 2 * cold}% each turn`)
      : f.meter('armor', armor, 3, armor ? 'Ice armor' : 'The armor is gone');
    return {
      start() { f.say('Rimewyrm is coiled in ice armor. Fire and Fighting moves crack it.'); show(); },
      taking: () => 1 - 0.15 * armor,
      hit(hit, move) {
        if (!armor || (move.type !== 'Fire' && move.type !== 'Fighting')) return;
        armor--;
        f.say(armor ? 'The ice armor cracks!' : 'The last of the ice armor falls away!');
        show();
      },
      half() {
        armor = 0;
        dive = f.battle.turn + 1;
        f.say('Rimewyrm sheds its armor and dives under the lake! It will burst out at the end of next turn. Protect against it.');
        f.rest('Something moves under the ice...');
        show();
      },
      hidden: () => f.battle.turn === dive,
      foeMoved(move, mon) { if (f.battle.turn === dive && move.stallingMove && mon.moveThisTurnResult !== false) braced = true; },
      last() { cold = 1; f.say('The lights turn red. Every turn will be colder. Ice types do not feel it.'); show(); },
      turnEnd() {
        const foe = f.foe();
        if (dive && f.battle.turn === dive) {
          dive = 0;
          f.battle.add('-bossstage', 'rimewyrm', 'burst');
          f.say(braced ? 'Rimewyrm bursts through the ice, but the blow is held off!' : 'Rimewyrm bursts through the ice!');
          if (!braced) f.hurt(foe, 0.25);
          braced = false;
        }
        if (!cold) return;
        if (foe && !foe.hasType('Ice')) f.hurt(foe, 0.02 + 0.02 * cold);
        cold = Math.min(5, cold + 1);
        show();
      },
    };
  },

  // Heat that climbs, water that cools it into steam, and a furnace door that opens at 30%.
  anvilox(f) {
    let heat = 0, steam = 0, open = false;
    const show = () => f.meter('heat', heat, 6, `Heat: +${heat * 8}% damage` + (open ? ', furnace open' : ''));
    return {
      lastAt: 0.3,
      start() { f.say('Anvilox heats up every turn, and hits harder for it. Water moves cool it down.'); show(); },
      dealing: () => (1 + 0.08 * heat) * (open ? 1.3 : 1),
      taking: () => open ? 1.3 : 1,
      hit(hit, move) {
        if (move.type !== 'Water') return;
        heat = Math.max(0, heat - 2);
        steam = f.battle.turn + 1;
        f.say('The water cools Anvilox! Steam hides it until the end of next turn.');
        show();
      },
      evade: () => f.battle.turn <= steam && steam ? 0.7 : 1,
      last() { open = true; f.say('The furnace door swings open! Both of you will hit harder.'); show(); },
      turnEnd() { if (heat < 6) { heat++; show(); } },
    };
  },

  // A lamp that goes round the player's team; a drowned crew that takes its hits at half health; then darkness.
  pharolume(f) {
    let order = [], at = 0, lit = null, crew = 0, until = 0, dark = false;
    const show = () => crew ? f.meter('crew', crew, 3, `${crew} drowned ${crew === 1 ? 'sailor' : 'sailors'}`)
      : dark ? f.meter('dark', 0, 1, 'The lamp is out') : f.meter('lamp', lit ? 1 : 0, 1, lit ? `The lamp is on ${lit.name}` : 'The lamp is on the open sea');
    /** The next place after this one with somebody living in it, or the open sea after the last. Places are the team's as it stood at the start: a switch reorders the side's own list. */
    const after = from => {
      for (let i = from >= order.length ? 0 : from + 1; i < order.length; i++) if (!order[i].fainted && order[i].hp > 0) return i;
      return order.length;
    };
    const turn = () => {
      at = after(at);
      lit = order[at] || null;
      const next = order[after(at)];
      f.say(`The lamp turns to ${lit ? lit.name : 'the open sea'}. Next: ${next ? next.name : 'the open sea'}.`);
      show();
    };
    return {
      start() { f.say('Whoever stands in the light of the lamp takes half again as much damage. Switch out of it.'); order = [...f.boss.side.foe.pokemon]; at = order.length - 1; turn(); },
      dealing: foe => !dark && lit === foe ? 1.5 : 1,
      shield: () => crew > 0,
      hit(hit, move) {
        if (!crew) return;
        crew = Math.max(0, crew - (strong(hit, move) ? 2 : 1));
        f.say(crew ? 'A sailor goes down with the blow!' : 'The last sailor sinks. Pharolume surfaces!');
        show();
      },
      half() {
        crew = 3;
        until = f.battle.turn + 4;
        f.say('Pharolume sinks, and three drowned sailors fight for it! Each hit sends one down, a strong one sends two.');
        show();
      },
      last() { dark = true; lit = null; crew = 0; f.say('The lamp goes out. By soul light, both sides miss more often.'); show(); },
      evade: () => dark ? 0.85 : 1,
      aim: () => dark ? 0.85 : 1,
      turnEnd() {
        if (crew) {
          if (f.battle.turn > until - 4) { f.say('The sailors swing their lanterns!'); f.hurt(f.foe(), 0.03 * crew); }
          if (f.battle.turn >= until) { crew = 0; f.say('The sailors sink back into the dark. Pharolume surfaces!'); show(); }
        }
        if (!dark) turn();
      },
    };
  },

  // Spores that bloom when five have gathered; a cocoon at half health; wings that hypnotize.
  mycelune(f) {
    let spores = 0, moon = 0;
    const show = () => f.meter('spores', spores, 5, spores >= 4 ? 'The spores are about to bloom!' : 'Spores in the air');
    return {
      start() { f.say('Spores gather every turn. Fire, Flying and wind moves clear them before they bloom.'); show(); },
      foeMoved(move, mon) {
        if (!spores || mon.moveThisTurnResult === false) return;
        if (move.type !== 'Fire' && move.type !== 'Flying' && !(move.flags && move.flags.wind) && !SPORE_CLEARERS.has(move.id)) return;
        spores = 0;
        f.say('The spores are swept away!');
        show();
      },
      taking: () => f.skip && f.battle.turn === f.skip.turn ? 0.5 : 1,
      half() { f.rest('Mycelune is wrapped in its cocoon.'); f.boss.cureStatus(); f.say('Mycelune folds into a cocoon. It will not move next turn, and hits on it are softened.'); },
      last() { moon = f.battle.turn + 1; f.say('The moon rises, and its wings begin to turn. Whoever watches too long falls asleep. Switching breaks the spell.'); },
      turnEnd() {
        const foe = f.foe();
        if (++spores >= 5) {
          spores = 0;
          f.say('The spores bloom!');
          f.hurt(foe, 0.25);
          if (f.boss.hp > 0 && f.boss.heal(Math.floor(f.boss.maxhp * 0.05))) f.battle.add('-heal', f.boss, f.boss.getHealth, '[silent]');
        }
        show();
        if (moon && f.battle.turn >= moon && foe && foe.hp > 0) {
          moon = f.battle.turn + 3;
          if (!foe.status && foe.addVolatile('yawn', f.boss)) f.say(`${foe.name} cannot look away from the wings...`);
        }
      },
    };
  },

  // A sand timer that flips the glass; a riddle at half health; double time in the last stand.
  chronubis(f) {
    const FULL = 5, BACK = 3, REGAIN = 0.08;
    let sand = FULL, riddle = null, asked = 0, fast = false, twice = 0;
    const show = () => f.meter('sand', sand, FULL, fast ? 'The sand runs double' : 'Sand in the glass');
    const ask = () => {
      const types = [...new Set(f.party().flatMap(mon => mon.moveSlots.filter(slot => slot.pp > 0).map(slot => f.battle.dex.moves.get(slot.id).type)))].filter(type => RIDDLES[type]);
      if (!types.length) return;
      riddle = f.battle.sample(types);
      asked = f.battle.turn + 1;
      f.say('Chronubis asks a riddle. Answer with a move of the right type within two turns:');
      f.say(`"${RIDDLES[riddle]} What am I?"`);
    };
    return {
      start() {
        f.battle.glassLimit = (mon, hp) => mon === f.boss ? Math.min(hp, mon.hp + Math.floor(mon.maxhp * REGAIN), f.top()) : hp;
        f.say('When the sand runs out the glass flips, and both sides go back to the health they had three turns ago.');
        show();
      },
      taking: () => f.skip && f.battle.turn === f.skip.turn ? 1.3 : 1,
      half: ask,
      foeMoved(move) {
        if (!riddle || f.battle.turn < asked || move.type !== riddle) return;
        f.say(`"${riddle}." The answer is right! Chronubis is stunned.`);
        riddle = null;
        f.skip = {turn: f.battle.queue.willMove(f.boss) ? f.battle.turn : f.battle.turn + 1, why: 'Chronubis is stunned by the answer!'};
      },
      last() { fast = true; f.say('Time runs double! Chronubis moves twice, and the sand falls twice as fast.'); show(); },
      dealing: () => twice === f.battle.turn ? 0.5 : 1,
      bossMoved(move) {
        if (!fast || twice === f.battle.turn || !f.foe()) return;
        twice = f.battle.turn;
        const slot = f.battle.sample(f.boss.moveSlots.filter(s => f.battle.dex.moves.get(s.id).category !== 'Status'));
        if (!slot) return;
        f.say('Time stutters, and Chronubis moves again!');
        f.battle.actions.runMove(slot.id, f.boss, 0, null, null, true);
      },
      turnEnd() {
        if (riddle && f.battle.turn > asked) { f.say(`No answer. It was ${riddle}.`); riddle = null; }
        sand -= fast ? 2 : 1;
        if (sand <= 0) {
          sand = FULL;
          f.say('The sand has run out!');
          if (f.boss.hp > 0) f.battle.actions.useMove('turntheglass', f.boss, f.boss);
        }
        show();
      },
    };
  },
};
const IDS = Object.keys(FIGHTS).map(name => PREFIX + name);

/** Hangs the fight of every marked boss on its battle. */
function apply(battle, byUuid, note) {
  for (const side of battle.sides) for (const boss of side ? side.pokemon : []) {
    const mark = (byUuid.get(boss.uuid) || []).find(fx => IDS.includes(fx.i));
    if (mark) hang(battle, boss, mark.i.slice(PREFIX.length), note, mark.p === 2);
  }
}

function hang(battle, boss, name, note, calling) {
  const f = fight(battle, boss, note), rule = FIGHTS[name](f);
  const lastAt = calling ? 1 / boss.maxhp : rule.lastAt || LAST;
  const share = part => Math.floor(boss.maxhp * part);
  const safely = (fn, otherwise) => { try { return fn(); } catch (err) { console.log(`[AscensionLib] ${name}'s fight: ${(err && err.stack) || err}`); return otherwise; } };
  /** The health the stage it is in ends at, and the most it can be healed to. */
  const floor = () => f.stage === 'full' ? share(HALF) : f.stage === 'half' ? Math.max(1, share(lastAt)) : calling ? 1 : 0;
  let crossed = false;                                           // it reached the end of its stage this turn: nothing lifts it back over before the next begins
  f.top = () => crossed ? floor() : f.stage === 'full' ? boss.maxhp : f.stage === 'half' ? share(HALF) : share(lastAt);
  const isBoss = mon => mon === boss, against = (source, target) => !!source && source !== boss && target === boss;

  const rawDamage = boss.damage, rawHeal = boss.heal;
  boss.damage = function (d, source, effect) {
    if (this.hp > 0 && d > 0) {
      const byMove = !!effect && effect.effectType === 'Move' && source !== this;
      if (byMove && rule.shield && safely(rule.shield, false)) return 0;
      d = Math.min(d, this.hp - floor());
      if (d <= 0) return 0;
    }
    const dealt = rawDamage.call(this, d, source, effect);
    if (floor() > 0 && this.hp <= floor()) crossed = true;
    return dealt;
  };
  boss.heal = function (d, source, effect) {
    const room = f.top() - this.hp;
    return room <= 0 ? false : rawHeal.call(this, Math.min(d, room, share(MOST_HEALED)), source, effect);
  };

  const on = (event, ...rest) => battle.onEvent(event, battle.format, ...rest);
  on('ModifyDamage', function (damage, source, target) {
    const times = isBoss(source) && rule.dealing ? safely(() => rule.dealing(target), 1) : against(source, target) && rule.taking ? safely(rule.taking, 1) : 1;
    if (times !== 1) return this.chainModify(times);
  });
  on('Accuracy', function (accuracy, target, source) {
    if (typeof accuracy !== 'number') return;
    const times = against(source, target) && rule.evade ? safely(rule.evade, 1) : isBoss(source) && target !== boss && rule.aim ? safely(rule.aim, 1) : 1;
    if (times !== 1) return accuracy * times;
  });
  if (rule.hidden) on('Invulnerability', (target, source) => { if (against(source, target) && safely(rule.hidden, false)) return false; });
  const own = OWN[name] && boss.moveSlots.some(slot => slot.id === OWN[name]) ? OWN[name] : null;
  if (rule.lock || own) on('LockMove', mon => {
    const move = isBoss(mon) && f.foe() && (rule.lock ? safely(rule.lock, null) : battle.turn % OWN_EVERY === 0 && own);
    if (!move) return;
    boss.lastMoveTargetLoc = boss.getLocOf(f.foe());              // a locked move aims where the last one did, which may have been itself
    return move;
  });
  on('BeforeMove', mon => {
    if (!isBoss(mon) || !f.skip || f.skip.turn !== battle.turn) return;
    f.say(f.skip.why);
    return false;
  });
  let used = '';
  if (rule.hit) on('DamagingHit', (damage, target, source, move) => {
    if (!against(source, target) || !move || move.category === 'Status') return;
    const key = `${battle.turn}:${source.uuid}:${source.activeMoveActions}`;
    if (key === used) return;                                    // a move of many hits counts once
    used = key;
    safely(() => rule.hit(target.getMoveHitData(move), move));
  });
  on('AfterMove', (source, target, move) => {
    if (!source || !move || battle.ended) return;
    if (isBoss(source)) { if (rule.bossMoved && boss.hp > 0) safely(() => rule.bossMoved(move)); } else if (rule.foeMoved) safely(() => rule.foeMoved(move, source));
  });
  // order 100: after poison, weather and the like
  on('Residual', {order: 100}, () => {
    if (boss.hp <= 0 || boss.fainted) return;
    const reached = crossed || floor() > 0 && boss.hp <= floor();
    if (rule.turnEnd) safely(rule.turnEnd);
    if (!reached || boss.hp <= 0) return;
    f.stage = f.stage === 'full' ? 'half' : 'last';
    crossed = false;
    if (calling && f.stage === 'last') {
      f.say(`${boss.name} bows its head. Throw a Poké Ball.`);
      battle.add('-bossstage', name, 'yield');
      return;
    }
    battle.add('-bossstage', name, f.stage);
    if (rule[f.stage]) safely(rule[f.stage]);
  });
  safely(rule.start);
}

/**
 * Turn the Glass needs to know everyone's health three turns ago. Kept for any battle someone brings the move to, a caught Chronubis's own included.
 */
function remember(Battle) {
  const oldTurn = Battle.prototype.nextTurn;
  Battle.prototype.nextTurn = function () {
    const result = oldTurn.apply(this, arguments);
    try {
      const everyone = this.sides.filter(Boolean).flatMap(side => side.pokemon);
      if (this.glass || this.glassLimit || everyone.some(mon => mon.moveSlots.some(slot => slot.id === 'turntheglass'))) {
        (this.glass = this.glass || []).push({turn: this.turn, hp: Object.fromEntries(everyone.map(mon => [mon.uuid, mon.hp]))});
        if (this.glass.length > 8) this.glass.shift();
      }
    } catch (err) { /* the move only fails */ }
    return result;
  };
}

module.exports = {apply, remember, IDS, RIDDLES};
