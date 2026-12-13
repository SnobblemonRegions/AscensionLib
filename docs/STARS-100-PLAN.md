# 100 stars: build plan

Plan only. Sources: [the sheet](STARS-100-DRAFT.md), [the corrupted versions](STARS-100-CORRUPTION.md), [today's design](STARS-DESIGN.md).

## Size of the job

90 new stars (27 When, 44 Then, 14 Twist, 5 Crown), each with 4 versions: **360 behaviours**, each needing a test in the battle simulator.

## What was checked against the simulator

A throwaway probe ran real battles on rig 3's copy of Showdown (singles only).

| New trigger needs | Visible in battle | Where |
|---|---|---|
| super effective, resisted, critical hit, miss | yes, with the Pokemon | `battle.add` |
| status gained, confusion, stat raised or lowered | yes, with the Pokemon | `battle.add` |
| HP recovered, held item used, damage taken | yes, with the Pokemon | `battle.add` |
| weather, terrain | yes | `battle.add` |
| move used (priority, status, own type, contact) | yes, with the Pokemon | `battle.addMove`, a separate function |
| turn count | yes | `battle.turn` |

The 23 built-in effects the sheet leans on (taunt, encore, substitute, leech seed, tailwind, trick room, hazards, screens, terrains and the rest) all exist.

## Four choices that shape the build

1. **Behaviour becomes data.** Today each star is hand-written code. A When becomes *event + who + filter*; a Then becomes a short list of operations from a fixed set (boost, heal, weather, volatile, hazard, status, next-move change, item, ability, type). A corrupted version is just a second list.
2. **The data lives in the battle module, not the message sent to it.** That message is capped at 8,000 characters. It keeps carrying star ids only. The star data is generated from the catalog into a second battle module, `ext-ascensionlib-stars.js`, with a check that fails if the two drift apart.
3. **Triggers are noted during a move and fired after it.** The simulator logs "critical hit" and "super effective" *before* the damage lands. Firing on the spot would change a hit halfway through.
4. **Recipes are hidden before any new star exists.** Both leak today: the crafting preview carries the star's name, effect and id, and the Recipes sheet sends every ingredient to the client.

## Phases

| # | Phase | Ships | Done when | Size |
|--:|---|---|---|:-:|
| 0 | Land the crafting-table and drag work | Commit and push to AscensionLib PR 39 and SnobbleGUIOverhaul PR 71 | Both PRs hold it | S |
| 1 | Engine as data (**built**) | The ten stars rebuilt as data, `ext-ascensionlib-stars.js`, triggers read from the log, bosses recognised from the raid format | Existing star tests pass unchanged; a table-driven star test runs in singles and raid format | L |
| 2 | Secrets and discovery (**built**) | "Unknown star" preview, discovery record, "first found by", Recipes sheet showing only what you have found | A modified client learns nothing about an unfound star | M |
| 3 | Batch A: 40 stars (**built**) | Damage, status and stat triggers; boosts, weather, terrain, status effects | 160 behaviours tested | L |
| 4 | Batch B: 31 stars (**built**) | Move-kind triggers; field effects, hazards, substitute, taunt and the like | 124 behaviours tested | L |
| 5 | Batch C: 19 stars | Effects that change the rules of a battle, and the five new Crowns | 76 behaviours tested | L |
| 6 | Star book | 100 silhouettes with riddles, filtered by socket. Mockup for your approval first | You approve it in game | M |
| 7 | Balance and play test | Rare-item gating, power tuning, rig session | Your in-game pass | M |

Each batch adds catalog entries, behaviour and tests together, so every batch can be played when it lands.

The Recipes sheet has a tab per socket and shows ten cards to a page.

**Before batch C:** one update to the Constellation page may carry at most 30,000 characters (`WebUi.MAX_EVENT`), and a larger one is
logged and dropped. The recipe book is sent in full: about 15,000 at 81 stars and 18,700 at 100, plus up to 10,000 for an inventory full
of star items. At 100 stars the two together can pass the limit, so the book needs to be sent separately or in pages.

### Which star is in which batch

**A (40).**
When: Farewell, Opening Bell, Clockwork, Long Night, Bulwark, Weak Spot, Lucky Strike, Rude Awakening, Stumble, Near Miss, Afflicted, Contagion, Defiance, Envy, Momentum, Mending Light, Brink, Lone Star.
Then: Sunfire, Sandstorm, Snowfall, Live Wire, Overgrowth, Fairy Ring, Mind's Eye, Might, Insight, Stoneskin, Ward, Scorch, Jolt, Venom, Cleanse, Drain.
Twist: Slow Fuse, Coin Flip, Sweet Finish, Blood Price, Aftercare, Backlash.

**B (31).**
When: Retaliation, Swift Strike, Study, Overture, Storm Call, Fertile Ground, Last Crumb, Grudge, Roots.
Then: Focus, Snare, Leech Seed, Regrowth, Slumber, Deep Freeze, Daze, Jeer, Encore, Shackle, Tailwind, Slow Room, Iron Wall, Smoked Glass, Rockfall, Sweep, Decoy.
Twist: Gathering, Lingering, Mirror, Desperation, Prelude.

**C (19).**
Then: Thorns, Thick Hide, Sap, Pickpocket, Nullify, Heist, Soak, Haunt, Brace, Overcharge, True Aim.
Twist: Relay, Ricochet, Twin.
Crown: Undying, Sovereign, Chorus, Dragon's Due, Perpetual.

## Assumptions to correct if wrong

- Each player has their own star book; the server records who found each star first.
- Your book fills when you craft a star or set one. Only crafting counts for "first found by".
- "Boss" means the opposing side of a raid-format battle.

## Exploits considered

| Exploit | Answer |
|---|---|
| Reading recipes from the preview item | No name, effect, family colour or star id on an unfound preview |
| Reading recipes from the page data | The server leaves unfound stars' items and effects out |
| Reading recipes from the public repository | **Open:** the catalog and these documents list every recipe |
| Trying every item for free | **Accepted:** it shows which items are recipes, not what they make |
| Two players finding one star at once | "First found by" is written inside the craft's own transaction |
| Stars setting each other off forever | The existing limits stay (40 firings a battle, chains two deep) |

## Risks not yet settled

- **Raid battles.** The probe was singles only. Several "my team" and "anyone" versions only differ with allies.
- **Celestial boss duels** are assumed to run as raid format. To confirm in phase 1.
- **Batch C** may hold effects the simulator resists. Any that do come back to you with a replacement rather than a quiet change.
- **Test time.** Today's test harness pauses on every turn and is slow. Phase 1's star test drives the simulator without pauses.
