# Stars: sockets, crafted stars and corruption (domain, store, commands and battle effects built)

Status (2026-12-12): all one hundred stars are in the catalog (the first ten and batches A, B and C). The domain rules, a first-pass catalog, the store, the `/ascend star` commands and the in-battle engine are built and unit-tested;
the engine is tested against the real Showdown simulator. **Not built:** 
a star trading screen (star items trade like any item). The numbers and wording in `design/star-catalog.json` are placeholders to tune on the rig.
Source design: the Snobblemon Season Design Bible (Claude Doc), section "Stars: sockets, meteors and corruption". Stars replace the random-roll
Imprints as the season's build layer; Imprints stay in the code until the owner decides to remove them.

## The idea

A prestiged Pokemon has up to four sockets. Stars set in them make one rule that reads as a sentence:
"When I score a knockout, it starts raining, and my next teammate inherits it, and it can fire a second time in a battle."

| Socket | Opens at prestige rank | Role |
|---|---|---|
| When | 1 | the trigger |
| Then | 1 | what happens |
| Twist | 6 | how the Then reaches beyond one use |
| Crown | 10 | how often the rule fires |

A rule needs a working star in both When and Then; Twist and Crown only add to it. A socket the rank has not opened counts as empty (a Pokemon
that traded down in rank cannot keep using a socket it has not earned).

## Rules (`StarRules`, numbers in `design/star-catalog.json`)

| Operation | Behaviour |
|---|---|
| Place | a star goes into the socket its kind fits, only if open; a working star is never replaced (pry it first); a destroyed husk is replaced |
| Pry | empties the socket; the star is destroyed, nothing comes back |
| Corrupt | once per star; outcome weights warped 40, inverted 25, ascended 10, destroyed 25; a changed star becomes one of its hand-written versions of that kind, chosen evenly; destroyed stays in the socket as a husk and cannot change again |

Every star has at least one written version of each kind of change; none is generated. The corruption draw is seeded from the operation ID and the
Pokemon, so a retried operation lands on the same result.

## Store and commands

- `stars` table keyed by Pokemon and socket (extra table, no schema version bump). Operations `placeStar`, `pryStar`, `corruptStar` (kinds
  `PLACE_STAR`, `PRY_STAR`, `CORRUPT_STAR`), each one transaction under an operation ID, crash-safe like the Imprint operations.
- **Voidglass** is a wallet material (`MaterialId.VOIDGLASS`, tradable as vouchers like the others, base item breeze rod, own art). `corruptStar` debits one inside the corruption's own transaction, so a refusal costs nothing and a crash cannot lose or duplicate it.
- **Star items** are Nether Stars carrying `ascensionlib_star: {item, star}`. The store's `star_items` ledger is what makes one real: `placeStarItem` sets the star and marks the row used in one transaction, so a copied item finds the row used and is refused (`STAR_ITEM_SPENT`). The item leaves the inventory only after the store commits. A star item is tradable until set; it cannot be right-clicked, only used from the Constellation page. Players craft one (below); admins mint one with `/ascend admin star give <star>`.
- `/ascend star` shows a party's sockets and rule. `/ascend admin star give <star>` and `place|pry|corrupt <slot> ...` are op-only, for testing.

## Crafting

Stars are crafted at a vanilla crafting table: the star's own item in the middle, Star Core vouchers around it (withdraw them from
the AscensionDex Wallet tab; a withdrawal takes the usual fee). The result slot shows a preview;
clicking it crafts. Until the star is in the player's book the preview reads "Unknown Star" (see Discovery). Nothing is a registered recipe, so auto-crafters cannot make stars. Costs and items are in `design/star-catalog.json`
(`rules.craftCost`, `rules.craftItems`), first-pass values to tune:

| Socket | Cores | Shape | Stars and their middle item |
|---|---|---|---|
| When | 4 | plus | Knockout: iron sword. Arrival: ender pearl. Last Light: glowstone dust |
| Then | 4 | plus | Rainfall: water stone. Quickening: sugar. Clear Skies: feather. Second Wind: golden apple |
| Twist | 8 | ring | Handed Down: lead. Echo: amethyst shard |
| Crown | 8 | ring | Second Fire: nether star |

The design asks for Imprint Shards as well as a core; a grid has no room for them beside the cores and nothing awards them, so they are left out.

- Only an unmodified item counts as the middle item. An enchanted, damaged or renamed item, or another mod item on the same base (a crafted
  star is a Nether Star), is never eaten.
- The cores come out of their voucher batches, checked in the store: a duplicated stack, or a cheap voucher forged to look like a core, is refused
  and nothing is consumed.
- The preview cannot be picked up by any click; a click with nowhere to put the star (full cursor, full inventory) does nothing.

## Discovery

Recipes are secrets. A player's **star book** (`star_book` table) holds the stars they have crafted or set, and only those recipes are shown to
them. `star_firsts` keeps who crafted each star first; setting one never counts. Both are written inside the craft's or placement's own
transaction. The crafter is told in chat when a star is new to their book or has never been made before.

- The crafting preview of an unfound star carries no name, effect, family colour or star id.
- The page is sent the whole **star book**: every star in catalog order. A found star comes with its name, what it does, its item and who made
  it first. An unfound one comes with its socket, its **riddle** (`rules.riddles`) and, if someone has made it, their name; its own name and item
  are not in the data, so a modified client has nothing to read.
- The book is one screen: 100 tiles grouped by socket (found ones show their item, the rest a silhouette for their socket), a tab per socket, and a
  panel reading the chosen star with its crafting grid. A gold mark shows the stars this player was first to make. It does not show the
  corrupted versions.
