package com.ascensionlib.season.counters;

import com.cobbleascend.store.SeasonFact;
import com.cobbleascend.store.SeasonTick;
import java.util.List;
import java.util.UUID;

/**
 * The counts that belong to operations the store commits anyway (a finished Charter, a crafted star, a filled request). The store asks inside its own
 * transaction, so the operation and its count are saved together or not at all. No Minecraft in here, and it must stay quick.
 */
final class StoreCounts {
    private StoreCounts() {}

    static List<SeasonTick> map(SeasonFact fact) {
        var player = fact.playerId();
        if (player == null) return List.of();
        String detail = fact.detail() == null ? "" : fact.detail();
        String op = fact.operationId().toString();
        return switch (fact.kind()) {
            case PROFESSOR_TURN_IN -> detail.contains(":filled") ? List.of(tick(player, "beacon_requests", op), tick(player, "light:request", op)) : List.of();
            // calling a study back is "recall:", starting one "start:"
            case RESEARCH_STUDY -> detail.startsWith("collect:") ? List.of(tick(player, "hours_study", op)) : List.of();
            case UPGRADE -> List.of(tick(player, "hours_traits", op));
            case CRAFT_STAR -> List.of(tick(player, "stars_make", op));
            case MAP_CHARTER -> List.of(tick(player, "stars_first_map", op), tick(player, "light:charter", op));
            case CHART_STAR -> charted(player, fact.operationId(), detail);
            case BOSS_SPOILS -> List.of(tick(player, "stars_crown", op));
            case LEGEND_END -> List.of(detail.split(" ")).contains("won") ? List.of(tick(player, "stars_keeper", op)) : List.of();
            case LEGEND_TRY -> detail.isBlank() ? List.of() : List.of(tick(player, "road_keepers", detail.split(" ")[0]));
            default -> List.of();
        };
    }

    /**
     * "star type". A finished map lights its star with an id made from its Charter (a name UUID, version 3); a portal onto a plain island lights
     * it at the door with a random id. Only the first is a finished Charter, so walking in and out counts for nothing.
     */
    private static List<SeasonTick> charted(UUID player, UUID operation, String detail) {
        int space = detail.lastIndexOf(' ');
        if (operation.version() != 3 || space < 0 || space == detail.length() - 1) return List.of();
        return List.of(tick(player, "stars_six_types", detail.substring(space + 1)));
    }

    private static SeasonTick tick(UUID player, String target, String mark) { return new SeasonTick(player, target, mark, 1); }
}
