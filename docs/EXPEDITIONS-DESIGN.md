# Expeditions: Nether and End structures with something to do

Status: **2026-12-23: the Meridian Gate is built and bot-tested on a private server, not yet seen in a client; the other nine are mocks.** The owner approved the
ten mocks' gameplay plan the same day and added: players must know what to do when they arrive. **Loot, trainer levels and how often the Gate generates are
provisional until the owner approves them.**

## What every expedition has

1. **Enemies:** trainers that spot and challenge (the laboratories' `GarrisonRuntime`), and a boss.
2. **One main objective** in a few steps. Finishing it opens the vault.
3. **Loot chests** on the way, personal to each player.
4. **One puzzle** whose clues are all inside the structure.
5. **Two or three hidden chests.**

Rules that hold for all of them:

- **Progress is per player.** Nobody can solve it for the next visitor, or lock them out.
- **The reward checks progress, not walls.** Players dig, so a door is scenery; the vault asks whether this player has finished the objective.
- **Nothing outside the structure is ever needed.** Clues elsewhere (the laboratories) may be shortcuts only.
- **No step can be missed or undone.** Steps done early count when their turn comes.

## Knowing what to do

The test: a player who walks in knowing nothing knows the goal within ten seconds, and can always see the next step.

| Moment | What the player gets |
|---|---|
| Arriving | A title with the structure's name and the goal in one line. The full title shows on the first visit; later visits only bring the tracker back. |
| All the time inside | A tracker (boss bar): the current step and its count, "Restart the generators 1/2". It goes when they leave. |
| A step is done | A sound, the finished step, and the next one. |
| In the world | Lit paths lead to the next place. What can be used sparkles for the players who need it now. |
| Using something too early | It says what is missing, never just "locked". |
| Stuck | The briefing post at the entrance repeats the goal. After five minutes without progress a hint is offered; each one is more exact than the last. |
| Coming back | Progress is kept, and the tracker shows the step they were on. |

Hidden chests are never pointed at. The tracker's end card and the briefing post show only "Secrets found 1/3".

## The Meridian Gate

The laboratories' Institute built a ring gate into the Nether. Something came through, the ring burst, and the project lead stayed behind to open it again.

| Step | The player does | What helps them |
|---|---|---|
| 1. Restart the generators (0/2) | Beats the technician at each generator, then uses its console | Both generators are lit towers seen from the pier; the consoles sparkle |
| 2. Find the gate's symbols (0/4) | Examines four survey marks around the site | The marks sparkle; the count is on the tracker |
| 3. Set the gate | Puts the four symbols in order at the gate console, a window with four dials | Symbols they have found are listed in the window, with their places |
| 4. Defeat the project lead | Battles the boss on the dais | The boss does not fight before the gate is set, and says so |
| 5. Open the vault | Opens the lockers in the control bunker | The bunker's lamp |

- **The code** is made from the gate and the player, so an answer posted in chat is no use to anyone else. A wrong setting costs nothing and says how many
  dials are right.
- **Laboratory notes** (later): reading one in any laboratory gives a player their code's first two symbols.
- **Hidden chests (3):** on a floating piece of the ring (needs a bridge or a flying Pokemon), under a trapdoor in the pier, and behind the west generator.

### Provisional numbers

| What | Now | From |
|---|---|---|
| Chests | 5 supply, 1 terminal, 3 hidden (specimen locker loot), 1 vault | the laboratories' tables, unchanged |
| Currency over the whole Gate, once per player and Gate | about 200 Dust, 4 Facets, 0.6 Unique Fragments | the same |
| Guards (4) / technicians (2) / Director Voss | level 36-44 / 48-56 / 58-62, six Pokemon | the Security Lab's |
| Spacing | one per 40 x 40 chunks, never closer than 16 | new |
| Biomes | nether wastes, crimson forest, warped forest | new |

### How it is made

- `tools/expeditions/meridian_gate.py` writes everything: 42 tiles joined by jigsaw blocks, the empty marker tables, the worldgen files and the trainers. It walks the
  finished build as a player on foot and refuses to write one where something cannot be reached (`--force` for the chest in the air).
- `domain/.../Expedition.java` holds the rules (steps, tracker, hints), `MeridianGate.java` this structure's steps and code. `ascensionlib/.../expedition/` does the rest;
  the trainers are the laboratories' `GarrisonRuntime`, the chests its `LabContainers`.
- A working block that is destroyed comes back within two seconds while a player is there, and a lost named trainer when somebody uses its console.
- Testing: `-Dascensionlib.testResearch=true` adds `/ascendtestexpedition show|things|forget|idle`. `/place structure` does not make a working Gate (the game records no
  structure for it): use `/locate structure ascensionlib:meridian_gate` in the Nether.
