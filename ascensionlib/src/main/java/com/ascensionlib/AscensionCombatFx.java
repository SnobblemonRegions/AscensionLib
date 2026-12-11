package com.ascensionlib;

import com.cobbleascend.domain.v1.BattleFx;
import com.cobbleascend.domain.v1.CombatSnapshot;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Read-only contract for a mod that fights in real time instead of through Cobblemon's turn-based Showdown battle (ascensionDungeons).
 * It says which affixes a Pokemon holds; the caller applies them with its own damage maths. Signatures use only {@code java.*} and
 * {@code Object}, so a caller can reach it by reflection when the library is optional for it. Call on the server thread.
 */
public final class AscensionCombatFx {
    private AscensionCombatFx() {}

    /**
     * The affixes a Pokemon fights with, one string per effect in slot order: {@code affixId|percent|type} (type empty when the
     * affix has none, otherwise lower case such as {@code water}). A player's Pokemon uses its committed profile; any other Pokemon is
     * rated as a wild one at {@code tier} (the rating a Scouter previews), so call it for dungeon Pokemon with the zone's tier.
     *
     * @param pokemon a {@code com.cobblemon.mod.common.pokemon.Pokemon}
     * @param tier    1..10, used only for a Pokemon without an owner
     * @return the effects, empty when it has none, no running world, or {@code pokemon} is not a Pokemon
     */
    public static List<String> effectsOf(Object pokemon, int tier) {
        var out = new ArrayList<String>();
        if (!(pokemon instanceof Pokemon p)) return out;
        var service = AscensionApi.service();
        if (service.isEmpty()) return out;
        Optional<CombatSnapshot> snapshot;
        if (p.isPlayerOwned()) {
            snapshot = service.get().snapshot(p);
        } else {
            var rating = service.get().previewWild(p, Math.max(1, Math.min(10, tier)));
            snapshot = Optional.of(new CombatSnapshot(CombatSnapshot.Source.ENEMY, p.getUuid().toString(), rating.rarity(),
                    service.get().rules().catalogVersion(), rating.slots(), null));
        }
        if (snapshot.isEmpty()) return out;
        for (var effect : BattleFx.effectsOf(snapshot.get())) {
            out.add(effect.affixId() + "|" + effect.percent() + "|" + (effect.type() == null ? "" : effect.type().toLowerCase(java.util.Locale.ROOT)));
        }
        return out;
    }

    /**
     * As {@link #effectsOf}, for a dungeon Pokemon rated at a Threat band instead of a zone tier: the enemy a declared
     * {@code threat_N} encounter enemy would be (its rarity mix, rank credits and, at band 7, a Unique), with no battle. The same
     * Pokemon always gets the same rating. Works whether or not {@code threat.enabled} is on; a caller that follows that setting asks
     * {@link AscensionEncounters#threatEnabled()}. A player's Pokemon still uses its committed profile.
     *
     * @param pokemon a {@code com.cobblemon.mod.common.pokemon.Pokemon}
     * @param band    1..7 ({@code threat_1} to {@code threat_7}); anything else gives no effects
     * @return the effects as {@code affixId|percent|type}, empty when it has none, no running world, or {@code pokemon} is not a Pokemon
     */
    public static List<String> effectsAtThreat(Object pokemon, int band) {
        var out = new ArrayList<String>();
        if (!(pokemon instanceof Pokemon p) || band < 1 || band > 7) return out;
        var service = AscensionApi.service();
        if (service.isEmpty()) return out;
        Optional<CombatSnapshot> snapshot;
        if (p.isPlayerOwned()) {
            snapshot = service.get().snapshot(p.getUuid());
        } else {
            var types = new ArrayList<String>();
            types.add(p.getPrimaryType().getName().toLowerCase(java.util.Locale.ROOT));
            if (p.getSecondaryType() != null) types.add(p.getSecondaryType().getName().toLowerCase(java.util.Locale.ROOT));
            snapshot = com.ascensionlib.scout.ScoutEncounters.threatEnemy(p.getUuid().toString(), band, types);
        }
        if (snapshot.isEmpty()) return out;
        for (var effect : BattleFx.effectsOf(snapshot.get())) {
            out.add(effect.affixId() + "|" + effect.percent() + "|" + (effect.type() == null ? "" : effect.type().toLowerCase(java.util.Locale.ROOT)));
        }
        return out;
    }

    /** The rarity a dungeon Pokemon has at a Threat band ({@link #effectsAtThreat}), such as {@code EPIC}; empty when it cannot be rated. */
    public static String rarityAtThreat(Object pokemon, int band) {
        if (!(pokemon instanceof Pokemon p) || p.isPlayerOwned() || band < 1 || band > 7) return "";
        var types = new ArrayList<String>();
        types.add(p.getPrimaryType().getName().toLowerCase(java.util.Locale.ROOT));
        if (p.getSecondaryType() != null) types.add(p.getSecondaryType().getName().toLowerCase(java.util.Locale.ROOT));
        return com.ascensionlib.scout.ScoutEncounters.threatEnemy(p.getUuid().toString(), band, types).map(s -> s.rarity().name()).orElse("");
    }

    /** The per-channel ceilings, in percent: {@code [outgoingDamage, incomingReduction, healing]}. */
    public static int[] caps() {
        var rules = AscensionApi.rules();
        if (rules.isEmpty()) return new int[] {100, 50, 50};
        var base = rules.get().base();
        return new int[] {base.cap("outgoingDamage"), base.cap("incomingReduction"), base.cap("healing")};
    }
}
