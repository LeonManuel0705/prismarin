// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.prismarin.velocity.ProxyModules;

public final class Competitors {

    public record Competitor(String id, String name) {
    }

    public static final Competitor LIBERTYBANS = new Competitor("libertybans", "LibertyBans");
    public static final Competitor LITEBANS = new Competitor("litebans", "LiteBans");
    public static final Competitor MAINTENANCE = new Competitor("maintenance", "Maintenance");
    public static final Competitor AJQUEUE = new Competitor("ajqueue", "ajQueue");
    public static final Competitor MINIMOTD = new Competitor("minimotd-velocity", "MiniMOTD");
    public static final Competitor SERVERLISTPLUS = new Competitor("serverlistplus", "ServerListPlus");
    public static final Competitor VOTINGPLUGIN = new Competitor("votingplugin", "VotingPlugin");
    public static final Competitor HUSKCHAT = new Competitor("huskchat", "HuskChat");
    public static final Competitor VELOCITY_CHAT = new Competitor("velocity_chat", "VelocityChat");
    public static final Competitor VELOCITY_CHAT_PLUS = new Competitor("velocity-chat-plus", "VelocityChatPlus");
    public static final Competitor GLOBAL_CHAT = new Competitor("chat", "velocity-chat");
    public static final Competitor CARBON = new Competitor("carbonchat", "CarbonChat");
    public static final Competitor VENTURECHAT = new Competitor("venturechat", "VentureChat");
    public static final Competitor TAB = new Competitor("tab", "TAB");
    public static final Competitor VELOCITAB = new Competitor("velocitab", "Velocitab");
    public static final Competitor PARTY_AND_FRIENDS = new Competitor("partyandfriends", "Party and Friends");

    public static final List<Competitor> CHAT = List.of(HUSKCHAT, VELOCITY_CHAT, VELOCITY_CHAT_PLUS, GLOBAL_CHAT, CARBON,
            VENTURECHAT);
    public static final List<Competitor> TAB_LISTS = List.of(TAB, VELOCITAB);

    private static final Map<String, List<Competitor>> BY_MODULE = byModule();

    private Competitors() {
        throw new AssertionError();
    }

    public static List<Competitor> of(String module) {
        return BY_MODULE.getOrDefault(module, List.of());
    }

    public static Optional<String> installed(List<Competitor> competitors, Predicate<String> loaded) {
        return competitors.stream().filter(competitor -> loaded.test(competitor.id())).map(Competitor::name).findFirst();
    }

    public static Set<String> modules() {
        return BY_MODULE.keySet();
    }

    public static Set<String> ids() {
        Set<String> ids = new LinkedHashSet<>();
        BY_MODULE.values().forEach(list -> list.forEach(competitor -> ids.add(competitor.id())));
        return Collections.unmodifiableSet(ids);
    }

    private static Map<String, List<Competitor>> byModule() {
        Map<String, List<Competitor>> map = new LinkedHashMap<>();
        map.put(ProxyModules.MOTD, List.of(MINIMOTD, SERVERLISTPLUS));
        map.put(ProxyModules.MAINTENANCE, List.of(MAINTENANCE));
        map.put(ProxyModules.SERVER_MAINTENANCE, List.of(MAINTENANCE));
        map.put(ProxyModules.PUNISHMENTS, List.of(LIBERTYBANS, LITEBANS));
        map.put(ProxyModules.ALTS, List.of(LIBERTYBANS, LITEBANS));
        map.put(ProxyModules.FRIENDS, List.of(PARTY_AND_FRIENDS));
        map.put(ProxyModules.PARTY, List.of(PARTY_AND_FRIENDS));
        map.put(ProxyModules.PRIVATE_MESSAGES, List.of(HUSKCHAT));
        map.put(ProxyModules.VOTES, List.of(VOTINGPLUGIN));
        map.put(ProxyModules.QUEUE, List.of(AJQUEUE));
        return Collections.unmodifiableMap(map);
    }
}
