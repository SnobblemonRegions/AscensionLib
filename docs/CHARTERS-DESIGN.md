# Route Charters

The design is the Season Design Bible, "Pillar 2: Route Charters". This file records what is built in AscensionLib and how the parts that hold
value are protected.

## What exists

- Rules (`domain`, `CharterRules`, `design/charter-catalog.json`): rolling, rerolling, upgrading, corrupting, and what a run holds.
- Record (`store`, table `charters`): one row per Charter. The row is the Charter; the item only names it.
- Item (`ascensionlib`): paper with the Charter's id, and lore written from the row. Its picture has a ribbon in the type's colour.
- Materials: Surveyor's Ink, Cartographer's Seal and Black Ink. They are voucher items only: spent on a Charter, never deposited.
- Operator commands: `/ascend admin charter give <type> <tier>`, then `reroll [lock <n>]`, `upgrade` or `corrupt` on the Charter in hand.
  Materials come from `/ascend admin grant <player> <material> <amount>`, then `/ascend admin wallet withdraw <material> <amount>`.
- The materials have no loot table and no row on the wallet page: whatever drops them later must hand out voucher items.

The Charting Atlas and the Grass run are described below, with its hunt (tracks, a Quarry, and the star lighting only when the Quarry is
caught or beaten). Not built: drops, the other types' expeditions, and the Field Kit. The draft for the rest is `docs/CHARTERS-HUNT-DRAFT.md`.

## Tooltips

"You face, you get": one row per thing the run takes, with what it pays on the right and four bars for the level. Modifier names are not shown.
The Charter and its three materials use the same table. The server cannot restyle the tooltip box, so the icons, chips and row stripes are
glyphs in the resource pack font `ascensionlib:tooltip` (tools/tooltip_art.py; charter/TooltipLine places them). A player without the server
pack sees missing-character boxes. A new type, outcome or long wording needs `CharterTooltipTest` to pass: it fails when a row's words collide.

## Threat model

- **Inputs:** operator commands (give, reroll, upgrade, corrupt); later the charting device and a run's entrance.
- **The client sends:** nothing but the command. The id is read from the item in the server's own inventory.

| Exploit | What stops it |
| --- | --- |
| A copied Charter (creative, a dupe bug, a restored backup) | Both copies name one row, so they are one Charter. A change to either changes it (the other keeps old text); once used, neither works |
| A forged item with made-up modifiers | The item's text is never read back. An id with no row is refused |
| A repeated or replayed request | One operation ID, one result; the same ID with a different request is refused |
| Confirming against an older Charter than the one shown | Every change names the revision it saw |
| Rerolling for free with copied or spent materials | Materials are voucher batches, burned in the same transaction as the change |
| Predicting a corruption | The server picks the operation ID and mixes in the store's secret |
| Gambling again on a corrupted or destroyed Charter | The row refuses every further change |

**Accepted:** a crash after the store commits and before the world saves the player's inventory can return the spent material items to the
inventory. Their batches are already burned, so they buy nothing. A run's entrance must take the row as used before it opens anything.

## Charting Atlas

A placed device (`station/Station.ATLAS`; `/ascend admin charter atlas` gives one) opens the page `ascensionlib_atlas`: 18 stars in three
tiers on the player's own sky (`domain/AtlasRules`). A Charter set in a star opens a portal beside the device for that player only, for two
minutes. Stepping through lights the star in the Charter's type colour; a portal nobody stepped through returns the Charter (on close,
expiry, logout or restart). A Charter's tier must be at least the star's, and a star is reachable from home or from a lit star.

A Grass, Fire, Water, Electric, Ice, Ghost, Dragon, Fairy, Rock, Poison or Steel Charter leads to an **expedition**: fifteen different islands, one structure each
(`data/ascensionlib/structure/atlas/<type>/`, written by `tools/atlas_grass.py`, `atlas_fire.py`, `atlas_water.py`, `atlas_electric.py`, `atlas_ice.py`, `atlas_ghost.py`, `atlas_dragon.py`, `atlas_fairy.py`, `atlas_rock.py`, `atlas_poison.py` and `atlas_steel.py`), joined by
railed bridges. Each type has a roster (`atlas/ExpeditionLayout.ROSTERS`): a camp, a finale and thirteen themed islands.

