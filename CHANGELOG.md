# Changelog

## 1.24.0+fabric (unreleased)

### Changed
- **AscensionLib is four mods now.** AscensionLib keeps the profiles, the wallet, the stars, the database and everything the other mods build on. The world structures moved to **AscensionWorlds**, the Arena
  and Signature Moves to **AscensionArena**, and Route Charters and Field Research to **AscensionCharters**. For players nothing changes. **Server owners: install all four jars together, in one restart, and take
  the old AscensionLib jar out.** Existing worlds, items and the database carry on as they are; AscensionLib logs a warning when one of the three is missing.

## 1.23.0+fabric (unreleased)

### Added
- **Signature Moves.** `/ascend signature` lets you design a move of your own for a level 100 Pokémon. Spend 100 points on power, effects and speed, and win points back with weaknesses. Pick what it is made of too: fire, leaves, hearts, skulls and ten more drawn particles, in any colour.
  Everything is pictures and sliders: tap one of eight animations, pick colours and sounds, pull the sliders, and see your move play on the page as you change it. **Surprise me** makes one up for you. If you like code,
  the Lua behind it is one button away, and a Book and Quill or chat work too. Watch it privately before you teach it. In battles
  against players the move it replaced is used instead. Staff can take a move down with `/ascend signature off <name>`.
- **A card at level 100.** When your Pokémon reaches level 100, a card tells you that it can have a move of your own and takes you straight there. If you have one already, you see it once when you join.
- **TMs of your own moves, and a library to share them.** Print your move on a Blank TM, or share it in the TM library (`/ascend signature library`), where every player can watch it play and get its TM. Any Pokémon of the
  move's type can learn it. Your first move is free; a **Master Disc**, a rare find in Route Charters, lets you make another.
- **The Arena, a first small version.** `/arena` takes you to a stadium island in a world of its own. Bring one Pokémon as your Ace, pick five lent ones from packs, and beat three gym leaders with three hearts.
  Give your Ace a move of its own first, at any level: it works in The Arena only, and becomes its real signature move with one press at level 100. Every leader has a move of their own too, and plays smarter than the last. Only copies fight, so your own Pokémon stay safe. Closed until staff open it (`arena.open`).
- **Painted battle stadiums in The Arena.** With Snobblemon Client 2.28, gym fights and battles between players there take place in a pixel-art stadium: trainers with their own Minecraft skins, a cheering crowd of the
  players online, and a big screen that calls the moves. Blossom, Glacier and Volcano each have a stadium of their own. The eye button switches to Cobblemon's battle screen and back. Other players see battles as before.
- **My Gym.** Build a gym of your own in The Arena: pick a style, one of six layouts, the colors, a badge, and what stands on every spot from 31 decorations. **Surprise me** makes one up, **Try it** shows it full size.
  When two players fight in The Arena, they do it in the gym of the player who was challenged. It is only for show, and needs Snobblemon Client 2.28 to be seen.
- **Smart Box.** `/ascend box` shows every Pokémon in your party and PC in one searchable list, by modifiers, themes, rarity, IVs and more. It tells you what is worth keeping, locks what you never want to lose, and
  clears out spares in two presses. Released Pokémon can be taken back for 7 days.
  Filters add up, so you can ask for shiny Fire types at once, and a switch turns the page light or dark.
- **Welcome Back.** After some time away, a short note tells you what happened meanwhile. `/ascend welcome` shows it again; `/ascend welcome off` turns it off.
- **The Meridian Gate, the first Nether expedition.** A burst ring gate between worlds stands in a cavern on the lava sea, held by its guards. A title tells you the goal as you arrive, and a
  tracker at the top of the screen always shows the next step: restart the two generators, find the gate's four symbols, set the gate, defeat Director Voss and open the vault. Whatever you can use has a glowing sign and
  sparkles while you need it, a briefing post at the entrance repeats the goal, and a hint comes if you are stuck. Progress, the symbol code and every chest are your own. Three chests are hidden. The Gate has loot of its own:
  Beast Balls, Dusk Stones, Reaper Cloths, ghost and electric card packs, and the TMs Trick Room, Shadow Ball, Poltergeist and Phantom Force. New terrain only.
- **The Hollow Moon, the first End expedition.** A cracked moon lies in the End highlands with a town inside it, and raiders are digging it up. Help Odile, Tobin and Wren: win back an oven key and a can of
  lamp oil from the two raider captains, and find three shy Cleffa. Each of them then tells you which moon one of the lake's four lights wears. Set the lights, face Guardian Selene and open the vault inside the
  Moon Ball. You see the lights as you set them, and your answer is your own. Three chests are hidden. The Moon has loot of its own: Moon Stones, Dream Balls, Whipped Dreams, Sachets, fairy card packs, and the TMs
  Play Rough, Dazzling Gleam, Calm Mind and Misty Explosion. New terrain only.
- **The Cinder Colosseum, the second Nether expedition.** A ruined League arena stands in the soul sand valleys and basalt deltas, its Poke Ball floor split by lava. Sign up with Pip and win the
  Ember Cup's three rounds, against Duelists Kell, Amara and Rusk. Then read the old carvings to learn in which order the arena's four braziers pass on their fire, light them, and face Champion Vesna for the vault.
  You see your own flames, and the order is your own. Three chests are hidden. The Colosseum has loot of its own: Choice items, Life Orbs, Focus Sashes, Assault Vests, fighting card packs, and the TMs Close Combat, Swords
  Dance, Bulk Up and Drain Punch. New terrain only.
- **The Lost Ark, the second End expedition.** Sky pirates hold an airship that ran aground in the End, under a balloon painted like a Poke Ball. Beat their two mates, Gunner Flint and Boatswain Brine,
  find the three pages of the captain's log, and work out which of the twelve crates in the hold hides the strongroom key. Then face Captain Sable for the vault. The crate is your own, and the cloth comes off
  the crates you have searched for you alone. Three chests are hidden. The Ark has loot of its own: King's Rocks, Deep Sea Teeth and Scales, Prism Scales, heaps of Relic Coins, water and ice card packs, and the
  TMs Surf, Hydro Pump, Hurricane and Pay Day. New terrain only.
