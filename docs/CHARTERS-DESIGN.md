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
