"""What each expedition is known for (docs/EXPEDITIONS-DESIGN.md, "Loot"). No item, TM or booster pack is in two places: each is a reason to look for that one.
Nothing here is a laboratory's loot, and nothing is wallet currency. python tools/expeditions/loot.py prints and checks the pools.

vanilla: ingots and the like, in every chest. crate: the chests on the way. rare: hidden chests, and more in the vault. prize: the vault always holds one. tms: the vault always holds one.
packs: card packs by type, where the Cobblemon Cards mod is installed. jackpot: the vault's long shot."""

C, M = "cobblemon:", "minecraft:"
JACKPOT_PERCENT = 10
HIDDEN_PACK_PERCENT = 50


def c(name, weight=5, lo=1, hi=1): return (C + name, weight, lo, hi)
def m(name, weight=5, lo=1, hi=1): return (M + name, weight, lo, hi)


POOLS = {
    # ---------------------------------------------------------------- the Nether
    "hanging_foundry": {
        "vanilla": [m("iron_ingot", 10, 4, 10), m("copper_ingot", 8, 4, 12), m("coal", 6, 6, 14), m("iron_block", 3, 1, 3), m("anvil", 2), m("netherite_scrap", 1)],
        "crate": [c("heavy_ball", 7, 2, 4), c("fast_ball", 5, 1, 3), c("iron_ball", 3), c("cell_battery", 2)],
        "rare": [c("metal_coat"), c("charcoal_stick"), c("steel_gem", 4, 1, 2), c("fire_gem", 4, 1, 2), c("metal_powder", 3), c("magnet", 4)],
        "prize": [c("metal_alloy"), c("magmarizer"), c("auspicious_armor", 4), c("malicious_armor", 4), c("cherish_ball", 3, 2, 3)],
        "tms": ["flashcannon", "ironhead", "heavyslam", "steelbeam"], "packs": ["steel"], "jackpot": m("netherite_ingot")},
    "cinder_colosseum": {
        "vanilla": [m("golden_carrot", 8, 3, 7), m("arrow", 7, 8, 20), m("spectral_arrow", 5, 4, 10), m("gilded_blackstone", 5, 2, 5), m("shield", 3), m("gold_block", 2)],
        "crate": [c("x_attack", 6, 1, 3), c("x_speed", 6, 1, 3), c("x_special_attack", 6, 1, 3), c("protein", 4), c("carbos", 4), c("calcium", 4), c("level_ball", 5, 1, 3), c("full_heal", 5, 1, 2)],
        "rare": [c("muscle_band"), c("expert_belt"), c("black_belt"), c("punching_glove", 3), c("focus_band", 4), c("fighting_gem", 4, 1, 2), c("rocky_helmet", 3)],
        "prize": [c("choice_band"), c("choice_specs"), c("choice_scarf"), c("life_orb"), c("focus_sash"), c("assault_vest"), c("weakness_policy")],
        "tms": ["closecombat", "swordsdance", "bulkup", "drainpunch"], "packs": ["fighting"], "jackpot": c("ability_patch")},
    "dragons_rest": {
        "vanilla": [m("bone", 8, 4, 10), m("raw_gold", 7, 3, 8), m("bone_block", 5, 2, 5), m("diamond", 3, 1, 3), m("dragon_breath", 3, 1, 2), m("brush", 2)],
        "crate": [c("helix_sherd", 4), c("dome_sherd", 4), c("bygone_sherd", 3), c("hard_stone", 4), c("repeat_ball", 5, 1, 3)],
        "rare": [c("dragon_fang"), c("dragon_gem", 4, 1, 2), c("helix_fossil", 4), c("dome_fossil", 4), c("skull_fossil", 4), c("armor_fossil", 4), c("cover_fossil", 4), c("plume_fossil", 4), c("soft_sand", 3)],
        "prize": [c("dragon_scale"), c("old_amber_fossil"), c("jaw_fossil"), c("sail_fossil"), c("fossilized_drake", 3), c("fossilized_dino", 3)],
        "tms": ["dracometeor", "outrage", "dragondance", "earthpower"], "packs": ["dragon", "rock", "ground"], "jackpot": m("ancient_debris", 5, 2, 2)},
    "emberwing_roost": {
        "vanilla": [m("blaze_rod", 6, 1, 4), m("feather", 7, 3, 8), m("magma_cream", 5, 2, 5), m("fire_charge", 5, 2, 6), m("egg", 4, 2, 6), m("glowstone", 4, 2, 5)],
        "crate": [c("lava_cookie", 6, 1, 3), c("health_feather", 4), c("muscle_feather", 4), c("swift_feather", 4), c("nest_ball", 5, 1, 3)],
        "rare": [c("sharp_beak"), c("heat_rock", 4), c("flying_gem", 4, 1, 2), c("genius_feather", 4, 2, 4), c("clever_feather", 4, 2, 4), c("resist_feather", 4, 2, 4), c("air_balloon", 3)],
        "prize": [c("fire_stone", 5, 1, 2), c("flame_orb"), c("heavy_duty_boots"), c("oval_stone", 3), c("razor_claw", 4)],
        "tms": ["bravebird", "flareblitz", "heatwave", "roost"], "packs": ["fire", "flying"], "jackpot": c("lucky_egg")},
    "meridian_gate": {
        "vanilla": [m("ender_pearl", 8, 2, 4), m("obsidian", 6, 3, 7), m("quartz", 7, 5, 12), m("redstone", 7, 5, 14), m("crying_obsidian", 4, 1, 4), m("ender_chest", 2)],
        "crate": [c("dusk_ball", 8, 2, 4), c("timer_ball", 5, 1, 3), c("smoke_ball", 3)],
        "rare": [c("spell_tag"), c("ghost_gem", 4, 1, 2), c("ring_target", 2), c("eject_button", 4), c("eject_pack", 4), c("room_service", 3), c("red_card", 4)],
        "prize": [c("beast_ball", 6, 2, 3), c("reaper_cloth"), c("dusk_stone", 5, 1, 2), c("terrain_extender", 4), c("ability_shield", 4)],
        "tms": ["trickroom", "shadowball", "poltergeist", "phantomforce"], "packs": ["ghost", "electric"], "jackpot": c("covert_cloak")},
    # ---------------------------------------------------------------- the End
    "starfall_observatory": {
        "vanilla": [m("lapis_lazuli", 9, 5, 14), m("experience_bottle", 7, 3, 8), m("end_rod", 5, 2, 6), m("tinted_glass", 4, 2, 5), m("lapis_block", 3, 1, 3), m("spyglass", 2)],
        "crate": [c("exp_candy_m", 6, 1, 2), c("quick_ball", 6, 1, 3), c("sky_tumblestone", 5, 2, 5)],
        "rare": [c("twisted_spoon"), c("wise_glasses"), c("zoom_lens", 4), c("psychic_gem", 4, 1, 2), c("light_clay", 4), c("exp_candy_l", 4, 1, 2)],
        "prize": [c("sun_stone", 5, 1, 2), c("wide_lens"), c("scope_lens"), c("star_sweet"), c("starf_berry", 4, 1, 2)],
        "tms": ["meteorbeam", "psychic", "futuresight", "gravity"], "packs": ["psychic"], "jackpot": c("exp_candy_xl", 5, 3, 3)},
    "lost_ark": {
        "vanilla": [m("gold_ingot", 9, 3, 9), m("gold_nugget", 6, 6, 16), m("emerald", 6, 2, 6), m("lead", 4, 1, 2), m("name_tag", 2), m("saddle", 2)],
        "crate": [c("relic_coin", 9, 4, 10), c("lure_ball", 5, 1, 3), c("dive_ball", 5, 1, 3), c("net_ball", 5, 1, 3)],
        "rare": [c("mystic_water"), c("water_gem", 4, 1, 2), c("damp_rock", 4), c("water_stone", 4), c("shell_bell", 4), c("quick_claw", 3)],
        "prize": [c("kings_rock"), c("deep_sea_tooth"), c("deep_sea_scale"), c("prism_scale"), c("masterpiece_teacup", 3), c("relic_coin", 4, 30, 50)],
        "tms": ["surf", "hydropump", "hurricane", "payday"], "packs": ["water", "ice"], "jackpot": m("elytra")},
    "hollow_moon": {
        "vanilla": [m("cookie", 6, 3, 8), m("slime_ball", 6, 2, 6), m("calcite", 5, 4, 10), m("sea_lantern", 4, 1, 4), m("pearlescent_froglight", 3, 1, 3), m("pink_petals", 4, 2, 6), m("cake", 2)],
        "crate": [c("moon_ball", 8, 2, 4), c("heal_ball", 5, 1, 3), c("moomoo_milk", 5, 1, 2), c("potato_mochi", 5, 1, 3), c("muscle_mochi", 3), c("swift_mochi", 3), c("genius_mochi", 3)],
        "rare": [c("fairy_feather"), c("fairy_gem", 4, 1, 2), c("strawberry_sweet", 4), c("love_sweet", 4), c("ribbon_sweet", 4), c("soothe_bell"), c("fresh_start_mochi", 3)],
        "prize": [c("moon_stone", 5, 1, 2), c("dream_ball", 5, 2, 3), c("whipped_dream"), c("sachet"), c("love_ball", 4, 2, 3)],
        "tms": ["playrough", "dazzlinggleam", "calmmind", "mistyexplosion"], "packs": ["fairy"], "jackpot": c("ability_capsule")},
    "chorus_worldtree": {
        "vanilla": [m("chorus_fruit", 8, 3, 8), m("bone_meal", 6, 4, 10), m("glow_berries", 6, 3, 8), m("honeycomb", 5, 2, 5), m("honey_bottle", 4, 1, 3), m("golden_apple", 3)],
        "crate": [c("friend_ball", 5, 1, 3), c("lum_berry", 5, 1, 3), c("sitrus_berry", 6, 2, 4), c("lansat_berry", 2), c("revival_herb", 5, 1, 2), c("rich_mulch", 4, 2, 4)],
        "rare": [c("miracle_seed"), c("grass_gem", 4, 1, 2), c("bug_gem", 4, 1, 2), c("silver_powder"), c("tart_apple", 4), c("sweet_apple", 4), c("syrupy_apple", 3), c("sticky_barb", 2)],
        "prize": [c("leaf_stone", 5, 1, 2), c("bold_mint", 4), c("adamant_mint"), c("modest_mint"), c("jolly_mint"), c("timid_mint"), c("bright_powder", 4)],
        "tms": ["leafstorm", "gigadrain", "uturn", "solarbeam"], "packs": ["grass", "bug", "poison"], "jackpot": c("leftovers")},
    "mirrored_temple": {
        "vanilla": [m("coal_block", 6, 1, 3), m("quartz_block", 6, 2, 5), m("book", 6, 1, 4), m("candle", 5, 2, 4), m("glow_ink_sac", 4, 2, 5), m("ink_sac", 4, 2, 5), m("soul_lantern", 4, 1, 3)],
        "crate": [c("luxury_ball", 6, 1, 3), c("premier_ball", 6, 2, 4), c("black_tumblestone", 5, 2, 5), c("persim_berry", 4, 1, 3)],
        "rare": [c("black_glasses"), c("silk_scarf"), c("dark_gem", 4, 1, 2), c("normal_gem", 4, 1, 2), c("white_herb", 4), c("mental_herb", 4), c("power_herb", 4)],
        "prize": [c("scroll_of_darkness"), c("scroll_of_waters"), c("dawn_stone"), c("shiny_stone"), c("destiny_knot", 4), c("link_cable", 4)],
        "tms": ["darkpulse", "foulplay", "roleplay", "doubleteam"], "packs": ["dark", "normal"], "jackpot": c("mirror_herb")},
    # ---------------------------------------------------------------- the overworld: their packs go by generation
    "midnight_carnival": {
        "vanilla": [m("firework_rocket", 9, 4, 12), m("gunpowder", 7, 3, 8), m("pumpkin_pie", 6, 2, 5), m("note_block", 5, 1, 3), m("redstone_lamp", 4, 1, 4), m("jukebox", 2), m("music_disc_otherside", 1)],
        "crate": [c("safari_ball", 7, 2, 4), c("sport_ball", 5, 1, 3), c("park_ball", 5, 1, 3), c("casteliacone", 5, 1, 2), c("rage_candy_bar", 5, 1, 2)],
        "rare": [c("light_ball"), c("electric_gem", 4, 1, 2), c("berry_sweet", 4), c("clover_sweet", 4), c("flower_sweet", 4), c("blunder_policy", 3), c("rare_candy", 4, 1, 2)],
        "prize": [c("thunder_stone", 5, 1, 2), c("electirizer"), c("throat_spray"), c("metronome", 4), c("big_malasada", 3, 2, 4)],
        "tms": ["thunderbolt", "voltswitch", "explosion", "metronome"], "packs": ["gen2", "gen5", "gen9"], "jackpot": c("loaded_dice")},
    "tidelight": {
        "vanilla": [m("dried_kelp_block", 7, 2, 5), m("salmon", 7, 3, 8), m("packed_ice", 6, 4, 10), m("sponge", 4, 1, 3), m("blue_ice", 4, 1, 4), m("turtle_scute", 3, 1, 3), m("trident", 1)],
        "crate": [c("azure_ball", 7, 2, 4), c("ultra_ball", 5, 1, 3), c("ice_heal", 4, 1, 3), c("passho_berry", 4, 1, 3), c("yache_berry", 4, 1, 3), c("max_ether", 3)],
        "rare": [c("never_melt_ice"), c("ice_gem", 4, 1, 2), c("icy_rock", 4), c("absorb_bulb", 4), c("luminous_moss", 4), c("utility_umbrella", 3), c("float_stone", 3)],
        "prize": [c("ice_stone", 5, 1, 2), c("shed_shell", 4), c("safety_goggles", 4), c("galarica_wreath", 4), c("full_restore", 3, 2, 3)],
        "tms": ["icebeam", "blizzard", "waterfall", "flipturn"], "packs": ["gen3", "gen6", "gen7"], "jackpot": c("clear_amulet")},
    "sleeping_colossus": {
        "vanilla": [m("clay_ball", 7, 6, 14), m("raw_copper", 7, 4, 12), m("raw_iron", 7, 4, 10), m("moss_block", 6, 4, 10), m("waxed_copper_bulb", 4, 1, 3), m("emerald_block", 2), m("lodestone", 1)],
        "crate": [c("ancient_poke_ball", 7, 2, 4), c("ancient_great_ball", 5, 1, 3), c("ancient_heavy_ball", 4, 1, 3), c("ancient_feather_ball", 4, 1, 3), c("charti_berry", 4, 1, 3), c("shuca_berry", 4, 1, 3), c("tumblestone", 3, 2, 5)],
        "rare": [c("rock_gem", 5, 1, 2), c("ground_gem", 5, 1, 2), c("smooth_rock"), c("ancient_ultra_ball", 4, 1, 3), c("ancient_leaden_ball", 3, 1, 2), c("everstone", 4), c("grip_claw", 4)],
        "prize": [c("eviolite", 5), c("protector", 5), c("ancient_gigaton_ball", 4, 2, 3), c("ancient_jet_ball", 4, 2, 3), c("automaton_armor_trim_smithing_template", 3)],
        "tms": ["earthquake", "stoneedge", "bodypress", "highhorsepower"], "packs": ["gen1", "gen4", "gen8"], "jackpot": c("ancient_origin_ball")},
}
# What wallet currency looks like (design/currency-items.json): never here, or a player would take one for the other.
WALLET_LOOKS = {M + n for n in ("glowstone_dust", "amethyst_shard", "heart_of_the_sea", "echo_shard", "nether_star", "prismarine_crystals", "nautilus_shell", "ghast_tear", "prismarine_shard", "disc_fragment_5", "knowledge_book")}


