# Gym League and The Arena

Status: design and first test. Nothing is built in the mod yet.

## Decided (owner, 2026-12-26)
- A separate world for The Arena, with its own hub.
- A drafted team of five lent Pokemon plus one Ace of the player's own.
- The hub menu is the stadium island (`pictures/1-look-A-stadium-island.png`).

## Proposed, not decided
- A gym is set up once a week and its owner must beat it before it opens.
- A run is eight player gyms, easiest first. Badges and fame only: no money, no items.
- Badges are built from ready-made shapes, and their names from two word lists.
- The hub is a world on the same server, not a second server, so nothing has to be copied between servers.

## Computer test (2026-12-26)
Question: can the computer play a gym well enough? 2,142 real Cobblemon 1.8.2 fights on a test server, six against six at level 50, with the 136 rental sets of CobbleTowers.
Every pair of teams was played twice with the teams swapped. "±" is the 95% range. One fight got stuck and is not counted.

| Gym played by | against | gym wins | fights |
|---|---|---|---|
| Cobblemon's computer (skill 5) | random buttons | 83% ± 5 | 204 |
| Cobblemon's computer | casual player | 57% ± 6 | 204 |
| Cobblemon's computer | player who has scouted the gym | 28% ± 6 | 204 |
| new gym brain | casual player | 62% ± 6 | 204 |
| new gym brain | player who has scouted the gym | 38% ± 6 | 204 |
| new gym brain that knows the challenger's team | casual player | 75% ± 8 | 102 |

The rest of the fights compared versions: an earlier gym brain, and Cobblemon's computer with its switching mended.
New gym brain against Cobblemon's computer: 53% ± 7, no clear difference.

What the opponents are: programs, not people. *Casual* picks the strongest-looking move and never switches by choice. *Scouted* knows the gym's team exactly, counts who wins the race and switches out of bad match-ups.

Findings:
- **Cobblemon's computer never switches by choice** (5 times in 17,886 choices). `StrongBattleAI.shouldSwitchOut` refuses on a Pokemon's first turn, and that flag is almost never cleared. Mending only that did not help: 56% ± 6 against the casual player.
- **Knowing the other team matters most.** Gym teams stay the same all week, so scouting will spread.
- **Eight gyms with two losses is harsh.** From these win rates, a scouting player finishes about 1 run in 4 against Cobblemon's computer, and a casual player fewer than 1 in 100.
- A choice took less than a thousandth of a second.
- Computer against computer needs both sides marked as choosing first (`Seat` in `Bench.java`), or Cobblemon drops the second side's turn.

Not tested: real players, house rules, Aces with custom moves, many fights at once on the live server.

## Test rig
`test-rig/` holds the code. It needs a Fabric 1.21.1 project with Cobblemon 1.8.2 and the rental sets in `../../sets` from the run folder. Start it with
`GYM="out.csv;seed;pairs;at once;game-casual,s4-c4"` and `runGametest`, then `python3 report.py out.csv`.
Names: `game` Cobblemon's, `fixed` with switching mended, `casual`, `c4` the new gym brain, `s4` the scouting player.
