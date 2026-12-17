# The Reclaimer and the Wager Altar

Two placeable blocks that give finished players somewhere to spend what they have piled up, and a use for the Pokemon they do not want. The sizing comes
from the balance sim (`docs/BALANCE-SIM.md`, `-PsimSinks=true`): with 40% of players using the altar the late-game sink ratio is about 0.4 on dust, facets,
Cores and Apex Shards, and nobody's pacing changes. Status: **design, not built.** Branch `feature/reclaimer-and-altar`.

## Owner decisions (2026-11-01)

- Both are **real placeable blocks with crafting recipes**, added with Polymer textured blocks (`polymer-core`, `polymer-blocks`).
- Altar prizes: **capture-floor tickets (a new item), Respec items and Scouters, and CobbleDollars (0-2,500)**. No Unique Fragments, Catalysts or Sigils.
- Stakes: three tiers on separate materials (below). Odds are shown on the altar's page.
- Without Polymer the blocks do not exist; the rest of the mod runs unchanged (`suggests`, like WebGUI).

**Built differently (2026-12-09):** the stations are placed the Research Bench's way instead of as Polymer blocks. A station is a barrier block
dressed in vanilla display entities and recorded in saved data (`station/StationSites`, `ascensionlib_stations.dat`). It needs no new dependency or
resource pack, every client draws it, and it reuses a pattern already tested live. The items are knowledge books with custom model data 8121 and 8122,
crafted from the recipes below. See "As built" at the end.

## Dependencies

| Need | How | Why |
| --- | --- | --- |
| ~~`polymer-core`, `polymer-blocks`~~ | not used (see "Built differently" above) | |
| CobbleDollars 2.0.0 Beta-6.1 | **reflection**, no compile dependency | "All rights reserved"; not on a public Maven. Pays through `PlayerExtensionKt.earnCobbleDollars(Player, BigInteger, boolean applyMultiplier)` with `applyMultiplier` false, so a prize pays exactly its amount |
| CobbleDollarsBridge | nothing | it only exposes the same balance to Impactor |

Every Polymer class sits behind an `isModLoaded("polymer-blocks")` check, as `PolymerPack` does. CobbleDollars is looked up once at startup; when it is
missing, CobbleDollars prizes are simply not on the table.

## The Reclaimer

**Replaced (2026-12-09):** the Reclaimer no longer buys Pokemon for dust by rarity. It is the professor's request board; see `docs/PROFESSOR-REQUESTS.md`. The trade-in below is kept as the record of the first design.

A block you right-click to open `reclaimer.html` (a WebGUI page, like every screen). You pick Pokemon from your party or PC, see the dust each pays, and
confirm. It pays by **rarity alone, never by materials invested**, so promote, trade and recycle can never loop into a profit (`docs/ECONOMY.md`).

| Rarity | Dust |
| --- | --- |
| Common | 3 |
| Uncommon | 10 |
| Rare | 35 |
| Epic | 110 |
| Legendary | 400 |
| Mythical | 1,500 |

Values are data (`design/balance.json`, `reclaimer`), not code. A player's first 20 a UTC day pay in full, the rest a quarter (the daily chest budget's rule).
The sim shows about 50 dust per player per day, 6% of a finished player's income: a convenience, not a faucet.

**Refused:** the active party member in battle; a Pokemon listed on an auction (`AuctionGuard`); anything holding a Unique, or with spent upgrade credits or a
Fusion, unless the page shows an extra warning and the player confirms again. The first confirm is always explicit and names the Pokemon.

**Order of operations (this is the first code in the mod that deletes a Pokemon, so it is irreversible).** (1) Pay the dust in one store transaction keyed by
`reclaim:<pokemon uuid>`. (2) Remove the Pokemon from its storage. (3) Leave its profile, exactly as a released Pokemon does today. A crash between 1 and 2
leaves the player with the dust and the Pokemon; recycling it again returns `ALREADY_GRANTED` (no second payment) and finishes the removal. Nothing in this
order can be farmed. The Pokemon must still be in the same slot with the same revision when step 2 runs, or nothing is removed and the payment stands.
Same shape as `docs/AUCTION-CRASH-WINDOW-NOTE.md`.

