# Splitting AscensionLib into four mods

Status: design, 2026-12-28. Nothing has been moved or built yet.

**Goal:** easier development. Smaller repos and faster builds, with every mod still running together on the live server.

**Fixed by the owner:** split out World structures, Arena + Signature Moves, and Charters + Research. Keep every existing structure, item and database
name, and keep one shared database in AscensionLib. No migration.

## The four mods

Working names; sizes are Java lines in `ascensionlib/src/main`, before the moves listed under "Moves into core".

| Mod (id) | Packages | Lines |
|---|---|---|
| AscensionLib (`ascensionlib`) | everything else, plus the `domain` and `store` modules | about 14,000, plus those two modules |
| AscensionWorlds (`ascensionworlds`) | `expedition`, `laboratory`, `worldgen` | about 7,600 |
| AscensionArena (`ascensionarena`) | `arena`, `signature` | about 5,300 |
| AscensionCharters (`ascensioncharters`) | `atlas`, `charter`, `station`, `research`, `constellation` | about 21,200 |

```mermaid
flowchart TD
  W[AscensionWorlds] --> L[AscensionLib]
  A[AscensionArena] --> L
  C[AscensionCharters] --> L
  R[CobbleRaids, CobbleTowers] -. reflection .-> L
```

**Rule:** a feature mod depends on AscensionLib only. It never depends on another feature mod, and AscensionLib never names a feature mod's class.

## What has to be untangled

Files that name a class on the wrong side today (one entry per file and class):

| From | To | Links |
|---|---|---|
| core | Charters | 30 |
| core | Worlds | 18 |
| core | Arena | 3 |
| Worlds | Charters | 5 |
| Charters | Worlds | 2 |
| Arena | Worlds | 1 |
| Arena | Charters | 1 |

These counts come from a text search for class names. The compiler has the final say.

**Moves into core** (shared helpers that sit in a feature package):
- `charter.ItemTooltip` and `TooltipLine`, with `data/ascensionlib/tooltip/glyphs.json`
- `laboratory.TrainerLooks`, with its resource files

**New hooks in core** (features register, core calls):
- startup, server start and player disconnect: Fabric's own events and entrypoints, no new code
- `/ascend` subcommands, player and admin, and the test commands
- craft lock reasons (`ResearchLocks`)
- encounter settled: raid won, first charter, celestial charter, charter materials
- wild catch before it is rated (`CaptureTickets`)
- guard tier and guard checks for an entity (`GarrisonRuntime`)
- lines for the welcome-back page
- lookups between features: finished charters, trophies, expedition and laboratory facts

**Mixins** move with their feature, into a mixin package and config of their own, because Mixin does not allow two configs to share a package safely:
- Worlds: `BossChallengeMixin`, `TrainerBattleShelterMixin`, `CobblemonHabitatMixin`, `OpenGroundMixin`, `RuinousFeatureMixin`, `SpillingPieceMixin`, `UnderpinMixin`
- Charters: `StarCraftingClickMixin`, `StarCraftingGridMixin`, `StarPreviewSlotMixin`

## Compatibility rules

1. World data moves to the new jars but stays under `data/ascensionlib/`, so saved chunks and structures still resolve.
2. The database, its tables and `<world>/cobbleascend/` do not change.
3. CobbleRaids and CobbleTowers reach only classes in the root `com.ascensionlib` package. Those stay, and `ContractSignaturesTest` keeps guarding them.
4. Java package names stay the same. That keeps the diffs small and file history easy to follow.
5. All four jars are deployed together. A missing Worlds jar would leave existing worlds without their structure data, so AscensionLib warns loudly at
   startup if a feature mod is absent.

## Known limit

`domain` and `store` stay whole in AscensionLib. `ProgressionStore` is one 5,114-line class holding every feature's tables, and `domain` holds every
feature's rules. A feature change that needs a new table or a rule change will still touch AscensionLib. Splitting those is a separate, later step.

## Order of work

1. Baseline: build and test the current commit; keep the jar's file list for comparison.
2. Core: add the hooks and make the moves above, still as one mod.
3. Worlds, then Arena, then Charters: each becomes a Gradle module in this repo, so the compiler proves the boundary.
4. Check all four on a dev server (below).
5. Copy each module into a repo of its own with its history. Each one compiles against a published AscensionLib in a local Maven folder, as
   `snobble-stats` already does.

Arena goes in only after the uncommitted Arena changes in the main checkout (`ArenaCommands.java`, `ArenaLogs.java`) are committed or carried over.

## Done means

- All existing tests pass, each in the module that now owns the code.
- The four jars together contain every resource the single jar had, with none missing and none twice.
- A dev server starts with all four, and `/ascend` offers the same subcommands as before.
- A copy of an existing world opens with no missing-structure or missing-data errors.
- AscensionLib starts on its own, with the warning.

## Needs the owner

- Creating GitHub repos, pushing, and deploying to the live server.

## As built (2026-12-28)

- Feature mods register through the `ascensionlib` entrypoint (`AscensionFeature`), called by `Features.registerAll()`.
- `BossFight` moved to Worlds (its only user); the tooltip classes are in `com.ascensionlib.tooltip`, `TrainerLooks` in `com.ascensionlib.npc`. Mixins are in `worldsmixin` and `chartersmixin`.
- Version 1.24.0 everywhere, and the three ask for it: 1.23.0 still has their code inside and must not run beside them.
- The three were modules of this repository for one commit, then moved to repositories of their own with their history. They compile against `gradlew publishLibrary`.
- Generators and design docs went with their mod. The item art, `domain` and `store` stay here whole.
