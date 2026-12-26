package com.ascensionlib.station;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every placed Reclaimer and Wager Altar, saved with the world ({@code data/ascensionlib_stations.dat} in the overworld folder). A station is a barrier
 * block at its position dressed by {@link StationDisplays}; this record is what makes that barrier a station of its {@link Station kind}. The Research
 * Bench keeps its own record ({@code BenchSites}), so the two never mix.
 */
public final class StationSites extends SavedData {
    static final String NAME = "ascensionlib_stations";

    /** One placed station. {@code portal} is where an Atlas raises its portals and {@code portalFacing} their front, or both null to stand beside it. */
    public record Site(Station kind, ResourceKey<Level> dimension, BlockPos pos, UUID owner, String ownerName, float yaw, BlockPos portal, Direction portalFacing) {
        public String key() { return StationSites.key(dimension, pos); }
        /** A station that is part of the world (the Wishing Shrine's Altar, the Professor's Desk): no owner, so only an operator can remove it. */
        public boolean landmark() { return LANDMARK_OWNER.equals(owner); }
    }

    /** The owner of a landmark station (no player has this id). */
    public static final UUID LANDMARK_OWNER = new UUID(0L, 0L);

    private final Map<String, Site> sites = new LinkedHashMap<>();

    public StationSites() {}

    static String key(ResourceKey<Level> dimension, BlockPos pos) {
        return dimension.location() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    public static StationSites of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(StationSites::new, StationSites::load, null), NAME);
    }

    public Site at(ResourceKey<Level> dimension, BlockPos pos) { return sites.get(key(dimension, pos)); }

    /** The station with this {@link Site#key()}, or null when it was picked up. */
    public Site byKey(String key) { return key == null ? null : sites.get(key); }

    public Collection<Site> all() { return Collections.unmodifiableCollection(sites.values()); }

    /** How many stations of this kind the player has placed. */
    int ownedBy(UUID player, Station kind) {
        int n = 0;
        for (var site : sites.values()) if (site.kind() == kind && site.owner().equals(player)) n++;
        return n;
    }

    Site add(Station kind, ResourceKey<Level> dimension, BlockPos pos, UUID owner, String ownerName, float yaw) {
        var site = new Site(kind, dimension, pos.immutable(), owner, ownerName == null ? "" : ownerName, yaw, null, null);
        sites.put(site.key(), site);
        setDirty();
        return site;
    }

    /** Sets where this Atlas raises its portals from now on; null puts them back beside it. */
    public void setPortal(Site site, BlockPos portal, Direction facing) {
        if (!sites.containsKey(site.key())) return;
        sites.put(site.key(), new Site(site.kind(), site.dimension(), site.pos(), site.owner(), site.ownerName(), site.yaw(),
                portal == null ? null : portal.immutable(), portal == null ? null : facing));
        setDirty();
    }

    void remove(Site site) {
        if (sites.remove(site.key()) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var site : sites.values()) {
            var entry = new CompoundTag();
            entry.putString("kind", site.kind().id);
            entry.putString("dimension", site.dimension().location().toString());
            entry.putInt("x", site.pos().getX());
            entry.putInt("y", site.pos().getY());
            entry.putInt("z", site.pos().getZ());
            entry.putUUID("owner", site.owner());
            entry.putString("owner_name", site.ownerName());
            entry.putFloat("yaw", site.yaw());
            if (site.portal() != null) {
                entry.putLong("portal", site.portal().asLong());
                entry.putInt("portal_facing", site.portalFacing().get2DDataValue());
            }
            list.add(entry);
        }
        tag.put("stations", list);
        return tag;
    }

    static StationSites load(CompoundTag tag, HolderLookup.Provider registries) {
        var out = new StationSites();
        var list = tag.getList("stations", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            var location = ResourceLocation.tryParse(entry.getString("dimension"));
            var kind = Station.byId(entry.getString("kind"));
            if (location == null || kind == null || !entry.hasUUID("owner")) continue;           // a damaged entry: skip it rather than fail the world
            var site = new Site(kind, ResourceKey.create(Registries.DIMENSION, location), new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z")),
                    entry.getUUID("owner"), entry.getString("owner_name"), entry.getFloat("yaw"),
                    entry.contains("portal") ? BlockPos.of(entry.getLong("portal")) : null,
                    entry.contains("portal") ? Direction.from2DDataValue(entry.getInt("portal_facing")) : null);
            out.sites.put(site.key(), site);
        }
        return out;
    }
}
