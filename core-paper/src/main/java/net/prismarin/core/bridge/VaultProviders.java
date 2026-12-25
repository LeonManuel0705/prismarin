// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

final class VaultProviders {

    private VaultProviders() {
        throw new AssertionError();
    }

    static List<String> others(Iterable<? extends RegisteredServiceProvider<?>> registrations, Plugin plugin) {
        List<String> names = new ArrayList<>();
        for (RegisteredServiceProvider<?> registration : registrations) {
            if (registration.getPlugin() != plugin && !names.contains(registration.getPlugin().getName())) {
                names.add(registration.getPlugin().getName());
            }
        }
        return names;
    }

    static Optional<String> outranking(Iterable<? extends RegisteredServiceProvider<?>> registrations, Plugin plugin) {
        RegisteredServiceProvider<?> top = null;
        for (RegisteredServiceProvider<?> registration : registrations) {
            if (top == null || registration.getPriority().compareTo(top.getPriority()) > 0) {
                top = registration;
            }
        }
        return top == null || top.getPlugin() == plugin ? Optional.empty() : Optional.of(top.getPlugin().getName());
    }
}
