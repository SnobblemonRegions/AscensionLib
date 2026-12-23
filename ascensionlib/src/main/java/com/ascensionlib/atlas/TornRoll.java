package com.ascensionlib.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Random;

/** What may live on a torn Charter, at which levels, and how a roll is written down. Pure. */
final class TornRoll {
    static final int WILDS = 6;
    /** Ordinary Pokemon at their first stage. */
    static final List<String> WILD = List.of("hoppip", "oddish", "bellsprout", "sunkern", "seedot", "lotad", "cherubi", "budew", "skiddo", "bounsweet",
            "fomantis", "gossifleur", "paras", "caterpie", "sewaddle", "combee");
    static final List<String> PRIZE = List.of("shroomish", "petilil", "cottonee", "foongus", "applin", "capsakid", "smoliv", "deerling");

    private TornRoll() {}

    /** Two to five below the player's level cap, so it can join their team at once. */
    static int level(int cap, Random random) { return Math.max(1, cap - 2 - random.nextInt(4)); }

    static int prizeLevel(int cap) { return Math.max(1, cap - 2); }

    /** The wilds in order, and the prize last. */
    static String write(List<byte[]> pokemon) {
        var list = new JsonArray();
        for (var one : pokemon) list.add(Base64.getEncoder().encodeToString(one));
        var out = new JsonObject();
        out.addProperty("v", 1);
        out.add("pokemon", list);
        return out.toString();
    }

    static List<byte[]> read(String contents) {
        var out = new ArrayList<byte[]>();
        for (var one : JsonParser.parseString(contents).getAsJsonObject().getAsJsonArray("pokemon")) out.add(Base64.getDecoder().decode(one.getAsString()));
        if (out.size() < 2) throw new IllegalStateException("A torn Charter holds more than " + out.size());
        return out;
    }
}