## The Wager Altar

A block that opens `altar.html`. Three stake tiers, each a bundle on its own materials so one cannot starve another (the sim's first version put dust in
every tier and Gold was never reached):

| Tier | Stake |
| --- | --- |
| Bronze | 2,000 dust |
| Silver | 3,000 dust and 150 facets |
| Gold | 30 Cores and 60 Apex Shards |

A play spends the stake, rolls once and pays one prize class: nothing (65.8%), small (30%), big (4%) or jackpot (0.2%); about 61-65% of the stake's value
comes back on average. The page lists every prize and its odds before the player stakes anything. Draft prize table (numbers to tune, in
`design/altar.json`):

| Class | Bronze | Silver | Gold |
| --- | --- | --- | --- |
| Small | 500-3,000 Resonance Dust | 800-5,000 Resonance Dust | 2,000-10,000 Resonance Dust |
| Big | Rare-floor capture ticket, 3 Rare Candies, or an Ability Capsule | Epic-floor ticket, an Ability Patch, or 5 Rare Candies | Awakened-floor ticket, Respec Prism, or an Ability Patch and 10 Rare Candies |
| Jackpot | Epic-floor ticket and CobbleDollars up to 1,500, or a Master Ball | Awakened-floor ticket and CobbleDollars up to 2,000, or a Master Ball | Awakened-floor ticket and CobbleDollars up to 2,500, or a Master Ball and a Awakened-floor ticket |

**2026-12-10 (owner):** Scouters are no longer a prize, and a small wish pays only a random amount of Resonance Dust (leaning low, like CobbleDollars:
Bronze averages about 1,330 back on a 2,000 stake). Big and great wishes gained Cobblemon's rarest consumables to be more interesting; the Master Ball is
the great wish's alternative to a ticket. The Respec Hourglass (Gold's old small wish) is no longer a prize. Item prizes are written to `altar_plays` like tickets (the item id in the `floor` column, so no schema change).

Respec items are the owner's deliberate cost (`docs/RESPEC-DESIGN.md`); they stay out of Bronze and are one prize in two classes at most.

**One transaction.** The stake, the roll and every prize that is a wallet material (Scouters, Respec items) are one store transaction keyed by a play id, so
a crash cannot take the stake without the prize. The prizes that are not wallet materials (a ticket item, CobbleDollars) are written to a new
`altar_plays` table in the same transaction, marked undelivered, and then delivered; `altar_plays` rows still undelivered at login are delivered then
(the voucher re-delivery pattern, `vouchers_undelivered`). Created with `CREATE TABLE IF NOT EXISTS` and no schema bump, like `threat_daily`, so an older
AscensionLib still opens the world. The roll is seeded from the play id and the player, so a retry recomputes the same outcome.

## Capture-floor tickets

A new inert item (a vanilla base item and a custom model number, like the Wallet items). Right-click **arms** it (its tag gets `armed`, it glows); on the
player's next wild capture (`POKEMON_CAPTURED`) the mod finds the best armed ticket in their inventory, consumes one and acquires the Pokemon through
`ProfileService.acquireWithRarityFloor`, so the profile is at least that rarity. No database row is needed. An armed ticket is a bearer item and can be
traded or dropped. Floors: Rare, Epic, Legendary; no Mythical ticket.

## Blocks and recipes

Polymer textured blocks (`PolymerTexturedBlock`, `PolymerBlockResourceUtils`), each with a block item. The art is 32px and procedural
(`tools/pixel_art.py`), merged into the Polymer pack by `PolymerPack` like the item art. Draft shaped recipes (vanilla ingredients only, because a server
recipe cannot match custom items): Reclaimer: iron ingots around a hopper, composter and redstone; Altar: obsidian around an enchanting table and gold
blocks. Both are `data/ascensionlib/recipe/*.json` and are meant to be tuned.

