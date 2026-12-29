# Signature Moves

`/ascend signature` lets a player design one move of their own for a Pokémon: its power and effects from a budget of points, and its animation in Lua. The move is a real one. It has a slot, uses PP, deals damage in the
battle simulator, and everyone nearby sees the animation its author made.

Code: rules `SignatureMoves` and `SignatureNames` (domain), tables `custom_moves` and `custom_move_discs` (store), `com.ascensionlib.signature` (game), `com.ascensionlib.signature.lua` (scripts, no Minecraft types).
Pages in SnobbleGUIOverhaul: `ascensionlib_signature` (`tools/gen_ui_signature.py`) and the TM library `ascensionlib_tms` (`tools/gen_ui_tms.py`).

## The move

- **Who**: a party Pokémon of level 100 (owner, 2026-12-26). A Pokémon knows one custom move at a time, its own or one from a TM.
- **How many**: every player gets one move free. Each further one takes a **Master Disc**, a rare find in Route Charters. Deleting a move nobody has a TM of gives its place back.
- **Budget**: 100 points. One per point of power, plus effects, PP and striking first. Lower accuracy and weaknesses give points back, at most 35 (50 with a rest turn, 15 when it strikes first). Flamethrower costs
  exactly 100, so a signature is a trade, not simply a better move. All prices are in `SignatureMoves`.
- **Limits**: 20 to 150 power; above 120 it must be able to miss; at most 60 when it strikes first; the Pokémon's own types only; two effects and two weaknesses, of which one may raise a stat (no Dragon Dance); no sleep, trapping or one-hit moves.
- **Names** are picked from two word lists (over 10,000 names) and are unique on the server. The game client shows a move by a translation key, so every possible name has to be in the server's resource pack beforehand;
  the lists also keep rude names out. Add words freely, never remove one. The pack part needs Polymer; without it players see the raw key.
- **What it replaces** goes to the Pokémon's other known moves and comes back when the signature is forgotten.
- **Battles between players**: signatures are off. The move it replaced stands in for that battle; on a Pokémon that learned it from a TM, the strongest other move it knows, or Tackle. The same happens when staff took the
  move down.
- Nothing can copy, call or repeat a signature move (Sketch, Mimic, Copycat, Instruct, Assist, Sleep Talk).

Staff: `/ascend signature off <name>` takes a move down (it also says who made it), `on` puts it back. The move stays off when its author changes it.

## Drawn particles

Every template has a **Particles** row: 14 small pictures (sparkles, stars, fire, water, bubbles, snow, crystals, leaves, petals, zaps, stones, smoke, hearts, skulls) in the move's colours. Fire rises, petals flutter, stones drop.

- `tools/signature_fx_art.py` draws them, for the game and for the maker's stage alike: `python tools/signature_fx_art.py "<GUI repo>/.../ascensionlib/sig/fx"`. Shapes and colours must match `signature/lua/Sprites`.
- In the game Cobblemon's own particle player shows them. `Sprites.files()` writes the 966 effect files into the server's resource pack when Polymer builds it, so **a restart and a fresh pack are needed** after an update.
- A player who declined the pack still sees the dust, the game's own effects, the poses and the sounds.
- A colour that is not drawn (a `#rrggbb` in a script) takes the nearest one that is.

## In The Arena

The same builder also makes **Ace Moves**, which any Pokemon can have but which only work in The Arena; see `gym-league/README.md`. At level 100 one becomes a real signature move with one press.

## How players find it

When a Pokémon reaches level 100, a card (`ascensionlib_master`, `signature/MasterCard`) shows it on the arena's podium with one button that opens the page on that Pokémon. It waits until battles, danger and open screens are
over, up to ten minutes. Players who had a level 100 Pokémon in their party before get the card once, after joining. A chat line with a **[Make a move]** button stays behind, so "Later" loses nothing. Somebody who used their
free move and has no Master Disc only gets a line that says so.

## TMs and the library

- **Make a TM**: the author prints their move on one of Cobblemon's own Blank TMs, as often as they like. The first TM, or sharing it, settles the move's name and power for good; its look can still change.
- **Share**: puts the move in the TM library (`/ascend signature library`, or the button on the page). There every player can see it play, see who in their party can learn it, and get its TM for one Blank TM. Taking a move out
  of the library leaves the TMs that exist working.
- **Teaching**: right-click your own Pokémon with the TM. It must have the move's type; its level does not matter. A Pokémon that knows a custom move already gives it up only when you sneak. TMs are used up like Cobblemon's
  own (its `infiniteTmUses` setting counts here too). Cobblemon would refuse such a TM, since no species has the move on its list, so `CustomTms` answers the click first.
- **Forgetting** a move that has TMs keeps it in its author's list under **Mine**.

## Master Discs

`MaterialId.MASTER_DISC`, a wallet item that can be held and traded. A finished Route Charter holds one with a chance of 3, 5 or 8 percent at tier 1, 2 or 3. In `config/ascensionlib.json`, `customMoves`: `freeMoves` (1) and
`masterDiscPercentTier1` to `3`. The disc is paid by `CustomTms.payCharter(server, operation, owner, tier)`, rolled and paid once for a run however often it is called. `AtlasPortals.payMap` tells it through
the `CharterFinished` event.

## The animation

Three ways to make one, from easy to free:

The page is made for players who do not read much or never saw code (owner, 2026-12-25): four picture steps, **Who, Look, Power, Name**, with the move always playing above them.

