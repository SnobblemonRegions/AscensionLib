# Stars: sockets, crafted stars and corruption (domain, store, commands and battle effects built)

Status (2026-12-11): the domain rules, a first-pass catalog, the store, the `/ascend star` commands and the in-battle engine are built and unit-tested;
the engine is tested against the real Showdown simulator. **Not built:** meteor events and the celestial bosses that drop cores, a way for players to craft stars (admins mint them for now)
showing sockets, and trading. The numbers and wording in `design/star-catalog.json` are placeholders to tune on the rig.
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
- **Star items** are Nether Stars carrying `ascensionlib_star: {item, star}`. The store's `star_items` ledger is what makes one real: `placeStarItem` sets the star and marks the row used in one transaction, so a copied item finds the row used and is refused (`STAR_ITEM_SPENT`). The item leaves the inventory only after the store commits. A star item is tradable until set; it cannot be right-clicked, only used from the Constellation page. Admins mint one with `/ascend admin star give <star>`.
- `/ascend star` shows a party's sockets and rule. `/ascend admin star give <star>` and `place|pry|corrupt <slot> ...` are op-only, for testing.

## In battle (`ascension-fx.js`, "Stars")

The payload carries one `star_<id>` effect (value 1) per working star, ahead of Imprints and the profile's effects. The module keeps a table per
socket, each with a base, warped, inverted and ascended version. A rule fires **once per battle** unless a Crown allows more. At most 40 firings
happen in a battle, an effect that causes another trigger chains at most two deep, and every hook fails open.

Triggers read three events: a knockout (a move's kill, or any faint for the warped version), a switch after the battle starts, and HP crossing a
threshold (half, or three quarters for the warped version), polled after every action and at the end of every turn.

Known limits (singles): "a teammate is knocked out" and "anyone scores a knockout" cannot differ from the base star while the holder is alone on the
field; they matter in doubles. An ascended speed-up reaches only active allies.

## Tests

`StarRulesTest` (domain), `StarStoreTest` (store), `BattleFxPlannerTest` (planner and payload size), and `validation/showdown/ascension_fx_test.js`
tests S1 to S9, which check every catalog id has a handler and drive the real simulator:
`node validation/showdown/ascension_fx_test.js --showdown-dir <an unbundled Showdown dir> --only S`.
