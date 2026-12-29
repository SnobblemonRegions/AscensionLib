package com.ascensionlib.feature;

/**
 * A mod that adds a feature to AscensionLib (Worlds, Arena, Charters). It names its implementation under the {@code ascensionlib} entrypoint of its own
 * fabric.mod.json. The library calls {@link #register} once, while it starts up and after its own pages and events are registered: Fabric promises no
 * order between two mods' ordinary entrypoints, so a feature must not use {@code main} for anything that needs the library.
 */
public interface AscensionFeature {
    String ENTRYPOINT = "ascensionlib";

    void register();
}
