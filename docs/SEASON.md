# The season

Twelve weeks of shared goals. AscensionLib counts them, keeps them and works out what is earned. Other mods draw the pages and tell the story. It is **off** until somebody switches it on, and while it is off nothing of it can be noticed.

Numbers: `SeasonRules`, `SeasonDates` (module `domain`). Records: the `season_*` tables, made by `SeasonTable` in the progression database. The running season: package `com.ascensionlib.season`.

## Switching it on

`config/ascensionlib-season.json` is written at the first start.

| Field | Meaning |
|---|---|
| `enabled` | `false`: no season |
| `firstDay` | The opening day, a Monday such as `2027-01-04`. It opens at 7 pm New York time. Any other day of the week is refused and the season stays off |
| `share` | How hard the lamps are, 0.5 to 3. Set it before the opening, never during the season |
| `marks`, `baskets`, `lanterns` | Places: `{"id":"roof","dimension":"minecraft:overworld","x":0,"y":80,"z":0}` |
| `welcome` | Items for somebody who joins the server for the first time when the season is under way |
| `cosmetics` | The Snobble Cosmetics looks for 10 and 40 finished challenges |
| `title` | The CobbleTowers title for 20 |
| `finaleGift` | The Snobble Cosmetics look that is the finale's gift. The look of step 10 comes with it |
| `off` | Single parts to leave out, such as `["welcome"]` |

The goals follow the places that can really be used: up to 6 marks and 4 lanterns, each with an `id` of its own, in a world that exists, with a block to click. Without marks their challenge is left out, and the last reward asks for the other 39. Without lanterns chapter 4 asks for three catches or wins at night or in a cave. What is missing stands in the log at the start and in `/season status`.

The file is read when the server starts and by `/season enable`.

## The calendar

| When | What |
|---|---|
| Monday 7 pm New York | A season week begins. All dates follow New York time, summer time included |
| Midnight UTC | The daily Starlight limit begins again |
| Week 5 | The ten challenges of the Second Wave begin to count |
| Monday of week 11, 6 pm | The last meteor. The calendar's phase becomes `quiet` |
| Saturday of week 12 | Finale day: no other World Boss. At 7 pm the show begins, the lamps stop counting and the ending is written. A server that was off then does it when it is back: with the late show, or at once when it is too late for one |

Phases: `before`, `running`, `quiet`, `finale`, `after`. Nothing counts in `before` and `after`.

## Lamps

Everybody's Starlight goes into one pool, and the oldest dark lamp drinks from it. What is left over goes to the next lamp.

- The first goal is made after three days: players who gave 5 or more, times 1.5, times 40 a week, times two weeks.
- Later goals are made when the lamp's weeks begin: the average of the last two weeks (one player counts for at most 60 a week), times `share`, times the lamp's weeks. A goal never changes afterwards.
- A lamp lights when it is full, but not before its story day.
- A player can give 20 a day, 30 in week 12. Each source has its own daily limit as well (`SeasonRules.Light`).
- Six lamps lit: the ending is `caught`. Otherwise it is `shattered`.

`SeasonRulesTest` and `SeasonStoreTest` compare goals and lighting days with three simulated seasons (`season-sim.txt`).

## Chapters

A chapter opens for everybody when its lamp is lit, or on its last date. Opening one of the open chapters makes it the one a player is in, and its small task counts from then on. Ending it pays once.

## Rewards

At 10, 20, 30 and 40 finished challenges. A reward is written down first and handed over second, then marked. One that cannot arrive (a full bag, a missing mod, an unknown look) waits and is tried again at the next visit. Items are put in the bag, the player is saved, and only then is the gift marked. While the database cannot write, nothing is handed over. When the season is over or switched off, rewards not yet asked for come by themselves at the next login.

## The finale's show

AscensionLib runs one clock and one bar; the other mods play what it says. It begins by itself on Saturday of week 12 at 7 pm and again on Sunday at 2 pm New York time, with the same ending.

| Beat | Length | With `fast` | What happens here |
|---|---|---|---|
| `doors` | 30 min | 10 s | The lamps still count |
| `gather` | 3 min | 10 s | At its start all light is saved, the lamps close and the ending is written |
| `keepers` | 3 min | 20 s | |
| `round` 1 to 3 | up to 4 min each | 40 s each | Hits and sparks empty the bar |
| `still` | 10 s | 5 s | |
| `ending` | 5 min | 20 s | |
| `party` | 10 min | 20 s | At its start the gift is paid |
| `done` | 5 s | 5 s | Then no show runs |

