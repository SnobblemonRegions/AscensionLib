# Live test checklist

For one guided session on a real server and client before a release, in order. Everything marked **seen** has already been run in a real client by the owner (2026-10-15); it stays on the list as a quick regression pass. The one item never run live is the floor-10 clear, and it comes first.

Set up: the jar and its resource pack on the server (`docs/INSTALL.md`), a client with WebGUI, an op account, `/ascend admin grant <you> <material> <amount>` for materials, and a world backup.

## 1. The floor-10 champion clear (not yet run live)

With CobbleTowers installed, run a tower to its floor-10 champion with one account, then with two.

- [ ] Floor 5: the mini chest pays (200 dust, 1 facet, 1 fragment, 1 scouter, 1 Mark, 5% Core) and your party's **fighting** Pokémon gain 3 attunement (a benched one does not).
- [ ] Floor 10: the **completion reveal page** opens: tier banner, the pile counting up, the crown rolling one at a time, the tier meter, Share; the wallet then holds the pile and any crown materials.
- [ ] The reveal **stays up** until you press Done or Esc: the Tower's own intermission screen does not replace it, and appears after you close it.
- [ ] A crown **armor piece** and/or **CobbleCards pack** (when rolled) arrive in the inventory once, from the tower's own table (check the player's tower set).
- [ ] A Core, Catalyst, Prism or Mythic tier is announced to the party in chat; a plain Bronze is not.
- [ ] Both players are paid; each sees their own chest.
- [ ] **Retry safety:** repeat the clear, and, in a separate run, stop the server within a second of the champion's death and start it again: no second chest and no second armor piece or pack (look in `<world>/cobbleascend` logs for `ALREADY_GRANTED`, and count the items).
- [ ] The score: take 0, then several challenge cards; a clean run reaches a higher tier than the same run with a faint (the meter shows why).
- [ ] After 20 chests in a UTC day (use `/ascend admin completion silver pay` to reach it quickly) the next chest pays 25% dust and says so in chat; Cores and Marks are full.

## 2. Respec items (seen)

- [ ] `/ascend admin grant <you> rank_respec 1` and `unique_respec 1`.
- [ ] **Hourglass:** Craft, Respec tab: the card lists every slot with its floor; Review, Confirm: all ranks I, credits back, nothing refunded. A Pokémon that has **Overreached** is refused with the sealed reason and keeps the item. A fresh rank I Pokémon is refused (nothing to undo).
- [ ] **Buy for 90 Marks** (grant 100 `tower_mark`): 90 Marks become one Hourglass.
- [ ] **Prism:** Unique tab, pick another Unique, Use Unbinding Prism: swapped with no Catalyst or Mark spent. Blocked on a Transcendent and with no Unique.

## 3. Wallet, vouchers and the Dex (seen)

- [ ] AscensionDex: right-click opens the party; Inspect, Upgrade; the Wallet tab (fee preview, Take, Deposit); the Guide tab.
- [ ] A voucher shows the paper tag and red seal in its icon (with the pack), loot-form items do not; tooltips open with the rarity line.
- [ ] A voucher in an auction listing keeps its data; a stack that is copied redeems only once.
- [ ] Tower Marks show "Bound" and cannot be taken out.

## 4. Pages and the overlay (seen)

- [ ] Craft (every tab), Fusion, Inspect (Sigil button on a Pokémon with no profile), Wallet, Party, Guide, completion reveal.
- [ ] `- 100% +` in each header and `the page-header + control` change the size and it is still there after relogging.
- [ ] A 1080p and a 4K window both fit; the overlay sits cleanly over Cobblemon's battle screen.
- [ ] A bleed badge appears in a real battle with Rending or Rupture, counts down and clears.
- [ ] **Effect badges (never run live; the simulator lines were added 2026-10-23):** a Momentum badge with its stacks after a KO, gone when its holder is withdrawn; a Wardstone flash when a foe's status fails; an Ensnaring flash when a hit lowers Speed (none when the target has Clear Body); the foe's own badges in orange.

## 5. Operations

- [ ] Start log: `Companions found:` names what is installed; no warning for Cobblemon 1.8.1 or 1.8.2.
- [ ] `config/ascensionlib.json` appears with every default; change `hourglassMarksPrice` and `dailyBudget`, run `/ascend admin reload`: it names what changed and the guide shows the new numbers.
- [ ] `/ascend admin backup` writes `<world>/cobbleascend/backups/progression-<time>.db`; restart: another snapshot is made if the newest is a day old.
- [ ] Upgrade from the previous release's world: a `progression.db.before-schema4-from3-<time>.bak` is made, then progression works.
- [ ] Pull the WebGUI mod from a client: the player is told, and the Dex still opens without crashing.

## 6. Profiles on every wild Pokémon (new)

These rely on two things never yet checked on a real server. Do them first; if either fails, stop and tell the developer.

- [ ] **A wild Pokémon keeps its ID through capture.** Look at a wild Pokémon with a Scouter (`/ascend scout` or the Dex), note its rarity and modifiers, then catch it: the profile it gets is the same. Repeat with three.
- [ ] **A trainer's Pokémon rates the same all through one battle:** in a trainer battle, the modifier effects on the trainer's Pokémon (with CobbleRaids installed) do not change when it is sent out again or the battle runs long.
- [ ] Catching any wild Pokémon in an ordinary dimension gives a profile, tier 1 (mostly Common and Uncommon). Hatching an egg gives one too.
- [ ] A Pokémon you already owned still says "No profile" until you use a Sigil on it.
- [ ] A battle against a player (PvP) has no modifier effects on either side; a wild or trainer battle does.
- [ ] `config/ascensionlib.json`: set `zones.dimensions` to `{"minecraft:the_nether": 6}`, run `/ascend admin reload`, and catch several Pokémon in the Nether: clearly rarer than in the overworld. Set it to 0: no profile and no effects there. Remove it again.
- [ ] A dungeon (when ascensionDungeons is wired) opens its dimension at its tier and the captures and wild fights there are rated at it.
- [ ] Battle speed: a trainer battle and a wild battle start without a noticeable pause.