| Type | Finale (farthest from camp) | Other islands |
|---|---|---|
| Grass | the Elder (great tree) | shrine, tanglewood, hollow log, gorge, highland, caverns, mushrooms, orchard, lily pond, bamboo, watchtower, terraces, ruins |
| Fire | the Caldera | obsidian spires, lava lake, old forge, ember grove, ash dunes, magma terraces, fossil pit, burnt ruins, glow caverns, cinder chasm, brazier tower, cinder ridge, sulphur flats |
| Water | the Tidal Spire | coral reef, kelp forest, shipwreck, tide pools, lagoon, cascades, mangrove, waterwheel, pier, lighthouse, hot spring, drowned ruins, sea arch |
| Electric | the Thunderhead | pylon field, generator hall, static meadow, Tesla coils, needle hill, crystal hollow, struck forest, magnet quarry, glass dunes, storm cloud, scrapyard, lab, battery stacks |
| Ice | the Glacier Peak | frozen lake, snow forest, ice cave, igloo village, ice spires, aurora ridge, snowman garden, lodge, frozen falls, frozen ship, observatory, mammoth bones, snowdrifts |
| Ghost | the Bell Tower | graveyard, haunted manor, dead forest, crypt, wisp marsh, pumpkin patch, chapel ruins, witch's hut, carnival, library, seance circle, lantern walk, old well |
| Dragon | the Dragon's Roost | dragon skull, treasure hoard, egg nest, rib cage, obsidian pillars, purpur ruins, scale ridge, meteor crater, dragon shrine, amethyst fangs, battle ruins, slayer camp, dragon gate |
| Fairy | the Fairy Castle | mushroom ring, flower meadow, cherry grove, wishing well, fairy houses, rainbow arch, sweet grove, moon garden, giant stump, maypole, gem garden, tea party, fountain court |
| Rock | the Monolith | mesa, stone arch, balanced rocks, canyon, boulder field, stone quarry, cave mouth, fossil dig, stone circle, zen garden, totem poles, cliff houses, watch ruin |
| Poison | the Venom Spire | toxic pools, spore forest, mangrove bog, spider den, alchemy lab, gas vents, giant cauldron, herb garden, boardwalk, frog pond, trash heap, sludge falls, swamp hut |
| Steel | the Steel Citadel | gear works, foundry, rail yard, radar station, crane dock, turbine field, bunker, pipe maze, solar field, searchlight tower, robot yard, suspension span, boiler room |

Each Charter lays the roster out afresh (`atlas/ExpeditionLayout`, seeded by the Charter's id): every island reachable, a few
loops, the camp (arrival and way home) at the south, the finale as many bridges away as any island is. The ground is built
from when the portal opens (`atlas/AtlasExpedition`): old blocks cleared, islands set a strip per tick, then bridges, about 7
seconds in all; a player who steps in sooner is held until it is done. One expedition is built at a time.

The other 7 types lead to the plain test island. Every island has its own biome and an unseen barrier fence; fire and fall
damage are off for players there, so Fire's lava and magma are scenery (no road crosses lava, and nothing flammable stands
within three blocks of it). Blocks that keep what is put in them (campfires, furnaces, barrels, chests) are not used in the
builds and cannot be used there, so nothing a traveller leaves is lost when the ground is cleared. Time of day is fixed per
dimension, so there are three atlas worlds: `ascensionlib:atlas` (night; the plain island, Electric, Dragon and Steel), `atlas_day` (Grass, Water, Ice, Fairy, Rock) and `atlas_dusk` (Fire, Ghost, Poison).
`/ascend admin charter visit <type>` goes to a type's ground without a Charter, with a new layout each time.

