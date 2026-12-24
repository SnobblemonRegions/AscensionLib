# Lost Places: the Lonely prototype

Status: **2026-12-24: design only, nothing is built.** The owner approved the idea and the rule that each place is solved once and then gone, and asked
for Echo Memories. The same day the owner decided: the lost one cannot be traded, **every player gets their own**, and strangers may enter after 30 minutes.
Every number here is provisional. Names are working names.

## The idea

A shard of the fallen star lands near a Pokémon, and what the Pokémon feels becomes a place. Players find it in the wild, work out who made it and why,
and bring them home. Then it closes for good.

- **Lost Place:** one dungeon, made by one Pokémon. It is solved once, by whoever gets there.
- **The lost one:** the Pokémon at its heart.
- **Feeling:** what the lost one feels. It decides the rules of the place. The prototype has one: Lonely.
- **Partner:** the one Pokémon that walks beside a player inside.
- **Echo Memory:** a solved Lost Place, visited again. Always both words: CobbleTowers already uses "Echo" for a recorded winning team.

**What the prototype must prove:** that players tell each other the story afterwards. If they only talk about the loot, the idea has failed.

## In and out of the prototype

| In | Out, for later |
|---|---|
| One feeling (Lonely), one biome (forest) | Other feelings and biomes |
| Three possible Pokémon, 36 possible answers | More of both; 36 is enough to test, not to launch |
| Four floors from 21 handmade rooms | |
| Partner senses, strays, rescues, shared progress | |
| An operator places it with a command; the signs around it work | Shards falling by themselves, scaled to players online |
| The landmark | |
| Everything an Echo Memory needs is saved | Visiting an Echo Memory (the step after the prototype) |
| Counting what each player did to help | The Pathfinder, Forager and Kindred armor |

## The one rule of Lonely

**Nothing here can bear to be alone.** Whatever stands alone holds you back. Give it company and the way opens.

One cup on a table laid for two. One lit lantern beside a dark one. A music box that plays half a tune. Every puzzle is this rule in a new situation, so
players learn it once, without text, and then meet surprises instead of new instructions.

When something is still alone, the way out of the room leads back into the same room. Each time round, one thing has changed to draw the eye to what is
lonely: its light is warmer, its sound is nearer. Nobody can be stuck without the place helping more.

## The four floors

A first visit should take 35 to 50 minutes. Each floor changes the situation, not only the rooms.

| Floor | Situation | What it teaches or twists | Rooms used, of built |
|---|---|---|---|
| **1. The Repeating Grove** | A forest at dusk whose path returns to itself | The rule. The first room always holds both halves of its pair in plain sight | 4 of 6 |
| **2. The Empty House** | Inside a home nobody has lived in for years | The other half is in another room. A player carries one thing at a time, in their hands, where friends can see it | 5 of 8 |
| **3. The Long Wait** | Two paths, side by side, that never quite meet | **You** are half of the pair. Walk one path and send your partner, or a friend, along the other | 4 of 6 |
| **4. The Heart** | A small clearing. Someone is waiting in the dark | What you have understood | 1, dressed for each Pokémon |

**Being alone is felt.** Away from their partner and friends, a player hears the music thin out and the path stretches a little. Together, it warms up. This
never hurts anyone; it is how the place talks.

**Pairs in the prototype** (each room takes one that suits it, never the same twice in a place): cups, lanterns, chairs, boots by a door, music boxes, swings,
bells, kites, beds, window candles, garden gnomes, halves of a drawing.

**Every room keeps these rules:**

- At least two ways to solve it. Usually: find the other half, or let the partner or a friend keep the lonely thing company.
- No type, move, level or item from outside is ever needed.
- Nothing can be broken, lost or locked. A carried thing that is dropped goes back to where it was found.

## The mystery

Three questions, each answered by an act at the heart. No quiz, no menu.

