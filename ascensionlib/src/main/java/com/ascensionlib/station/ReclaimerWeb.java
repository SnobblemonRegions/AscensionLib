package com.ascensionlib.station;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.CraftLocks;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.research.ResearchCatalog;
import com.ascensionlib.research.ResearchLocks;
import com.ascensionlib.web.WebSprites;
import com.ascensionlib.web.WebUi;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.spawning.CobblemonSpawnPools;
import com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.pokemon.OriginalTrainerType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.ProfessorRequests;
import com.cobbleascend.domain.v1.ProfessorRequests.Period;
import com.cobbleascend.domain.v1.ProfileV1;
import com.cobbleascend.domain.v1.ResearchFamilies;
import com.cobbleascend.store.CraftRequest;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.StoreException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Reclaimer page ({@code reclaimer.html}, the native page {@code ascensionlib_reclaimer}): the Professor's Requests (docs/PROFESSOR-REQUESTS.md).
 * A board of daily requests and one weekly request, the player's standing with the professor, and the party and one PC box, each Pokemon marked with
 * the requests it meets. Handing Pokemon in records them first and removes them second: the turn-in is one store operation that refuses a Pokemon
 * handed in before, so a crash in between can never count one Pokemon twice. A Pokemon that was upgraded, promoted, fused, holds a Unique or is shiny
 * needs a second confirm. Item rewards (capture tickets, candies) are written down and handed over, the Wager Altar's way.
 */
public final class ReclaimerWeb {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Reclaimer");
    /** At most this many Pokemon in one turn-in (a weekly request asks for at most five). */
    static final int MAX_AT_ONCE = 9;
    static final int BOX_SLOTS = 30;

    /** What a player has open: the station, and the PC box shown. */
    private record Open(String site, int box) {}

    private static final Map<UUID, Open> OPEN = new ConcurrentHashMap<>();
    public static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();
    /** The species a request may name, built on first use from Cobblemon's world spawns and the research families. */
    private static volatile List<ProfessorRequests.SpeciesInfo> pool;

