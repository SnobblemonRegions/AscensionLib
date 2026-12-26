# Big ideas for the server

In order of the owner's preference. New ideas sit below the favourites until ranked.

| # | Idea | In one line | Status |
|---|---|---|---|
| 1 | Wildcard | Gameplay rules as cards that work in PvP, dungeons, crafting and events | Owner's favourite. Prompt written, demo made, not built |
| 2 | One of One | Any catch can be the only one like it, with a public record of who found it and a weekly show to prove whose is coolest | Owner's second favourite |
| 3 | Ascended Forms | The right recipe of Ascension modifiers physically transforms a Pokemon | Owner's idea, growing out of Upbringing. Looks tested, not built |
| 4 | Upbringing | Every Pokemon evolves like Eevee: how you raise it decides what it becomes | Liked by the owner, who turned it into Ascended Forms |
| 5 | Living Wilds | Wild Pokemon become a real, shared population with a history players can change | Idea, needs a rework: see its known problem |
| 6 | Deep Bench | A weekly team war where every Pokemon you own can matter, and each one fights once | Not chosen by the owner |
| 7 | Heist | Show your rarest Pokemon in a museum that rivals can break into, without anyone losing a real Pokemon | Not chosen by the owner |
| 8 | Rewind | Every battle on the server can be reopened at any turn and played from there, so each loss becomes a puzzle | Core tested. Not chosen by the owner |
| 9 | Signature Moves | Craft one personal move for a Pokemon from parts, within a budget, and animate it yourself in Lua | Built, see SIGNATURE-MOVES.md |
| 10 | Gym League | Players open their own gyms in The Arena, a separate world; others draft a team, bring one Ace and try to beat eight of them | A small version can be played (three gyms, three hearts), see gym-league/README.md |

**Quality of life**, in recommended order. Details are at the end.

| # | Improvement | In one line | Status |
|---|---|---|---|
| Q1 | Smart Box | Find, sort, lock and clear Pokemon by their modifiers | Built, see SMART-BOX.md |
| Q2 | Lineups | Save teams and swap to one with a click | New |
| Q3 | Right Now | One page showing everything live and what you have left today | New |
| Q4 | One Party | One group that works for raids, towers and dungeons, with a "looking for players" board | New |
| Q5 | Welcome Back | A short summary of what happened while you were away | Built, see WELCOME-BACK.md |

## 1. Wildcard

Staff create, test, publish and undo gameplay rules without a rebuild or restart. A Lab simulates battles to measure each battle card before it goes live, an Arena lets players draft rules in PvP, and players can forge challenges for each other.

- Build prompt: [WILDCARD-PROMPT.md](WILDCARD-PROMPT.md)
- Playable concept demo (private to the owner): https://claude.ai/artifact/8yXCukNvud6NPkC5bXQV8u

## 2. One of One

The owner's direction: players mostly want to have the coolest and rarest things. So make rarity visible, provable and contested.

**What is missing today.** A shiny Charizard looks the same as every other shiny Charizard. More of them appear every week, so each one means less. Nobody can tell who found one first, and there is nowhere to settle whose is best.

**Lessons from other games**
- Counter-Strike: two copies of one skin can differ in price 100 times or more because of the random pattern on them. People chase a particular pattern, not only a tier.
- Trading cards: event and staff-stamped cards usually gain value, because where a card came from is part of it.
- Dress to Impress: showing off is a game in itself, but friends voting for friends ruins it.

### Part 1: Finishes (luck)

Any wild catch, even a Bidoof, has a small chance to carry a finish: a look laid over the Pokemon such as cracked obsidian, frost, stained glass or a night sky. The pattern falls differently on each one, so two Obsidian Gengars are not the same, and some patterns become famous.

- **Numbered and finite.** Each finish has a fixed print run for the whole server: "Obsidian, 17 of 100". When the last is found it is retired for good, and everyone is told.
- **It carries its history.** Who found it, where, when, and every owner since. The finder's name stays on it forever.
- **The Register.** Anyone can look up every finish, how many are left and who holds them. Staff-made copies are marked as such, so rarity can be trusted.

