package com.ascensionlib.research;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.net.RateLimit;
import com.cobbleascend.domain.v1.BenchStudies;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Research Bench (docs/FIELD-RESEARCH-DESIGN.md, step 5). Placed from a Research Bench item, it is a barrier block (solid, invisible, immune
 * to explosions and pistons, unbreakable in survival) dressed by {@link BenchDisplays}, recorded in {@link BenchSites}. Right-click opens the Bench
 * page ({@link BenchWeb}); its owner picks it up again by sneaking and right-clicking with an empty hand. Its capsule shows the study started at
 * it. The study itself lives in the store, keyed by the player: a Bench only shows it, so losing a Bench never loses a study.
 */
public final class ResearchBench {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Bench");
    /** The key inside the library's custom data tag: the item's identity (never rename). */
    static final String KEY = "research_bench";
    /** The word a landmark template's station list uses for a Bench (never rename). */
    public static final String STATION_KIND = "research_bench";
    /** How often the Benches are refreshed, and how near a player must be for a Bench to be refreshed at all. */
    private static final int REFRESH_TICKS = 20;
    private static final double VIEW_DISTANCE = 48;
    /** How far a player may be from the Bench they act on through its page. */
    static final double REACH = 8;

    private static int ticks;

    private ResearchBench() {}

