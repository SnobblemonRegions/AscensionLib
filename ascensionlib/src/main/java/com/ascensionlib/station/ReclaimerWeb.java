package com.ascensionlib.station;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.CraftLocks;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.research.ResearchLocks;
import com.ascensionlib.web.WebSprites;
import com.ascensionlib.web.WebUi;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.Reclaimer;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.StoreException;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Reclaimer page ({@code reclaimer.html}, the native page {@code ascensionlib_reclaimer}): the party and one PC box, each Pokemon with the dust it
 * would pay or why it cannot go. Reclaiming pays first and removes second (docs/RECLAIMER-AND-ALTAR.md): the payment is one store operation keyed by
 * the Pokemon, so a crash in between leaves the dust and the Pokemon, and reclaiming it again pays nothing more and finishes the removal. A Pokemon
 * that was upgraded, promoted, fused, holds a Unique or is shiny needs a second confirm.
 */
public final class ReclaimerWeb {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Reclaimer");
    /** At most this many Pokemon in one reclaim. */
    static final int MAX_AT_ONCE = 30;
    static final int BOX_SLOTS = 30;

    /** What a player has open: the station, and the PC box shown. */
    private record Open(String site, int box) {}

    private static final Map<UUID, Open> OPEN = new ConcurrentHashMap<>();
    public static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();