### Part 2: Crowns (records)

Every species has two crowns, Largest and Smallest, held by one player each. Every catch is measured. That is about 2,000 titles, so tonight's Rattata could be a server record, and somebody can take yours tomorrow. The previous holder is told who took it.

### Part 3: The Show (taste)

A weekly contest with a theme, such as "Haunted", "Tiny but terrifying" or "Best under water".

- Dress an entry: cosmetic item, name, ball, backdrop, pose and entrance.
- Everyone votes by picking between **two entries at a time, with owners hidden**. That makes friend voting hard, and voting is quick and fun by itself.
- The final is live on a stage, with the crowd watching.
- The winner stands as a giant statue at spawn for a week and wears a real Cobblemon contest ribbon for good.

**How the parts work together.** Luck gives everyone a chance on every catch, records reward hunters, and taste rewards style. A new player with a funny, well-dressed Magikarp can beat a veteran's legendary.

**Rules it must keep**
- Looks only. No stats, ever.
- Never sold for money, and ranks give no better odds. Rarity that can be bought is not status.
- Print runs are never reopened. One broken promise ends the whole idea.
- A finish is visible in the wild, and the player it appeared for gets a short first chance to catch it.
- Bred, duplicated or staff-spawned Pokemon never carry a numbered finish.
- Names and entries can be reported and removed.

**What was checked (2026-12-25, Cobblemon 1.8.2)**
- Cobblemon can lay an extra texture, glowing or see-through, over a Pokemon when it carries a certain tag. It does this itself for alpha eyes and Pikachu's caps. Players would get the art through the server resource pack, with no new client mod.
- CobbleRaids already does this for renowned raid bosses: a bronze tint per species, sent through Polymer's server pack (`RenownLook.java`, `tools/renown_skins.py`). It tints the player's existing texture and copies no art. Patterned finishes go further and need original overlay art.
- It stores a size, a cosmetic item, an original trainer and marks on each Pokemon.
- It ships 47 contest ribbons. Nothing else in its data files awards them.
- CobbleRaids already has titles, trophies and a Hall of Legends, and CobbleTowers has cosmetics and a records hall. Reuse them.

**What already exists elsewhere.** Many servers have special skins. Shiny Rarities adds rarer recolours, Unique Legends limits legendaries to one per server, and Cobble Contests adds stat-based contests. Numbered runs, ownership history, stealable size crowns and blind voting were not found together anywhere.

**Biggest unknown.** Whether one overlay looks good across many body shapes, and how large the resource pack gets. Each species needs its own fitted texture, so begin small.

**Prove first:** 20 species, three finishes, crowns for every species, and one Show. If players start asking each other "what number is yours?", it works.

**With Wildcard:** finishes, themes and show rules can be cards, so staff can run a new season without new code.

## 3. Ascended Forms

The owner's idea (2026-12-25): **the right combination of Ascension modifiers changes a Pokemon's physical form.**

Until now a great set of modifiers was a list of numbers. Now the build is something everyone can see from across spawn.

**Owner decisions (2026-12-25):** a form changes only the look and the second type, with no extra power. The server uses the Complete Cobblemon Collection.

### Three steps

| Step | What it takes | What happens |
|---|---|---|
| **1. Stirring** | Two modifiers of one Resonance theme | Small signs: glowing eyes, a few particles |
| **2. Theme form** | Three of one theme | A clear new look for that theme |
| **3. Ascended Form** | An exact, secret recipe of four | A full transformation: body, name, second type |

Steps 1 and 2 sit on the Resonance bonuses that already exist (115% for two, 130% for three), so many Pokemon players own today would change the day it launches.

**Theme forms:** Tempo crackles, Toxin is veined and sickly, Predator is scarred and red-eyed, Bulwark is plated in stone, Vitality is covered in new growth.

