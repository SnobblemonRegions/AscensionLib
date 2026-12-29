package com.ascensionlib.research;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.store.ProgressionStore;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Professor's boards: wall displays in the research facility that show, live, the studies in progress across the server and the trainers with the most
 * research. A board is a record in the world (a position, the way it faces and which board it is) plus one text display, refreshed every few seconds while a
 * player is near. Landmark templates list them as props ({@code research_board_studies}, {@code research_board_leaders}); {@code /ascend admin build} places them.
 */
public final class ResearchBoard {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Board");
    public static final String STUDIES = "research_board_studies";
    public static final String LEADERS = "research_board_leaders";
    static final String TAG = "ascensionlib_research_board";
    private static final int REFRESH_TICKS = 100;
    private static final double VIEW_DISTANCE = 32;
    /** Rows a board lists, and the longest name it prints. */
    static final int ROWS = 7, STUDY_ROWS = 5;
    static final int NAME_CHARS = 12;
    /** The panel's centre, above the floor of the board's block: the facility's black panel runs from a block below to three above. */
    private static final double PANEL_CENTRE = 1.0;
    /** A text display's line, in blocks at scale 1 (ten font pixels of 1/40 block), and about how many characters fit its {@code line_width}. */
    private static final double LINE_HEIGHT = 0.25;
    private static final int LINE_CHARS = 38;
    private static int ticks;

    private ResearchBoard() {}

    public static boolean isBoard(String kind) { return STUDIES.equals(kind) || LEADERS.equals(kind); }

    // ---- the world's list of boards ---------------------------------------------------------------------------------------------------------------

    /** One board: where its panel's centre block is, the way its face points (degrees, 0 south, 90 west) and which board it is. */
    record Site(ResourceKey<Level> dimension, BlockPos pos, float yaw, String kind) {
        String key() { return dimension.location() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ(); }
    }

    /** The boards of the world, saved with it ({@code data/ascensionlib_boards.dat}). */
    static final class Sites extends SavedData {
        private final Map<String, Site> sites = new LinkedHashMap<>();

