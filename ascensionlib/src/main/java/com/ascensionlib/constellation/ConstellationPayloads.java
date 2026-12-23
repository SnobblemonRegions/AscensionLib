package com.ascensionlib.constellation;

import java.util.List;
import java.util.Map;

/**
 * The Constellation page's data (docs/STARS-DESIGN.md). The page asks for a Pokemon's {@link View} once it has loaded and gets a fresh one after
 * every change. Everything in it is a preview: the server alone decides every change and refusal.
 */
public final class ConstellationPayloads {
    private ConstellationPayloads() {}

    /**
     * One socket of the constellation, in socket order (When, Then, Twist, Crown).
     *
     * @param socket     the socket's id: when, then, twist or crown
     * @param open       whether the Pokemon's prestige rank has opened it
     * @param unlockRank the prestige rank that opens it
     * @param state      locked, empty, plain, warped, inverted, ascended or destroyed
     * @param starId     the star's catalog id, empty when there is none
     * @param name       the star's name, empty when there is none
     * @param family     the star's family (weather, tempo, recovery or pivot), empty when there is none
     * @param phrase     the words the star adds to the rule right now, its written version's after a corruption; empty for a destroyed star
     */
    public record Socket(String socket, int index, boolean open, int unlockRank, String state, String starId, String name, String family, String phrase) {}

    /** A star item the player carries: what the page lets them drag into the socket it fits ({@code socket}). */
    public record Item(String itemId, String starId, String name, String family, String socket, String phrase) {}

    /**
     * One star in the star book, which lists every star in the catalog in catalog order. For a star this player has found, {@code words} is what
     * it does and {@code name}, {@code family} and {@code item} say how to make it again. For one they have not, {@code words} is its riddle and
     * those three are null, so they never leave the server. {@code firstBy} is the first player to make it, null while nobody has. Nulls are
     * not written to the page's data: the whole book travels in one page event, which {@code ConstellationPayloadTest} holds under its limit.
     */
    public record Entry(String socket, String words, String name, String family, String item, String firstBy) {}

    /** One corruption outcome and its chance in percent, so the page can show the exact odds before anything is spent. */
    public record Odd(String outcome, double percent) {}

    /**
     * What prestiging this Pokemon would take and give. Null when the prestige mod is absent or the Pokemon is on loan, and then the page offers
     * nothing. The three conditions are reported apart so the page can show each; {@code ready} is the decision. {@code boxesLeft} is how many
     * prestige reward boxes the player can still be paid this week, of {@code boxesPerWeek}.
     */
    public record Prestige(boolean ready, boolean levelReached, boolean champion, boolean outOfBattle, String message, int xpMultiplier,
                           int socketsNow, int socketsAfter, int boxesLeft, int boxesPerWeek) {}

    /**
     * Server to page. {@code rank} 0 means the Pokemon has never prestiged. {@code sentence} is the rule the working stars make, empty when
     * {@code hasRule} is false (a rule needs a star in both When and Then). {@code book} is every star as far as this player knows it, and
     * {@code craftCores} how many Star Cores a star of each socket takes.
     */
    public record View(String pokemonId, String name, String speciesId, List<String> aspects, int level, int rank, List<Socket> sockets,
                       boolean hasRule, String sentence, List<Item> items, long voidglass, List<Odd> odds, String message,
                       List<Entry> book, long starCores, Map<String, Integer> craftCores, Prestige prestige) {}

    /**
     * Server to page: how a confirmed change ended. {@code kind} is pry, place or corrupt; {@code socket} and {@code starName} say which star;
     * {@code outcome} is what a corruption did (warped, inverted, ascended or destroyed), empty otherwise.
     */
    public record Done(String operationId, boolean ok, String message, String kind, String socket, String starName, String outcome) {}
}
