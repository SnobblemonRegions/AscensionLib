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
- The materials have no loot table and no row on the wallet page. Three things drop them (`domain/v1/CharterDrops`, paid by `charter/CharterMaterials`),
  always as voucher items. A new drop joins the player's first batch of that material, so inks from different drops stack together:

  | From | Surveyor's Ink | Cartographer's Seal | Black Ink |
  |---|---|---|---|
  | Celestial boss, small | 1 | 10% | 5% |
  | Celestial boss, medium | 2 | 25% | 15% |
  | Celestial boss, large | 4 | 1 | 50% |
  | Prestige reward box | 3 | 1 | 25% |
  | Vault of a Nether or End place | 1 | 10% | 5% |
  | Hidden chest of such a place | 20%: 1 | | |

  Such a vault also holds a tier 1 Route Charter 5% of the time, of one of the place's own types (`docs/EXPEDITIONS-DESIGN.md`). **These numbers await the owner.**

  Every player a celestial boss pays rolls their own. A prestige from the Constellation page opens its box on the spot; a player is paid at most three
  a week (UTC, from Monday). An admin's `/snobbleprestige prestige` pays none.

  - **Threat model: the chests of the places** (`payPlaceChest`)
    - Opening a chest again, or a crash between its loot and this payment -> one operation for each chest and player; the next opening finds the same answer.
    - Taking the ink without the fight -> a vault opens only once its boss is beaten; a hidden chest needs no fight, so it holds one ink in five and no Charter.
    - **Accepted:** every new place pays again, so exploring pays; each vault costs a boss of level 58 to 62.
  - **Threat model: the materials**
    - A payout repeated, or repeated until it drops more → one store operation for each boss and player, and the roll is settled by the store's secret.
    - One rank of a Pokemon prestiged twice (a rollback, a trade back) → the box is keyed on the Pokemon and the rank, whoever holds it.
    - Prestiging only for the boxes → three a week. A crash or a repeat uses none up.
    - Boxes past the limit by passing Pokemon to a friend → the friend spends one of their own three, and the Pokemon had to climb to 100 again.
    - Offline, a full inventory or a crash → the rows are in the store first and are handed over when there is room.

The Charting Atlas and the expeditions of all eighteen types are described below. Players reroll, upgrade and
corrupt their Charters on the Atlas's Craft tab. Not built: the Field Kit. Nature, ability and size targeting are for later. The draft that came first is `docs/CHARTERS-HUNT-DRAFT.md`.

## Tooltips

"You face, you get": one row per thing the run takes, with what it pays on the right and four bars for the level. Modifier names are not shown.
The Charter and its three materials use the same table. The server cannot restyle the tooltip box, so the icons, chips and row stripes are
glyphs in the resource pack font `ascensionlib:tooltip` (tools/tooltip_art.py; charter/TooltipLine places them). A player without the server
pack sees missing-character boxes. A new type, outcome or long wording needs `CharterTooltipTest` to pass: it fails when a row's words collide.

## Threat model

- **Inputs:** operator commands (give, reroll, upgrade, corrupt), the Atlas's Craft tab, and a run's entrance.
- **The client sends:** for a command, nothing but the command. From the Craft tab: an operation id, the Charter's id and revision, the action, and the
  place of the modifier to keep. The Charter and its materials are found in the server's own inventory.

| Exploit | What stops it |
| --- | --- |
| A copied Charter (creative, a dupe bug, a restored backup) | Both copies name one row, so they are one Charter. A change to either changes it (the other keeps old text); once used, neither works |
| A forged item with made-up modifiers | The item's text is never read back. An id with no row is refused |
| A repeated or replayed request | One operation ID, one result; the same ID with a different request is refused |
| Confirming against an older Charter than the one shown | Every change names the revision it saw |
| Rerolling for free with copied or spent materials | Materials are voucher batches, burned in the same transaction as the change |
| Predicting a roll, or picking an operation ID that rolls well | The store's secret is mixed into every roll, and the page learns the result only after it is saved |
| Quitting or crashing to take back a bad roll | The row and the burned materials are saved before the page or the item changes |
| Gambling again on a corrupted or destroyed Charter | The row refuses every further change |

**Accepted:** a crash after the store commits and before the world saves the player's inventory can return the spent material items to the
inventory. Their batches are already burned, so they buy nothing. A run's entrance must take the row as used before it opens anything.

## Charting Atlas

A placed device (`station/Station.ATLAS`) opens the page `ascensionlib_atlas`: 18 stars in three
tiers on the player's own sky (`domain/AtlasRules`). A Charter set in a star opens a portal beside the device for that player only, for two
minutes. Stepping through lights the star in the Charter's type colour; a portal nobody stepped through returns the Charter (on close,
expiry, logout or restart). A Charter's tier must be at least the star's, and a star is reachable from home or from a lit star.