## Open points

- The recipes and the prize numbers are drafts; both are data so they can change without code.
- Right-click on a Polymer block versus the WebGUI page opening: untested in a client.
- Removing a Pokemon from the PC and party through Cobblemon's storage API has not been exercised live in this mod.
- The altar is gambling-adjacent. The odds are on the page, there is no real-money path, and `applyMultiplier` stays false so no other mod inflates a prize.

## Build order

1. Domain: prize and reclaim tables, tier stakes, the seeded roll, with tests (pure, `domain`).
2. Store: `altar_plays`, play and reclaim transactions with tests (`store`).
3. Item and block registration behind the Polymer guards; ticket item and the capture hook.
4. `reclaimer.html`, `altar.html`, their channels, rate limits and telemetry events.
5. Art, recipes, resource pack, live-test checklist entries, and a sim run that reads the shipped tables.

## As built (2026-12-09)

- `station/Stations`: placing (an empty, dry space on solid ground, build permission, at most two of each kind per player) and picking up (owner or
  operator, sneak and right-click with an empty hand). A creative break removes the station. A station whose barrier vanished is removed and drops its
  item. Right-click opens the page.
- `station/StationDisplays`: the parts, found by tag and healed idempotently every second near a player. The Altar's gold orb turns slowly.
- **The Altar's model (2026-12-15):** with Polymer's resource pack the Altar is drawn as a 3D model made in Blockbench, `art/blockbench/wager_altar.bbmodel`
  (exported to `wager_altar.json`; 121 cubes in groups), as the Research Bench and the Professor's desk are. It is Jirachi's Wishing Shrine: a stepped
  obsidian and blackstone plinth with a gold trim; the altar with a gold crest on its front, a gold offering bowl with a red cushion and a pink gem,
  and Bronze, Silver and Gold coin stacks; a star stele behind the bowl; two stone lanterns at the front; an incense burner and an offering bundle;
  and a bamboo gate with the three paper wish tags hanging from its crossbar, tied with red cord. The gold orb is still a separate display and turns
  over the bowl. The model is 1.9 blocks tall, so with it the name floats at 2.1 (`Station.modelLabelY`). Without Polymer the vanilla-block look is
  unchanged. `tools/altar_art.py` draws the two textures (a palette, and `wager_altar_art`: the star, the crest, the tags, at 32x32) and reads the export;
  to change the model, edit the `.bbmodel` in Blockbench, export it over `wager_altar.json`, bake it (below) and run `python -I tools/build_resourcepack.py`. Check it
  with `python -I tools/model_zfight.py art/blockbench/wager_altar.json tools/altar_art.py`.
- **Texture and shading (the bake):** the model's faces are flat swatches and vanilla tiles, so `tools/altar_bake.py` (`py -3`, needs numpy and Pillow) gives every
  face its own sprite in one atlas, `art/blockbench/wager_altar_bake.png`, at 4 texels to a model unit (vanilla blocks are 1), and writes where each sprite
  is to `wager_altar_bake.json`. Each sprite has its material painted (masonry courses with joints, tints, flecks, cracks and moss low down; glossy obsidian;
  hammered gold, silver and bronze; bamboo fibre on a rounded stalk; veined leaves; twilled cord; straw weave; coin edges and rims; a mullion on the
  lantern glass; the star, crest and tags with an inlay bevel), a bevel along the face's edges, and ambient occlusion: 32 rays from every texel against the
  model's own cubes, so the altar is darker under the cornice, behind the lanterns and where the bamboo meets its planters. The map records a hash of the geometry,
  and `altar_art.model()` stops with a message if the model changed since the last bake. `py -3 tools/altar_bake.py --preview out.png [yaw pitch [fov x y z]]`
  ray-casts the shipped model through its map and the atlas, as the game draws it, to look at the result without a client.
