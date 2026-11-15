package net.prismarin.core.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class AdminResourcesTest {

    @Test
    void reloadOnlyNeedsTheReloadPermission() throws IOException {
        ConfigurationNode command = pluginYml().node("commands", "prismarin");

        assertEquals(Set.of("prismarin.admin.info", "prismarin.admin.reload"),
                Set.of(command.node("permission").getString("").split(";")));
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
