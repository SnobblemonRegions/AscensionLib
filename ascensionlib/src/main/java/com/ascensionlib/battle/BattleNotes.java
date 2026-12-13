package com.ascensionlib.battle;

import com.cobblemon.mod.common.battles.ShowdownInterpreter;
import com.cobblemon.mod.common.battles.dispatch.InterpreterInstruction;
import kotlin.Unit;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;

/**
 * Draws Showdown {@code |-message|} lines in the battle log. Cobblemon 1.8 has no instruction for them and prints a line it cannot interpret
 * raw and red, so players read "|-message|Greninja's Second Wind!". This covers every sender: {@code ascension-fx.js} here, CobbleRaids'
 * withdraw and reconnect notes, and the simulator's own messages.
 *
 * <p>Only the drawing changes. The lines themselves stay as they are, because {@link BleedTracker} and {@link BattleEffectTracker} read
 * their wording. CobbleTowers writes {@code |message|} lines and draws them itself.
 */
public final class BattleNotes {

    static final String INSTRUCTION = "-message";
    static final int MAX_LENGTH = 200;

    private BattleNotes() {}

    public static void install() {
        try {
            ShowdownInterpreter.registerUpdateInstructionParser(INSTRUCTION, (battle, instructionSet, message, rest) -> {
                Component line = Component.literal(textOf(message.getRawMessage())).withStyle(ChatFormatting.GOLD);
                return (InterpreterInstruction) pokemonBattle -> pokemonBattle.dispatchGo(() -> {
                    pokemonBattle.broadcastChatMessage(line);
                    return Unit.INSTANCE;
                });
            });
        } catch (RuntimeException | LinkageError ex) {
            // A Cobblemon without this hook: the notes stay raw, nothing else is affected.
            LoggerFactory.getLogger("ascensionlib").warn("Battle notes could not be registered with Cobblemon: {}", ex.toString());
        }
    }

    /** "|-message|It begins." -> "It begins." (the whole rest, so a '|' in it survives). */
    static String textOf(String raw) {
        String text = raw == null ? "" : raw;
        String prefix = "|" + INSTRUCTION + "|";
        int at = text.indexOf(prefix);
        if (at >= 0) text = text.substring(at + prefix.length());
        text = text.strip();
        return text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) : text;
    }
}
