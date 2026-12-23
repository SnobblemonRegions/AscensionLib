# Imprints: prestige traits with tiers (domain, currency and store built)

Status: **the domain rules, a first-pass catalog, the Imprint Shard currency, the store operations, the prestige link and the `/ascend imprint` command are built, unit-tested and run live on a rig copy, and the in-battle effects are built and tested against the real Showdown simulator (2026-12-06). The effects have not been seen in a live Cobblemon battle, and the craft-page screens are not built.**
Owner decisions (2026-12-05 and 2026-12-06): Imprints are a **new tiered category** next to ordinary affixes and Uniques (not extra
Unique slots, not higher ordinary ranks); prestige ranks are **endless** and prestiged Pokemon are **tradeable**; Imprints are
**rerolled**, not chosen. Source design: the Snobblemon Season Design Bible (Claude Doc), sections Prestige and Economy starting values.

## What an Imprint is

A build-defining trait a prestiged Pokemon rolls, such as "in rain, your Water moves deal +value% damage". It is separate from:

| System | Slots | Strength comes from | Changed with |
|---|---|---|---|
| Ordinary affix | prefix and suffix, up to 6 | rank I-V, bought with a credit per ten levels | Reforge, Refine, Perfect |
| Unique | one | fixed power with a drawback, no rank | Unique Catalyst, Unbinding Prism |
| **Imprint** | **up to 4** | **tier 1-5, capped by the Pokemon's prestige rank** | **Imprint reroll** |

The prestige rank itself is stored by SnobblePrestige on the Pokemon's persistent data (`snobbleprestige_rank`, an int, absent = 0).
AscensionLib only reads it; it never writes it.

## Rules (all in `ImprintRules`, numbers in `design/imprint-catalog.json`)

| Rule | Value |
|---|---|
| Slots unlocked | prestige ranks 1, 3, 6, 10 give slots 1 to 4 |
| Tier ceiling | `min(5, 1 + rank / 3)`: ranks 1-2 tier 1, 3-5 tier 2, 6-8 tier 3, 9-11 tier 4, 12 and up tier 5 |
| First Imprint of a slot | rolled free when the prestige that unlocks the slot completes (`grantOnPrestige`); a repeated callback grants nothing |
| Tier odds (weights, capped at the ceiling) | 50, 28, 14, 6, 2 for tiers 1 to 5 |
| Value | rolled inside the tier's band; bands strictly increase, so a higher tier always rolls higher |
| Families | Imprints of one family cannot share a Pokemon (weather, tempo, recovery, pivot, utility to start) |
| Reroll | rerolls every Imprint except an optional locked one, for one cost: 2 Imprint Shards per tier of the ceiling, doubled when one is locked |
| Pity | a slot that misses the top two tiers available 8 rerolls in a row is forced into them on the 9th; the counter lives on the slot |
| Refusals | no Imprint yet, a lock with nothing else to keep, an unknown slot, no eligible Imprint left: nothing changes |

Rank raises the **ceiling**, never a stat: a rank-12 Pokemon can roll tier 5, but a tier-1 roll is still a tier-1 roll. That keeps the "no
second power curve" rule while ranks stay endless.

The reroll rolls slots in index order and each rolled family blocks the later slots, so the result is always valid. It takes the random
source from the caller: the store seeds it per operation, so a repeated operation ID replays the same result.

## What each Imprint does in battle

Every Imprint in the catalog acts in battle (`ascension-fx.js`). They travel in the battle payload as `imprint_<id>` with the rolled value, ahead of the
Pokemon's profile effects, only for a player's Pokemon and only when ranked effects act at all (never PvP; a raid, an armed encounter or a profile zone).
The damage ones are rows of the existing outgoing and incoming tables, so they share those channels and caps (100 and 50 percent by default) with every
affix and Unique.