### First recipes

All use real modifiers and fit the slot limits. All of them are proposals.

| Form | Recipe | Second type | Look |
|---|---|---|---|
| **Cinderbound** | Smoldering, Searing Touch, Last Stand, Insulated | Fire | Charred black with glowing cracks and burning spikes |
| **Crystalline** | Hardening, Stalwart, Thorns, Physical Force | Rock | Faceted crystal with shards along the back |
| **Overgrown** | Healthy Force, Restorative, Triumphant, Wardstone | Grass | Moss, leaves and blossom |
| **Plaguebearer** | Venomous, Venom Touch, Exploit Weakness, Purging | Poison | Swollen veins, dripping sludge |
| **Stormrunner** | Swift Strike, Opening Strike, Ambush, Fresh Legs | Electric | Lightning markings, trailing sparks |
| **Blood Moon** | Executioner, Momentum, Relentless, Siphon | Dark | Black and crimson, slightly larger |

The recipes tell a story. Cinderbound burns others, shrugs off burning, and hits hardest when nearly dead.

**Species secrets.** A few recipes do something special on one family. Crystalline on Onix is the obvious first one: fans have wanted Crystal Onix since the anime.

### Finding them
- Recipes are not listed. Hints turn up in expeditions, laboratories and Field Research: "What burns, and will not be burned..."
- The craft bench shows "Something stirs" when three of the four are in place.
- The first player to find a form is announced and credited in the Dex for good.
- New recipes can arrive with each season.

### Luck and work
Simulated with even odds for every modifier, which may differ from the live weights:

| Chance on a fresh catch | |
|---|---|
| Epic with three of one theme | 2.5% |
| Legendary with three of one theme | 9% |
| Mythical with three of one theme | 21% |
| Mythical matching any of the six exact recipes | about 1 in 4,000 |

So theme forms are a regular thrill, and Ascended Forms are built on purpose, by Reforging. That gives crafting a goal people can see.

### Rules it should keep
- **A form replaces nothing without consent.** The first change asks, and any player can hide a form and keep the classic look.
- **Reforge away a modifier in the recipe and the form fades.** Put it back and it returns.
- **The recipe is the price.** Four chosen modifiers are rarely the four strongest. The form adds its type and look, not extra stats.
- **PvP stays as decided:** modifiers are off there, so the type change is off too. The look stays.
- Uniques and Transcendents keep their own slot and are not part of recipes at first.
- Evolution keeps the form, because it already keeps the modifiers.
- Trading keeps the form.

### What was tested (2026-12-25)
- **The look.** Cinderbound, Crystalline and Overgrown were generated by code, with no hand-drawn art, on Cobblemon's own Charizard, Onix, Gengar and Snorlax models. They read clearly on all four. The first try wiped out Gengar's face. Protecting eyes and mouths fixed that, though some eyelids keep their old colour.
- **The battle side.** One Pokemon can carry its own type through a battle on Cobblemon's engine. See Upbringing below, including the balance numbers and the warning about Steel.

These were still pictures in a browser, outside the game.

### The Complete Cobblemon Collection: leave it out
Its licence (version 1.8.4, read 2026-12-25) forbids altering its assets, making derivative works from them, and using them to generate content with AI.

It supplies the standard model for only 128 species, mostly legendaries, Ultra Beasts and Paradox Pokemon. Cobblemon supplies its own for the other 896 of its 905.

**So forms are for those 896 species.** The other 128 get none unless the pack's author, Xcavalier, agrees in writing. This suits the game too: forms make ordinary Pokemon special, and legendaries already are.

The same licence bans the pack on any server that makes money, directly or indirectly, without written permission. Forms must never be sold either way.

