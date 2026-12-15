# The Professor's Requests

The Reclaimer is a request board, not a trade-in. The professor posts requests for Pokemon ("2 of the Pidgey family, level 20 or higher, caught in a
Great Ball"). A player fills one by handing in Pokemon that fit, and it pays dust, research, Cobblemon candies and, from Hard up, capture tickets. Every
reward grows with how hard the request is. Releasing a Pokemon becomes a mission with a goal, and the Pokemon a player would never promote become worth
catching. Status: built (2026-12-09), tested with bots, not yet seen in a real client.

## Owner decisions (2026-12-09)

1. The plain dust trade-in is **removed**. The Reclaimer is requests only. (`domain/v1/Reclaimer` and `store.reclaim` stay for history and old tests.)
2. **Traded Pokemon may fill a request**, at reduced reward (below).
3. Rewards are **research points, capture tickets, Resonance Dust and random Cobblemon candies**, each scaled to the request's difficulty.
4. **Professor ranks and titles ship now.**

## The board

- **Daily:** 3 requests a UTC day (4 from Senior Researcher). **Weekly:** 1 request a week; the week turns on Monday, 00:00 UTC. A weekly request asks
  for 3-5 Pokemon and pays twice the daily table plus one more candy roll.
- A slot is generated the first time the board is looked at in a period, seeded by player, period and slot (`ProfessorRequests.seed`), and then **kept**.
  A rank-up or a change to the species pool never rewrites a request already shown.
- **Swap** (reroll): an untouched request (nothing handed in) can be swapped for another of the same difficulty for 100 dust (daily) or 400 (weekly),
  doubling with each swap that period, capped at 64x. The price is a dust sink that grows with a player's ambition.
- The species a request may name: Cobblemon's world spawn pool, intersected with species that have a research family, without Legendary, Mythical,
  Ultra Beast or Paradox species. If the spawn pool cannot be read, every species with a family.

## Difficulty

A request is built from conditions, each worth points. The total sets its tier.

| Condition | Points |
| --- | --- |
| A species (an evolved one) | 2 (3) |
| A family | 1 |
| A type | 0 |
| A nature | 2 |
| Its hidden ability | 3 |
| A Poke Ball | 1 |
| Level 20 / 35 / 50 or higher | +1 a step |
| Rarity Uncommon / Rare / Epic or better | 1 / 2 / 4 |
| Weekly: each Pokemon past the first | +1 |

| Tier | Points | Offered from rank |
| --- | --- | --- |
| Easy | 0-2 | Field Assistant |
| Moderate | 3-4 | Field Assistant |
| Hard | 5-6 | Research Aide |
| Expert | 7-9 | Junior Researcher |
| Master | 10-13 | Researcher |

## Rewards

| Tier | Dust | Research | Candy (one roll of) | Ticket |
| --- | --- | --- | --- | --- |
| Easy | 25 | 4 | 3 XS or 2 S | - |
| Moderate | 60 | 8 | 3 S or 2 M | - |
| Hard | 120 | 15 | 2 rolls: 2 M or 1 L | 20% Rare |
| Expert | 240 | 25 | 2 rolls: 2 L or 1 XL | Rare |
| Master | 480 | 40 | 2 rolls: 2 XL or 1 Rare Candy | Epic (5% Legendary instead) |

Weekly: dust and research x2, one more candy roll. Research is split across the species handed in (`creditResearch`). Candies are Cobblemon's own
items (`cobblemon:exp_candy_xs` ... `rare_candy`).

**Traded Pokemon** (the player is not its original trainer) count half: dust and research pay `(2 x own + traded) / (2 x count)` of the table. Candies
and the ticket come only when at least half the Pokemon handed in were the player's own catches. A Pokemon with no recorded trainer counts as the
holder's own.

## Ranks

Standing per filled request is `points + 1`, doubled for a weekly one.

| Rank | Standing |
| --- | --- |
| Field Assistant | 0 |
| Research Aide | 25 |
| Junior Researcher | 90 |
| Researcher | 250 |
| Senior Researcher (4th daily request) | 600 |
| Professor's Partner | 1,400 |

A rank-up is told to the player. Researcher and above are announced to the server.

## Safety

- **Each Pokemon counts once, ever, for anyone** (`professor_turnins`, keyed by Pokemon UUID). A Pokemon traded on after being handed in can never
  count again.
- The batch is checked whole before anything is recorded: one Pokemon that is gone, in battle, on loan, in a Bench study, does not fit, or would empty
  the party stops the batch. A shiny, upgraded, promoted, fused or Unique Pokemon needs `confirm`.
- **Record first, remove second:** the turn-in is one store transaction, and the Pokemon are removed after it commits. A crash in between leaves the
  Pokemon with the player, but it can never be counted again.
- The fill pays in the same transaction. Item rewards are written down undelivered, handed over, then marked (the Wager Altar's order). Anything
  undelivered is handed over at login.
- Swaps carry the page's wallet revision (STALE_WALLET if the wallet changed).

## Balance (sim, `-PsimSinks=true`, 250 players, 90 days)

The sim pays the real reward table (`ProfessorRequests.reward`). With 80% of players using the board and fill chances from 90% (Easy) to 15% (Master):
about 129 dust per player per day (about 16% on top of the rest of a player's dust), roughly one Rare ticket every four play days, an Epic ticket a
month, 32 Legendary tickets across everyone in 90 days. Swaps burned 392k dust. Players reach Researcher or Senior Researcher; nobody reaches
Professor's Partner in 90 days.

## The desk

Players know the station as the Professor's Request Desk; its id, tag key (`reclaimer`) and model number (8121) are unchanged. With Polymer's
resource pack installed, the station is one item display of its own item in mode `none`, drawing the 3D model made in Blockbench
(`art/blockbench/professor_desk.bbmodel`, exported to `professor_desk.json`; 138 cubes in groups: furniture, corkboard, clipboard, stamp, pokeball,
lamp, books, props) (the model's 16 texels fill the block from its floor; the corkboard rises to 1.7 blocks, so the name floats at 1.85). The model's textures are ours under `textures/block/professor_desk_*`: one still atlas and three animated strips (see the bake below);
the cork has its pinned cards (tier inks as on the page) and there is a clipboard form. Without Polymer the
desk is built from vanilla block displays in the same layout. `StationDisplays.sync` removes whichever parts the current look does not use, so
adding or removing Polymer heals every placed desk.

The desk is always animated (servers with the resource pack), with animated textures, as the Research Bench is: Java block models cannot move
parts. It has no per-station state to show, so it needs no model numbers and no code; the three textures keep their names and
`tools/desk_art.py` `animated()` writes them as strips of frames with a timing file (`build_resourcepack.py` copies them in):
- **The lamp** breathes: the glow swatch and the green of the shade (green glass with the bulb behind it) brighten and dim together in a 7.2 second
  loop, with two flickers.
- **The Poke Ball's button** gives a red double heartbeat near the end of that loop. It has a swatch of its own (`pulse`).
- **The corkboard**: pins catch the light in turn, and about every 28 seconds a fresh request card is pinned in the empty corner, stays a few
  seconds and is taken down.
- **The clipboard**: a pen writes a third entry in the form, ticks it and initials it, then a fresh page turns over.
Palette swatches stay flat where parts overlap, so the animation never makes a z-fight show. The rest frame of each texture is `textures()`.

**Texture and shading (the bake, 2026-12-15).** The model's own faces are flat swatches and vanilla planks, so `tools/desk_bake.py` (`py -3`, needs numpy and
Pillow; it shares its geometry, ambient occlusion, noise and packing with `tools/altar_bake.py`) gives every face a sprite at 4 texels to a model unit
(vanilla blocks are 1) in one atlas, `art/blockbench/professor_desk_bake.png`, with `professor_desk_bake.json` saying where each face's sprite is (and a hash of the
geometry: `desk_art.model()` stops if the model changed since the bake). The materials: dark oak, spruce and stripped logs with grain, plank seams and
end joints; tooled leather on the desk top with a dotted gold line; brushed brass; a Poke Ball that is round although it is built of cubes (its red,
white and black are shaded as a sphere with a gloss highlight); the lamp's green glass with a streak and a dome shading; cloth book covers and page edges; the
corkboard (cork fibre, cards lit along their rim with a shadow, writing on the ruled lines, round pin heads) and the clipboard's form as paper; and
baked ambient occlusion, so the desk is darker under the top, in the drawers and where parts meet. What moves is three animated strips, with the timings the
animations already had: `professor_desk_lights.png` (the lamp's glow, the shade's green and the ball's button, 48 frames at 3 ticks, smoothed),
`professor_desk_cork.png` (10 states) and `professor_desk_form.png` (11 states), each with its frame size in its `.mcmeta` (they are not square).
`desk_art.animated()` still holds the states and the timelines, as the bake's input; it no longer writes the pack's textures. `py -3 tools/desk_bake.py --preview
out.png [yaw pitch [fov [x y z [frame]]]]` ray-casts the shipped model through the map and the atlas, as the game draws it, to look at it without a client.

To change the model, open the `.bbmodel` in Blockbench, edit it, save it and export it over `art/blockbench/professor_desk.json` (File > Export >
Export Block/Item Model, Java format 1.9 - 1.21.5), run `py -3 tools/desk_bake.py`, then `python -I tools/build_resourcepack.py`. Check it for z-fighting with
`python -I tools/model_zfight.py art/blockbench/professor_desk.json tools/desk_art.py`: it reports only overlaps that can show, and the faces that are
hidden against a neighbour and can be culled.

Look at the model without Blockbench or a client: `python -I tools/desk_art.py <dir>`, copy `tools/desk_preview.html` there with `vanilla/<name>.png`
taken from a client jar, serve the folder and open `desk_preview.html?model=professor_desk.json`.

## Code

- `domain/v1/ProfessorRequests`: conditions, tiers, generation, the reward table, ranks, swap prices (`ProfessorRequestsTest`).
- `store/ProgressionStore`: `professorBoard`, `rerollProfessorRequest`, `turnInProfessorRequest`, `professorReward`, the undelivered rewards,
  `postProfessorRequest` for tests and admins (`ProfessorStoreTest`).
- `ascensionlib/station/ReclaimerWeb`: the species pool, each Pokemon's facts, the page handlers (`ascension_reclaimer_ready`, `_box`, `_turnin`,
  `_reroll`), delivery.
- Page `ascensionlib_reclaimer` in SnobblemonServer 2.31.0 (the Transfer Desk: index cards, the clipboard form, tags marked "fits").
- Bot test: `trade-bots/station-test.mjs` (`/ascendteststation <player> request <d0..d3|w0> <spec>` posts a known request).