| Imprint | Family | Effect | Carried by |
|---|---|---|---|
| Tidebound | weather | Water moves deal +value% in rain | outgoing table |
| Emberbound | weather | Fire moves deal +value% in harsh sunlight | outgoing table |
| Duneveil | weather | take value% less damage in a sandstorm | incoming table |
| Rimeveil | weather | take value% less damage in snow or hail | incoming table |
| Opening Gambit | tempo | moves deal +value% on the first turn to act after entering | outgoing table |
| Last Stand | tempo | moves deal +value% at or below one third HP | outgoing table |
| Second Wind | recovery | once per battle, at or below half HP, recover value% of max HP at the end of a turn | its own end-of-turn hook |
| Pivot Guard | pivot | take value% less damage on the first turn on the field | incoming table |

The ids are prefixed on purpose: the ordinary affix `last_stand` already exists, and the Imprint of the same name stacks with it as a separate multiplier.
Field Medic (heal after a battle) and Keen Eye (catch chance) were removed from the catalog: they act outside battle, no Cobblemon hook exists for them,
and an Imprint that rolls but does nothing would be a bug. They can return when their hooks do.

## Interactions with what exists

- **Level reset.** A prestige drops the Pokemon to level 1. The milestone ledger already refuses to re-award credits after a level
  reduction (`docs/MILESTONE-UPGRADES.md`), so a prestige never pays out upgrade credits twice. Imprints do not depend on level at all.
- **Craft lock.** A lent Pokemon (`ascensionlib_craft_locked`) must refuse an Imprint reroll like every other craft. SnobblePrestige
  already refuses to prestige a rental.
- **Fusion.** Undecided: whether a fused Pokemon keeps its host's Imprints, and what happens to a donor's. Needs an owner decision.
- **Trade.** The store keeps the profile; the NBT is its projection. Imprints must be in that projection so a trade carries them.

## Not built yet (in build order)

1. ~~Currency~~ **Built: Imprint Shard** (`MaterialId.IMPRINT_SHARD`, `design/currency-items.json`, quartz base, model 8126, an icon and voucher
   drawn in `tools/pixel_art.py`, a loot table and pack models generated by `tools/build_resourcepack.py`). It is an ordinary tradable
   wallet material; `/ascend admin grant <player> imprint_shard <n>` works because the command lists every material. It is
   dropped by wild Pokemon beaten in a Charter's run (docs/CHARTERS-DESIGN.md, "What a beaten wild drops"). The name was chosen to avoid Unique Catalyst, and the owner accepted the
   name and the icon on 2026-12-06.
2. ~~Store~~ **Built.** An `imprints` table keyed by Pokemon and slot, created like the Threat and bonds tables (extra table, no schema
   version bump, so an older build still opens the store). Two operations, both one transaction under an operation ID:
   - `grantImprint(op, pokemon, newPrestigeRank)`: the free Imprint a prestige grants when it unlocks a slot. Server-driven, no wallet.
   - `rerollImprints(op, player, pokemon, prestigeRank, lockedSlotId, expectedWalletRevision)`: debits the shards, writes the new set and
     bumps the profile revision together.
   Both draw from a seed made of the operation ID and the Pokemon (salted, so it never shares a draw with a Haunting), so a retry lands on the same
   result; a refusal costs nothing; a crash before commit leaves the shards and the Imprints untouched. Reads: `imprints(pokemon)` and
   `imprintedPokemon()`. The mod passes the prestige rank in; the store does not know where it comes from or whether the Pokemon is lent
   (the caller checks ownership and the craft lock, as for every craft).
3. ~~Prestige link~~ **Built and run live.** AscensionLib reads the rank itself (`PrestigeRank`, the `snobbleprestige_rank` tag; neither mod calls
   the other). `ProfileService.reconcile` now grants every Imprint a Pokemon's rank owes: `ImprintRules.dueGrantRanks` lists the unlock ranks
   reached whose slot is empty, each granted under an operation ID of its own rank, so it is idempotent and catches up after a trade or a missed
   sync. Reconcile runs at login (`sweep`), on the craft screens and in the commands. SnobblePrestige also nudges AscensionLib by reflection
   right after a prestige (`AscensionLink`, branch `feature/snobble-prestige`) so the Imprint appears at once; if that call fails nothing is lost.
4. ~~Command~~ **Built and run live (as an operator, over RCON).** `/ascend imprint` lists the party's prestiged Pokemon with rank, tier ceiling, slots, each Imprint and
   the reroll price; `/ascend imprint reroll <slot> [lock <n>]` rerolls, refusing a Pokemon that is not the player's, on loan, in a battle, never
   prestiged or without a profile, and refusing without charge when there is nothing to lock or too few shards.