- **Animation:** the faces that move are baked into a second texture, `wager_altar_glow.png`, an animated strip of 32 frames (3 ticks each: a 4.8 second loop;
  its `.mcmeta` gives the frame size, 128x96, so the strip need not be square) while the rest stay in the static atlas. They are the lantern glass (it flickers, each
  lantern on its own, dimmer is more amber), the incense embers (a faster, brighter flicker), the bowl gem (it pulses and a glint crosses it), and the star on the stele and the
  crest on the altar's front (the star's glow breathes, and a glint sweeps the gold, the crest half a loop after the star). Every motion is a function of the loop's phase
  that closes on itself, so there is no jump when it repeats. The ambient occlusion is computed once per face and reused by every frame. `--preview ... frame` draws any
  frame of the loop, e.g. `py -3 tools/altar_bake.py --preview f16.png 330 25 16 8 11 8 16`.
- `station/ReclaimerWeb` (now the Professor's Requests, docs/PROFESSOR-REQUESTS.md; first built as): the batch is checked whole before anything is paid (one refusal stops it), one Pokemon always stays in the party, loaned and
  studied Pokemon are held back, and a shiny, upgraded, promoted, fused or Unique Pokemon needs `confirm`. Payment first, removal second. The page sends
  its picks as `ids1`-`ids3` (a page argument holds at most 500 characters).
- `station/AltarWeb`: one store transaction per play with the page's wallet revision. Tickets and CobbleDollars are handed over and then marked;
  anything undelivered is handed over at login. A jackpot is announced server-wide.
- `station/CaptureTickets`: right-click arms one stack (it glints) and disarms the others. A wild catch below the armed floor is profiled at the floor
  and the ticket is used; one that already meets it keeps the ticket. Raid bosses (tagged at capture time), hatches and gifts never use one. The ticket
  is taken first and given back if the profile fails.
- `station/CobbleDollarsBridge`: reflection, by parameter types, once.
- Pages: `ascensionlib_reclaimer` and `ascensionlib_altar` in SnobblemonServer 2.30.0.
- Tested live with bots (`trade-bots/station-test.mjs`, 38 checks, through `/ascendteststation`): placing, the refusals, picking up, reclaiming
  (including the second confirm), 30 Altar plays without CobbleDollars, a ticket raising a Common to Rare, and a ticket put away. Not yet tested: the pages
  in a real client, and CobbleDollars prizes with CobbleDollars installed.

## Landmarks (2026-12-15)

**The Altar and the Professor's desk are operator-placed, and stand only at two generated landmarks.** The owner's direction: players reach these stations
only at their designated places, not by crafting and placing them anywhere.

- **The Jirachi Wishing Shrine** (`wishing_shrine`, 61 x 40 x 100, redesigned 2026-12-16): a winding canyon with a torii and hanging wish signs, opening into a ruined cavern with the remnants of an
  older shrine, a pool under a skylight, crystal spires with a beacon between them, and the Jirachi statue (a Blockbench model drawn by a scaled item display, model number 8301; vanilla block
  displays when the server sends no pack). Three offering stones stand at the pool's edge (see below).
- **The Professor's research facility** (`professor_facility`): a forecourt, an atrium under a Poke Ball dome (red shell, black seam, white button) with a Poke Ball in its floor, which holds the Request
  Desk on a dais before a cork notice wall, a west gallery (shelves, display cases, a map table) and an east wing of four empty bays for players' Research
  Benches. The Bench stays craftable.
- `/ascend admin build <shrine|facility> [turns 0..3]` (permission level 2) places a template with its entrance on the command's position (an operator's feet,
  or `execute positioned ...`) and registers its stations. A repeat build over the same place replaces its stations rather than doubling them.
- A landmark station has no owner (the nil UUID). Players can use it but cannot pick it up or place a new one; only an operator can remove one. The two station
  recipes are gone (the pack builder deletes them), and `Stations.place` refuses a non-operator ("stands only at its own landmark now"). Stations players placed
  before this stay and keep working, and only an operator can pick them up.
