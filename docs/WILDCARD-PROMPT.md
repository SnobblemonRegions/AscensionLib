# Build Wildcard

Build **Wildcard**, a new server-side Fabric mod for our Cobblemon server (Minecraft 1.21.1, Cobblemon 1.8.2, Java 21). It is a rules engine for gameplay. The owner and staff should be able to invent, test, publish and undo new rules for battles, PvP, dungeons, crafting and world events as data, in game, without a rebuild or a restart.

You own the design and the build. This document gives you the goal, the facts already checked, the limits and how the result will be judged. Where it does not decide something, decide it yourself, write the decision down in a line or two, and keep going.

## Why we want it

We already have good content, but nearly every new idea costs Java:

- **Expeditions** (AscensionLib): each of the 13 is its own `*Venue.java` class, about 4,000 lines together. A new puzzle means a new class.
- **Battle effects**: `ascension-fx.js` is 2,739 hand-written lines. CobbleTowers has a second effect module of its own.
- **Modifiers**: Towers, Raids and Dungeons each have their own kind. A good one in a tower cannot be used in a dungeon.
- **The mods find each other by reflection**, one hand-written bridge at a time.
- **PvP has nothing.** No arenas, no formats, no ladder. Fights between players are plain Cobblemon.

Wildcard should make the next hundred ideas cheap, and let one idea work everywhere.

## The core idea: one card, every mode

A **card** is a small rule in data: *when* something happens, *if* some conditions hold, *do* some effects, with state it can remember. Cards attach to a **scope**: the world, a region, a dungeon run, a battle, a team, one Pokemon or an item.

The same card file must work unchanged wherever its scope makes sense. As an example of the calibre we want:

> **Hot Potato.** The first Pokemon to land a hit starts a fuse. Whoever is hit next takes it over. After four turns it bursts on whoever holds it.

In PvP that is a drafted rule both players play around. In a dungeon it is a curse on a room. On a crafted charm it is something you bring on purpose. Written once.

Battle cards have to act inside the Showdown simulator, because damage, stat stages, weather and turn order live there. So a card has two halves: Minecraft-side effects run in Java, battle-side effects compile to a small, bounded instruction list that one JavaScript interpreter runs. Never generate JavaScript from data and never use `eval`.

## The six pillars

1. **The engine.** Triggers, conditions, effects, variables, timers, scopes, stacking and conflict order. Typed and validated when loaded, with errors that name the file, the field and the fix. Other mods can add their own triggers, conditions and effects through a small public API.

2. **The Lab.** This is what makes Wildcard more than a config system. Before a battle card is published, the server plays it against itself: many simulated battles with and without the card, across varied teams, off the server thread. The report says how far it moves win rates and battle length, which types or strategies it favours, and whether it can stall or loop. Staff see a plain verdict such as "favours fast teams strongly; one battle in 40 never ends". Cards that crash or never end cannot be published.

3. **The Workshop.** Create and edit cards in game with guided menus: pick a trigger, add conditions, choose effects, read the rule back as one plain English sentence. Draft, test in a private sandbox, send to the Lab, publish, roll back. Files on disk and the Workshop edit the same data, with history. Anything already running finishes on the version it started with.

4. **The Arena.** Opt-in PvP built out of cards. Players queue or challenge, then ban and draft rules before the fight. Teams can be levelled and healed copies, so nobody risks or changes their real Pokemon. Include spectating, a rating, seasons, and formats defined entirely in data. Handle disconnects, forfeits, timeouts, win trading and alt farming.

5. **Encounters.** Rooms, objectives, puzzles, waves, bosses, choices, checkpoints and rewards as a graph in data, usable by dungeons and by structures in the world. Each player can have their own state and their own answer, as our expeditions do today.

6. **The Forge.** Crafting as a process, not only a grid: ingredients matched by properties (a Pokemon's type, an item's history, a place, a time, weather), stations, steps, risk, quality and discovery. The best thing it makes is **player-made challenges**: a player forges a key out of cards they have collected, and it opens a run or an arena match under those rules that others can play. Rewards follow the difficulty the server measured, never what the maker claims.

