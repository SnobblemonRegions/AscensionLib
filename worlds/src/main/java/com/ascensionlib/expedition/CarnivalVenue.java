package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.MidnightCarnival;
import com.cobbleascend.domain.v1.MidnightCarnival.Board;
import com.cobbleascend.domain.v1.MidnightCarnival.Clue;
import com.cobbleascend.domain.v1.MidnightCarnival.Game;
import com.cobbleascend.domain.v1.MidnightCarnival.Keeper;
import com.cobbleascend.domain.v1.MidnightCarnival.Plate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/** The Midnight Carnival: Penny at the ticket booth, three stall keepers, a Voltorb Flip board to walk on, and Ringmaster Barnaby in a big top that opens when it is cleared. */
final class CarnivalVenue extends Venue {
    private static final String TICKETS = "penny", FOLK = "folk_", ASKED = "asked_penny", RULES = "rules";
    /** The board, from its console: its middle is this far ahead of whoever reads the rules, one layer down. Its plates are 3 by 3 and this far apart (tools/expeditions/midnight_carnival.py). */
    private static final int AHEAD = 14, APART = 4;
    /** The light level that marks the big top's doorway, and where that is, seen from the vault: this far ahead, and this wide and high. */
    private static final int DOOR = 9, DOOR_AHEAD = 32, DOOR_WIDE = 5, DOOR_HIGH = 9;
    /** How far round its middle the fair's lamps are looked for, and how high; the wheel's hub is this far behind the board's middle and this high. */
    private static final int LAMPS_WIDE = 60, LAMPS_HIGH = 72, HUB_BEHIND = 34, HUB_HIGH = 37;
    /** Ticks a lost board stays open to look at, and between two fireworks. */
    private static final int LOOK = 80, FIREWORK = 80;

    /** What a player does on the board right now. Cheap to lose. {@code spent}: the plate they crouched on last, until they let go. */
    private static final class Feet {
        Plate on;
        boolean spent;
        long shownUntil;
        Board board;                                                      // dealt once, not every tick
        int number = -1;

        Board board(Site site, ServerPlayer player, Game game) {
            if (number != game.number()) {
                board = CarnivalVenue.board(site, player, game);
                number = game.number();
            }
            return board;
        }
    }

    private final Map<UUID, Feet> feet = new HashMap<>();