| Question | Answers in the prototype | The act |
|---|---|---|
| **Who is it?** | Growlithe, Cubone, Mimikyu | Fill the bowl with the food it left half-eaten elsewhere |
| **What did it lose?** | A bell, a blanket, a lantern, a drawing | Bring that keepsake; all four lie somewhere in the place, and only one can be carried |
| **Who is it waiting for?** | A trainer who left, a friend it was parted from, a home that is gone | **Trainer:** sit beside it and stay. **Friend:** bring your partner close. **Home:** light the hearth |

3 x 4 x 3 = 36 answers, so a player who has seen one place cannot recite the next.

**Clues**

- Every question has at least three clues, on at least two floors. One of them needs no partner sense.
- Clues are things, not writing: scorched grass, bone scratches, a scrap of cloth, a calendar with every day crossed off, two sizes of footprints that become one.
- **Echoes:** three short silent scenes, one for each question, played by a see-through figure in the room where it happened.
- No single clue settles a question alone, except the last echo on floor 3.

**Why these three Pokémon:** all are believable in a forest, leave different traces, and are about being lonely in different ways. Growlithe waits. Cubone
grieves. Mimikyu wants to be noticed. All three have models and cries in Cobblemon 1.8.4.

## The partner

One Pokémon from the player's party walks beside them. Any Pokémon works; its sense decides what it notices.

| Sense | Shows | Examples |
|---|---|---|
| **Nose** | A scent trail to a clue or to the other half of a pair | Growlithe, Lillipup, Furret |
| **Ears** | Turns towards sounds players cannot hear, such as a hidden echo | Bunnelby, Swablu, Zubat |
| **Heart** | Goes quiet or cheers up near things the lost one cared about | Ralts, Gastly, Togepi |

Every species is given one of the three. A sense makes a clue easier to find, never possible: no team is wrong. Different partners notice different things, so
friends have something to tell each other.

The partner's face, sound and movement carry this. There is no arrow and no marker on the screen.

## Strays and battles

Mystery Dungeon players love recruiting, so there are others inside.

- **Strays** are ordinary forest Pokémon that wandered in and are also alone. There are 4 to 6. Two of them are looking for each other.
- A stray can be helped (give it company) or battled. A helped stray follows the group, and may join a player at the end. **At most one for each player in
  each place**, so this never becomes a way to farm Pokémon; Route Charters are for that.
- Expect two or three battles in a visit. None is forced before the heart.
- Battles use the challenger's own team level, by the dives' formula (`TeamLevels`), with softer bands: strays -4 to 0, the lost one 0 to +3. It never goes over
  the player's level cap. A level 20 player can finish a Lost Place. (No level cap exists in the code I could read; the prototype takes it as a setting.)

## The heart

The group makes one offer together. Any of them can do any of the three acts, and the offer is made when all three are done:

| Right | What happens |
|---|---|
| **3** | It comes out of the dark and joins them. No battle |
| **2** | It wants to believe you. One of the group battles to calm it, then it joins |
| **0 or 1** | It is frightened. One of the group fights a hard battle; win and it slips away, and floor 3 changes and shows one more clue. Everyone who was at the heart can offer again after 20 minutes |

Guessing is a poor plan: 1 in 36, and each miss costs a hard battle and a wait.

### What everyone gets

- **Everyone who helped and is inside when it is solved:** their own lost one. Nobody has to give way to a friend, and strangers inside count too.
  - *Why there are several:* the star's light held one loneliness. When the place closes the light divides, one part for each person who came.
  - *Why each is still somebody:* it remembers **its** player. Each has the place's mark and story, and one small quirk from what that player did there: the one
    who sat with it settles beside them, the one who carried its bell likes the sound of bells, the one who was rescued never strays far.
  - It has no better stats than a good wild catch, normal shiny odds rolled for each player, and cannot be traded or sold.
- **Everyone who ever helped here,** even if they left days ago: their name on the landmark, an Echo Memory, and credit towards the later armor.
  A helper who is not inside at the end does not get a lost one: it goes with whoever was there for it.
- No Dust, Cores, Star Cores, Fusion, Research or wallet currency. Vanilla and Cobblemon odds and ends lie about, but they are not the point.

