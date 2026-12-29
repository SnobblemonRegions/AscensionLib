package com.cobbleascend.domain.v1;

/**
 * What the run a Charter opens holds and forbids, worked out from its modifiers. {@code rarityHalves} counts half tiers (2 is rarity tier 1),
 * because a modifier can pay half a tier. {@code scoutLimit} is -1 for unlimited scouting; {@code wildsPerKnockout}, {@code fleeAfterTurns},
 * {@code ballLimit} and {@code minuteLimit} are 0 when that rule is off. {@code unique} is null on a Charter that was never corrupted.
 */
public record CharterRun(int wilds, int catches, int rarityHalves, int bossPercent, int scoutCost, int scoutLimit, int wildsPerKnockout,
                         int fleeAfterTurns, int ballLimit, int minuteLimit, boolean evened, CharterUnique unique) {}
