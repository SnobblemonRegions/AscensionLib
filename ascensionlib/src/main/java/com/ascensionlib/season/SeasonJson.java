package com.ascensionlib.season;

import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonDates.Moment;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.store.SeasonView;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.List;

/** The season as the pages read it. Field names are a contract with the other mods (docs/SEASON.md): add, never rename. */
final class SeasonJson {
    static final String SEASON = "fallen_star";
    private static final Gson GSON = new Gson();

    /** What other parts of the library add to a player's view; {@code places} is null while there are none, and the ending stays hidden until {@code shows} says that it is told. */
    record Extras(int cap, Object torn, Object firstCharter, String keeperPick, List<String> keepersMet, SeasonRules.Places goals,
                  JsonArray places, Finale.Shows shows) {}

    private SeasonJson() {}

    /** {@code ended}: the ending is written; once it is told as well it can be seen again from the finale's Sunday on. */
    static JsonObject calendar(SeasonDates dates, Instant now, boolean ended, Finale.Shows shows) {
        var out = new JsonObject();
        int day = dates.day(now);
        out.addProperty("season", SEASON);
        out.addProperty("phase", dates.phase(now).id());
        out.addProperty("week", dates.week(now));
        out.addProperty("day", day < 0 ? 0 : day % 7 + 1);
        out.addProperty("startsAt", dates.opening().toEpochMilli());
        out.addProperty("endsAt", dates.end().toEpochMilli());
        out.addProperty("lastMeteorAt", dates.lastMeteor().toEpochMilli());
        out.addProperty("finaleAt", shows.first());
        out.addProperty("encoreAt", shows.second());
        out.addProperty("replayAt", ended && shows.told() ? dates.replay().toEpochMilli() : 0);
        out.addProperty("hookAt", Math.max(dates.hook().toEpochMilli(), shows.second() + 3_600_000));     // never during the second show
        return out;
    }

    static JsonObject view(SeasonDates dates, Moment moment, Instant now, SeasonView player, Extras extras) {
        var world = player.world();
        var out = new JsonObject();
        out.add("calendar", calendar(dates, now, !world.ending().isEmpty(), extras.shows()));
        out.addProperty("cap", extras.cap());
        out.addProperty("badges", player.counts().getOrDefault(SeasonRules.BADGE_CHALLENGE, 0));
        out.addProperty("joinedWeek", player.joinedWeek());

        var challenges = new JsonArray();
        for (var challenge : SeasonRules.CHALLENGES) {
            if (extras.goals().target(challenge) == 0) continue;            // it cannot be done here, so it is not one of them
            var row = new JsonObject();
            row.addProperty("id", challenge.id());
            row.addProperty("group", challenge.group());
            row.addProperty("count", player.counts().getOrDefault(challenge.id(), 0));
            row.addProperty("goal", extras.goals().target(challenge));
            row.addProperty("done", player.done().contains(challenge.id()));
            row.addProperty("open", moment.counting() && SeasonRules.counts(challenge, moment.week()));
            row.addProperty("opensWeek", challenge.opensWeek());
            challenges.add(row);
        }
        out.add("challenges", challenges);
        out.addProperty("done", player.done().size());
        out.addProperty("total", extras.goals().challenges());

        var steps = new JsonArray();
        for (int step : SeasonRules.STEPS) {
            var gift = player.gifts().stream().filter(g -> g.gift().equals("step:" + step)).findFirst();
            var row = new JsonObject();
            row.addProperty("at", step);
            row.addProperty("need", Math.min(step, extras.goals().challenges()));
            row.addProperty("earned", gift.isPresent());
            row.addProperty("claimed", gift.map(SeasonView.Gift::claimed).orElse(false));
            row.addProperty("handed", gift.map(SeasonView.Gift::handed).orElse(false));
            steps.add(row);
        }
        out.add("steps", steps);

        var roads = new JsonObject();
        player.counts().forEach((id, count) -> { if (id.startsWith("road_")) roads.addProperty(id, count); });
        out.add("roads", roads);

        var light = new JsonObject();
        light.addProperty("today", player.lightToday());
        light.addProperty("dayLimit", SeasonRules.dayLimit(moment.lightDay()));
        light.addProperty("total", player.lightTotal());
        long day = 86_400_000L;
        light.addProperty("resetsAt", (Math.floorDiv(now.toEpochMilli(), day) + 1) * day);
        light.addProperty("needed", needed(world));
        out.add("light", light);
        out.add("lamps", lamps(world, moment));
        out.addProperty("ending", extras.shows().told() ? world.ending() : "");

        var chapters = new JsonArray();
        for (var chapter : SeasonRules.CHAPTERS) {
            var mine = player.chapters().get(chapter.id());
            var row = new JsonObject();
            row.addProperty("id", chapter.id());
            row.addProperty("open", world.openChapters().contains(chapter.id()));
            row.addProperty("count", mine == null ? 0 : mine.count());
            row.addProperty("goal", extras.goals().goal(chapter));
            if (chapter.id().equals(SeasonRules.Places.LANTERNS)) row.addProperty("way", extras.goals().lanterns() == 0 ? "night" : "lanterns");
            row.addProperty("done", mine != null && mine.done());
            row.addProperty("paid", mine != null && mine.paid());
            row.addProperty("begun", mine != null);
            chapters.add(row);
        }
        out.add("chapters", chapters);
        out.addProperty("chapter", player.chapter());
        out.add("torn", json(extras.torn()));
        out.add("firstCharter", json(extras.firstCharter()));
        out.addProperty("keeperPick", extras.keeperPick());
        out.add("keepersMet", json(extras.keepersMet()));
        if (extras.places() != null) out.add("places", extras.places());
        return out;
    }

    private static JsonElement json(Object value) { return GSON.toJsonTree(value); }

    /** The light still missing for every lamp whose goal is known. */
    static long needed(SeasonView.World world) {
        long sum = -world.pool();
        for (var lamp : world.lamps().values()) if (lamp.litAt() == 0) sum += lamp.goal();
        return Math.max(0, sum);
    }

    static JsonArray lamps(SeasonView.World world, Moment moment) {
        var out = new JsonArray();
        int next = world.next();
        for (var lamp : SeasonRules.LAMPS) {
            int n = lamp.number();
            long goal = world.goal(n);
            boolean lit = world.lit(n);
            // the oldest dark lamp drinks; what it cannot hold waits for the next one
            long light = lit ? goal : n != next ? 0 : goal > 0 ? Math.min(goal, world.pool()) : world.pool();
            var row = new JsonObject();
            row.addProperty("n", n);
            row.addProperty("goal", goal);
            row.addProperty("light", light);
            row.addProperty("lit", lit);
            row.addProperty("litAt", lit ? world.lamps().get(n).litAt() : 0);
            row.addProperty("opensWeek", lamp.storyDay() / 7 + 1);
            row.addProperty("pace", SeasonRules.pace(lamp, goal, light, lit, moment.dayPart()).id());
            out.add(row);
        }
        return out;
    }
}
