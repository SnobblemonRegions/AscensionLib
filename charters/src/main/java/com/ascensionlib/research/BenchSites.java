package com.ascensionlib.research;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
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
 * barrier block at its position plus display entities; this record is what makes that barrier a Bench. A Bench has no limit on the studies started at
 * it (every trainer has one study, and the facility has only a few Benches): its capsule shows them in turn, each with a picture of the studied
 * Pokemon kept here so it shows while its owner is offline.
 */
public final class BenchSites extends SavedData {
    static final String NAME = "ascensionlib_benches";

    /** A study started at a Bench: whose it is, which Pokemon, and the capsule's picture of it. */
    public record Occupant(UUID player, UUID pokemon, ItemStack picture) {}

    /** One Bench. {@code occupants} is empty when the capsule is empty. */
    public static final class Site {
        final ResourceKey<Level> dimension;
        final BlockPos pos;
        final UUID owner;
        final String ownerName;
        /** The way the Bench faces (degrees, the placer's view turned round), so its front and lamp face whoever placed it. */
        final float yaw;
        final List<Occupant> occupants = new ArrayList<>();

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
        /** The studies shown here, oldest first. */
        public List<Occupant> occupants() { return Collections.unmodifiableList(occupants); }
        /** This player's study if it was started here, else null. */
        public Occupant occupantOf(UUID player) {
            for (var o : occupants) if (o.player().equals(player)) return o;
            return null;
        }
        public float yaw() { return yaw; }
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

    /** The Bench whose capsule shows this player's study, if any. */
    public Site occupiedBy(UUID player) {
        for (var site : sites.values()) if (site.occupantOf(player) != null) return site;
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

    /** Shows this player's study at {@code site} (replacing any other of theirs shown there). */
    void occupy(Site site, UUID player, UUID pokemon, ItemStack picture) {
        site.occupants.removeIf(o -> o.player().equals(player));
        site.occupants.add(new Occupant(player, pokemon, picture == null ? ItemStack.EMPTY : picture.copy()));
        setDirty();
    }

    /** Stops showing this player's study at {@code site}; whether it was shown. */
    boolean vacate(Site site, UUID player) {
        boolean gone = site.occupants.removeIf(o -> o.player().equals(player));
        if (gone) setDirty();
        return gone;
    }

    /** Stops showing the studies that match; whether any did. */
    boolean vacateIf(Site site, Predicate<Occupant> ended) {
        boolean gone = site.occupants.removeIf(ended);
        if (gone) setDirty();
        return gone;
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
            var shown = new ListTag();
            for (var o : site.occupants) {
                var one = new CompoundTag();
                one.putUUID("player", o.player());
                one.putUUID("pokemon", o.pokemon());
                if (!o.picture().isEmpty()) one.put("picture", o.picture().save(registries));
                shown.add(one);
            }
            if (!shown.isEmpty()) entry.put("occupants", shown);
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
            var shown = entry.getList("occupants", Tag.TAG_COMPOUND);
            for (int j = 0; j < shown.size(); j++) {
                var one = shown.getCompound(j);
                if (!one.hasUUID("player") || !one.hasUUID("pokemon")) continue;
                site.occupants.add(new Occupant(one.getUUID("player"), one.getUUID("pokemon"),
                        one.contains("picture", Tag.TAG_COMPOUND) ? ItemStack.parseOptional(registries, one.getCompound("picture")) : ItemStack.EMPTY));
            }
            if (shown.isEmpty() && entry.hasUUID("occupant") && entry.hasUUID("occupant_pokemon"))           // a world saved before Benches could show several studies
                site.occupants.add(new Occupant(entry.getUUID("occupant"), entry.getUUID("occupant_pokemon"),
                        entry.contains("picture", Tag.TAG_COMPOUND) ? ItemStack.parseOptional(registries, entry.getCompound("picture")) : ItemStack.EMPTY));
            out.sites.put(site.key(), site);
        }
        return out;
    }
}