Above all six sits **explainability**. `/wildcard why` shows a player what is affecting them right now in plain words, and gives staff the full trace of which card did what, and when.

## The quality bar

- A launch card must change a decision the player makes. "+10% damage" on its own is not a card.
- Ship at least 24 cards. At least 12 must work in three or more modes. Someone who reads the list should want to try half of them tonight.
- Everything a player sees needs feedback: a name, a sentence, a sound or particle where it helps, and a reason when something is refused.
- No placeholder content, no "coming soon", no TODO in a shipped path. Fewer finished things beat more half-finished ones.

## How flexibility will be judged

"Flexible" is a claim you have to prove. When you think the engine is done, freeze its Java and JavaScript and build all of these using **data only**:

1. A two-against-two PvP format where teammates share one pool of health, and each team drafts one rule against the other.
2. A dungeon room where the floor floods a little on every knock-out, and Water Pokemon benefit.
3. The Midnight Carnival's Voltorb Flip puzzle (`CarnivalVenue.java`, 400 lines), private to each player.
4. A recipe that only works in a thunderstorm, with an Electric Pokemon beside you, and can fail in an interesting way.
5. A weekend event that changes wild battles in one biome, starts and ends by itself, and leaves nothing behind.
6. Three more that you invent *after* the freeze, aimed at whatever you suspect the engine is worst at.

If one of them needs code, add the missing **general** ability, never a special case for that test, and then repeat the exercise with a new idea. Report honestly which ones needed it.

## Facts already checked

Checked on 2026-12-25. Trust them, but confirm any API against the pinned jars before you write code against it. Do not write Minecraft or Cobblemon calls from memory.

**Where things are.** `SnobblemonRegions/AscensionLib`, `ascensionDungeons`, `SnobblemonRaids` and `CobbleTowers` are public. Read each one's `CONTEXT.md` and `CLAUDE.md` where it has them. SnobblemonRaids' `CLAUDE.md` and `cobbleraids-dev` skill are the best statement of how we work; follow them here too.

**Battles**
- `com.cobbleraids.api.showdown.ShowdownExtensions` is the only safe way into the simulator. `registerModule` installs a JavaScript module and `registerFormatFields` adds data to every battle's start, PvP included. Register from a `preLaunch` entrypoint. A field is limited to 8,192 characters, and the first provider to use a name wins. Do not patch Showdown's files yourself: other mods already fight over them, and SnobblemonRaids ADR 0002 explains the damage.
- AscensionLib's and CobbleTowers' modules both wrap `modifyDamage` on the battle's own `actions` object. Yours must work with both loaded.
- Key battle data by the packed Pokemon uuid (`effectedPokemon.uuid`), as in AscensionLib's `docs/BATTLE-ADAPTER-DESIGN.md`, section 4.
- `BattleBuilder.pvp1v1` and `pvp2v2` take a function that supplies each player's party. That is the clean way to fight with drafted or levelled copies.
- `CobbleRaidsEncounters` starts boss battles that another mod owns, for one to four players.

**Rewards and zones**
- AscensionLib's `docs/DUNGEONS-CONTRACT.md` and `docs/COMPATIBILITY.md` list the stable entry points for paying rewards once and for opening rated zones.

**Screens**
- Our pages are drawn by the Snobblemon Client through `net.snobblemon.server.SnobbleUi`; see `SnobbleLink.java` in AscensionLib. The README there still says WebGUI, which is out of date.
- Players need no client mod from Wildcard. Everything must be usable through chest menus, dialogs in chat and commands. Pages on the Snobblemon Client are a welcome upgrade, never a requirement.

