package com.ascensionlib.research;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every Research Bench placed in the world, saved with the world ({@code data/ascensionlib_benches.dat} in the overworld folder). A Bench is a
 * barrier block at its position plus display entities; this record is what makes that barrier a Bench. The occupant is the player whose study
 * the capsule shows (a study started at this Bench), with a picture of the studied Pokemon kept here so it shows while its owner is offline.
 */
public final class BenchSites extends SavedData {
    static final String NAME = "ascensionlib_benches";

    /** One Bench. {@code occupant} and {@code picture} are null when the capsule is empty. */
    public static final class Site {
        final ResourceKey<Level> dimension;
        final BlockPos pos;
        final UUID owner;
        final String ownerName;
        /** The way the Bench faces (degrees, the placer's view turned round), so its front and lamp face whoever placed it. */
        final float yaw;
        UUID occupant;
        UUID occupantPokemon;
        ItemStack picture = ItemStack.EMPTY;

        Site(ResourceKey<Level> dimension, BlockPos pos, UUID owner, String ownerName, float yaw) {
            this.yaw = yaw;
            this.dimension = dimension;
            this.pos = pos.immutable();
            this.owner = owner;
            this.ownerName = ownerName == null ? "" : ownerName;
        }

        public ResourceKey<Level> dimension() { return dimension; }
        public BlockPos pos() { return pos; }
        public UUID owner() { return owner; }
        public String ownerName() { return ownerName; }
        public UUID occupant() { return occupant; }
        public UUID occupantPokemon() { return occupantPokemon; }
        public float yaw() { return yaw; }
        public ItemStack picture() { return picture; }
        public String key() { return BenchSites.key(dimension, pos); }

        /** A Bench that is part of the world (the Professor's facility): no owner, so only an operator can pick it up. */
        public boolean landmark() { return com.ascensionlib.station.StationSites.LANDMARK_OWNER.equals(owner); }
    }

    private final Map<String, Site> sites = new LinkedHashMap<>();

    public BenchSites() {}

    static String key(ResourceKey<Level> dimension, BlockPos pos) {
        return dimension.location() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    public static BenchSites of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(BenchSites::new, BenchSites::load, null), NAME);
    }

    public Site at(ResourceKey<Level> dimension, BlockPos pos) { return sites.get(key(dimension, pos)); }

    /** The Bench with this {@link Site#key()}, or null when it was picked up. */
    public Site byKey(String key) { return key == null ? null : sites.get(key); }

    public Collection<Site> all() { return Collections.unmodifiableCollection(sites.values()); }

    /** The Bench whose capsule holds this player's study, if any. */
    public Site occupiedBy(UUID player) {
        for (var site : sites.values()) if (player.equals(site.occupant)) return site;
        return null;
    }

    Site add(ResourceKey<Level> dimension, BlockPos pos, UUID owner, String ownerName, float yaw) {
        var site = new Site(dimension, pos, owner, ownerName, yaw);
        sites.put(site.key(), site);
        setDirty();
        return site;
    }

    void remove(Site site) {
        if (sites.remove(site.key()) != null) setDirty();
    }

    void occupy(Site site, UUID player, UUID pokemon, ItemStack picture) {
        site.occupant = player;
        site.occupantPokemon = pokemon;
        site.picture = picture == null ? ItemStack.EMPTY : picture.copy();
        setDirty();
    }

    void vacate(Site site) {
        if (site.occupant == null && site.picture.isEmpty()) return;
        site.occupant = null;
        site.occupantPokemon = null;
        site.picture = ItemStack.EMPTY;
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var site : sites.values()) {
            var entry = new CompoundTag();
            entry.putString("dimension", site.dimension.location().toString());
            entry.putInt("x", site.pos.getX());
            entry.putInt("y", site.pos.getY());
            entry.putInt("z", site.pos.getZ());
            entry.putUUID("owner", site.owner);
            entry.putString("owner_name", site.ownerName);
            entry.putFloat("yaw", site.yaw);
            if (site.occupant != null) entry.putUUID("occupant", site.occupant);
            if (site.occupantPokemon != null) entry.putUUID("occupant_pokemon", site.occupantPokemon);
            if (!site.picture.isEmpty()) entry.put("picture", site.picture.save(registries));
            list.add(entry);
        }
        tag.put("benches", list);
        return tag;
    }

    static BenchSites load(CompoundTag tag, HolderLookup.Provider registries) {
        var out = new BenchSites();
        var list = tag.getList("benches", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            var location = ResourceLocation.tryParse(entry.getString("dimension"));
            if (location == null || !entry.hasUUID("owner")) continue;                          // a damaged entry: skip it rather than fail the world
            var site = new Site(ResourceKey.create(Registries.DIMENSION, location), new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z")),
                    entry.getUUID("owner"), entry.getString("owner_name"), entry.getFloat("yaw"));
            if (entry.hasUUID("occupant")) site.occupant = entry.getUUID("occupant");
            if (entry.hasUUID("occupant_pokemon")) site.occupantPokemon = entry.getUUID("occupant_pokemon");
            if (entry.contains("picture", Tag.TAG_COMPOUND)) site.picture = ItemStack.parseOptional(registries, entry.getCompound("picture"));
            out.sites.put(site.key(), site);
        }
        return out;
    }
}
