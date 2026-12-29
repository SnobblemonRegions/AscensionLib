package com.ascensionlib.welcome;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.LoggerFactory;

/** CobbleRaids' all-time leaderboards, read by reflection because the raid mod depends on this one. Without it, or with a different version, there are no boards. */
final class RaidBoards {
    private static boolean off;

    private RaidBoards() {}

    /** Who leads each all-time board: board id to {player id, player name, board title}. */
    static Map<String, String[]> leaders(Function<UUID, String> nameOf) {
        var out = new LinkedHashMap<String, String[]>();
        if (off) return out;
        try {
            Class<?> stat = Class.forName("com.cobbleraids.stats.LeaderboardStat"), scope = Class.forName("com.cobbleraids.stats.StatScope");
            Class<?> book = Class.forName("com.cobbleraids.stats.StatsBook");
            Object now = Class.forName("com.cobbleraids.stats.RaidStatsStore").getMethod("book").invoke(null);
            Method board = Class.forName("com.cobbleraids.stats.Leaderboards").getMethod("board", book, stat, scope, long.class, int.class, UUID.class, Function.class);
            Object allTime = scope.getField("ALL_TIME").get(null);
            for (Object s : stat.getEnumConstants()) {
                String id = (String) stat.getMethod("id").invoke(s);
                if (id.equals("raids_lost") || id.equals("raids_fled")) continue;          // nobody misses leading these
                Object result = board.invoke(null, now, s, allTime, 0L, 1, null, nameOf);
                for (Object row : (java.util.List<?>) result.getClass().getMethod("rows").invoke(result))
                    out.put(id, new String[]{row.getClass().getMethod("player").invoke(row).toString(), (String) row.getClass().getMethod("name").invoke(row),
                            (String) stat.getMethod("title").invoke(s)});
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
            off = true;
            LoggerFactory.getLogger("AscensionLib/Welcome").info("No raid leaderboards for Welcome Back ({})", absent.toString());
            out.clear();
        }
        return out;
    }
}