- An empty bar ends the rounds at once. After the third round the bar is set to zero (`pushed`). The show cannot be lost.
- Size of the bar at the start of a round: rounds left x minutes of a round x 0.6 x (fighters x 1,700 + carriers x 1,050). It counts who hit or carried in the round before, and in round 1 half of those present, at most 40 of them as fighters. The share that is left stays the same. When people leave during a round it shrinks, and it never grows within one.
- A spark is worth 350. The server takes one from a player every 8 seconds.
- The first hit or spark is saved at the server's next tick. Everybody with one gets the gift at the party, also when they are away. It comes once for each player, whether from the first show, the second or the replay, and nobody gets it before an ending is written.
- The party of a real show tells the ending. Until then no other mod can read it outside a show: `view().ending` is empty and `calendar().replayAt` is 0. A second show that is the first to reach its party has `again: false`. If no show can ever run, staff use `/season finale tell`; `/season status` says when it is still untold.
- The show is saved at every beat and every 5 seconds. After a crash it goes on at the start of the same beat with the bar as saved, up to 20 minutes later. After that it waits for `/season finale resume`, `restart` or `stop`; `/season status` says so. The lamps count as long as the doors of a first show are open or it can still come, also after 7 pm. A server that was down at the start opens the doors when it is back and begins 10 minutes later, up to 5 hours late.

## What keeps it honest

- Everything one event causes is one committed operation with a fixed id. A retry after a crash changes nothing.
- A thing that may count once ever has a mark, and the mark is saved with the count.
- Counting never blocks a payment: when the season's part of an operation fails, only that part is rolled back, and it is logged once.
- The tables are only added. An older database opens as before.

## The level cap

`LevelCaps` is the only reader of CobbleLvlCap. No such mod: no cap (100). A failed read means the last good value of that player, or 20, never "no cap". It works without a season.

## Staff command

Permission level 2.

| Command | Does |
|---|---|
| `/season status [player]` | The date, lamps and chapters, or one player's counts and rewards |
| `/season enable on`, `off` | Switches the season, also in the file. Nothing counted is lost |
| `/season week <1-13> [1-7]`, `week real` | For a test: moves the first day so that today is that day. `real` goes back to the file |
| `/season lamp <1-6> light`, `dark`, `goal <light>` | Sets one lamp |
| `/season chapter <1-6> open` | Opens a chapter for everybody |
| `/season finale day`, `close`, `clear` | Makes today the finale day, writes the ending now, or forgets it |
| `/season finale show`, `show fast` | Opens the doors of a real show now. Refused before the finale's day while no ending is written |
| `/season finale show caught`, `show shattered`, `show fast caught`, `show fast shattered` | A test show with that ending. It writes nothing and pays nothing. While players who are not staff are on the server it needs `anyway` at the end, because it shows a whole ending |
| `/season finale tell` | Lets the players know a written ending when no show can ever run |
| `/season finale resume`, `restart` | Goes on with a show that broke off or was stopped, or begins it again with a full bar. The ending stays |
| `/season finale stop`, `stop forget` | Ends the show now; it can still be resumed. `forget` erases a stopped show |
| `/season finale move <minutes>` | Moves the start of the open or the next show, also back with a minus. The lamps count until then. If the first show comes too near to the second, the second moves to two hours after it, and the answer says so |
| `/season count <player> <amount> <challenge>` | Adds to a challenge. `light:catch` and the like give Starlight |
| `/season reset <player>` | That player starts anew, the Torn Charters included. Light already given stays, and items owed stay owed |

Moving the date, and `finale clear`, make both shows new again. Moving the date does not take back lamps, goals, chapters or an ending. Starlight is kept by season day, so another first day also mixes daily limits and lamp goals; the log warns about it. The same holds for a second season in the same world: it needs new records first. Use a copy of the world.

## For other mods

`com.ascensionlib.season.AscensionSeason` by reflection. Only `java.*` types, and no method throws. Signatures are pinned in `SeasonModuleTest`; add methods, never change one.

- `enabled()`, `calendar()`, `view(player)`: the last two are JSON, `{}` when off. Fields are only added, never renamed.
- `calendar().finaleAt` and `encoreAt` are the real starts of the first and second show in epoch ms: they follow `/season finale move` and a late start, and stay after a show began. `hookAt` is Sunday 8 pm, or an hour after `encoreAt` when that is later. Extra shows opened by staff are only in `finaleShow()`.
- `count(operationId, player, counter, mark, amount)`: the counters are listed in `CounterMap`. `false` only when a count was lost.
- `openChapter`, `chapterTask`, `finishChapter`, `claim`, `pickKeeper`, `choice`.
- `isFinaleDay()`, `meteorsStopped()`, `treatOn(lamp)`, `levelCap(player)`, `currentChapter(player)`.
- `finaleShow()`: `{}` or `{"beat","round","since","endsAt","bar","size","left","pushed","again","fast","test","lit","ending","fighters","carriers"}`. `lit` and `ending` are filled from `gather` on, and from the start in a test show or once the ending is told.
- `finalePresent(players in the hub)` every few seconds, `finaleHit(player, weighted)`, `finaleSpark(player)`, `finaleGift(player)` after a replay. The replay is open from `calendar().replayAt` on (0 while no ending is written and told).
- `finale` events: `{"state":"beat", ...finaleShow()}`, `{"state":"bar","at":75}` (also 50, 25, 0; a pushed bar tells only 0), `{"state":"day"}`, `{"state":"closed"}`.
- `listen((name, json) -> ...)`: `week`, `lamp.lit`, `chapter.opened`, `chapter.ready`, `challenge.done`, `finale`. They announce and never pay. They come on the server thread, so be quick.
