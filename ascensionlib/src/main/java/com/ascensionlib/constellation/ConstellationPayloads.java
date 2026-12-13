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
     * How a star is crafted at a crafting table: {@code item} in the middle and {@code cores} Star Core vouchers around it. {@code firstBy} is
     * the name of the first player to make it, empty when nobody has crafted it yet. Only what a recipe card draws is here: the whole book
     * travels in one page event, and {@code ConstellationPayloadTest} holds that event under its limit.
     */
    public record Recipe(String name, String family, String socket, int cores, String item, String firstBy) {}

    /** One corruption outcome and its chance in percent, so the page can show the exact odds before anything is spent. */
    public record Odd(String outcome, double percent) {}

    /**
     * Server to page. {@code rank} 0 means the Pokemon has never prestiged. {@code sentence} is the rule the working stars make, empty when
     * {@code hasRule} is false (a rule needs a star in both When and Then). {@code recipes} holds only the stars in this player's book, of
     * {@code starCount} in the catalog: the rest are secrets and are not sent. {@code starTotals} is that count by socket id.
     */
    public record View(String pokemonId, String name, String speciesId, List<String> aspects, int level, int rank, List<Socket> sockets,
                       boolean hasRule, String sentence, List<Item> items, long voidglass, List<Odd> odds, String message,
                       List<Recipe> recipes, long starCores, int starCount, Map<String, Integer> starTotals) {}

    /**
     * Server to page: how a confirmed change ended. {@code kind} is pry, place or corrupt; {@code socket} and {@code starName} say which star;
     * {@code outcome} is what a corruption did (warped, inverted, ascended or destroyed), empty otherwise.
     */
    public record Done(String operationId, boolean ok, String message, String kind, String socket, String starName, String outcome) {}
}
