# The legends track

How a player earns one of the six legendaries. Numbers: `LegendRules`. Records: `LegendStore` tables in the progression database. The trip: `LegendRuns`, `LegendIsland`.

| Step | How | Pays |
|---|---|---|
| Find its trail | Finish maps in a lit tier III star while following a legendary. Its own types leave 2 marks, others 1 | 3 marks = 1 Super Charter |
| Beat it | Set out from the Legends tab of the Charting Atlas. A Super Charter holds 3 tries | Win: 2 fragments, plus 2 for the first win and 1 for the first of the week. 5% drop a whole Calling Star. Three losses: 1 fragment and 1 mark |
| Make a Calling Star | 12 fragments. 24 make a golden one, for a shiny | 2% of ordinary Callings are shiny |
| Call it | Wear it down (no last stand, it cannot be knocked out), then throw any ball | Certain catch, level 70, legendary, never tradeable. A lost Calling costs nothing |

A free tier III Charter waits every 3 days, up to 2 at once, bound to its owner. It starts with the first celestial boss beaten.

## What keeps it honest

- Every payment is one committed operation, so nothing pays twice. A try is spent when the battle starts; quitting is a loss; a server stop or crash gives it back.
- The catch is saved when the ball locks, before the player holds the Pokémon. Until Cobblemon has saved their party, it is given again on login, under the same id.
- Islands never change, so they are placed once (about 8 seconds) and lent out again. Up to 16 copies of each.
- `ShutdownGuard`: Cobblemon deletes a sent-out Pokémon while the game walks its list. That skipped the last world save whenever the server stopped mid-battle.

## Checks

`gradle build` runs the record tests; `validation/showdown/boss_fights_test.js` plays the fights and a Calling. By hand: `/ascendtestlegend <player> <light|track|mark|win|star|golden|go|call|callgolden|free|near|fight|state> [legend]` (needs `-Dascensionlib.testResearch=true`).

Played in game: Orrowl from the page to the catch (level lowered by hand), three losses, a restart in mid-fight, arriving on all six islands, stopping the server in a battle.
Not played: a full-strength win, a golden star, a lucky star, a crash between the catch and the save, several players at once, frame rate.

Needs Snobblemon Client 2.28 or newer for the page.
