// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class KeptNumbersTest {

    @Test
    void readableAndMissingNumbersNeedNoWarning() throws IOException {
        ConfigurationNode root = yaml("""
                ticks: 7
                quoted: "12"
                scale: 1.5
                """);
        List<String> warnings = new ArrayList<>();
        KeptNumbers numbers = new KeptNumbers(warnings);

        assertEquals(7, numbers.whole(root.node("ticks"), 4));
        assertEquals(12L, numbers.whole(root.node("quoted"), 1L));
        assertEquals(1.5d, numbers.decimal(root.node("scale"), 1.0d));
        assertEquals(4, numbers.whole(root.node("missing"), 4));
        assertEquals(2.0d, numbers.decimal(root.node("also", "missing"), 2.0d));

        assertEquals(List.of(), warnings);
        ConfigurationNode written = yaml("{}");
        numbers.writeBack(written);
        assertTrue(written.childrenMap().isEmpty());
        assertTrue(root.node("missing").virtual());
    }

    @Test
    void numbersThatCannotBeReadFallBackWithAWarningAndAreWrittenBackAsTheyWere() throws IOException {
        ConfigurationNode root = yaml("""
                cooldown-millis: "1,5s"
                look:
                  radius: "8,5"
                height: Infinity
                list:
                  - 1
                """);
        List<String> warnings = new ArrayList<>();
        KeptNumbers numbers = new KeptNumbers(warnings);

        assertEquals(800, numbers.whole(root.node("cooldown-millis"), 800));
        assertEquals(8.0d, numbers.decimal(root.node("look", "radius"), 8.0d));
        assertEquals(2.0d, numbers.decimal(root.node("height"), 2.0d));
        assertEquals(5L, numbers.whole(root.node("list"), 5L));

        assertEquals(List.of("cooldown-millis: '1,5s' is no whole number, using 800",
                "look.radius: '8,5' is no number, using 8.0", "height: 'Infinity' is no number, using 2.0",
                "list: '[1]' is no whole number, using 5"), warnings);
        assertEquals("1,5s", root.node("cooldown-millis").getString());
        ConfigurationNode written = yaml("""
                cooldown-millis: 800
                look:
                  radius: 8.0
                """);
        numbers.writeBack(written);
        assertEquals("1,5s", written.node("cooldown-millis").getString());
        assertEquals("8,5", written.node("look", "radius").getString());
        assertEquals("Infinity", written.node("height").getString());
        assertTrue(written.node("list").isList());
    }

    @Test
    void forgottenValuesAreNotWrittenBack() throws IOException {
        ConfigurationNode root = yaml("""
                spawns:
                  lobby:
                    x: "12,5"
                  hub:
                    x: "1,5"
                void-heights:
                  lobby: "-10,5"
                """);
        List<String> warnings = new ArrayList<>();
        KeptNumbers numbers = new KeptNumbers(warnings);
        numbers.decimal(root.node("spawns", "lobby", "x"), 0.5d);
        numbers.decimal(root.node("spawns", "hub", "x"), 0.5d);
        numbers.decimal(root.node("void-heights", "lobby"), Double.NaN, "void teleport stays off in lobby");

        numbers.forget("spawns", "lobby");
        ConfigurationNode written = yaml("{}");
        numbers.writeBack(written);

        assertTrue(written.node("spawns", "lobby").virtual());
        assertEquals("1,5", written.node("spawns", "hub", "x").getString());
        assertEquals("-10,5", written.node("void-heights", "lobby").getString());
        assertEquals("void-heights.lobby: '-10,5' is no number, void teleport stays off in lobby", warnings.getLast());
    }

    private static ConfigurationNode yaml(String text) throws IOException {
        return YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(text))).build()
                .load();
    }
}