### Biggest unknowns
1. **Does it work in the game?** Recolours have a proven route: CobbleRaids sends them for 132 raid species. Spikes, crystals and leaves need extra model files per species, which is untested.
2. **How far a layer can go.** Cobblemon layers can carry their own texture, tint, glow, transparency and scrolling movement. How that looks in the game is unseen.
3. **Showing the new type** on Cobblemon's normal screens.
4. **Pack size**, if every species gets every form.

### Prove first
One recipe, Cinderbound, on three species in the real game, recolour first and spikes second. If it makes people stop and ask "what is THAT?", add the rest.

### With the other ideas
Wildcard could hold recipes as cards, so staff add a form without a rebuild. One of One's numbered finishes could sit on top.

## 4. Upbringing

**What if every Pokemon evolved like Eevee?** How you raise a Pokemon decides what it becomes.

**The insight.** Evolution is the best moment in Pokemon, yet it is nearly always the same. Of the 900 species read from Cobblemon 1.8.2's files, 435 evolve and only 13 can become more than one species (regional forms not counted). Every Charmander on every server ends as the same Charizard. Pokemon stories say how you raise one matters. The games barely do.

### How it plays

Three things shape a Pokemon as it grows:

| What you do | What it changes | Example |
|---|---|---|
| **Where it lives** (its pasture, and where you travel together) | Its second type | Raised in snow: Ice |
| **What it fights** | A small instinct | Beat many Dragons: it stands firm against them |
| **What it eats** | Its colours | A diet of blue berries: blue flames |

When it evolves, its life catches up with it. Charmander raised on a glacier becomes a **Frostborn Charizard**, Fire and Ice, with pale scales. Raised in a swamp among Bugs, it becomes something else.

**You see it coming.** A growth page shows what it is leaning towards, such as "Ice, strongly", and early signs appear on the Pokemon itself: frost on its breath, a tint on its scales. Nothing is decided by surprise.

**Pokemon that never evolve** go through it once, at a high friendship milestone.

**Love the original?** Keep it as it is. A classic Charizard is always a choice, never a weaker one.

### Why this could change the server
- **Everyone's team is their own.** Eighteen homes, and dozens of instincts and colours, across every species.
- **Weak wild catches become the best thing to find.** A young Pokemon has its whole life ahead. Catching a level 12 Mareep is a beginning.
- **Forgotten Pokemon get another chance.** A new type can fix what always held a favourite back.
- **The world matters.** Where you build, which pastures you keep and which berries you grow shape your team. People will build a ranch in the Nether for a reason.
- **Nobody can copy a guide on day one.** Players experiment, compare and argue about the best way to raise a Gible.

### How it stays fair
- It is a trade, not an upgrade. Base stats never change, and the old second type is lost.
- It gains one good move of its new type.
- A handful of combinations are banned, starting with Shedinja's.
- Moving a grown Pokemon does nothing. Raising it again takes a rare item and real time, so choices matter without being permanent mistakes.
- Staff choose for PvP: classic types only, or open.
- Home counts time played with the owner online, so leaving the game running overnight gains nothing.

### What was tested (2026-12-25)
On Cobblemon 1.8.2's own battle engine, outside Minecraft (`docs/proofs/upbringing.js`):

- **One Pokemon can have its own types.** A Fire and Ice Charizard kept them after switching out and back, was hit by a Ground move that a normal Charizard ignores, and left every other Charizard unchanged.
- **Balance looks manageable.** 457 random type changes to fully evolved Pokemon, each measured over 50 battles before and after. The average win rate moved by 4 points. Three in four moved by 15 points or less, though 17% gained more than that and 6% lost more.
- **The weakest often gained most.** Purugly went from 22% to 58% as Normal and Ghost. Ferrothorn, already strong, fell from 76% to 48% as Grass and Bug.
- **Steel is too good.** It added 15 points on average, more than any other type, so it needs a cost.

These were simple one-against-one battles with basic moves and no abilities or items. They show direction, not final balance.

### What makes it possible
- Cobblemon already has 36 evolution requirements based on biome, events for evolution and battles, and pastures.
- CobbleRaids already recolours 132 raid species through the server's resource pack without editing artwork. The same method can tint upbringings.
- AscensionLib already adds its own rules to the battle engine.

