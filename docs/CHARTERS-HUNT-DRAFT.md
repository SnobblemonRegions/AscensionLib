# Charter hunts and the Field Kit (the sparkle and the hunt are built; the Field Kit and what follows are draft)

## The problem

A run today has no goal and no ending. Rare wilds are invisible without a Scouter, the islands hold nothing but wilds, and lighting a star only
opens the next one.

## The hunt: one Quarry per run

1. **Sparkle.** A wild of Epic rarity or better sparkles for its hunter. A Scouter still shows the exact rarity and traits.
2. **Tracks.** Three islands each hold a track at their landmark. Walking up to it reads it. The islands change every run.
3. **The Quarry.** The third track shows where it is: one standout wild on a far island.
4. **Finish.** Catch it or knock it out. A title says the star is charted, and the star lights. Remaining catches can still be used.

| Rule | Proposal |
| --- | --- |
| Quarry species | Drawn from the type's rare and ultra-rare wild spawns. No Legendary or Mythical |
| Quarry level | 100 |
| Quarry rarity | Rolled like any wild, then raised to a floor: Rare for a Charter tier I run, Epic for II and III |
| Catching it | A catch of its own, on top of the Charter's catches |
| Failing | The night ends, the balls run out or it flees: the Charter is spent, the star stays dark, earlier catches are kept |

**Why the floor raises and never rerolls:** redrawing among Epic and better would make Radiant about 2% at tier 1, twenty times the ordinary
0.1%. Raising a lower roll to the floor leaves Legendary and Radiant odds exactly as they are.

**What it adds to the economy:** one Rare or Epic Pokemon per finished run.

### What the modifiers do to it

| Modifier | Effect on the hunt |
| --- | --- |
| Short Night | The tracks become a race |
| Few Balls | Balls must be saved for the Quarry |
| Spooked | Misses and knockouts thin the islands; the Quarry is never scared off |
| Skittish | The Quarry lasts twice as many turns, then leaves |
| Blind | Unchanged: the sparkle says "Epic or better", only a Scouter says what |
| Thin Herd | Fewer ordinary wilds; tracks and Quarry unchanged |

## The progression layer: the Field Kit

The Atlas already stores which stars each player lit. Ten of those stars now hold a **field tool**. Lighting the star unlocks the tool for good,
and a hunt takes a few of them. No tool adds stats, rarity, catches or drops, so progress widens choice without adding power.

**Tool slots:** 1 from the start, 2 after a first tier II star, 3 after a first tier III star.

| Branch | Star | Tool | What it does |
| --- | --- | --- | --- |
| Tracking | a1 | Keen Eye | Sparkles show from twice as far |
| Tracking | b2 | Trail Sense | Two tracks find the Quarry instead of three |
| Tracking | c2 | Long Sight | The Quarry's rarity and traits show without a Scouter |
| Catching | a2 | Soft Step | The first missed ball of a run costs nothing |
| Catching | b4 | Spare Pouch | Under Few Balls, the first 3 throws at the Quarry do not count |
| Catching | c3 | Second Chance | A fleeing Quarry moves to another island once |
| Charting | a3 | Field Notes | Arrival names the species on the islands |
| Charting | b3 | Fork in the Trail | Choose between two Quarry species on arrival |
| Charting | c1 | Lure | Choose a species of the type; at least two of it appear, at ordinary rarity odds |
| Capstone | c7 | Grand Chart | A cartographer mark beside the player's name; nothing that helps a run |

