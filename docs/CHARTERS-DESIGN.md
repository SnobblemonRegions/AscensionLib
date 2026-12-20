# Route Charters

The design is the Season Design Bible, "Pillar 2: Route Charters". This file records what is built in AscensionLib and how the parts that hold
value are protected.

## What exists

- Rules (`domain`, `CharterRules`, `design/charter-catalog.json`): rolling, rerolling, upgrading, corrupting, and what a run holds.
- Record (`store`, table `charters`): one row per Charter. The row is the Charter; the item only names it.
- Item (`ascensionlib`): paper with the Charter's id, and lore written from the row. Its picture has a ribbon in the type's colour.
- Materials: Surveyor's Ink, Cartographer's Seal and Black Ink. They are voucher items only: spent on a Charter, never deposited.
- Operator commands: `/ascend admin charter give <type> <tier>`, then `reroll [lock <n>]`, `upgrade` or `corrupt` on the Charter in hand.
  Materials come from `/ascend admin grant <player> <material> <amount>`, then `/ascend admin wallet withdraw <material> <amount>`.
- The materials have no loot table and no row on the wallet page: whatever drops them later must hand out voucher items.

Not built: the island run, drops, the charting device and its screen.

## Tooltips

"You face, you get": one row per thing the run takes, with what it pays on the right and four bars for the level. Modifier names are not shown.
The Charter and its three materials use the same table. The server cannot restyle the tooltip box, so the icons, chips and row stripes are
glyphs in the resource pack font `ascensionlib:tooltip` (tools/tooltip_art.py; charter/TooltipLine places them). A player without the server
pack sees missing-character boxes. A new type, outcome or long wording needs `CharterTooltipTest` to pass: it fails when a row's words collide.

## Threat model

- **Inputs:** operator commands (give, reroll, upgrade, corrupt); later the charting device and a run's entrance.
- **The client sends:** nothing but the command. The id is read from the item in the server's own inventory.

| Exploit | What stops it |
| --- | --- |
| A copied Charter (creative, a dupe bug, a restored backup) | Both copies name one row, so they are one Charter. A change to either changes it (the other keeps old text); once used, neither works |
| A forged item with made-up modifiers | The item's text is never read back. An id with no row is refused |
| A repeated or replayed request | One operation ID, one result; the same ID with a different request is refused |
| Confirming against an older Charter than the one shown | Every change names the revision it saw |
| Rerolling for free with copied or spent materials | Materials are voucher batches, burned in the same transaction as the change |
| Predicting a corruption | The server picks the operation ID and mixes in the store's secret |
| Gambling again on a corrupted or destroyed Charter | The row refuses every further change |

**Accepted:** a crash after the store commits and before the world saves the player's inventory can return the spent material items to the
inventory. Their batches are already burned, so they buy nothing. A run's entrance must take the row as used before it opens anything.

## Charting Atlas

A placed device (`station/Station.ATLAS`; `/ascend admin charter atlas` gives one) opens the page `ascensionlib_atlas`: 18 stars in three
tiers on the player's own sky (`domain/AtlasRules`). A Charter set in a star opens a portal beside the device for that player only, for two
minutes. Stepping through lights the star in the Charter's type colour; a portal nobody stepped through returns the Charter (on close,
expiry, logout or restart). A Charter's tier must be at least the star's, and a star is reachable from home or from a lit star.

The portal leads to one plain test island (`atlas/AtlasIsland`, dimension `ascensionlib:atlas`). There is no run yet: no wild Pokemon, catch
limit or modifiers, so the star lights on stepping through. The page is in the Snobblemon GUI (`tools/gen_ui_atlas.py`, art
`tools/atlas_art.py`) and needs Snobblemon Client 2.28.0 for the sideways-panning area; deploy all three jars together.

Removing the mod's atlas dimension again (rolling back the jar) logs one "Failed to decode value" error at start; the world still loads.

### The models

With the server resource pack (Polymer), the device is a floating isle holding an opened Ball with the star chart in its mouth, and the portal
is a ring of eight carved stones round a window onto the far isle. The window, runes and crystals take the Charter's colour. Without Polymer
both fall back to vanilla blocks. The source is `tools/atlas_model.py` (geometry and paint); `tools/atlas_blockbench.py` builds it in
Blockbench and saves `art/blockbench/atlas_*` and `charting_atlas.*`, which `tools/build_resourcepack.py` copies into the pack.

Each part that moves is its own model on its own item display (`atlas/AtlasModels`): the lid, stars and shards bob, the globe, orbit and
window swirl turn. The grey parts are on `leather_horse_armor` so the display's dye colours them (model numbers 8301 to 8316, frozen).

**The painted Ball.** An item display's faces are lit by the way they look: tops 1.0, north and south 0.74, east and west 0.5, undersides
0.4. The Ball's paint is the colour to be seen on a smooth glossy sphere, divided by the light each face will get, so steps come out
alike. Paint alone cannot hide sideways slivers across a voxel ball's front, so the placed Ball is built of twelve-sided layers (a turned
face is lit as it was before its turn). The lid's lean is its display's, not the boxes'. A device facing east or west takes a second
picture (`<part>_side`), a shade dimmer. The item in hand and inventory is still the blocky voxel model.

The gate is two blocks wide. It stands two blocks from the atlas, beside it first, and faces the way the atlas does (`AtlasPortals.spot`).
