package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.MeridianGate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;

/** The Meridian Gate: two generators and their technicians, four survey posts, the gate console, and Director Voss. */
final class GateVenue extends Venue {
    GateVenue() {
        super(MeridianGate.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Gate Guard", "gate_grunt", "gate_guard", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Gate Guard", "gate_grunt", "gate_guard", false, false),
                new Person(2, MeridianGate.WEST, new Marker(Rank.LIEUTENANT, false), "", "Gate Technician", "gate_lieutenant", "gate_technician", false, false),
                new Person(4, MeridianGate.EAST, new Marker(Rank.LIEUTENANT, false), "", "Gate Technician", "gate_lieutenant", "gate_technician", false, false),
                new Person(3, MeridianGate.LEAD, new Marker(Rank.HEAD, false), "", "Director Voss", "gate_head", "gate_director", false, false)));
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.marker().rank()) {
            case GRUNT -> new String[] {"Nobody goes near the gate! Director's orders!", "How did you get in here? Stop right there!"}[pick];
            case LIEUTENANT -> new String[] {"Hands off my generator! If it starts, the gate starts.", "The power stays off. You will have to go through me."}[pick];
            case HEAD -> new String[] {"You set the gate? Good. Then nothing but you stands in my way.", "It is open again. I will not let you close it."}[pick];
        };
    }

    @Override public String waits(Person person) { return "Look all you like. Without power and the right symbols, this ring is scrap."; }
    @Override public String tooEarly(Person person) { return "That settles nothing while the gate is dead. Set it, and face me then."; }
    @Override public String yields(Person person) { return person.marker().rank() == Rank.HEAD ? "Enough. Take the vault, and shut that thing down." : "Fine! Start it. You will regret it."; }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith("generator_")) return Optional.of(new String[] {MeridianGate.GENERATORS, thing.substring(10)});
        if (thing.startsWith("symbol_")) return Optional.of(new String[] {MeridianGate.SYMBOLS, thing.substring(7)});
        return thing.equals("console") ? Optional.of(new String[] {MeridianGate.LOCK, MeridianGate.DONE}) : Optional.empty();
    }

    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        var mark = mark(thing.id()).orElse(null);
        if (mark == null) return;
        switch (mark[0]) {
            case MeridianGate.GENERATORS -> {
                if (visit.progress.of(mark[0]).contains(mark[1])) ExpeditionRuntime.tell(player, "This generator is already running.", ChatFormatting.GRAY);
                else if (!visit.beaten.contains(mark[1])) {
                    GarrisonRuntime.ensurePost(level, site.key(), mark[1]);
                    ExpeditionRuntime.refuse(player, "Locked. Beat the technician who guards this generator first.");
                }
                else if (ExpeditionRuntime.report(player, site, mark[0], mark[1])) ExpeditionRuntime.sound(player, SoundEvents.BEACON_ACTIVATE, 1.0f, 0.8f);
            }
            case MeridianGate.SYMBOLS -> {
                int place = Integer.parseInt(mark[1]);
                var symbol = MeridianGate.code(site.key(), player.getUUID()).get(place - 1);
                ExpeditionRuntime.say(player, site, "Survey post: dial " + place + " is the " + symbol.title() + ".");
                if (ExpeditionRuntime.report(player, site, mark[0], mark[1])) ExpeditionRuntime.sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 1.2f);
            }
            default -> {
                var step = expedition().step(MeridianGate.LOCK);
                var missing = expedition().missing(step, visit.progress);
                if (expedition().finished(step, visit.progress)) {
                    if (!visit.beaten.contains(MeridianGate.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), MeridianGate.LEAD);
                    ExpeditionRuntime.tell(player, "The gate is set.", ChatFormatting.GRAY);
                }
                else if (missing.isPresent()) ExpeditionRuntime.refuse(player, "No power. " + ExpeditionRuntime.progressOf(site, visit, missing.get()) + ".");
                else GateConsoleMenu.open(player, level, pos, site, visit);
            }
        }
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.say(player, site, "The generator console is yours. Right-click it to start the generator.");
    }

    @Override
    List<String> answer(String site, UUID player) {
        return MeridianGate.code(site, player).stream().map(Enum::name).toList();
    }
}
