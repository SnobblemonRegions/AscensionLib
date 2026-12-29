package com.ascensionlib.web;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Snobblemon GUI (SnobbleGUIOverhaul's server mod, {@code snobblemon_server}) shown directly: every page of this mod is a native Snobblemon page,
 * {@code ascensionlib_<page>}, drawn by the Snobblemon Client. Bound by reflection to the bridge's public {@code SnobbleUi}, so this mod neither
 * compiles against it nor needs it at runtime; nothing here runs unless {@link #install()} succeeded.
 *
 * <p>Each call does what WebGUI's compat jar ({@code WebguiCompat}, which stood in for WebGUI with the same bridge) did with the same request, so the
 * pages behave exactly as they did on a server running that jar.
 */
final class SnobbleLink {
    static final String MOD_ID = "snobblemon_server";
    private static final String BRIDGE_CLASS = "net.snobblemon.server.SnobbleUi";

    private static MethodHandle available;
    private static MethodHandle open;
    private static MethodHandle openHud;
    private static MethodHandle isHudLayout;
    private static MethodHandle openPage;
    private static MethodHandle hudPage;
    private static MethodHandle emitJson;
    private static MethodHandle onMessage;
    /** Optional (the hunt panel): closes one named HUD layer for a player; null on a bridge without it. */
    private static MethodHandle close;
    /** Optional (Snobblemon GUI 2.21+): the party's rarities for the Snobblemon Client's party marks; null on an older bridge. */
    private static MethodHandle partyRarity;

    /** Optional (Snobblemon GUI 2.35+): shows the player's next battle on a painted stage; null on an older bridge. */
    private static MethodHandle battleStage;

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("ascensionlib");

    private SnobbleLink() {}

    /** Binds every method or none: throws when the bridge is missing one, so the caller can fall back. */
    static void install() throws ReflectiveOperationException {
        Class<?> api = Class.forName(BRIDGE_CLASS);
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        MethodHandle a = lookup.findStatic(api, "available", MethodType.methodType(boolean.class, ServerPlayer.class));
        MethodHandle o = lookup.findStatic(api, "open", MethodType.methodType(boolean.class, ServerPlayer.class, String.class));
        MethodHandle h = lookup.findStatic(api, "openHud", MethodType.methodType(boolean.class, ServerPlayer.class, String.class));
        MethodHandle l = lookup.findStatic(api, "isHudLayout", MethodType.methodType(boolean.class, String.class));
        MethodHandle p = lookup.findStatic(api, "openPage", MethodType.methodType(String.class, ServerPlayer.class));
        MethodHandle u = lookup.findStatic(api, "hudPage", MethodType.methodType(String.class, ServerPlayer.class));
        MethodHandle e = lookup.findStatic(api, "emitJson", MethodType.methodType(void.class, ServerPlayer.class, String.class, String.class, String.class));
        MethodHandle m = lookup.findStatic(api, "onMessage", MethodType.methodType(void.class, String.class, BiConsumer.class));
        available = a; open = o; openHud = h; isHudLayout = l; openPage = p; hudPage = u; emitJson = e; onMessage = m;
        try {
            close = lookup.findStatic(api, "close", MethodType.methodType(void.class, ServerPlayer.class, String.class));
        } catch (NoSuchMethodException older) {
            close = null;
            LOG.warn("This Snobblemon GUI is older and has no {}.close; pages are not closed from here", BRIDGE_CLASS);
        }
        try {
            partyRarity = lookup.findStatic(api, "partyRarity", MethodType.methodType(void.class, ServerPlayer.class, String.class));
        } catch (NoSuchMethodException older) {
            partyRarity = null;
            LOG.warn("This Snobblemon GUI is older and has no {}.partyRarity; the party shows no rarity marks", BRIDGE_CLASS);
        }
        try {
            battleStage = lookup.findStatic(api, "battleStage", MethodType.methodType(boolean.class, ServerPlayer.class, String.class));
        } catch (NoSuchMethodException older) {
            battleStage = null;
        }
    }

    /** Tells the player's client about the stage of a battle; false when nobody took it, and the battle looks as Cobblemon draws it. */
    static boolean battleStage(ServerPlayer player, String json) {
        if (battleStage == null) return false;
        try {
            return (boolean) battleStage.invokeExact(player, json);
        } catch (Throwable ex) {
            return false;
        }
    }

    static boolean hasPartyRarity() { return partyRarity != null; }

    /** Hands the bridge this player's party rarities ({"<pokemon uuid>": "<rarity id>"}); a cosmetic, so a failure is dropped. */
    static void partyRarity(ServerPlayer player, String json) {
        if (partyRarity == null) return;
        try {
            partyRarity.invokeExact(player, json);
        } catch (Throwable ex) {
            // the marks are cosmetic: the next change sends them again
        }
    }

    /** Whether this player's game can show a page: it has the Snobblemon Client. */
    static boolean canShow(ServerPlayer player) {
        try {
            return (boolean) available.invokeExact(player);
        } catch (Throwable ex) {
            return false;
        }
    }

    /** Opens the native page for {@code page} (a file name such as {@code craft.html}); false when it could not be shown. */
    static boolean open(ServerPlayer player, String page) {
        try {
            return (boolean) open.invokeExact(player, pageId(page));
        } catch (Throwable ex) {
            return false;
        }
    }

    /** Opens {@code page} as an overlay when the bridge has it as one, otherwise as a full page (as the compat jar did). */
    static boolean openHud(ServerPlayer player, String page) {
        String id = pageId(page);
        try {
            boolean overlay = (boolean) isHudLayout.invokeExact(id);
            return overlay ? (boolean) openHud.invokeExact(player, id) : (boolean) open.invokeExact(player, id);
        } catch (Throwable ex) {
            return false;
        }
    }

    /** Delivers an event to the player's open page: a {@code hud...} event to their overlay when one is up. Dropped when nothing is open. */
    static void emit(ServerPlayer player, String event, String json) {
        try {
            String hud = (String) hudPage.invokeExact(player);
            String page = event.startsWith("hud") && hud != null ? hud : (String) openPage.invokeExact(player);
            if (page == null) return;
            emitJson.invokeExact(player, page, event, json);
        } catch (Throwable ex) {
            // A cosmetic update that could not be delivered; the page asks again on its next "ready".
        }
    }

    /** Opens the HUD layer {@code page} (a name such as {@code hunt.html}); false when the bridge has no such layout or the client cannot draw layers. */
    static boolean openLayer(ServerPlayer player, String page) {
        try {
            String id = pageId(page);
            return (boolean) isHudLayout.invokeExact(id) && (boolean) openHud.invokeExact(player, id);
        } catch (Throwable ex) {
            return false;
        }
    }

    /** Delivers an event to one named page the player has open (a HUD layer), whatever else they have up. */
    static void emitTo(ServerPlayer player, String page, String event, String json) {
        try {
            emitJson.invokeExact(player, pageId(page), event, json);
        } catch (Throwable ex) {
            // cosmetic: the next change sends it again
        }
    }

    /** Takes a layer down; nothing when the bridge cannot (an emptied panel draws nothing anyway). */
    static void closeLayer(ServerPlayer player, String page) {
        if (close == null) return;
        try {
            close.invokeExact(player, pageId(page));
        } catch (Throwable ex) {
            // cosmetic
        }
    }

    /** Routes a page's messages on {@code channel} to {@code handler}. */
    static void listen(String channel, BiConsumer<ServerPlayer, String> handler) {
        try {
            onMessage.invoke(channel, handler);
        } catch (Throwable ex) {
            throw new IllegalStateException("Could not register page channel " + channel + " with Snobblemon GUI", ex);
        }
    }

    /**
     * The bridge's page id for one of this mod's pages: {@code craft.html} is {@code ascensionlib_craft}. The same rule as the compat jar's UrlMap
     * applied to {@code webgui://ascensionlib/<page>}: query and fragment dropped, {@code .html} dropped, each part lower case and limited to
     * {@code a-z 0-9 _ -}, parts joined by {@code _}, a repeated part and a trailing {@code index} dropped.
     */
    static String pageId(String page) {
        String u = "ascensionlib/" + (page == null ? "" : page.trim());
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int h = u.indexOf('#');
        if (h >= 0) u = u.substring(0, h);
        List<String> parts = new ArrayList<>();
        for (String seg : u.split("/")) {
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..")) continue;
            if (seg.endsWith(".html")) seg = seg.substring(0, seg.length() - 5);
            seg = seg.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
            if (seg.isEmpty()) continue;
            if (!parts.isEmpty() && parts.get(parts.size() - 1).equals(seg)) continue;
            parts.add(seg);
        }
        if (parts.size() > 1 && parts.get(parts.size() - 1).equals("index")) parts.remove(parts.size() - 1);
        return String.join("_", parts);
    }
}