- The templates are generated, not hand-built: `tools/structures/` (`shrine.py`, `facility.py`, with `vox.py` for the block grid, `nbt.py` for a
  deterministic NBT writer and `preview.py` for a textured, lit ray-cast preview that needs no game client). They write
  `data/ascensionlib/structure/<name>.nbt` and a `.stations.json` sidecar (size, anchor, stations). `LandmarkTemplatesTest` checks that each template is a 1.21.1
  structure, the anchor is inside it and every listed station stands on a barrier block.
- A template's sidecar can also list `props` (model entities such as the statue). `LandmarkProps` places them with the build command and removes the old ones when
  a landmark is built again over itself; they are tagged `ascensionlib_landmark_prop`.
- The sidecar's `rite` section (the shrine only) gives the three offering stones, where the tags hang, where a comet starts and the crystal tips. `LandmarkCommands` turns them with the template and
  `ShrineRite` saves them with the world (`data/ascensionlib_shrines.dat`).
- The Research Bench joins them: the sidecar's `stations` list may name `research_bench`, which `LandmarkCommands` hands to `ResearchBench.placeLandmark` (a Bench with
  no owner). The facility's four east-wing bays each hold one. Players can no longer place a Bench; their crafting recipe is gone.

## The wish at the shrine (2026-12-16)

Owner decisions: at the shrine the in-world ritual replaces the page; every wish plays the full show (no skipping); Jirachi's waking (a server-wide charge) came next, see below.

- **Stones.** A barrier block dressed in block displays, with a label naming the tier and its cost. The first right-click lists the cost, what the player holds, each prize group and its odds; a second click
  on the same stone makes the wish. It counts only after 1 second (real time, so lag cannot shorten it) and within 15 seconds. A player who cannot pay is told what is missing.
- **One transaction, shown afterwards.** `AltarWeb.commit` is the Altar's own play: stake, roll and records in one store transaction, taken before anything moves. The show cannot change the result. Items,
  tickets and CobbleDollars are handed over when the tags stop (never to a dead player: it retries); wallet materials are already in the wallet. A player who leaves, or a server that stops, loses
  nothing: undelivered prizes arrive at the next login.
- **The tags tell the truth.** A win shows its own symbol three times (Wishing Star, Comet Shard, Crescent Moon). A miss draws three tags uniformly from five symbols and only rejects three of a kind, so near
  misses are never staged. The third tag turns later when the first two match.
- **Jirachi floats while idle** (`station/Levitation`): just under half a block up and down every six seconds, sent as a height every 5 ticks that the client glides to. Only the model moves, never the entity,
  so the cord and tags are still placed from the statue's position; a wish brings it to rest first (`LandmarkProps.still`).
