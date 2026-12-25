# Big ideas for the server

| # | Idea | In one line | Status |
|---|---|---|---|
| 1 | Wildcard | Gameplay rules as cards that work in PvP, dungeons, crafting and events | Prompt written, demo made, not built |
| 2 | Living Wilds | Wild Pokemon become a real, shared population with a history players can change | Idea |

## 1. Wildcard

Staff create, test, publish and undo gameplay rules without a rebuild or restart. A Lab simulates battles to measure each battle card before it goes live, an Arena lets players draft rules in PvP, and players can forge challenges for each other.

- Build prompt: [WILDCARD-PROMPT.md](WILDCARD-PROMPT.md)
- Playable concept demo (private to the owner): https://claude.ai/artifact/8yXCukNvud6NPkC5bXQV8u

## 2. Living Wilds

Today a spawn is a dice roll: a Pokemon appears from nothing and is forgotten when it despawns. In Living Wilds the server keeps a real population for every region, and what spawns near a player is drawn from it.

**What players experience**
- **Causes, not odds.** Herds migrate with season and weather. Predators follow prey. Rare Pokemon appear for reasons players can work out: "the river is full of Magikarp, so something big is coming".
- **Named legends.** A wild Pokemon that beats enough trainers earns a name, grows, gains a scar or an odd habit, and keeps living in the world. The whole server can track one. Whoever finally catches it gets its full story: where it was born, who it beat, who nearly had it.
- **Bloodlines.** Wild families persist. Legends leave descendants that carry a trait, so a valley becomes known for its fast Ponyta.
- **Tracking.** Footprints, broken trees, feathers, frightened prey and rumours from villagers lead to a particular Pokemon. Finding it is a hunt, not a wait.
- **Consequences.** Overcatching makes a species wary and scarce in that region for a while. Releasing Pokemon, planting berries and driving off predators bring it back, sometimes with something new.
- **The Chronicle.** The server writes its own history: great migrations, famous catches, the legend that got away.

**Why it fits**
- Server-side only. Cobblemon 1.8.2's `SpawningInfluence` can change spawn weights, add spawns and edit what has spawned.
- Field Research gets real things to study, and Ascension bloodlines get a place in the wild.
- With Wildcard, a legend can carry a card of its own, so each one is a different fight.

**Rules it must keep**
- No species ever dies out, and a newcomer always finds enough to catch.
- One player or a large group cannot strip a region for everyone else.
- Regions are simulated as numbers and only become entities near players, so the cost stays small.
- A legend's bonus is its story and looks first. Power stays inside Ascension's normal limits.

**Prove first:** one biome, five species, one legend that survives restarts and is hunted by several players over a week.
