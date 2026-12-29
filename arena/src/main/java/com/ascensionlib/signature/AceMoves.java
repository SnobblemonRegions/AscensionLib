package com.ascensionlib.signature;

import com.cobbleascend.domain.v1.SignatureMoves;
import com.cobbleascend.domain.v1.SignatureNames;
import com.cobbleascend.store.ProgressionStore.CustomMove;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * Signature moves in The Arena (docs/gym-league): the one a player makes for their Ace there, whatever its level, and the ones gym leaders bring. Neither is
 * ever on a real Pokemon: they are put on the copies that fight.
 */
public final class AceMoves {
    /** How many Arena moves a player keeps, each for another Pokemon. */
    static final int MOST = 6;
    /** Numbers of the leaders' moves: below the players' and far above the official ones. */
    private static final int FIRST_HOUSE = 19_001;

    /** What a page says about a move. {@code real}: the Pokemon knows it everywhere. {@code ready}: false when it is not among its four moves. {@code off}: staff took it down. */
    public record Shown(String name, String type, String kind, int power, int accuracy, boolean attack, boolean sure, List<Part> parts, String instead, boolean real, boolean ready, boolean off) {}
    public record Part(String icon, String word, String name, boolean bad) {}

    /** What the builder asks The Arena. */
    public interface Host {
        /** Why this Pokemon's move for The Arena cannot be made or changed now, or "". */
        String closed(ServerPlayer player, UUID pokemon);
        /** Whether it is the Ace of a run that has begun, so that its move is settled until the run ends. */
        boolean settled(ServerPlayer player, UUID pokemon);
        /** The player's Pokemon, wherever they keep it. */
        Pokemon find(ServerPlayer player, UUID pokemon);
        /** Shows The Arena's page again. */
        void back(ServerPlayer player);
    }

    static Host host;
    private static final List<SignatureBook.Entry> HOUSE = new ArrayList<>();

    private AceMoves() {}

    public static void host(Host arena) { host = arena; }

    /** Adds a gym leader's move. Call before the server starts. The name must be one of {@link SignatureNames#HOUSE}. */
    public static void house(String name, SignatureMoves.Spec spec, String script) {
        HOUSE.add(new SignatureBook.Entry(new CustomMove(FIRST_HOUSE + HOUSE.size(), new UUID(0, 0), null, name, spec.encode(), script, "", false, false, false, 0, 0), spec, null, true));
    }

    static List<SignatureBook.Entry> house() { return HOUSE; }

    /** The builder for The Arena, on this Pokemon. */
    public static boolean open(ServerPlayer player, Pokemon ace) { return SignatureWeb.openArena(player, ace); }

    /** The move this Pokemon brings to The Arena: its own custom move if it knows one, else the one made for The Arena; null for none. */
    public static Shown of(UUID player, Pokemon ace) {
        var real = SignatureBook.known(ace);
        if (real != null) return shown(real, "", true, SignatureBook.slotOf(ace.getMoveSet(), real.id()) >= 0);
        var made = SignatureBook.arena(player, ace);
        if (made == null) return null;
        int at = place(ace, made.row.replaced());
        var before = ace.getMoveSet().get(at);
        return shown(made, before == null ? "" : before.getDisplayName().getString(), false, true);
    }

    public static Shown of(String house) { return shown(SignatureBook.named(house), "", true, true); }

    private static Shown shown(SignatureBook.Entry e, String instead, boolean real, boolean ready) {
        var s = e.spec;
        return new Shown(e.row.name(), s.type(), SignatureWeb.kindIcon(s.kind()), s.power(), s.accuracy(), s.kind() != SignatureMoves.Kind.STATUS, SignatureMoves.targetsSelf(s), parts(s), instead, real, ready, e.row.disabled());
    }

    static List<Part> parts(SignatureMoves.Spec s) {
        var out = new ArrayList<Part>();
        if (s.priority() > 0) out.add(new Part("x_first", "First!", "Always moves first.", false));
        for (var x : s.extras()) out.add(new Part("x_" + SignatureWeb.icon(x), SignatureWeb.word(x), x.label, false));
        for (var x : s.flaws()) out.add(new Part("x_" + SignatureWeb.icon(x), SignatureWeb.word(x), x.label, true));
        return out;
    }

    /** Puts the Ace's move for The Arena on the copy that fights. Nothing happens when the Pokemon knows a custom move or staff took this one down. */
    public static void bring(UUID player, Pokemon ace, Pokemon copy) {
        if (SignatureBook.known(ace) != null) return;
        var made = SignatureBook.arena(player, ace);
        if (made != null && !made.row.disabled()) give(copy, made, made.row.replaced());
    }

    /** Puts a leader's move on a copy, in place of the move named. */
    public static void give(Pokemon copy, String house, String instead) {
        var entry = SignatureBook.named(house);
        if (entry != null) give(copy, entry, instead);
    }

    private static void give(Pokemon copy, SignatureBook.Entry entry, String instead) { copy.getMoveSet().setMove(place(copy, instead), entry.template.create()); }

    /** The slot of the move it replaces; when that is forgotten an empty one, or else the last. */
    static int place(Pokemon pokemon, String instead) {
        var set = pokemon.getMoveSet();
        int at = instead.isEmpty() ? -1 : SignatureBook.slotOf(set, instead);
        for (int i = 0; i < 4 && at < 0; i++) if (set.get(i) == null) at = i;
        return at < 0 ? 3 : at;
    }

    /** Whether using this move costs the next turn, so that it hits half as often as its power says. */
    public static boolean rests(String move) {
        var entry = SignatureBook.byId(move);
        return entry != null && entry.spec.flaws().contains(SignatureMoves.Flaw.RECHARGE);
    }

}
