package com.ascensionlib.expedition;

import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.ascensionlib.net.RateLimit;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.MeridianGate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What a player sees and does at an expedition: the title on arrival, the tracker, the sparkle on what they can use, the hints, and the working blocks
 * themselves. The rules are the pure {@link Expedition}; progress is in {@link ExpeditionRecords}. All of it runs on the server thread.
 */
public final class ExpeditionRuntime {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Expedition");
    private static final int LOOK_EVERY = 10;                  // ticks between two looks at where the players are
    private static final int CHUNKS_AROUND = 3;                // how far working blocks are searched for (and sparkle) around a player

    /** A player inside a site right now. Cheap to lose: only the idle clock starts again after a restart. */
    private static final class Guest {
        Site site;
        final ServerBossEvent tracker;
        int idle, hints, looks;
        boolean finale;                                          // finished, and yet to see the title: a window would hide it
        List<BlockPos> sparkling = List.of();

        Guest(Site site, ServerPlayer player) {
            this.site = site;
            this.tracker = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
            this.tracker.addPlayer(player);
        }
    }

    private static final Map<UUID, Guest> GUESTS = new HashMap<>();

    private ExpeditionRuntime() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % LOOK_EVERY != 0) return;
            for (var player : server.getPlayerList().getPlayers()) {
                try {
                    look(player);
                } catch (RuntimeException failure) {
                    LOG.warn("Could not follow {} at an expedition", player.getGameProfile().getName(), failure);
                }
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> leave(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> GUESTS.clear());
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!(player instanceof ServerPlayer user) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
            // the sign on top of a post says "Right-click", so a click on the sign has to count as well
            var at = level.getBlockEntity(hit.getBlockPos()) instanceof SignBlockEntity ? hit.getBlockPos().below() : hit.getBlockPos().immutable();
            var thing = Expeditions.thingOf(level.getBlockEntity(at));
            if (thing.isEmpty() || thing.get().chest().isPresent()) return InteractionResult.PASS;     // its chests answer in LabContainers
            if (player.isSpectator()) return InteractionResult.FAIL;
            if (hand == InteractionHand.MAIN_HAND && RateLimit.allow(user.getUUID(), "expedition.use", 6, 4)) use(user, level, at, thing.get());
            return InteractionResult.SUCCESS;
        });
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, block) -> {
            if (world.isClientSide() || player.isCreative()) return true;
            var thing = Expeditions.thingOf(block);
            if (thing.isEmpty() || thing.get().chest().isPresent()) return true;
            player.displayClientMessage(Component.literal("It is bolted down. Right-click to use it.").withStyle(ChatFormatting.RED), true);
            return false;
        });
    }

    // ------------------------------------------------------------------ being there
    private static void look(ServerPlayer player) {
        var level = player.serverLevel();
        var pos = player.blockPosition();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        var site = chunk == null || !chunk.hasAnyStructureReferences() || player.isSpectator() ? null : Expeditions.siteAt(level, pos).orElse(null);
        var guest = GUESTS.get(player.getUUID());
        if (guest != null && (site == null || !site.key().equals(guest.site.key()))) {
            leave(player.getUUID());
            guest = null;
        }
        if (site == null) return;
        var records = ExpeditionRecords.get(level.getServer());
        var visit = records.visit(site.key(), player.getUUID());
        if (guest == null) {
            guest = new Guest(site, player);
            GUESTS.put(player.getUUID(), guest);
            welcome(player, site, visit, records);
        }
        if (guest.looks++ % 4 == 0) guest.sparkling = tend(level, player, site, visit, records);
        for (var at : guest.sparkling) sparkle(level, player, at);
        guest.idle += LOOK_EVERY;
        hint(player, guest, visit);
        if (guest.finale && player.containerMenu == player.inventoryMenu) {
            guest.finale = false;
            finale(player, site, visit);
        }
        draw(guest, visit);
    }

    private static void leave(UUID player) {
        var guest = GUESTS.remove(player);
        if (guest != null) guest.tracker.removeAllPlayers();
    }

    private static void welcome(ServerPlayer player, Site site, ExpeditionRecords.Visit visit, ExpeditionRecords records) {
        var expedition = site.expedition();
        if (!visit.welcomed) {
            visit.welcomed = true;
            records.setDirty();
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 80, 20));
            player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(expedition.current(visit.progress).map(Expedition.Step::task).orElse("")).withStyle(ChatFormatting.WHITE)));
            player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(expedition.name()).withStyle(ChatFormatting.LIGHT_PURPLE)));
            say(player, site, expedition.goal());
            knownFor(player, expedition);
            sound(player, SoundEvents.UI_TOAST_IN, 1.0f, 0.8f);
        } else {
            say(player, site, expedition.current(visit.progress).map(step -> "You left off here: " + step.task() + ".").orElse(expedition.secretsLine(visit.progress) + "."));
        }
    }

    private static void draw(Guest guest, ExpeditionRecords.Visit visit) {
        var expedition = guest.site.expedition();
        guest.tracker.setName(Component.literal(expedition.tracker(visit.progress)));
        guest.tracker.setProgress(expedition.share(visit.progress));
        guest.tracker.setColor(expedition.complete(visit.progress) ? BossEvent.BossBarColor.GREEN : BossEvent.BossBarColor.PURPLE);
    }

    private static void hint(ServerPlayer player, Guest guest, ExpeditionRecords.Visit visit) {
        var step = guest.site.expedition().current(visit.progress);
        if (step.isEmpty()) return;
        var hints = step.get().hints();
        if (Expedition.hintsDue(guest.idle, hints.size()) <= guest.hints) return;
        player.sendSystemMessage(Component.literal("[Hint] ").withStyle(ChatFormatting.YELLOW).append(Component.literal(hints.get(guest.hints++)).withStyle(ChatFormatting.WHITE)));
        sound(player, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.6f, 1.4f);
    }

    /**
     * Looks after the working blocks near a player: remembers each one it sees, puts back any that something has destroyed (a bed, a ghast, a creative hand),
     * and returns those this player has a use for now. Hidden chests are looked after too, but never returned.
     */
    private static List<BlockPos> tend(ServerLevel level, ServerPlayer player, Site site, ExpeditionRecords.Visit visit, ExpeditionRecords records) {
        var known = records.fixtures(site.key());
        var here = player.chunkPosition();
        for (int cx = here.x - CHUNKS_AROUND; cx <= here.x + CHUNKS_AROUND; cx++) {
            for (int cz = here.z - CHUNKS_AROUND; cz <= here.z + CHUNKS_AROUND; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var block : chunk.getBlockEntities().values()) {
                    if (known.containsKey(block.getBlockPos().asLong()) || Expeditions.thingOf(block).isEmpty()) continue;
                    if (!Expeditions.siteAt(level, block.getBlockPos()).equals(java.util.Optional.of(site))) continue;
                    var table = ((RandomizableContainerBlockEntity) block).getLootTable().location().toString();
                    known.put(block.getBlockPos().asLong(), new ExpeditionRecords.Fixture(block.getBlockPos().immutable(), NbtUtils.writeBlockState(block.getBlockState()), table));
                    records.setDirty();
                }
            }
        }
        var wanted = new ArrayList<BlockPos>();
        for (var fixture : known.values()) {
            if (!level.isLoaded(fixture.pos())) continue;
            if (Expeditions.thingOf(level.getBlockEntity(fixture.pos())).isEmpty()) restore(level, fixture);
            var thing = Expeditions.thing(ResourceLocation.parse(fixture.table()));
            if (thing.isPresent() && wants(site, visit, thing.get()) && fixture.pos().closerToCenterThan(player.position(), 48)) wanted.add(fixture.pos());
        }
        return wanted;
    }

    private static void restore(ServerLevel level, ExpeditionRecords.Fixture fixture) {
        var state = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), fixture.state());
        level.setBlock(fixture.pos(), state, 3);
        if (level.getBlockEntity(fixture.pos()) instanceof RandomizableContainerBlockEntity container) {
            container.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(fixture.table())));
            container.setChanged();
        }
        LOG.info("Put back {} at {}", fixture.table(), fixture.pos().toShortString());
    }

    /** Whether using this block would bring the player further now. */
    private static boolean wants(Site site, ExpeditionRecords.Visit visit, Thing thing) {
        if (thing.id().equals("briefing")) return visit.progress.marks().isEmpty();       // until the first thing is done
        var mark = thing.mark();
        if (mark.isEmpty()) return false;
        var step = site.expedition().step(mark.get()[0]);
        return !site.expedition().finished(step, visit.progress) && !visit.progress.of(step.id()).contains(mark.get()[1])
                && site.expedition().missing(step, visit.progress).isEmpty();
    }

    private static void sparkle(ServerLevel level, ServerPlayer player, BlockPos at) {
        level.sendParticles(player, ParticleTypes.END_ROD, true, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, 2, 0.25, 0.3, 0.25, 0.01);
    }

    // ------------------------------------------------------------------ doing things
    private static void use(ServerPlayer player, ServerLevel level, BlockPos pos, Thing thing) {
        var site = Expeditions.siteAt(level, pos).orElse(null);
        if (site == null || site.expedition() != thing.expedition()) {
            tell(player, "It is dead. Nothing powers it here.", ChatFormatting.GRAY);
            return;
        }
        var visit = ExpeditionRecords.get(level.getServer()).visit(site.key(), player.getUUID());
        if (thing.id().equals("briefing")) {
            brief(player, site, visit);
            return;
        }
        var mark = thing.mark().orElse(null);
        if (mark == null || busy(player)) return;
        switch (mark[0]) {
            case MeridianGate.GENERATORS -> {
                if (visit.progress.of(mark[0]).contains(mark[1])) tell(player, "This generator is already running.", ChatFormatting.GRAY);
                else if (!visit.beaten.contains(mark[1])) {
                    GarrisonRuntime.ensurePost(level, site.key(), mark[1]);
                    refuse(player, "Locked. Beat the technician who guards this generator first.");
                }
                else if (report(player, site, mark[0], mark[1])) sound(player, SoundEvents.BEACON_ACTIVATE, 1.0f, 0.8f);
            }
            case MeridianGate.SYMBOLS -> {
                int place = Integer.parseInt(mark[1]);
                var symbol = MeridianGate.code(site.key(), player.getUUID()).get(place - 1);
                say(player, site, "Survey post: dial " + place + " is the " + symbol.title() + ".");
                if (report(player, site, mark[0], mark[1])) sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 1.2f);
            }
            case MeridianGate.LOCK -> {
                var step = site.expedition().step(mark[0]);
                var missing = site.expedition().missing(step, visit.progress);
                if (site.expedition().finished(step, visit.progress)) {
                    if (!visit.beaten.contains(MeridianGate.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), MeridianGate.LEAD);
                    tell(player, "The gate is set.", ChatFormatting.GRAY);
                }
                else if (missing.isPresent()) refuse(player, "No power. " + progressOf(site, visit, missing.get()) + ".");
                else GateConsoleMenu.open(player, level, pos, site, visit);
            }
            default -> { }
        }
    }

    private static String progressOf(Site site, ExpeditionRecords.Visit visit, Expedition.Step step) {
        return step.task() + (step.marks().size() == 1 ? "" : " " + visit.progress.of(step.id()).size() + "/" + step.marks().size());
    }

    /** The briefing post by the entrance: the goal, the step, and the first hint for anyone who asks. */
    private static void brief(ServerPlayer player, Site site, ExpeditionRecords.Visit visit) {
        var expedition = site.expedition();
        say(player, site, expedition.goal());
        var step = expedition.current(visit.progress);
        if (step.isPresent()) {
            player.sendSystemMessage(Component.literal(" Now: " + progressOf(site, visit, step.get())).withStyle(ChatFormatting.WHITE));
            player.sendSystemMessage(Component.literal(" " + step.get().hints().getFirst()).withStyle(ChatFormatting.GRAY));
        }
        knownFor(player, expedition);
        player.sendSystemMessage(Component.literal(" " + expedition.secretsLine(visit.progress)).withStyle(ChatFormatting.GRAY));
        sound(player, SoundEvents.BOOK_PAGE_TURN, 1.0f, 1.0f);
    }

    private static void finale(ServerPlayer player, Site site, ExpeditionRecords.Visit visit) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(site.expedition().secretsLine(visit.progress)).withStyle(ChatFormatting.GRAY)));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal("Expedition complete").withStyle(ChatFormatting.GREEN)));
    }

    /** A battle can be left open while its player walks on. Nothing here answers until it is over, or nobody would have to beat a guard. */
    private static boolean busy(ServerPlayer player) {
        if (com.cobblemon.mod.common.battles.BattleRegistry.getBattleByParticipatingPlayer(player) == null) return false;
        refuse(player, "Finish your battle first.");
        return true;
    }

    /** Reports a mark. True if it counted. Everything a player should hear about it is said here. */
    static boolean report(ServerPlayer player, Site site, String stepId, String mark) {
        var records = ExpeditionRecords.get(player.server);
        var visit = records.visit(site.key(), player.getUUID());
        var outcome = site.expedition().mark(visit.progress, stepId, mark);
        if (!outcome.counted()) return false;
        visit.progress = outcome.progress();
        records.setDirty();
        var guest = GUESTS.get(player.getUUID());
        if (guest != null) {
            guest.idle = 0;
            guest.hints = 0;
            guest.looks = 0;
            draw(guest, visit);
        }
        if (outcome.finished().isPresent()) {
            var next = site.expedition().current(visit.progress);
            say(player, site, outcome.finished().get().task() + ": done." + next.map(step -> " Next: " + step.task() + ".").orElse(""));
            sound(player, SoundEvents.PLAYER_LEVELUP, 0.7f, 1.2f);
        }
        if (outcome.complete()) {
            if (guest != null) guest.finale = true;
            else finale(player, site, visit);
            sound(player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
        }
        return true;
    }

    // ------------------------------------------------------------------ what the chests and the trainers ask
    /** Whether an expedition's chest opens to this player; it says why when it does not. Opening the vault finishes the expedition. */
    public static boolean chestOpens(ServerPlayer player, ServerLevel level, BlockPos pos, Thing thing) {
        var site = Expeditions.siteAt(level, pos).orElse(null);
        if (site == null || site.expedition() != thing.expedition() || busy(player)) return false;
        var records = ExpeditionRecords.get(level.getServer());
        var visit = records.visit(site.key(), player.getUUID());
        if (thing.secret().isPresent()) {
            var after = site.expedition().secret(visit.progress, thing.secret().get());
            if (after != visit.progress) {
                visit.progress = after;
                records.setDirty();
                say(player, site, "Hidden chest! " + site.expedition().secretsLine(after) + ".");
                sound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0f, 1.0f);
            }
            return true;
        }
        if (thing.mark().isEmpty()) return true;                 // a chest on the way
        var step = site.expedition().step(MeridianGate.VAULT);
        var missing = site.expedition().missing(step, visit.progress);
        if (missing.isPresent()) {
            var now = site.expedition().current(visit.progress).orElse(missing.get());
            refuse(player, "The vault is sealed. " + progressOf(site, visit, now) + ".");
            return false;
        }
        report(player, site, MeridianGate.VAULT, MeridianGate.DONE);
        return true;
    }

    /** Whether this player's chest here was already filled once. It must be asked before a chest is rolled: nothing else remembers one that was emptied. */
    public static boolean wasFilled(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return Expeditions.siteAt(level, pos).map(site -> ExpeditionRecords.get(level.getServer()).visit(site.key(), player.getUUID()).opened.contains(pos.asLong())).orElse(true);
    }

    public static void filled(ServerPlayer player, ServerLevel level, BlockPos pos) {
        Expeditions.siteAt(level, pos).ifPresent(site -> {
            var records = ExpeditionRecords.get(level.getServer());
            if (records.visit(site.key(), player.getUUID()).opened.add(pos.asLong())) records.setDirty();
        });
    }

    /** Whether the trainer at {@code post} still wants to battle this player. The Director waits until the gate is set. */
    public static boolean wouldBattle(MinecraftServer server, String siteKey, UUID player, String post) {
        var visit = ExpeditionRecords.get(server).visit(siteKey, player);
        if (visit.beaten.contains(post)) return false;
        return !post.equals(MeridianGate.LEAD) || MeridianGate.EXPEDITION.finished(MeridianGate.EXPEDITION.step(MeridianGate.LOCK), visit.progress);
    }

    /** Whether this player has beaten the Director here: the guards leave them alone from then on. */
    public static boolean leadBeaten(MinecraftServer server, String siteKey, UUID player) {
        return ExpeditionRecords.get(server).visit(siteKey, player).beaten.contains(MeridianGate.LEAD);
    }

    /** Whether {@code post} is the Director, and this player has yet to set the gate. */
    public static boolean leadWaits(MinecraftServer server, String siteKey, UUID player, String post) {
        return post.equals(MeridianGate.LEAD)
                && !MeridianGate.EXPEDITION.finished(MeridianGate.EXPEDITION.step(MeridianGate.LOCK), ExpeditionRecords.get(server).visit(siteKey, player).progress);
    }

    /** A named trainer lost to this player, and it was a battle {@link #wouldBattle} asks for. */
    public static void beaten(ServerPlayer player, BlockPos home, String post) {
        var site = Expeditions.siteAt(player.serverLevel(), home).orElse(null);
        if (site == null) return;
        var records = ExpeditionRecords.get(player.server);
        if (!records.visit(site.key(), player.getUUID()).beaten.add(post)) return;
        records.setDirty();
        if (post.equals(MeridianGate.LEAD)) report(player, site, MeridianGate.LEAD, MeridianGate.DONE);
        else say(player, site, "The generator console is yours. Right-click it to start the generator.");
    }

    // ------------------------------------------------------------------ small things
    private static void knownFor(ServerPlayer player, Expedition expedition) {
        player.sendSystemMessage(Component.literal(" Known for: ").withStyle(ChatFormatting.GOLD).append(Component.literal(expedition.knownFor() + ".").withStyle(ChatFormatting.WHITE)));
    }

    static void say(ServerPlayer player, Site site, String text) {
        player.sendSystemMessage(Component.literal("[" + site.expedition().name() + "] ").withStyle(ChatFormatting.LIGHT_PURPLE).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void refuse(ServerPlayer player, String text) {
        tell(player, text, ChatFormatting.RED);
        sound(player, SoundEvents.IRON_DOOR_CLOSE, 0.7f, 0.8f);
    }

    private static void tell(ServerPlayer player, String text, ChatFormatting colour) {
        player.displayClientMessage(Component.literal(text).withStyle(colour), true);
    }

    static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.playNotifySound(sound, SoundSource.PLAYERS, volume, pitch);
    }

    // ------------------------------------------------------------------ for tests and admin tools
    static String describe(ServerPlayer player) {
        var site = Expeditions.siteAt(player.serverLevel(), player.blockPosition()).orElse(null);
        if (site == null) return "not at an expedition";
        var visit = ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID());
        var code = MeridianGate.code(site.key(), player.getUUID()).stream().map(Enum::name).toList();
        return site.key() + " | " + site.expedition().tracker(visit.progress) + " | " + site.expedition().secretsLine(visit.progress) + " | beaten " + visit.beaten + " | code " + code
                + " | tracker " + (GUESTS.containsKey(player.getUUID()) ? "shown" : "hidden");
    }

    /** Every working block and named trainer's post known at the player's site: "name x y z", one a line. */
    static String things(ServerPlayer player) {
        var site = Expeditions.siteAt(player.serverLevel(), player.blockPosition()).orElse(null);
        if (site == null) return "not at an expedition";
        var records = ExpeditionRecords.get(player.server);
        var lines = new ArrayList<String>();
        for (var fixture : records.fixtures(site.key()).values()) lines.add(at(fixture.table().substring(fixture.table().lastIndexOf('/') + 1), fixture.pos()));
        for (var post : List.of(MeridianGate.WEST, MeridianGate.EAST, MeridianGate.LEAD)) records.post(site.key(), post).ifPresent(pos -> lines.add(at("post_" + post, pos)));
        return String.join("\n", lines);
    }

    private static String at(String name, BlockPos pos) { return name + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ(); }

    static boolean forget(ServerPlayer player) {
        var site = Expeditions.siteAt(player.serverLevel(), player.blockPosition()).orElse(null);
        if (site == null) return false;
        ExpeditionRecords.get(player.server).forget(site.key(), player.getUUID());
        leave(player.getUUID());
        return true;
    }

    /** Lets a player's idle clock run ahead, to see the hints without waiting for them. */
    static boolean idle(ServerPlayer player, int ticks) {
        var guest = GUESTS.get(player.getUUID());
        if (guest != null) guest.idle += ticks;
        return guest != null;
    }
}
