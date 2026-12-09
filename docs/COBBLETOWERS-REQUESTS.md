# Requests to CobbleTowers: Field Research in the towers

Status: **requests, not built in CobbleTowers.** The owner approved asking for these three changes, in this order (Field Research decision 14,
2026-11-22). Nobody edits CobbleTowers until its maintainer agrees. AscensionLib's side of each request is listed with it; anything marked
**built** is already in AscensionLib.

Why: Field Research (docs/FIELD-RESEARCH-DESIGN.md) is earned from the Research Bench, raids and Abandoned Laboratories, **never in a tower**
(decision 5), and nothing about it shows in a tower today (decision 13: no tower reveals). The only tie today is the Prime Serum's Tower Mark cost.
These requests let a player's research *matter* inside a run, without paying research there and without touching seeded trials.

The facts below were read from the CobbleTowers source and its design notes (P22 scouting, P29 custom modifiers, P34 relics, P46 rotating tower,
P50 route map); the paths are in `research_notes/Research crafting across companion mods/cobbletowers_hooks.md`.

## 1. A scored-trial flag on `declareEnemy` (first: the other two depend on it)

**Problem.** Towers declares every opponent and boss to AscensionLib (`AscensionEncounters.declareEnemy`) before the battle, but AscensionLib
cannot tell an ordinary run from a seeded daily or weekly trial. Trials promise the same run for everyone (P46), so any per-player research
advantage must stay out of them. Until AscensionLib can tell them apart, every research effect in towers has to stay off.

**Ask.** When an encounter belongs to a scored trial, say so. Two equally good shapes; Towers picks:

- (a) Call a new overload, `AscensionEncounters.declareEnemy(encounterId, participants, enemyIndex, tierId, boss, uniqueId, speciesId, level,
  boolean scoredTrial)`, falling back to the current eight-argument call when the method is missing (an older AscensionLib).
- (b) Call `AscensionEncounters.markTrial(String runPrefix)` once when a trial run starts, where `runPrefix` is the `<run>` part of the
  encounter ids (`<run>-f<floor>-o<n>`, `<run>-f<floor>-boss`).

**AscensionLib's side** (built with whichever shape Towers chooses): record the flag per encounter; in a flagged encounter no research effect
applies (no Field Kit, no Specimen Challenge, nothing from requests 2 and 3). Scouting with a Scouter is unchanged either way.

## 2. A Field Kit starting relic

**Problem.** There is no way for a player to bring something of their own into a run: relics and modifiers are run-wide and drafted, the vendor
sells nothing exportable, and nothing drops in a tower. The only "start with" seam is the trial recipe's starting relic, chosen in `RunFactory`
(P46).

**Ask.** A relic, **Field Kit**, that a run can start with, offered the same way P46 gives a trial its starting relic:

- At run start, Towers asks AscensionLib, per party member, whether they spend a Field Kit on this run (`AscensionResearch.takeFieldKit(player,
  runId)`, returns true once per player and run; a retry with the same run id answers the same without spending a second). If at least one member
  did, the run starts holding the Field Kit relic. Never in a scored trial (request 1).
- Effect, run-wide like every relic: on concealed floors (regional towers hide typing from floor 7 and threat from floor 9, P22), an opponent
  whose **family** a party member has at research level 2 or more shows its **typing** as if the floor were not concealed. Threat level, field
  conditions, fog and Halloween disguises stay as they are (a disguise would need Towers to pass the real species, which it deliberately does not).
- Tags: `scouting`, so it counts toward the scouting set bonus like the Library relics. It takes one of the six relic slots.

**AscensionLib's side.** **Built:** `AscensionResearch.familyLevel(player, speciesId)` (0 to 4, never throws). To build once Towers agrees: the
Field Kit itself (a bound research item crafted at the Research Bench for wallet materials, a sink, its price set with the balance sim) and
`takeFieldKit`, one store transaction keyed by (run, player).

## 3. A Specimen Challenge modifier

**Problem.** The completion score counts accepted challenge cards (`score = challenge cards + 2 x Ascension cycle + 2 if nobody was knocked out`;
Bronze 0-1, Silver 2-4, Gold 5-7, Mythic 8+). Research gives a player nothing to *prove* in a tower.

**Ask.** A challenge card, **Specimen Challenge**, that can be drafted (or appear on a route node, P50) only when **every** party member has the
floor boss's family at research level 3 or more. Accepting it:

- makes the next boss harder in the way the existing challenge cards do (suggested: `bossLevelOffset` +5 and the boss's own items allowed; the
  Towers maintainer knows the right numbers), and
- counts as one challenge card toward the completion score, like any other.

Never offered in a scored trial (request 1). It pays no research and no extra material: its reward is the score, which is how every challenge
card already pays.

**AscensionLib's side.** **Built:** `AscensionResearch.familyLevel(player, speciesId)`; Towers checks each member against the boss species it has
already drawn. Nothing else is needed from AscensionLib.

## The calls, for reflection

All three live in `com.ascensionlib.AscensionResearch` and take only `java.*` types, like the other AscensionLib calls Towers already makes by
reflection (`AscensionLibScouting`, `AscensionLibRewards`). Call them on the server thread.

| Call | Returns | Status |
| --- | --- | --- |
| `int familyLevel(UUID player, String speciesId)` | 0 to 4; 0 when the library is off or the species unknown | built |
| `boolean fullyResearched(UUID player, String speciesId)` | family level 4 and 100% boss research | built |
| `boolean takeFieldKit(UUID player, String runId)` | true once per player and run when they held a Field Kit | after Towers agrees |

## How we will check it

- Request 1: a bot run through a seeded trial and an ordinary run of the same tower; AscensionLib logs which encounters it saw flagged.
- Request 2: a run started with and without a Field Kit; on floor 7 of a regional tower the researched family's typing shows only with the kit,
  and a trial never offers it.
- Request 3: the card is offered only when every member meets the level, raises the boss as specified, and moves the completion tier by one card.
