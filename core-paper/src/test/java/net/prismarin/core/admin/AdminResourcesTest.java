// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import net.prismarin.core.importer.EssentialsImport;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class AdminResourcesTest {

    @Test
    void reloadAndImportOnlyNeedTheirOwnPermission() throws IOException {
        ConfigurationNode plugin = pluginYml();

        assertEquals(Set.of("prismarin.admin.info", "prismarin.admin.reload", EssentialsImport.PERMISSION),
                Set.of(plugin.node("commands", "prismarin", "permission").getString("").split(";")));
        assertEquals("op", plugin.node("permissions", EssentialsImport.PERMISSION, "default").getString());
    }

    @Test
    void adminCommandsStayHiddenWithoutTheirPermission() throws IOException {
        ConfigurationNode commands = pluginYml().node("commands");

        assertEquals("prismarin.admin.economy", commands.node("economy", "permission").getString());
        assertEquals("prismarin.admin.network", commands.node("network", "permission").getString());
    }

    private static ConfigurationNode pluginYml() throws IOException {
        try (InputStream stream = AdminResourcesTest.class.getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml");
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return YamlConfigurationLoader.builder().source(() -> reader).build().load();
        }
    }
}
