// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public record TravelSettings(int warmupSeconds, int cooldownSeconds, boolean cancelOnMove, boolean cancelOnDamage,
                             long cost, String currency) {

    public static final int DEFAULT_WARMUP_SECONDS = 3;
    public static final int MAX_WARMUP_SECONDS = 300;
    public static final int MAX_COOLDOWN_SECONDS = 86_400;
    public static final long MAX_COST = 1_000_000_000L;
    public static final String DEFAULT_CURRENCY = "coins";

    private static final Pattern CURRENCY = Pattern.compile("[a-z0-9_-]{1,32}");

    public TravelSettings {
        warmupSeconds = Math.clamp(warmupSeconds, 0, MAX_WARMUP_SECONDS);
        cooldownSeconds = Math.clamp(cooldownSeconds, 0, MAX_COOLDOWN_SECONDS);
        cost = Math.clamp(cost, 0L, MAX_COST);
        currency = Objects.requireNonNullElse(currency, DEFAULT_CURRENCY).strip().toLowerCase(Locale.ROOT);
    }

    public static TravelSettings defaults(String currency) {
        return new TravelSettings(DEFAULT_WARMUP_SECONDS, 0, true, true, 0L, currency);
    }

    public boolean paid() {
        return cost > 0L;
    }

    public Duration cooldown() {
        return Duration.ofSeconds(cooldownSeconds);
    }

    public TravelSettings free() {
        return new TravelSettings(warmupSeconds, cooldownSeconds, cancelOnMove, cancelOnDamage, 0L, currency);
    }

    public static boolean fillDefaults(ConfigurationNode node, String defaultCurrency) throws SerializationException {
        boolean changed = TravelYaml.setIfAbsent(node.node("warmup-seconds"), DEFAULT_WARMUP_SECONDS);
        changed |= TravelYaml.setIfAbsent(node.node("cooldown-seconds"), 0);
        changed |= TravelYaml.setIfAbsent(node.node("cancel-on-move"), true);
        changed |= TravelYaml.setIfAbsent(node.node("cancel-on-damage"), true);
        changed |= TravelYaml.setIfAbsent(node.node("cost", "amount"), 0);
        changed |= TravelYaml.setIfAbsent(node.node("cost", "currency"), currencyOrDefault(defaultCurrency));
        return changed;
    }

    public static TravelSettings read(ConfigurationNode node, String path, String defaultCurrency,
                                      List<String> problems) {
        String fallbackCurrency = currencyOrDefault(defaultCurrency);
        int warmup = (int) TravelYaml.whole(node.node("warmup-seconds"), path + ".warmup-seconds",
                DEFAULT_WARMUP_SECONDS, 0, MAX_WARMUP_SECONDS, problems);
        int cooldown = (int) TravelYaml.whole(node.node("cooldown-seconds"), path + ".cooldown-seconds", 0, 0,
                MAX_COOLDOWN_SECONDS, problems);
        boolean move = TravelYaml.bool(node.node("cancel-on-move"), path + ".cancel-on-move", true, problems);
        boolean damage = TravelYaml.bool(node.node("cancel-on-damage"), path + ".cancel-on-damage", true, problems);
        long cost = TravelYaml.whole(node.node("cost", "amount"), path + ".cost.amount", 0, 0, MAX_COST, problems);
        String currencyText = TravelYaml.text(node.node("cost", "currency"), fallbackCurrency)
                .toLowerCase(Locale.ROOT);
        String currency = currencyText;
        if (!CURRENCY.matcher(currencyText).matches()) {
            problems.add(path + ".cost.currency '" + currencyText + "' is no currency id such as coins, using "
                    + fallbackCurrency);
            currency = fallbackCurrency;
        }
        return new TravelSettings(warmup, cooldown, move, damage, cost, currency);
    }

    public static Map<String, List<String>> comments(String path) {
        Map<String, List<String>> comments = new LinkedHashMap<>();
        comments.put(path, List.of("How the teleport runs."));
        comments.put(path + ".warmup-seconds", List.of(
                "Seconds the player waits before the teleport, with a countdown in the action bar.",
                "Players with prismarin.teleport.instant (op) skip it. 0 teleports right away."));
        comments.put(path + ".cooldown-seconds", List.of(
                "Seconds before the next teleport of this kind. 0 turns it off.",
                "prismarin.teleport.bypass-cooldown (op) skips it. It is kept per server, in memory."));
        comments.put(path + ".cancel-on-move", List.of(
                "Moving to another block during the warmup cancels the teleport. Looking around does not."));
        comments.put(path + ".cancel-on-damage", List.of("Taking damage during the warmup cancels the teleport."));
        comments.put(path + ".cost", List.of(
                "What a teleport costs. The player needs the amount before the warmup starts and pays it after",
                "the arrival. 0 is free. Without the economy system costs are ignored."));
        comments.put(path + ".cost.currency", List.of("Any currency of economy.currencies in config.yml."));
        return comments;
    }

    private static String currencyOrDefault(String currency) {
        if (currency == null || currency.isBlank()) {
            return DEFAULT_CURRENCY;
        }
        String id = currency.strip().toLowerCase(Locale.ROOT);
        return CURRENCY.matcher(id).matches() ? id : DEFAULT_CURRENCY;
    }
}
