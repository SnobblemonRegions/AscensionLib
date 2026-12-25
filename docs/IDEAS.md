# Big ideas for the server

| # | Idea | In one line | Status |
|---|---|---|---|
| 1 | Wildcard | Gameplay rules as cards that work in PvP, dungeons, crafting and events | Prompt written, demo made, not built |
| 2 | Living Wilds | Wild Pokemon become a real, shared population with a history players can change | Idea, needs a rework: see its known problem |
| 3 | Deep Bench | A weekly team war where every Pokemon you own can matter, and each one fights once | Idea, researched |

## 1. Wildcard

Staff create, test, publish and undo gameplay rules without a rebuild or restart. A Lab simulates battles to measure each battle card before it goes live, an Arena lets players draft rules in PvP, and players can forge challenges for each other.

- Build prompt: [WILDCARD-PROMPT.md](WILDCARD-PROMPT.md)
- Playable concept demo (private to the owner): https://claude.ai/artifact/8yXCukNvud6NPkC5bXQV8u

## 2. Living Wilds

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

## 3. Deep Bench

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
