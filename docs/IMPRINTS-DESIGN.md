# Imprints: prestige traits with tiers (domain core built, nothing else yet)

Status: **the domain rules and a first-pass catalog are built and unit-tested (2026-12-06). The store, wallet, battle hooks and screens are not.**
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
| Reroll | rerolls every Imprint except an optional locked one, for one cost: 2 Imprint Catalysts per tier of the ceiling, doubled when one is locked |
| Pity | a slot that misses the top two tiers available 8 rerolls in a row is forced into them on the 9th; the counter lives on the slot |
| Refusals | no Imprint yet, a lock with nothing else to keep, an unknown slot, no eligible Imprint left: nothing changes |

Rank raises the **ceiling**, never a stat: a rank-12 Pokemon can roll tier 5, but a tier-1 roll is still a tier-1 roll. That keeps the "no
second power curve" rule while ranks stay endless.

The reroll rolls slots in index order and each rolled family blocks the later slots, so the result is always valid. It takes the random
source from the caller: the store seeds it per operation, so a repeated operation ID replays the same result.

## Interactions with what exists

- **Level reset.** A prestige drops the Pokemon to level 1. The milestone ledger already refuses to re-award credits after a level
  reduction (`docs/MILESTONE-UPGRADES.md`), so a prestige never pays out upgrade credits twice. Imprints do not depend on level at all.
- **Craft lock.** A lent Pokemon (`ascensionlib_craft_locked`) must refuse an Imprint reroll like every other craft. SnobblePrestige
  already refuses to prestige a rental.
- **Fusion.** Undecided: whether a fused Pokemon keeps its host's Imprints, and what happens to a donor's. Needs an owner decision.
- **Trade.** The store keeps the profile; the NBT is its projection. Imprints must be in that projection so a trade carries them.

## Not built yet (in build order)

1. **Currency.** The cost is a plain number of "Imprint Catalysts" here. It needs a `MaterialId`, a `design/currency-items.json` entry and
   art. **The name collides with the existing Unique Catalyst**, and the Season doc also calls the Charter socket items Catalysts: pick
   a distinct name before the wallet work (open question 1).
2. **Store.** A table for the slots (keyed by Pokemon ID, guarded by the profile revision) and a store `Kind` for the reroll that debits
   the currency and writes the slots in one transaction under an operation ID, idempotent, like `RESPEC_RANKS`. The free grant on
   prestige is a second operation. The mod passes the prestige rank in; the operation records the rank it used.
3. **Battle hooks.** Nothing applies an Imprint yet. The effects need hooks in the battle simulator (`ascension-fx.js`) for weather,
   first turn on the field, low HP, once per battle and switch-in. `field_medic` and `keen_eye` act outside battle and need Cobblemon
   hooks instead; consider dropping them from the first catalog.
4. **Screens.** An Imprint tab on the craft page (preview, lock choice, confirm), a pending-prestige-grant reveal, tooltip text.
5. **Prestige link.** AscensionLib reads `snobbleprestige_rank` and triggers `grantOnPrestige` after a prestige. Today SnobblePrestige
   knows nothing about AscensionLib and AscensionLib nothing about it.

## Open questions

1. What is the reroll currency called, given Unique Catalyst and the Charter Catalysts of the Season doc?
2. Do Imprints survive a Fusion, and whose?
3. Are the two out-of-battle Imprints worth their extra hooks in the first catalog?
4. The catalog is first-pass wording and numbers: weather +16-20% at tier 5 against 10-12% mitigation, and so on. It needs the same balance
   pass the Uniques are waiting for, and the existing channel caps (`docs/MILESTONE-UPGRADES.md`) must be revisited so an Imprint is not
   clipped away by a cap.

## Verified

21 unit tests in `ImprintRulesTest` (catalog validation, slot and ceiling tables, cost, tier odds, determinism, family exclusion, free
grants, locking, pity, validation) and the whole domain suite (329 tests) pass. Nothing has run in a battle, on a client or on the rig.