**Pace:** c7 is six hunts from home by the shortest route, about a week at one Charter a day. I propose it also needs all three branch ends
(c1, c2, c3) lit. The whole map is 17 hunts. Tier III stars need tier III Charters, whose supply (Cartographer's Seals) has not been tuned.

## Later: events inside a run

Added after the Quarry hunt works. They are what makes exploring pay: a PoE-style mini-event on some islands, each paying in catches or
information, never in currency (crafting items stay drop-only, as decided).

| Event | What the player sees | What it pays |
| --- | --- | --- |
| Crystal | A wild sealed in a crystal. Knock out the one guard wild beside it to break the seal | An extra catch of its own, at the Quarry's rarity floor |
| Distortion ring | A ring on an island. Step in and the herd gathers: 3 wilds from the waiting pool appear at once, one rarity tier higher | Rarer wilds, with no extra wilds (they come out of the run's count) |
| Wanderer | One wild crosses the bridges for about 90 seconds and never stands still. Scouting it is free | A catch at Epic floor, but it costs one of the Charter's catches and you must catch it on the move |

- **How many:** proposed 1 event on a tier I Charter, 2 on tier II and III, on islands that hold no track. Which events is rolled per run.
- **Cap:** at most one extra catch per run across all events, so farming stays bounded. This is a number to tune.
- **Threat model:** each event is created by the run and lives in its memory only, like the wilds. A crystal's catch is its own single
  reservation (same as the Quarry's). The ring is drawn from the wilds already counted, so it can never add Pokemon. Events do not repeat
  within a run and end with it. A restart ends them like any run.

## Later: fragment slots

The device would gain slots for one-use **fragments** that aim a run at something narrower than its type: a species, or a group of species.

- They are real items, drop-only and tradeable, burned in the same transaction that opens the portal (the voucher pattern the Inks use).
- The Charter row records which fragments it was opened with, so a copied Charter cannot reuse them.
- Until then the free **Lure** tool covers species targeting. Fragments would add what the tool cannot (groups, a second target) and give
  the auction house something to trade. I propose a later season, not season one.

## Why there is no point-spending tree

A PoE-style tree makes players spend limited points, so choices lock each other out. The Field Kit gets the same choice with nothing to
respec: every tool is unlocked by lighting its star, and a hunt carries only three.

## Threat model: hunts and the Field Kit

- **Inputs:** walking to a track, balls and battles on the Quarry, choosing tools on the Atlas page.
- **Client sends:** tool ids and a species id on the page. The server checks each against the player's lit stars and the slot count, and the
  species against the type's wild list.

| Exploit | What stops it |
| --- | --- |
| A tool the player has not unlocked, or too many | Checked against the stored stars when the portal opens, never trusted from the page |
| Changing tools mid-run | The run copies them at the start |
| A second bonus catch | The Quarry's catch is its own single reservation |
| Reading a track twice, or another player's | Tracks belong to the run and count once |
| Lure or Quarry choice used to get a banned species | Server picks only from the type's list, which has no Legendary or Mythical |
| Lighting a star without finishing | Only the server lights it, when the Quarry is resolved |
| Flying straight to the Quarry | Flight, elytra and pearls are to be blocked (in the design, not built) |

**A change to decide:** today a restart spends the Charter without repayment. With progression that hurts more. I propose returning the Charter
after a restart only if nothing was caught, which needs the open run stored.

## Knock-on effects

- **Only Grass has an expedition.** A Charter of another type cannot have a hunt yet. Until it does, those stars should keep lighting on entry.
- **The Constellation** lists "Charter bonuses" among its node types. I propose removing that, so Charter progression lives in one place.
- **The Atlas page** needs the tools shown on their stars and a way to pick them. I will draw mockups before building it.
- **Quarry floor** needs a second mark on the Pokemon next to its tier mark, so a Scouter and the capture still agree.

## Build order

1. Sparkle. **Built.**
2. Tracks, Quarry, finish, and the star lighting on finish. **Built** (Grass only; see `CHARTERS-DESIGN.md`).
3. Field tools and the Atlas page.
4. The four uniques. **Built.** The Charter boss and its drops. **Built.**
5. Events inside a run (crystal, ring, wanderer).
6. Fragment slots, in a later season.

## Your calls

| Question | My proposal |
| --- | --- |
| Quarry rarity floor | Rare at tier I, Epic above |
| Failed hunt | Charter spent, star dark |
| Field Kit or a plain passive tree | Field Kit: choices, not stacking power |
| Do lit stars reset each season | No, matching the Constellation; new seasons add branches |
| c7 needs all three branch ends | Yes |
| Extra catches from events | At most one per run |
| Fragment slots | A later season; the Lure tool covers it for now |
