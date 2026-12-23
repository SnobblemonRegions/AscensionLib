# Fights with the six Charter legendaries

Each boss has one rule of its own, a change at half health and a last stand. The rules run in the
simulator (`showdown/ext-ascensionlib-bosses.js`); the server only marks the boss, shows the bar and
changes its form (`battle/BossFights.java`). Only a wild Pokémon the server marked gets them, never a caught one.

| Boss | Rule | Half health | Last stand (25%; Anvilox 30%) |
|---|---|---|---|
| Orrowl | 3 planets, each cuts damage by 20%. A super effective, critical or 100+ power hit breaks one | 2 more planets, faster | Its planets stop shielding it and line up: Grand Alignment every third turn |
| Rimewyrm | 3 layers of ice armor, 15% each. Fire and Fighting crack them | Dives, cannot be hit for a turn, bursts out for 25% unless you protected | Cold takes 4% a turn, rising to 12% (not Ice types) |
| Anvilox | Heat rises each turn, +8% damage each, up to 6. Water cools it by 2 but makes steam | none | Furnace open: 1.3x damage both ways |
| Pharolume | The lamp goes round your team and the open sea. Whoever is lit takes 1.5x | 3 drowned sailors take the hits, for up to 4 turns | Lamp out: both sides miss more |
| Mycelune | Spores gather for 5 turns, then bloom for 25%. Fire, Flying and wind moves clear them | Cocoon for a turn, then its moonlit form | Makes you drowsy every 3 turns |
| Chronubis | Sand runs for 5 turns, then health goes back to what it was 3 turns ago (the boss regains 8% at most) | A riddle: use the right type within two turns to stun it | Sand runs double, and it moves twice |

- No hit skips a stage. The boss heals 5% at most at a time: with full drain healing Mycelune won most fights.
- Except Orrowl and Chronubis, whose rules use theirs, a boss uses its signature move every fourth turn.
- Lines the server reads: `-bossmeter|kind|value|max|label` and `-bossstage|species|half, last or burst`.

## Checks

    node validation/showdown/boss_fights_test.js --showdown-dir <server>/showdown --moves-dir <signature moves>

Simulated level 100 teams that ignore every rule win in 11 to 15 turns, losing 2 to 5 Pokémon.
By hand: `/ascendtestboss <player> set <boss>`, then `fight` (needs `-Dascensionlib.testResearch=true`).

A Calling is the same fight with no last stand. Getting there and what it pays: `LEGENDS-TRACK.md`.