### Not tested yet
- Showing the new types correctly on Cobblemon's normal summary and battle screens. **This is the first thing to check.**
- How good the tints look. Tints are the cheap start; frost, moss or glowing cracks would need art.
- Whether the new types behave with Mega Evolution and Terastallization.

### What already exists
Cobblemon has fixed regional forms. Packs add hand-made variants, Delta species and fusions, and one adds looks by biome without changing types. Fan games show the appetite: Infinite Fusion's whole draw is unexpected combinations. A system where any Pokemon is shaped by its own life was not found.

### Prove first
Ten well-loved families, six homes (snow, desert, ocean, jungle, cave, Nether), types and tints only. If players start asking "how did you raise that?", add instincts and diets.

### With the other ideas
Wildcard cards could add a new home or instinct without a rebuild. One of One gives the rare finish, and Upbringing gives the one you made yourself.

## 5. Living Wilds

Today a spawn is a dice roll: a Pokemon appears from nothing and is forgotten when it despawns. In Living Wilds the server keeps a real population for every region, and what spawns near a player is drawn from it.

**Known problem (raised by the owner, 2026-12-25).** Legends were meant to earn their names by beating trainers. That will not happen: a lone wild Pokemon faces a party of six, and can be caught without a battle at all. Cobblemon 1.8.2's own spawn files put wild levels at roughly 20 to 40 on average. If this is built, legends must come from something else, such as escaping capture or leading a herd as an alpha. The rest of the idea does not depend on it.

**What players experience**
- **Causes, not odds.** Herds migrate with season and weather. Predators follow prey. Rare Pokemon appear for reasons players can work out: "the river is full of Magikarp, so something big is coming".
- **Named legends.** *(does not work as written, see above)* A wild Pokemon that beats enough trainers earns a name, grows, gains a scar or an odd habit, and keeps living in the world. The whole server can track one. Whoever finally catches it gets its full story: where it was born, who it beat, who nearly had it.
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

## 6. Deep Bench

A weekly war between teams for a dozen landmarks in the real world. Everyone fights with their whole collection instead of their best six, because **each Pokemon can fight only once a week**.

**How Cobblemon is really played, and what that means**

| What happens | What the idea does with it |
|---|---|
| Wild Pokemon are weak and alone. Players catch, knock out or ignore them. | Never asks a wild Pokemon to win. Catching is preparation, and the test comes later. |
| Players catch hundreds and use six. The rest are sold, traded, released or forgotten. | The boxes become the army. |
| Everyone ends up with a similar maxed team. | A team is used up after one fight, so breadth beats one perfect six. |
| Newer players cannot compete with maxed ones. | Everyone fights at level 50, on copies. A fresh catch is useful the same evening. |
| Friends are rarely online together. | Attack whenever you like. Defenders are played by the computer. |
| Late game is mostly waiting for rare spawns. | Each week gives a reason to go and catch something particular. |

**The week**
1. **Scout (Monday).** Each landmark announces its rule for the week, such as "nothing fully evolved", "only Pokemon caught in a swamp", "no two share a type", or "slowest moves first". Players go out and catch for it.
2. **Dig in (Tuesday).** Players post squads of three to defend landmarks and choose their moves and order.
3. **War (Wednesday to Saturday).** Attack with three of your own. Whatever you send is spent for the week, win or lose.
4. **Last stand (Sunday evening).** One landmark is decided live, players against players, with everyone else watching.

**Defenders do not need to win.** The computer will usually lose to a person. A defence is scored by how many fresh Pokemon it used up before it fell. A clever squad of three that costs the enemy nine is a triumph, and its owner logs in to read how it happened.

**Why people would come back**
- The Bidoof from day one can be the reason a landmark holds.
- Every login has something to do in ten minutes, and something to read about what your squad did.
- Teammates need each other's collections: "who has a Trick Room Pokemon that hasn't fought?"