"Helped" means one of: being in the room when a pair was made or a clue was found for the first time, a rescue, or doing one of the three acts. A friend who
walks the whole way beside you has helped, whoever touched the cup. Walking in after everything is done has not.

## When things go wrong

If a player's whole team faints, they choose:

- **Call for help.** They stay as a small light where they fell, for up to ten minutes, and can still talk and look around. Anyone who reaches them brings them
  back with a healed team. The rescuer is credited. Players outside hear that someone is lost, and roughly where.
- **Go home.** They keep every clue, their credit and everything they brought in. They lose half of what they picked up inside.

Nothing a player brought in is ever at risk. Losing connection counts as standing still: they return to the start of the floor they were on.

## Sharing a place

- The finder and their group have it to themselves for **30 minutes**. After that anyone may enter, up to 8 at once.
- What is solved stays solved, and found clues stay lit. Someone stuck on floor 3 has still helped whoever comes next.
- An unsolved place moves on after 7 days. Its progress goes with it to a new forest.
- Before the offer, everyone inside hears that the heart has been reached and has two minutes to get there. When it is solved, everyone inside sees the ending and
  is walked out.

## In the world

**Signs, from far to near** (no message, no coordinates):

1. Within 96 blocks: animals and wild Pokémon stand facing the same way: away from it.
2. Within 48: compasses drift, and a Pokémon walking with you stops and looks.
3. Within 24: half a tune, waiting for the other half.

**The entrance** is a hollow under a tree, no more than 9 x 9 blocks. It is the only part in the real world. It is never within 48 blocks of a land claim, a village
or anything built by players. The blocks it replaces are saved and put back.

**The landmark** stands there afterwards: a small stone, two lanterns side by side, the names, and one line of its story: *"Growlithe waited here for someone who
was not coming back. Robin, Sam and Alex came instead."*

## Echo Memories

Solving a place once makes it matter; losing it forever would be a waste. An Echo Memory keeps both.

**How it feels**

- Everyone who helped can return through the landmark, so the journey there is part of it, and bring up to three friends, including those who missed it.
- The same rooms, the same answer, in evening light. It is clearly a memory.
- **You meet yourselves.** Faint figures walk where your group walked the first time, stop where you were stuck, and gather at the heart.
- **Bring the one you befriended** as your partner. It knows this place, reacts to its own story, and opens one room that was not there before: the same
  moment, seen from its side.

**What it must never be**

- A way to earn. No Pokémon, strays, armor credit or items. One keepsake for finishing it with the lost one, once, for looks only.
- Sold, or harder for better loot. Then the first visit would be the practice run.
- Open to a place that is not solved yet.

**Later:** players vote for a favourite, and it opens to the whole server for a week, so newcomers can live the server's best stories.

**What has to be true from the first day** (this cannot be added afterwards):

1. **Save the finished plan, not only the seed.** The plan lists each room, how it is turned, its pair, its clues and the answer. If the generator changes later, a
   seed would build a different place; the plan always builds the same one. It should be a few kilobytes.
2. **Never edit a room that has shipped.** A changed room is a new file (`grove_well_v2`), and the old one stays.
3. **Save where the group walked,** one position a second for each player. Four players for 40 minutes come to about 96 KB before compression. Players can switch
   their own figure off.

## How it would be built

I recommend building it in **AscensionDungeons**, which already runs dungeons in worlds of their own.