- **Quiet particles** (`station/ShrineMotes`): vanilla motes orbiting and rising under the floating statue, a glow on the pool and a sparkle on a crystal tip, a few a second, and none during a show.
- **Chimes and falling stars** (same class): about every ten seconds a crystal tip chimes, one of six pentatonic pitches (so chimes never clash), heard within 16 blocks; about once a minute and a quarter a star slips from the skylight (the comet's start point, a little to either side) into the pool, gathering speed over 28 ticks with a sparkle and a high chime where it lands. Both run between wishes only, and only with a player within 48 blocks (a spectator does not count; creative does). A star in flight is drawn from a list stepped every tick and forgotten when the server stops.
- **A paid wish always pays.** `perform` books the prize delivery before it draws anything, and `click` catches a show that cannot be drawn: the show is dropped and the prizes arrive on time with their chat line.
- **A lost wish gets a laugh:** the statue hops while still holding the cord (small enough that the cord stays in its hands), giggles with the allay sound and shows one of `RiteScript.BANTER`
  over its head and in the wisher's chat. A lost show lasts 90 ticks past the reveal instead of 60, so it can be read.
- **Jirachi presents the tags.** While a wish turns, the statue takes its presenting pose (model 8303, smiling 8304 once the tags answer) with a cord of block displays from hand to hand
  (`station/WishCord`, held to the model's hand cubes by `WishCordTest`) and three tag models hanging from it (`tools/wish_tag_art.py`, models 8311 to 8328: three papers by six faces). The pose ends with the
  show; a show cut short leaves it to a timer. Where there is no statue model (a server without the resource pack) the tags are the plain text signs over the pool.
- **One show at a time** at each shrine; a second wish is refused before anything is spent. Jirachi smiles after every wish.
- **Cleanup.** Show entities are tagged `ascensionlib_rite` and discarded at the end, on shutdown, and on load if no show owns them. Stone parts are tagged `ascensionlib_offering` and remade if removed;
  clearing or breaking a stone's barrier takes the whole shrine's stones out of use.
- **Test commands** (only with `-Dascensionlib.testResearch=true`): `/ascendteststation <player> rite <bronze|silver|gold>` clicks a stone; `rite show_<nothing|small|big|jackpot>` plays a result's show,
  spending and giving nothing.

## Jirachi's waking: the Wishing Hour (owner decisions 2026-12-16)

Every wish at the shrine adds to one server-wide meter, and when the meter fills Jirachi wakes for an hour in which bright and great wishes are twice as likely. Owner picks: the reward is a "Wishing Hour" (not a server blessing, a prize drop or a show alone), and every wish charges it (not only lost ones, not a dust bowl).

- **Rules** are pure in `domain/v1/WishingHour`: a Bronze wish charges 1, Silver 3, Gold 8; one trainer adds at most 12 a UTC day; the target is 6 per trainer who wished the day before, between 30 and 240; the meter resets with the UTC day; Jirachi wakes at most once a day, for one hour from the wish that fills it (a waking late in the day runs past midnight); wishes made while it is awake do not charge it. Great goes from 0.2% to 0.4% and Bright from 4% to 8% (`WagerAltar.jackpotPermille/bigPermille(awake)`); the lost wishes give up that share, the small wish keeps its 30%, and the prizes inside each class are unchanged.
- **Store** (`ProgressionStore.wishingHour()`, `chargeWishingHour(player, tier)`): tables `wishing_days` (day, target, charge, awake_until) and `wishing_players` (day, player, n), created like `altar_plays` with no version bump. The charge is one transaction and `woke` is true for exactly one wish, so one caller announces it. A wisher is recorded even when nothing is added (capped, or awake), so tomorrow's target counts everyone who wished.
- **The roll**: `playAltar(..., awake)` and `altarOutcome(..., awake)` roll with the boosted classes; `awake` is part of the request key, so a repeat of the same operation rolls the same way. `ShrineRite.click` reads the meter fresh just before it commits. The Wager Altar page (`AltarWeb.play`) is unchanged: no boost, no charge.
- **What players see**: the stone's text ends with the meter ("Jirachi's dreams: 23 of 60...", the hour left, or "gone back to sleep"), and its odds lines show the doubled chances; players within 24 blocks of the pool read the meter over their hotbar once a second for 15 seconds after they arrive (or after the line changes: it woke, it went back to sleep), then it is left to fade, and it shows again after they walk away and back (not during a show); a login during the hour is told how long is left. The wish that fills the meter plays its own show, then `awaken`: the six crystals light one after another, a comet falls from the skylight and Jirachi smiles (`RiteScript.WAKING_TICKS`). The announcement goes to the whole server with the wish's prize message. While awake, the cavern's chimes come every few seconds, a star falls about every 20 seconds, a mote rises from every crystal tip and Jirachi's smile is kept up.
- **Failure behaviour**: a failed charge is logged and the wish goes on; the broadcast is part of the booked delivery, so it does not depend on the show being drawn; if a show cannot be drawn the pending waking show is dropped.
- **Test commands**: `rite show_wake` plays the waking show only. Bot checks (outside the repo, `trade-bots/`): `waking-check.mjs` (fresh trainers fill the meter, then the announcement, odds, login notice and hotbar are checked), `wake-show-check.mjs`.