- **The Dragon's Rest, the third Nether expedition.** The skeleton of a huge dragon lies in a cavern under the soul sand valleys and nether wastes, and poachers have taken over the dig. Beat their two
  foremen, Trapper Thorne and Digger Gall, read Professor Odell's three field notes, and put the four missing ribs back in the right gaps. Then the dragon's eyes light up, and you face Boss Varga in its jaws for
  the vault. You see your own ribs, and the order is your own. Three chests are hidden. The Rest has loot of its own: Dragon Scales, Old Amber, Jaw and Sail Fossils, fossilized Drakes and Dinos, dragon, rock and ground
  card packs, and the TMs Draco Meteor, Outrage, Dragon Dance and Earth Power. New terrain only.
- **The Hanging Foundry, the fourth Nether expedition.** A crucible hangs on giant chains over the lava sea in the basalt deltas and nether wastes, with the greatest Poke Ball ever cast
  hanging above it unfinished. Win three valve keys from its foremen, work out the order of the valves from the old work logs, and open all four before the metal sets: the Ball takes on its colours
  as you pour. Then face Forgemaster Hild for the vault. The order is your own, and so are
  the colours you see. Three chests are hidden. The Foundry has loot of its own: Metal Alloy, Magmarizers, Auspicious and Malicious Armor, Cherish Balls, steel card packs, and the TMs Flash
  Cannon, Iron Head, Heavy Slam and Steel Beam. New terrain only.
- **The Emberwing Roost, the fifth Nether expedition.** A spire of basalt rises from the lava sea in the crimson forests and nether wastes, with a giant bird asleep on its crown. Climb the stair past
  its three wardens, read the keepers' notes, and share out four streams of lava so that each of the bird's three eggs gets exactly the heat it needs. The eggs light up, the bird wakes, and Keeper
  Solenne waits in the nest above the vault. The heats are your own, and so is the light you see. Three chests are hidden. The Roost has loot of its own: Fire Stones, Flame Orbs, Heavy-Duty Boots,
  Razor Claws, fire and flying card packs, and the TMs Brave Bird, Flare Blitz, Heat Wave and Roost. New terrain only.
- **The Starfall Observatory, the third End expedition.** A domed observatory stands in the End highlands in the middle of an orrery as big as a town, whose planets are Poke Balls. Its sun has gone
  out. Beat Astronomers Lyra, Castor and Mira to light the three pylons, study three star charts, and turn the gears until every planet stands in its constellation. Then the sun shines again, and Head
  Astronomer Altair waits under the dome, before the vault. The charts are your own, and so are the planets, the stars and the sunlight you see. Three chests are hidden. The Observatory has loot of its
  own: Sun Stones, Wide and Scope Lenses, Star Sweets, Starf Berries, psychic card packs, and the TMs Meteor Beam, Psychic, Future Sight and Gravity. New terrain only.
- **The Chorus Worldtree, the fourth End expedition.** A chorus plant the size of a hill grows in the End highlands, with a village on its boughs and flowers as big as houses that have forgotten how to
  bloom. Climb the walkway round its trunk past Rangers Hazel, Linden and Bramble, one on each deck, and read a verse of the villagers' tune beside each of their huts. Ring it on the four flower bells
  over the hanging bridge, and the tree blooms verse by verse, up to the crown, where Elder Yarrow waits inside the greatest flower of all. The tune is your own, and so is the glow you see. Three chests
  are hidden. The Worldtree has loot of its own: Leaf Stones, nature Mints, Bright Powder, grass, bug and poison card packs, and the TMs Leaf Storm, Giga Drain, U-turn and Solar Beam. New terrain only.
- **The Mirrored Temple, the fifth End expedition.** A white temple stands on an island in the End highlands, and its dark twin hangs upside down beneath it. Leap into the rift between them, beat a guardian
  on each side, and make the six lamps of the white hall burn like the six in the dark: every player's lamps are their own. Then a gate opens below, and Oracle Hannah waits behind it with the vault. Three
  chests are hidden where the two temples do not match. The Temple has loot of its own: the Scrolls of Darkness and Waters, Dawn and Shiny Stones, Destiny Knots, Link Cables, dark and normal card packs, and
  the TMs Dark Pulse, Foul Play, Role Play and Double Team. New terrain only.
- **The Midnight Carnival, the first overworld expedition.** A fair stands on open land in plains, savannas and light forests, its Ferris wheel made of Poke Balls and half its lamps dark. Beat the three stall keepers for their
  tickets, then play Voltorb Flip on a board you walk on: stand on a plate to read its row and column, crouch to turn it over, and find every 2 and 3. Every board can be solved without a guess, and it is
  yours alone. Then the lights come on all over the fair, the big top opens, and Ringmaster Barnaby waits in the ring before the grand prize. Three chests are hidden. The Carnival has loot of its own: Safari,
  Sport and Park Balls, Light Balls, Thunder Stones, Loaded Dice, card packs of three generations, and the TMs Thunderbolt, Volt Switch, Explosion and Metronome. New terrain only.
- **The Tidelight, an expedition in the deep sea.** A lighthouse has gone dark, and wreckers have moved in. Beat their three mates for the lenses they stole and light the great lamp: its beam sweeps over the sea, and part of it
  falls down through the tower to a hall of glass on the sea bed. There, turn four mirrors so that the light passes through all of them to a sleeping pearl, round the black sails the wreckers have hung. Every player has their
  own mirrors, and exactly one way through. Then the giant shell opens, and Captain Morwen stands between you and the chest. Three chests are hidden. The Tidelight has loot of its own: Ice Stones, Never-Melt Ice, Azure Balls,
  Clear Amulets, card packs of three generations, and the TMs Ice Beam, Blizzard, Waterfall and Flip Turn. New terrain only.
- **The Sleeping Colossus, an expedition in the hills and jungles.** That is no hill: it is a stone giant, asleep for ages, with a Poke Ball seal in its chest. Relic hunters have broken three stones out of the picture at its
  feet. Climb from its open hand up the arm, over both shoulders and down to its knee to win them back, then slide the stones until the picture is whole: stand on one beside the gap and crouch. Every player has a picture of their
  own. Then its eyes light up, the seal opens, and Regigigas guards its beating heart: it fights alone at first, then calls Regirock, Regice and Registeel to its side, one at a time. Three chests are hidden. The Colossus has loot of its own: ancient Poke Balls, Protectors, Eviolites, card packs of three
  generations, and the TMs Earthquake, Stone Edge, Body Press and High Horsepower. New terrain only.
- **Regigigas gives its power to a Pokemon of yours.** No ball can hold it, but whoever beats it sees it kneel. Send out the Pokemon it should choose, and that one gets Colossal Will, a Unique nothing else in the world gives: the three
  golems answer as it is hurt, each once per battle, and with all three it hits 40% harder. It works only for you. Stand up to Regigigas in another Colossus and you may choose anew. The server hears of the first time.
