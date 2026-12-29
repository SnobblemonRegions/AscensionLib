package com.ascensionlib.season;

import com.ascensionlib.AscensionLib;
import com.ascensionlib.season.SeasonConfig.Spot;
import com.cobbleascend.domain.v1.SeasonRules.Places;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The config's marks, lanterns and baskets: which can really be used, and which are missing. The goals follow what is there, so a forgotten place
 * never stops a player, and staff are told what to add.
 */
public final class SeasonSpots {
    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);
    private static final Places NONE = new Places(0, 0);

    /** {@code missing} holds one line for each thing staff should put right. */
    record Report(Places places, List<String> missing) {}

    private static volatile Report current = new Report(NONE, List.of());
    /** Places where nothing stood when their ground was last loaded. */
    private static final Set<Spot> EMPTY = new HashSet<>();

    private SeasonSpots() {}

    public static Places now() { return current.places(); }
    static List<String> missing() { return current.missing(); }

    /** Looks again; true when the goals changed. The log hears of missing places when the list changes. */
    static boolean refresh(MinecraftServer server) {
        var was = current;
        var is = look(SeasonConfig.current(), spot -> there(server, spot));
        current = is;
        if (!is.missing().isEmpty() && !is.missing().equals(was.missing()))
            LOG.warn("The season runs with places missing (config/ascensionlib-season.json); its goals are made smaller to fit:\n{}", String.join("\n", is.missing()));
        return !is.places().equals(was.places());
    }

    static void clear() { current = new Report(NONE, List.of()); EMPTY.clear(); }

    /** Its world exists, and a block stood there when the ground was last loaded; nothing is loaded for this. */
    private static boolean there(MinecraftServer server, Spot spot) {
        var at = BlockPos.containing(spot.x(), spot.y(), spot.z());
        for (var level : server.getAllLevels()) {
            if (!level.dimension().location().toString().equals(spot.dimension())) continue;
            if (level.isLoaded(at)) { if (level.getBlockState(at).isAir()) EMPTY.add(spot); else EMPTY.remove(spot); }
            return !EMPTY.contains(spot);
        }
        return false;
    }

    static Report look(SeasonConfig config, Predicate<Spot> there) {
        var missing = new ArrayList<String>();
        int marks = count("marks", config, config.marks(), Places.MOST_MARKS, there, missing, "without any, their challenge is left out");
        int lanterns = count("lanterns", config, config.lanterns(), Places.MOST_LANTERNS, there, missing, "without any, chapter 4 asks for nights instead");
        if (config.on("baskets") && config.baskets().stream().noneMatch(there)) missing.add("baskets: none can be used, so the first lamp's treat is missing");
        return new Report(new Places(marks, lanterns), List.copyOf(missing));
    }

    private static int count(String kind, SeasonConfig config, List<Spot> spots, int wanted, Predicate<Spot> there, List<String> missing, String note) {
        if (!config.on(kind)) { missing.add(kind + ": switched off; " + note); return 0; }
        Map<String, String> byPlace = new HashMap<>();              // as a click finds them: one block is one place
        var problems = new ArrayList<String>();
        var ids = new HashSet<String>();
        for (var spot : spots) {
            String at = BlockPos.containing(spot.x(), spot.y(), spot.z()).toShortString().replace(",", "") + " in " + spot.dimension();
            if (!there.test(spot)) { problems.add("  " + spot.id() + ": nothing to click at " + at); continue; }
            if (!ids.add(spot.id())) problems.add("  " + spot.id() + ": this id is used twice and counts once");
            if (byPlace.put(at, spot.id()) != null) problems.add("  " + spot.id() + ": another one is at " + at + " already");
        }
        int usable = new HashSet<>(byPlace.values()).size();
        if (usable < wanted) missing.add(kind + ": " + usable + " of " + wanted + "; " + note);
        missing.addAll(problems);
        return usable;
    }
}
