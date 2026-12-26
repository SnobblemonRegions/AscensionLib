package com.ascensionlib.signature;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

/** {@code /ascend signature}: the page; {@code library} is every shared move; {@code line} writes one line of the script from chat; {@code off} and {@code on} are for staff. */
public final class SignatureCommands {
    private SignatureCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("signature").executes(ctx -> SignatureWeb.open(ctx.getSource().getPlayerOrException()) ? 1 : 0)
                .then(Commands.literal("line").then(Commands.argument("number", IntegerArgumentType.integer(1, SignatureWeb.MAX_LINES))
                        .executes(ctx -> line(ctx, ""))
                        .then(Commands.argument("code", StringArgumentType.greedyString()).executes(ctx -> line(ctx, StringArgumentType.getString(ctx, "code"))))))
                .then(Commands.literal("library").executes(ctx -> TmWeb.open(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(staff("off", true)).then(staff("on", false));
    }

    private static int line(CommandContext<CommandSourceStack> ctx, String code) throws CommandSyntaxException {
        var note = SignatureWeb.chatLine(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "number"), code);
        if (note.ok()) ctx.getSource().sendSuccess(() -> Component.literal(note.text()), false);
        else ctx.getSource().sendFailure(Component.literal(note.text()));
        return note.ok() ? 1 : 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> staff(String word, boolean off) {
        return Commands.literal(word).requires(s -> s.hasPermission(2)).then(Commands.argument("move", StringArgumentType.greedyString())
                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(SignatureBook.all().stream().filter(e -> e.row.disabled() != off).map(e -> e.row.name()), b))
                .executes(ctx -> {
                    var entry = SignatureBook.named(StringArgumentType.getString(ctx, "move"));
                    if (entry == null || entry.house) { ctx.getSource().sendFailure(Component.literal("There is no signature move with that name.")); return 0; }
                    SignatureBook.changed(entry, off ? com.cobbleascend.store.ProgressionStore.MoveChange.DISABLE : com.cobbleascend.store.ProgressionStore.MoveChange.ENABLE);
                    String who = ctx.getSource().getServer().getProfileCache() == null ? "" : ctx.getSource().getServer().getProfileCache().get(entry.row.authorId()).map(p -> p.getName()).orElse(entry.row.authorId().toString());
                    ctx.getSource().sendSuccess(() -> Component.literal(entry.row.name() + " by " + who + (off ? " is taken down. The move it replaced is used instead from the next battle." : " may be used again.")), true);
                    return 1;
                }));
    }
}
