// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.Test;

class VaultProvidersTest {

    private final Plugin prismarin = plugin("PrismarinCore");
    private final Plugin essentials = plugin("Essentials");
    private final Plugin cmi = plugin("CMI");

    @Test
    void anotherProviderBelowPrismarinDoesNotOutrankIt() {
        assertEquals(Optional.empty(), VaultProviders.outranking(List.of(
                provider(prismarin, ServicePriority.High), provider(essentials, ServicePriority.Normal)), prismarin));
    }

    @Test
    void aHigherProviderOrPrismarinGoneMeansAnotherEconomyRules() {
        assertEquals(Optional.of("CMI"), VaultProviders.outranking(List.of(
                provider(prismarin, ServicePriority.High), provider(cmi, ServicePriority.Highest)), prismarin));
        assertEquals(Optional.of("Essentials"), VaultProviders.outranking(List.of(
                provider(essentials, ServicePriority.Normal)), prismarin));
        assertEquals(Optional.of("Essentials"), VaultProviders.outranking(List.of(
                provider(prismarin, ServicePriority.Lowest), provider(essentials, ServicePriority.Low)), prismarin));
    }

    @Test
    void onATieTheFirstRegisteredStays() {
        assertEquals(Optional.empty(), VaultProviders.outranking(List.of(
                provider(prismarin, ServicePriority.Normal), provider(essentials, ServicePriority.Normal)), prismarin));
    }

    @Test
    void withoutAnyProviderNobodyOutranksPrismarin() {
        assertEquals(Optional.empty(), VaultProviders.outranking(List.of(), prismarin));
    }

    @Test
    void otherProvidersAreListedOnceInOrder() {
        assertEquals(List.of("CMI", "Essentials"), VaultProviders.others(List.of(provider(cmi, ServicePriority.High),
                provider(prismarin, ServicePriority.High), provider(essentials, ServicePriority.Normal),
                provider(cmi, ServicePriority.Low)), prismarin));
    }

    private static RegisteredServiceProvider<Runnable> provider(Plugin plugin, ServicePriority priority) {
        return new RegisteredServiceProvider<>(Runnable.class, () -> { }, priority, plugin);
    }

    private static Plugin plugin(String name) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        return plugin;
    }
}
