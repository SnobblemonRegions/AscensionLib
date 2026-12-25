# Welcome Back

One card, 8 seconds after login, for a player who was away at least 4 hours and has something to hear (`welcome/WelcomeBack.java`, layout `tools/gen_ui_welcome.py` in SnobbleGUIOverhaul).
It waits for a battle or an open screen to end (up to 90 seconds), never shows empty, and "Don't show this again" turns it off. `/ascend welcome` shows it any time; `/ascend welcome on|off`.

Built-in lines: auctions sold, finished or ended unsold; a finished Bench study; rewards waiting for inventory room; a CobbleRaids all-time board you led and lost, or your place in the research top ten;
upgrades to spend; released Pokémon on their last day. As a player leaves (and every 5 minutes) their listings and places are noted in `last_seen`, and the next visit is compared with that.

Another mod adds lines with `WelcomeBack.source("id", (player, sinceMillis) -> List.of(new Line("#ffcf5a", "Title", "Text", "Button", player -> …).with("coin")))`. **Eggs** are not built in: the egg mod is not one of ours,
so it needs a source of its own. Auction prices and names are read from `listings.json` by likely field names; if the auction uses others, the card says "Your listing" without a price.

`with` picks the line's picture: star (the default), coin, unsold, study, gift, raid, rank, upgrade or released.