**Rules it must keep**
- Copies fight. Nothing is lost, trapped or locked away, and the originals stay usable everywhere else. Pokemon GO's gyms are the warning here: defenders got stuck, and strong gyms froze.
- Five attacks per player per day, so owning a thousand Pokemon or playing all day does not decide the war.
- Teams are balanced each season by how active people are, and the losing side gets help. All landmarks reset every week, so nobody snowballs.
- Quiet server? Fewer landmarks open, and computer teams fill gaps.
- Rewards are mostly looks, titles and a say in next week's rules. No Ascension Cores. Ascension modifiers stay off, as in all PvP.
- One account per person in a war, and a Pokemon traded during the week cannot fight again for its new owner.

**What already exists.** Cobblemon Secret Base Trainer lets a player leave a battle clone to guard a base. No territory war was found in a search of Modrinth and the web on 2026-12-25. That is not proof that none exists.

**What makes it possible.** Cobblemon 1.8.2 includes a battle AI and trainer actors, and its battle builder accepts a supplied party, so level 50 copies are practical. CobbleTowers already fights on healed copies in its Echo Duels, and has Clubs that could become teams.

**Prove first:** two teams, three landmarks, one week, about ten players. Measure whether people used Pokemon they had never battled with before, and whether the computer's defenders cost attackers enough to be worth placing.

**With Wildcard:** each landmark's weekly rule is a card, so new wars need no new code.

## 7. Heist

Show off your best Pokemon in your own museum. Rivals try to break in and steal the glory. **Nobody ever loses a real Pokemon.**

**The problem it solves.** The coolest things on a server sit in a PC box where nobody sees them. Showing off needs a place, an audience and some danger.

### How it plays

**Build your museum.** Each player gets a gallery with pedestals. Put your rarest Pokemon on them, and copies stand there for visitors to admire. Rarer exhibits and more visitors raise the museum's Fame.

**Set your guards.** Pick a few of your Pokemon and draw their patrol routes. Each notices intruders its own way:
- Growlithe follows a scent trail.
- Noctowl sees in the dark.
- Magnemite trips an alarm when metal passes.
- Snorlax sleeps in a doorway and wakes if you run.

**Break in.** Take three Pokemon and five minutes. This is sneaking and puzzles, not a battle, and what each Pokemon *is* matters more than its level:
- Electric types cut the lights.
- Diglett opens a way under a wall.
- Ghosts look into the next room.
- Something tiny fits through a vent.
- A Psychic type pulls a key off a hook.

**Get out.** Grabbing the exhibit sets off the alarm, the exits change and every guard comes. Carrying a big Pokemon slows you down.

**If the owner is online,** they get one message: "Someone is in your museum." They can jump in and hunt the thief in person. If they are offline, the guards handle it.

### What gets stolen

The thief takes a **golden cast**, a trophy statue of that Pokemon. It stands in their museum with a plaque: "Stolen from Maya by Leo, 4 minutes 12 seconds, unseen." Maya's pedestal shows an empty outline.

Maya still has the real Pokemon and can watch how it happened. She can steal the cast back at any time. After three days it comes home anyway, but the theft stays in both museums' history.

So the most famous Pokemon on the server become the ones everyone has tried to steal.

### Why people would care
- Rare Pokemon finally have an audience, and being robbed proves yours is worth stealing.
- Common Pokemon become useful, because a Diglett can crack a museum full of legendaries.
- Every theft creates a rival, a story and a reason to log in.
- New players cannot win a battle against a veteran, but they can rob one.
- Once a month, the server's museum holds one enormous vault, and crews of four race to crack it.

### Rules it must keep
- Real Pokemon and items are never taken, locked or risked.
- Joining is a choice. A museum can be open to visitors with theft turned off.
- Owners must complete their own break-in before a museum opens, so none is impossible.
- Each museum can be robbed only a few times a day, and never by the same player twice in a row.
- Thieves are matched with museums of similar Fame. Robbing a tiny one earns almost nothing.
- Theft between friends or second accounts gives no Fame.
- Rewards are looks, titles and Fame. No Ascension Cores.