1. Tap a template's picture: Beam, Barrage, Meteor, Spiral, Nova, Slash, Vortex, Lightning. It arrives in the colour of the move's type.
2. Tap colours, a hit effect and a sound; pull sliders for sizes, times and counts. **Surprise me** rolls all of it, and Undo takes it back. Another template keeps your colours and sounds.
3. Optional, behind the `</>` button: change the Lua itself, line by line on the page, in a Book and Quill (Write book, edit, Read book), or from chat with `/ascend signature line <number> <code>`, which takes pasted text.

**The arena on the page** replays the script's own particles (`signature/lua/Preview`, at most 280 of them, sent as `signaturePlay` only when the animation changed). Named effects have no picture on a page, so a burst in
their type's colour stands in; sounds and poses do not show there.

**Watch** plays the draft in front of its author, visible to nobody else, then opens the page again. **Watch a miss** plays it as a miss.

### Lua reference

A script says what happens and when. It runs from top to bottom; `wait` moves time on.

```lua
local color = "gold" -- Colour
local rings = 6 -- Rings (1 to 12)

animate(user, "special")
for i = 1, rings do
  dust(color, 1.5, ring(16, 0.8, at(i / rings)))
  wait(2)
end
impact()
if not missed then
  spark("impact_fire", target)
  sound("impact.fire")
  animate(target, "recoil")
end
```

| Function | What it does |
|---|---|
| `wait(ticks)` | Waits; 20 ticks are a second |
| `dust(colour, size, place, count, spread)` | Coloured dust. Colour: a name or `"#rrggbb"`. Size 0.2 to 4. Count and spread may be left out |
| `show(particle, colour, size, place)` | One drawn particle at each place: `sparkle`, `star`, `fire`, `drop`, `bubble`, `snow`, `crystal`, `leaf`, `petal`, `zap`, `stone`, `puff`, `love` or `skull`. Each moves in its own way. At most 24 at once and 320 in all |
| `pop(particle, colour, size, place)` | A handful of them that fly apart. Counts as 4 |
| `spark(effect, place)` | One of about 700 Cobblemon and Minecraft effects; browse them with **+ Effect** |
| `sound(name, pitch, volume)` | One of about 200 sounds; browse and hear them with **+ Sound** |
| `animate(who, pose)` | `user` or `target`, and `"physical"`, `"special"`, `"status"`, `"recoil"` or `"cry"` |
| `impact()` | The hit lands now and the battle goes on. Without it, at the end |
| `together(f, g, ...)` or `together(list)` | Runs functions at the same time |
| `missed` | True when the move missed |
| `random(a, b)` | A number between the two; the move still looks the same every time it is used |

Places: `user` and `target` are the middles of the two Pokémon. `at(along, side, up, forward)` is any point: `along` goes from 0 (user) to 1 (target), the rest are blocks. `near(place, side, up, forward)` moves a place.
Shapes give many places at once and can go anywhere a place can: `line(n, from, to)`, `circle(n, radius, place)` (flat), `ring(n, radius, place)` (standing), `spiral(n, radius, turns, from, to)`,
`burst(n, radius, place)`. A place has `along`, `side`, `up` and `forward` to read.

Also there: `math.sin cos sqrt abs floor ceil min max pi`, `table.insert`, `pairs`, `ipairs`, `type`, `tostring`, `tonumber`, and `print`, which shows on the page.

**Settings.** A line at the top like `local size = 2 -- Size (1 to 5)` becomes a slider or a row of pictures on the Look step. The value may be a number, a colour, an effect or a sound; up to 8.

**Limits**: 5 seconds, 900 particles, 60 per tick, 20 sounds, 6 poses, 8 blocks from the line, the hit within 3 seconds, 16,000 characters.

### Why this is safe

Players' code never runs in a battle and never touches the game. A script is run off the server thread and only fills a list of particles, sounds and poses, which is what plays. It has its own small set of functions: no Java, files,
network, string library or loading of code. It is stopped after 300,000 steps, 100 nested calls, or a text over 2,000 characters. `ScriptTest` holds the escape attempts and endless loops. LuaJ 3.0.1 (MIT) is nested in the jar.

One trap for later changes: LuaJ takes the step counter from the script's environment, so that must be a `Globals`. With a plain table it runs without any limit, silently.

## How it works in the game

`SignatureBook` registers each move with Cobblemon's move list, the battle simulator and the action effects when the server starts, after `/reload`, and when one is saved; online players get the new move at once.
The battle swap happens between Cobblemon's battle-start events, while the teams are packed, and is undone in the same tick.
Effects come from the installed Cobblemon jar; those that loop or run longer than 5 seconds are left out.

## Known limits

- In a battle between players the stand-in move's PP is not written back to the Pokémon.
- Names show properly only with the server resource pack.
- The mod being removed leaves an unknown move in the slot.

## Sliders

A slider sends the notch it was pulled to (`ascension_signature_slide`: `k` power, accuracy, pp or knob; `n` counted from the left; `i` the knob) and the server turns that into a value, so the page never decides one. The power
slider's track is red from where the energy (the 100 points) no longer reaches. A third bonus or weakness pushes out the oldest, and a bonus aimed the other way replaces the ones it cannot go with.

Any Snobblemon Client can press anywhere on a slider. Holding and dragging needs the client change in SnobbleGUIOverhaul (`slide` on a button, `client280`); older clients ignore the word.
The symbols are 16 x 16 and drawn by `tools/gen_signature_art.py` there. The page shows them at 16, 32, 48 or 64 pixels only.

This page, the Smart Box and the Welcome Back card are AscensionDex tablets (`tools/gen_dex.py` there; owner, 2026-12-26); only the arena keeps its sunset. Their Calm and size buttons are the Dex's, saved for the player by
`UiPrefsWeb`. Under Calm the arena shows no particles.