    CarnivalVenue() {
        super(MidnightCarnival.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Clown", "fair_clown", "fair_clown", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Clown", "fair_clown", "fair_clown", false, false),
                keeper(2, Keeper.BALL, "fair_milo", Direction.EAST), keeper(4, Keeper.DIGLETT, "fair_roxy", Direction.WEST), keeper(6, Keeper.KARP, "fair_trixie", Direction.EAST),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Ringmaster Barnaby", "fair_head", "fair_barnaby", false, false).looking(Direction.EAST),
                new Person(7, TICKETS, new Marker(Rank.GRUNT, false), "Penny", "Penny", "fair_folk", "fair_penny", true, false).looking(Direction.NORTH)));
    }

    private static Person keeper(int level, Keeper who, String skin, Direction look) {
        return new Person(level, who.post(), new Marker(Rank.LIEUTENANT, false), "", who.title(), skin, skin, false, false).looking(look);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "ball" -> new String[] {"Step right up! Three throws, and every one of mine hits!", "A winner every time! Usually it is me. Battle!"}[pick];
            case "diglett" -> new String[] {"Whack 'em before they whack you! Show me your reflexes!", "Think you are fast? Everyone does, until they try my stall!"}[pick];
            case "karp" -> new String[] {"Hook, line and sinker! Cast your team, I will cast mine!", "Nobody leaves my pond without a splash. Battle me!"}[pick];
            case Expedition.LEAD -> new String[] {"Ladies and gentlemen, the final act! Tonight, one of us takes a bow!", "You lit up my fair. Now light up my ring! On with the show!"}[pick];
            default -> new String[] {"Honk honk! Want to see a trick? It bites!", "Why so serious? It is only a battle!"}[pick];
        };
    }

    /** Heard through the shut tent: to the server it is open, so the Ringmaster notices whoever comes up to it. */
    @Override public String waits(Person person) { return "The big top is closed, my friend! No show without lights. Clear the great board, and the curtain rises."; }
    @Override public String tooEarly(Person person) { return "What a rehearsal! But the fair is still dark. Clear the great board, and we do it again with the lights on."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "ball" -> "Right on target. Here, your ticket. Do not tell Roxy I lost.";
            case "diglett" -> "Whacked! All right, a ticket for you. You earned it.";
            case "karp" -> "You let that one get away on purpose? No? Then take your ticket, champ.";
            default -> "Bravo! What a finish! The grand prize is yours. It stands behind me. Take a bow!";
        };
    }

    // ------------------------------------------------------------------ where a player is
    private boolean done(Visit visit, String step) { return expedition().finished(expedition().step(step), visit.progress); }

    private static Board board(Site site, ServerPlayer player, Game game) { return MidnightCarnival.deal(site.key(), player.getUUID(), game.number()); }

    @Override
    String tracker(Visit visit) {
        var step = expedition().current(visit.progress).map(Expedition.Step::id).orElse("");
        var left = Keeper.left(visit.beaten);
        if (step.equals(MidnightCarnival.STALLS) && !left.isEmpty())
            return "Win at the stalls: " + left.getFirst().title() + ", " + left.getFirst().where() + " " + (Keeper.values().length - left.size()) + "/" + Keeper.values().length;
        if (step.equals(MidnightCarnival.BOARD)) {
            int open = Game.load(visit.dials).open().size();
            return "Voltorb Flip: turn over every 2 and 3" + (open == 0 ? "" : " (" + open + (open == 1 ? " plate open)" : " plates open)"));
        }
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        return thing.equals(RULES) ? Optional.of(new String[] {MidnightCarnival.BOARD, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + TICKETS)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        return super.wants(visit, thing) && Game.load(visit.dials).open().isEmpty();       // the rules sparkle until the first plate is turned
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + TICKETS)) talk(player, level, site, visit);
        else if (thing.id().equals(RULES)) rules(player, site, visit);
    }

    /** Penny sells no tickets any more, but knows who gives them out. */
    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), TICKETS);
        GarrisonRuntime.turnTo(site.key(), TICKETS, player);
        var left = Keeper.left(visit.beaten);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "Welcome to the Midnight Carnival! Half our lamps are out and the big top is shut, but the games are open.");
            aside(player, "Win a ticket from each stall keeper: " + left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining("; ")) + ".");
            aside(player, "Three tickets buy you the great board. Clear that, and the lights come on and the Ringmaster lets you in.");
        } else if (expedition().complete(visit.progress)) speak(player, "The winner of the grand prize! Look at those lights. We have not had a night like this in years.");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "You beat Barnaby? Then the grand prize is yours! It is at the far end of the big top.");
        else if (done(visit, MidnightCarnival.BOARD)) speak(player, "The lights! And the big top is open! It is the red and white tent beside the board. Break a leg!");
        else if (!left.isEmpty()) speak(player, "You still need a ticket from " + left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining("; and from ")) + ".");
        else {
            speak(player, "All three tickets! The great board is straight ahead. Stand on a plate to read its clues, crouch to turn it over.");
            aside(player, "You want every 2 and every 3. A row or a column without a Voltorb is a good place to start.");
        }
        for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
        ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_BELL.value(), 0.8f, 1.5f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Penny] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private void rules(ServerPlayer player, Site site, Visit visit) {
        ExpeditionRuntime.say(player, site, "Voltorb Flip! Under each plate is a 1, a 2, a 3 or a Voltorb. Turn over every 2 and 3 to win. A Voltorb ends the game, and you get a new board.");
        aside(player, "Stand on a plate to read its row and column. Crouch to turn it over. You never have to guess.");
        if (done(visit, MidnightCarnival.BOARD)) {
            aside(player, "You have cleared the board. The big top is open.");
            return;
        }
        var left = Keeper.left(visit.beaten);
        if (!left.isEmpty()) {
            aside(player, "It costs three tickets. You still need one from " + left.stream().map(Keeper::title).collect(Collectors.joining(" and ")) + ".");
            return;
        }
        var board = board(site, player, Game.load(visit.dials));
        for (int i = MidnightCarnival.SIDE - 1; i >= 0; i--) aside(player, "Row " + (i + 1) + ": " + board.row(i));
        for (int i = 0; i < MidnightCarnival.SIDE; i++) aside(player, "Column " + MidnightCarnival.letter(i) + ": " + board.column(i));
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, MidnightCarnival.STALLS, post);
        var left = Keeper.left(ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID()).beaten);
        if (!left.isEmpty()) ExpeditionRuntime.say(player, site, "A ticket! Next: " + left.getFirst().title() + ", " + left.getFirst().where() + ".");
    }

    // ------------------------------------------------------------------ the board
    /** Where the board lies in the world: its middle, and which way its columns and rows run. */
    private record Laid(BlockPos middle, Direction right, Direction away) {
        BlockPos of(int column, int row) { return middle.relative(right, (column - 2) * APART).relative(away, (row - 2) * APART); }

        /** The plate this block is part of. */
        Optional<Plate> under(BlockPos at) {
            if (at.getY() != middle.getY()) return Optional.empty();
            int dx = at.getX() - middle.getX(), dz = at.getZ() - middle.getZ();
            int u = dx * right.getStepX() + dz * right.getStepZ() + 2 * APART, v = dx * away.getStepX() + dz * away.getStepZ() + 2 * APART;
            int column = Math.floorDiv(u + 1, APART), row = Math.floorDiv(v + 1, APART);
            if (Math.floorMod(u + 1, APART) > 2 || Math.floorMod(v + 1, APART) > 2 || column < 0 || column >= MidnightCarnival.SIDE || row < 0 || row >= MidnightCarnival.SIDE) return Optional.empty();
            return Optional.of(new Plate(column, row));
        }
    }

    private static Optional<BlockPos> find(ServerPlayer player, Site site, String thing) {
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values()) if (fixture.table().endsWith("/" + thing)) return Optional.of(fixture.pos());
        return Optional.empty();
    }

    private static Optional<Laid> laid(ServerPlayer player, ServerLevel level, Site site) {
        return find(player, site, RULES).flatMap(console -> front(level, console).map(front ->
                new Laid(console.below().relative(front.getOpposite(), AHEAD), front.getCounterClockWise(), front.getOpposite())));
    }

    /** Every tick, or a quick crouch would be missed. */
    @Override
    void step(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var now = feet.computeIfAbsent(player.getUUID(), key -> new Feet());
        long time = level.getGameTime();
        boolean over = now.shownUntil > 0 && time >= now.shownUntil;
        if (over) {
            now.shownUntil = 0;
            draw(player, level, site, visit);
        }
        if (!player.isCrouching()) now.spent = false;
        if (!player.onGround() || player.isSpectator() || done(visit, MidnightCarnival.BOARD)) return;
        var plate = laid(player, level, site).flatMap(laid -> laid.under(player.getOnPos()));
        var before = now.on;
        now.on = plate.orElse(null);
        if (plate.isEmpty() || now.shownUntil > 0) return;
        var left = Keeper.left(visit.beaten);
        if (!left.isEmpty()) {
            if (!plate.get().equals(before)) ExpeditionRuntime.tell(player, "The great board costs three tickets. Still to win at: " + left.stream().map(Keeper::title).collect(Collectors.joining(", ")) + ".", ChatFormatting.RED);
            return;
        }
        var game = Game.load(visit.dials);
        var board = now.board(site, player, game);
        boolean open = game.open().contains(plate.get());
        if (!plate.get().equals(before) || over || time % 20 == 0) ExpeditionRuntime.tell(player, clues(board, plate.get(), open), open ? ChatFormatting.GRAY : ChatFormatting.WHITE);
        if (!player.isCrouching() || now.spent) return;
        now.spent = true;                                                 // one plate for one crouch, however far they creep
        if (!open) turn(player, level, site, visit, game, board, plate.get(), now);
    }

    private static String clues(Board board, Plate plate, boolean open) {
        return plate.title() + (open ? " is open (" + board.at(plate) + ")" : "") + "  |  Row " + (plate.row() + 1) + ": " + board.row(plate.row()) + "  |  Column " + MidnightCarnival.letter(plate.column()) + ": " + board.column(plate.column());
    }

    private void turn(ServerPlayer player, ServerLevel level, Site site, Visit visit, Game game, Board board, Plate plate, Feet now) {
        if (com.cobblemon.mod.common.battles.BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
            ExpeditionRuntime.refuse(player, "Finish your battle first.");
            return;
        }
        int under = board.at(plate);
        var after = under == MidnightCarnival.VOLTORB ? game.next() : game.turn(plate);
        visit.dials = new ArrayList<>(after.save());
        ExpeditionRecords.get(player.server).setDirty();
        if (under == MidnightCarnival.VOLTORB) {
            now.shownUntil = level.getGameTime() + LOOK;                  // the whole lost board, before the next one
            level.sendParticles(player, ParticleTypes.EXPLOSION, true, player.getX(), player.getY() + 0.5, player.getZ(), 6, 1.0, 0.4, 1.0, 0.0);
            ExpeditionRuntime.sound(player, SoundEvents.GENERIC_EXPLODE.value(), 0.7f, 1.3f);
            ExpeditionRuntime.say(player, site, "A Voltorb! That was the end of this board. Have a look at it; a new one is dealt in a moment.");
            laid(player, level, site).ifPresent(laid -> send(player, plates(level, laid, board, game, true)));
            ExpeditionRuntime.moved(player);
            return;
        }
        ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.9f, 0.8f + under * 0.3f);
        level.sendParticles(player, under == 1 ? ParticleTypes.CLOUD : ParticleTypes.HAPPY_VILLAGER, true, player.getX(), player.getY() + 0.3, player.getZ(), 6 * under, 0.9, 0.3, 0.9, 0.02);
        ExpeditionRuntime.moved(player);
        if (board.cleared(after.open())) {
            ExpeditionRuntime.say(player, site, "The last one! The board is cleared, the lights come on all over the fair, and the big top opens!");
            ExpeditionRuntime.report(player, site, MidnightCarnival.BOARD, Expedition.DONE);
            burst(player, level, site);
        } else ExpeditionRuntime.tell(player, clues(board, plate, true), ChatFormatting.GREEN);
        draw(player, level, site, visit);
    }

    /** Over the wheel, for whoever has lit the fair. */
    private static void burst(ServerPlayer player, ServerLevel level, Site site) {
        laid(player, level, site).ifPresent(laid -> {
            var random = level.getRandom();
            var hub = laid.middle().relative(laid.away(), HUB_BEHIND).relative(laid.right(), random.nextInt(61) - 30).above(HUB_HIGH + 12 + random.nextInt(24));
            level.sendParticles(player, ParticleTypes.FIREWORK, true, hub.getX(), hub.getY(), hub.getZ(), 90, 0.4, 0.4, 0.4, 0.28);
            ExpeditionRuntime.sound(player, SoundEvents.FIREWORK_ROCKET_BLAST_FAR, 0.7f, 0.9f + random.nextFloat() * 0.3f);
        });
    }

    @Override
    void tick(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        // the show runs until the grand prize is taken
        if (done(visit, MidnightCarnival.BOARD) && !expedition().complete(visit.progress) && level.getGameTime() % FIREWORK < 10) burst(player, level, site);
    }

    @Override
    void left(UUID player) { feet.remove(player); }

    // ------------------------------------------------------------------ what only this player sees
    /** Their board, the points on its signs, the fair's lamps once they have won, and the big top's door until then. */
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        boolean won = done(visit, MidnightCarnival.BOARD);
        var seen = new LinkedHashMap<BlockPos, BlockState>();
        laid(player, level, site).ifPresent(laid -> {
            var now = feet.get(player.getUUID());
            var game = Game.load(visit.dials);
            var board = board(site, player, game);
            if (won || now == null || now.shownUntil == 0) seen.putAll(plates(level, laid, board, game, won));
            for (int i = 0; i < MidnightCarnival.SIDE; i++) {
                write(player, level, laid.of(i, -1).above(), "COLUMN " + MidnightCarnival.letter(i), board.column(i));
                write(player, level, laid.of(MidnightCarnival.SIDE, i).above(), "ROW " + (i + 1), board.row(i));
            }
            if (won) for (var cell : cells(level, laid.middle().offset(-LAMPS_WIDE, 0, -LAMPS_WIDE), laid.middle().offset(LAMPS_WIDE, LAMPS_HIGH, LAMPS_WIDE), state -> state.is(Blocks.REDSTONE_LAMP)))
                seen.put(cell, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, true));
        });
        find(player, site, Expedition.VAULT).ifPresent(vault -> door(player, level, won, vault, seen));
        send(player, seen);
    }

    /** The plates as they should look: their dots on whatever is open, and the back of the card on the others. A plate somebody has dug out stays a hole. */
    private static Map<BlockPos, BlockState> plates(ServerLevel level, Laid laid, Board board, Game game, boolean all) {
        var out = new HashMap<BlockPos, BlockState>();
        for (int column = 0; column < MidnightCarnival.SIDE; column++) {
            for (int row = 0; row < MidnightCarnival.SIDE; row++) {
                var plate = new Plate(column, row);
                var middle = laid.of(column, row);
                boolean open = all || game.open().contains(plate);
                for (int u = -1; u <= 1; u++) {
                    for (int v = -1; v <= 1; v++) {
                        var at = middle.relative(laid.right(), u).relative(laid.away(), v);
                        if (!level.isLoaded(at) || !level.getBlockState(at).is(u == 0 && v == 0 ? Blocks.VERDANT_FROGLIGHT : Blocks.GREEN_CONCRETE)) continue;
                        out.put(at, open ? face(board.at(plate), u, v).defaultBlockState() : level.getBlockState(at));
                    }
                }
            }
        }
        return out;
    }

    /** One of a plate's nine blocks, {@code u} to the right and {@code v} away from the reader: dots as on a die, or a Voltorb's face. */
    private static Block face(int under, int u, int v) {
        if (under == MidnightCarnival.VOLTORB) return v > 0 ? Blocks.RED_CONCRETE : v < 0 || u == 0 ? Blocks.WHITE_CONCRETE : Blocks.BLACK_CONCRETE;
        boolean dot = under == 1 ? u == 0 && v == 0 : u == v && (under == 3 || u != 0);
        return dot ? Blocks.BLACK_CONCRETE : under == 1 ? Blocks.LIGHT_GRAY_CONCRETE : under == 2 ? Blocks.YELLOW_CONCRETE : Blocks.ORANGE_CONCRETE;
    }

    /** One of the signs round the board, as this player reads it. */
    private static void write(ServerPlayer player, ServerLevel level, BlockPos at, String title, Clue clue) {
        if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof SignBlockEntity sign)) return;
        var text = new SignText().setColor(DyeColor.WHITE).setHasGlowingText(true).setMessage(0, Component.literal(title).withStyle(ChatFormatting.GOLD))
                .setMessage(1, Component.literal(clue.points() + (clue.points() == 1 ? " point" : " points"))).setMessage(2, Component.literal(clue.voltorbs() + " Voltorb").withStyle(ChatFormatting.RED));
        player.connection.send(ClientboundBlockEntityDataPacket.create(sign, (entity, registries) -> {
            var tag = sign.getUpdateTag(registries);
            SignText.DIRECT_CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), text).ifSuccess(side -> {
                tag.put("front_text", side);
                tag.put("back_text", side.copy());
            });
            return tag;
        }));
    }

    /** The doorway is really open, and whoever has not cleared the board is shown canvas there: their own game does not walk through it. */
    private static void door(ServerPlayer player, ServerLevel level, boolean open, BlockPos vault, Map<BlockPos, BlockState> seen) {
        if (!level.isLoaded(vault) || !level.getBlockState(vault).hasProperty(ChestBlock.FACING)) return;
        var facing = level.getBlockState(vault).getValue(BlockStateProperties.HORIZONTAL_FACING);
        var side = facing.getClockWise();
        var middle = vault.relative(facing, DOOR_AHEAD);
        var one = middle.relative(facing, -DOOR_WIDE).relative(side, -DOOR_WIDE);
        var two = middle.relative(facing, DOOR_WIDE).relative(side, DOOR_WIDE);
        var cells = lights(level, BlockPos.min(one, two), BlockPos.max(one, two).above(DOOR_HIGH), DOOR);
        var body = player.getBoundingBox().inflate(0.5);
        if (!open && cells.stream().anyMatch(cell -> body.intersects(new AABB(cell)))) return;       // never inside somebody
        for (var cell : cells) {
            int across = side.getStepX() * (cell.getX() - vault.getX()) + side.getStepZ() * (cell.getZ() - vault.getZ());
            seen.put(cell, open ? level.getBlockState(cell) : (Math.floorMod(across, 4) < 2 ? Blocks.WHITE_WOOL : Blocks.RED_WOOL).defaultBlockState());
        }
    }

    @Override
    List<String> answer(String site, UUID player) {
        var out = new ArrayList<String>();
        for (int number = 0; number < 2; number++) {
            var board = MidnightCarnival.deal(site, player, number);
            out.add("board " + number + ": " + board.safely().stream().map(Plate::id).collect(Collectors.joining(" ")));
        }
        return out;
    }
}
