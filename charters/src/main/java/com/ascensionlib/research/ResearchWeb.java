package com.ascensionlib.research;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.web.WebSprites;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.FieldResearch;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.Serums;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Research Journal page ({@code research.html}), opened by the Research Journal item: the player's families as specimen jars, the study on
 * their Bench, the serum rack and their boss research. Read-only: the page only asks for its data ({@code ascension_research_ready}), so there is
 * nothing on it to forge.
 */
public final class ResearchWeb {
    private static final Map<String, String> TYPES = new ConcurrentHashMap<>();
    /** Pictures sent per open page: the most researched families' species come first, the rest show their name. */
    private static final int MAX_SPRITES = 60;

    private ResearchWeb() {}

    public static void register() {
        WebUi.listen("ascension_research_ready", (player, o) -> {
            if (RateLimit.allow(player.getUUID(), "research.view", 6, 3)) send(player);
        });
    }

    public static boolean open(ServerPlayer player) {
        if (AscensionApi.store().isEmpty()) {
            player.sendSystemMessage(Component.literal("Ascension progression is not running."));
            return false;
        }
        return WebUi.open(player, "research.html");
    }

    static void send(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        var id = player.getUUID();
        long now = System.currentTimeMillis();
        var crafts = new EnumMap<Serums.Kind, Integer>(Serums.Kind.class);
        var held = new EnumMap<MaterialId, Long>(MaterialId.class);
        var wallet = store.wallet(id);
        for (var kind : Serums.Kind.values()) {
            crafts.put(kind, store.researchCounter(id, kind.id, kind.periodOf(now)));
            held.put(kind.material(), wallet.balance(kind.material()));
        }
        var page = ResearchView.build(new ResearchView.Inputs(ResearchCatalog.get(), store.researchLedger(id),
                store.researchItems(id, FieldResearch.Item.BOSS_SAMPLE), store.researchItems(id, FieldResearch.Item.DATA_DRIVE).getOrDefault("", 0),
                store.researchStudy(id), store.armedSerums(id), crafts, held, now, ResearchWeb::typeOf,
                s -> new ResearchView.BossSource(typesOf(s), BossIntel.of(player.server).get(s))));
        // pictures first, so the jars' critters can arrive with the data: every visible species, the studied one and the bosses
        var species = new ArrayList<String>();
        if (page.study() != null) species.add(spriteId(page.study().species()));
        for (var family : page.families()) for (var stage : family.stages()) for (var s : stage) if (!s.species().isEmpty()) species.add(spriteId(s.species()));
        WebSprites.feed(player, species.size() > MAX_SPRITES ? species.subList(0, MAX_SPRITES) : species);
        WebUi.emit(player, "researchView", page);
    }

    /** The id {@link WebSprites#feed} expects: Cobblemon's species are bare in the catalog. */
    static String spriteId(String species) { return species.indexOf(':') >= 0 ? species : ResearchCatalog.COBBLEMON + ":" + species; }

    /** A species' types ({@code [fire, flying]}), empty when Cobblemon does not know it. */
    static java.util.List<String> typesOf(String species) {
        try {
            var found = PokemonSpecies.INSTANCE.getByIdentifier(ResourceLocation.parse(spriteId(species)));
            if (found == null) return java.util.List.of();
            var out = new java.util.ArrayList<String>();
            out.add(found.getPrimaryType().getName().toLowerCase(Locale.ROOT));
            if (found.getSecondaryType() != null) out.add(found.getSecondaryType().getName().toLowerCase(Locale.ROOT));
            return out;
        } catch (RuntimeException | LinkageError unknown) {
            return java.util.List.of();
        }
    }

    /** A species' primary type id ({@code fire}), or "" when Cobblemon does not know it. Cached: types do not change while the server runs. */
    static String typeOf(String species) {
        return TYPES.computeIfAbsent(species, s -> {
            try {
                var found = PokemonSpecies.INSTANCE.getByIdentifier(ResourceLocation.parse(spriteId(s)));
                return found == null ? "" : found.getPrimaryType().getName().toLowerCase(Locale.ROOT);
            } catch (RuntimeException | LinkageError unknown) {
                return "";
            }
        });
    }
}