- **A trophy for your base.** The first time you beat Regigigas you also get a statue of it on one knee, whose eyes glow in the dark. Only you can place yours. Sneak and right-click it with an empty hand to move it.
- **15 new Transcendents**, one for Colossal Will with every other Unique. A Transcendent keeps the power for good.
- **Finding an expedition is an event.** The five Nether places together are rarer than fortresses, and the five End places rarer than End Cities. All five of a dimension have the same chance, each in
  its own biomes, and two never stand on top of each other.
- **The trainers look like people.** Guards, technicians, raiders, townsfolk and leaders each wear an outfit of their own (111 skins), where they used to be drawn as Cobblemon's green
  stand-in doll. Players need no resource pack for it, and trainers already standing in a world change too. Two trainers in one place no longer share a name while there are names left.
- **A breather between trainers.** After a battle with a trainer in a laboratory or an expedition, won or lost, the others leave you alone for ten seconds.
- **Joining beside a trainer is safe.** A trainer who saw you the moment you joined could start a battle before your game had loaded, which threw you off the server. Trainers now wait until you have been back for ten
  seconds and have moved or looked around.
- **Monsters leave you alone in a trainer battle.** A ghast could shoot at you while you were looking at a battle menu. Close to a trainer you are battling, monsters no longer attack you.
- **The Gate's guards stand down** once you have beaten Director Voss, and nothing at the Gate answers while a battle is still open, so nobody walks past a guard by closing the battle menu.
- **"Expedition complete" waits** until you close the vault, instead of hiding behind it.
- **No more holes in our structures.** Cobblemon's natural habitats (chorus briars, fungal dwellings, rocky outcrops) could be placed on top of a finished structure and cut a hole through it. They now keep clear of
  the laboratories and expeditions, and so do the Nether's fossils, lava pools, basalt pillars and lava springs, and the overworld's lakes, geodes and monster rooms.
- **Never two trainers on one post.** A server that stopped between saving its blocks and its trainers could bring back a trainer's marker beside the trainer. Doubles are now noticed and one is taken away.
- **The Deep Campus.** A new, rare underground laboratory: a ruined surface pavilion, then a 60-rung ladder down into the Meridian Resonance Institute's Deep Campus, about 175 blocks across. A grand concourse with a Poke Ball floor, a mezzanine and a gallery opens onto four wings, each in its own colour. Down the corridors are greenhouses, server halls, dormitories, a canteen, a medical bay, workshops, archives, a containment block, hangars, an auditorium and the Reactor hall below. It holds about fifteen Supply Crates, five Specimen Lockers and two Research Terminals, each of which you can search once. Its wild guards are tier 4. Only newly generated terrain gets one.
- **The Security Lab.** A new, uncommon underground laboratory held by trainers: a fenced yard with a guard booth, a shaft down to an atrium, then a barracks, an armory and a command centre, with a vault behind it. Fourteen security trainers (guards, lieutenants and the Head of Security, Hale) stand watch or walk short patrols. A trainer who sees you shouts, walks up and challenges you to a battle, tier 4. They pay nothing. Beat the Head of Security once and the lab's three vault lockers open to you for good: each pays once with Resonance Dust, Facets, sometimes a Unique Fragment, never a Core.
- **The Research Annex is new inside and out.** The common laboratory has been built again in the dark deepslate and copper of the other two, in rooms three times the size: a walled yard round a bunker that is a Poke Ball with its dome split by lightning, a reception with a healing machine that still works, and a core lab where the Resonance pod stands open. Something lives in the screens of the server room, and somebody left the Voltorb alone. What you find in it is the same as before. Annexes that are already in your world stay as they are.
- **Laboratory chests are your own.** Every chest and crate in a laboratory now opens like a chest, with loot rolled just for you: take what you want, leave the rest for later, and
  nobody else can touch it. Everyone who finds a laboratory can loot all of it. Click any currency in a chest and all of it goes to your wallet.
- **Project Fusion loot in laboratories.** Nucleotides, DNA Helixes, Chimerite, Fusion Balls and now and then a Golden Helix or a Gene Harvest book. Ascension Sigils no longer drop there.
- **Laboratory gates meet the ground.** Where a laboratory stands on a slope, steps with kerbs and lanterns lead from its gate to the land, and trees no longer hang over its yard or block the way in. New terrain only.
- **Jirachi wakes.** Every wish at the shrine, won or lost, adds to one server-wide meter for the UTC day: a Bronze wish adds 1, a Silver 3, a Gold 8, and one trainer adds at most 12 a day, so it takes company to fill it. The meter's target is 6 for each trainer who wished yesterday (never under 30).
  When it fills, Jirachi wakes for an hour and says so to everyone: the six crystals light one after another, a comet falls through the skylight, and for the hour every wish at the shrine is twice as likely to be a bright or a great one (Great 0.2% to 0.4%, Bright 4% to 8%; the small wish and every prize stay as they are).
  It wakes at most once a day. The meter shows over your hotbar for fifteen seconds when you walk up to the pool, and in the stone's text, a trainer who logs in during the hour is told, and while Jirachi is awake the cavern shines, chimes and drops stars more often.
- **The star cavern sounds and moves.** Every so often a crystal chimes, one of six notes that always agree with each other, and now and then a star slips down through the skylight and lands in the pool with a sparkle and a high chime. They happen between wishes, near the shrine only.

### Fixed
- **A rare server crash when a player teleported away from a Pokemon they had out.** Cobblemon removed the Pokemon while the server was going through its list of entities. It is now removed right after.
- **NPC trainers' Pokemon now fight with ascension effects.** Rating an NPC's party Pokemon was refused because they report the NPC as their owner, so every trainer battle started without effects.
- **A wish always pays out.** The prizes are now booked before the show is drawn, so if the show ever failed to draw, the wish still paid out on time.

## 1.22.0+fabric (2026-12-16)

### Added
- **Wishes are made in the world.** Three offering stones (Bronze, Silver, Gold) stand at the shrine's pool. Right-click one to see its cost, every prize and the odds; click again (after a moment, so a
  double click cannot spend) to make the wish. Your wish tag flies out over the water, the crystals light one by one, and Jirachi opens its eyes and holds out a golden cord with three paper wish tags. They flip and stop one by one: three Wishing Stars are a great wish,
  three Comet Shards a bright one, three Crescent Moons a small one. Prizes arrive when the tags stop, everyone in the cavern can watch, and a great wish drops a comet through the roof and is told to
  the whole server. Stakes, prizes and odds are unchanged.