**Testing in a cloud container**
- Maven Central throttles cloud machines, and its 429s can look like 404s. An init script that puts `https://maven-central.storage-download.googleapis.com/maven2/` first, in `pluginManagement` as well, fixes it. Do not commit that script into the build.
- Fabric's headless game test server boots with Cobblemon 1.8.2 and starts a real battle in under a minute, with no EULA step. Copy the runtime dependencies in AscensionLib's `build.gradle`, including ICU on the server run's classpath.
- That server runs ticks as fast as it can while Showdown runs in real time, so a battle test must pace itself or it times out before turn one. A first attempt with two Pokemon that had no entities reached turn 1 and stayed there. Finding out why is one of your first jobs.
- The simulator Cobblemon unpacks (`run/showdown`) runs directly in Node: about 390 very short 1v1 battles per second on one core. That speed makes the Lab practical. Real six-Pokemon battles will be slower, so measure them.
- AscensionLib's `validation/showdown/ascension_fx_test.js` is a good model for simulator tests. In the container it passed its first 22 checks, including running beside Towers' module, and then stalled for a reason not yet found.
- `project-fusion-fabric-2.1.0.jar` is needed to compile AscensionLib and comes only from CurseForge, which the container cannot reach. Wildcard must not need it.

## Limits

- **Server-side only.** It must run on a server with only Fabric API and Cobblemon. Raids, AscensionLib, Towers, Dungeons, Polymer and the Snobblemon Client are all optional: when one is missing, the parts that need it switch off and say so. Without CobbleRaids, battle cards are off and everything else works.
- **Do not change the other repositories.** If you need something from one, write the request as a short document, as AscensionLib's `docs/COBBLETOWERS-REQUESTS.md` does, and work without it.
- **Protect the economy.** Pay through AscensionLib's contracts. Never pay Ascension Cores; Towers are their only source. Every payout happens exactly once, even after a crash or a retry.
- **Protect players' Pokemon and items.** Arena and sandbox fights use copies. A crash at any moment may cost a match, never a Pokemon or an item.
- **Ordinary PvP stays native.** Ascension modifiers stay off in PvP, a decision made earlier for balance. Wildcard rules act only in matches both sides accepted, and equally on both sides.
- **Cards are data from people who make mistakes.** Bound everything: loops, chained triggers, spawned entities, state size, time per tick. A bad card is switched off and reported. It never takes down a battle or the server. Fail open for the game, closed for the card.
- **Performance.** With 50 active cards and 40 players, average under 1 ms per tick. No scans over all entities or players every tick. Measure it and report the number.
- **Permissions.** Editing, publishing and rolling back are separate permissions, and every change is logged with who made it.
- **Original names and art only.** The server sells ranks.

## How to work

Work in a new repository for Wildcard. If this session has none, ask the owner for it first; it is the one thing you cannot do without them.

Go in thin, complete slices, and do the riskiest thing first:

1. **Proof.** One card, from one file, working in a PvP match, in a dungeon-style encounter and from a crafted item, with `/wildcard why` explaining it. Prove it with a real battle on a headless server. If this turns out to be impossible as described, stop and say so before you build anything on top of it.
2. **Engine and Lab**, with a dozen cards.
3. **Arena.** It fills our biggest gap, so it is the first thing to release.
4. **Encounters**, then **the Forge**, then **the Workshop** over all of it.
5. **The flexibility test**, then polish, documentation and the full card set.

Each slice ends playable, tested and committed. Keep the rules in plain Java with no Minecraft classes, so they can be tested quickly, and keep the Minecraft layer thin. Keep a `STATUS.md` with what works, what was verified and how, and what comes next, so a fresh session can pick it up.

Before you call a slice done, play the attacker for a while: disconnect mid-draft, reload a card mid-battle, publish a card that triggers itself, crash between winning and being paid, craft with a full inventory, join two queues at once. Fix what you find and keep the tests.

Ask the owner only when the answer would change what you build and cannot be undone cheaply. For anything else, choose, note it and continue.

## Done means

- The flexibility test is passed, with an honest account of what needed engine changes.
- A clean build, and tests that ran real battles on a real headless Cobblemon server, both with only Cobblemon installed and with the companion mods you could obtain.
- A Lab report for every shipped battle card.
- A short staff guide that takes someone who has never written code from nothing to a published card, a player guide, and a reference generated from the engine itself.
- A checklist for the owner of what still needs a real client and real players to confirm: how things look, feel and read.

Report what you saw, not what you expect. Say plainly what was not tested. "It compiles" is not evidence that a rule works in a battle.
