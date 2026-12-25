// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;

final class EssentialsFolder {

    static final UUID WORLD = UUID.fromString("11111111-1111-4111-8111-111111111111");
    static final UUID NETHER = UUID.fromString("22222222-2222-4222-8222-222222222222");
    static final UUID HUB = UUID.fromString("33333333-3333-4333-8333-333333333333");

    private final Path folder;

    EssentialsFolder(Path plugins) {
        try {
            folder = Files.createDirectories(plugins.resolve(EssentialsImport.FOLDER));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    EssentialsFiles files() {
        return new EssentialsFiles(folder);
    }

    EssentialsFolder user(UUID owner, String... homes) {
        return write("userdata/" + owner + ".yml", "money: '100'\nhomes:\n" + String.join("", homes)
                + "last-account-name: Alex\n");
    }

    EssentialsFolder warp(String name, UUID world, String worldName, double x) {
        return write("warps/" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_") + ".yml",
                place("", world.toString(), worldName, x) + "name: '" + name + "'\nlastowner: " + HUB + "\n");
    }

    EssentialsFolder spawn(UUID world, String worldName, double x) {
        return write("spawn.yml", "spawns:\n  default:\n" + place("    ", world.toString(), worldName, x));
    }

    EssentialsFolder warpPermissions(boolean on) {
        return write("config.yml", "ops-name-color: '4'\nper-warp-permission: " + on + "\n");
    }

    EssentialsFolder write(String file, String text) {
        try {
            Path path = folder.resolve(file);
            Files.createDirectories(path.getParent());
            Files.writeString(path, text);
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    Map<String, String> contents() {
        return contents(folder);
    }

    static Map<String, String> contents(Path directory) {
        try (Stream<Path> files = Files.walk(directory)) {
            Map<String, String> contents = new TreeMap<>();
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                contents.put(directory.relativize(file).toString(), Files.readString(file));
            }
            return contents;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String home(String name, double x) {
        return home(name, WORLD.toString(), "world", x);
    }

    static String home(String name, String world, String worldName, double x) {
        return "  " + name + ":\n" + place("    ", world, worldName, x);
    }

    static String place(String indent, String world, String worldName, double x) {
        return indent + "world: " + world + "\n"
                + (worldName.isEmpty() ? "" : indent + "world-name: " + worldName + "\n")
                + indent + "x: " + x + "\n" + indent + "y: 64.0\n" + indent + "z: 0.5\n"
                + indent + "yaw: 90.0\n" + indent + "pitch: -10.0\n";
    }
}