## 7. Smart Box, Welcome Back and Signature Moves (not yet run live)

- [ ] `/ascend box`: search `rare or better`, lock a Pokémon, try to release it at the PC (refused), bulk clear spares, take one back from Released.
- [ ] Come back after 4 hours or more: the card opens after about 8 seconds and its lines are true. Check an auction line for the right name and price.
- [ ] `/ascend signature`: build a move, press **Watch** for each of the eight templates. They read well at your size of Pokémon, and only you see them.
- [ ] On the Look step every slider moves where you press it, the arena shows the change within a moment, and the page stays smooth while it plays (it draws up to 280 particles). With the new client the knobs can be dragged.
- [ ] Signature Move, Smart Box and Welcome Back sit in the red AscensionDex case with no gaps at its corners. **Calm** stops the arena, and **-** and **+** resize the page and are remembered next time.
- [ ] All symbols show, also in the Smart Box and on the Welcome Back card (they come from the server resource pack).
- [ ] Teach it. The move's **name and description** show properly in the battle menu and the summary (they come from the server resource pack), and still do after `/reload` and after relogging.
- [ ] Use it on a wild Pokémon with a second player near: both see and hear it, the damage follows the hit, and the battle goes on normally. Use a 70% accurate one until it misses.
- [ ] Battle another player: the old move is there instead, and the signature is back afterwards.
- [ ] Write the script to a book, edit it there, read it back.
- [ ] A level 99 Pokémon cannot make a move, a level 100 one can. A second move asks for a Master Disc (`/ascend admin` can give one), from the wallet or from your pockets.
- [ ] Level a Pokémon from 99 to 100 with a Rare Candy, and another by winning a battle: the card opens a moment later, never during the battle. **Make a move** opens the page on that Pokémon; **Later** leaves the chat line.
- [ ] Join with a level 100 Pokémon in the party and no move made: the card comes once, after the Welcome Back card is closed, and not on the next join.
- [ ] **Make a TM** asks once, uses a Blank TM, and the TM shows the move's name. Right-click your own Pokémon of its type: it learns the move. The wrong type, another player's Pokémon and a second custom move are refused.
- [ ] **Share** it. Another player finds it in `/ascend signature library`, watches it, gets the TM, and uses the move in a battle.
- [ ] Finish Route Charters until a Master Disc drops (set `masterDiscPercentTier1` to 100 to test), and hold it: it has its own golden picture.

## 8. The Arena (not yet run live)

- [ ] As an operator, `/arena` builds the island and takes you there. The page opens on its own once; a player without permission is told that it is not open yet.
- [ ] The island looks like the picture, the four signs can be read, and stepping onto the white step in front of the purple gate opens the page.
- [ ] Nothing can be broken, placed, hurt or caught there. Jumping off puts you back. No wild Pokémon appear.
- [ ] Pick an Ace and a team. Every picture, type and move symbol shows, and hovering a move symbol names it. Esc goes back a page.
- [ ] After the Ace, **Make your Ace Move** opens the builder on it, whatever its level. **Watch** shows the move on the island and the builder comes back. **Save!** leads back to The Arena, which shows the move.
- [ ] The drawn particles (fire, leaves, hearts and so on) show in the world, not only on the maker's stage, with **Watch** and in a battle. Look at their size next to a small and a large Pokémon, and at the frame rate with a Storm or Bolts at full sliders.
- [ ] A player without the resource pack still sees the move's dust and hears it.
- [ ] In a fight the Ace Move has its name and description, plays its animation for you and your opponent, and is gone from the Pokémon outside.
- [ ] Each leader uses their own move sooner or later: Jungle Encore, Whiteout Stampede, Caldera Comet. The animation looks good on that pitch and the hit lands in time.
- [ ] Raise a Pokémon with an Ace Move to level 100: the card opens the builder with that move ready, and **Teach!** makes it the real one.
- [ ] Fight each of the three leaders. The leader wears their skin, the lent Pokémon's move menus work, potions are refused, and the Ace's signature move plays.
- [ ] **Judge the leaders:** is Easy easy, is Hard hard but fair, and does the leader's swapping feel clever or annoying?
- [ ] Win: the badge screen. Lose: one heart less. Give up in the battle menu: one heart less. Log out in the middle of a fight: one heart less, and you stand on the island when you join again.
- [ ] Your own Pokémon have the same health, items, experience and friendship as before. Your money has not changed: another mod may pay for won battles.
- [ ] `/arena leave` puts you back exactly where you were. Try it from the Nether too.
- [ ] Two players fight at the same time, each on a pitch of their own.
- [ ] With Snobblemon Client 2.28 a gym fight opens in its own stadium, with your skin and the leader's. Pick a move, switch, faint, win and lose once each; the message and the big screen name every move.
- [ ] The eye button goes to Cobblemon's battle screen and back, and the choice is kept for the next battle. Esc hides the battle, and Cobblemon's battle key brings it back.
- [ ] Two players battling in The Arena both see the blue stadium, each from their own side. A signature move's own particles fly across it.
- [ ] A player without the new client fights the same gym on Cobblemon's screen.
- [ ] Start a gym fight on a slow connection: the leader is there and the battle gets past the first message.

## 9. Both Cobblemon versions

Repeat sections 1 to 4 and 6 on **1.8.1** and on **1.8.2**. Record the result, the date and the versions in `docs/BUILD-STATUS.md`.
