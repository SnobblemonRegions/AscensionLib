package com.ascensionlib.laboratory;

import com.cobbleascend.domain.v1.Garrison;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.entity.npc.NPCPlayerModelType;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * What the trainers wear. Cobblemon draws a person whose look it does not know as a green stand-in doll, so every trainer is given the look of a plain
 * person ({@code cobblemon:standard}) and one of our skins. The skin's pixels travel with the trainer, so players need nothing installed.
 * The skins are drawn by {@code tools/trainer_skins.py}.
 */
public final class TrainerLooks {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib/garrison");
    static final ResourceLocation PERSON = ResourceLocation.fromNamespaceAndPath("cobblemon", "standard");
    /** How many skins there are of each kind; a kind with one has no number in its file name. */
    static final Map<String, Integer> SKINS = Map.of("gate_guard", 4, "gate_technician", 3, "gate_director", 1, "lab_guard", 4, "lab_lieutenant", 3, "lab_head", 1);

    private TrainerLooks() {}

    static String kind(boolean gate, Garrison.Rank rank) {
        return switch (rank) {
            case GRUNT -> gate ? "gate_guard" : "lab_guard";
            case LIEUTENANT -> gate ? "gate_technician" : "lab_lieutenant";
            case HEAD -> gate ? "gate_director" : "lab_head";
        };
    }

    /** The file of one skin; {@code pick} may be any number, and the same number always gives the same skin. */
    static String file(String kind, int pick) {
        int count = SKINS.get(kind);
        return "/ascensionlib/trainer_skins/" + kind + (count == 1 ? "" : "_" + (Math.floorMod(pick, count) + 1)) + ".png";
    }

    /** Dresses a trainer. The same trainer always gets the same skin. A skin that cannot be read leaves a plain Cobblemon trainer. */
    static void dress(NPCEntity npc, boolean gate, Garrison.Rank rank) {
        npc.setForcedResourceIdentifier(PERSON);
        String file = file(kind(gate, rank), npc.getUUID().hashCode());
        try {
            npc.loadTexture(TrainerLooks.class.getResource(file).toURI(), NPCPlayerModelType.DEFAULT);
        } catch (Exception unreadable) {
            LOG.warn("Could not put the skin {} on a trainer", file, unreadable);
            npc.unloadTexture();
        }
    }
}