    public static void register() {
        // A knowledge book used in the air is spent by vanilla: the Bench item never is.
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            if (!isBench(stack)) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer serverPlayer) resync(serverPlayer);
            return InteractionResultHolder.fail(stack);
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
            var sites = BenchSites.of(level.getServer());
            var site = sites.at(level.dimension(), hit.getBlockPos());
            if (site != null) {
                if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;          // one action per click, not one per hand
                if (player.isSpectator()) return InteractionResult.FAIL;
                if (!RateLimit.allow(serverPlayer.getUUID(), "bench.use", 3, 2)) return InteractionResult.SUCCESS;
                if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) pickUp(serverPlayer, level, site);
                else BenchWeb.open(serverPlayer, site);
                return InteractionResult.SUCCESS;
            }
            var stack = player.getItemInHand(hand);
            if (!isBench(stack)) return InteractionResult.PASS;
            place(serverPlayer, level, hand, stack, hit.getBlockPos(), hit.getDirection());
            resync(serverPlayer);
            return InteractionResult.SUCCESS;
        });
        // A creative player can break the barrier: that removes the Bench and its parts, with no item back (creative needs none).
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel level)) return;
            var sites = BenchSites.of(level.getServer());
            var site = sites.at(level.dimension(), pos);
            if (site == null) return;
            BenchDisplays.remove(level, pos);
            sites.remove(site);
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (++ticks % REFRESH_TICKS != 0) return;
            try {
                refreshAll(s);
            } catch (RuntimeException failure) {
                LOG.error("Refreshing the Research Benches failed", failure);
            }
        });
    }

    // ---- the item ----------------------------------------------------------------------------------------------------------------------------

    public static ItemStack create() {
        var spec = CurrencyItems.bench();
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(spec.baseItem())), 1);
        var inner = new CompoundTag();
        inner.putBoolean(KEY, true);
        var tag = new CompoundTag();
        tag.put(CurrencyItems.TAG, inner);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(spec.model()));
        var plain = Style.EMPTY.withItalic(false);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(spec.name()).withStyle(plain.withColor(TextColor.fromRgb(spec.color()))));
        var lore = new ArrayList<Component>();
        lore.add(com.ascensionlib.wallet.WalletItems.rarityLine(spec.rarity(), spec.kind()));
        for (var line : spec.lore()) lore.add(Component.literal(line).withStyle(plain.withColor(ChatFormatting.GRAY)));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        return stack;
    }

    public static boolean isBench(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        var root = data.copyTag();
        if (!root.contains(CurrencyItems.TAG, Tag.TAG_COMPOUND) || !root.getCompound(CurrencyItems.TAG).getBoolean(KEY)) return false;
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(CurrencyItems.bench().baseItem());
    }

    public static void give(ServerPlayer player) {
        var stack = create();
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    /** The client may have predicted a vanilla use of the book: send the real inventory next tick. */
    private static void resync(ServerPlayer player) {
        var s = player.getServer();
        if (s == null) return;
        s.execute(() -> {
            if (player.hasDisconnected()) return;
            player.inventoryMenu.sendAllDataToRemote();
            player.containerMenu.sendAllDataToRemote();
        });
    }

    // ---- placing and picking up -------------------------------------------------------------------------------------------------------------

    private static void place(ServerPlayer player, ServerLevel level, InteractionHand hand, ItemStack stack, BlockPos clicked, Direction face) {
        var target = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(face);
        String refusal = refusal(player, level, stack, target, face);
        if (refusal != null) {
            player.displayClientMessage(Component.literal(refusal).withStyle(ChatFormatting.RED), true);
            return;
        }
        var sites = BenchSites.of(level.getServer());
        if (!level.setBlock(target, Blocks.BARRIER.defaultBlockState(), 3)) {
            player.displayClientMessage(Component.literal("The Bench cannot go there.").withStyle(ChatFormatting.RED), true);
            return;
        }
        float yaw = Math.round((player.getYRot() + 180f) / 90f) * 90f;                       // face the placer, square to the grid
        var site = sites.add(level.dimension(), target, player.getUUID(), player.getGameProfile().getName(), yaw);
        if (!player.isCreative()) stack.shrink(1);
        BenchDisplays.sync(level, target, site.yaw(), look(site, System.currentTimeMillis()), level.getGameTime());
        level.playSound(null, target, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 1f, 0.8f);
        player.displayClientMessage(Component.literal("Research Bench placed. Right-click it to study a Pokemon.").withStyle(ChatFormatting.AQUA), true);
        LOG.info("{} placed a Research Bench at {} {}", player.getGameProfile().getName(), level.dimension().location(), target.toShortString());
    }

    /** Why a Bench cannot be placed at {@code target}, or null. */
    private static String refusal(ServerPlayer player, ServerLevel level, ItemStack stack, BlockPos target, Direction face) {
        if (!player.hasPermissions(2)) return "The Research Bench stands only at the Professor's facility now, placed by an operator.";
        if (!level.isInWorldBounds(target)) return "The Bench cannot go there.";
        var state = level.getBlockState(target);
        if (!state.canBeReplaced() || !level.getFluidState(target).isEmpty()) return "The Bench needs an empty, dry space.";
        var below = target.below();
        if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) return "The Bench needs solid ground under it.";
        if (!player.mayUseItemAt(target, face, stack) || !level.mayInteract(player, target)) return "You cannot build here.";
        if (!level.isUnobstructed(Blocks.BARRIER.defaultBlockState(), target, CollisionContext.of(player))) return "Something is in the way.";
        return null;
    }

    private static void pickUp(ServerPlayer player, ServerLevel level, BenchSites.Site site) {
        if (!player.hasPermissions(2)) {                                                       // Benches stay where they stand: only an operator moves one
            player.displayClientMessage(Component.literal(site.landmark() ? "This Bench is part of the world." : "This Bench stays where it stands.")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        var sites = BenchSites.of(level.getServer());
        BenchDisplays.remove(level, site.pos());
        sites.remove(site);
        level.setBlock(site.pos(), Blocks.AIR.defaultBlockState(), 3);
        level.playSound(null, site.pos(), SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 1f, 0.8f);
        give(player);
        String note = !site.occupants().isEmpty() ? " The studies shown here go on: collect them at any Bench." : "";
        player.displayClientMessage(Component.literal("Research Bench picked up." + note).withStyle(ChatFormatting.AQUA), true);
    }

    /** A Bench that is part of a landmark: a barrier with no owner, built by {@code /ascend admin build}. Any trainer may study at it (one study per capsule). */
    public static void placeLandmark(ServerLevel level, BlockPos pos, float yaw) {
        level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), 3);
        var site = BenchSites.of(level.getServer()).add(level.dimension(), pos, com.ascensionlib.station.StationSites.LANDMARK_OWNER, "", yaw);
        BenchDisplays.sync(level, pos, site.yaw(), look(site, System.currentTimeMillis()), level.getGameTime());
    }

    /** Removes the Benches inside {@code box} (a landmark being built again over itself); how many went. */
    public static int clearIn(ServerLevel level, net.minecraft.world.level.levelgen.structure.BoundingBox box) {
        var sites = BenchSites.of(level.getServer());
        int n = 0;
        for (var site : new ArrayList<>(sites.all())) {
            if (!site.dimension().equals(level.dimension()) || !box.isInside(site.pos())) continue;
            BenchDisplays.remove(level, site.pos());
            sites.remove(site);
            n++;
        }
        return n;
    }

    // ---- what a Bench shows -------------------------------------------------------------------------------------------------------------------

    /** How long a capsule shows one study before it turns to the next. */
    static final long TURN_MILLIS = 6000;

    /** Which of {@code count} studies a capsule shows at {@code now}. */
    static int turn(long now, int count) {
        return count <= 1 ? 0 : (int) ((now / TURN_MILLIS) % count);
    }

    /** Whether the study a capsule shows is still running in the store (with no store to ask, it is assumed to be). */
    static boolean running(BenchSites.Occupant o) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return true;
        var study = store.researchStudy(o.player());
        return study.isPresent() && study.get().pokemon().equals(o.pokemon());
    }

    static BenchDisplays.Look look(BenchSites.Site site, long now) {
        var store = AscensionApi.store().orElse(null);
        var live = new ArrayList<BenchSites.Occupant>();
        if (store != null) for (var o : site.occupants()) if (running(o)) live.add(o);
        var shown = live.isEmpty() ? null : live.get(turn(now, live.size()));
        var study = shown == null ? null : store.researchStudy(shown.player()).orElse(null);
        if (study == null) {
            var title = Component.literal("Research Bench").withStyle(ChatFormatting.AQUA);
            return new BenchDisplays.Look(BenchDisplays.Lamp.EMPTY, ItemStack.EMPTY, site.landmark() ? title
                    : title.append(Component.literal("\n" + site.ownerName() + "'s").withStyle(ChatFormatting.GRAY)));
        }
        boolean ready = study.finished(now);
        MutableComponent label = Component.literal(FieldResearchRuntime.display(study.species())).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD)
                .append(Component.literal("\n" + kindName(study.kind()) + " study").withStyle(ChatFormatting.GRAY))
                .append(ready ? Component.literal("\nREADY").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                        : Component.literal("\n" + clock(study.remainingMillis(now))).withStyle(ChatFormatting.GOLD));
        if (live.size() > 1) label = label.append(Component.literal("\n" + (live.indexOf(shown) + 1) + " of " + live.size() + " studies").withStyle(ChatFormatting.DARK_GRAY));
        return new BenchDisplays.Look(ready ? BenchDisplays.Lamp.READY : BenchDisplays.Lamp.STUDYING, shown.picture(), label);
    }

    static String kindName(BenchStudies.Kind kind) {
        return switch (kind) {
            case QUICK -> "Quick";
            case FIELD -> "Field";
            case STANDARD -> "Standard";
            case OVERNIGHT -> "Overnight";
            case ANALYSIS -> "Analysis";
        };
    }

    static String clock(long millis) {
        long s = (millis + 999) / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    /** The model Cobblemon draws for a Pokemon, for the capsule (form and shininess kept). */
    static ItemStack picture(Pokemon pokemon) {
        try {
            return PokemonItem.Companion.from(pokemon);
        } catch (RuntimeException failure) {
            LOG.warn("No capsule picture for {}", pokemon.getSpecies().getName(), failure);
            return ItemStack.EMPTY;
        }
    }

    /** A study started at {@code site}: its capsule shows it. */
    static void occupy(ServerLevel level, BenchSites.Site site, UUID player, Pokemon pokemon) {
        var sites = BenchSites.of(level.getServer());
        sites.occupy(site, player, pokemon.getUuid(), picture(pokemon));
        BenchDisplays.sync(level, site.pos(), site.yaw(), look(site, System.currentTimeMillis()), level.getGameTime());
    }

    /** The player's study ended (collected or recalled): empty the capsule that showed it, wherever it is. */
    static void vacate(MinecraftServer s, UUID player) {
        ResearchAlerts.forget(player);                                                       // the study is over: nothing left to tell them
        var sites = BenchSites.of(s);
        var site = sites.occupiedBy(player);
        if (site == null) return;
        if (!sites.vacate(site, player)) return;
        var level = s.getLevel(site.dimension());
        if (level != null && level.isLoaded(site.pos()))
            BenchDisplays.sync(level, site.pos(), site.yaw(), look(site, System.currentTimeMillis()), level.getGameTime());
    }

    private static void refreshAll(MinecraftServer s) {
        var sites = BenchSites.of(s);
        long now = System.currentTimeMillis();
        for (var site : new ArrayList<>(sites.all())) {
            var level = s.getLevel(site.dimension());
            if (level == null || !level.isLoaded(site.pos())) continue;
            if (!level.getBlockState(site.pos()).is(Blocks.BARRIER)) {
                // the barrier went (a command, a world edit): the Bench goes with it, and its owner gets it back on the floor
                BenchDisplays.remove(level, site.pos());
                sites.remove(site);
                var drop = create();
                net.minecraft.world.level.block.Block.popResource(level, site.pos(), drop);
                LOG.info("A Research Bench at {} {} lost its block: removed and dropped", site.dimension().location(), site.pos().toShortString());
                continue;
            }
            sites.vacateIf(site, o -> !running(o));                                   // collected or recalled somewhere else
            if (level.getNearestPlayer(site.pos().getX() + 0.5, site.pos().getY() + 0.5, site.pos().getZ() + 0.5, VIEW_DISTANCE, false) == null) continue;
            BenchDisplays.sync(level, site.pos(), site.yaw(), look(site, now), level.getGameTime());
        }
    }

    /** Whether the player stands close enough to the Bench to use it. */
    static boolean near(ServerPlayer player, BenchSites.Site site) {
        return player.level().dimension().equals(site.dimension())
                && player.distanceToSqr(site.pos().getX() + 0.5, site.pos().getY() + 0.5, site.pos().getZ() + 0.5) <= REACH * REACH;
    }
}