### What was checked (2026-12-25)
- **Demand.** Roblox's Steal a Brainrot, about collecting rare characters and stealing them from other players' bases, peaked at 25.9 million players at once (Guinness, October 2025). One tracker showed about 140,000 in late 2026. The hook is very strong, but it needs fresh content to last.
- **Losing loot.** Clash of Clans shows victims a replay, which makes them want revenge. Sea of Thieves gets its tension from carrying loot out. A GameSpot review of it complained about losing hours of work to bad luck, which is why nothing real is lost here.
- **Our own mods.** AscensionDungeons already opens private temporary worlds per run and deletes them afterwards, and its monsters already check line of sight. A break-in can happen in a copy, so no build is ever damaged.
- **Cobblemon 1.8.2** has Pokemon behaviours that data files can configure, though no patrol or stealth behaviour was seen among them. Guards need new code.
- **Others.** No Cobblemon heist was found on Modrinth or the web. Copies of Steal a Brainrot exist for Minecraft. Two small mods use Pokemon moves in the world.

### Biggest unknown
Whether sneaking past Pokemon feels fair and tense on a real server with lag. Guards must show clearly what they can notice.

### Prove first
One hand-built museum, six guards, eight break-in abilities and ten players. If people ask to run it again after being caught, build the rest.

### With the other ideas
One of One gives people things worth displaying, and Heist gives them a place and a threat. Wildcard cards can change the rules for a week, such as "lights out" or "everyone is tiny".

## 8. Rewind

Every battle on the server is remembered. Open any of them, slide back to any turn, take over and play it differently.

**The insight.** Players already create thousands of tense, one-off situations every week, and all of them are thrown away when the battle ends. Keep them, and the server makes its own content for as long as people play.

### What players get

**1. "I should have won that."** After a loss, slide back to turn 6 and try the other move. The real result never changes, but you find out whether you were right.

**2. "Leo lost this. Can you win it?"** Share any moment. Friends take over Leo's team at that exact turn, with the same health and the same opponent. Everyone sees how many people have solved it.

**3. The Daily Rewind.** Overnight the server searches the day's battles for turning points, where one choice wins and the obvious ones lose. The best becomes the same two-minute challenge for everybody. The team is lent to you, so someone who joined today can beat a veteran.

**4. Brilliant moves.** When someone escapes a nearly lost position, the server can tell and announces it: "Maya had an 8% chance and found the only way out." Anyone can click it and try.

**5. Sit in the champion's seat.** Replay the deciding turn of a tournament final, from either side.

### Why it is worth building
- Losing usually makes people quit. Here a loss is the start of something, and may become the puzzle everyone plays tomorrow.
- It needs no weekly work from staff, no big crowd online, and no rare Pokemon.
- It teaches people to battle without a tutorial.
- Chess shows the pattern works: Lichess has more than five million puzzles taken from real games.

### What was tested (2026-12-25)
Run on the battle engine shipped in Cobblemon 1.8.2, outside Minecraft, with small three-against-three battles (`docs/proofs/rewind.js`):

| Question | Result |
|---|---|
| Can a battle be reopened at any turn, exactly? | Yes. 173 of 173 saved turns replayed to an identical ending. |
| How big is a saved turn? | About 25 KB before compression. |
| Can the server find turning points itself? | Yes. It found one in 2 of 9 lost battles, taking about 5 seconds per battle. |
| Are they real? | Both held up over 400 fresh tries per move. |

One it found: Swampert faces a Gyarados on turn 4. The move played, Ice Beam, wins 14% of the time. Waterfall wins 11%. Switching to Gengar wins 70%.

The percentages assume both sides play like a simple computer player. A stronger one is needed before calling a move "the best".

