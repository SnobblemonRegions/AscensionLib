# The Smart Box

`/ascend box` opens every Pokémon in a player's party and PC as one list (`box/BoxWeb.java`, rules in `domain` `BoxRules`, layout `tools/gen_ui_box.py` in SnobbleGUIOverhaul).

- **Search.** Commas or spaces separate the parts and all must match; `-` in front leaves something out. Types, themes (`bulwark 3+`), rarities by the name players see (`rare or better`,
  `epic+`), `lv50+`, `lv10-20`, `5iv`, `shiny`, `hidden`, `unique`, `fused`, `special` (Legendary, Mythical and Ultra Beast species), `locked`, `party`, `keep`, `spare`. Anything else is looked
  for in the name, species, ability, nature, ball, moves and modifiers. The page shows how each part was understood.
- **Filters.** The list on the left (`ascension_box_filter`, ids in `BoxRules.FILTERS`) is kept apart from the typed search; every filter that is on and the search must all match. "Rare or better" and "Epic or better"
  replace each other, and at most two types can be on. An unknown id does nothing. A page shows 30 Pokémon.
- **Light and dark.** The page has two looks and a switch. The choice belongs to the player (`ascension_ui_set` with `light`, sent back in `uiScale`), is kept in `ascensionlib-light.json` beside the world, and starts dark. Other pages
  may read it too.
- **Worth keeping** says why: shiny, a special species, a Unique, fused, upgraded or promoted, 2+ modifiers of one theme, 5+ perfect IVs, or the best (or only) one of its species.
- **Spares** is everything with none of those reasons that is also not locked, in the party, on loan, in a study, level 50 or higher, nicknamed or holding an item. A bulk clear takes ticked spares that
  match the search, names the number, and needs a second press. Each one is checked again from live storage before it goes (at most 300 a press).
- **Lock** stops a release (here and in Cobblemon's PC), a trade, the professor's requests and being the consumed half of a fusion. It counts only for the player who set it. **Not covered:** SnobbleAuctions,
  whose source we do not have; a locked Pokémon can still be listed there.
- **Released** keeps every released Pokémon for 7 days, Cobblemon's own PC releases included, and puts it back in the PC. The record is written before the Pokémon is removed; if the server stops in between,
  the login check finds it still there and drops the record, so there is never a second copy.

**If you ever add a mod that pays players for releasing Pokémon**, turn it off for take-backs or remove this feature: releasing, being paid and taking back could be repeated.

Tables: `kept_pokemon`, `released_pokemon`. Reading is spread over ticks (120 Pokémon a tick).
