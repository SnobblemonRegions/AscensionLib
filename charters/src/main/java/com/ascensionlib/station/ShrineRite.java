package com.ascensionlib.station;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.wallet.ItemModelOverrides;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.WagerAltar;
import com.cobbleascend.domain.v1.WishingHour;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The wish at the Jirachi Wishing Shrine, made in the world instead of on a page. Three offering stones stand at the pool's edge. The first right-click
 * on a stone shows its cost, every prize group and its odds; a second click makes the wish. The stake and the roll are the Altar's own single store
 * transaction ({@link AltarWeb#commit}); what follows only shows the result: a wish tag flies out, the crystals light, three tags turn, and Jirachi
 * answers. Prizes are handed over when the tags stop. A player who leaves before then gets them at the next login, like any undelivered prize.
 *
 * <p>One wish is shown at a time at each shrine, and everyone there sees it. The show's entities are temporary: they are tagged, and any one that is
 * loaded without a running show (after a crash) is removed.
 */
final class ShrineRite {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/WishingShrine");
    private static final String STONE_TAG = "ascensionlib_offering", STONE_AT = "ascensionlib_offering_at.", STONE_PART = "ascensionlib_offering_part.";
    private static final String SHOW_TAG = "ascensionlib_rite";
    /**
     * A second click confirms only after this long, so a double click cannot spend, and only within the window. Real time, not ticks: after a lag spike
     * the server runs ticks back to back, and twenty of them can pass between the two halves of a double click.
     */
    private static final long CONFIRM_AFTER = 1_000_000_000L, CONFIRM_WITHIN = 15_000_000_000L;       // nanoseconds
    private static final int PAPER = 0xFFF3EEE2;

    private record Pending(BlockPos stone, long asked, long revision) {}

    private record Due(long tick, UUID player, String name, String line, boolean jackpot, boolean woke, List<String> prizes) {}

    /** A running show: what happens at which tick after {@code from}, and the temporary entities it made. */
    private static final class Show {
        final long from;
        final ServerLevel level;
        final TreeMap<Integer, List<Runnable>> steps = new TreeMap<>();
        final List<Entity> entities = new ArrayList<>();
        int end;

        Show(long from, ServerLevel level) {
            this.from = from;
            this.level = level;
        }

        void at(int tick, Runnable step) { steps.computeIfAbsent(tick, t -> new ArrayList<>()).add(step); }
    }

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<String, Show> SHOWS = new LinkedHashMap<>();
    private static final List<Due> DUE = new ArrayList<>();
    private static final Set<UUID> LIVE = new HashSet<>();
    /** The shrines whose wish just woke Jirachi: the waking show follows the wish's show. */
    private static final Set<String> WAKING = new HashSet<>();
    private static long tick;
    /** Who is reading the meter over their hotbar: which line, and since when. It is shown for {@link RiteScript#BAR_TICKS}, then left to fade. */
    private record Bar(int kind, long since) {}

    private static final Map<UUID, Bar> BAR = new HashMap<>();
    /** Today's waking meter, read at most once a second, and when. Null where progression is not running. */
    private static WishingHour.State meter;
    private static long meterAt = -1000;

    private ShrineRite() {}

    static void register() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
            var found = find(level, hit.getBlockPos());
            if (found == null) return InteractionResult.PASS;
            if (player.isSpectator()) return InteractionResult.FAIL;
            if (hand == InteractionHand.MAIN_HAND && RateLimit.allow(serverPlayer.getUUID(), "shrine.stone", 4, 2)) click(serverPlayer, found.shrine(), found.stone());
            return InteractionResult.SUCCESS;
        });
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {      // a creative break takes the whole shrine's stones out of use
            if (!(world instanceof ServerLevel level)) return;
            var found = find(level, pos);
            if (found != null) forget(level, found.shrine());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PENDING.remove(handler.getPlayer().getUUID()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (!awake() || ShrineSites.of(server).all().isEmpty()) return;
            handler.getPlayer().sendSystemMessage(Component.literal("[Wishing Shrine] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("Jirachi is awake (" + minutesLeft() + " min left): bright and great wishes are twice as likely.").withStyle(ChatFormatting.YELLOW)));
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (!(entity instanceof Display)) return;
            if (entity.getTags().contains(SHOW_TAG) && !LIVE.contains(entity.getUUID())) level.getServer().execute(entity::discard);
            // a shrine built into chunks still reading their entities cannot clear its old stones: their parts turn up beside the new ones
            if (entity.getTags().contains(STONE_TAG)) level.getServer().execute(() -> {
                if (!entity.isRemoved() && !level.getEntitiesOfClass(Display.class, entity.getBoundingBox().inflate(1),
                        other -> other != entity && other.getTags().equals(entity.getTags())).isEmpty()) entity.discard();
            });
        });
        ServerTickEvents.END_SERVER_TICK.register(ShrineRite::onTick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            SHOWS.values().forEach(ShrineRite::clean);
            SHOWS.clear();
            DUE.clear();                                                          // still recorded as undelivered: handed over at login
            PENDING.clear();
            WAKING.clear();
            BAR.clear();
            meter = null;
            meterAt = -1000;
            ShrineMotes.stop();
        });
    }

    private record Found(ShrineSites.Shrine shrine, ShrineSites.Stone stone) {}

    private static Found find(ServerLevel level, BlockPos pos) {
        for (var shrine : ShrineSites.of(level.getServer()).all()) {
            if (!shrine.dimension().equals(level.dimension())) continue;
            var stone = shrine.stoneAt(pos);
            if (stone != null) return new Found(shrine, stone);
        }
        return null;
    }

    /** Test seam: a click on the nearest stone of this tier within reach. */
    static boolean clickNearest(ServerPlayer player, WagerAltar.Tier tier) {
        for (var shrine : ShrineSites.of(player.getServer()).all()) {
            if (!shrine.dimension().equals(player.level().dimension())) continue;
            for (var stone : shrine.stones())
                if (stone.tier() == tier && player.blockPosition().closerThan(stone.pos(), Stations.REACH)) {
                    click(player, shrine, stone);
                    return true;
                }
        }
        return false;
    }

    /**
     * Test seam: the show for a made-up result of this class, at the nearest shrine within reach. Nothing is staked or given: the store never hears of
     * it, so there is nothing to deliver.
     */
    static boolean preview(ServerPlayer player, WagerAltar.PrizeClass wanted) {
        for (var shrine : ShrineSites.of(player.getServer()).all()) {
            if (!shrine.dimension().equals(player.level().dimension()) || SHOWS.containsKey(shrine.key())) continue;
            for (var stone : shrine.stones()) {
                if (!player.blockPosition().closerThan(stone.pos(), Stations.REACH)) continue;
                for (int i = 0; i < 100_000; i++) {
                    var outcome = WagerAltar.roll("preview-" + i, player.getUUID(), stone.tier(), false);
                    if (outcome.prizeClass() != wanted) continue;
                    var prizes = new ArrayList<String>();
                    for (var prize : outcome.prizes()) prizes.add(AltarWeb.describe(prize));
                    perform(player, shrine, stone, new AltarWeb.Committed(null, outcome, List.copyOf(prizes)), false);
                    return true;
                }
            }
        }
        return false;
    }

    /** Test seam: Jirachi's waking show at the nearest shrine within reach. Nothing is charged or announced. */
    static boolean previewWaking(ServerPlayer player) {
        for (var shrine : ShrineSites.of(player.getServer()).all()) {
            if (!shrine.dimension().equals(player.level().dimension()) || SHOWS.containsKey(shrine.key())) continue;
            if (!player.blockPosition().closerThan(shrine.stage(), 48)) continue;
            awaken(player.getServer(), shrine.key());
            return true;
        }
        return false;
    }

    // ---- building ------------------------------------------------------------------------------------------------------------------------------

    static void place(ServerLevel level, ShrineSites.Shrine shrine) {
        for (var stone : shrine.stones()) level.setBlock(stone.pos(), Blocks.BARRIER.defaultBlockState(), 3);
        ShrineSites.of(level.getServer()).add(shrine);
        for (var stone : shrine.stones()) dress(level, shrine, stone);
    }

    /** Removes the shrines with a stone inside the box (a landmark being built over itself). */
    static int clear(ServerLevel level, BoundingBox box) {
        int n = 0;
        for (var shrine : ShrineSites.of(level.getServer()).all())
            if (shrine.dimension().equals(level.dimension()) && shrine.stones().stream().anyMatch(s -> box.isInside(s.pos()))) {
                forget(level, shrine);
                n++;
            }
        return n;
    }

    private static void forget(ServerLevel level, ShrineSites.Shrine shrine) {
        for (var stone : shrine.stones()) {
            stoneParts(level, stone.pos()).forEach(Entity::discard);
            if (level.getBlockState(stone.pos()).is(Blocks.BARRIER)) level.setBlock(stone.pos(), Blocks.AIR.defaultBlockState(), 3);
        }
        var show = SHOWS.remove(shrine.key());
        if (show != null) clean(show);
        ShrineSites.of(level.getServer()).remove(shrine);
    }

    // ---- the stones ----------------------------------------------------------------------------------------------------------------------------

    private static List<Display> stoneParts(ServerLevel level, BlockPos pos) {
        String at = STONE_AT + pos.asLong();
        return level.getEntitiesOfClass(Display.class, new AABB(pos).inflate(2), e -> e.getTags().contains(at));
    }

    private static int tierColour(WagerAltar.Tier tier) {
        return switch (tier) {
            case BRONZE -> 0xD9925A;
            case SILVER -> 0xD3DEE8;
            case GOLD -> 0xF2C14E;
        };
    }

    private static String capBlock(WagerAltar.Tier tier) {
        return switch (tier) {
            case BRONZE -> "minecraft:waxed_copper_block";
            case SILVER -> "minecraft:iron_block";
            case GOLD -> "minecraft:gold_block";
        };
    }

    private static String cost(WagerAltar.Tier tier) {
        var parts = new ArrayList<String>();
        for (var entry : tier.stake().entrySet())
            parts.add(String.format(Locale.ROOT, "%,d ", entry.getValue()) + AltarWeb.materialName(entry.getKey(), entry.getValue()));
        return String.join(" + ", parts);
    }

    private static String title(WagerAltar.Tier tier) {
        String id = tier.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(id.charAt(0)) + id.substring(1) + " offering";
    }

    /** Makes any missing part of a stone (parts are saved with the world; this heals a {@code /kill}). */
    private static void dress(ServerLevel level, ShrineSites.Shrine shrine, ShrineSites.Stone stone) {
        var have = new HashSet<String>();
        for (var e : stoneParts(level, stone.pos()))
            for (var t : e.getTags()) if (t.startsWith(STONE_PART) && !have.add(t.substring(STONE_PART.length()))) e.discard();
        var pos = stone.pos();
        if (!have.contains("foot")) stoneBlock(level, pos, "foot", "minecraft:chiseled_tuff_bricks", -0.42f, 0f, -0.42f, 0.84f, 0.22f, 0.84f);
        if (!have.contains("shaft")) stoneBlock(level, pos, "shaft", "minecraft:mossy_stone_bricks", -0.30f, 0.22f, -0.30f, 0.60f, 0.48f, 0.60f);
        if (!have.contains("top")) stoneBlock(level, pos, "top", "minecraft:chiseled_tuff_bricks", -0.40f, 0.70f, -0.40f, 0.80f, 0.14f, 0.80f);
        if (!have.contains("cap")) stoneBlock(level, pos, "cap", capBlock(stone.tier()), -0.22f, 0.84f, -0.22f, 0.44f, 0.08f, 0.44f);
        if (!have.contains("label")) {
            var label = Component.literal(title(stone.tier())).withStyle(Style.EMPTY.withBold(true).withColor(TextColor.fromRgb(tierColour(stone.tier()))))
                    // one material to a line: the stones are three blocks apart, and a longer line runs into the next stone's
                    .append(Component.literal("\n" + cost(stone.tier()).replace(" + ", "\n")).withStyle(Style.EMPTY.withBold(false).withColor(ChatFormatting.WHITE)));
            // low, under the tags of a wish
            var tag = entityTag(pos.getX() + 0.5, pos.getY() + 0.98, pos.getZ() + 0.5, STONE_TAG, STONE_AT + pos.asLong(), STONE_PART + "label");
            tag.putString("text", Component.Serializer.toJson(label, level.registryAccess()));
            tag.putString("billboard", "center");
            tag.putInt("background", 0x66000000);
            tag.putInt("line_width", 220);
            tag.put("transformation", transformation(0, 0, 0, 0.65f, 0.65f, 0.65f));
            add(level, EntityType.TEXT_DISPLAY, tag);
        }
    }

    private static void stoneBlock(ServerLevel level, BlockPos pos, String part, String block, float x, float y, float z, float sx, float sy, float sz) {
        var tag = entityTag(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, STONE_TAG, STONE_AT + pos.asLong(), STONE_PART + part);
        var state = new CompoundTag();
        state.putString("Name", block);
        tag.put("block_state", state);
        tag.put("transformation", transformation(x, y, z, sx, sy, sz));
        add(level, EntityType.BLOCK_DISPLAY, tag);
    }

    // ---- making a wish -------------------------------------------------------------------------------------------------------------------------

    private static void click(ServerPlayer player, ShrineSites.Shrine shrine, ShrineSites.Stone stone) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) {
            say(player, Component.literal("Ascension progression is not running.").withStyle(ChatFormatting.RED));
            return;
        }
        var pending = PENDING.get(player.getUUID());
        long waited = pending == null ? 0 : System.nanoTime() - pending.asked();
        boolean asked = pending != null && pending.stone().equals(stone.pos()) && waited <= CONFIRM_WITHIN;
        if (!asked) {
            explain(player, stone, store.wallet(player.getUUID()));
            return;
        }
        if (waited < CONFIRM_AFTER) return;                      // too soon after the first click to be meant
        if (SHOWS.containsKey(shrine.key())) {
            say(player, Component.literal("Jirachi is still hearing a wish. Wait for the tags to settle.").withStyle(ChatFormatting.YELLOW));
            return;
        }
        PENDING.remove(player.getUUID());
        AltarWeb.Committed committed;
        boolean awake = awakeFresh();
        try {
            committed = AltarWeb.commit(player, stone.tier(), pending.revision(), awake);
        } catch (RuntimeException failure) {
            LOG.error("A wish for {} failed", player.getGameProfile().getName(), failure);
            say(player, Component.literal("The stars flickered. Nothing was offered; try again.").withStyle(ChatFormatting.RED));
            return;
        }
        if (committed.refusal() != null) {
            say(player, Component.literal(committed.refusal()).withStyle(ChatFormatting.RED));
            return;
        }
        boolean woke = false;
        try {                                                     // the wish charges Jirachi's meter; a failure here must not touch the wish itself
            var update = store.chargeWishingHour(player.getUUID(), stone.tier());
            meter = update.state();
            meterAt = tick;
            woke = update.woke();
        } catch (RuntimeException failure) {
            LOG.error("Charging Jirachi's meter for {} failed", player.getGameProfile().getName(), failure);
        }
        try {
            perform(player, shrine, stone, committed, woke);
        } catch (RuntimeException failure) {                    // the wish is paid and its prizes are booked: only the show is lost
            WAKING.remove(shrine.key());
            LOG.error("The show for {}'s wish could not be drawn; the prizes still arrive", player.getGameProfile().getName(), failure);
            var broken = SHOWS.remove(shrine.key());
            if (broken != null) clean(broken);
        }
    }

    /** The first click: what this stone costs, what it can grant, and the odds of each. Nothing is spent. */
    private static void explain(ServerPlayer player, ShrineSites.Stone stone, com.cobbleascend.domain.v1.MaterialWallet wallet) {
        var tier = stone.tier();
        boolean cd = CobbleDollarsBridge.available();
        var held = new ArrayList<String>();
        var missing = new ArrayList<String>();
        for (var entry : tier.stake().entrySet()) {
            long have = wallet.balance(entry.getKey());
            held.add(String.format(Locale.ROOT, "%,d ", have) + AltarWeb.materialName(entry.getKey(), have));
            if (have < entry.getValue())
                missing.add(String.format(Locale.ROOT, "%,d ", entry.getValue() - have) + AltarWeb.materialName(entry.getKey(), entry.getValue() - have));
        }
        say(player, Component.literal(title(tier) + ": " + cost(tier)).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(tierColour(tier))).withBold(true)));
        say(player, Component.literal("You hold " + String.join(" and ", held) + ".").withStyle(ChatFormatting.GRAY));
        boolean awake = awakeFresh();
        odds(player, tier, WagerAltar.PrizeClass.JACKPOT, "★ Great wish", WagerAltar.jackpotPermille(awake), cd, ChatFormatting.GOLD);
        odds(player, tier, WagerAltar.PrizeClass.BIG, "☄ Bright wish", WagerAltar.bigPermille(awake), cd, ChatFormatting.AQUA);
        odds(player, tier, WagerAltar.PrizeClass.SMALL, "☾ Small wish", WagerAltar.SMALL_PERMILLE, cd, ChatFormatting.BLUE);
        int none = 1000 - WagerAltar.jackpotPermille(awake) - WagerAltar.bigPermille(awake) - WagerAltar.SMALL_PERMILLE;
        say(player, Component.literal("No wish " + percent(none) + ": the stars keep your offering.").withStyle(ChatFormatting.DARK_GRAY));
        say(player, meterLine());
        if (!missing.isEmpty()) {
            PENDING.remove(player.getUUID());
            say(player, Component.literal("You need " + String.join(" and ", missing) + " more.").withStyle(ChatFormatting.RED));
            return;
        }
        PENDING.put(player.getUUID(), new Pending(stone.pos(), System.nanoTime(), wallet.revision()));
        say(player, Component.literal("Right-click the stone again to make your wish.").withStyle(ChatFormatting.WHITE));
    }

    private static void odds(ServerPlayer player, WagerAltar.Tier tier, WagerAltar.PrizeClass prize, String name, int permille, boolean cd, ChatFormatting colour) {
        MutableComponent line = Component.literal(name + " " + percent(permille) + ": ").withStyle(colour);
        say(player, line.append(Component.literal(String.join(", or ", WagerAltar.preview(tier, prize, cd))).withStyle(ChatFormatting.GRAY)));
    }

    private static String percent(int permille) {
        return (permille % 10 == 0 ? Integer.toString(permille / 10) : String.format(Locale.ROOT, "%.1f", permille / 10.0)) + "%";
    }

    private static void say(ServerPlayer player, Component line) { player.sendSystemMessage(line); }

    // ---- the show ------------------------------------------------------------------------------------------------------------------------------

    private static void perform(ServerPlayer player, ShrineSites.Shrine shrine, ShrineSites.Stone stone, AltarWeb.Committed committed, boolean woke) {
        var level = player.serverLevel();
        var outcome = committed.outcome();
        var prize = outcome.prizeClass();
        int[] tags = RiteScript.tags(prize, new Random(level.getRandom().nextLong()));
        var show = new Show(tick, level);
        show.end = RiteScript.endAt(tags);
        SHOWS.put(shrine.key(), show);

        // the answer is booked before anything is drawn: the wish is already paid for, so if the show cannot be drawn the prizes still arrive on time
        int reveal = RiteScript.revealAt(tags);
        String name = player.getGameProfile().getName();
        String banter = RiteScript.BANTER.get(level.getRandom().nextInt(RiteScript.BANTER.size()));
        String line = switch (prize) {
            case NOTHING -> "Jirachi keeps your offering and giggles: \"" + banter + "\"";
            case SMALL -> "A small wish. You receive " + String.join(", ", committed.prizes()) + ".";
            case BIG -> "A bright wish! You receive " + String.join(", ", committed.prizes()) + ".";
            case JACKPOT -> "A great wish!! You receive " + String.join(", ", committed.prizes()) + ".";
        };
        DUE.add(new Due(tick + reveal, player.getUUID(), name, line, prize == WagerAltar.PrizeClass.JACKPOT, woke, committed.prizes()));
        if (woke) WAKING.add(shrine.key());

        Vec3 stage = Vec3.atBottomCenterOf(shrine.stage());
        Vec3 from = Vec3.atBottomCenterOf(stone.pos()).add(0, 1.2, 0);
        // the viewer's right, as the stones face: tags read left to right
        Vec3 right = switch (Math.floorMod(Math.round(shrine.yaw() / 90f), 4)) {
            case 1 -> new Vec3(0, 0, 1);
            case 2 -> new Vec3(-1, 0, 0);
            case 3 -> new Vec3(0, 0, -1);
            default -> new Vec3(1, 0, 0);
        };

        // the offering: the wish tag leaves the stone and flies over the pool
        sound(level, from, SoundEvents.AMETHYST_BLOCK_PLACE, 1f, 1.2f);
        var wish = item(show, from, "minecraft:paper", 0, 0.7f);
        show.at(2, () -> move(wish, stage.add(0, 3.2, 0).subtract(from), 0.7f, 40));
        show.at(46, wish::discard);

        // the crystals light, one after another
        var lamps = new ArrayList<Entity>();
        for (int i = 0; i < shrine.lights().size(); i++) {
            var at = Vec3.atBottomCenterOf(shrine.lights().get(i)).add(0, 1.3, 0);
            float pitch = 0.7f + 0.13f * i;
            show.at(RiteScript.LIGHT_FROM + RiteScript.LIGHT_GAP * i, () -> {
                lamps.add(item(show, at, "minecraft:nether_star", 0, 1.1f));
                level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 14, 0.25, 0.25, 0.25, 0.03);
                sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 2f, pitch);
            });
        }

        // the three tags: on a cord in Jirachi's hands, or as plain signs over the pool where no statue can hold them
        var statue = LandmarkProps.statue(level, shrine.stage());
        if (statue != null) {
            LandmarkProps.still(level, statue, show.end);           // it comes down from its float before the cord appears
            hung(show, statue, tags, prize);
        } else signs(show, stage, right, tags);

        // the answer
        show.at(reveal, () -> LandmarkProps.cheer(level, shrine.stage()));       // Jirachi smiles at a wish, whatever it brought
        if (statue != null) show.at(show.end - 1, () -> LandmarkProps.rest(level, statue));
        // prizes come up in front of the tags, low enough to leave the symbols showing
        Vec3 prizes = statue == null ? stage.add(0, 3.0, 0.8) : byStatue(statue, 0, 0.45, WishCord.forward() + 1.3);
        if (prize == WagerAltar.PrizeClass.NOTHING) {
            laugh(show, statue, stage, reveal, banter);
            show.at(reveal, () -> sound(level, stage, SoundEvents.FIRE_EXTINGUISH, 0.7f, 1.3f));
            for (int i = 0; i < shrine.lights().size(); i++) {
                int n = i;
                show.at(reveal + 6 + 6 * i, () -> {
                    if (n < lamps.size()) lamps.get(n).discard();
                });
            }
        } else {
            show.at(reveal, () -> celebrate(show, reveal, stage, prizes, outcome, lamps));
            if (prize == WagerAltar.PrizeClass.JACKPOT) comet(show, Vec3.atBottomCenterOf(shrine.comet()), stage, reveal);
        }
        LOG.info("{} made a {} wish at the shrine: {} {} (tags {}{}{})", name, stone.tier(), prize.name().toLowerCase(Locale.ROOT), committed.prizes(),
                RiteScript.SYMBOLS[tags[0]], RiteScript.SYMBOLS[tags[1]], RiteScript.SYMBOLS[tags[2]]);
    }

    /** A lost wish: Jirachi giggles, hops with it and teases the player from a bubble over its head (over the pool where there is no statue). */
    private static void laugh(Show show, Display.ItemDisplay statue, Vec3 stage, int reveal, String banter) {
        var level = show.level;
        int from = reveal + RiteScript.LAUGH_AFTER;
        // 7.9 blocks over the statue's position clears the point of its star
        Vec3 at = statue == null ? stage.add(0, 4.6, 0) : byStatue(statue, 0, 7.9, 1.0);
        var bubble = new Display[1];
        show.at(from, () -> bubble[0] = speech(show, at, banter));
        show.at(from + 2, () -> move(bubble[0], Vec3.ZERO, 2.4f, 4));          // a tick later, so clients see it pop open
        for (int k = 0; k < 2 * RiteScript.HOPS; k++) {
            boolean up = k % 2 == 0;
            int n = k / 2;
            show.at(from + k * RiteScript.HOP_TICKS / 2, () -> {
                if (statue != null) LandmarkProps.hop(statue, up ? RiteScript.HOP : 0f, RiteScript.HOP_TICKS / 2);
                if (up && n % 2 == 0) sound(level, at, SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, 2f, 1.5f + 0.08f * n);
            });
        }
    }

    /** A speech bubble, still tiny. */
    private static Display speech(Show show, Vec3 at, String words) {
        var tag = entityTag(at.x, at.y, at.z, SHOW_TAG);
        var text = Component.literal(words).withStyle(Style.EMPTY.withBold(true).withColor(TextColor.fromRgb(0xFFE9A8)));
        tag.putString("text", Component.Serializer.toJson(text, show.level.registryAccess()));
        tag.putString("billboard", "center");
        tag.putInt("background", 0xD0201830);
        tag.putInt("line_width", 140);
        tag.put("transformation", transformation(0, 0, 0, 0.1f, 0.1f, 0.1f));
        tag.put("brightness", fullBright());
        return temporary(show, EntityType.TEXT_DISPLAY, tag);
    }

    /** The item that stands for a prize as it rises. */
    private record Icon(String item, int model) {}

    private static Icon icon(WagerAltar.Prize prize) {
        return switch (prize.kind()) {
            case MATERIAL -> {
                var spec = CurrencyItems.all().get(prize.material());
                yield spec == null ? new Icon("minecraft:amethyst_shard", 0) : new Icon(spec.baseItem(), spec.model());
            }
            case CAPTURE_TICKET -> {
                var spec = CurrencyItems.ticket(prize.floor());
                yield spec == null ? new Icon("minecraft:paper", 0) : new Icon(spec.baseItem(), spec.model());
            }
            case ITEM -> new Icon("cobblemon:" + prize.item(), 0);
            case COBBLEDOLLARS -> new Icon("minecraft:gold_nugget", 0);
        };
    }

    /** A win: each prize rises out of the pool to {@code to}, clear of the stones' labels, and the crystals burst. */
    private static void celebrate(Show show, int now, Vec3 stage, Vec3 to, WagerAltar.Outcome outcome, List<Entity> lamps) {
        var level = show.level;
        boolean small = outcome.prizeClass() == WagerAltar.PrizeClass.SMALL;
        sound(level, stage, small ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.PLAYER_LEVELUP, 2f, 1f);
        for (var lamp : lamps) level.sendParticles(ParticleTypes.END_ROD, lamp.getX(), lamp.getY(), lamp.getZ(), 30, 0.2, 0.2, 0.2, 0.12);
        level.sendParticles(ParticleTypes.FIREWORK, stage.x, stage.y + 1, stage.z, small ? 30 : 90, 1.6, 1.0, 0.6, 0.08);
        int n = outcome.prizes().size();
        for (int i = 0; i < n; i++) {
            var icon = icon(outcome.prizes().get(i));
            var end = to.add((i - (n - 1) / 2.0) * 1.3, 0, 0);
            var rising = item(show, new Vec3(end.x, stage.y - 1.4, end.z), icon.item(), icon.model(), 1.0f);
            show.at(now + 2, () -> move(rising, new Vec3(0, end.y - (stage.y - 1.4), 0), 0.9f, 34));       // a tick later, so clients see it glide
        }
    }

    /** The three tags as signs of paper standing over the pool: what a server without the resource pack shows. */
    private static void signs(Show show, Vec3 stage, Vec3 right, int[] tags) {
        var level = show.level;
        var papers = new Display[3];
        show.at(RiteScript.TAGS_APPEAR, () -> {
            for (int i = 0; i < 3; i++) papers[i] = paper(show, stage.add(right.scale((i - 1) * 1.7)));
        });
        for (int i = 0; i < 3; i++) {
            int n = i;
            int at = RiteScript.turnAt(tags, i);
            show.at(at - 4, () -> turnAway(papers[n]));
            show.at(at, () -> {
                turnBack(level, papers[n], tags[n]);
                turnSound(level, papers[n].position(), n);
            });
        }
    }

    private static void turnSound(ServerLevel level, Vec3 at, int n) {
        sound(level, at, SoundEvents.BOOK_PAGE_TURN, 2f, 0.9f + 0.1f * n);
        sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 1f + 0.2f * n);
    }

    /** A point by the statue: {@code x} to the viewer's right, {@code y} up and {@code z} out from where it stands. */
    private static Vec3 byStatue(Entity statue, double x, double y, double z) {
        double[] turned = WishCord.turned(x, z, statue.getYRot());
        return statue.position().add(turned[0], y, turned[1]);
    }

    /**
     * Jirachi opens its eyes and holds out a cord with the three wish tags on it. They flip over and over, stop one by one on what was drawn, swing, and
     * the ones of a great, bright or small wish hop.
     */
    private static void hung(Show show, Display.ItemDisplay statue, int[] tags, WagerAltar.PrizeClass prize) {
        var level = show.level;
        float yaw = statue.getYRot();
        var cards = new Display[3];
        show.at(RiteScript.TAGS_APPEAR, () -> {
            LandmarkProps.present(level, statue, show.end + LandmarkProps.HAPPY_TICKS);
            cord(show, statue);
            for (int i = 0; i < 3; i++) {
                double x = WishCord.TAGS[i];
                cards[i] = card(show, byStatue(statue, x, WishCord.height(x), WishCord.forward() + 0.06), yaw, tagModel(i, RiteScript.BLANK));
            }
            sound(level, statue.position().add(0, 2, 0), SoundEvents.AMETHYST_BLOCK_RESONATE, 2f, 1.2f);
        });
        // a tick later, so clients see them unfurl
        for (int i = 0; i < 3; i++) {
            int n = i;
            show.at(RiteScript.TAGS_APPEAR + 2, () -> turn(cards[n], 0, 0, WishCord.TAG_SCALE, 4));
            var spins = RiteScript.spins(tags, i);
            for (int k = 0; k < spins.size(); k++) {
                int face = RiteScript.spinFace(i, k);
                flip(show, cards, i, spins.get(k), face, 2);
                show.at(spins.get(k) + 2, () -> sound(level, cards[n].position(), SoundEvents.BOOK_PAGE_TURN, 0.5f, 1.4f));
            }
            int at = RiteScript.turnAt(tags, i);
            flip(show, cards, i, at - 4, tags[i], 4);
            show.at(at, () -> turnSound(level, cards[n].position(), n));
            // it has landed: a swing that dies down
            show.at(at + 5, () -> turn(cards[n], 0, 8, WishCord.TAG_SCALE, 3));
            show.at(at + 9, () -> turn(cards[n], 0, -5, WishCord.TAG_SCALE, 4));
            show.at(at + 14, () -> turn(cards[n], 0, 0, WishCord.TAG_SCALE, 4));
        }
        if (prize != WagerAltar.PrizeClass.NOTHING) {
            int reveal = RiteScript.revealAt(tags);
            for (int i = 0; i < 3; i++) {
                int n = i;
                show.at(reveal + 5, () -> turn(cards[n], 0, 0, WishCord.TAG_SCALE * 1.14f, 4));
                show.at(reveal + 10, () -> turn(cards[n], 0, 0, WishCord.TAG_SCALE, 4));
            }
        }
    }

    /** Flips a tag over to {@code face}: {@code half} ticks to edge-on, where its face changes, and as many to come round. */
    private static void flip(Show show, Display[] cards, int i, int at, int face, int half) {
        show.at(at, () -> turn(cards[i], 90, 0, WishCord.TAG_SCALE, half));
        show.at(at + half, () -> {
            var tag = saved(cards[i]);
            tag.getCompound("item").getCompound("components").putInt("minecraft:custom_model_data", tagModel(i, face));
            tag.put("transformation", turned(-90, 0, WishCord.TAG_SCALE));
            tag.putInt("interpolation_duration", 0);
            tag.putInt("start_interpolation", 0);
            cards[i].load(tag);
        });
        show.at(at + half + 1, () -> turn(cards[i], 0, 0, WishCord.TAG_SCALE, half));
    }

    private static int tagModel(int paper, int face) {
        return ItemModelOverrides.WISH_TAG_FIRST_MODEL + paper * ItemModelOverrides.WISH_TAG_FACES.size() + face;
    }

    /** A wish tag on its string, hanging from where the display stands; it starts rolled up small. */
    private static Display card(Show show, Vec3 at, float yaw, int model) {
        var tag = entityTag(at.x, at.y, at.z, SHOW_TAG);
        facing(tag, yaw);
        var item = new CompoundTag();
        item.putString("id", "minecraft:" + ItemModelOverrides.STATUE_BASE);
        item.putInt("count", 1);
        var components = new CompoundTag();
        components.putInt("minecraft:custom_model_data", model);
        item.put("components", components);
        tag.put("item", item);
        tag.putString("item_display", "none");
        tag.put("transformation", turned(0, 0, 0.05f));
        tag.put("brightness", fullBright());
        return temporary(show, EntityType.ITEM_DISPLAY, tag);
    }

    /** The golden cord from hand to hand, in short straight lengths along its sag. */
    private static void cord(Show show, Entity statue) {
        int lengths = 18;
        double half = WishCord.half(), step = 2 * half / lengths;
        float thick = 0.07f;
        for (int i = 0; i < lengths; i++) {
            double x0 = -half + i * step, x1 = x0 + step;
            double rise = WishCord.height(x1) - WishCord.height(x0);
            float length = (float) Math.hypot(step, rise) + 0.02f;              // a hair long, so the joins do not gap
            double slope = Math.atan2(rise, step);
            var at = byStatue(statue, (x0 + x1) / 2, (WishCord.height(x0) + WishCord.height(x1)) / 2, WishCord.forward());
            var tag = entityTag(at.x, at.y, at.z, SHOW_TAG);
            facing(tag, statue.getYRot());
            var state = new CompoundTag();
            state.putString("Name", "minecraft:gold_block");
            tag.put("block_state", state);
            float cos = (float) Math.cos(slope), sin = (float) Math.sin(slope);
            // a block display draws from its corner: bring the middle of the turned bar back onto the point
            var shape = transformation(-(length / 2 * cos - thick / 2 * sin), -(length / 2 * sin + thick / 2 * cos), -thick / 2, length, thick, thick);
            shape.put("left_rotation", floats(0f, 0f, (float) Math.sin(slope / 2), (float) Math.cos(slope / 2)));
            tag.put("transformation", shape);
            tag.put("brightness", fullBright());
            temporary(show, EntityType.BLOCK_DISPLAY, tag);
        }
    }

    /** A hung tag's shape: swung {@code sway} degrees about its string, then turned {@code flip} degrees about itself. */
    private static CompoundTag turned(double flip, double sway, float scale) {
        var t = transformation(0, 0, 0, scale, scale, scale);
        double f = Math.toRadians(flip) / 2, s = Math.toRadians(sway) / 2;
        // sway (about z) after flip (about y): q = qz * qy
        t.put("left_rotation", floats((float) (-Math.sin(s) * Math.sin(f)), (float) (Math.cos(s) * Math.sin(f)),
                (float) (Math.sin(s) * Math.cos(f)), (float) (Math.cos(s) * Math.cos(f))));
        return t;
    }

    private static void turn(Display card, double flip, double sway, float scale, int ticks) {
        var tag = saved(card);
        tag.put("transformation", turned(flip, sway, scale));
        tag.putInt("interpolation_duration", ticks);
        tag.putInt("start_interpolation", 0);
        card.load(tag);
    }

    private static void facing(CompoundTag tag, float yaw) {
        var rotation = new ListTag();
        rotation.add(FloatTag.valueOf(yaw));
        rotation.add(FloatTag.valueOf(0f));
        tag.put("Rotation", rotation);
    }

    /** A great wish: a comet falls through the skylight into the pool. */
    private static void comet(Show show, Vec3 from, Vec3 stage, int at) {
        var level = show.level;
        var star = new Entity[1];
        var fall = stage.add(0, 0.5, 0).subtract(from);
        int flight = 36;
        show.at(at, () -> {
            star[0] = item(show, from, "minecraft:nether_star", 0, 2.6f);
            sound(level, stage, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 2f, 1f);
        });
        show.at(at + 2, () -> move((Display) star[0], fall, 2.6f, flight));
        for (int t = 2; t <= flight; t += 2) {
            var where = from.add(fall.scale((t - 2) / (double) flight));
            show.at(at + t, () -> {
                level.sendParticles(ParticleTypes.END_ROD, where.x, where.y, where.z, 12, 0.2, 0.2, 0.2, 0.02);
                level.sendParticles(ParticleTypes.FIREWORK, where.x, where.y, where.z, 6, 0.1, 0.1, 0.1, 0.02);
            });
        }
        show.at(at + flight + 3, () -> {
            var end = from.add(fall);
            level.sendParticles(ParticleTypes.FIREWORK, end.x, end.y, end.z, 160, 0.3, 0.3, 0.3, 0.35);
            sound(level, end, SoundEvents.FIREWORK_ROCKET_TWINKLE, 3f, 1f);
            star[0].discard();
        });
    }

    private static void onTick(MinecraftServer server) {
        tick++;
        var woken = new ArrayList<String>();
        for (var it = SHOWS.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            var show = entry.getValue();
            int now = (int) (tick - show.from);
            try {
                while (!show.steps.isEmpty() && show.steps.firstKey() <= now) show.steps.pollFirstEntry().getValue().forEach(Runnable::run);
            } catch (RuntimeException failure) {
                LOG.error("A wish's show failed; the prizes are not affected", failure);
                show.end = 0;
            }
            if (now >= show.end) {
                clean(show);
                it.remove();
                if (WAKING.remove(entry.getKey())) woken.add(entry.getKey());
            }
        }
        for (var key : woken) awaken(server, key);
        var later = new ArrayList<Due>();
        for (var it = DUE.iterator(); it.hasNext(); ) {
            var due = it.next();
            if (due.tick() > tick) continue;
            it.remove();
            try {
                if (!answer(server, due)) later.add(new Due(tick + 40, due.player(), due.name(), due.line(), false, false, due.prizes()));
            } catch (RuntimeException failure) {
                LOG.error("Handing over {}'s wish failed; it is delivered at the next login", due.name(), failure);
            }
        }
        DUE.addAll(later);
        ShrineMotes.step((int) tick);
        if (tick % 10 == 0) glimmer(server);
        if (tick % 20 != 0) return;
        meterBar(server);
        PENDING.values().removeIf(p -> System.nanoTime() - p.asked() > CONFIRM_WITHIN);
        for (var shrine : ShrineSites.of(server).all()) {
            var level = server.getLevel(shrine.dimension());
            if (level == null) continue;
            for (var stone : shrine.stones()) {
                var pos = stone.pos();
                if (!level.isLoaded(pos) || level.getNearestPlayer(pos.getX(), pos.getY(), pos.getZ(), 48, false) == null) continue;
                if (!level.getBlockState(pos).is(Blocks.BARRIER)) {              // the stone was cleared away (a command, a world edit)
                    forget(level, shrine);
                    break;
                }
                dress(level, shrine, stone);
            }
        }
    }

    // ---- Jirachi's waking ---------------------------------------------------------------------------------------------------------------------

    private static void refresh() {
        meterAt = tick;
        try {
            var store = AscensionApi.store().orElse(null);
            meter = store == null ? null : store.wishingHour();
        } catch (RuntimeException failure) {
            meter = null;
        }
    }

    /** Whether Jirachi is awake, from a meter read at most a second ago. */
    private static boolean awake() {
        if (tick - meterAt >= 20) refresh();
        return meter != null && meter.awake(System.currentTimeMillis());
    }

    /** Whether Jirachi is awake, from a meter read now: for a wish that is about to be paid. */
    private static boolean awakeFresh() {
        refresh();
        return meter != null && meter.awake(System.currentTimeMillis());
    }

    private static long minutesLeft() {
        return meter == null ? 0 : Math.max(1, (meter.awakeUntilMillis() - System.currentTimeMillis() + 59_999) / 60_000);
    }

    /** The meter as one chat line: the dreams so far, or how long Jirachi stays awake, or that it has gone back to sleep for the day. */
    private static Component meterLine() {
        if (meter == null) return Component.empty();
        if (meter.awake(System.currentTimeMillis()))
            return Component.literal("Jirachi is awake (" + minutesLeft() + " min left): great and bright wishes are twice as likely.").withStyle(ChatFormatting.GOLD);
        if (meter.full()) return Component.literal("Jirachi has gone back to sleep. Its dreams fill again tomorrow.").withStyle(ChatFormatting.GRAY);
        return Component.literal("Jirachi's dreams: " + meter.charge() + " of " + meter.target() + ". Every wish adds to them, and when they are full it wakes for an hour.")
                .withStyle(ChatFormatting.AQUA);
    }

    /** What players near the pool read over their hotbar: the dreams so far, or the hour left. */
    private static void meterBar(MinecraftServer server) {
        if (ShrineSites.of(server).all().isEmpty()) {
            BAR.clear();
            return;
        }
        boolean awake = awake();
        if (meter == null) return;
        int kind = awake ? 1 : meter.full() ? 2 : 0;                      // a new kind of line (it woke, it went back to sleep) shows again
        var near = new HashSet<UUID>();
        Component bar = awake ? Component.literal("\u2726 Jirachi is awake: " + minutesLeft() + " min of doubled bright and great wishes \u2726").withStyle(ChatFormatting.GOLD)
                : meter.full() ? Component.literal("\u2726 Jirachi sleeps until tomorrow \u2726").withStyle(ChatFormatting.GRAY)
                : Component.literal("\u2726 Jirachi's dreams " + meter.charge() + " / " + meter.target() + " \u2726").withStyle(ChatFormatting.AQUA);
        for (var shrine : ShrineSites.of(server).all()) {
            var level = server.getLevel(shrine.dimension());
            if (level == null || SHOWS.containsKey(shrine.key())) continue;
            var stage = shrine.stage();
            for (var player : level.players()) {
                if (player.isSpectator() || player.distanceToSqr(stage.getX() + 0.5, stage.getY(), stage.getZ() + 0.5) >= 24 * 24) continue;
                near.add(player.getUUID());
                var shown = BAR.get(player.getUUID());
                if (shown == null || shown.kind() != kind) BAR.put(player.getUUID(), shown = new Bar(kind, tick));
                if (RiteScript.barShowing(shown.since(), tick)) player.displayClientMessage(bar, true);      // after 15 seconds it is simply not sent again, and fades
            }
        }
        BAR.keySet().retainAll(near);                                       // walk away and come back, and it shows again
    }

    /**
     * The wish that filled the meter has had its show: the six crystals light one after another, a comet falls through the skylight and Jirachi smiles. The
     * hour itself is already running in the store; this is only what it looks like.
     */
    private static void awaken(MinecraftServer server, String key) {
        for (var shrine : ShrineSites.of(server).all()) {
            if (!shrine.key().equals(key)) continue;
            var level = server.getLevel(shrine.dimension());
            if (level == null || SHOWS.containsKey(key)) return;
            var show = new Show(tick, level);
            show.end = RiteScript.WAKING_TICKS;
            SHOWS.put(key, show);
            Vec3 stage = Vec3.atBottomCenterOf(shrine.stage());
            show.at(0, () -> {
                LandmarkProps.cheer(level, shrine.stage());
                sound(level, stage, SoundEvents.BEACON_POWER_SELECT, 2f, 1.4f);
            });
            for (int i = 0; i < shrine.lights().size(); i++) {
                var at = Vec3.atBottomCenterOf(shrine.lights().get(i)).add(0, 1.3, 0);
                float pitch = 0.7f + 0.13f * i;
                show.at(6 + 5 * i, () -> {
                    item(show, at, "minecraft:nether_star", 0, 1.1f);
                    level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 18, 0.3, 0.3, 0.3, 0.04);
                    sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 2f, pitch);
                });
            }
            comet(show, Vec3.atBottomCenterOf(shrine.comet()), stage, 34);
            show.at(78, () -> sound(level, stage, SoundEvents.BEACON_ACTIVATE, 2.5f, 1.2f));
            return;
        }
    }

    /** The pool and crystals of every shrine with a player in it, between wishes. */
    private static void glimmer(MinecraftServer server) {
        for (var shrine : ShrineSites.of(server).all()) {
            var level = server.getLevel(shrine.dimension());
            var stage = shrine.stage();
            if (level == null || SHOWS.containsKey(shrine.key()) || !level.isLoaded(stage)
                    || level.getNearestPlayer(stage.getX(), stage.getY(), stage.getZ(), 48, false) == null) continue;
            var tips = shrine.lights();
            boolean awake = awake();                                          // awake, the cavern shines, chimes and drops stars more often
            ShrineMotes.aboutShrine(level, Vec3.atBottomCenterOf(stage),
                    tips.isEmpty() ? null : Vec3.atBottomCenterOf(tips.get(level.random.nextInt(tips.size()))));
            if (awake) {
                ShrineMotes.awakeColumns(level, tips.stream().map(Vec3::atBottomCenterOf).toList());
                if (tick % 200 == 0) LandmarkProps.cheer(level, stage);       // it keeps smiling while it is awake
            }
            if (!tips.isEmpty() && level.random.nextInt(awake ? 5 : 14) == 0) ShrineMotes.chime(level, Vec3.atBottomCenterOf(tips.get(level.random.nextInt(tips.size()))));
            if (level.random.nextInt(awake ? 40 : 150) == 0) {                            // about one a minute and a quarter: a star slips down through the skylight
                var to = Vec3.atBottomCenterOf(stage).add((level.random.nextDouble() * 2 - 1) * 3, 0, (level.random.nextDouble() * 2 - 1) * 3);
                ShrineMotes.fall(level, Vec3.atBottomCenterOf(shrine.comet()).add((level.random.nextDouble() * 2 - 1) * 4, 0, 0), to, (int) tick);
            }
        }
    }

    /**
     * The tags have stopped: tell the player and hand the prizes over. False to try again: a dead player's inventory is about to be thrown away. A player
     * who has left gets them at the next login.
     */
    private static boolean answer(MinecraftServer server, Due due) {
        if (due.jackpot()) server.getPlayerList().broadcastSystemMessage(Component.literal("[Wishing Shrine] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(due.name() + " was granted a great wish: " + String.join(", ", due.prizes()) + "!").withStyle(ChatFormatting.YELLOW)), false);
        if (due.woke()) server.getPlayerList().broadcastSystemMessage(Component.literal("[Wishing Shrine] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("Jirachi has woken! For the next hour every wish at the shrine is twice as likely to be bright or great.").withStyle(ChatFormatting.YELLOW)), false);
        var player = server.getPlayerList().getPlayer(due.player());
        if (player == null) return true;
        if (!player.isAlive()) return false;
        AltarWeb.deliver(player);
        say(player, Component.literal("[Wishing Shrine] ").withStyle(ChatFormatting.GOLD).append(Component.literal(due.line()).withStyle(ChatFormatting.WHITE)));
        return true;
    }

    private static void clean(Show show) {
        for (var entity : show.entities) {
            entity.discard();
            LIVE.remove(entity.getUUID());
        }
        show.entities.clear();
    }

    // ---- the show's entities (made from their saved form, as StationDisplays does) --------------------------------------------------------------

    private static Display temporary(Show show, EntityType<?> type, CompoundTag tag) {
        Entity entity = type.create(show.level);
        if (entity == null) throw new IllegalStateException("cannot make " + type);
        entity.load(tag);
        LIVE.add(entity.getUUID());
        show.entities.add(entity);
        show.level.addFreshEntity(entity);
        return (Display) entity;
    }

    private static Display item(Show show, Vec3 at, String id, int model, float scale) {
        var tag = entityTag(at.x, at.y, at.z, SHOW_TAG);
        var item = new CompoundTag();
        item.putString("id", id);
        item.putInt("count", 1);
        if (model > 0) {
            var components = new CompoundTag();
            components.putInt("minecraft:custom_model_data", model);
            item.put("components", components);
        }
        tag.put("item", item);
        tag.putString("item_display", "fixed");
        tag.putString("billboard", "vertical");
        tag.put("transformation", transformation(0, 0, 0, scale, scale, scale));
        tag.put("brightness", fullBright());
        return temporary(show, EntityType.ITEM_DISPLAY, tag);
    }

    /** A wish tag: a tall strip of paper, blank until it turns. */
    private static Display paper(Show show, Vec3 at) {
        var tag = entityTag(at.x, at.y, at.z, SHOW_TAG);
        tag.putString("text", Component.Serializer.toJson(face(null), show.level.registryAccess()));
        tag.putString("billboard", "vertical");
        tag.putInt("background", PAPER);
        tag.putInt("line_width", 100);
        tag.put("transformation", transformation(0, 0, 0, 3.2f, 3.2f, 3.2f));
        tag.put("brightness", fullBright());
        return temporary(show, EntityType.TEXT_DISPLAY, tag);
    }

    private static Component face(Integer symbol) {
        var mark = symbol == null ? Component.literal(" ? ").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0x8A8272)))
                : Component.literal(" " + RiteScript.SYMBOLS[symbol] + " ")                  // bold: the comet and the moon are hairlines otherwise
                        .withStyle(Style.EMPTY.withBold(true).withColor(TextColor.fromRgb(RiteScript.INK[symbol])));
        return Component.literal(" \n").append(mark).append(Component.literal("\n "));
    }

    private static void turnAway(Display paper) {
        var tag = saved(paper);
        tag.put("transformation", transformation(0, 0, 0, 0.1f, 3.2f, 3.2f));
        tag.putInt("interpolation_duration", 4);
        tag.putInt("start_interpolation", 0);
        paper.load(tag);
    }

    private static void turnBack(ServerLevel level, Display paper, int symbol) {
        var tag = saved(paper);
        tag.putString("text", Component.Serializer.toJson(face(symbol), level.registryAccess()));
        tag.put("transformation", transformation(0, 0, 0, 3.2f, 3.2f, 3.2f));
        tag.putInt("interpolation_duration", 4);
        tag.putInt("start_interpolation", 0);
        paper.load(tag);
    }

    /** Glides a display by {@code by} over {@code ticks} ticks. */
    private static void move(Display display, Vec3 by, float scale, int ticks) {
        var tag = saved(display);
        tag.put("transformation", transformation((float) by.x, (float) by.y, (float) by.z, scale, scale, scale));
        tag.putInt("interpolation_duration", ticks);
        tag.putInt("start_interpolation", 0);
        display.load(tag);
    }

    private static CompoundTag saved(Entity e) { return e.saveWithoutId(new CompoundTag()); }

    private static void add(ServerLevel level, EntityType<?> type, CompoundTag tag) {
        Entity entity = type.create(level);
        if (entity == null) return;
        entity.load(tag);
        level.addFreshEntity(entity);
    }

    private static CompoundTag entityTag(double x, double y, double z, String... tags) {
        var tag = new CompoundTag();
        var position = new ListTag();
        position.add(DoubleTag.valueOf(x));
        position.add(DoubleTag.valueOf(y));
        position.add(DoubleTag.valueOf(z));
        tag.put("Pos", position);
        var list = new ListTag();
        for (var t : tags) list.add(StringTag.valueOf(t));
        tag.put("Tags", list);
        tag.putFloat("view_range", 1.0f);
        return tag;
    }

    private static CompoundTag transformation(float x, float y, float z, float sx, float sy, float sz) {
        var t = new CompoundTag();
        t.put("translation", floats(x, y, z));
        t.put("scale", floats(sx, sy, sz));
        t.put("left_rotation", floats(0f, 0f, 0f, 1f));
        t.put("right_rotation", floats(0f, 0f, 0f, 1f));
        return t;
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }

    private static CompoundTag fullBright() {
        var light = new CompoundTag();
        light.putInt("sky", 15);
        light.putInt("block", 15);
        return light;
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
    }
}