- A star's name and effect still show where the player already holds it: a star item, or a socket on their Pokemon (a traded one included).
- **Accepted:** trying items at a table shows which of them make *a* star, not which star. Craft cost shows the socket kind.
- **Not covered:** the catalog is in the public repository, so a player who reads it knows every recipe.

## In battle (`ext-ascensionlib-stars.js`)

The payload carries one `star_<id>` effect (value 1) per working star, ahead of Imprints and the profile's effects. It carries ids only: what a
star does is the `behaviour` of its catalog entry, one for the base star and one for each corrupted version. `tools/build_stars.py` checks each
against what the engine understands and writes it into the module (`--check` in CI). A rule fires **once per battle** unless a Crown allows more.
At most 40 firings happen in a battle, an effect that causes another trigger chains at most two deep, and every hook fails open.

A Then runs at a strength: a Twist can run it at 2 or 3 times (amounts and durations multiply) or at half. A doubled status, cure or
burn does what the sheet's "doubled" column says (badly poisoned, 6% HP as it lands, blocking the next status). An effect with no amount
to halve lands half the time instead. Chance (Coin Flip, halves) uses the battle's own random generator, so a replay matches.

A star leaving the field acts just before it goes; "until I leave" cannot apply to it then, so the weather or terrain runs its usual
length. When a knocked-out holder's rule fires, only what outlives it happens.

Raids have rules of their own. In CobbleRaids each player fights their own copy of the boss and only the HP pool is shared; the
engine also handles several players in one battle, and some rules below are written for that case:

- **What a boss shrugs off leaves something else.** It cannot be put to sleep, frozen, trapped or made to repeat a move, and nothing
  is laid on its side of the field, so those stars lower one of its stats instead. The card's sentence says which.
- **Walls do not stack.** Every player is an ally, so one Reflect or Light Screen already covers the raid, and a second is not added.
  Of the custom walls (Iron Wall and Smoked Glass, warped and inverted), only the strongest of each kind counts.
- **A star never raises or heals the boss.** The boss is shared, so this holds however it happens: Mirror, Coin Flip, a heist or a
  warped star's drawback. A boss also keeps the stat drops the other raiders put on it.
- **A drawback that would help the boss does not happen to it:** curing it, sharpening its aim or critical hits, lifting what is
  on it, or anything Mirror would hand it that makes it stronger.
- **You pay instead.** Each time that happens, the star's owner loses 10% HP (more if the effect was doubled, at most 25%), so a
  catch is still a catch against a boss. It never knocks a Pokemon out, and the battle says why.
- **A rule turned on the boss answers its owner.** "The foe gets the same" means the boss does it back to the player whose star it
  was: their Pokemon, their side of the field. It gives the boss no screen, wall, substitute, tailwind, brace, thorns, softened or
  sharpened hit, and its Leech Seed does not take (it would drink a raider into the shared pool).
- **Thorns and a last trick count double against a boss** (inverted Brace), because a raid's pool is many Pokemon deep.
- **What piles up has a limit,** because a party brings a star per Pokemon. The limits bind stars only, never the battle's own moves:
  - stars never push a boss stat below two stages down;
  - another Pokemon's star (a Chorus, an ascended Pass On or Relay handed down your bench, or "my whole team") never raises your stat
    past two stages up, though your own still does. That includes the Speed ascended Relay sends along, but not plain or warped
    Relay's one-off extra for the next teammate;
  - stars never drain a boss move below half its PP.
  A drop or drain that is already at its limit hits the boss for 6% HP instead, so no star is wasted. A boost turned away at the
  limit says so in the battle log.
- **A boss keeps its types.** A new Water or Ghost type would wall off other players' moves, so Soak and Haunt lower its Special Defense.
- **A boss is never emptied of PP:** out of moves it would Struggle itself to death.
- **What waits for a switch answers a boss another way.** Ricochet comes back after two turns, and Relay's drop lands at once.

**Held items.** A star never moves anyone's real item. Pickpocket and Brace change the item inside the simulated battle only and say so
in plain text, because Cobblemon changes the real item only when the battle log reports an item moving. One side effect: an item that
was knocked away this way still exists, so a later Thief or Trick can exchange it for another instead of failing.

Triggers come from two places. Knockouts, faints, switches, HP thresholds and the turn count are read from the battle's own actions. Everything
else (super effective, resisted and critical hits, misses, statuses, stat changes, healing, items, weather, terrain, moves) is read from the
battle log, noted as it is written and handled after the action, because the log says "critical hit" before the damage lands.

In a raid every side but the last is a player and the last is the boss. A star's "foe" is the boss (or, for the boss, a player), its "allies" and
"team" include the other players, and a boss shrugs off sleep, freeze and paralysis from a star.

A lone boss never switches, is its team's last Pokemon from the start and resists paralysis, so some stars answer it in their own way:
Jolt slows it instead, inverted Farewell also fires when it drops below half HP, inverted Opening Bell when it is first hit, and inverted
and ascended Lone Star at its last quarter. A stat change on a star that is leaving the field passes to whoever comes in next.

Known limits (singles): "a teammate is knocked out" and "anyone scores a knockout" cannot differ from the base star while the holder is alone on the
field; they matter in doubles. An ascended speed-up reaches only active allies.

## Tests

`validation/showdown/star_fx_test.js` runs every star and corrupted version of the catalog in the real simulator, in singles and in a
two-player raid. `StarRulesTest` (domain), `StarStoreTest` (store), `BattleFxPlannerTest` (planner and payload size), and `validation/showdown/ascension_fx_test.js`
tests S1 to S9, which check every catalog id has a handler and drive the real simulator:
`node validation/showdown/ascension_fx_test.js --showdown-dir <an unbundled Showdown dir> --only S`.