5. ~~Battle hooks~~ **Built and tested against the real simulator**, not seen in a live Cobblemon battle. `BattleFxPlanner.withImprints` adds the
   effects, `AscensionBattles` calls it next to `withHauntings`, `ascension-fx.js` applies them (`MAX_EFFECTS` is 15 so four Imprints fit beside the
   rest). 11 new tests (I1 to I11) drive the real Showdown simulator and measure what it did.
6. **Screens.** An Imprint tab on the craft page (preview, lock choice, confirm), a reveal when a prestige grants one, tooltip text. Until
   then the command is the only way to see and reroll Imprints.

## Open questions

1. Do Imprints survive a Fusion, and whose?
2. The catalog is first-pass wording and numbers: weather +16-20% at tier 5 against 10-12% mitigation, and so on. It needs the same balance
   pass the Uniques are waiting for, and the existing channel caps (`docs/MILESTONE-UPGRADES.md`) must be revisited so an Imprint is not
   clipped away by a cap.

## Verified

- **Unit tests:** 24 in `ImprintRulesTest` (catalog validation, slot and ceiling tables, cost, tier odds, determinism, family exclusion, free grants, catching
  up due grants, describing, locking, pity, validation), 13 in `ImprintStoreTest` (free grant, replay, refusals that cost nothing, lock cost, seeded draw,
  stale wallet, crash before commit and a retry, restart) and 6 new in `BattleFxPlannerTest` (Imprints go first, only a player's Pokemon, a full team still
  fits one payload field). The whole domain (338), store (135) and mod (164) suites pass.
- **Real Showdown simulator:** `validation/showdown/ascension_fx_test.js` passes all 150 tests, the 139 that existed (they also passed before this change) and 11
  new ones (I1 to I11). Each measures what the simulator did: a damage ratio in rain, sun, a sandstorm and snow, the first turn on the field against the
  second, the low-HP threshold, a heal that lands once, the shared outgoing cap, a hostile payload, and that every catalog Imprint has a handler. Run it with
  `node validation/showdown/ascension_fx_test.js --showdown-dir <an unbundled Showdown dir> --tower-fx <CobbleTowers tower-fx.js> [--only I]`; the full suite
  takes about ten minutes and `--only I` about twenty seconds. It only reads the simulator directory.
- **Not seen in a live Cobblemon battle.** Everything in the next section was run through commands, not through a fight.

## Verified live (2026-12-06, a separate copy of rig 2 on its own ports)

A copy of the shared rig's world and store with AscensionLib (this branch), SnobblePrestige (with `AscensionLink`), CobbleLvlCap 1.2.3 and
SnobbleLevelCap 1.1.0; a fresh player with two level-100 Pokemon, cap tag `cap_100`.

- A prestige granted the rank-1 Imprint about a second later, through the reflection nudge, and `/ascend imprint` listed it.
- Refusals read correctly and cost nothing: too few shards, never prestiged, a lock on a single Imprint, a lock on a slot the Pokemon does not have.
- A rank-3 Pokemon (two prestiges more) had two slots; the second Imprint rolled at tier 2. A locked reroll cost 8 and kept Imprint 1 exactly; a plain reroll cost 4;
  50 shards became 34 after two rerolls of 2 and a locked and a plain reroll of 8 and 4.
- Imprints, shards and the store survived a server restart.
- Catch-up: with Golurk's Imprint row and its grant operation deleted from the store (a missed sync), the login sweep granted it again about a second
  after the player joined, and it was the same Imprint (Duneveil, tier 1, 2%) as the first time, so the seeded draw is reproducible.
- No exceptions or warnings from either mod in the server log.

Not covered: the in-battle refusal, a real trade, Fusion, the Imprint Shard item in a client with the resource pack (the copy ran without the pack), a normal
(non-operator) player using the command, and any Imprint effect in battle (none is applied yet).

Observations for tuning: with one slot a reroll can return the very same Imprint at the same value (seen once), which reads as "nothing happened";
tier-1 values are small (2 to 5 percent).