def check():
    """Every item, TM and pack belongs to one place only."""
    owner = {}
    for place, pool in POOLS.items():
        items = {e[0] for part in ("vanilla", "crate", "rare", "prize") for e in pool[part]} | {pool["jackpot"][0]}
        for thing in items | {"tm:" + t for t in pool["tms"]} | {"pack:" + p for p in pool["packs"]}:
            assert owner.setdefault(thing, place) == place, f"{thing} is in both {owner[thing]} and {place}"
            assert thing not in WALLET_LOOKS, thing
    return owner


def entry(e):
    name, weight, lo, hi = e
    out = {"type": "minecraft:item", "name": name, "weight": weight}
    if hi > 1:
        out["functions"] = [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}]
    return out


def tables(place):
    """{path under loot_table/: table} for one place. The Java looks them up by these names (Expeditions.Chest)."""
    check()
    p = POOLS[place]
    roll = lambda lo, hi, entries, **more: {"rolls": lo if lo == hi else {"type": "minecraft:uniform", "min": lo, "max": hi}, "entries": [entry(e) for e in entries], **more}
    chance = lambda percent: {"conditions": [{"condition": "minecraft:random_chance", "chance": percent / 100}]}
    tm = {"rolls": 1, "entries": [{"type": "minecraft:item", "name": C + "technical_machine", "weight": 1,
                                   "functions": [{"function": "minecraft:set_components", "components": {"cobblemon:tm_move": {"move": move}}}]} for move in p["tms"]]}
    pack = lambda **more: {"fabric:load_conditions": [{"condition": "fabric:all_mods_loaded", "values": ["cobblemon-cards"]}], "type": "minecraft:chest",
                           "pools": [roll(1, 1, [("cobblemon-cards:booster_pack_" + t, 1, 1, 1) for t in p["packs"]], **more)]}
    table = lambda *pools: {"type": "minecraft:chest", "pools": list(pools)}
    base = f"chests/expedition/{place}/"
    return {base + "crate.json": table(roll(1, 2, p["crate"]), roll(1, 2, p["vanilla"])),
            base + "hidden.json": table(roll(2, 2, p["rare"]), roll(1, 1, p["crate"]), roll(1, 2, p["vanilla"])),
            base + "vault.json": table(roll(1, 1, p["prize"]), tm, roll(2, 3, p["rare"]), roll(2, 3, p["vanilla"]), roll(1, 1, [p["jackpot"]], **chance(JACKPOT_PERCENT))),
            base + "cards/hidden.json": pack(**chance(HIDDEN_PACK_PERCENT)), base + "cards/vault.json": pack()}


if __name__ == "__main__":
    print(len(check()), "different things in", len(POOLS), "places, none shared")
