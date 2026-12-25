# Expeditions: structures with something to do

Status: **2026-12-23: the Meridian Gate, the Hollow Moon, the Cinder Colosseum, the Lost Ark, the Dragon's Rest, the Hanging Foundry, the Emberwing Roost, the Starfall Observatory, the Chorus Worldtree and the Mirrored Temple, all ten, are built, played through in a client and merged.** 2026-12-24: the owner made the Nether places rarer and the End places a little more common, and approved three for the overworld: the Midnight Carnival and the Tidelight (merged) and the Sleeping Colossus (built). The owner approved the
ten mocks' gameplay plan the same day and added: players must know what to do when they arrive. The same day the owner set the loot rule
below: each place has its own pool, and none of the laboratories'. The owner has approved the Gate's and the Moon's trainer levels and one
spacing for the five Nether places and one for the five End places. **The loot amounts and the Ark's, the Rest's, the Foundry's, the Roost's, the Observatory's, the Worldtree's, the Temple's, the Tidelight's and the Colossus's own numbers are provisional.**

## What every expedition has

1. **Enemies:** trainers that spot and challenge (the laboratories' `GarrisonRuntime`), and a boss.
2. **One main objective** in a few steps. Finishing it opens the vault.
3. **Loot chests** on the way, personal to each player.
4. **One puzzle** whose clues are all inside the structure.
5. **Two or three hidden chests.**

Rules that hold for all of them:

- **Progress is per player.** Nobody can solve it for the next visitor, or lock them out.
- **The reward checks progress, not walls.** Players dig, so a door is scenery; the vault asks whether this player has finished the objective.
- **Nothing outside the structure is ever needed.** The expeditions have nothing to do with the laboratories: no shared story, loot or clues.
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

## Loot

Owner, 2026-12-23: every place has different loot, so players seek each one out and get excited when they see it, and none of it is the laboratories'.

- **No item, TM or card pack is in two pools.** `tools/expeditions/loot.py` holds all the pools and refuses to write them if one is shared.
- **Vanilla items to match** (owner, 2026-12-23): ingots, gems and the like, different in each place (`vanilla` in `loot.py`).
- **No wallet currency, Project Fusion items or Field Research** from these chests. The owner wants Route Charter materials in some of them, and rarely a
  Charter: that needs the Charter system, so it is built (numbers approved the same day, for the overworld places on 2026-12-25) on `feature/expedition-charters` and goes live with it.
- The chat says what a place is known for on arrival, and again at the briefing post.

| Chest | Holds |
|---|---|
| Crate (on the way) | 1-2 of the place's common things, 1-2 of its vanilla items |
| Hidden | 2 rare things, 1 common, 1-2 vanilla, and a card pack half the time |
| Vault | always one prize, one of the place's four TMs and a card pack; 2-3 rare things, 2-3 vanilla; a 10% chance of the jackpot |

| Place | Vault prizes | TMs | Card packs | Jackpot | Vanilla items |
|---|---|---|---|---|---|
| Hanging Foundry | Metal Alloy, Magmarizer, Auspicious or Malicious Armor, Cherish Balls | Flash Cannon, Iron Head, Heavy Slam, Steel Beam | steel | Netherite Ingot | iron and copper ingots, coal, iron blocks, anvils, netherite scrap |
| Cinder Colosseum | Choice Band/Specs/Scarf, Life Orb, Focus Sash, Assault Vest, Weakness Policy | Close Combat, Swords Dance, Bulk Up, Drain Punch | fighting | Ability Patch | golden carrots, arrows, spectral arrows, gilded blackstone, shields, gold blocks |
| Dragon's Rest | Dragon Scale, Old Amber, Jaw and Sail Fossils, fossilized Drake and Dino | Draco Meteor, Outrage, Dragon Dance, Earth Power | dragon, rock, ground | 2 Ancient Debris | bones, bone blocks, raw gold, diamonds, dragon's breath, brushes |
| Emberwing Roost | Fire Stones, Flame Orb, Heavy-Duty Boots, Oval Stone, Razor Claw | Brave Bird, Flare Blitz, Heat Wave, Roost | fire, flying | Lucky Egg | blaze rods, feathers, magma cream, fire charges, eggs, glowstone |
| Meridian Gate | Beast Balls, Reaper Cloth, Dusk Stones, Terrain Extender, Ability Shield | Trick Room, Shadow Ball, Poltergeist, Phantom Force | ghost, electric | Covert Cloak | ender pearls, obsidian, crying obsidian, quartz, redstone, ender chests |
| Starfall Observatory | Sun Stones, Wide Lens, Scope Lens, Star Sweet, Starf Berries | Meteor Beam, Psychic, Future Sight, Gravity | psychic | 3 Exp. Candy XL | lapis, bottles o' enchanting, end rods, tinted glass, spyglasses |
| Lost Ark | King's Rock, Deep Sea Tooth and Scale, Prism Scale, Masterpiece Teacup, 30-50 Relic Coins | Surf, Hydro Pump, Hurricane, Pay Day | water, ice | Elytra | gold ingots and nuggets, emeralds, leads, name tags, saddles |
| Hollow Moon | Moon Stones, Dream Balls, Whipped Dream, Sachet, Love Balls | Play Rough, Dazzling Gleam, Calm Mind, Misty Explosion | fairy | Ability Capsule | cookies, cake, slimeballs, calcite, sea lanterns, froglights |
| Chorus Worldtree | Leaf Stones, Adamant/Modest/Jolly/Timid/Bold Mints, Bright Powder | Leaf Storm, Giga Drain, U-turn, Solar Beam | grass, bug, poison | Leftovers | chorus fruit, golden apples, glow berries, honey, bone meal |
| Mirrored Temple | Scrolls of Darkness and Waters, Dawn and Shiny Stones, Destiny Knot, Link Cable | Dark Pulse, Foul Play, Role Play, Double Team | dark, normal | Mirror Herb | coal and quartz blocks, books, candles, soul lanterns, inks |
| Midnight Carnival | Thunder Stones, Electirizer, Throat Spray, Metronome, Big Malasadas | Thunderbolt, Volt Switch, Explosion, Metronome | generations 2, 5, 9 | Loaded Dice | firework rockets, gunpowder, pumpkin pies, note blocks, redstone lamps, jukeboxes |
| Tidelight | Ice Stones, Shed Shell, Safety Goggles, Galarica Wreath, Full Restores | Ice Beam, Blizzard, Waterfall, Flip Turn | generations 3, 6, 7 | Clear Amulet | dried kelp blocks, salmon, packed and blue ice, sponges, turtle scutes, tridents |
| Sleeping Colossus | Eviolites, Protectors, ancient Poke, Great, Ultra, Heavy, Feather, Leaden, Gigaton and Jet Balls | Earthquake, Stone Edge, Body Press, High Horsepower | generations 1, 4, 8 | Ancient Origin Ball | clay, raw copper and iron, moss, copper bulbs, emerald blocks, lodestones |

All of these pools are in the mod.

## The Meridian Gate

A ring gate between worlds stands in the Nether. Something came through, the ring burst, and its Director stayed behind to open it again.

| Step | The player does | What helps them |
|---|---|---|
| 1. Restart the generators (0/2) | Beats the technician at each generator, then uses its console | Both generators are lit towers seen from the pier; the consoles sparkle |
| 2. Find the gate's symbols (0/4) | Examines four survey marks around the site | The marks sparkle; the count is on the tracker |
| 3. Set the gate | Puts the four symbols in order at the gate console, a window with four dials | Symbols they have found are listed in the window, with their places |
| 4. Defeat the project lead | Battles the boss on the dais | The boss does not fight before the gate is set, and says so |
| 5. Open the vault | Opens the lockers in the control bunker | The bunker's lamp |

- **The code** is made from the gate and the player, so an answer posted in chat is no use to anyone else. A wrong setting costs nothing and says how many
  dials are right.
- **Hidden chests (3):** on a floating piece of the ring (needs a bridge or a flying Pokemon), under a trapdoor in the pier, and behind the west generator.

### Provisional numbers

| What | Now | From |
|---|---|---|
| Chests | 6 crates, 3 hidden, 1 vault | its own pool, see Loot |
| Guards (4) / technicians (2) / Director Voss | level 36-44 / 48-56 / 58-62, six Pokemon | the Security Lab's |
| Spacing (approved 2026-12-24) | shared by all five Nether places (`structure_set/nether_expeditions`): one per 64 x 64 chunks, never closer than 24. Measured with all five in, in new land: half of all random places are within 460 blocks of one of the five, nine in ten within 750; walking straight on, half of all players meet one within 2,800 blocks (a fortress: 1,600). At the first setting, 40 and 16, it was 1,000 blocks, more common than a fortress | new |
| Biomes | nether wastes, crimson forest, warped forest | new |

### How it is made

- `tools/expeditions/meridian_gate.py` writes everything: 42 tiles joined by jigsaw blocks, the empty marker tables, its loot (`loot.py`), the worldgen files and the trainers. It walks the
  finished build as a player on foot and refuses to write one where something cannot be reached (`--force` for the chest in the air).
- `domain/.../Expedition.java` holds the rules (steps, tracker, hints), `MeridianGate.java` this structure's steps and code. `ascensionlib/.../expedition/` does the rest;
  the trainers are the laboratories' `GarrisonRuntime`, the chests its `LabContainers`.
- A working block that is destroyed comes back within two seconds while a player is there, and a lost named trainer when somebody uses its console.
- Testing: `-Dascensionlib.testResearch=true` adds `/ascendtestplace show|things|forget|idle`. `/place structure` does not make a working Gate (the game records no
  structure for it): use `/locate structure ascensionlib:meridian_gate` in the Nether.

## The Hollow Moon

A cracked moon lies on its own island in the End highlands, with a town inside it. Raiders came through the crack to dig for moonstones; the townsfolk want
help, and the Moon Ball's guardian lets friends of the moon in.

| Step | The player does | What helps them |
|---|---|---|
| 1. Help the townsfolk (0/3) | Talks to Odile, Tobin and Wren, then beats the captain at the camp, beats the captain in the cave, finds three Cleffa in pink baskets, and goes back to each | Whoever wants something sparkles, and the baskets do; they say where to look; the tracker says "Go back to Odile" when a wish is met |
| 2. Set the four lights of the lake | Sets each light to a moon: new, crescent, half or full | Each of the three tells one light's moon; no two are alike, so the fourth follows. The wall under the balcony shows all four |
| 3. Face Guardian Selene | Battles her on the balcony behind the Moon Ball | She does not battle before the lights are set, and says so |
| 4. Open the vault | Crosses the bridge into the Moon Ball | |

- **The lights are personal.** Each player has their own answer, and sees the lights as they set them: the world keeps the dark new moon, and the lit cells are
  sent to that player alone. Four different moons in the wrong places are called wrong; there is no other penalty.
- **Order does not matter.** A captain beaten or a Cleffa found before anybody asked counts.
- **With both captains beaten** the raiders stop challenging that player.
- **Hidden chests (3):** in a crater outside, in the geode below the town, and on a shard in the air (needs blocks or a flying Pokemon).
- **Coming from any side:** the island's edge slopes down to lower ground, and a lit path runs round the foot of the moon to the stairs. The End's land may meet
  the island anywhere, so the stairs themselves can face the void.

| What | Now | From |
|---|---|---|
| Chests | 6 crates, 3 hidden, 1 vault | its own pool, see Loot |
| Raiders (4) / captains (2) / Guardian Selene | the Gate's levels | the Gate |
| Spacing (approved 2026-12-24) | shared by all End places (`structure_set/end_expeditions`): one per 32 x 32 chunks, never closer than 12, none within 6 chunks of an End City. Measured with all five in, in new land: half of all random places in the outer End are within 780 blocks of one of the five, nine in ten within 1,450; travelling straight on, half of all players meet one within 4,400 blocks (an End City: 1,600). At the first setting, 40 and 16, it was 8,200 blocks | new |
| Biome | End highlands | new |
| Wild Pokemon | cleffa, clefairy, lunatone (common), munna, minior (uncommon), clefable (rare) | new |

## The Cinder Colosseum

A ruined League arena on the lava sea of the soul sand valley, its Poke Ball floor split by lava. The Ember Cup is still fought here, and its four braziers
have burned cold and blue since the arena broke.

| Step | The player does | What helps them |
|---|---|---|
| 1. Win the Ember Cup (0/3) | Beats Duelist Kell, then Duelist Amara, then Duelist Rusk | Pip at the sign-up desk names the next round and where they stand; the tracker says "Round 2 of 3: beat Duelist Amara"; a duelist whose round has not come says so |
| 2. Read the old carvings (0/3) | Reads two tablets in the stands and one at the front of the arena | Each says which flame passes its fire to which, and shows the two colours with an arrow between them |
| 3. Rekindle the four braziers (0/4) | Lights Ember, Tide, Leaf and Spark in that order | A colour band on every pillar, lit so that it shows through the valley's fog; lit braziers burn orange. All four in a wrong order go cold together and say why; there is no other penalty |
| 4. Face Champion Vesna | Battles her in her box over the far gate | She does not battle before the cup is won and the flames burn, and says so |
| 5. Open the vault | Enters the trophy hall behind the box | |

- **The order is personal.** Three hand-offs between four flames give exactly one order. The panes and the lit flames are sent to that player alone; the world keeps
  grey panes and soul fire.
- **Lighting them in the right order without the carvings counts**, and settles the carvings too.
- **Hidden chests (3):** behind a stall under the stands, in an upper arch, and on the roof of the Champion's box (needs blocks or a flying Pokemon).
- **Lava:** nothing a player has to use may have lava within four blocks. The generator refuses to write the place otherwise.

| What | Now | From |
|---|---|---|
| Chests | 6 crates, 3 hidden, 1 vault | its own pool, see Loot |
| Fighters (4) / duelists (3) / Champion Vesna | the Gate's levels; one more middle trainer than the Gate, always fought one at a time | the Gate |
| Spacing | shared by all Nether places (`structure_set/nether_expeditions`), which the owner approved | the Gate |
| Biomes | soul sand valley and basalt deltas, where the Gate does not stand | new |

## The Lost Ark

An airship aground on an island in the End highlands, under a torn balloon painted like a Poke Ball. Sky pirates threw its crew off and cannot open its strongroom.

| Step | The player does | What helps them |
|---|---|---|
| 1. Beat the pirates' two mates (0/2) | Gunner Flint in the hold, Boatswain Brine on deck, in either order | First Mate Marin at the camp says who is where; the boarding stairs start beside the camp |
| 2. Find the pages of the captain's log (0/3) | One at the camp, one in the crew's cabin, one in the cabin at the bow | Each page is a lit console that sparkles until it is read; Marin repeats the pages already read |
| 3. Find the captain's key in the cargo | Searches one of twelve crates: three colours of cloth, four kinds of cargo | One page names the cloth, the other two say which cargo it is not, so exactly one crate fits. A wrong crate costs nothing |
| 4. Face Captain Sable | Battles Sable in the wheelhouse | Sable does not battle before both mates are beaten and the key is found, and says so |
| 5. Open the vault | Takes the wheelhouse stairs down to the strongroom | |

- **The crate is personal**, and so is the cloth: it comes off a searched crate for that player alone (`ArkVenue.uncover`), the world keeps its wool.
- **The crates do not open before the log is read**; they say so.
- **Hidden chests (3):** inside the balloon (up the mast), in the bilge under the hold, and in the mooring rock.

| What | Now | From |
|---|---|---|
| Chests | 5 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Pirates (6) / mates (2) / Captain Sable | the Gate's levels | the Gate |
| Spacing | shared by all End places (`structure_set/end_expeditions`), which the owner approved | the Moon |
| Biomes | End highlands | new |

## The Dragon's Rest

The skeleton of a dragon, 120 blocks from tail to snout, in a cavern of its own. Professor Odell was digging it up until poachers took over and began to sell it.

| Step | The player does | What helps them |
|---|---|---|
| 1. Beat the poachers' two foremen (0/2) | Trapper Thorne in the camp between the ribs, Digger Gall in the pit, in either order | Professor Odell at the tail says who is where |
| 2. Read the field notes (0/3) | One at the tail, one in the camp, one on the platform beside the neck | Each note is a lit console that sparkles until it is read; Odell repeats the notes already read |
| 3. Put the missing ribs back (0/4) | Takes a rib from its crate, carries it to one of four gaps in the left row of ribs, one at a time | The crates wear the rib's colour; Odell says where they stand. The gaps are numbered from the skull. The tracker names the rib in hand |
| 4. Face Boss Varga | Battles Varga between the jaws | Varga does not battle before both foremen are beaten and the dragon is whole, and says so |
| 5. Open the vault | Walks through the mouth to the throat | |

- **The order is personal.** Three notes give exactly one of the 24 orders. The ribs in the gaps, the emptied crates and the lit eyes are sent to that player alone; the world keeps its gaps
  (light blocks of level 10, and 11 for the eyes, mark the cells).
- **A wrong rib costs nothing**: ribs in the wrong gaps stay there and can be swapped. **The right order counts without the notes**, and settles them too.
- **Hidden chests (3):** inside the skull (over the cheek and in at the left eye), on the highest vertebra (up the dragon's back from the tip of its tail), and in a burrow off the pit.

| What | Now | From |
|---|---|---|
| Chests | 5 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Poachers (6) / foremen (2) / Boss Varga | the Gate's levels | the Gate |
| Spacing | shared by all Nether places (`structure_set/nether_expeditions`), which the owner approved | the Gate |
| Biomes | soul sand valley and nether wastes | new |

## The Hanging Foundry

A crucible as wide as a house hangs on four giant chains over the lava sea, and above it, from a crane, the greatest Poke Ball ever cast: bare grey metal, because nobody has dared to finish it.

| Step | The player does | What helps them |
|---|---|---|
| 1. Win the foremen's valve keys (0/3) | Foreman Bessa at the bellows, Foreman Tarn in the mould shop, Foreman Pike on the crane, in any order | The tracker names one who is left, the chat says where they are, and so does Apprentice Nell in the yard |
| 2. Read the work logs (0/3) | One in the office by the bridge, one in the crane's cab, one on the tapping floor under the ring | Lit consoles that sparkle until they are read; signs at both towers; Nell repeats the logs already read |
| 3. Pour the great Poke Ball | Opens four valves round the crucible in the order of the logs, all within 90 seconds | The pipes wear the valves' colours; the tracker counts the open valves and the seconds |
| 4. Face Forgemaster Hild | Battles Hild in the casting hall | Hild does not battle before the Ball is cast, and says so |
| 5. Open the vault | Walks through the door behind Hild | |

- **The logs are a schedule.** Each gives the minutes between two valves ("the Red Valve was opened 20 minutes after the Black Valve"). Three of them link all four valves, so they give one
  order, and any two leave a valve out. They never simply read out first to second to third to fourth. The order and the times are personal.
- **The pour runs against the clock**: 90 seconds from the first valve, about twice a walk in the longest order. A wrong order or a slow pour empties the mould and costs nothing else. The clock
  is a game tick in the save, so leaving does not stop it.
- **The Ball is coloured for its player alone.** It is built of four blocks nothing else near it uses (polished andesite, smooth stone, polished and chiselled deepslate), one for each valve's
  part, and `FoundryVenue` sends those cells in colour. Its middle is found from the chest inside it, so the structure's rotation does not matter.
- **Hidden chests (3):** inside the Ball (a hatch in the floor of the crane's cab; it stays shut until the Ball is cast), in a burst casting on the slag bank below the mould shop, and inside one
  of the two bellows, which is hollow at the back.
- **Nobody falls by accident.** `rails()` walks the build as a player would and fences every cell from which somebody could step or slip into lava or fall more than seven blocks, corners included.
- **Lit by blocks nobody sees.** The deltas' fog and dark stone swallowed the place in a client although the preview looked fine, so `glow()` hangs invisible light over every walkway and round the Ball.

| What | Now | From |
|---|---|---|
| Chests | 6 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Smelters (5) / foremen (3) / Forgemaster Hild | the Gate's levels | the Gate |
| Spacing | shared by all Nether places, which the owner approved | the Gate |
| Biomes | basalt deltas and nether wastes | new |
| Time for the pour | 90 seconds | new |

## The Emberwing Roost

A spire of basalt columns rises from the lava sea, and on its crown sits a bird with wings as wide as the spire. Its three eggs have gone cold, and it sleeps with every feathertip grey.

| Step | The player does | What helps them |
|---|---|---|
| 1. Beat the wardens of the spire (0/3) | Warden Petra on the first terrace, Warden Corin on the second, Warden Isolde in the Hatchery | One stair winds twice round the spire and passes all three; the tracker names the next, the chat says where they are, and so does Fenn in the camp |
| 2. Read the keepers' notes (0/3) | One on each terrace, one beside the Hatchery's door | Lit consoles that sparkle until they are read, each beside a warden; Fenn repeats the notes already read |
| 3. Warm the three eggs | Shares out four streams of lava with a heat of 1, 2, 3 and 4 | Lava runs under the copper grates to the egg a sluice points at; the tracker shows every egg's heat; an egg tells its heat and what was read about it |
| 4. Face Keeper Solenne | Battles Solenne in the nest | Solenne does not battle before the eggs are warm, and says so |
| 5. Open the vault | Walks down the steps behind Solenne | |

- **The notes are three small sums.** One gives an egg's heat outright, the other two compare eggs ("the Gold Egg needs 3 less heat than the Pale Egg"). All four streams must run, and only ways to share them
  out that no other way could be mistaken for are used, so three notes always give one answer and no single note does. Eggs, heats and notes are personal. A wrong try costs nothing.
- **The bird wakes for its player alone.** Its crest, eyes and feathertips are two kinds of dead coral, the eggs a third, and the beds under the grates a kind of deepslate for each stream. `RoostVenue` finds them by
  block and sends them alight. Each channel belongs to the egg nearest to it, so the structure's rotation does not matter.
- **Hidden chests (3):** in a cave behind the lavafall beside the stair (its way in is round the corner), in the warm spring above the Hatchery's window, and in the bird's heart, up the ladder between its tail
  feathers. The heart stays shut until the bird is awake.
- **The fog hides the bird from below**, so the gate at the camp is the bird in small with a Ball for its breast: whoever arrives knows at once what this place is about, and the real one comes out of the smoke
  on the way up.
- **Side ways in** lead over a bridge to each terrace, so whoever digs in from the side meets a briefing post as well.

| What | Now | From |
|---|---|---|
| Chests | 6 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Wingguards (6) / wardens (3) / Keeper Solenne | the Gate's levels | the Gate |
| Spacing | shared by all Nether places, which the owner approved | the Gate |
| Biomes | crimson forests and nether wastes | new |

## The Starfall Observatory

A domed observatory on its own End island, in the middle of three great orbits whose planets are Poke Balls. The orrery has jammed, and the sun in the open dome has gone out.

| Step | The player does | What helps them |
|---|---|---|
| 1. Power the dome (0/3) | Beats Astronomer Lyra, Castor and Mira, each at the foot of a pylon | A paved ring leads round the dome past all three; the tracker names the next, the chat says where they are; a pylon and its orbit light up for whoever has beaten its astronomer |
| 2. Study the star charts (0/3) | One in the hall beside the door, one in the round library behind the dome, one on the gallery | Lit consoles that sparkle until they are read; Tycho by the road repeats the charts already read |
| 3. Set the planets | Turns three gears on the gallery until the Poke, the Great and the Ultra Planet each stand in their constellation | The planets hang over the hall and move as the gears turn; the stars of every constellation read about shine; every turn says where the planets went and how many are in place |
| 4. Face Head Astronomer Altair | Battles Altair under the open dome | Altair does not battle before the sun shines, and says so |
| 5. Open the vault | Walks through the door of the round tower behind Altair, under the telescope | |

- **Every gear drags the next ring inside it along**, so the planets are set from the outside in: the Ultra Planet, the Great Planet, then the Poke Planet. The hints and Tycho both say so, and 21 turns are always
  enough. Three charts name three different constellations out of eight. Which chart shows which planet, and where it belongs, is personal. A wrong turn costs nothing.
- **The sun wakes for its player alone.** The world holds no planets, only their rings: `ObservatoryVenue` paints them where each player has set them. The suns are the only yellow terracotta, the constellations
  two blues in the hall's wall, and each astronomer's lamps a copper bulb of their own weathering, so the mod finds them by block and the structure's rotation does not matter.
- **The pylons carry the copper orbit.** It leans, so each pylon has its own height. The outermost orbit is broken where it hung over the road, or it would hide the dome from whoever arrives.
- **Hidden chests (3):** in the Ultra Ball on the outermost orbit, which can be walked from its broken end (steps lead up to it behind the student's camp), behind the telescope on the tower's roof (the ladder is
  at the back), and in the archive under the library, down a ladder behind the bookcase.

| What | Now | From |
|---|---|---|
| Chests | 6 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Stargazers (6) / astronomers (3) / Altair | the Gate's levels | the Gate |
| Spacing | shared by all End places, which the owner approved | the Moon |
| Wild Pokemon | Minior, Solrock, Elgyem, Staryu, Beheeyem, Metang | new |

## The Chorus Worldtree

One chorus plant the size of a hill on its own End island, with a village of round huts under Poke Ball roofs on its boughs. Its great flowers have forgotten how to bloom.

| Step | The player does | What helps them |
|---|---|---|
| 1. Beat the rangers of the tree (0/3) | Beats Ranger Hazel, Linden and Bramble, each on a deck of their own | One walkway leads round the trunk past all three to the crown; the tracker names the next, the chat says where they are |
| 2. Learn the villagers' tune (0/3) | Reads a verse of three notes on the music stand beside each hut | Lit consoles that sparkle until they are read; a verse is written in the chat and played note by note |
| 3. Ring the flower bells | Rings the red, gold, blue and white bell in the order of verse 1, then 2, then 3, on the bells' deck over the hanging bridge | The tracker shows which verse is next and what has been rung of it; the songbook on the deck and Clover by the road repeat what has been read |
| 4. Face Elder Yarrow | Battles Yarrow inside the great flower in the crown | Yarrow does not battle before the tree blooms, and says so |
| 5. Open the vault | Walks into the heart of the flower behind Yarrow | |

- **The tree answers whole verses, never single notes**, or nobody would have to learn the tune. A wrong verse costs that verse only. No two verses are alike and none is one bell three times over, so there are
  205,320 tunes; each player has their own.
- **The tree blooms for its player alone, a third with every verse:** first the flowers above the roots, then those half way up, then the crown. The flowers' hearts are three kinds of dead coral, one for each
  verse, and `WorldtreeVenue` finds them by block, so the structure's rotation does not matter. Nothing else in the plan may be made of them.
- **Hidden chests (3):** in a cave under the trunk, down a stair beneath the arched root at the back; in a hollow of the trunk, behind the vines beside the walkway between the first and the second deck; and in the
  flower behind the second deck, out through the vines at the back of Linden's hut and along the bough.

| What | Now | From |
|---|---|---|
| Chests | 6 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Bough Scouts (8) / rangers (3) / Yarrow | the Gate's levels | the Gate |
| Spacing | shared by all End places, which the owner approved | the Moon |
| Wild Pokemon | Oddish, Sewaddle, Combee, Roselia, Heracross, Tropius | new |

## The Mirrored Temple

A white temple stands on an island in the End. Its dark twin hangs upside down beneath it, and people walk on its ceiling. A rift of light joins the two.

| Step | The player does | What helps them |
|---|---|---|
| 1. Beat the guardians of both temples (0/2) | Beats Guardian Aviva in the white hall and Guardian Natan in the dark one, in any order | The tracker names who is left and where; the road ends at the white hall, and the rift stands in its middle |
| 2. Light the white lamps as the dark ones burn | Sees which of six lamps burn in the dark hall and lights the same six above, each right over its twin | Named signs under all twelve lamps; the tracker lists what is lit; the altar and Otto give the rule |
| 3. Face Oracle Hannah | Goes down again, through the gate that has opened | The tracker, a line in the chat, and Otto |
| 4. Open the vault | Walks past the Oracle to the chest under the great Poke Ball | |

- **Each player has their own pattern:** two to four of the six lamps burn below, which makes 50 patterns. A lamp is never called right or wrong, so the only way to know is to have been down there.
- **The gate is open air on the server** and only drawn shut for whoever has not solved the lamps: their own game keeps them out. The other way round, the server would push back a player who sees it open.
  Somebody who gets through anyway finds an Oracle who does not battle before the lamps agree. The gate's cells are the ones with hidden light level 9; nothing else near the vault may use that level.
- **The lamps' crystals are two kinds of dead coral**, one above and one below, and `TempleVenue` finds them by block round each lamp's console. Nothing else in the plan may be made of them.
- **The rift carries whoever leaps:** slow falling while they are in it, and a pool at the bottom should that ever fail. A stair winds round it for the way back.
- **Hidden chests (3): where the two temples do not match.** A doorway in the dark hall whose twin above is a blind arch; a hatch behind the white altar with a ladder down into the island, which the dark altar
  does not have; and the white temple's torn roof, which is whole below. Otto says that he has counted the stones and that the temples are not alike. Nothing else points at them.

| What | Now | From |
|---|---|---|
| Chests | 6 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Acolytes (8, 4 of light and 4 of shadow) / guardians (2) / Hannah | the Gate's levels | the Gate |
| Spacing | shared by all End places, which the owner approved | the Moon |
| Wild Pokemon | Eevee, Murkrow, Minccino, Girafarig, Inkay, Absol | new |

## The Midnight Carnival

A fair stands in the open plains, half its lamps dark: a Ferris wheel whose cars are Poke Balls, a coaster, a carousel and a big top that is shut. It is the first expedition of the overworld.

| Step | The player does | What helps them |
|---|---|---|
| 1. Win at the three stalls (0/3) | Beats Keepers Milo, Roxy and Trixie, in any order | The tracker names who is next, the colour of the stall and its side; Penny at the ticket booth says the same |
| 2. Clear the Voltorb Flip board | Walks on a board of five by five plates and turns over every 2 and 3 by crouching, but no Voltorb | Standing on a plate shows its row and its column; signs along two sides, and a console that lists all ten clues |
| 3. Face Ringmaster Barnaby | Walks into the big top, which has opened | The lamps come on all over the fair, fireworks, the tracker |
| 4. Open the grand prize | Walks past the Ringmaster to the chest between two golden Poke Balls | |

- **No board needs a guess.** `MidnightCarnival.deal` only deals boards that can be cleared by looking at one row or one column at a time. A Voltorb shows the whole lost board for four seconds and deals a new one; nothing else is lost.
- **Each player has their own boards,** drawn over plates that are really shut (green concrete round a verdant froglight). Whoever crouches is looked at every tick (`Venue.step`), or a quick crouch would be missed.
- **The big top is really open** and drawn shut, like the Temple's gate. Hidden light level 9 marks its doorway; nothing else may use it.
- **About 375 redstone lamps** are off in the world and drawn lit for whoever has cleared the board. The other half of the lights always burns, so the fair is seen from afar at night.
- **Hidden chests (3):** in the one car that fell off the wheel, inside the carousel's column with its way in at the back, and in the train that stopped at the top of the coaster, whose track can be walked.

| What | Now | From |
|---|---|---|
| Chests | 6 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Clowns (7) / keepers (3) / Barnaby | the Gate's levels | the Gate |
| Board | 6 Voltorb, three 2s, two 3s | new |
| Spacing | 128 chunks, at least 48 apart, shared by the overworld's places; to be measured again with each new one | new |
| Wild Pokemon | Voltorb, Ponyta, Drifloon, Mime Jr., Togedemaru, Rotom | new |

Measured 2026-12-24 from 49 points: half have a Carnival within 3,570 blocks, 90% within 5,320, the worst 6,960.

## The Sleeping Colossus

A stone giant leans against a hillside with moss on its shoulders and a cherry tree on its head. One hand lies open on the ground, the other rests on its knee, and between its feet is a court with a picture that has come apart.

| Step | The player does | What helps them |
|---|---|---|
| 1. Take back the picture's stones (0/3) | Beats Hunters Brannoc, Tamsin and Hedda, in any order | The tracker names who is next and where; Nesta in the court says the same |
| 2. Slide the picture together | Stands on a stone beside the gap and crouches | The action bar says of every stone whether it slides, the wall behind shows the picture upright, a drawing over the notes shows how it has to look |
| 3. Face Regigigas | Takes the stairs beside the court to the open seal | Eyes, seal and crack light up; the tracker; Chief Dagmar, hiding in the way in, says what it does |
| 4. Open the chest behind the heart | Walks round the turning heart | |

- **One way round.** Open hand, steps up the forearm, scaffold, shoulder, neck, shoulder, scaffold, hand on the knee, planks, and back at the stairs over the court. High edges have fences.
- **The sliding picture.** Three by three with one stone left out; four pictures. Every player starts exactly 12 moves from the end (`SleepingColossus.start`, from a table of every way the stones can lie), so no start is harder than
  another and none is hopeless. After 15 moves Nesta names the next stone to whoever asks, after 40 it sparkles by itself: nobody is stuck for good.
- **What is drawn.** The stones are block displays sent to one player (`Props`); all hang on one point, so a pushed one glides. The bulbs that light up are waxed oxidized copper bulbs, unlit in the world, and nothing else in the
  place may use them. The seal is really open and drawn shut: hidden light level 9.
- **The boss is a Pokemon** (`BossFight`). Regigigas starts alone, and below 90% health it calls Regirock to its side; when that falls Regice comes, then Registeel. Once Regigigas falls nobody else comes. Nothing in the fight can be
  caught, and it drops nothing. Every player battles a Regigigas of their own that only they see; for whoever has beaten it, it kneels (next point). The calling needs the Asymmetric Battles API 1.5.8 on the server and on the client,
  with `WILD_BATTLE_FORMAT` set to `SINGLES`; without it a player battles the four one after the other. The resource pack supplies the battle log's words for Slow Start, which Cobblemon lacks.
  `EngineGuard` keeps that mod's battle engine safe beside CobbleRaids and refuses any version that was not tested.
- **Regigigas gives its power** (owner, 2026-12-24: a legendary that cannot be caught must not be a letdown). Beaten, it kneels before the winner and says why no ball can hold it. The player looks at it and sends out a Pokemon with
  Cobblemon's own key (or right-clicks it with one already out), reads the offer, and right-clicks to accept: that Pokemon gets the Unique **Colossal Will**, which nothing else gives (see UNIQUES-DESIGN). The giant's eyes flare, and the
  first time ever for a player the server hears "Regigigas has acknowledged <player>". It waits for as long as the player likes, also after they leave.
  - One gift per player and Colossus (the gift's id is the place and the player, so a crash cannot give it twice), and one chosen Pokemon per player: accepting at another Colossus moves the power, and the offer warns which Pokemon loses
    it, and which Unique would be replaced. A Transcendent keeps it for good, so a later win may choose a new Pokemon.
  - It works only for the player who was chosen. Traded away it sleeps (also inside a Transcendent): no effect in battle, no fusing; the Dex says so. A Prism cannot change it.
  - **The first win ever also gives a trophy** (owner, 2026-12-24): Regigigas on one knee, a block tall, its seven eyes lit in the dark. The item names its owner and only they can place it, one at a time; it is not tradable in
    effect, and a stranger who picks one up can do nothing with it. The store owes the item until it is in the player's saved inventory (`station/Trophies`), so a crash or a full inventory loses nothing. A placed one is a barrier,
    which nobody can break, so anyone who may build there can take it down (sneak and right-click with an empty hand), and it then goes home to its owner. Claims decide first. If a player loses the item itself, an operator replaces it with
    `/loot give <player> loot ascensionlib:regigigas_trophy`; it becomes theirs when they place it. The model is `art/blockbench/regigigas_trophy.bbmodel` (`tools/trophy_art.py`, `tools/trophy_bake.py`).
  - It kneels in a pose Cobblemon ships but never uses; `resourcepack/assets/ascensionlib/bedrock/pokemon` turns it on. Without the pack it simply stands.
- **The ground is y 12 in the generator** and what lies below is cut off when it is written, so the giant's round limbs can reach into the earth in the plan.
- **Hidden chests (3):** behind its eyes, up a ladder at the nape; in the heel of the stretched leg; and at the end of a tunnel between its back and the hill.

| What | Now | From |
|---|---|---|
| Chests | 6 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Relic hunters (5) / named hunters (3) | the Gate's levels | the Gate |
| Regigigas / Regirock, Regice, Registeel | level 64 / 60 | new; the other leads have six Pokemon of 58 to 62 |
| Picture | 3 by 3, 12 moves away | new |
| Spacing | the Carnival's set, unchanged | the Carnival |
| Wild Pokemon | Geodude, Baltoy, Nosepass, Golett, Cranidos, Larvitar | new |

Measured 2026-12-24 from 98 points in two places: half have a Colossus within about 3,650 blocks, 90% within about 6,600, the worst 9,170. More biomes (swamp, cherry grove, wooded badlands) were tried and gave not one more.

## The Tidelight

A lighthouse stands on a rock in the deep sea, its lamp dark and a black-sailed boat at its jetty. Under it, on the sea bed, lies a hall of glass and copper with a pearl asleep in a giant shell.

| Step | The player does | What helps them |
|---|---|---|
| 1. Take back the lamp's lenses (0/3) | Beats Mates Gannet, Hollis and Dredge, in any order | The tracker names who is next and where; Cora on the jetty says the same |
| 2. Light the great lamp | Uses the console at the top of the tower | The lamp lights up, a beam sweeps over the sea and another falls down the glass pipe |
| 3. Carry the light to the pearl | Follows the stair down and turns four mirrors | A strip of sea lanterns on the floor, the light itself, and the tracker: "through 2 of 4 mirrors" |
| 4. Face Captain Morwen | Stands before the shell already, and battles once it has opened | |
| 5. Open the pearl's chest | Walks up the steps to it | |

- **The mirrors.** Each turns to the other three and to the pearl in turn. The light has to go through all four before the pearl, and three black sails hang across lines it may not take. `Tidelight.hall` only
  deals halls with exactly one way through. The keeper's notes name the sails, and every click says where the light ends now.
- **What hangs in the hall is drawn, not built.** Mirrors, sails and light are block displays sent to one player and never added to the world (`Props`): nothing to save, to tick or to clean up. What changes eases into its new
  place, so a beam swings when its mirror turns. The places on the plan are in `TideVenue` and in the generator; `faults()` checks that nothing stands between them.
- **The shell is really open** and drawn shut: hidden light levels 9 (pink) and 10 (white) mark its lid. The lamp is quartz in the world and drawn lit.
- **Water.** The plan leaves the sea alone wherever it builds nothing. Anything hollow below the sea's level that touches it would flood, so `faults()` refuses to write such a build.
- **Hidden chests (3):** behind the shell, in a cave at the back of the rock that is entered from the water, and in the air left in the cabin of a wreck on the sea bed.

| What | Now | From |
|---|---|---|
| Chests | 6 supply barrels, 3 hidden, 1 vault | its own pool, see Loot |
| Wreckers (6) / mates (3) / Morwen | the Gate's levels | the Gate |
| Mirrors | 4, with 3 sails | new |
| Spacing | 80 chunks, at least 32 apart, a set of its own (`ocean_expeditions`): a cell in the sea is no use to a place on land | new |
| Wild Pokemon | Wingull, Clamperl, Finneon, Chinchou, Spheal, Lapras | new |

Measured 2026-12-24 from 75 points in three unexplored areas: half have a Tidelight within 2,100 to 2,800 blocks, 90% within 3,800 to 5,100, the worst 5,800.

## Standing in the open

The overworld's places need land, and the game does not look for any. `worldgen/OpenGround` does, for the places named in it:

- **The spot.** 64 heights are measured across the place. All but six must lie within 8 blocks of the middle one, and none more than 13 from it. If the game's own chunk will not do, the nearest of the 48 around it that does is taken: up to
  three chunks away, because further out the game no longer finds a structure of this size. Villages, outposts and laboratories keep their distance, if their biome is right for them. About one chunk in nine has a spot.
- **The ground.** Local y 0 of the plan is the ground. The game's `beard_box` smooths the land round it, and `underpin` fills what is still hollow below. The plan leaves its ragged rim to the land.
- **The trees.** Those of the chunks around would grow into it afterwards; while land is made, none start within seven blocks (`overgrows`).
- **The sea.** The Tidelight always stands at the same height, 24 blocks under the topmost water, or its jetty would not meet the sea. Its bed may be up to 10 blocks higher or lower (14 at six points). Only deep oceans are asked:
  ordinary ones are nearly always too shallow. The game starts a jigsaw structure one block below the point it is given.
- `/ascendtestplace land <place> <x> <z>` (test servers only) asks about 100 chunks and says what was wrong with the refused ones.

While land is made, the game stops the server if it is asked about a chunk that is not at hand yet. Only ask about the chunk being decorated, its eight neighbours, and the ones its own structure references name.

## Adding the next one

1. `tools/expeditions/<name>.py` builds it with `place.py` (consoles, signs, trainers, road, reachability walk, data files). Run it with Python 3.12.
2. `domain/.../<Name>.java` holds its steps, puzzle and answer; `ascensionlib/.../expedition/<Name>Venue.java` its people, their words and what its blocks do. Add the
   venue to `Expeditions.VENUES`.
3. Skins for new kinds of people in `tools/trainer_skins.py` and `TrainerLooks.SKINS`; `ExpeditionDataTest` gets a line in `BUILT`.

Things that go wrong without a sign: Cobblemon's habitat features (24 blocks across, air included) used to cut through finished structures from the next chunk;
`worldgen/HabitatGuard` keeps them out of every `ascensionlib` structure. Vanilla's nether fossils and ruined portals did the same (`SpillingPieceMixin`), and so do deltas,
basalt columns and pillars, springs, lakes, geodes, monster rooms, the forests' giant fungi, the End's wild chorus and the Nether's natural fires, which would burn down any camp of wool or wood (`RuinousFeatureMixin`). After building a place, compare a few generated ones with the plan block by block, not only by eye.
On a server with Lootr, any barrel or chest with a loot table becomes Lootr's own block. Use a console (`place.py`, `console`) for anything a puzzle depends on, never a barrel.
The reachability walk also refuses a console whose front is blocked: rising ground had buried one to its sign.
It checks every cell a player falls through as well: before the Foundry it could drop through a floor, though no finished place had relied on that.
Nylium with anything on top of it turns into netherrack block by block once the place is loaded; `settle_nylium()` lays it only under open air.
A chorus plant may branch only at its very top: a stem with a side arm halfway up breaks as soon as the game looks at it.
A trainer looks along the longest way out and spots nobody behind them, so check in the game which way each one faces and set `backToWay` for whoever would have their back to the players. On open ground several ways out are equally long and the place's rotation decides between them: give those people
a direction in the plan with `looking(...)` instead.
Cells a plan leaves to the world count as rock in `walk()` and `rails()`. For a place over open sky, run them on a copy where those cells are air (`aired()` in `chorus_worldtree.py`), or no deck has an edge.
A bottom slab is half a block high, so a full block beside it one layer up is 1.5 blocks away and nobody can jump it. `walk()` knows; the fence and light passes (`leap=True`) still count it, to be on the safe side.
On a slope a lone fence keeps nobody in: from half a block higher up a player walks onto it. The Worldtree's walkway has a low wall under its fence (`parapet()`).
`rails()`, `lights_over()` and `hidden()` in `place.py` fence the edges and light the ways of any place; judge light and distance in a client, because the preview has neither the game's fog nor its darkness.