**One Atlas serves everyone.** It stands at spawn. Nobody crafts it, and only an operator places it (`/ascend admin charter atlas` gives one) or
picks it up. Each player who opens it has their own stars. Every portal stands in the same place, and only its owner sees it, hears it or can step
through, so any number are open at once. By default that place is beside the Atlas; an operator standing within 24 blocks can choose another with
`/ascend admin charter atlas portal` (its front faces the operator's back), and `portal reset` undoes it. The parts of a portal are displays that
answer `broadcastToPlayer` for the owner alone and are never saved; if their chunk goes, they are drawn again within a second. The way home leads
back to where the player stood. With vanilla spawn protection on, only operators can click blocks near the world spawn, the Atlas included.

**The first Charter:** the first celestial boss a player is paid for leaves them a tier 1 Route Charter of any type, once ever
(`payFirstCharter`, called by `AscensionRewards.settleMeteor`). Someone whose share of the damage was too small for Star Cores gets it from the
next one instead.

**Later Charters:** every finished map pays one (below), and every celestial boss leaves each player it pays a tier 1 Route Charter one time in four
(`payCelestialCharter`), the first boss included. That is the way back in for someone whose last run failed. The daily World Boss drops none.

**While a season runs** (off by default):
- A meteor boss drops a Charter 15, 30 or 60 times in 100 for a small, medium or large one, instead of 25.
- The Atlas, crafting, the free Charter and the legends ask for level cap 85 on every request and at the portal, season or not.
- The first Charter has the type its owner picked. A person hands it over at cap 85 (`AtlasPortals.claimFirstCharter`), or the first celestial boss
  after the pick does. Both are the same payment, so there is one.
- Below cap 85 a meteor pays one Star Core, eight times ever, and no Charter or material (`AscensionRewards.settleMeteor` with caps).
- The Atlas page is told which parts to draw (`AtlasTabs`); no request is refused for a part that is not drawn.
- The torn Charter (`TornCharters`) is a small trip from cap 32 on: five isles, six wilds, three landmarks and a prize. It is not an item. Its Pokemon are
  rolled once for each player and saved whole, one of them may be kept, ever, and it closes when the prize is caught or beaten.
- The second torn Charter opens at cap 52 from week 3 on: seven ice isles, eight wilds, three tracks and a prize, the only one that may be kept. Its short way
  north is shut until its far side is reached by the long way. What each holds is in `TornKind`, the ground in `TornIsles`.

- **Threat model: the shared Atlas and the first Charter**
  - Walking into someone else's portal → a portal only takes its owner.
  - A second first Charter, by more bosses or a repeated payout → the operation ID is made from the player alone.
  - A celestial payout repeated until it drops one → the roll is settled by the boss's id, the player and the store's secret.
  - Tagging a celestial boss for the Charter → a player under a quarter of an even split of the damage is paid nothing.
  - Being offline or full when it is paid → it waits in the store and is handed over at login or when there is room.
  - A player taking the Atlas away, or placing one of their own → refused without operator rights; a sneaking click opens the page.
  - **Accepted:** a new account can earn one first Charter. It is tradable like any other.

Every type's Charter leads to an **expedition**: 28 to 50 connected isles. Fifteen of them are the type's landmarks, one structure each
(`data/ascensionlib/structure/atlas/<type>/`, written by `tools/atlas_<type>.py`); the rest are wild isles made for that Charter (`atlas/IsleForge`).
Each type has a roster (`atlas/ExpeditionLayout.ROSTERS`): a camp, a finale and thirteen themed islands. How they are laid out, what is asked of
the player and what else is there is the Director's work (below).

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
| Normal | the Grand Market | barn, campground, clock square, covered bridge, duck pond, picnic hill, ranch, schoolhouse, signpost hill, sunflower rows, village green, wheat fields, windmill |
| Fighting | the Grand Dojo | bamboo court, banner court, boulder yard, champion's statue, gong tower, log run, meditation garden, rope bridges, sparring ring, stone lanterns, tatami hall, training posts, waterfall shrine |
| Ground | the Sand Palace | bone field, buried temple, cactus garden, clay pits, dig camp, drill site, dry riverbed, hoodoo grove, mud village, oasis, painted hills, sandstone arch, termite mounds |
| Flying | the Cloud Temple | airship, balloon dock, bird houses, cloud bank, feather nest, glider ramp, kite field, perch spires, pinwheel meadow, sky lighthouse, weather station, wind chimes, windsock hill |
| Psychic | the Mind Spire | chess garden, crystal ball, eye gate, floating cubes, hourglass, hypno spiral, impossible stairs, levitating stones, mirror pool, moon arch, prism hall, star dial, telescope hill |
| Bug | the Queen's Hive | ant hill, beetle statue, bramble maze, butterfly house, cocoon grove, dewdrop meadow, fallen trunk, giant flowers, honeycomb wall, leaf bridge, mushroom logs, silk looms, web gallery |
| Dark | the Midnight Keep | alley ruins, black lake, broken moon, crow roost, eclipse altar, lamp street, masked statues, obelisk row, shadow market, smugglers' cove, sunken cells, thorn gate, velvet theatre |

The ground is built from when the portal opens (`atlas/AtlasExpedition`): old blocks cleared, isles set a strip per tick, then bridges, in about 15
seconds; a player who steps in sooner is held until it is done. One expedition is built at a time. Landmark files and wild isles are made ready off
the server thread, and the atlas worlds are kept out of Project Fusion's list of placed blocks (`mixin/ProjectFusionPlacedMixin`): that list grew
with every expedition and froze the test server for seven seconds when it was read back. The slowest tick of a first expedition is now about 20 ms.

Every island has its own biome and an unseen barrier fence; fire and fall
damage are off for players there, so Fire's lava and magma are scenery (no road crosses lava, and nothing flammable stands
within three blocks of it). Blocks that keep what is put in them (campfires, furnaces, barrels, chests) are not used in the
builds and cannot be used there, so nothing a traveller leaves is lost when the ground is cleared. Time of day is fixed per
dimension, so there are three atlas worlds: `ascensionlib:atlas` (night), `atlas_day` and `atlas_dusk` (which type is where: `AtlasIsland.DESIGNED`).
`/ascend admin charter visit <type>` goes to a type's ground without a Charter, with a new layout each time.

