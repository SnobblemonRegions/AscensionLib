package com.ascensionlib.npc;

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
    public static final ResourceLocation PERSON = ResourceLocation.fromNamespaceAndPath("cobblemon", "standard");
    /** How many skins there are of each kind; a kind with one has no number in its file name. */
    public static final Map<String, Integer> SKINS = Map.ofEntries(Map.entry("gate_guard", 4), Map.entry("gate_technician", 3), Map.entry("gate_director", 1),
            Map.entry("lab_guard", 4), Map.entry("lab_lieutenant", 3), Map.entry("lab_head", 1), Map.entry("moon_raider", 3), Map.entry("moon_captain", 2), Map.entry("moon_guardian", 1),
            Map.entry("moon_baker", 1), Map.entry("moon_lamplighter", 1), Map.entry("moon_child", 1),
            Map.entry("cup_fighter", 3), Map.entry("cup_kell", 1), Map.entry("cup_amara", 1), Map.entry("cup_rusk", 1), Map.entry("cup_champion", 1), Map.entry("cup_herald", 1),
            Map.entry("ark_pirate", 3), Map.entry("ark_brine", 1), Map.entry("ark_flint", 1), Map.entry("ark_captain", 1), Map.entry("ark_mate", 1),
            Map.entry("rest_poacher", 3), Map.entry("rest_thorne", 1), Map.entry("rest_gall", 1), Map.entry("rest_varga", 1), Map.entry("rest_professor", 1),
            Map.entry("foundry_smelter", 3), Map.entry("foundry_bessa", 1), Map.entry("foundry_tarn", 1), Map.entry("foundry_pike", 1), Map.entry("foundry_hild", 1),
            Map.entry("foundry_nell", 1),
            Map.entry("roost_guard", 3), Map.entry("roost_petra", 1), Map.entry("roost_corin", 1), Map.entry("roost_isolde", 1), Map.entry("roost_solenne", 1), Map.entry("roost_fenn", 1),
            Map.entry("observatory_stargazer", 3), Map.entry("observatory_lyra", 1), Map.entry("observatory_castor", 1), Map.entry("observatory_mira", 1), Map.entry("observatory_altair", 1),
            Map.entry("observatory_tycho", 1),
            Map.entry("tree_scout", 3), Map.entry("tree_hazel", 1), Map.entry("tree_linden", 1), Map.entry("tree_bramble", 1), Map.entry("tree_yarrow", 1), Map.entry("tree_clover", 1),
            Map.entry("mirror_light", 2), Map.entry("mirror_dark", 2), Map.entry("mirror_aviva", 1), Map.entry("mirror_natan", 1), Map.entry("mirror_hannah", 1), Map.entry("mirror_otto", 1),
            Map.entry("fair_clown", 3), Map.entry("fair_milo", 1), Map.entry("fair_roxy", 1), Map.entry("fair_trixie", 1), Map.entry("fair_barnaby", 1), Map.entry("fair_penny", 1),
            Map.entry("tide_wrecker", 3), Map.entry("tide_gannet", 1), Map.entry("tide_hollis", 1), Map.entry("tide_dredge", 1), Map.entry("tide_morwen", 1), Map.entry("tide_cora", 1),
            Map.entry("relic_hunter", 3), Map.entry("relic_brannoc", 1), Map.entry("relic_tamsin", 1), Map.entry("relic_hedda", 1), Map.entry("relic_dagmar", 1), Map.entry("relic_nesta", 1));

    private TrainerLooks() {}

    public static String labKind(Garrison.Rank rank) {
        return switch (rank) {
            case GRUNT -> "lab_guard";
            case LIEUTENANT -> "lab_lieutenant";
            case HEAD -> "lab_head";
        };
    }

    /** The file of one skin; {@code pick} may be any number, and the same number always gives the same skin. */
    public static String file(String kind, int pick) {
        int count = SKINS.get(kind);
        return "/ascensionlib/trainer_skins/" + kind + (count == 1 ? "" : "_" + (Math.floorMod(pick, count) + 1)) + ".png";
    }

    /** The skin's picture (a png of 64 by 64), or null when it cannot be read. */
    public static byte[] picture(String kind) {
        try (var in = TrainerLooks.class.getResourceAsStream(file(kind, 0))) {
            return in == null ? null : in.readAllBytes();
        } catch (java.io.IOException unreadable) {
            return null;
        }
    }

    /** Dresses a trainer. The same trainer always gets the same skin. A skin that cannot be read leaves a plain Cobblemon trainer. */
    public static void dress(NPCEntity npc, String kind) {
        npc.setForcedResourceIdentifier(PERSON);
        String file = file(kind, npc.getUUID().hashCode());
        try {
            npc.loadTexture(TrainerLooks.class.getResource(file).toURI(), NPCPlayerModelType.DEFAULT);
        } catch (Exception unreadable) {
            LOG.warn("Could not put the skin {} on a trainer", file, unreadable);
            npc.unloadTexture();
        }
    }
}