        static Sites of(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Sites::new, Sites::load, null), "ascensionlib_boards");
        }

        Collection<Site> all() { return Collections.unmodifiableCollection(sites.values()); }

        void add(Site site) { sites.put(site.key(), site); setDirty(); }

        void remove(Site site) { if (sites.remove(site.key()) != null) setDirty(); }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var list = new ListTag();
            for (var site : sites.values()) {
                var entry = new CompoundTag();
                entry.putString("dimension", site.dimension().location().toString());
                entry.putInt("x", site.pos().getX());
                entry.putInt("y", site.pos().getY());
                entry.putInt("z", site.pos().getZ());
                entry.putFloat("yaw", site.yaw());
                entry.putString("kind", site.kind());
                list.add(entry);
            }
            tag.put("boards", list);
            return tag;
        }

        static Sites load(CompoundTag tag, HolderLookup.Provider registries) {
            var out = new Sites();
            var list = tag.getList("boards", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                var entry = list.getCompound(i);
                var location = ResourceLocation.tryParse(entry.getString("dimension"));
                if (location == null || !isBoard(entry.getString("kind"))) continue;              // a damaged entry: skip it rather than fail the world
                var site = new Site(ResourceKey.create(Registries.DIMENSION, location), new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z")),
                        entry.getFloat("yaw"), entry.getString("kind"));
                out.sites.put(site.key(), site);
            }
            return out;
        }
    }

    // ---- placing -----------------------------------------------------------------------------------------------------------------------------

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % REFRESH_TICKS != 0) return;
            try {
                refreshAll(server);
            } catch (RuntimeException failure) {
                LOG.error("Refreshing the research boards failed", failure);
            }
        });
    }

    /** A board whose panel's centre block is {@code pos}, its face turned {@code yaw} degrees (0 faces south). */
    public static void place(ServerLevel level, BlockPos pos, float yaw, String kind) {
        var site = new Site(level.dimension(), pos.immutable(), yaw, kind);
        Sites.of(level.getServer()).add(site);
        removeDisplays(level, site);
        sync(level, site, render(level.getServer(), kind), true);
    }

    /** Removes the boards inside {@code box} (a landmark being built again over itself); how many went. */
    public static int clearIn(ServerLevel level, BoundingBox box) {
        var sites = Sites.of(level.getServer());
        int n = 0;
        for (var site : new ArrayList<>(sites.all())) {
            if (!site.dimension().equals(level.dimension()) || !box.isInside(site.pos())) continue;
            removeDisplays(level, site);
            sites.remove(site);
            n++;
        }
        return n;
    }

    // ---- what a board says -------------------------------------------------------------------------------------------------------------------

    /** A name as the board prints it: no longer than {@link #NAME_CHARS}. */
    static String shortName(String name) {
        if (name == null || name.isBlank()) return "A trainer";
        return name.length() <= NAME_CHARS ? name : name.substring(0, NAME_CHARS - 1) + ".";
    }

    /** The colour of a leaderboard rank: gold, silver, bronze, then plain. */
    static ChatFormatting rankColour(int rank) {
        return switch (rank) {
            case 1 -> ChatFormatting.GOLD;
            case 2 -> ChatFormatting.GRAY;
            case 3 -> ChatFormatting.RED;
            default -> ChatFormatting.WHITE;
        };
    }

    private static String nameOf(MinecraftServer server, UUID player) {
        var online = server.getPlayerList().getPlayer(player);
        if (online != null) return online.getGameProfile().getName();
        var cached = server.getProfileCache() == null ? java.util.Optional.<com.mojang.authlib.GameProfile>empty() : server.getProfileCache().get(player);
        return cached.map(com.mojang.authlib.GameProfile::getName).orElse("");
    }

    static Component render(MinecraftServer server, String kind) {
        var store = AscensionApi.store().orElse(null);
        return STUDIES.equals(kind) ? studies(server, store) : leaders(server, store);
    }

    private static Component studies(MinecraftServer server, com.cobbleascend.store.ProgressionStore store) {
        MutableComponent out = Component.empty().append(Component.literal("STUDIES IN PROGRESS").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));   // an empty root: the title's bold must not reach the rows
        if (store == null) return out.append(Component.literal("\nProgression is not running.").withStyle(ChatFormatting.GRAY));
        long now = System.currentTimeMillis();
        var rows = new ArrayList<com.cobbleascend.domain.v1.BenchStudies.Study>();
        var seen = new java.util.HashSet<UUID>();
        for (var site : BenchSites.of(server).all())
            for (var o : site.occupants()) if (seen.add(o.player())) store.researchStudy(o.player()).filter(s -> s.pokemon().equals(o.pokemon())).ifPresent(rows::add);
        rows.sort(Comparator.comparingLong(com.cobbleascend.domain.v1.BenchStudies.Study::endsMillis));      // the soonest to finish first
        if (rows.isEmpty()) return goal(out.append(Component.literal("\nNo studies right now.\nStart one at a Bench.").withStyle(ChatFormatting.GRAY)), now);
        for (int i = 0; i < Math.min(STUDY_ROWS, rows.size()); i++) {
            var s = rows.get(i);
            out.append(Component.literal("\n" + shortName(nameOf(server, s.player())) + " ").withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(FieldResearchRuntime.display(s.species()) + " ").withStyle(ChatFormatting.AQUA))
                    .append(s.finished(now) ? Component.literal("READY").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                            : Component.literal(ResearchBench.clock(s.remainingMillis(now))).withStyle(ChatFormatting.YELLOW));
        }
        if (rows.size() > STUDY_ROWS) out.append(Component.literal("\n+" + (rows.size() - STUDY_ROWS) + " more").withStyle(ChatFormatting.DARK_GRAY));
        return goal(out, now);
    }

    /** The day's goal under the studies: a progress line, the spotlight and the prize or the boost. */
    private static Component goal(MutableComponent out, long now) {
        var goal = ResearchGoal.current();
        if (goal == null) return out;
        var lines = ResearchGoal.lines(goal, now);
        out.append(Component.literal("\n"));
        for (int i = 0; i < lines.size(); i++) {
            var style = i == 0 ? (goal.complete() ? ChatFormatting.GREEN : ChatFormatting.AQUA) : i == 1 ? ChatFormatting.GOLD
                    : goal.boostActive(now) ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY;
            out.append(Component.literal("\n" + lines.get(i)).withStyle(style));
        }
        return out;
    }

    private static Component leaders(MinecraftServer server, ProgressionStore store) {
        MutableComponent out = Component.empty().append(Component.literal("TOP RESEARCHERS").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));   // an empty root: the title's bold must not reach the rows
        if (store == null) return out.append(Component.literal("\nProgression is not running.").withStyle(ChatFormatting.GRAY));
        var leaders = store.researchLeaders(ROWS);
        if (leaders.isEmpty()) return out.append(Component.literal("\nNobody has researched anything yet.").withStyle(ChatFormatting.GRAY));
        int rank = 0;
        for (var leader : leaders) {
            rank++;
            out.append(Component.literal("\n" + rank + ". ").withStyle(rankColour(rank)))
                    .append(Component.literal(shortName(nameOf(server, leader.player())) + " ").withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(String.format(Locale.ROOT, "%,d", leader.points())).withStyle(ChatFormatting.AQUA));
        }
        return out;
    }

    // ---- the display -------------------------------------------------------------------------------------------------------------------------

    /** About how many lines a display draws for this text: its own line breaks, plus one for every time a long line wraps. */
    static int lineCount(String text) {
        int lines = 0;
        for (var line : text.split("\n", -1)) lines += Math.max(1, (line.length() + LINE_CHARS - 1) / LINE_CHARS);
        return lines;
    }

    /** A text display grows upward from where it stands, so it is set half its own height below the panel's centre. */
    static double baseline(int lines) { return PANEL_CENTRE - lines * LINE_HEIGHT / 2; }

    private static void refreshAll(MinecraftServer server) {
        var cache = new java.util.HashMap<String, Component>();
        for (var site : new ArrayList<>(Sites.of(server).all())) {
            var level = server.getLevel(site.dimension());
            if (level == null || !level.isLoaded(site.pos())) continue;
            if (level.getNearestPlayer(site.pos().getX() + 0.5, site.pos().getY() + 0.5, site.pos().getZ() + 0.5, VIEW_DISTANCE, false) == null) continue;
            sync(level, site, cache.computeIfAbsent(site.kind(), k -> render(server, k)), false);
        }
    }

    private static List<Display.TextDisplay> displays(ServerLevel level, Site site) {
        var tag = TAG + "_at." + site.pos().getX() + "." + site.pos().getY() + "." + site.pos().getZ();
        var area = new AABB(site.pos()).inflate(1.5);
        return level.getEntitiesOfClass(Display.TextDisplay.class, area, e -> e.getTags().contains(tag));
    }

    private static void removeDisplays(ServerLevel level, Site site) { displays(level, site).forEach(Entity::discard); }

    private static void sync(ServerLevel level, Site site, Component text, boolean force) {
        String json = Component.Serializer.toJson(text, level.registryAccess());
        double y = site.pos().getY() + baseline(lineCount(text.getString()));
        var found = displays(level, site);
        for (int i = 1; i < found.size(); i++) found.get(i).discard();                              // one display per board
        if (found.isEmpty()) {
            spawn(level, site, json, y);
            return;
        }
        var display = found.get(0);
        var saved = display.saveWithoutId(new CompoundTag());
        if (!force && saved.getString("text").equals(json) && Math.abs(display.getY() - y) < 0.001) return;
        saved.putString("text", json);
        display.load(saved);
        display.setPos(display.getX(), y, display.getZ());
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }

    private static void spawn(ServerLevel level, Site site, String json, double y) {
        double rad = Math.toRadians(site.yaw());
        double out = 0.5 + 0.02;                                                                    // just off the panel's face
        var tag = new CompoundTag();
        var position = new ListTag();
        position.add(DoubleTag.valueOf(site.pos().getX() + 0.5 - Math.sin(rad) * out));
        position.add(DoubleTag.valueOf(y));
        position.add(DoubleTag.valueOf(site.pos().getZ() + 0.5 + Math.cos(rad) * out));
        tag.put("Pos", position);
        tag.put("Rotation", floats(site.yaw(), 0f));
        var tags = new ListTag();
        tags.add(StringTag.valueOf(TAG));
        tags.add(StringTag.valueOf(TAG + "_at." + site.pos().getX() + "." + site.pos().getY() + "." + site.pos().getZ()));
        tags.add(StringTag.valueOf(TAG + "_kind." + site.kind()));
        tag.put("Tags", tags);
        tag.putString("text", json);
        tag.putString("billboard", "fixed");
        tag.putString("alignment", "center");
        tag.putInt("background", 0);
        tag.putInt("line_width", 200);
        tag.putFloat("view_range", 0.5f);
        var scale = new CompoundTag();
        scale.put("translation", floats(0f, 0f, 0f));
        scale.put("scale", floats(1.0f, 1.0f, 1.0f));
        scale.put("left_rotation", floats(0f, 0f, 0f, 1f));
        scale.put("right_rotation", floats(0f, 0f, 0f, 1f));
        tag.put("transformation", scale);
        Entity entity = EntityType.TEXT_DISPLAY.create(level);
        if (entity == null) return;
        entity.load(tag);
        level.addFreshEntity(entity);
    }
}