    private ReclaimerWeb() {}

    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OPEN.remove(handler.getPlayer().getUUID()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            try {
                int n = deliver(handler.getPlayer());
                if (n > 0) handler.getPlayer().sendSystemMessage(Component.literal("[Professor] ").withStyle(ChatFormatting.AQUA)
                        .append(Component.literal(n + " reward" + (n == 1 ? "" : "s") + " from an earlier request delivered.").withStyle(ChatFormatting.WHITE)));
            } catch (RuntimeException failure) {
                LOG.error("Delivering request rewards to {} at login failed", handler.getPlayer().getGameProfile().getName(), failure);
            }
        }));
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
        on("ascension_reclaimer_turnin", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "reclaimer.act", 3, 2)) return;
            Note note;
            try {
                // the page sends its picks in three parts (a page argument holds at most 500 characters); a test sends them as one
                String ids = String.join(",", WebUi.str(o, "ids", MAX_AT_ONCE * 37), WebUi.str(o, "ids1", 500), WebUi.str(o, "ids2", 500),
                        WebUi.str(o, "ids3", 500));
                note = turnIn(player, WebUi.str(o, "request", 4), ids, "1".equals(WebUi.str(o, "confirm", 1)));
            } catch (RuntimeException failure) {
                LOG.error("A turn-in for {} failed", player.getGameProfile().getName(), failure);
                note = new Note(false, "Something went wrong at the desk. Nothing more was taken; try again.");
            }
            log(player, note);
            send(player, note);
        });
        on("ascension_reclaimer_reroll", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "reclaimer.act", 3, 2)) return;
            Note note;
            try {
                long revision = WebUi.num(o, "revision");
                note = reroll(player, WebUi.str(o, "request", 4), revision < 0 ? CraftRequest.ANY_REVISION : revision);
            } catch (RuntimeException failure) {
                LOG.error("A reroll for {} failed", player.getGameProfile().getName(), failure);
                note = new Note(false, "Something went wrong at the desk. Nothing was taken; try again.");
            }
            log(player, note);
            send(player, note);
        });
    }

    private static void log(ServerPlayer player, Note note) {
        if (com.ascensionlib.research.RaidResearchTestCommand.ENABLED)
            LOG.info("Reclaimer note for {}: {} {}", player.getGameProfile().getName(), note.ok() ? "OK" : "REFUSED", note.text());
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
            player.displayClientMessage(Component.literal("The Request Desk page needs the Snobblemon client.").withStyle(ChatFormatting.RED), true);
    }

    /** Test seam: as if the player had opened this station's page. */
    static void openForTest(ServerPlayer player, StationSites.Site site) { OPEN.put(player.getUUID(), new Open(site.key(), 0)); }

    public record Note(boolean ok, String text) {}

    // ---- the species a request may name -----------------------------------------------------------------------------------------------------

    /** Species that spawn in the wild, have a research family, and are not Legendary, Mythical, Ultra Beasts or Paradox. Built once species load. */
    public static List<ProfessorRequests.SpeciesInfo> pool() {
        var have = pool;
        if (have != null && !have.isEmpty()) return have;
        var catalog = ResearchCatalog.get();
        var wild = new HashSet<String>();
        try {
            for (var detail : CobblemonSpawnPools.INSTANCE.getWORLD_SPAWN_POOL().getDetails())
                if (detail instanceof PokemonSpawnDetail p && p.getPokemon().getSpecies() != null) {
                    String id = ResearchCatalog.speciesId(p.getPokemon().getSpecies());
                    if (id != null) wild.add(id);
                }
        } catch (RuntimeException | LinkageError failure) {
            LOG.warn("Could not read Cobblemon's spawn pool; requests may name any species with a family", failure);
        }
        var out = new ArrayList<ProfessorRequests.SpeciesInfo>();
        for (var species : PokemonSpecies.getSpecies()) {
            if (!species.getImplemented()) continue;
            var location = species.getResourceIdentifier();
            String id = ResearchCatalog.speciesId(location.getNamespace(), location.getPath());
            if (id == null || !catalog.knows(id) || (!wild.isEmpty() && !wild.contains(id))) continue;
            var labels = species.getLabels();
            if (labels.contains("legendary") || labels.contains("mythical") || labels.contains("ultra_beast") || labels.contains("paradox")) continue;
            var family = catalog.familyOf(id).orElse(null);
            if (family == null) continue;
            int stage = 0;
            for (int i = 0; i < family.stages().size(); i++) if (family.stages().get(i).contains(id)) stage = i;
            var types = new ArrayList<String>();
            types.add(species.getPrimaryType().getName());
            if (species.getSecondaryType() != null) types.add(species.getSecondaryType().getName());
            out.add(new ProfessorRequests.SpeciesInfo(id, family.id(), types, stage));
        }
        if (!out.isEmpty()) {
            pool = List.copyOf(out);
            LOG.info("Professor's Requests: {} species may be asked for", out.size());
        }
        return List.copyOf(out);
    }

    // ---- what the server knows about a Pokemon ------------------------------------------------------------------------------------------------

    static ProfessorRequests.Facts facts(ProgressionStore store, ServerPlayer player, Pokemon p) {
        var location = p.getSpecies().getResourceIdentifier();
        String species = ResearchCatalog.speciesId(location.getNamespace(), location.getPath());
        String family = ResearchCatalog.get().familyOf(species).map(ResearchFamilies.Family::id).orElse("");
        var types = new ArrayList<String>();
        for (var t : p.getTypes()) types.add(t.getName());
        boolean hidden = p.getAbility().getPriority() == Priority.LOW;
        var rarity = store.profile(p.getUuid()).map(ProfileV1::rarity).orElse(Rarity.COMMON);
        return new ProfessorRequests.Facts(species, family, types, p.getLevel(), p.getNature().getName().getPath(), hidden,
                p.getCaughtBall().getName().getPath(), rarity, ownCatch(player, p));
    }

    /** Caught by this player: they are its original trainer. A Pokemon from before trainers were recorded counts as the holder's own. */
    static boolean ownCatch(ServerPlayer player, Pokemon p) {
        var type = p.getOriginalTrainerType();
        if (type == null || type == OriginalTrainerType.NONE) return true;
        return type == OriginalTrainerType.PLAYER && player.getUUID().toString().equalsIgnoreCase(String.valueOf(p.getOriginalTrainer()));
    }

    // ---- handing in ---------------------------------------------------------------------------------------------------------------------------

    /** A board key ("d0" to "d3", "w0") as its period and slot, or null. */
    public record Key(Period period, int slot) {
        public static Key parse(String key) {
            if (key == null || key.length() != 2 || !Character.isDigit(key.charAt(1))) return null;
            int slot = key.charAt(1) - '0';
            return switch (key.charAt(0)) {
                case 'd' -> slot < 4 ? new Key(Period.DAILY, slot) : null;
                case 'w' -> slot == 0 ? new Key(Period.WEEKLY, 0) : null;
                default -> null;
            };
        }

        String id() { return (period == Period.DAILY ? "d" : "w") + slot; }
    }

    private static ProgressionStore.BoardSlot find(List<ProgressionStore.BoardSlot> board, Key key) {
        for (var s : board) if (s.period() == key.period() && s.slot() == key.slot()) return s;
        return null;
    }

    static Note turnIn(ServerPlayer player, String requestKey, String ids, boolean confirmed) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new Note(false, "Ascension progression is not running.");
        var open = OPEN.get(player.getUUID());
        if (open == null || Stations.near(player, open.site(), Station.RECLAIMER) == null) return new Note(false, "Stand by the Request Desk to use it.");
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return new Note(false, "Not during a battle.");
        var key = Key.parse(requestKey);
        if (key == null) return new Note(false, "Choose a request first.");
        var slot = find(store.professorBoard(player.getUUID(), pool()), key);
        if (slot == null) return new Note(false, "That request is no longer on your board.");
        if (slot.filled()) return new Note(false, "That request is already filled.");
        var wanted = new LinkedHashSet<UUID>();
        for (var part : ids.split(",")) {
            if (part.isBlank()) continue;
            try {
                wanted.add(UUID.fromString(part.trim()));
            } catch (IllegalArgumentException bad) {
                return new Note(false, "Choose Pokemon to hand in.");
            }
            if (wanted.size() > MAX_AT_ONCE) return new Note(false, "At most " + MAX_AT_ONCE + " at once.");
        }
        if (wanted.isEmpty()) return new Note(false, "Choose Pokemon to hand in.");
        if (wanted.size() > slot.remaining())
            return new Note(false, "This request needs " + slot.remaining() + " more, not " + wanted.size() + ". Nothing was handed in.");
        var storage = Cobblemon.INSTANCE.getStorage();
        var party = storage.getParty(player);
        var pc = storage.getPC(player);
        // check everything before anything is recorded: one refusal stops the whole batch
        var chosen = new ArrayList<Pokemon>();
        var turnIns = new ArrayList<ProgressionStore.TurnIn>();
        // the party rule is about the whole batch, so it is checked before any one Pokemon
        int partyCount = 0, partyPicked = 0;
        for (var p : party) if (p != null) { partyCount++; if (wanted.contains(p.getUuid())) partyPicked++; }
        if (partyPicked > 0 && partyPicked >= partyCount) return new Note(false, "Keep at least one Pokemon in your party. Nothing was handed in.");
        for (var id : wanted) {
            Pokemon found = null;
            for (var p : party) if (p != null && p.getUuid().equals(id)) found = p;
            if (found == null) for (var p : pc) if (p != null && p.getUuid().equals(id)) found = p;
            if (found == null) return new Note(false, "One of those Pokemon is no longer yours. Nothing was handed in.");
            String why = refusal(found);
            if (why != null) return new Note(false, name(found) + ": " + why + " Nothing was handed in.");
            var facts = facts(store, player, found);
            String unmet = ProfessorRequests.unmet(slot.request(), facts);
            if (unmet != null) return new Note(false, name(found) + " does not fit: " + unmet + ". Nothing was handed in.");
            if (!confirmed && !warnings(store, found).isEmpty())
                return new Note(false, name(found) + " " + String.join(", ", warnings(store, found)) + ". Confirm again to hand it in anyway.");
            chosen.add(found);
            turnIns.add(new ProgressionStore.TurnIn(found.getUuid(), facts.species(), facts.ownCatch()));
        }
        var operation = UUID.randomUUID();
        int rankBefore = store.professorStanding(player.getUUID()).rank();
        try {
            store.turnInProfessorRequest(operation, player.getUUID(), key.period(), key.slot(), turnIns, ResearchCatalog.get());
        } catch (StoreException refused) {
            if (refused.code() == StoreException.Code.REQUEST_REFUSED) return new Note(false, refused.getMessage());
            throw refused;
        }
        // recorded: now remove them. Gone from both means something moved it since the check; it is counted either way.
        for (var pokemon : chosen)
            if (!party.remove(pokemon) && !pc.remove(pokemon))
                LOG.warn("Handed-in {} of {} was in neither party nor PC at removal", pokemon.getUuid(), player.getGameProfile().getName());
        var after = find(store.professorBoard(player.getUUID(), pool()), key);
        if (after == null || !after.filled()) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.9f, 1.0f);
            int left = after == null ? 0 : after.remaining();
            return new Note(true, "Handed in " + chosen.size() + ". The professor still needs " + left + " more for this request.");
        }
        var reward = ProgressionStore.professorReward(operation, player.getUUID(), after);
        deliver(player);
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.7f, 1.2f);
        var standing = store.professorStanding(player.getUUID());
        if (standing.rank() > rankBefore) {
            String rank = ProfessorRequests.RANK_NAMES.get(standing.rank());
            player.sendSystemMessage(Component.literal("[Professor] ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal("You are now a " + rank + ". Harder requests, better pay.").withStyle(ChatFormatting.WHITE)));
            var server = player.getServer();
            if (server != null && standing.rank() >= 3)
                server.getPlayerList().broadcastSystemMessage(Component.literal(player.getGameProfile().getName() + " became the professor's "
                        + rank + ".").withStyle(ChatFormatting.AQUA), false);
        }
        LOG.info("{} filled a {} request ({}): {}", player.getGameProfile().getName(), key.period().id, after.request().tier().displayName, describe(reward));
        return new Note(true, "Request filled! " + describe(reward) + ".");
    }

    static Note reroll(ServerPlayer player, String requestKey, long revision) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new Note(false, "Ascension progression is not running.");
        var open = OPEN.get(player.getUUID());
        if (open == null || Stations.near(player, open.site(), Station.RECLAIMER) == null) return new Note(false, "Stand by the Request Desk to use it.");
        var key = Key.parse(requestKey);
        if (key == null) return new Note(false, "Choose a request first.");
        long cost = ProfessorRequests.rerollCost(key.period(), store.professorRerolls(player.getUUID(), key.period()));
        try {
            store.rerollProfessorRequest(UUID.randomUUID(), player.getUUID(), key.period(), key.slot(), pool(), revision);
        } catch (StoreException refused) {
            return switch (refused.code()) {
                case REQUEST_REFUSED -> new Note(false, refused.getMessage());
                case STALE_WALLET -> new Note(false, "Your wallet changed; check the price again.");
                default -> throw refused;
            };
        } catch (com.cobbleascend.domain.v1.CraftException poor) {
            return new Note(false, "A new request costs " + String.format(Locale.ROOT, "%,d", cost) + " Resonance Dust.");
        }
        return new Note(true, "The professor wrote a new request for " + String.format(Locale.ROOT, "%,d", cost) + " dust.");
    }

    /** Hands over every item reward written down but not yet delivered; returns how many were. Items that do not fit drop at the player's feet. */
    static int deliver(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return 0;
        int n = 0;
        for (var reward : store.undeliveredProfessorRewards(player.getUUID())) {
            switch (reward.kind()) {
                case "ticket" -> {
                    Rarity floor = null;
                    try { floor = Rarity.fromId(reward.item()); } catch (IllegalArgumentException ignored) { }
                    if (floor == null || com.cobbleascend.domain.v1.CurrencyItems.ticket(floor) == null)
                        LOG.error("Request reward {}#{} names no ticket ({}); marked so it is not retried", reward.operationId(), reward.index(), reward.item());
                    else CaptureTickets.give(player, floor, reward.amount());
                }
                case "candy" -> {
                    var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("cobblemon", reward.item())).orElse(null);
                    if (item == null) LOG.error("Request reward {}#{}: no item cobblemon:{}; marked so it is not retried", reward.operationId(),
                            reward.index(), reward.item());
                    else {
                        int left = reward.amount();
                        while (left > 0) {
                            var stack = new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize()));
                            left -= stack.getCount();
                            if (!player.getInventory().add(stack)) player.drop(stack, false);
                        }
                    }
                }
                default -> LOG.error("Request reward {}#{} of unknown kind {}; marked", reward.operationId(), reward.index(), reward.kind());
            }
            // marked after handing over: the store commits at once while the inventory saves later, so the reverse order could lose a reward
            store.markProfessorRewardDelivered(reward.operationId(), reward.index());
            n++;
        }
        return n;
    }

    /** Why this Pokemon can never be handed in by its holder now, or null. */
    static String refusal(Pokemon pokemon) {
        if (pokemon.isBattleClone()) return "it is in a battle.";
        if (CraftLocks.locked(pokemon)) return "it is on loan, not yours to hand in.";
        if (ResearchLocks.locked(pokemon)) return "it is in a Research Bench study.";
        if (com.ascensionlib.box.BoxLocks.locked(pokemon)) return "you locked it in the Smart Box.";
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

    // ---- words ---------------------------------------------------------------------------------------------------------------------------------

    static String speciesName(String id) {
        try {
            var location = id.indexOf(':') >= 0 ? ResourceLocation.parse(id) : ResourceLocation.fromNamespaceAndPath("cobblemon", id);
            var species = PokemonSpecies.getByIdentifier(location);
            if (species != null) return species.getTranslatedName().getString();
        } catch (RuntimeException ignored) {
            // fall through to the id
        }
        return words(id.substring(id.indexOf(':') + 1));
    }

    /** "dusk_ball" to "Dusk Ball". */
    static String words(String id) {
        var out = new StringBuilder();
        for (var part : id.split("_")) {
            if (part.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    /** The request as lines for the form: what it asks for, one condition per line. */
    static List<String> lines(ProfessorRequests.Request r) {
        var out = new ArrayList<String>();
        String many = r.count() == 1 ? "" : r.count() + " x ";
        if (!r.species().isEmpty()) out.add(many + speciesName(r.species()));
        else if (!r.family().isEmpty()) out.add(many + "any of the " + speciesName(r.family()) + " family");
        else out.add(many + "any " + words(r.type()) + "-type Pokemon");
        if (r.minLevel() > 0) out.add("Level " + r.minLevel() + " or higher");
        if (!r.nature().isEmpty()) out.add(words(r.nature()) + " nature");
        if (r.hiddenAbility()) out.add("Its hidden ability");
        if (!r.ball().isEmpty()) out.add("Caught in a " + words(r.ball()));
        if (r.minRarity() != Rarity.COMMON) out.add(r.minRarity().displayName() + " rarity or better");
        return out;
    }

    static String candyName(String item) {
        return switch (item) {
            case ProfessorRequests.XS -> "Exp. Candy XS";
            case ProfessorRequests.S -> "Exp. Candy S";
            case ProfessorRequests.M -> "Exp. Candy M";
            case ProfessorRequests.L -> "Exp. Candy L";
            case ProfessorRequests.XL -> "Exp. Candy XL";
            case ProfessorRequests.RARE -> "Rare Candy";
            default -> words(item);
        };
    }

    static String ticketName(Rarity floor) { return floor.displayName() + " Capture Ticket"; }

    static String describe(ProfessorRequests.Reward reward) {
        var parts = new ArrayList<String>();
        parts.add(String.format(Locale.ROOT, "%,d dust", reward.dust()));
        parts.add(reward.research() + " research");
        for (var c : reward.candies()) parts.add(c.count() + " " + candyName(c.item()));
        for (var t : reward.tickets()) parts.add("1 " + ticketName(t));
        return String.join(", ", parts);
    }

    // ---- the page ------------------------------------------------------------------------------------------------------------------------------

    /**
     * One Pokemon on the page. {@code miss} holds, for each request in the page's order, why it does not fit ("" when it does); {@code why} why it
     * cannot be handed in at all; {@code warn} what a second confirm is for.
     */
    public record Entry(String id, String sprite, String name, int level, boolean shiny, String rarity, boolean own, boolean ok, String why, String warn,
                        List<String> miss) {}

    /** One request: its key, what it asks, its difficulty, progress, what it pays and what a new one costs. */
    public record RequestView(String key, String period, String tier, int points, List<String> lines, int count, int own, int traded, boolean filled,
                              long rerollCost, boolean canReroll, long dust, int research, String candies, String ticket) {}

    public record Page(String owner, long dust, long revision, int rank, String rankName, long standing, long rankFloor, long nextRankAt, String nextRankName, long filled,
                       String resetDaily, String resetWeekly, List<RequestView> requests, List<Entry> party, int box, int boxes, String boxName,
                       List<Entry> pc, int max, int undelivered, Note note) {}

    static void send(ServerPlayer player, Note note) {
        var store = AscensionApi.store().orElse(null);
        var server = player.getServer();
        var open = OPEN.get(player.getUUID());
        if (store == null || server == null || open == null) return;
        var site = StationSites.of(server).byKey(open.site());
        var board = store.professorBoard(player.getUUID(), pool());
        var requests = new ArrayList<RequestView>();
        int dailyRerolls = store.professorRerolls(player.getUUID(), Period.DAILY), weeklyRerolls = store.professorRerolls(player.getUUID(), Period.WEEKLY);
        for (var s : board) {
            var preview = ProfessorRequests.preview(s.request().tier(), s.period());
            var candies = new ArrayList<String>();
            for (var c : preview.candies()) candies.add(c.count() + " " + candyName(c.item()));
            String candyText = preview.candyRolls() == 1 ? String.join(" or ", candies) : preview.candyRolls() + " x (" + String.join(" or ", candies) + ")";
            String ticket = preview.ticket() == null ? ""
                    : (preview.ticketPercent() >= 100 ? "" : preview.ticketPercent() + "% chance: ") + ticketName(preview.ticket())
                    + (preview.bonusTicket() == null ? "" : " (" + preview.bonusPercent() + "% " + preview.bonusTicket().displayName() + " instead)");
            requests.add(new RequestView(new Key(s.period(), s.slot()).id(), s.period().id, s.request().tier().displayName, s.request().points(),
                    lines(s.request()), s.request().count(), s.own(), s.traded(), s.filled(),
                    ProfessorRequests.rerollCost(s.period(), s.period() == Period.DAILY ? dailyRerolls : weeklyRerolls),
                    !s.filled() && s.handedIn() == 0, preview.dust(), preview.research(), candyText, ticket));
        }
        var storage = Cobblemon.INSTANCE.getStorage();
        var sprites = new ArrayList<String>();
        int partyCount = 0;
        for (var p : storage.getParty(player)) if (p != null) partyCount++;
        var party = new ArrayList<Entry>();
        for (var p : storage.getParty(player)) if (p != null) party.add(entry(store, player, p, partyCount <= 1, board, sprites));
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
                if (p != null) inBox.add(entry(store, player, p, false, board, sprites));
            }
        }
        WebSprites.feed(player, sprites);
        var standing = store.professorStanding(player.getUUID());
        int rank = standing.rank();
        boolean top = rank + 1 >= ProfessorRequests.RANK_POINTS.length;
        var wallet = store.wallet(player.getUUID());
        WebUi.emit(player, "reclaimerView", new Page(site == null ? "" : site.ownerName(), wallet.balance(MaterialId.RESONANCE_DUST), wallet.revision(),
                rank, ProfessorRequests.RANK_NAMES.get(rank), standing.points(), ProfessorRequests.RANK_POINTS[rank], top ? standing.points() : ProfessorRequests.RANK_POINTS[rank + 1],
                top ? "" : ProfessorRequests.RANK_NAMES.get(rank + 1), standing.filled(), untilNextDay(), untilNextWeek(store.epochDay()), requests, party,
                box, boxes, boxName, inBox, MAX_AT_ONCE, store.undeliveredProfessorRewards(player.getUUID()).size(), note));
    }

    private static String untilNextDay() {
        long now = System.currentTimeMillis(), next = (Math.floorDiv(now, 86_400_000L) + 1) * 86_400_000L;
        return duration(next - now);
    }

    private static String untilNextWeek(long epochDay) {
        long nextMonday = (Period.WEEKLY.of(epochDay) + 1) * 7 - 3;
        return duration(nextMonday * 86_400_000L - System.currentTimeMillis());
    }

    private static String duration(long ms) {
        long minutes = Math.max(0, ms) / 60_000L, hours = minutes / 60, days = hours / 24;
        if (days > 0) return days + "d " + (hours % 24) + "h";
        if (hours > 0) return hours + "h " + (minutes % 60) + "m";
        return Math.max(1, minutes) + "m";
    }

    private static Entry entry(ProgressionStore store, ServerPlayer player, Pokemon p, boolean lastInParty, List<ProgressionStore.BoardSlot> board,
                               List<String> sprites) {
        String sprite = p.getSpecies().getResourceIdentifier().toString();
        sprites.add(sprite);
        String why = refusal(p);
        if (why == null && lastInParty) why = "your last party Pokemon.";
        var warns = warnings(store, p);
        var facts = facts(store, player, p);
        var miss = new ArrayList<String>();
        for (var s : board) {
            String unmet = s.filled() ? "request filled" : ProfessorRequests.unmet(s.request(), facts);
            miss.add(unmet == null ? "" : unmet);
        }
        return new Entry(p.getUuid().toString(), sprite, name(p), p.getLevel(), p.getShiny(), facts.rarity().id(), facts.ownCatch(), why == null,
                why == null ? "" : capital(why), warns.isEmpty() ? "" : "This Pokemon " + String.join(", ", warns) + ".", miss);
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