### Not tested yet
- **Showing a battle that starts halfway through on a player's normal Cobblemon screen.** This is the biggest unknown, and the first thing to build.
- Full teams of six, held items, and raids, which use their own rules.

### Rules it must keep
- Rewinds give no experience, items or changed records. Copies only.
- Luck must not decide a puzzle: win it two times out of three, with different luck each time.
- Trying again to learn the computer's next move must not work, so its choices vary too.
- Battles between players stay private until both agree to share. Names can be hidden, and anyone can opt out.
- Puzzle searching runs when the server is quiet, away from the main game thread, with a time limit.
- Saved turns belong to one Cobblemon version. Old puzzles retire when an update changes the battle rules.

### What already exists
Showdown has replays you can watch. Daily VGC is a website with a daily battle built from prepared teams. CobbleTowers' Echoes let you fight a recorded team from the start. Taking over other players' real battles midway was not found for Cobblemon, though that search was short.

### Prove first
Reopen one finished battle at turn 5 in the real game. If that works, add sharing, then the Daily Rewind.

### With Wildcard
A turning point can be replayed under a different rule card: "Can you still win this with gravity on?"

## 9. Signature Moves

A fully grown Pokemon can learn one move that belongs only to it. Its trainer builds the move from parts.

**How it works**
1. Choose a type the Pokemon has.
2. Spend a fixed budget on parts: power, accuracy, priority, healing, a chance to burn, hitting twice, a stat boost. Strong parts cost more. A weakness, such as recoil or a turn of rest, gives budget back.
3. Choose its look from existing animations, and give it a name.

*Example:* "Last Ember", Fire, 70 power, stronger when hurt, but the user loses a quarter of its health.

**Why it fits.** It is the modular crafting the first request asked for, it makes a favourite Pokemon personal, and it goes naturally with Ascended Forms: the form is how it looks, the move is what it does.

**Rules**
- One per Pokemon. It takes one of the four ordinary move slots, so it has a real cost.
- The budget sits near a good ordinary move. Combinations that lock an opponent out are not possible.
- Off in PvP at first, like modifiers.
- Names are filtered, and staff can change them.

**Not tested.** Whether Cobblemon can show a new move's name and details on a normal client. If not, moves would need to reuse existing move entries.

## Quality of life details

**How the gaps were found (2026-12-25).** The code of AscensionLib, AscensionDungeons, CobbleRaids and CobbleTowers was searched for each feature. The server's full mod list was not available, so another installed mod may already cover some of these.

### Q1. Smart Box
Every wild catch now comes with modifiers, so players have hundreds of Pokemon with hidden differences. No search, sorting, locking or bulk tool was found in our code.
- **Search:** "Bulwark, Rare or better, Water".
- **Sort** by rarity, theme, level or date caught.
- **Worth keeping:** marks Pokemon with two or more modifiers of one theme, the best of each species, shinies, and later, those close to an Ascended Form.
- **Lock** a Pokemon so it cannot be released, sold or handed in by mistake.
- **Clear out:** picks likely spares, shows them all, and releases only after confirmation. Locked, shiny and upgraded Pokemon are never picked. Released Pokemon can be recovered for a week.

### Q2. Lineups
Raids, towers, gyms and dungeons want different teams. Save up to ten, each with held items, and swap from any PC or lobby. Never during a battle or a run. If an item is already on another Pokemon, the page asks before moving it.

### Q3. Right Now
Live raids, dungeons, the tower's daily trial, contracts and requests sit in different commands across four mods. One page shows what is live, what ends soon and what you have not claimed, each with a Go button.

### Q4. One Party
CobbleTowers and AscensionDungeons each keep a separate party list. One shared party would follow players between activities. A board lets someone post "Legendary raid, need 2" and others join with a click.

### Q5. Welcome Back
On login after some time away: auctions sold, eggs ready, rewards waiting, records of yours that were beaten. One card, closed with a click, and it can be turned off.