### Changed
- **Jirachi floats.** While it waits, the statue slowly rises and falls on its own power. It comes down to rest before a wish's show and floats again once it lets the cord go.
- **The shrine shimmers.** A few motes circle Jirachi and rise beneath it, and the pool and crystals glimmer. They pause while a wish plays.
- **Jirachi teases a lost wish.** It giggles, hops and says "Maybe next time!" from a bubble over its head, and in your chat.
- **The Jirachi Wishing Shrine is rebuilt** as a narrow canyon that opens into a ruined star cavern: what is left of an old shrine, a pool under a skylight, and Jirachi among crystal spires. The
  offering stones replace the Altar station there. Build it again on open flat ground (`/ascend admin build shrine`, 61 x 40 x 100); Wager Altars players placed earlier keep their page.
- **Lighter station models.** The Research Bench, the Professor's desk, the Wishing Shrine altar and the Jirachi statue are brighter with much softer painted shadow: Minecraft shades their faces again, and the two together
  looked far darker than the world around them. A server with a resource pack needs the new one.
- **A rounder Jirachi statue.** Its torso is now built as one rounded shape instead of four square slabs, with a subtle pixel texture, warmer shadows on the yellow and soft shade under the hood and head.
- **Jirachi reacts to a wish.** The statue waits in meditation: legs crossed, palms together, eyes closed. For 45 seconds after anyone wishes or stakes at a Wager Altar nearby it stands up with a smile, an open grin and pink cheeks. The teal marks
  moved out to the cheeks, where they no longer look like tears.

### Fixed
- **A Professor's Request reroll always changes the request.** A reroll could draw the request it replaced and still charge the dust.
- **Rebuilding a landmark from far away no longer leaves two statues.** A build into chunks that were still loading could not remove the old statue.
- "an Ability Patch" and "an Unbinding Prism" no longer read "a Ability Patch".
- **The Professor's boards keep their text inside the black panel.** With several studies running, the title and first names rose above it. The text is now centred on the panel however many lines it has;
  boards already placed move by themselves, no rebuild needed.

## 1.21.1+fabric (2026-12-15)

### Changed
- **All studies are free.** Field and Overnight no longer cost Resonance Dust to start, so a new trainer with no dust can use every length. Serum crafting keeps its cost.

## 1.21.0+fabric (2026-12-15)

### Added
- **The Professor's daily goal.** Every study a trainer collects adds to one server-wide target for the UTC day (3 for each trainer who collected a study yesterday, at least 15). Each day a different
  family is in the spotlight and its studies count double; one trainer can add at most 6 studies a day, so a goal needs company. When the target fills, the family with the most studies that day gets a
  boost: wild Pokemon of that family are 3 times as likely to be shiny for the next 24 hours, announced to everyone. See it on the facility's studies board or with `/ascend research goal`.
- The facility's boards are taller (four blocks) to fit the goal; rebuild the facility (`/ascend admin build facility`) to get the new boards.

## 1.20.0+fabric (2026-12-15)

