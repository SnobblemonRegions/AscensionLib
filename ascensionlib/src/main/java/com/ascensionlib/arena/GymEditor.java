package com.ascensionlib.arena;

import com.ascensionlib.AscensionApi;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.server.level.ServerPlayer;

/** One player's open gym editor: what they have changed and not saved yet. */
final class GymEditor {
    static final List<String> TABS = List.of("style", "layout", "court", "decor", "badge");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9 '!.\\-]{0,17}");
    private static final int UNDO = 40;
    static final Map<String, String> TITLES = Map.ofEntries(Map.entry("flowers", "Flowers"), Map.entry("tree", "Blossom"), Map.entry("palm", "Palm"), Map.entry("pine", "Fir"), Map.entry("cactus", "Cactus"),
            Map.entry("mushroom", "Mushroom"), Map.entry("bonsai", "Bonsai"), Map.entry("coral", "Coral"), Map.entry("torch", "Torch"), Map.entry("campfire", "Campfire"), Map.entry("lantern", "Lamp"),
            Map.entry("rocks", "Lava"), Map.entry("ice", "Ice"), Map.entry("geode", "Crystal"), Map.entry("fountain", "Fountain"), Map.entry("sword", "Sword"), Map.entry("statue", "Statue"),
            Map.entry("trophy", "Trophy"), Map.entry("flag", "Flag"), Map.entry("chest", "Treasure"), Map.entry("snowman", "Snowman"), Map.entry("pumpkin", "Pumpkin"), Map.entry("gifts", "Gifts"),
            Map.entry("balloons", "Balloons"), Map.entry("cake", "Cake"), Map.entry("candy", "Candy"), Map.entry("teddy", "Teddy"), Map.entry("duck", "Duck"), Map.entry("speaker", "Speaker"),
            Map.entry("totem", "Totem"), Map.entry("rocket", "Rocket"));

    private final UUID player;
    private final String usual;
    private final Deque<OwnGym> before = new ArrayDeque<>();
    private OwnGym gym, saved;
    private String name, tab = "decor", page = "nature";
    private int spot;
    boolean naming, leaving;

    GymEditor(ServerPlayer player) {
        this.player = player.getUUID();
        usual = usual(player.getGameProfile().getName());
        var row = AscensionApi.store().flatMap(store -> store.arenaGym(this.player));
        saved = row.map(r -> OwnGym.load(r.gym())).orElse(null);
        gym = saved == null ? OwnGym.fresh() : saved;
        name = row.map(r -> r.name()).filter(n -> !n.isEmpty()).orElse(usual);
        page = pageOf(gym.decor().getFirst());
    }

    static String usual(String player) { return player + "'s Gym"; }

    /** The saved gym of a player as the client draws it, with its name for the big screen; null for none. */
    static JsonObject of(UUID player, String playerName) {
        var row = AscensionApi.store().flatMap(store -> store.arenaGym(player)).orElse(null);
        var gym = row == null ? null : OwnGym.load(row.gym());
        return gym == null ? null : named(gym, row.name().isEmpty() ? usual(playerName) : row.name());
    }

    private static JsonObject named(OwnGym gym, String name) {
        var o = gym.picture(-1);
        o.addProperty("name", name);
        return o;
    }

    private static String pageOf(String piece) { return OwnGym.PAGES.stream().filter(p -> OwnGym.CATALOGUE.get(p).contains(piece)).findFirst().orElse("nature"); }

    private void change(OwnGym next) {
        if (next.equals(gym)) return;
        before.push(gym);
        if (before.size() > UNDO) before.removeLast();
        gym = next;
        spot = Math.min(spot, gym.spots() - 1);
    }

    void tab(String next) { if (TABS.contains(next)) tab = next; }

    void page(String next) { if (OwnGym.PAGES.contains(next)) page = next; }

    /** A press on a spot opens the decorations, on the page of what stands there. */
    void spot(int next) {
        if (next < 0 || next >= gym.spots()) return;
        spot = next;
        tab = "decor";
        if (!gym.decor().get(spot).isEmpty()) page = pageOf(gym.decor().get(spot));
    }

    void style(String next) { change(gym.style(next)); }

    void layout(int next) { change(gym.layout(next)); }

    void paint(int part, int colour) { change(gym.paint(part, colour)); }

    void put(String piece) { change(gym.put(spot, piece)); }

    /** The chosen piece on every spot. */
    void everywhere() {
        var next = gym;
        for (int i = 0; i < gym.spots(); i++) next = next.put(i, gym.decor().get(spot));
        change(next);
    }

    void badge(String next) { change(gym.badge(next)); }

    void surprise(java.util.random.RandomGenerator random) { change(OwnGym.surprise(random)); }

    void undo() {
        if (before.isEmpty()) return;
        gym = before.pop();
        spot = Math.min(spot, gym.spots() - 1);
    }

    /** Returns why not, or "". The name is kept at once: it is no part of the picture. */
    String name(String next) {
        String word = next.strip().replaceAll(" +", " ");
        if (!word.isEmpty() && !NAME.matcher(word).matches()) return "Use up to 18 letters and numbers.";
        naming = false;
        name = word.isEmpty() ? usual : word;
        AscensionApi.store().ifPresent(store -> store.arenaGymName(player, word.isEmpty() || word.equals(usual) ? "" : word, System.currentTimeMillis()));
        return "";
    }

    boolean save() {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return false;
        store.arenaGym(player, gym.save(), System.currentTimeMillis());
        saved = gym;
        return true;
    }

    boolean dirty() { return !gym.equals(saved) && !(saved == null && gym.equals(OwnGym.fresh())); }

    JsonObject picture() { return named(gym, name); }

    // ------------------------------------------------------------------ what the page shows
    record Card(String id, String art, String name, boolean on) {}
    /** {@code at}: which spot of the layout each place is; -1 where the layout has nothing. */
    record Shown(String picture, String name, String owner, boolean naming, boolean leaving, String tab, String page, String style, int layout, List<Integer> paint, String badge, int spot, int spotNo,
                 boolean filled, Map<String, Integer> at, List<Integer> dots, List<Card> cards, boolean undo, boolean dirty) {}

    Shown shown() {
        var at = new LinkedHashMap<String, Integer>();
        String letters = OwnGym.LAYOUTS.get(gym.layout());
        for (String all : OwnGym.LAYOUTS) for (int i = 0; i < all.length(); i++) at.put(all.substring(i, i + 1), -1);
        for (int i = 0; i < letters.length(); i++) at.put(letters.substring(i, i + 1), i);
        var dots = new ArrayList<Integer>();
        for (int i = 0; i < letters.length(); i++) dots.add(i);
        var cards = new ArrayList<Card>();
        String here = gym.decor().get(spot);
        cards.add(new Card("", "", "Empty", here.isEmpty()));
        for (String piece : OwnGym.CATALOGUE.get(page)) cards.add(new Card(piece, piece.equals("flag") ? "flag." + gym.badge() : piece, TITLES.get(piece), piece.equals(here)));
        return new Shown(gym.picture(tab.equals("decor") ? spot : -1).toString(), name, player.toString(), naming, leaving, tab, page, gym.style(), gym.layout(), gym.paint(), gym.badge(), spot, spot + 1,
                !here.isEmpty(), at, dots, cards, !before.isEmpty(), dirty());
    }
}
