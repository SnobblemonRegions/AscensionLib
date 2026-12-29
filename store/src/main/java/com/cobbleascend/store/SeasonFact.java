package com.cobbleascend.store;

import java.util.UUID;

/** An operation the store is committing, as the season's counters see it. {@code pokemonId} and {@code detail} may be null. */
public record SeasonFact(Kind kind, UUID playerId, UUID operationId, UUID pokemonId, String detail) {}
