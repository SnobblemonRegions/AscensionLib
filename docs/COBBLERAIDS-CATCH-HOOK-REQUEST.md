# Request to CobbleRaids: boss research raises the raid catch chance

AscensionLib's Field Research gives each player **boss research** on a species, from 0 to 100%. Players earn it by analysing Boss Samples at
the Research Bench, and every won raid gives a sample. Design decision 19 (`docs/FIELD-RESEARCH-DESIGN.md`) says boss research raises that
player's chance to catch that species' defeated raid boss:

```
chance = min(base x (1 + boss research), 25%)      a base already above 25% is left as it is
```

AscensionLib cannot change a CobbleRaids catch on its own, and must not patch CobbleRaids. This is the one call we ask CobbleRaids to make.

## What AscensionLib provides (built, AscensionLib 1.3.0)

`com.ascensionlib.AscensionResearch` takes only `java.*` types, so CobbleRaids can reach it by reflection, the same way it already reaches
`AscensionRewards` and `AscensionEncounters`:

```java
public static double raidCatchChance(UUID player, String speciesId, double base)
```

- `speciesId`: the boss's species as CobbleRaids holds it, `cobblemon:garchomp` (a bare `garchomp` works too).
- `base`: 0 to 1. It returns the chance to use, 0 to 1.
- **It never lowers a chance.** Without AscensionLib running, for an unknown species, for a player with no research, or on any internal
  failure, it returns `base` (NaN or a negative base gives 0). It never throws.
- Call it on the server thread. It is a map read, cheap enough for every throw.

## Where the call goes in CobbleRaids (0.8.189)

`RaidCaptureSessionService.rollAndAttachPokemon` builds the chance as:

```java
double chance = RaidCaptureMath.finalChance(tier.baseChance(), tier.stabilizationCap(), tier.throwCap(), session.stabilizationQuality(), throwQuality);
```

Raise **the tier's base chance** before it goes in, not the final chance. Boss research then scales the base as the rule says, and the
player's timing bonus (stabilisation and throw) still adds on top within CobbleRaids' own caps:

```java
double base = tier.baseChance();
base = AscensionLibCatch.raidCatchChance(session.playerId(), session.species().toString(), base);   // the hook
double chance = RaidCaptureMath.finalChance(base, tier.stabilizationCap(), tier.throwCap(), session.stabilizationQuality(), throwQuality);
```

with a small reflective bridge, so AscensionLib stays optional for CobbleRaids:

```java
final class AscensionLibCatch {
    private static final java.lang.invoke.MethodHandle CALL = find();

    private static java.lang.invoke.MethodHandle find() {
        try {
            Class<?> api = Class.forName("com.ascensionlib.AscensionResearch");
            return java.lang.invoke.MethodHandles.publicLookup().findStatic(api, "raidCatchChance",
                    java.lang.invoke.MethodType.methodType(double.class, java.util.UUID.class, String.class, double.class));
        } catch (ReflectiveOperationException | LinkageError absent) {
            return null;                                   // AscensionLib not installed, or older than 1.3.0
        }
    }

    static double raidCatchChance(java.util.UUID player, String species, double base) {
        if (CALL == null) return base;
        try {
            return (double) CALL.invokeExact(player, species, base);
        } catch (Throwable failure) {
            return base;                                   // a catch must never break because of the library
        }
    }
}
```

Use whatever names CobbleRaids prefers for the player and species accessors on the session.

## Showing it to the player (optional, nice to have)

When the chance was raised, a line in the capture result helps players see why their research matters, for example
"Boss research +60%: catch chance 12% -> 19%". AscensionLib's Research Journal already shows each boss's multiplier, so the line is a bonus.

## How we will check it

- **AscensionLib:** unit tests cover the rule (`FieldResearchTest`: the cap, a base above the cap, bad input) and the API's fallbacks.
- **Live:** with the hook in, a player with 100% boss research on a species catches it at twice the base chance (up to 25%), and a player with
  none at the base.