    private ReclaimerWeb() {}

    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OPEN.remove(handler.getPlayer().getUUID()));
        on("ascension_reclaimer_ready", (player, o) -> {
            if (RateLimit.allow(player.getUUID(), "reclaimer.view", 6, 3)) send(player, null);
        });
        on("ascension_reclaimer_box", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "reclaimer.view", 6, 3)) return;
            var open = OPEN.get(player.getUUID());
            if (open == null) return;
            long box = WebUi.num(o, "box");
            if (box < 0) box = parse(WebUi.str(o, "box", 4));
            int boxes = Cobblemon.INSTANCE.getStorage().getPC(player).getBoxes().size();
            OPEN.put(player.getUUID(), new Open(open.site(), (int) Math.max(0, Math.min(Math.max(0, boxes - 1), box))));
            send(player, null);
        });
        on("ascension_reclaimer_reclaim", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "reclaimer.act", 3, 2)) return;
            Note note;
            try {
                // the page sends its picks in three parts (a page argument holds at most 500 characters); a test sends them as one
                String ids = String.join(",", WebUi.str(o, "ids", MAX_AT_ONCE * 37), WebUi.str(o, "ids1", 500), WebUi.str(o, "ids2", 500),
                        WebUi.str(o, "ids3", 500));
                note = reclaim(player, ids, "1".equals(WebUi.str(o, "confirm", 1)));
            } catch (RuntimeException failure) {
                LOG.error("Reclaiming for {} failed", player.getGameProfile().getName(), failure);
                note = new Note(false, "The Reclaimer jammed. Nothing more was taken; try again.");
            }
            if (com.ascensionlib.research.RaidResearchTestCommand.ENABLED)
                LOG.info("Reclaimer note for {}: {} {}", player.getGameProfile().getName(), note.ok() ? "OK" : "REFUSED", note.text());
            send(player, note);
        });
    }

    private static void on(String channel, WebUi.PageHandler handler) {
        HANDLERS.put(channel, handler);
        WebUi.listen(channel, handler);
    }

    private static long parse(String text) {
        try {
            return text.isBlank() ? 0 : Long.parseLong(text.trim());
        } catch (NumberFormatException bad) {
            return 0;
        }
    }

    static void open(ServerPlayer player, StationSites.Site site) {
        if (AscensionApi.store().isEmpty()) {
            player.displayClientMessage(Component.literal("Ascension progression is not running.").withStyle(ChatFormatting.RED), true);
            return;
        }
        OPEN.put(player.getUUID(), new Open(site.key(), 0));
        if (!WebUi.open(player, "reclaimer.html"))
            player.displayClientMessage(Component.literal("The Reclaimer page needs the Snobblemon client.").withStyle(ChatFormatting.RED), true);
    }

    /** Test seam: as if the player had opened this station's page. */
    static void openForTest(ServerPlayer player, StationSites.Site site) { OPEN.put(player.getUUID(), new Open(site.key(), 0)); }

    public record Note(boolean ok, String text) {}

    // ---- reclaiming ----------------------------------------------------------------------------------------------------------------------------

    /** Reclaims the Pokemon named by {@code ids} (comma-separated UUIDs). */
    static Note reclaim(ServerPlayer player, String ids, boolean confirmed) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new Note(false, "Ascension progression is not running.");
        var open = OPEN.get(player.getUUID());
        if (open == null || Stations.near(player, open.site(), Station.RECLAIMER) == null) return new Note(false, "Stand by the Reclaimer to use it.");
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return new Note(false, "Not during a battle.");
        var wanted = new LinkedHashSet<UUID>();
        for (var part : ids.split(",")) {
            if (part.isBlank()) continue;
            try {
                wanted.add(UUID.fromString(part.trim()));
            } catch (IllegalArgumentException bad) {
                return new Note(false, "Choose Pokemon to reclaim.");
            }
            if (wanted.size() > MAX_AT_ONCE) return new Note(false, "At most " + MAX_AT_ONCE + " at once.");
        }
        if (wanted.isEmpty()) return new Note(false, "Choose Pokemon to reclaim.");
        var storage = Cobblemon.INSTANCE.getStorage();
        var party = storage.getParty(player);
        var pc = storage.getPC(player);
        // check everything before anything is paid: one refusal stops the whole batch, so the player is never surprised by half a batch
        var chosen = new ArrayList<Pokemon>();
        int partyLeft = 0;
        for (var p : party) if (p != null) partyLeft++;
        for (var id : wanted) {
            Pokemon found = null;
            boolean inParty = false;
            for (var p : party) if (p != null && p.getUuid().equals(id)) { found = p; inParty = true; }
            if (found == null) for (var p : pc) if (p != null && p.getUuid().equals(id)) found = p;
            if (found == null) return new Note(false, "One of those Pokemon is no longer yours. Nothing was reclaimed.");
            String why = refusal(found);
            if (why != null) return new Note(false, name(found) + ": " + why + " Nothing was reclaimed.");
            if (inParty && --partyLeft < 1) return new Note(false, "Keep at least one Pokemon in your party. Nothing was reclaimed.");
            if (!confirmed && !warnings(store, found).isEmpty())
                return new Note(false, name(found) + " " + String.join(", ", warnings(store, found)) + ". Confirm again to reclaim it anyway.");
            chosen.add(found);
        }
        long paid = 0;
        int done = 0, already = 0;
        for (var pokemon : chosen) {
            try {
                var outcome = store.reclaim(player.getUUID(), pokemon.getUuid());
                if (outcome.replayed()) already++;
                else paid += outcome.cost().getOrDefault(MaterialId.RESONANCE_DUST, 0L);
            } catch (StoreException refused) {
                if (refused.code() != StoreException.Code.OPERATION_REUSED) throw refused;
                // reclaimed by another trainer, then traded on before its removal was saved: never paid twice, and left where it is
                LOG.warn("{} tried to reclaim {}, already reclaimed by someone else", player.getGameProfile().getName(), pokemon.getUuid());
                continue;
            }
            // paid (or paid before): now remove it. Gone from both means something moved it since the check; the payment stands either way.
            if (!party.remove(pokemon) && !pc.remove(pokemon))
                LOG.warn("Reclaimed {} of {} was in neither party nor PC at removal", pokemon.getUuid(), player.getGameProfile().getName());
            done++;
        }
        if (done == 0) return new Note(false, "Nothing was reclaimed.");
        player.level().playSound(null, player.blockPosition(), SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.8f, 1.1f);
        String text = "Reclaimed " + done + " Pokemon" + (paid > 0 ? " for " + String.format(Locale.ROOT, "%,d", paid) + " Resonance Dust." : ".")
                + (already > 0 ? " " + already + " had been paid for already." : "");
        LOG.info("{} reclaimed {} Pokemon for {} dust", player.getGameProfile().getName(), done, paid);
        return new Note(true, text);
    }

    /** Why this Pokemon can never be reclaimed by its holder now, or null. */
    static String refusal(Pokemon pokemon) {
        if (pokemon.isBattleClone()) return "it is in a battle.";
        if (CraftLocks.locked(pokemon)) return "it is on loan, not yours to reclaim.";
        if (ResearchLocks.locked(pokemon)) return "it is in a Research Bench study.";
        return null;
    }

    /** What the player stands to lose beyond the Pokemon: each needs a second confirm. */
    static List<String> warnings(ProgressionStore store, Pokemon pokemon) {
        var out = new ArrayList<String>();
        if (pokemon.getShiny()) out.add("is shiny");
        var profile = store.profile(pokemon.getUuid()).orElse(null);
        if (profile != null) {
            if (profile.unique() != null) out.add("holds a Unique");
            if (profile.spentUpgradeCredits() > 0) out.add("has upgrades");
            if (profile.rarity().ordinal() > profile.initialRarity().ordinal()) out.add("was promoted");
        }
        if (store.fusion(pokemon.getUuid()).isPresent()) out.add("is fused");
        return out;
    }

    private static String name(Pokemon pokemon) {
        var nick = pokemon.getNickname();
        return nick != null ? nick.getString() : pokemon.getSpecies().getTranslatedName().getString();
    }

    // ---- the page ------------------------------------------------------------------------------------------------------------------------------

    /** One Pokemon on the page: what it pays now, or why it cannot go, and what a second confirm is for. */
    public record Entry(String id, String sprite, String name, int level, boolean shiny, String rarity, long dust, boolean ok, String why, String warn) {}

    /** What a profile of one rarity pays at full rate (an unprofiled Pokemon pays as a Common). */
    public record Rate(String rarity, long dust) {}

    public record Page(String owner, long dust, int today, int fullPerDay, int reducedPercent, List<Rate> rates, List<Entry> party, int box, int boxes,
                       String boxName, List<Entry> pc, int max, Note note) {}

    static void send(ServerPlayer player, Note note) {
        var store = AscensionApi.store().orElse(null);
        var server = player.getServer();
        var open = OPEN.get(player.getUUID());
        if (store == null || server == null || open == null) return;
        var site = StationSites.of(server).byKey(open.site());
        var storage = Cobblemon.INSTANCE.getStorage();
        var sprites = new ArrayList<String>();
        int partyCount = 0;
        for (var p : storage.getParty(player)) if (p != null) partyCount++;
        var party = new ArrayList<Entry>();
        for (var p : storage.getParty(player)) if (p != null) party.add(entry(store, player, p, partyCount <= 1, sprites));
        var pc = storage.getPC(player);
        int boxes = pc.getBoxes().size();
        int box = boxes == 0 ? 0 : Math.max(0, Math.min(open.box(), boxes - 1));
        var inBox = new ArrayList<Entry>();
        String boxName = "";
        if (boxes > 0) {
            var b = pc.getBoxes().get(box);
            boxName = b.getName() == null || b.getName().isBlank() ? "Box " + (box + 1) : b.getName();
            for (int slot = 0; slot < BOX_SLOTS; slot++) {
                var p = b.get(slot);
                if (p != null) inBox.add(entry(store, player, p, false, sprites));
            }
        }
        WebSprites.feed(player, sprites);
        int today = store.threatUsedToday(player.getUUID(), ProgressionStore.RECLAIM_COUNTER);
        WebUi.emit(player, "reclaimerView", new Page(site == null ? "" : site.ownerName(), store.wallet(player.getUUID()).balance(MaterialId.RESONANCE_DUST),
                today, Reclaimer.FULL_PER_DAY, Reclaimer.REDUCED_PERCENT, rates(), party, box, boxes, boxName, inBox, MAX_AT_ONCE, note));
    }

    private static List<Rate> rates() {
        var out = new ArrayList<Rate>();
        for (var r : com.cobbleascend.domain.Rarity.values()) out.add(new Rate(r.name().toLowerCase(Locale.ROOT), Reclaimer.payout(r, 0)));
        return out;
    }

    private static Entry entry(ProgressionStore store, ServerPlayer player, Pokemon p, boolean lastInParty, List<String> sprites) {
        String sprite = p.getSpecies().getResourceIdentifier().toString();
        sprites.add(sprite);
        var quote = store.reclaimQuote(player.getUUID(), p.getUuid());
        String why = refusal(p);
        if (why == null && lastInParty) why = "your last party Pokemon.";
        var warns = warnings(store, p);
        return new Entry(p.getUuid().toString(), sprite, name(p), p.getLevel(), p.getShiny(), quote.rarity().name().toLowerCase(Locale.ROOT), quote.dust(),
                why == null, why == null ? "" : capital(why), warns.isEmpty() ? "" : "This Pokemon " + String.join(", ", warns) + ".");
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
