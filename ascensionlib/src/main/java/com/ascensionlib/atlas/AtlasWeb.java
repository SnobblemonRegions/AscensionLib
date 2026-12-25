package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.charter.CharterItems;
import com.ascensionlib.charter.CharterPayment;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.season.AscensionSeason;
import com.ascensionlib.station.Station;
import com.ascensionlib.station.StationSites;
import com.ascensionlib.station.Stations;
import com.ascensionlib.web.SeasonLink;
import com.ascensionlib.web.WebUi;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobbleascend.domain.v1.AtlasRules;
import com.cobbleascend.domain.v1.CharterCorruption;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CraftException;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.LegendRules;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.StoreException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Charting Atlas page ({@code atlas.html}, the native page {@code ascensionlib_atlas}): the player's own stars, the Charters they carry and
 * the chart of each, their party plan, and five requests: setting a Charter in a star, closing the portal, reading a rumor for ink, changing a
 * Charter for its materials (reroll, upgrade or corrupt), and writing a place of the plan. The page decides nothing: every request is checked here, and what costs something again by the store.
 *
 * <p>Threat model. The client sends ids, a revision, a star, three dials and a place in the plan; the server finds the Charter in the inventory
 * and works everything else out. Asking for a chart changes nothing and is rate-limited, since each one lays out a map. A chart holds only what
 * {@link SurveyCard} lets out. Ink is burned by the store in the change that reads the rumor, on the revision the page showed, so a double click
 * pays once; a changed Charter is paid for the same way, its new modifiers come from the store's own secret, and the page is told the result only
 * after it is saved, so leaving or crashing cannot take a bad roll back. Whoever has not beaten the Elite Four may look and nothing else: the
 * level cap is asked for on every request ({@link AtlasCap}) and again at the portal. Dials are clamped to three places and go only as far as the portal, so closing it and opening again sets them anew and gains nothing.
 */
public final class AtlasWeb {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    /** Charters listed on the page, and no more: it keeps the event well under the page's size limit. */
    private static final int LISTED = 27;

    /** The atlas each player has open. */
    private static final Map<UUID, String> OPEN = new ConcurrentHashMap<>();
    public static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();

    /** One line of a Charter: what it takes and pays, and for a modifier its name ("Blind II") and level. */
    public record RowView(String title, int level, String price, String reward) {}

    /** What one change to a Charter takes: the material, its picture ("item@model"), how many, and how many the player carries. */
    public record CostView(String name, String icon, int count, int carried) {}

    /** One corruption outcome and its chance in percent. */
    public record OddView(String outcome, double percent) {}

    public record CraftView(CostView reroll, CostView lockedReroll, CostView upgrade, CostView corrupt, List<OddView> odds) {}

    /** How a requested change ended: {@code result} is "changed", a corruption outcome, or "refused" with the reason in {@code why}. */
    record CraftResult(String id, String action, String result, String why) {}

    /** A carried Charter as the page shows it. */
    public record CharterView(String id, int revision, String type, String name, String map, int tier, List<RowView> face, RowView unique,
                              String wilds, String catches, String rarity, String boss, String corruption, String granted) {}

    /** {@code ahead}: how many players' islands form before these, 0 when these are next, and -1 when the portal can be stepped through. */
    public record PortalView(String star, String type, int secondsLeft, int ahead) {}

    /**
     * {@code stars}: each star's state ("lit", "open" or "locked"; home is always lit) and {@code types} the type a lit one took.
     * {@code routes}, keyed {@code a1_a4}: "charted" between two lit stars, "open" from a lit one, else "locked". {@code locked} is why the player may
     * not use the Atlas yet, or empty; every request but looking is refused with the same words then. {@code tabs} are the parts to draw.
     */
    public record View(int charted, Map<String, String> stars, Map<String, String> types, Map<String, String> routes,
                       List<CharterView> charters, PortalView portal, List<PartyPlan.Seat> plan, int ink, CraftView craft, LegendsView legends, String locked, AtlasTabs tabs) {}