Every island is checked when it is generated (`tools/atlas_grass.py` `walkable`, run by each type's script) and again by
`AtlasIslandsTest`: every dock and point of interest can be walked to from the camp and back, every block id is real, and each
island has at least four wild spots of open flat ground, seven or more blocks from a dock. Water-types stand on sand, because
wild spots are dry ground only (water spots are a possible later change). `tools/atlas_preview.py` draws a top-down sheet of a
type's fifteen islands (`python atlas_preview.py fire out.png`), with wild spots in red and docks in white.

Electric is built of waxed copper (so it never weathers), lightning rods, glass and amethyst on tuff, with an `electric_spark` particle in its biome; crystals stop a body, so no wild Pokemon is set down in one. Ice is bright: snow, packed and blue ice, spruce and stone brick, with a `snowflake` particle in its biome. Nothing there can melt (no plain ice or snow layers, only soul lanterns for light) and roads are stone brick, since ice is slippery. Ghost is a haunted archipelago at dusk: podzol and mud ground, mossy and cracked stone brick, dark oak, purple glass, candles and pumpkins, with a slow `soul` particle in its biome. Nothing there holds items or burns (soul lanterns, candles and jack o'lanterns only; cobwebs hang above head height). The finale is the Bell Tower, a ruined belfry with a stair up its flank to the boss ledge. Dragon is a mountain lair under the night sky: blackstone and deepslate ground, obsidian and crying obsidian, purpur, bone, gold and amethyst, with a slow `portal` particle in its biome. Nothing holds items and nothing burns (no fire or lava; shroomlight, end rods and crying obsidian give the light). The finale is the Dragon's Roost, a tall spire with a stair to the boss ledge and a crown of gold and bone. Fairy is a pastel storybook country on the day world: grass and moss, cherry wood and blossom, pink, white and sky-blue concrete and wool, quartz and pearlescent froglight, with drifting `cherry_leaves` in its biome. Nothing holds items or burns (froglight, lanterns and end rods give the light). The finale is the Fairy Castle, a pink-banded white tower with a stair to the boss ledge and small turrets on bridges. Rock is a canyon country on the day world: banded terracotta, red sandstone, granite, andesite and stone brick. Nothing holds items or burns, there are no ores (a placed ore could be mined for an item) and no sand or gravel on show (they fall); the light is lanterns and torches. The finale is the Monolith, a banded stone spire with a stair to the boss ledge and a granite boulder balanced on top. Poison is a toxic swamp at dusk: mud and moss, purple and green clay, mangrove, mossy stone brick and verdant froglight, its pools turned the colour of poison by the biome's water colour, with drifting spores. Nothing holds items or burns; there are no berry bushes (they can be picked), no brewing stands, and no slime or honey (they bounce and stick). The finale is the Venom Spire, a banded purple tower with a stair to the boss ledge and a spotted mushroom cap. The roster and sky maps are `Map.ofEntries` from here on, since `Map.of` stops at ten pairs. Steel is a lit industrial yard under the night sky: smooth stone, andesite, iron and gray and white concrete, with sea lanterns in every frame and a slow `white_ash` particle. Nothing there holds items or burns: no furnaces, anvils or ores, and the crucible in the Foundry is black stone under orange concrete rather than lava. The finale is the Steel Citadel, a riveted tower with a stair to the boss ledge, a mast and a ring of lamps. Still to do: the other seven types' expeditions. The page is in the Snobblemon GUI (`tools/gen_ui_atlas.py`, art
`tools/atlas_art.py`) and needs Snobblemon Client 2.28.0 for the sideways-panning area; deploy all three jars together.

### The Director (concept, not built)

The fixed fifteen-island expedition is to become a generated one. A Charter's seed rolls five dice: a map **layout** (8 shapes), three **regions** each with a **habitat** worked out from species base stats, a **contract** (7 goals; the hunt is one), 2 to 3 **rumors** (optional side objectives) and one **twist**. Tier sets the size (proposed 20, 30 and 45 isles). The habitat of a region is the targeting: its wild spots draw mostly from it. The full board, with three concept maps for each of the 18 types, the Survey Card, the dials and the Party Planner, is `docs/concepts/charter-expeditions-concepts.html`. Build order: the Director, a Fire slice, island kits, the Atlas UI, then the rest. Open calls are listed at the foot of the board. Nothing in this section is built.

### The wild Pokemon

Arriving on an expedition starts a run (`atlas/ExpeditionWilds`). The Charter's wild count of Pokemon of its type are set on the islands,
one on each before any island has two, none at the camp. They are drawn from the species that spawn in the wild (no Legendary, Mythical,
Ultra Beast or Paradox), common 60, uncommon 28, rare 10, ultra-rare 2, a species at most three times, each at a level from 50 to 100. The
places are the walkable open ground the type's generator finds (`data/ascensionlib/atlas/<type>_spots.json`). The Charter's rarity is
their profile tier (two half tiers to a tier; a half left over is a coin toss for each). They stay until caught or knocked out, are put
back if they wander more than 20 blocks, and go when their owner takes the way home. `admin charter visit grass` hunts as a Charter with
no modifiers: 20 wild, 5 catches, ordinary rarity.

#### Threat model: the hunt
- **Inputs:** balls thrown (right-click, or in a battle), Poke Rods, commands that bring a player in or take one out.
- **Client sends:** nothing of its own; Cobblemon's ball throw.
- **Exploits considered → mitigation**
  - Two balls in the air for the last catch → a catch is reserved when a ball's result is rolled, and given back if the ball vanishes.
  - A captured Pokemon also saved with its chunk after a crash, or wilds left from an old run → each carries its run's tag and is removed
    as it loads unless that run is running. Runs are in memory only.
  - A wild made twice → each is set down once and never again.
  - Another player brought in by command → only the run's owner can capture its wilds.
  - Extra Pokemon from the open world → no natural spawning and no Poke Rod in the atlas worlds.
- **Accepted risks:** a restart or crash ends every run; the Charter is already used, and the player is not repaid. Another player on the
  islands could knock a wild out.

#### The hunt: tracks and a Quarry

A Grass run has one Quarry. Three tracks stand on three different islands (never the camp's or the Quarry's, at each island's landmark place); the
owner reads one by standing next to it, in any order. The clues come in reading order: how its name starts and how long it is, which way it lies and
about how far, and the island it waits on. The third also sets the Quarry down (until then it is not in the world). Gold beams mark unread tracks
and a red one the Quarry, glowing once out; all of it is sent to the owner alone. Wilds that rate Epic or better sparkle in their rarity colour for
the owner, within 32 blocks. The Quarry is a rare or ultra-rare spawn species at level 100 (never Legendary or Mythical) whose rating is never below
Rare on a tier I Charter and Epic on a higher one: a lower draw is raised to the floor, a higher one stands, so the odds of the rarest are what the
tier gives. The floor is a mark on the Pokemon next to its tier mark (`ascensionlib_rarity_floor`), so the Scouter, the battle and the capture agree.
It has a catch of its own on top of the Charter's, so a spent Charter can still land it. Catching or knocking it out lights the star (the portal no
longer does), with a title, once; leaving, the night ending, a fled Quarry or a restart leave the star dark and the Charter spent. Spooked never
scares the Quarry; a Skittish Quarry lasts twice the turns.

#### Threat model: the Quarry and the star
- **Inputs:** walking up to a track, balls and battles against the Quarry, leaving, a restart.
- **Client sends:** nothing of its own. A track is read by the server seeing the owner's position; the Quarry's rarity comes from the server.
- **Exploits considered → mitigation**
  - Lighting a star without finishing → the star is lit by the server callback when the run itself saw the Quarry caught or beaten, and the
    store refuses an unknown star or type; the portal's step-through lights nothing for an expedition.
  - Lighting it twice, or running the callback again → one operation ID per Charter; a repeat changes nothing.
  - Two balls both catching the Quarry's own catch → one reservation, as for the Charter's catches; given back if a ball vanishes.
  - Reading a track twice or another player's, or skipping a clue → each is read once, by the owner, and the clue is the next in line.
  - The Quarry set down early or twice → it joins the waiting wilds only when the last track is read, and a wild is set down once.
  - Spooked scaring away or Skittish ending the Quarry too soon → neither can scare it; Skittish takes twice as long.
  - A floor that makes the rarest odds likelier → it raises a lower draw and never redraws (tested: the same Pokemon are Radiant with or without it).
  - A knocked-out Quarry paying twice → once finished it is finished; the Charter's catches are counted separately.
- **Accepted risks:** another player on the islands could knock the Quarry out (the owner's star still lights); a restart or crash loses the
  hunt and the Charter is not repaid; the Quarry's catch can be thrown for even with no Charter catches left, by design.

#### The hunt panel and markers (Field journal)

The owner sees the hunt on a right-edge panel (the tower tracker's plum and gold, mockup `docs/concepts/hunt-tracker-concepts.html`, option A): the star and
type, the Quarry's name as far as it is known (first letter and length once the first track is read), its rarity floor and level, three track rows
(read: green tick and the clue; next: the island, distance to the nearest 5 m and a compass way; unread: "?"), the Quarry's distance and way once it is out,
the catches as pips, the Short Night's clock, and a star line (dark, lit, or the Quarry got away). It is a HUD layer of the Snobblemon GUI (page
`ascensionlib_hunt`, layout `tools/gen_ui_hunt.py`, view `HuntViews`), opened by the run on its first send and updated at most once a second, only when it
changed. A player without the Snobblemon Client (2.27 or newer) has no panel and the chat lines say the same. It needs the Snobblemon Server jar with the
page; without it the layer simply does not open.

The world markers: an unread track is a gold shaft (bright foot, pale top) with a ring turning on the ground, the Quarry a red one with a small gem of dust in
its floor's rarity colour over it and the glow, and reading a track bursts a ring and rays. All are particles sent to the owner alone, redrawn every 4
ticks (a dust speck lives about a second), thinner for players on calm effects. Not built: the paw icon and the distance label over a track (the panel
carries the distance) and a floating "Quarry" label.

#### Threat model: the hunt panel
- **Inputs:** none: the panel has no buttons and sends nothing back.
- **Client sends:** nothing. The server decides what each row says.
- **Exploits considered → mitigation**
  - Reading the Quarry's name from the data → the species is never in it; only the letter slots the first clue earned (first letter, length). Tested.
  - Reading a track's position early → only the nearest unread track's island, distance (to 5 m) and compass way go out, which its beam already shows.
  - A modified client faking a read or a catch → there is no message to fake; a track is read by the server seeing the owner.
  - Packet spam → one update a second at most, only when the JSON differs, capped in length, and nothing at all for a player who is not in the run's dimension.
- **Accepted risks:** a modified client could draw the panel more informatively than shown (it holds nothing more than the owner was told).

#### The modifiers' costs

The run takes the whole `CharterRun`, so each cost below applies to a Charter that rolled it. The player is told them on arrival.

| Modifier | In the run |
| --- | --- |
| Thin Herd | Fewer wilds are set down |
| Few Balls | Every ball that leaves the hand counts, hit or miss, in a battle or out. At the limit a right-click is refused and the ball is kept |
| Spooked | A wild knocked out in battle, or a ball that hits a wild and fails, takes others with it: ones not yet set down first, then those farthest from the player (never the wild the ball was thrown at) |
| Skittish | A wild that has fought that many turns, added up over every battle, breaks off and is gone. A ball that hits it and fails outside battle is a turn too; in battle the throw already is one |
| Short Night | Counted from arrival, with warnings at 5 minutes, 1 minute and 10 seconds. Then the battle stops and the wilds go; the player walks out |
| Blind | Scouting costs two Scouters, or only five different wilds can be scouted, or none. Asked inside `ScoutEncounters.use`, so every way of scouting obeys it |

- **Threat model: the costs**
  - A ball that was never counted (thrown after the limit by another route) → it cannot capture.
  - Leaving a battle before a Skittish wild flees → its turns are kept.
  - Logging out to stop the Short Night clock → the clock runs on the server whether the player is there or not.
  - A scared-off or fled wild whose chunk was unloaded → remembered, and removed when it loads.
  - Catching without ever battling, to dodge Spooked and Skittish → a ball that hits and fails counts for both, once it has broken open (so the
    message does not give away the result while it shakes). A ball that hits nothing counts for neither.
  - **Accepted:** hitting a wild in the world scares nothing, and pays nothing. A Master Ball never misses, so it never pays either cost.

**Not built:** the uniques, the boss and the Catalyst drop. All or Nothing gives its doubled catches without its cost, and a boss chance on a
Charter does nothing. Do not give Charters to players before these are built.

Removing the mod's atlas dimension again (rolling back the jar) logs one "Failed to decode value" error at start; the world still loads.

### The models

With the server resource pack (Polymer), the device is a floating isle holding an opened Ball with the star chart in its mouth, and the portal
is a ring of eight carved stones round a window onto the far isle. The window, runes and crystals take the Charter's colour. Without Polymer
both fall back to vanilla blocks. The source is `tools/atlas_model.py` (geometry and paint); `tools/atlas_blockbench.py` builds it in
Blockbench and saves `art/blockbench/atlas_*` and `charting_atlas.*`, which `tools/build_resourcepack.py` copies into the pack.

Each part that moves is its own model on its own item display (`atlas/AtlasModels`): the lid, stars and shards bob, the globe, orbit and
window swirl turn. The grey parts are on `leather_horse_armor` so the display's dye colours them (model numbers 8301 to 8316, frozen).

**The painted Ball.** An item display's faces are lit by the way they look: tops 1.0, north and south 0.74, east and west 0.5, undersides
0.4. The Ball's paint is the colour to be seen on a smooth glossy sphere, divided by the light each face will get, so steps come out
alike. Paint alone cannot hide sideways slivers across a voxel ball's front, so the placed Ball is built of twelve-sided layers (a turned
face is lit as it was before its turn). The lid's lean is its display's, not the boxes'. A device facing east or west takes a second
picture (`<part>_side`), a shade dimmer. The item in hand and inventory is still the blocky voxel model.

The gate is two blocks wide. It stands two blocks from the atlas, beside it first, and faces the way the atlas does (`AtlasPortals.spot`).
