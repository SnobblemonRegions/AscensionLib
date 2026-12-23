package com.ascensionlib.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** How what lives on a torn Charter is written down. Pure. */
final class TornRoll {
    private TornRoll() {}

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