Every island is checked when it is generated (`tools/atlas_grass.py` `walkable`, run by each type's script) and again by
`AtlasIslandsTest`: every dock and point of interest can be walked to from the camp and back, every block id is real, and each
island has at least four wild spots of open flat ground, seven or more blocks from a dock. Water-types stand on sand, because
wild spots are dry ground only (water spots are a possible later change). `tools/atlas_preview.py` draws a top-down sheet of a
type's fifteen islands (`python atlas_preview.py fire out.png`), with wild spots in red and docks in white.

Electric is built of waxed copper (so it never weathers), lightning rods, glass and amethyst on tuff, with an `electric_spark` particle in its biome; crystals stop a body, so no wild Pokemon is set down in one. Ice is bright: snow, packed and blue ice, spruce and stone brick, with a `snowflake` particle in its biome. Nothing there can melt (no plain ice or snow layers, only soul lanterns for light) and roads are stone brick, since ice is slippery. Ghost is a haunted archipelago at dusk: podzol and mud ground, mossy and cracked stone brick, dark oak, purple glass, candles and pumpkins, with a slow `soul` particle in its biome. Nothing there holds items or burns (soul lanterns, candles and jack o'lanterns only; cobwebs hang above head height). The finale is the Bell Tower, a ruined belfry with a stair up its flank to the boss ledge. Dragon is a mountain lair under the night sky: blackstone and deepslate ground, obsidian and crying obsidian, purpur, bone, gold and amethyst, with a slow `portal` particle in its biome. Nothing holds items and nothing burns (no fire or lava; shroomlight, end rods and crying obsidian give the light). The finale is the Dragon's Roost, a tall spire with a stair to the boss ledge and a crown of gold and bone. Fairy is a pastel storybook country on the day world: grass and moss, cherry wood and blossom, pink, white and sky-blue concrete and wool, quartz and pearlescent froglight, with drifting `cherry_leaves` in its biome. Nothing holds items or burns (froglight, lanterns and end rods give the light). The finale is the Fairy Castle, a pink-banded white tower with a stair to the boss ledge and small turrets on bridges. Rock is a canyon country on the day world: banded terracotta, red sandstone, granite, andesite and stone brick. Nothing holds items or burns, there are no ores (a placed ore could be mined for an item) and no sand or gravel on show (they fall); the light is lanterns and torches. The finale is the Monolith, a banded stone spire with a stair to the boss ledge and a granite boulder balanced on top. Poison is a toxic swamp at dusk: mud and moss, purple and green clay, mangrove, mossy stone brick and verdant froglight, its pools turned the colour of poison by the biome's water colour, with drifting spores. Nothing holds items or burns; there are no berry bushes (they can be picked), no brewing stands, and no slime or honey (they bounce and stick). The finale is the Venom Spire, a banded purple tower with a stair to the boss ledge and a spotted mushroom cap. Steel is a lit industrial yard under the night sky: smooth stone, andesite, iron and gray and white concrete, with sea lanterns in every frame and a slow `white_ash` particle. Nothing there holds items or burns: no furnaces, anvils or ores, and the crucible in the Foundry is black stone under orange concrete rather than lava. The finale is the Steel Citadel, a riveted tower with a stair to the boss ledge, a mast and a ring of lamps. The page is in the Snobblemon GUI (`tools/gen_ui_atlas.py`, art
`tools/atlas_art.py`) and needs Snobblemon Client 2.28.0 for the sideways-panning area; deploy all three jars together.

### The Director

A Charter's id is the seed of its expedition (`atlas/AtlasDirector`), so a Charter is the same trip for whoever holds it, and rerolling its modifiers
never changes its map. The Charter is named for its map from the moment it is rolled. The seed settles, each from a stream of its own:

- the **map**, one of the type's three: a shape, three regions with a habitat each, and a mechanic no other map has;
- the **contract**: the one the map is known for two times in five, else any other;
- the **twist**, one of those that suit the map and the contract;
- two or three **rumors**, of those that can happen there;
- the **layout** (`atlas/ExpeditionLayout`): every isle can be reached without a secret, and whatever opens a gate stands on ground already open.
  Tests check this for every map (`ExpeditionLayoutTest`, `ExpeditionRulesTest`).

Every Charter is big, about 43 isles, whatever its tier. In a region, 70 in 100 wilds are drawn from its habitat (`atlas/Habitats`: the best third or so of the
type at speed, bulk, Attack or Sp. Atk; or by line: first stage, last stage, does not evolve, has a second type).

A run (`atlas/ExpeditionRun`) is made of parts, one each for the contract, mechanic, twist and rumors, which hear of what happens and may take places,
put up sites or shut bridges. Things to do are done by standing at them; there are no buttons and nothing to click.

| Type | Map | Shape | Known for | Mechanic | Regions (habitat) |
|---|---|---|---|---|---|
| Normal | Crossroads Fair | Lattice | Census | Bounties | Square (sprout), Stalls (hybrid), Bandstand (lone) |
| Normal | The Old Highway | Spine | Migration | Rest stops | Tollgate (sprout), Long Mile (swift), Lookout (elder) |
| Normal | Meadow Commons | Archipelago | Census | Herds | Common (sprout), Hedgerow (bulwark), Hill (elder) |
| Fire | The Sunken Caldera | Ring | Beacons | Vents | Rim (swift), Magma Shelf (striker), Cinder Core (elder) |
| Fire | The Ember Road | Tiers | Hunt | Ashfall | Ashfoot (sprout), Switchbacks (bulwark), Summit (elder) |
| Fire | The Forge Drift | Lattice | Census | Plates | Foundry (bulwark), Slag Sea (swift), Smithy (hybrid) |
| Water | Tidewrack Reef | Split | Migration | Tide | Shallows (sprout), Kelp Deep (bulwark), Wreck Gap (hybrid) |
| Water | The Sunken Spires | Tiers | Beacons | Bubbles | Surface (swift), Drowned Streets (sage), Abyss (elder) |
| Water | A Thousand Lanterns | Archipelago | Survey | Currents | Harbour (sprout), Lantern Isles (sage), Open Sea (swift) |
| Electric | Thunderhead Front | Spine | Hunt | Storm front | Calm (bulwark), Squall (swift), Eye (striker) |
| Electric | The Grid | Lattice | Beacons | Rails | Substation (bulwark), Rail Loop (swift), Mainframe (sage) |
| Electric | Static Dunes | Split | Survey | Charge | Dune Sea (swift), Coil Fields (striker), The Gap (lone) |
| Grass | The Canopy Crown | Tiers | Hunt | Vines | Forest Floor (sprout), Mid Canopy (swift), The Crown (elder) |
| Grass | Mossbound Ruins | Lattice | Den | Thorns | Garden (sprout), Cloister (bulwark), Sanctum (sage) |
| Grass | The Bloom Procession | Spiral | Census | Seasons | Spring (sprout), Summer (striker), Autumn (elder) |
| Ice | Glacier Fall | Tiers | Gauntlet | Slides | Summit (elder), Slide (swift), Basin (sprout) |
| Ice | The Whiteout | Archipelago | Survey | Whiteout | Drift Isles (sprout), Shelter Row (bulwark), Ice Floe (lone) |
| Ice | Aurora Shelf | Ring | Hunt | Aurora | Shelf (bulwark), Aurora Edge (sage), Frozen Lake (hybrid) |
| Fighting | Dojo Mountain | Tiers | Gauntlet | Masters | Foot Dojo (sprout), Hall of Fists (striker), Summit Dojo (elder) |
| Fighting | The Arena Ring | Ring | Beacons | Bracket | Stands (sprout), The Pit (striker), Champion's Gate (elder) |
| Fighting | Training Grounds | Lattice | Survey | Par time | Warm-up (sprout), Obstacle Run (swift), Sparring Yard (bulwark) |
| Poison | Miasma Marsh | Archipelago | Survey | Gas | Reeds (sprout), Gas Flats (sage), Toadstool Row (hybrid) |
| Poison | The Alchemist's Spire | Tiers | Beacons | Vats | Cellar (sprout), Laboratory (sage), Observatory (elder) |
| Poison | Toxic Sluice | Spine | Migration | Barges | Headwaters (sprout), The Sluice (swift), Outfall (bulwark) |
| Ground | The Sinkhole Strata | Tiers | Hunt | Shafts | Topsoil (sprout), Clay Layer (bulwark), Deep Rock (elder) |
| Ground | Dune Sea | Archipelago | Migration | Shifting sands | Dune Edge (sprout), Shifting Sands (swift), Oasis (sage) |
| Ground | Cavern Web | Lattice | Beacons | Glow trail | Mouth (sprout), Galleries (bulwark), The Deep (elder) |
| Flying | Skyreach | Tiers | Migration | Wind lanes | Low Cloud (sprout), Jet Stream (swift), High Aerie (elder) |
| Flying | Cloud Archipelago | Archipelago | Survey | Dissolve | Cumulus (sprout), Cirrus (swift), Storm Anvil (striker) |
| Flying | The Aerie | Spiral | Hunt | Launch nests | Down (sprout), Feather Ring (swift), Crown Nest (elder) |
| Psychic | The Mirror Isles | Split | Hunt | Mirrored | Looking Glass (sage), The Reflection (sage), The Seam (lone) |
| Psychic | The Mind Palace | Lattice | Beacons | Mind pads | Memory Hall (sprout), Puzzle Wing (sage), The Core (elder) |
| Psychic | Astral Drift | Archipelago | Survey | Low gravity | Nebula (sprout), Starfield (swift), Eclipse (elder) |
| Bug | The Hive | Lattice | Census | Hex doors | Brood (sprout), Honeycomb (bulwark), Queen's Cell (elder) |
| Bug | Mycelium Web | Spiral | Migration | Silk | Outer Web (sprout), Silk Roads (swift), Spinner's Hub (hybrid) |
| Bug | Canopy Swarm | Tiers | Hunt | Swarm | Roots (sprout), Branches (swift), Swarm Heights (striker) |
| Rock | The Canyon Run | Spine | Migration | Rockfall | Rim (swift), Cave Shortcuts (bulwark), Mesa End (striker) |
| Rock | Mesa Steps | Archipelago | Hunt | Crumble | Low Mesa (sprout), Arch Row (striker), High Mesa (elder) |
| Rock | The Fossil Dig | Lattice | Den | Dig sites | Topsoil (sprout), Strata (bulwark), Bedrock (elder) |
| Ghost | The Lantern Moor | Spiral | Beacons | Lantern paths | Outer Moor (sprout), Lantern Walk (sage), The Heart (elder) |
| Ghost | Manor of Doors | Lattice | Hunt | Doors | Foyer (sprout), Gallery (hybrid), Attic (elder) |
| Ghost | Seance Isles | Archipelago | Census | Seance | Graves (sprout), Circle (sage), Mist (swift) |
| Dragon | Roost Peaks | Tiers | Gauntlet | Updrafts | Foothills (sprout), Scale Ridge (striker), The Roost (elder) |
| Dragon | Graveyard of Wyrms | Ring | Hunt | Ribs | Spine Road (bulwark), Rib Arch (striker), The Skull (elder) |
| Dragon | The Hoard Vault | Lattice | Survey | Greed vault | Antechamber (sprout), Vault (hybrid), Throne (elder) |
| Dark | The Shadow Market | Lattice | Survey | Lights out | Lit Lanes (sprout), Back Alleys (hybrid), The Dark Stall (lone) |
| Dark | Nightfall Spire | Tiers | Gauntlet | Nightfall | Dusk (sprout), Gloaming (sage), Midnight (elder) |
| Dark | Smugglers' Coves | Archipelago | Hunt | Signals | Harbour (sprout), Coves (hybrid), Black Tide (swift) |
| Steel | The Foundry Works | Lattice | Beacons | Conveyors | Loading (sprout), Assembly (bulwark), Furnace Hall (striker) |
| Steel | Citadel Siege | Crown | Gauntlet | Siege gates | Outer Ward (sprout), Inner Ward (bulwark), The Keep (elder) |
| Steel | Scrapyard Sea | Archipelago | Hunt | Crane | Scrap Shore (sprout), Crane Row (swift), Wreck Heap (hybrid) |
| Fairy | The Moonlit Ring | Ring | Census | Fairy rings | Meadow (sprout), Glen (sage), The Court (elder) |
| Fairy | Cloud Court | Tiers | Gauntlet | Rainbow stairs | Terrace (sprout), Gallery (hybrid), Throne Room (elder) |
| Fairy | The Storybook Wood | Spine | Hunt | Riddles | Once Upon (sprout), The Twist (hybrid), Happily (elder) |

| Contract | Prize | Goal |
|---|---|---|
| Hunt | Quarry | Read the tracks, then find the Quarry |
| Census | Paragon | Catch or beat different species of one habitat |
| Beacons | Warden | Beat each beacon's guardian, then the Warden |
| Migration | Herd leader | Cut off a travelling herd before it leaves |
| Gauntlet | Champion | The Champion waits; the clock is short |
| Survey | Quarry | Stand at every landmark to chart the map |
| Den | Den heir | Find the hidden den and beat its guardian |

| Twist | Rule | | Rumor | What it is |
|---|---|---|---|---|
| Moonless | Wilds show only as sparkles until you are close | | Crystal | A wild sealed in crystal. Beat its guard to free it |
| Stampede | Wilds never stand in one place for long | | Distortion ring | Step in, and three rarer wilds gather |
| Fog of War | No distances and no far beams | | Wanderer | It never stays long. Catch it before it goes |
| Echoes | A beaten wild returns once elsewhere, stronger | | Shrine | Wait a minute in quiet, and learn where to look |
| Rising front | The element sweeps one region after another | | Lost cub | A lone young wild. Fight it and it runs |
| Wild weather | Storms bring rarer wilds and poor sight | | Hidden isle | A bridge that shows itself later on |
| Longest day | Twice the time, half the wilds, each rarer | | Watchtower | From the top, every sparkle shows for a minute |
| Glass bridges | A bridge breaks behind you, and mends in time | | Glyph trail | Three glyphs on three isles open a fourth |
| Mirror | Every direction you are told is the wrong way round | | Elder guardian | Something old and strong keeps a landmark |
| Silent run | Clues are written on signs, not told to you | | Weather vane | Turn the storm on one region or another |

The prize has a catch of its own; catching or beating it lights the star. One bonus catch can be earned in a run, whatever is found; a second find
that would pay one shows every rare wild for a minute instead.

#### The chart, the dials and the party plan

Setting a Charter in a star unrolls its **chart** (`atlas/SurveyCard`, mockup `docs/concepts/atlas-screens-concepts.html`, Map B): the isles, regions and habitats, the contract, the
twist and what the run takes. The first rumor is told; one Surveyor's Ink reads each of the others. A hidden isle is on the chart only once its rumor
is read, and the prize's species and place are never in the message.

Three **dials** are set on the chart and last as far as the portal. The middle changes nothing, and each way takes for what it gives:

| Dial | One way | The other |
|---|---|---|
| Wilds | Wide: a fifth more wilds, 40 in 100 of the habitat | Narrow: a quarter fewer, 90 in 100 |
| Reach | More isles: five or so more, and an 18 minute clock | More time: a clock is 1.4 times as long, on about 28 isles |
| Stakes | Gentle: half a rarity tier less, scares less, more patient, a lower floor for the prize | High: one tier more, scares one more, a 12 minute clock |

The **party plan** (`atlas/PartyPlan`) has six places: Lead (swift), Wall (bulwark), Hitter (striker), Caster (sage), Wildcard (hybrid) and Ace (elder). A
player picks a type and a habitat for each; it names the maps and the region that have it, and carried Charters that fit get a gold mark.

#### The Craft tab

The Atlas page's second tab changes a Charter the player carries. On the left are the Charter, what its run holds and one row per modifier; on the right
are the three changes, each with its cost and how much of it the player carries.

- **Reroll** (1 Surveyor's Ink) rolls every modifier again. **Keep** marks one to leave alone, for 2 ink. The map never changes.
- **Upgrade** (1 Cartographer's Seal) adds a tier and a modifier, up to tier III.
- **Corrupt** (1 Black Ink) shows its odds, read from the rules it rolls with, and asks once more before it gambles.

After a change the page shows what each number gained or lost. A change that is not possible says why on its button.

- **Threat model: the Craft tab**
  - A double click or a repeated request → one operation ID, one change, one payment. An old revision is refused and costs nothing.
  - A kept place that does not exist → refused by the rules, or read as "keep none" at the plain price. Neither keeps anything for less.
  - Changing a Charter that is not carried, is corrupted, is destroyed or is at the top tier → refused, and costs nothing.
  - Changing it from afar → the player must stand by the Atlas, alive, and every request has a rate limit.
  - Units made or lost when a drop joins an earlier batch → both batches change in one commit, and a drop is moved only once (tested).
  - **Accepted:** a stack is one batch, so copies made with some other dupe bug could use up the units of the player they came from, or of whoever
    they traded with. No extra unit can ever be spent.

#### Threat model: the Director, the chart and the plan
- **Inputs:** where the owner stands, balls and battles; from the page: a Charter's id and revision, a star, three dials, a seat, type and habitat.
- **Client sends:** choices only. What a run is comes from the Charter's id on the server; anything that is not a place of a dial is its middle.
- **Exploits considered → mitigation**
  - Rolling the map again by rerolling modifiers → the map comes from the id, which never changes.
  - Dials that only give → each costs something (tested), none touches how many may be caught, and a clock is only made shorter by stakes.
  - Farming rumors for catches → they share one bonus catch a run. Contracts, rumors, twists and mechanics pay in catches, rarity, sight or
    time; none gives an item or currency.
  - Crossing a gate without opening it → no elytra, riding, ender pearls, chorus fruit, tridents, wind charges, buckets or Poke Rods in the
    atlas worlds (creative excepted). Falling returns the player to the entrance of the last isle they stood on, never to one they had not reached.
  - Being locked in or out → whatever opens a gate is on open ground, moving bridges never cut an isle off, and the void leads back to the last isle, or to
    camp when no way off that isle is open.
  - Standing on a pad during a battle, or for someone else → pads answer the owner only, and not while they battle.
  - Ink taken twice or for nothing → the store burns the vouchers and counts the rumor in one step; a repeated request or an old revision pays nothing,
    and it is refused when everything is read. The items shrink only after that, on the same tick.
  - Reading what was not paid for → unread rumors are a count in the message, and the hidden isle is left out of the map (tested).
  - The same map's regions seen without paying → by design: a map is the same on every copy, so hiding it would only make players look it up.
  - Page spam → every request has a rate limit and must come from beside the player's own open Atlas.
  - A mass of blocks from many expeditions → one is raised at a time, a few thousand blocks a tick.
  - The plan as a store of junk → six rows a player, and only real types and habitats are written.
- **Accepted risks:** a player can read their Charter's twist and contract before using it, and sell the ones they do not want; that is the trade the
  design wants. A restart ends a run; the Charter comes back only if nothing had been taken from it (see "Falling, leaving and restarts").

### The wild Pokemon

Arriving on an expedition starts a run (`atlas/ExpeditionWilds`). The Charter's wild count of Pokemon of its type are set on the islands,
one spread by how crowded the plan makes each region, none at the camp. They are drawn from the species that spawn in the wild (no Legendary,
Mythical, Ultra Beast or Paradox), mostly of the region's habitat, a species at most three times, each at a level from 50 to 100. The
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
- **Accepted risks:** a restart or crash ends every run, and one that had taken anything is not repaid. Another player on the islands could knock a
  wild out.

#### Falling, leaving and restarts

- **A fall or a death** puts the player back at the entrance of the last isle they stood on, healed after a death. On a Short Night it costs 15 seconds
  of the clock while the hunt is on.
- **Bridges** are walked faster than isles, and so is an isle the player has been to before; the speed goes at the end of the run. Walking costs no
  hunger.
- **A bridge that is not there** says why to whoever walks up to it, and for how long: the tide, a rockfall, a gate, bridges that move. A shuffle leaves
  the bridges at the player's own isle standing.
- **Pads, barges and doors** that carry someone wait at the far end until they have stepped off, so no ride leads straight into the next.
- **The way home** takes two seconds of standing in it while there is still something to stay for, because it ends the run.
- **Short Night's clock** stands still while the owner is in a battle.
- **Winning** opens a gate home beside the player, so nobody walks back to the camp.
- **Leaving** the atlas world any other way for about five seconds ends the run and clears the hunt panel.
- **Arriving** says one line; hovering `[Map rules]` shows the rest. The hunt panel counts the wild Pokemon left.
- **When the night ends** the wilds, the boss and an open contract go, but the run stays until the player leaves: its bridges still move, and the gate
  home opens beside them.
- **A server restart or crash** gives the Charter back if nothing had been taken from the run, and brings the player home.

**Threat model: the Charter given back**
- **Inputs:** a server stop. **Client sends:** nothing.
- Taking something and hoping for a restart → a catch, a knockout, a drop, a finish, a loss or leaving spends the Charter for good in the store
  (`settleAtlasRun`).
- Being paid back twice → the row in `atlas_runs` is deleted in the commit that returns the Charter, and the operation ID covers a repeat.
- Logging out of a poor run to wait for the nightly restart → five minutes offline spend the Charter too.
- Two items for one Charter after a crash rolled the inventory back → none is handed over while the player carries that Charter.
- Wearing a wild down with a sword or fire, so that a contract waits for one that is gone → a run's wilds take no damage outside battle.

#### The Hunt contract: tracks and a Quarry

A Hunt has one Quarry. Three tracks stand on three different islands (never the camp's or the Quarry's, at each island's landmark place); the
owner reads one by standing next to it, in any order. The clues come in reading order: how its name starts and how long it is, which way it lies and
about how far, and the island it waits on. The third also sets the Quarry down (until then it is not in the world). Gold beams mark unread tracks
and a red one the Quarry, glowing once out; all of it is sent to the owner alone. Wilds that rate Epic or better sparkle in their rarity colour for
the owner, within 32 blocks. The Quarry is a rare or ultra-rare spawn species at level 100 (never Legendary or Mythical) whose rating is never below
Rare on a tier I Charter and Epic on a higher one: a lower draw is raised to the floor, a higher one stands, so the odds of the rarest are what the
tier gives. The floor is a mark on the Pokemon next to its tier mark (`ascensionlib_rarity_floor`), so the Scouter, the battle and the capture agree.
It has a catch of its own on top of the Charter's, so a spent Charter can still land it. Catching or knocking it out lights the star (the portal no
longer does), with a title, once; leaving, the night ending or a fled Quarry leave the star dark and the Charter spent; a restart leaves it dark too. Spooked never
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
  hunt, and the Charter too once anything was taken; the Quarry's catch can be thrown for even with no Charter catches left, by design.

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
| Short Night | Counted from arrival, with warnings at 5 minutes, 1 minute and 10 seconds. It stands still in a battle. At the end the wilds go and a gate home opens beside the player |
| Blind | Scouting costs two Scouters, or only five different wilds can be scouted, or none. Asked inside `ScoutEncounters.use`, so every way of scouting obeys it |

- **Threat model: the costs**
  - A ball that was never counted (thrown after the limit by another route) → it cannot capture.
  - Leaving a battle before a Skittish wild flees → its turns are kept.
  - Logging out to stop the Short Night clock → the clock runs on the server whether the player is there or not.
  - A scared-off or fled wild whose chunk was unloaded → remembered, and removed when it loads.
  - Catching without ever battling, to dodge Spooked and Skittish → a ball that hits and fails counts for both, once it has broken open (so the
    message does not give away the result while it shakes). A ball that hits nothing counts for neither.
  - **Accepted:** hitting a wild in the world scares nothing, and pays nothing. A Master Ball never misses, so it never pays either cost.

#### What a corruption does to a run

Every Charter that survives a corruption has one of four uniques; an Evened one has its own cost as well. Each is told on arrival and heads "You
face" on the chart. `ExpeditionUniques`, and `ExpeditionStalker` for the hunter.

| Corruption | In the run |
| --- | --- |
| One Throw | Every wild is Epic or better. A ball that hits a wild and breaks open costs it: it flees, in a battle or out, the prize too. A guardian stays, because a gate or a contract waits on it, but can then only be beaten. A ball that hits nothing costs nothing |
| Lone Hunter | The first Pokemon in the party that can fight is the hunter for the whole run, and is named. A battle is sent with it alone, and refused when something else leads. Shinies are three times as likely |
| All or Nothing | Catches are doubled, and taken into keeping as they land. They come back when the run ends, or at the next login. If the whole team is knocked out they are gone; the run goes on. Breaking off a fight (running, walking off, logging out, a warp) ends the run with what it holds |
| Hunted | A level 100 hunter, Legendary or better and two tiers up, from the quarter of the type's grown species that hits hardest, sets out after a minute from the far end of the map, an isle every 12 seconds, with a heartbeat and its distance from three isles away. On the player's isle it is announced, walks up and starts the battle itself. If it wins or the player gets away it is whole again and back in two minutes. Beaten once, it is gone. It never comes to the camp and leaves alone whoever rides, fights or fought in the last ten seconds |
| Evened | The player's Pokemon fight without traits, Hauntings, Imprints or stars, and at no higher level than the wild they face. Wilds keep theirs |

- **Threat model: the corruptions**
  - All or Nothing, trading, selling or storing a catch before a loss → it leaves the player a tick after it lands and is a row in `atlas_stakes`.
  - All or Nothing, a copy from a crash → the row says "returned" before the Pokemon is given. A crash in between loses one, and the row still has
    it for an operator for 30 days. A held row can never be written over, and can be returned or lost once.
  - All or Nothing, leaving a fight that is being lost → allowed, and it costs the rest of the run. It never leaves the run going.
  - A full party and PC → the catch stays held and is offered at the next login.
  - Lone Hunter, a swapped party or another way to start a fight → judged on the team Cobblemon is about to send, whatever started it.
  - One Throw, a second ball in the air → refused from the moment the first one's result is rolled.
  - Hunted, catching the hunter → it is not one of the run's wilds, and only those can be caught. Wearing it down over many short fights → it heals
    each time it slips away.
  - **Accepted:** a Master Ball never misses, so it never pays One Throw's cost. An All or Nothing player may let a Short Night end a losing fight.

**Evened's level cap** (`level_cap`, `applyLevelCap` in `ascension-fx.js`) lasts for the battle only. A Pokemon above the wild's level gets the level
and stats it would have at that level. Its HP numbers stay its own, because Cobblemon writes them back to the Pokemon afterwards; what it takes is
put on the scale of its larger pool, so a hit costs it the same share of its health as it would at the cap. Drain, recoil, Leech Seed and Counter
are scaled the same way. Against a level 100 boss or hunter it changes nothing.

#### What a beaten wild drops

One beaten wild in about seven (15%) drops an **Imprint Shard**, the Season Design Bible's "Charter Catalyst". Caught, scared and fled wilds drop
nothing, and neither do the boss, the hunter or an operator's visit. Only as many wilds as the Charter holds can pay, the prize among them. The
shard is handed over like any wallet voucher: as an item, or straight into the wallet when the player already carries one or has no free slot.

- **Threat model: the shards**
  - Beating more wilds than the Charter holds (Echoes, herds, guardians) → the extra ones pay nothing.
  - Going in again, or a payout repeated → one store operation per wild number per Charter (`shard|<charter id>|<n>`).
  - Working out beforehand which wild pays → the roll is mixed with the store's secret.
  - A crash or logging out after the drop → the voucher is a row in the store first, and is handed over later.
  - Copied shards → each is one unit of its batch, so a copy deposits nothing.
  - **Accepted:** when the store fails, that wild's drop is lost; it is logged and the player is told.

#### The boss

A run has a boss as often as its Charter says: 5%, 10 more for each rarity tier above the first and 3 for each modifier level, 50% at most. A
Hunted run has none, because its hunter is the boss. Rolled as the run begins, never more than one. `ExpeditionBoss`, `ExpeditionCrown`, `BossMind`,
`battle/BossCrown`, and `applyBoss` in `ascension-fx.js`.

A Starcrowned Pokemon is fought by chasing it. It is level 100, Legendary or better, two tiers up, and picks its moves with Cobblemon's strong AI.

- **The crown:** three stars, each a third of its health. When one goes out the bout is over, and it flees about three bridges to an isle that can be
  walked to. The panel, a title and the hint line say where.
- **Winded:** whoever reaches it in time (15 seconds and 25 more for each bridge) fights it winded: a stage down
  in both defences.
- **Guards:** it halves the type of move that hurt it most in each bout.
- **The hide:** one move takes at most 12% of its health. Nothing passes a star's third, and nothing knocks it out before its last star.
- **Losing or leaving a bout:** it gets back what it lost in that bout. Stars that are out stay out.
- **The stars in the world** are item displays (`crown_star`, `crown_star_out`: `leather_horse_armor` models 8321 and 8322) that circle its head.
  Without Polymer they are particles.

**Every finished map pays a new Charter** of any type and of its own tier (`AtlasPortals.payMap`), at the moment the star lights: when the contract's
prize is caught or beaten. A lost run pays none, and neither does an operator's visit.

The boss and the hunter drop the same, once per Charter, and only on a run from a real Charter: a new Charter of any type, **one tier above the run's**
(tier III again at the top), and one time in three a Cosmic Candy. No crafting items. This comes on top of the map's own Charter.

A **Cosmic Candy** (`charter/CosmicCandy`) is a voucher item, tradable, never deposited. It feeds a prestiged Pokemon below level 100 a tenth of all
the experience to level 100. Nothing multiplies that, and the level cap applies. On a fresh climb the first one is worth about 45 levels, because
low levels need so little.

- **Threat model: the boss, its drops and the candy**
  - Catching it → it is not one of the run's wilds, so no ball holds it.
  - One-hit moves, poison, Perish Song, Destiny Bond → stopped at the star's third in the battle script.
  - Wearing it down over many fights → a bout that is left or lost is healed.
  - A nickname that reads like "crown loses a star!" → Cobblemon's server cuts nicknames at 12 characters, too few for the line that is read.
  - Someone else fighting it → a battle without the run's owner is refused.
  - Its body going in a fight (the player falls off the isle and the ground unloads) → after three seconds the battle is stopped and it is set down again.
  - Two payouts from one Charter, by the hunter and a boss or by going in again → one store operation per Charter (`boss|<charter id>`).
  - Being paid for a map twice → one store operation per Charter (`map|<charter id>`), apart from the boss's.
  - Being paid without finishing → only the server's own finish pays: leaving, the night ending, a fled prize or a restart pay nothing.
  - Working out the drop beforehand from the Charter's id → the roll is mixed with the store's secret.
  - A full inventory, logging out or a crash after the win → both drops are rows in the store first, and are handed over when there is room.
  - Copied candies → each is one unit of its batch, taken in the store before any experience is given.
  - A choice made on an old screen (Pokemon traded, stored or at 100, candy gone) → everything is looked up again when the answer arrives.
  - A candy to get past the level cap → the experience goes the usual way, and a candy that would not fit whole is refused and kept.
  - **Accepted:** Charters no longer run out for a player who finishes their maps, and each boss leaves a spare. Every one still costs a whole run, and
    a failed run loses its Charter.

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