### Added
- **Field and Overnight studies.** Two more ways to use a Bench, between the 20-minute Quick study and the 8-hour Standard one: **Field** (2 hours, +5 research) and **Overnight** (14 hours, +15 research).
  The longer you commit, the more you earn in total and the less per hour, so Quick studies stay the best use of a Bench you are standing at.
  A Pokemon caught in a Laboratory studies faster (Field 90 minutes, Overnight 10 hours). The Bench page gets a length selector (needs SnobbleGUIOverhaul's matching page; the Bench commands accept `field` and `overnight` already).
- The balance sim can model them (`-PsimStudyLengths=true`): the first family reaches level 4 about six days sooner (day 15 instead of 21).

## 1.19.0+fabric (2026-12-15)

### Added
- **The Professor's boards.** Two black-and-red boards on the facility atrium's side walls, filled in live: the west one lists the studies running on the server (trainer, Pokemon,
  time left or READY, the soonest to finish first), the east one the seven trainers with the most research points. They refresh every five seconds while someone is within 32 blocks.
  Placed by `/ascend admin build facility`; an existing facility needs rebuilding to get them.

## 1.18.2+fabric (2026-12-15)

### Added
- **Study alerts.** A trainer is told when a Bench study finishes: a chat line naming the Bench to collect at, an action-bar line and a soft chime, the moment it ends.
  If it ended while they were away, the alert comes a few seconds after they log in; logging in during a study says how much time is left. One alert per study,
  nothing once it is collected or recalled.

## 1.18.1+fabric (2026-12-15)

### Changed
- **A Research Bench can hold any number of studies.** With Benches only at the facility and an 8-hour standard study, one study per capsule would have capped the whole
  server at four studies at a time. Now every trainer can start a study at any Bench, whoever is already using it: the capsule shows them in turn (six seconds each,
  labelled "1 of 3 studies") and the lamp follows the study shown. A trainer still has one study at a time, and collects it at any Bench. A world saved with 1.18.0 loads
  its single occupant unchanged. An operator can pick up a Bench while studies show at it; they go on.

## 1.18.0+fabric (2026-12-15)

### Changed
- **The Research Bench is operator-placed, like the Desk and the Altar.** The Professor's facility now has four Benches in its east wing bays (`/ascend admin build
  facility` places them), and players study there and nowhere else. A player can no longer place a Bench, the crafting recipe is gone, and a Bench a player placed
  earlier keeps working but only an operator can pick it up. A facility Bench has no owner: any trainer may study at one that is free (one study per capsule, as before),
  collects their result at any Bench, and a Bench's label shows only its title. Operators can still hand one out with `/ascend admin research item <player> bench`.

## 1.17.2+fabric (2026-12-15)

### Changed
- **The Jirachi statue has legs:** two stubby legs with little feet that turn forward, in place of the pointed tip below the body (the vanilla-block fallback too).

## 1.17.1+fabric (2026-12-15)

### Changed
- **The Jirachi statue looks like Jirachi.** Remodelled in Blockbench after the anime: a small white body, a big white face with large dark eyes, teal tear marks
  and a little open mouth, a yellow star hood with a pointed top, long flat flaps that sweep out to the sides, three teal wish strips and four wish sparkles.
  The gold hands, gold belly plate and blue strips are gone. Same model number (8301) and the same placement; the vanilla-block fallback was redrawn to match.

## 1.17.0+fabric (2026-12-15)

### Changed
- **The Jirachi statue is a Blockbench model, not a block statue.** It is one item display of a model made in Blockbench (`art/blockbench/jirachi_statue.bbmodel`):
  a small white body, a wide head with closed eyes and blush, a three-pointed star crown, swept side points hung with blue wish tags, gold
  hands, a gold-framed glowing third eye on its belly and four wish sparkles. It has baked texture and shading like the desk and the altar, and it stands over the
  plinth at about five and a half blocks tall. Servers without the resource pack get a small statue of vanilla block displays in its place. `/ascend admin build
  shrine` places it with the rest of the shrine and replaces it on a rebuild. New model number 8301 (the knowledge book), frozen like the others.
- **The shrine's red gates are taller:** the clearance under the crossbar is 8 blocks at the gate on the approach, 7 at the second, and 8 at the gate halfway up the
  stair (it was 4 or 5).
- **The Professor's research facility looks like a Cobblemon building.** White quartz walls with a red band under red roofs, a Poke Ball dome (red shell, black seam,
  white button on the front), a Poke Ball set in the atrium floor with a red carpet to it, iron doors and a red porch roof with the name on its lintel. The wooden gate
  across the forecourt is gone.

### Added
- `tools/jirachi_art.py` and `tools/jirachi_bake.py`: the statue's palette, model and bake (`py -3`), with a preview that needs no game client.

## 1.16.0+fabric (2026-12-15)

### Added
- Two generated structures, the **Jirachi Wishing Shrine** (the Wager Altar) and the **Professor's research facility** (the Request Desk, a gallery and four
  bays for Research Benches). An operator places one with `/ascend admin build shrine` or `/ascend admin build facility` (optionally a rotation of 0 to 3 quarter
  turns), standing where the entrance should be; a repeat build over it replaces its stations instead of doubling them.
- `tools/structures/` generates the structure templates, with a preview renderer that needs no game client.

### Changed
- **The Wager Altar and the Professor's desk are operator-placed.** Players reach them at the two landmarks and nowhere else. Their crafting recipes are gone, a
  player can no longer place one, and a station a player placed earlier keeps working but only an operator can pick it up. A landmark's label shows only its title.

## 1.15.0+fabric (2026-12-15)

### Changed
- The Research Bench has texture and shading, as the Wager Altar and the Professor's desk have. The housing is brushed steel with vents and rivets, the plinth
  and deck have a diamond tread, the deck band is cut copper with grout, the brass and copper are hammered and the dome is shaded round, the buttons are glossy
  and the label has print. The glass capsule is translucent with a frosted rim, streaks and a bright edge. The console is green phosphor with glowing pixels, scan
  lines and bloom, and the gauge has a brass rim, glare and a shadow under its needle. Every part carries baked shadow. The emitter's glow is a radial glow with
  ripples while studying, and the three states keep their timings. The details are four times finer than vanilla blocks.
- `tools/bench_bake.py` makes the new textures from the Blockbench model and can preview the Bench, in any state, without a game client. The preview shows
  translucent glass.

## 1.14.0+fabric (2026-12-15)

### Changed
- The Professor's Request Desk has texture and shading, as the Wager Altar has. The oak is grained, with plank seams and joints; the desk top has tooled green
  leather with a dotted gold line; the brass is brushed; the Poke Ball is round and glossy; the lamp is green glass with a streak of light; the books have cloth
  covers and page edges; the corkboard has fibre, cards that catch the light along their edges, writing on the ruled lines and round pins; and every part carries baked shadow,
  so the desk is darker under the top, in the drawers and where parts meet. The details are four times finer than vanilla blocks.
- The lamp, the Poke Ball's button, the corkboard and the clipboard's form are animated as before (the same timings), now from three strips that come from the same bake.
- `tools/desk_bake.py` makes the new textures from the Blockbench model and can preview the desk without a game client.

## 1.13.0+fabric (2026-12-15)

### Added
- The Wager Altar is animated on servers with the resource pack, as the Professor's desk is. The lantern glass flickers (each lantern on its own, and amber when it
  dims), the incense embers flicker faster, the offering bowl's gem pulses with a glint crossing it, the star on the stele breathes, and a glint sweeps across the
  gold of the star and of the crest on the altar's front, the crest half a loop after the star. The loop is 4.8 seconds and closes without a jump. The same animation
  shows in the hand and in inventories.

### Changed
- The parts that move are baked into a second texture, an animated strip, so the rest of the Altar's texture stays one still atlas (`tools/altar_bake.py` makes both).

## 1.12.0+fabric (2026-12-15)

### Changed
- The Wager Altar's model has texture and shading, so it no longer looks flat. Its stone is laid in courses with joints, tints, flecks, cracks and a little moss
  low down; the obsidian is glossy with violet sheen; the gold is hammered, with a bright rim; the bamboo has fibre and is shaded round; the leaves have
  veins; the cushion is twilled; the coin stacks have edges and rims; the lantern glass has a mullion; and the star, crest and paper tags are inlaid with a
  lit rim. Every face also carries baked shadow: it is darker under the cornice, behind the lanterns and where the bamboo meets its planters. The details are
  four times finer than vanilla blocks.
- Four small details were added: dentils under the cornice, raised panels on the sides of the altar, pilasters beside the star panel, and gold caps on the back
  corners of the plinth.
- `tools/altar_bake.py` makes the new texture (one 512x480 atlas) from the Blockbench model, and can preview the model without a game client.

## 1.11.0+fabric (2026-12-15)

### Added
- The Wager Altar is a 3D model on servers with the resource pack, made in Blockbench, as the Research Bench and the Professor's desk are: Jirachi's
  Wishing Shrine. A stepped obsidian and blackstone plinth with gold trim carries the altar, which has a gold crest on its front, a gold offering
  bowl with a red cushion and a pink gem, three coin stacks for the Bronze, Silver and Gold stakes, an incense burner and an offering bundle. A star
  stele stands behind the bowl and two stone lanterns flank the front. A bamboo gate with leaves and red cord holds the three paper wish tags over
  it. The golden orb still turns above the bowl. The same model shows in the hand and in inventories. Without the pack the Altar looks as before.
- `tools/model_zfight.py` found no overlapping faces in the model; the 63 faces hidden against a neighbour were removed.

### Changed
- The Altar's name floats higher (above the gate) when the model is shown.

## 1.10.0+fabric (2026-12-15)

### Added
- The Professor's Request Desk is animated (servers with the resource pack), with animated textures, as the Research Bench is:
  - **The lamp** breathes and flickers: the bulb and the green glass of the shade brighten and dim together.
  - **The Poke Ball's button** gives a red double heartbeat every few seconds.
  - **The corkboard:** pins catch the light in turn, and now and then a fresh request card is pinned in the empty corner and taken down again.
  - **The clipboard:** a pen writes a new entry in the form, ticks it and initials it, then a fresh page turns over.
  The same animation plays on the desk item in the inventory and in the hand. It needs no new models or settings.

## 1.9.0+fabric (2026-12-15)

### Changed
- The Professor's Request Desk gets a detail pass, made in Blockbench (`art/blockbench/professor_desk.bbmodel` is now the source; 37 cubes became 138):
  - **The desk:** raised panels on the drawer fronts with bar pulls, a lock and a label holder, a stepped panel on the pedestal's side and back,
    a plinth and a crown moulding, aprons under the top, a stretcher between the legs and brass feet, gold tooling round the leather.
  - **The corkboard:** real pins and brass studs, a cornice and two braces on the back.
  - **The Poke Ball** is round now: a stack of nine octagonal layers with a black band and a button on the face turned to the room.
  - **The lamp:** a rounded, five-step shade with brass rims, a finial and a pull chain.
  - **On the desk:** a pen on the clipboard, gilt spines and a ribbon on the books, a brass ferrule on the stamp, and two new props, an ink
    pot with a quill and a brass desk bell.
- `tools/model_zfight.py` now checks every face of cubes turned to any angle, works with any model, and lists faces hidden against a neighbour
  (the desk's 75 were culled). The desk has no z-fighting, found by that check.

## 1.8.0+fabric (2026-12-10)

### Added
- The placed Research Bench animates with its state (servers with the resource pack):
  - **Empty:** the readout is on standby with a blinking cursor, the emitter is dim and the gauge rests.
  - **Studying:** the progress bars flicker under a sweeping scan line, the gauge needle swings, the tumblestone core pulses amber
    against the cyan ring, and the Pokemon bobs gently as it turns.
  - **Ready:** a check mark blinks on the readout, the needle is pinned high and the core glows a calm green.
  These are animated textures in three child models of the Blockbench model (model numbers 8211-8213 on the Bench's base item).

### Fixed
- Z-fighting on the Research Bench: the octagonal lid, dome, emitter and capsule rings are built from overlapping cubes whose tops
  and bottoms share a plane, and their faces showed different shades of the swatch, so they flickered. Those faces now all show
  one flat colour, so whichever wins draws the same pixels, and the 16 faces buried inside the centre squares are culled.
  `tools/model_zfight.py` checks a model for this, including cubes turned 45 degrees, and reports only overlaps that can show.

## 1.7.1+fabric (2026-12-10)

### Changed
- The Research Bench's model is now made in Blockbench: `art/blockbench/research_bench.bbmodel` is the source (85 cubes in named groups), and
  its Java export is what the pack ships. The lid and the emitter are octagons that match the capsule, the pressure gauge moved onto the
  housing's side, and the housing shows a lit seam, vent slits and rivets. To change the model, edit the .bbmodel and export it over
  `art/blockbench/research_bench.json` (see `tools/bench_art.py`).

## 1.7.0+fabric (2026-12-10)

### Changed
- The Research Bench has a real 3D model on servers with the resource pack: a field-lab containment pod with a riveted steel housing, a console
  with a green readout and buttons, a copper deck, a glowing tumblestone emitter, an octagonal glass capsule (the studied Pokemon turns inside it),
  a pressure gauge and the status lamp in its own cage. The Bench item shows the same model. Servers without the pack keep the old look.

## 1.6.1+fabric (2026-12-10)

### Fixed
- The top capture ticket is the Awakened Capture Ticket, as the rarity is called everywhere else; the Wishing Shrine and the ticket's own text said
  Legendary. Tickets already in an inventory keep their old name until used.

## 1.6.0+fabric (2026-12-10)

### Changed
- Wishing Shrine prizes: Scouters are gone. A small wish pays a random amount of Resonance Dust (Bronze 500-3,000, Silver 800-5,000, Gold
  2,000-10,000). Big wishes can pay Rare Candies, an Ability Capsule or an Ability Patch besides capture tickets, and a great wish can pay a Master Ball. The Respec Hourglass is no longer a prize.

## 1.5.1+fabric (2026-12-10)

### Fixed
- The Wishing Shrine says "2,000 Resonance Dust", not "Resonance Dusts".

## 1.5.0+fabric (2026-12-10)

### Changed
- The Wager Altar is now Jirachi's Wishing Shrine. Your offering (Bronze, Silver or Gold) and a wish turn three paper wish tags; three Wishing Stars grant the great wish, three Comet Shards a bright wish, three Crescent Moons a small one. The odds and prizes are the same as before and still shown on the page before you wish. The win sound and the server-wide announcement for a great wish now wait until the tags stop, so they never give the result away. Needs SnobblemonServer 2.32.0 for the new page.
- Raids pay more the harder they are. A Starter win was paying almost what a Legendary did, so Starters were the best farm. For a full share: Starter 60 Resonance Dust, a 25% Core chance and 1.5 Facets; Powerhouse 110, 40% and 2.5; Legendary 170, 65% and 4; Mythical 240, 90% and 5. The first raid win of the day still pays double.
- A Unique Catalyst now takes 40 Unique Fragments instead of 100, so Uniques and Fusion are within reach. Fragments still come from Tower bosses and Abandoned Laboratories.
- The Reclaimer is now the Professor's Request Desk, and looks the part. On servers with Polymer's resource pack it is a modelled field desk: a corkboard of request cards pinned up in the tier colours, a clipboard form, the FILED stamp, a green banker's lamp, a Poke Ball and two books, in vanilla wood that sits naturally beside your builds. The item shows the same desk in your inventory. Without the pack it is built from vanilla blocks in the same layout. Desks already placed change on their own.
- New recipe: paper, a book and a lantern over three spruce slabs, on two dark oak logs. Desk items you already have keep working.
- Abandoned Laboratories have a new look: the Meridian Research Annex. Each wing has its own colour, the hub and core lab carry a Poke Ball floor emblem, copper bulbs and glowing screens light the rooms, and every room has its own set piece (a broken specimen tank, a server floor, bunks and lockers, storage racks, the Resonance pod). Signs left by the staff tell what happened, and parts of the ceiling have caved in. Only newly generated labs get the new rooms.

### Fixed
- The auction guard no longer reports and backs up the same listing over and over. It now only acts on a copy that is really in the seller's party or PC, and reports a copy it cannot remove once per server run.

## 1.4.0+fabric (2026-12-09)

### New
- The Reclaimer: craft one (iron, a hopper, a composter and redstone) and place it. It is the professor's request board: three daily requests and a weekly one ask for Pokemon ("2 of the Pidgey family, level 20 or higher, caught in a Great Ball"). Hand in Pokemon that fit to fill a request for Resonance Dust, research, Cobblemon candies and, from Hard requests up, capture tickets. Harder requests pay more. Your own catches count in full, traded Pokemon half. Swap a request you do not like for dust (the price doubles each time that day). Filling requests raises your rank with the professor, from Field Assistant to Professor's Partner: higher ranks get harder, better-paid requests and a fourth daily one. A shiny, upgraded, promoted, fused or Unique Pokemon asks you to confirm twice. Handed-in Pokemon are gone for good.
- The Wager Altar: craft one (gold blocks, an enchanting table and obsidian), place it, and stake surplus materials on Bronze, Silver or Gold. The odds and every prize are on its page before you stake: Scouters, Respec items, capture tickets and, on servers with CobbleDollars, CobbleDollars.
- Capture tickets (Rare, Epic and Legendary) from the Altar: right-click one to arm it. Your next wild catch below its rarity is raised to it and the ticket is used; a catch that is already that rare keeps the ticket. Never on raid bosses, eggs or gifts.
- Both pages need SnobblemonServer 2.31.0.
- A Transcendent's inspect page now shows the exact power it grants (Core, Clutch, Twist, Rider, Drawback), the same words the Fuser showed before the bond. Needs SnobblemonServer 2.31.0 for the card.

## 1.3.0+fabric (2026-12-09)

### New
- The Boss Dossier: once a family reaches research level 2, click one of its bosses in the Research Journal's Sample cooler to open its case file. It shows what hits the boss hard, what it shrugs off and what does nothing, plus the moves, ability, nature, held item and level it fought with the last time a raid against it was won on your server.
- Research Beacons: once a species is fully researched (family level 4 and 100% boss research), craft a Beacon (250 Resonance Dust and 2 Facets) and light it to call that species' raid boss for one attempt. Fully researched friends nearby can join; joining uses their Beacon for the day. Win and every winner gets a Boss Sample, and the boss can be caught. One Beacon a day. `/ascend research beacon`.
- The Bench page has a Beacon tab on its arming desk. Pick a line to see its raid species: light a Beacon for a fully researched one straight from the page, or see what any other still needs. You can craft a Beacon there too. The lobby still runs in chat. Needs the matching SnobblemonServer page.
- For mod makers: `AscensionResearch.raidCatchChance` lets CobbleRaids raise the raid catch chance with a player's boss research (up to 25%). The request is in `docs/COBBLERAIDS-CATCH-HOOK-REQUEST.md`.
- For mod makers: `AscensionResearch.familyLevel` and `fullyResearched` tell another mod how far a player has researched a species. CobbleTowers requests in `docs/COBBLETOWERS-REQUESTS.md`.

### Fixed
- The Research Journal no longer promises serum recipes to lines serums never work on (legendaries, mythicals, Ditto), and its level-4 line now names the Research Beacon.

## 1.2.0+fabric (2026-12-08)

### New
- Field Research: research Pokémon families by winning raids, searching Abandoned Laboratories and studying Pokémon. Each family fills a 200-point meter with four levels.
- The Research Journal shows your specimen shelf: a jar per family, your study, your serums and your Boss Samples. You get one with your first research, or with `/ascend research journal`.
- Serums: craft Floor, Focus and Prime Serums once a family is researched, arm one for a family, and your next wild catch of that family gets better IVs (Floor: one stat at least 20; Focus: two stats at least 25; Prime: one chosen stat and one random stat at 31). `/ascend research serums`, `craft`, `arm` and `disarm`. Serums never work on legendaries, mythicals, Ultra Beasts, Ditto, raid catches, gifts or eggs.
- The Research Bench: craft one (three glass, copper / tumblestone / copper, three iron) and place it anywhere. Right-click it to put a Pokémon from your party in its capsule for a Quick (20 min), Standard (8 h) or Boss Analysis study, collect the research when the lamp turns green, and craft and arm serums at its serum bench. The studied Pokémon turns slowly inside the glass for everyone to see. Sneak and right-click with an empty hand to pick your Bench up again (up to 4 placed per player). Your study is yours, not the Bench's: it carries on if the Bench is moved.
- The Bench page tells you which Bench your study is in, and why the study buttons are greyed out while one is running (one study at a time).

## 1.1.4+fabric (2026-12-05)

### New
- Snobblemas: Tinsel, the Tinselpeak event material (capped at 60 a day), the Gift Box, ten Yuletide affixes sharing the event slot with the Hauntings, and the Christmas Star title.
- Developer player stats (Snobble Stats) are back in the release build, read with `/ascend admin devstats`. Players never see them.

## 1.1.3+fabric (2026-12-04)

### Fixed
- Promoting to Awakened or Radiant, and Overreach, now count the Apex Shards you carry as items. You no longer have to right-click each stack first: confirming takes just what is missing from your carried shards.

## 1.1.2+fabric (2026-12-04)

### Fixed
- Rewards no longer fill your inventory. You keep one stack of each material as items to trade; the rest goes straight into your wallet, with a chat line saying how much. With a full inventory, all of it goes to the wallet instead of dropping at your feet.

## 1.1.1+fabric (2026-11-29)

### Changed
- Spooky Essence no longer drops now that Halloween is over. Essence you already have keeps working.

## 1.1.0+fabric (2026-11-27)

### New
- Abandoned Laboratories: ruined labs hidden across the overworld. Search their containers for Ascension materials (every player gets their own loot from each one), but watch out for the tough tier-3 guards inside.
- 20 new traits and 8 new Uniques, and a Transcendent recipe for every pair of Uniques: 105 in all.
- Transcendence at the Fuser: with Project Fusion, fusing two Pokémon that each hold a Unique can bond them into one Transcendent. The bond is for good and can never be split.
- Rarity sparkle: a small sparkle on Cobblemon's party bar and Summary screen shows each Pokémon's rarity. Hover it to see what that rarity means. Needs Snobblemon Client 2.25.0.

### Changed
- The top two rarities have new names: Legendary is now Awakened and Mythical is now Radiant. Your Pokémon keep their rarity.
- The AscensionDex is easier to use: a Back button on every screen, one screen size throughout, trait ranks on the home screen, real odds when you Reforge, materials grouped by use in the Wallet and a Guide you can skim.
- Radiant Pokémon shine with a shimmering pearl frame in the Dex.
- Enemy traits shown by the Scouter and Inspect now say what they do.
- Dex screens open through Snobblemon Client. You no longer need the WebGUI mod; update to Snobblemon Client 2.25.0.

## For server owners: the Threat system (in 1.1.0, off by default)

- **Threat bands.** `threat_1` to `threat_7` enemy tiers. With the new `threat.enabled` setting on, legacy tiers fight as their bands. Bosses get bonus rank credits, and from Threat V a Unique. Threat VII enemies are Perfected, and each has a Unique. Owners can override the tiers with `config/ascensionlib-enemy-tiers.json`.
- **Rarity aura.** With Threat on, every profiled Pokemon fights with +0 to +26% Atk, SpA, Def and SpD by rarity, applied after the affix caps.
- **Apex Shard.** A new tradable material, earned only from raids. With Threat on, the two top promotions, Overreach and Fusion also cost Apex Shards.
- **Threat rewards.** Tower completions pay by band, with one Core roll each. Raids pay Apex Shards, attunement and dust by tier and damage share. Daily caps apply to Core rolls and Apex payouts.
- **New API** for CobbleTowers and CobbleRaids: `settleTowerCompletion(..., threat)`, `settleTowerBoss(..., threat)`, `towerCompletionExtras(..., threat)`, `settleRaid`, `threatEnabled` and `recommendedThreat`. Older callers are unaffected.
- **Telemetry.** Encounter events carry the team's rarity, and raids log an encounter event.
- See `docs/BALANCE-THREAT.md`. With Threat off, every encounter fights and pays as in 1.0.0.

## 1.0.0+fabric

The first full release (Fabric build). Server-side Fabric mod for Minecraft 1.21.1 with Cobblemon 1.8.1 or 1.8.2; clients need WebGUI.

### Commands
- Players need only `/ascend dex` (the AscensionDex reaches every page), `/ascend guide`, `/ascend status` and `/ascend scout`. `inspect`, `craft`, `fuse`, `sigil` and `wallet withdraw|deposit` are operator-only under `/ascend admin`; `help`, `party`, `ui` and `wallet gui` are gone (the Dex tabs and the page headers cover them).

### Item art
- With Polymer installed, the mod adds its item models and textures to the server resource pack by itself and merges its item model files with other packs' (no manual zip, no lost sprites when another pack uses the same base item). Polymer stays optional.

### Progression
- Every captured or hatched Pokémon gets a rarity (Common to Mythic) and modifiers; 34 modifiers with ranks I to V.
- Upgrade, Refine, Reforge, Perfect (a raised floor), Overreach (a one-shot gamble that seals the slot) and Promote.
- Uniques (Catalyst plus a Tower Mark) and Fusion into Transcendents.
- Attunement goes to the Pokémon that actually fought, and a Pokémon with no profile is told why and can be given one with an Ascension Sigil.
- Rare respec items: the Hourglass of Undoing (resets ranks, returns credits; refused on a Pokémon that has Overreached) and the Unbinding Prism (a free Unique swap).

### Wild Pokémon and where profiles act
- Profiles act against every wild Pokémon and every trainer's Pokémon, in every dimension, and everything you catch or hatch gets a profile. Fights between players are native for both sides.
- Each dimension has a tier: 1 is the ordinary rarity table, higher tiers shift toward rarer (tier 5 gives 7% Mythic and 19% Legendary, against 0.1% and 0.9% at tier 1), tier 0 switches profiles off. The default tier, per-dimension tiers and the rarity table are in `config/ascensionlib.json` (`zones`).
- Pokémon you already own keep no profile until you use an Ascension Sigil.

### Economy
- A per-player wallet of eight materials, also as real items with resource-pack art: tradable vouchers (a 3% withdrawal fee, rounded up) and loot that joins the wallet when carried. Tower Marks are bound.
- Tower completion chests: a guaranteed pile, a quality tier from challenge cards, Ascension cycle and a clean run, and a crown of notable items; a floor-5 mini chest; a daily limit of 20 full chests, then 25% dust.
- The Hourglass can be bought with 90 Tower Marks.

### Battle overlay
- Momentum shows as a standing badge with its stacks, and Wardstone and Ensnaring flash when they act, for both sides, next to the bleed badge.

### Logging and measurement
- A telemetry log for balancing (every economy operation, crafts and refusals, new profiles, encounter results, sessions, material supply) and for performance (server tick, store writes, page requests, and the pages' own render times). See `docs/PERFORMANCE.md` and `tools/telemetry_report.py`.

### Screens (WebGUI pages)
- Craft, Fusion, Inspect, Wallet, the AscensionDex (party, wallet and guide tabs), the completion reveal and an overlay (capture cards, scouting panel, bleed badge).
- Pages scale to the screen and each player sizes them (60 to 160 percent, saved on the server; the − and + in each page header).
- An in-game guide (`/ascend guide`) and a wiki handoff, generated from one source with every number read from the code.

### Items and tooltips
- Hand-drawn 32x32 art for all nine items (drawn in code, reproducible), rarity-coloured tooltips, the AscensionDex reskin.
- A crest for every modifier on the craft, inspect and overlay pages: the plate's shape shows the slot (hexagon prefix, shield suffix) and its colour the theme; Unique powers have their own, and the four type-bound modifiers (Type Focus, Mastery, Ward, Bulwark) take the colour of their chosen type.

### Safety and operations
- The progression store is backed up before any schema upgrade (and the upgrade is refused if the copy fails), at server start and daily (the newest 14 kept), and on demand with `/ascend admin backup`.
- Store writes are measured at 0.6 ms each on an ordinary disk (see `docs/PERFORMANCE.md`).
- Runs on Cobblemon 1.8.1 and 1.8.2.

### Licence
- Released under the MIT licence.

### Known limits
- Tooltip frames and backgrounds by rarity need Minecraft 1.21.2 or later.
- Core pity is not built (deferred by design).