| Need | What exists | What is missing |
|---|---|---|
| A separate space | `FantasyRunHost`: a temporary world for each run, built from a seed, and cleaned up after a crash | - |
| Rooms from files | `SpongeSchematic` reads WorldEdit files; `Orientation` turns them | Joining small rooms into a floor |
| Getting home | `ReturnStore` survives restarts | - |
| Fair levels | `TeamLevels` | The softer bands and the level cap |
| Groups | `PartyBook`, up to four | Several groups in one place |
| Land claims | `LandClaimGuard` (Flan), in CobbleRaids | A copy or a shared version; and a check for player builds outside claims |
| **Lasting for days** | **Nothing: a run's world is deleted when it ends, and whoever logs off cannot return** | A saved record; the world is rebuilt from the plan and the solved list when someone enters |
| Things only one player sees | AscensionLib's `Venue` sends blocks to one player | - |
| The partner | Cobblemon's `pokemon_follows_owner` behaviour | Senses, staying put, and coming along through a loop |
| A mark on a Pokémon | Cobblemon's marks; AscensionLib stores data on a Pokémon | Our own mark, and blocking trades |

**One record for each Lost Place:** id, plan, world position, state (`OPEN`, `SOLVED`, `MOVED`), pairs solved, clues found, who helped and how, players inside, path
recording, saved entrance blocks. Its world exists only while someone is inside.

**The plan is checked before it is used:** every pair can be reached, every question has its three clues on two floors, and each room has two solutions. A plan that
fails is thrown away. A test makes 100,000 plans and expects no failure.

### Threat model

| Exploit | What stops it |
|---|---|
| Two groups make the right offer in the same instant | One offer at a time; the place turns `SOLVED` in the same save that lists who is owed a lost one |
| A crash between solving and the reward | The reward is keyed on the place and the player, and handed over at the next login |
| Someone waits at the heart to take the ending | The 30-minute head start; their gain takes nothing from anyone, and they must have helped to get a lost one |
| Alternate accounts collecting lost ones | Each has to be there and help, 8 players at most are inside, and what they get cannot be traded or sold |
| Trading it anyway (a trade, an auction, a pasture, a daycare) | A lock on the Pokémon, checked everywhere one can change hands. Whether it may breed is still to be decided |
| Taking dungeon blocks or items out | The place cannot be mined or built in; carried things are not real items |
| Using it to hide or travel | No homes or teleports inside; the way out is always the entrance |
| Farming an Echo Memory | It pays nothing |
| An entrance dropped on somebody's build | Claims, villages and built blocks are refused; what was there is put back |

## Build order

Each step can end the project cheaply.

1. **Prove the loop.** One room that leads back into itself, with a partner and two players. If players or partners visibly jump, use a dark doorway or fog instead.
   This is the riskiest piece of engineering, so it comes first.
2. **Prove the partner.** It follows, stays, notices, and comes along.
3. **One floor.** The Repeating Grove with plain blocks. Do players find the rule without being told?
4. **All four floors,** one fixed plan, one answer. Is the ending moving?
5. **Plans, answers and saving.** 36 answers, lasting through a restart, several groups, rescues.
6. **Art, sound and music.** Then the playtest.
7. **Echo Memories,** then more feelings.

## The playtest

At least 12 players who have not read this, some alone and some in groups. They get no explanation.

| Question | Good enough to go on |
|---|---|
| Do they understand the rule after floor 1? | 10 of 12 can say it in their own words |
| Is it fair? | At least 8 of 12 finish; nobody calls a loss unfair |
| Is the length right? | Half finish in 35 to 50 minutes; nobody needs more than 75 |
| Does the mystery work? | Most groups get 2 or 3 right by reasoning, and can say why |
| Does a second place feel different? | 8 of 12 say so after playing two |
| **Does it matter to them?** | A day later, 8 of 12 can tell the story of their Pokémon without help |

If the last two fail, more rooms will not save it. Change the rule, or stop.

## Decided by the owner, 2026-12-24

| Question | Decision |
|---|---|
| Can the lost one be traded? | No |
| One for each group, or one for each player? | One for each player |
| Can strangers enter after the 30-minute head start? | Yes |

**Still open:** whether the fallen star causing this fits Season 1. The design uses only the star, which CobbleRaids' meteor boss already has, and does not need the
Distortion prison.

## Not known yet

- Whether the loop is smooth for a player, their partner and friends at once.
- How many of these worlds the server can hold open beside dives and towers.
- Whether three clues for each question is the right number. The playtest decides.
