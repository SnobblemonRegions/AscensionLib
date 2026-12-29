package com.ascensionlib.battle;

import com.cobbleascend.domain.v1.BattleFx;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * How a Charter's boss fights, written on the Pokemon itself just before a battle and sent to {@code ascension-fx.js} (applyBoss) by
 * {@link AscensionBattles}. {@code stars} is how many are still lit, 0 for a boss without a crown (the hunter), which has only the hide.
 */
public record BossCrown(int stars, List<String> guards, boolean winded) {
    public static final int STARS = 3;
    /** The most of a boss's health one move may take, in percent. */
    public static final int HIDE = 12;
    private static final String KEY = "ascensionlib_boss";
    /** What the module says when a star goes out, with the move type the boss learned from it if a move put it out. */
    private static final Pattern STAR_OUT = Pattern.compile("^\\|-message\\|(.+)'s crown loses a star!(?: It guards against (.+) moves from now on\\.)?$");

    public BossCrown { guards = List.copyOf(guards); }

    /** A star that went out: {@code learned} is a move type, or "" when no move did it. */
    public record StarOut(String learned) {}

    /** The star this line of the battle's log puts out, or null. */
    public static StarOut starOut(String line) {
        var match = line == null ? null : STAR_OUT.matcher(line.strip());
        return match == null || !match.matches() ? null : new StarOut(match.group(2) == null ? "" : match.group(2));
    }

    public void mark(Pokemon pokemon) {
        var tag = new CompoundTag();
        tag.putInt("stars", stars);
        tag.putBoolean("winded", winded);
        var types = new ListTag();
        guards.forEach(type -> types.add(StringTag.valueOf(type)));
        tag.put("guards", types);
        pokemon.getPersistentData().put(KEY, tag);
    }

    /** What this Pokemon was marked with, or null when it is no boss. */
    static BossCrown of(Pokemon pokemon) {
        var data = pokemon.getPersistentData();
        if (!data.contains(KEY, Tag.TAG_COMPOUND)) return null;
        var tag = data.getCompound(KEY);
        var guards = new ArrayList<String>();
        for (var type : tag.getList("guards", Tag.TAG_STRING)) guards.add(type.getAsString());
        return new BossCrown(Math.clamp(tag.getInt("stars"), 0, STARS), guards, tag.getBoolean("winded"));
    }

    List<BattleFx.Effect> effects() {
        var out = new ArrayList<BattleFx.Effect>();
        out.add(new BattleFx.Effect("boss_hide", HIDE, null));
        if (stars == 0) return out;
        out.add(new BattleFx.Effect("crown", stars, null));
        for (var type : guards) out.add(new BattleFx.Effect("crown_guard", 1, type));
        if (winded) out.add(new BattleFx.Effect("crown_winded", 1, null));
        return out;
    }
}