    /**
     * One legendary: {@code island} is where it lives, {@code triesLeft} those left of the Super Charter in use, {@code here} false when this server has
     * not got it. {@code id} is the neutral one of {@link Keepers}. Until {@code met}, {@code species} is null and name, island and types are empty,
     * because a page's data can be read by whoever it is sent to.
     */
    public record LegendView(String id, boolean met, String species, String name, String island, List<String> types, boolean here, int marks, int charters, int triesLeft,
                             int fragments, int stars, int golden, int wins, int owned) {}

    /** The legends track. {@code freeIn} is seconds until the next free Charter, 0 when one is ready and -1 before the first celestial boss. */
    public record LegendsView(boolean open, boolean gift, String tracked, List<LegendView> all, int marksNeeded, int fragmentsNeeded, int goldenNeeded, int tries,
                              int free, long freeIn, int freeTier) {}

    /** The chart of one Charter, for the star it would be set in. */
    record ChartView(String id, int revision, int tier, String type, int inkCost, SurveyCard card) {}

    private AtlasWeb() {}

    public static void register() {
        AtlasPortals.register();
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OPEN.remove(handler.getPlayer().getUUID()));
        on("ascension_atlas_ready", (player, o) -> {
            if (RateLimit.allow(player.getUUID(), "atlas.view", 6, 3)) send(player);
        });
        on("ascension_atlas_open", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "atlas.act", 2, 1)) return;
            String refusal = openPortal(player, WebUi.id(o, "operationId"), WebUi.id(o, "charterId"), WebUi.num(o, "revision"),
                    WebUi.str(o, "star", 8), dials(o));
            if (refusal != null) {
                refuse(player, refusal);
                send(player);
            }
        });
        on("ascension_atlas_chart", (player, o) -> {
            if (RateLimit.allow(player.getUUID(), "atlas.chart", 8, 4)) chart(player, WebUi.id(o, "charterId"), dials(o));
        });
        on("ascension_atlas_ink", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "atlas.act", 2, 1)) return;
            String refusal = readRumor(player, WebUi.id(o, "operationId"), WebUi.id(o, "charterId"), WebUi.num(o, "revision"));
            if (refusal != null) refuse(player, refusal);
            send(player);
            chart(player, WebUi.id(o, "charterId"), dials(o));
        });
        on("ascension_atlas_craft", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "atlas.craft", 4, 3)) return;
            String charter = WebUi.id(o, "charterId"), action = WebUi.str(o, "action", 8);
            var result = craft(player, WebUi.id(o, "operationId"), charter, WebUi.num(o, "revision"), action, WebUi.num(o, "keep"));
            WebUi.emit(player, "atlasCraft", result);
            send(player);
            if (!result.result().equals(CharterCorruption.DESTROYED.id())) chart(player, charter, dials(o));
        });
        on("ascension_atlas_plan", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "atlas.plan", 8, 4) || near(player) == null || locked(player) != null) return;
            long seat = WebUi.num(o, "seat");
            String type = WebUi.str(o, "type", 12), habitat = WebUi.str(o, "habitat", 12);
            if (seat < 0 || seat > 5 || !PartyPlan.valid((int) seat, type, habitat)) return;
            AscensionApi.store().ifPresent(store -> store.planSeat(player.getUUID(), (int) seat, new ProgressionStore.PlanSeat(type, habitat)));
            SeasonLink.post(player, "plan.open");
            send(player);
        });
        on("ascension_atlas_legend", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "atlas.act", 2, 1)) return;
            String refusal = legend(player, WebUi.id(o, "operationId"), WebUi.str(o, "legend", 12), WebUi.str(o, "action", 12));
            if (refusal != null) refuse(player, refusal);
            send(player);
        });
        on("ascension_atlas_free", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "atlas.act", 2, 1)) return;
            String refusal = freeCharter(player, WebUi.id(o, "operationId"));
            if (refusal != null) refuse(player, refusal);
            send(player);
        });
        on("ascension_atlas_close", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "atlas.act", 2, 1)) return;
            if (near(player) != null) AtlasPortals.cancel(player);
            send(player);
        });
    }

    private static void on(String channel, WebUi.PageHandler handler) {
        HANDLERS.put(channel, handler);
        WebUi.listen(channel, handler);
    }

    /** Why this player's level cap keeps the Atlas shut to them, or null. */
    private static String locked(ServerPlayer player) {
        String why = AtlasCap.locked(AscensionSeason.levelCap(player.getUUID()));
        return why.isEmpty() ? null : why;
    }

    private static void refuse(ServerPlayer player, String why) {
        player.sendSystemMessage(Component.literal("[Charting Atlas] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(why).withStyle(ChatFormatting.RED)));
    }

    /** The three dials of a request; anything that is not a place of a dial is its middle. */
    private static AtlasDirector.Dials dials(com.google.gson.JsonObject o) {
        return new AtlasDirector.Dials(dial(o, "pool"), dial(o, "reach"), dial(o, "stakes"));
    }

    private static int dial(com.google.gson.JsonObject o, String key) {
        var value = o.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return 0;
        long place = value.getAsLong();
        return place == 1 || place == -1 ? (int) place : 0;
    }

    /** Sends the chart of a Charter the player carries, as these dials would have it. */
    private static void chart(ServerPlayer player, String charterText, AtlasDirector.Dials dials) {
        var store = AscensionApi.store().orElse(null);
        if (store == null || near(player) == null || locked(player) != null) return;
        try {
            var id = UUID.fromString(charterText);
            if (slotOf(player, id) < 0) return;
            var record = store.charter(id).filter(ProgressionStore.CharterRecord::held).orElse(null);
            if (record == null || !AtlasIsland.DESIGNED.containsKey(record.charter().type())) return;
            var plan = AtlasDirector.plan(AtlasMaps.seed(id), record.charter().type(), dials);
            WebUi.emit(player, "atlasChart", new ChartView(charterText, record.revision(), record.charter().tier(), record.charter().type(),
                    store.charterRules().surveyCost().count(), SurveyCard.of(plan, store.charterRules().run(record.charter()), record.charter().tier(), store.charterSurveys(id))));
        } catch (IllegalArgumentException malformed) {
            // not an id: nothing to show
        } catch (RuntimeException failure) {
            LOG.error("The chart of {} for {} failed", charterText, player.getGameProfile().getName(), failure);
        }
    }

    /** Reads one more rumor for ink; the answer is why it was refused, or null. */
    private static String readRumor(ServerPlayer player, String operationText, String charterText, long revision) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return "Progression is unavailable.";
        UUID operation, id;
        try {
            operation = WebUi.operation(player, operationText);
            id = UUID.fromString(charterText);
        } catch (IllegalArgumentException malformed) {
            return "That is not a Charter.";
        }
        if (near(player) == null) return "Stand by the Charting Atlas.";
        if (locked(player) != null) return locked(player);
        if (!player.isAlive() || player.isSpectator()) return "You cannot do that now.";
        if (slotOf(player, id) < 0) return "You are not carrying that Charter.";
        var cost = store.charterRules().surveyCost();
        var payment = CharterPayment.find(player, cost);
        if (payment == null) return "You need " + cost.count() + " " + CurrencyItems.spec(MaterialId.fromId(cost.item())).name() + ".";
        try {
            var record = store.charter(id).orElse(null);
            if (record == null) return "This Charter is not real.";
            int unread = SurveyCard.unread(AtlasDirector.plan(AtlasMaps.seed(id), record.charter().type()), store.charterSurveys(id));
            if (store.surveyCharter(operation, player.getUUID(), id, (int) revision, unread, payment.batches()).replayed()) return null;
            payment.take(player);
            player.inventoryMenu.broadcastChanges();
            return null;
        } catch (CraftException | StoreException refused) {
            return refused.getMessage();
        } catch (RuntimeException failure) {
            LOG.error("Reading a rumor of {} for {} failed", id, player.getGameProfile().getName(), failure);
            return "Something went wrong; nothing changed.";
        }
    }

    /**
     * Rerolls, upgrades or corrupts a carried Charter for the materials carried. {@code keep} is the place of the modifier a reroll leaves alone,
     * from 1, or 0 for none. The store burns the materials and changes the Charter in one commit; only then do the items change, on the same tick.
     */
    private static CraftResult craft(ServerPlayer player, String operationText, String charterText, long revision, String action, long keep) {
        var store = AscensionApi.store().orElse(null);
        java.util.function.Function<String, CraftResult> refused = why -> new CraftResult(charterText, action, "refused", why);
        if (store == null) return refused.apply("Progression is unavailable.");
        UUID operation, id;
        try {
            operation = WebUi.operation(player, operationText);
            id = UUID.fromString(charterText);
        } catch (IllegalArgumentException malformed) {
            return refused.apply("That is not a Charter.");
        }
        if (near(player) == null) return refused.apply("Stand by the Charting Atlas.");
        if (locked(player) != null) return refused.apply(locked(player));
        if (!player.isAlive() || player.isSpectator()) return refused.apply("You cannot do that now.");
        int slot = slotOf(player, id);
        if (slot < 0) return refused.apply("You are not carrying that Charter.");
        Integer locked = keep >= 1 && keep <= 8 ? (int) keep - 1 : null;
        var rules = store.charterRules();
        var cost = switch (action) {
            case "reroll" -> rules.rerollCost(locked);
            case "upgrade" -> rules.upgradeCost();
            case "corrupt" -> rules.corruptCost();
            default -> null;
        };
        if (cost == null) return refused.apply("That is not something a Charter takes.");
        try {
            var payment = CharterPayment.find(player, cost);
            if (payment == null) return refused.apply("You need " + cost.count() + " " + CurrencyItems.spec(MaterialId.fromId(cost.item())).name() + ".");
            var outcome = switch (action) {
                case "reroll" -> store.rerollCharter(operation, player.getUUID(), id, (int) revision, locked, payment.batches());
                case "upgrade" -> store.upgradeCharter(operation, player.getUUID(), id, (int) revision, payment.batches());
                default -> store.corruptCharter(operation, player.getUUID(), id, (int) revision, payment.batches());
            };
            var after = store.charter(id).orElseThrow();
            var corruption = after.charter().corruption();
            if (!outcome.replayed()) {
                payment.take(player);
                player.getInventory().setItem(slot, corruption == CharterCorruption.DESTROYED ? net.minecraft.world.item.ItemStack.EMPTY : CharterItems.create(after, rules, store.charterOwner(after.id()).isPresent(), player));
                player.inventoryMenu.broadcastChanges();
                LOG.info("Player {} changed charter {} ({}): {}", player.getUUID(), id, action, after.charter());
                SeasonLink.post(player, "craft.open");
                SeasonRecords.changed(player.getUUID());
            }
            return new CraftResult(charterText, action, corruption == null ? "changed" : corruption.id(), "");
        } catch (CraftException | StoreException refusal) {
            return refused.apply(refusal.getMessage());
        } catch (RuntimeException failure) {
            LOG.error("Changing charter {} for {} failed", id, player.getGameProfile().getName(), failure);
            return refused.apply("Something went wrong; nothing changed.");
        }
    }

    /** One step of the legends track: follow a trail, make a Calling Star, or set out. The answer is why it was refused, or null. */
    private static String legend(ServerPlayer player, String operationText, String legendText, String action) {
        var store = AscensionApi.store().orElse(null);
        var keeper = Keepers.of(legendText);
        var legend = keeper == null ? null : keeper.legend;
        if (store == null) return "Progression is unavailable.";
        if (legend == null) return "There is no such legend.";
        if (near(player) == null) return "Stand by the Charting Atlas.";
        if (locked(player) != null) return locked(player);
        if (!player.isAlive() || player.isSpectator()) return "You cannot do that now.";
        boolean leaves = action.equals("go") || action.equals("call") || action.equals("callgolden");
        if (leaves && BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return "Finish your battle first.";
        if (leaves && AtlasIsland.isAtlas(player.level())) return "You cannot set out from the sky world.";
        if (leaves && AtlasPortals.standing(player) != null) return "Close your open portal first.";
        try {
            var operation = WebUi.operation(player, operationText);
            switch (action) {
                case "track" -> store.trackLegend(operation, player.getUUID(), legend);
                case "star" -> store.makeCallingStar(operation, player.getUUID(), legend, false);
                case "golden" -> store.makeCallingStar(operation, player.getUUID(), legend, true);
                case "go" -> { return LegendRuns.go(player, legend, LegendRuns.Kind.SUPER); }
                case "call" -> { return LegendRuns.go(player, legend, LegendRuns.Kind.CALLING); }
                case "callgolden" -> { return LegendRuns.go(player, legend, LegendRuns.Kind.GOLDEN); }
                default -> { return "That is not a step of the trail."; }
            }
            SeasonLink.post(player, action.equals("track") ? "legend.open" : "legend.made");
            SeasonRecords.changed(player.getUUID());
            return null;
        } catch (CraftException | StoreException refused) {
            return refused.getMessage();
        } catch (IllegalArgumentException malformed) {
            return "Something went wrong; nothing changed.";
        } catch (RuntimeException failure) {
            LOG.error("The step {} of {} for {} failed", action, legendText, player.getGameProfile().getName(), failure);
            return "Something went wrong; nothing changed.";
        }
    }

    private static String freeCharter(ServerPlayer player, String operationText) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return "Progression is unavailable.";
        if (!player.isAlive() || near(player) == null) return "Stand by the Charting Atlas.";
        if (locked(player) != null) return locked(player);
        try {
            if (!store.takeFreeCharter(WebUi.operation(player, operationText), player.getUUID()).replayed()) AtlasPortals.handOver(player, store);
            SeasonRecords.changed(player.getUUID());
            return null;
        } catch (CraftException | StoreException refused) {
            return refused.getMessage();
        } catch (IllegalArgumentException malformed) {
            return "Something went wrong; nothing changed.";
        } catch (RuntimeException failure) {
            LOG.error("The free Charter of {} failed", player.getGameProfile().getName(), failure);
            return "Something went wrong; nothing changed.";
        }
    }

    public static void open(ServerPlayer player, StationSites.Site site) {
        if (AscensionApi.store().isEmpty()) {
            player.displayClientMessage(Component.literal("Ascension progression is not running.").withStyle(ChatFormatting.RED), true);
            return;
        }
        OPEN.put(player.getUUID(), site.key());
        if (WebUi.open(player, "atlas.html")) SeasonLink.post(player, "atlas.open", SeasonLink.with("tab", ""));
        else player.displayClientMessage(Component.literal("The Charting Atlas page needs the Snobblemon client.").withStyle(ChatFormatting.RED), true);
    }

    /** Test seam: as if the player had opened this atlas's page. */
    public static void openForTest(ServerPlayer player, StationSites.Site site) { OPEN.put(player.getUUID(), site.key()); }

    private static StationSites.Site near(ServerPlayer player) {
        return Stations.near(player, OPEN.get(player.getUUID()), Station.ATLAS);
    }

    /** Sets a Charter in a star and raises its portal; the answer is why it was refused, or null. */
    private static String openPortal(ServerPlayer player, String operationText, String charterText, long revision, String star,
                                     AtlasDirector.Dials dials) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return "Progression is unavailable.";
        UUID operation, charterId;
        try {
            operation = WebUi.operation(player, operationText);
            charterId = UUID.fromString(charterText);
        } catch (IllegalArgumentException malformed) {
            return "That is not a Charter.";
        }
        var site = near(player);
        if (site == null) return "Stand by the Charting Atlas.";
        if (locked(player) != null) {
            SeasonLink.post(player, "atlas.refused");
            return locked(player);
        }
        if (!player.isAlive() || player.isSpectator()) return "You cannot open a portal now.";
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return "Finish your battle first.";
        if (AtlasIsland.isAtlas(player.level())) return "An atlas cannot open a portal from the sky world.";
        int slot = slotOf(player, charterId);
        if (slot < 0) return "You are not carrying that Charter.";
        var level = (ServerLevel) player.level();
        var spot = AtlasPortals.spot(level, site);
        if (spot == null) return "The portal needs an open space with a floor beside the Atlas.";
        try {
            var record = store.charter(charterId).orElse(null);
            if (record == null) return "This Charter is not real.";
            var outcome = store.openAtlasPortal(operation, player.getUUID(), charterId, (int) revision, star);
            if (outcome.replayed()) return null;                                 // a repeated request: its portal is already up, or gone
            // Only after the row is used does the item leave the inventory: a refusal above changed nothing and the player keeps it.
            player.getInventory().getItem(slot).shrink(1);
            player.inventoryMenu.broadcastChanges();
            AtlasPortals.raise(player, level, site, spot, charterId, record.charter().type(), star, dials);
            SeasonRecords.changed(player.getUUID());
            if (!dials.equals(AtlasDirector.Dials.NONE)) SeasonLink.post(player, "dials.used");
            return null;
        } catch (CraftException | StoreException refused) {
            return refused.getMessage();
        } catch (RuntimeException failure) {
            LOG.error("Opening an atlas portal for {} failed", player.getGameProfile().getName(), failure);
            return "Something went wrong; nothing changed.";
        }
    }

    static int slotOf(ServerPlayer player, UUID charterId) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++)
            if (CharterItems.parse(inventory.getItem(i)).filter(charterId::equals).isPresent()) return i;
        return -1;
    }

    /** Tells an open Atlas page how the portal is doing now, null when it is gone. Costs next to nothing when the page is not open. */
    static void portal(ServerPlayer player, PortalView view) {
        WebUi.emitTo(player, "atlas.html", "atlasPortal", view == null ? "{}" : new com.google.gson.Gson().toJson(view));
    }

    private static void send(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null || near(player) == null) return;
        try {
            CharterItems.refresh(player, store);
            WebUi.emit(player, "atlasView", view(player, store));
        } catch (RuntimeException failure) {
            LOG.error("The atlas view for {} failed", player.getGameProfile().getName(), failure);
        }
    }

    private static View view(ServerPlayer player, ProgressionStore store) {
        var rules = store.atlasRules();
        var lit = store.atlasStars(player.getUUID());
        var stars = starStates(rules, lit.keySet());
        var charters = new ArrayList<CharterView>();
        var legends = legendsView(player, store);
        boolean season = AscensionSeason.enabled();
        var marks = season ? store.marks(player.getUUID()) : java.util.Set.<String>of();
        var seen = new HashSet<UUID>();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && charters.size() < LISTED; i++) {
            var id = CharterItems.parse(inventory.getItem(i)).orElse(null);
            if (id == null || !seen.add(id)) continue;
            store.charter(id).filter(ProgressionStore.CharterRecord::held)
                    .ifPresent(record -> charters.add(charterView(record, store.charterRules())));
        }
        return new View(lit.size(), stars, new LinkedHashMap<>(lit), routeStates(rules, lit.keySet()), charters, AtlasPortals.standing(player),
                PartyPlan.seats(store.partyPlan(player.getUUID()), charters.stream().map(CharterView::map).toList()),
                CharterPayment.carried(player, MaterialId.fromId(store.charterRules().surveyCost().item())), craftView(player, store.charterRules()), legends,
                AtlasCap.locked(AscensionSeason.levelCap(player.getUUID())),
                AtlasTabs.of(season, AtlasTabs.maps(marks, lit.size()), season && SeasonRecords.hasSetStar(player, marks), legends.open()));
    }

    private static LegendsView legendsView(ServerPlayer player, ProgressionStore store) {
        var state = store.legends(player.getUUID());
        var all = new ArrayList<LegendView>();
        var marks = store.marks(player.getUUID());
        for (var keeper : Keepers.values()) {
            var legend = keeper.legend;
            var p = state.progress().get(legend);
            var plan = LegendIsland.plan(player.getServer(), legend);
            boolean here = plan != null && com.cobblemon.mod.common.api.pokemon.PokemonSpecies.getByName(legend.id()) != null;
            all.add(legendView(keeper, marks.contains(keeper.mark()) || LegendRuns.met(p), plan == null ? "" : plan.name(), here, p));
        }
        long wait = state.freeAt() == 0 ? -1 : state.freeCharters() > 0 ? 0 : Math.max(1, (state.freeAt() - System.currentTimeMillis()) / 1000);
        return new LegendsView(state.open(), state.gift(), state.tracked() == null ? "" : Keepers.of(state.tracked()).id(), all, LegendRules.MARKS_PER_CHARTER,
                LegendRules.FRAGMENTS_PER_STAR, LegendRules.FRAGMENTS_PER_GOLDEN_STAR, LegendRules.TRIES, state.freeCharters(), wait, state.freeTier());
    }

    /** What is told of a legendary the player has not met is how far along its trail they are, and nothing of what it is. */
    static LegendView legendView(Keepers keeper, boolean met, String island, boolean here, ProgressionStore.LegendProgress p) {
        var legend = keeper.legend;
        return new LegendView(keeper.id(), met, met ? legend.id() : null, met ? LegendRuns.name(legend) : "", met ? island : "", met ? legend.types().stream().sorted().toList() : List.of(), here,
                p.marks(), p.charters(), LegendRules.TRIES - p.tries(), p.fragments(), p.stars(), p.golden(), p.wins(), p.owned());
    }

    private static CraftView craftView(ServerPlayer player, CharterRules rules) {
        var odds = new ArrayList<OddView>();
        rules.corruptionOdds().forEach((outcome, percent) -> odds.add(new OddView(outcome.id(), Math.round(percent * 10) / 10.0)));
        return new CraftView(cost(player, rules.rerollCost(null)), cost(player, rules.rerollCost(0)), cost(player, rules.upgradeCost()),
                cost(player, rules.corruptCost()), odds);
    }

    private static CostView cost(ServerPlayer player, com.cobbleascend.domain.v1.CharterCost cost) {
        var material = MaterialId.fromId(cost.item());
        var spec = CurrencyItems.spec(material);
        return new CostView(spec.name(), spec.baseItem() + "@" + spec.model(), cost.count(), CharterPayment.carried(player, material));
    }

    static Map<String, String> starStates(AtlasRules rules, java.util.Set<String> lit) {
        var out = new LinkedHashMap<String, String>();
        for (var star : rules.stars())
            out.put(star.id(), star.tier() == 0 || lit.contains(star.id()) ? "lit" : rules.reachable(star.id(), lit) ? "open" : "locked");
        return out;
    }

    static Map<String, String> routeStates(AtlasRules rules, java.util.Set<String> lit) {
        var out = new LinkedHashMap<String, String>();
        for (var route : rules.routes()) {
            boolean from = route.from().equals(AtlasRules.HOME) || lit.contains(route.from());
            boolean to = route.to().equals(AtlasRules.HOME) || lit.contains(route.to());
            out.put(route.from() + "_" + route.to(), from && to ? "charted" : from || to ? "open" : "locked");
        }
        return out;
    }

    private static CharterView charterView(ProgressionStore.CharterRecord record, CharterRules rules) {
        var charter = record.charter();
        var run = rules.run(charter);
        var face = new ArrayList<RowView>();
        for (var modifier : charter.modifiers()) {
            var line = rules.line(modifier);
            face.add(new RowView(line.title(), modifier.level(), line.price(), line.reward()));
        }
        if (charter.corruption() == CharterCorruption.EVENED) face.add(new RowView("Evened", 0, "No traits or stars, capped levels", ""));
        var unique = charter.unique() == null ? null
                : new RowView(charter.unique().line().title(), 0, charter.unique().line().price(), charter.unique().line().reward());
        String type = charter.type();
        return new CharterView(record.id().toString(), record.revision(), type, Character.toUpperCase(type.charAt(0)) + type.substring(1),
                AtlasMaps.name(record.id(), type), charter.tier(), face, unique, Integer.toString(run.wilds()), Integer.toString(run.catches()),
                CharterRules.halves(run.rarityHalves()), run.bossPercent() + "%",
                charter.corruption() == null ? "" : charter.corruption().id(), charter.granted() == null ? "" : charter.granted().id());
    }
}
