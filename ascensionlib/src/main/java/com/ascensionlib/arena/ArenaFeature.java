package com.ascensionlib.arena;

import com.ascensionlib.feature.AscensionFeature;
import com.ascensionlib.feature.Features;
import com.ascensionlib.signature.SignatureCommands;
import com.ascensionlib.signature.SignatureWeb;

/** The Arena and Signature Moves, plugged into AscensionLib. */
public final class ArenaFeature implements AscensionFeature {
    @Override public void register() {
        SignatureWeb.register();
        ArenaCommands.register();
        // /ascend signature: design a move of your own, with its animation in Lua (docs/SIGNATURE-MOVES.md)
        Features.addCommand(SignatureCommands::node);
        // the drawn particles of signature moves: their pictures are in the item art, the effect files are written when the pack is built
        Features.addPackFiles(com.ascensionlib.signature.lua.Sprites::files);
    }
}
