// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.prismarin.api.home.Home;

public enum HomeScope {
    NETWORK,
    GROUP,
    SERVER;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<HomeScope> byId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        for (HomeScope scope : values()) {
            if (scope.id().equalsIgnoreCase(id.strip())) {
                return Optional.of(scope);
            }
        }
        return Optional.empty();
    }

    public boolean includes(String homeServer, String server, String group,
                            Function<String, Optional<String>> groupOf) {
        if (this == NETWORK || homeServer.equalsIgnoreCase(server)) {
            return true;
        }
        if (this == SERVER) {
            return false;
        }
        return groupOf.apply(homeServer).map(found -> found.equalsIgnoreCase(group)).orElse(false);
    }

    public Predicate<Home> partition(String server, String group, Function<String, Optional<String>> groupOf) {
        return home -> includes(home.location().server(), server, group, groupOf);
    }
}
