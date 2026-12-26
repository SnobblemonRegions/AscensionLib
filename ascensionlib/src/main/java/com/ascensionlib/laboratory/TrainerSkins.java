package com.ascensionlib.laboratory;

import com.cobbleascend.domain.v1.Garrison;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.entity.npc.NPCPlayerModelType;
import com.cobblemon.mod.common.entity.npc.NPCPlayerTexture;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the trainers of the Laboratories and the Meridian Gate look like: 64x64 player skins drawn by tools/trainer_skins.py. Cobblemon sends an NPC's
 * player texture to every client near it and saves it with the entity, so the server hands the picture over and no client needs a file for it. For the
 * texture to be used the NPC must be drawn as {@code cobblemon:standard}, which the classes in data/ascensionlib/npcs name.
 */
final class TrainerSkins {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Garrison");

    static final String FOLDER = "/data/ascensionlib/trainer_skins/";
    /** How many different guards there are; which one a guard is follows from its id, so it stays the same person. */
    static final int GUARDS = 3;
    /** Cobblemon's aspect for the wide-armed player model. */
    private static final String WIDE_ARMS = "model-default";

    private static final byte[] MISSING = new byte[0];
    private static final Map<String, byte[]> LOADED = new ConcurrentHashMap<>();

    private TrainerSkins() {}

    /** The skin (a file name without its ending) for a trainer. */
    static String nameFor(boolean gate, Garrison.Rank rank, UUID id) {
        String place = gate ? "gate_" : "lab_";
        return place + switch (rank) {
            case GRUNT -> "guard_" + (1 + Math.floorMod(id.hashCode(), GUARDS));
            case LIEUTENANT -> gate ? "technician" : "lieutenant";
            case HEAD -> gate ? "director" : "head";
        };
    }

    /** Every skin the jar must hold. */
    static List<String> all() {
        var guards = Stream.of("gate_guard_", "lab_guard_").flatMap(kind -> java.util.stream.IntStream.rangeClosed(1, GUARDS).mapToObj(n -> kind + n));
        return Stream.concat(guards, Stream.of("gate_technician", "gate_director", "lab_lieutenant", "lab_head")).toList();
    }

    /** The picture's bytes, empty when it is not in the jar. */
    static byte[] read(String name) {
        return LOADED.computeIfAbsent(name, key -> {
            try (var in = TrainerSkins.class.getResourceAsStream(FOLDER + key + ".png")) {
                if (in != null) return in.readAllBytes();
                LOG.warn("The trainer skin {} is missing; such trainers wear Cobblemon's own", key);
            } catch (IOException failure) {
                LOG.warn("The trainer skin {} could not be read; such trainers wear Cobblemon's own", key, failure);
            }
            return MISSING;
        });
    }

    /**
     * Gives a trainer its skin if it wears none, new or loaded back from an older save. One that somebody has given another look is left alone. Changes
     * nothing else about it, and never throws: a trainer without its skin still guards.
     */
    static void dress(NPCEntity npc, boolean gate, Garrison.Rank rank) {
        try {
            var data = npc.getEntityData();
            var slot = NPCEntity.Companion.getNPC_PLAYER_TEXTURE();
            if (npc.getForcedResourceIdentifier() != null || data.get(slot).getModel() != NPCPlayerModelType.NONE) return;
            byte[] picture = read(nameFor(gate, rank, npc.getUUID()));
            if (picture.length == 0) return;
            data.set(slot, new NPCPlayerTexture(picture, NPCPlayerModelType.DEFAULT));
            npc.getAppliedAspects().add(WIDE_ARMS);
            npc.updateAspects();
        } catch (RuntimeException | LinkageError failure) {
            LOG.warn("A trainer could not be given its skin", failure);
        }
    }
}
