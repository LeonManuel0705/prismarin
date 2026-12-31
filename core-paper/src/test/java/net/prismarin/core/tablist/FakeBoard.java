// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

final class FakeBoard {

    final Scoreboard board = mock(Scoreboard.class);
    final List<String> packets = new ArrayList<>();
    private final Map<String, FakeTeam> teams = new TreeMap<>();
    int waypoints;

    FakeBoard() {
        when(board.getTeam(anyString())).thenAnswer(call -> team(call.getArgument(0)));
        when(board.getEntryTeam(anyString())).thenAnswer(call -> teams.values().stream()
                .filter(team -> team.entries.contains(call.<String>getArgument(0))).map(team -> team.team)
                .findFirst().orElse(null));
        when(board.registerNewTeam(anyString())).thenAnswer(call -> {
            FakeTeam added = new FakeTeam(call.getArgument(0));
            if (teams.putIfAbsent(added.name, added) != null) {
                throw new IllegalArgumentException(added.name);
            }
            packets.add("new " + added.name);
            return added.team;
        });
    }

    List<String> shown() {
        return teams.values().stream().map(FakeTeam::toString).toList();
    }

    int sent() {
        int sent = packets.size();
        packets.clear();
        return sent;
    }

    private Team team(String name) {
        FakeTeam found = teams.get(name);
        return found == null ? null : found.team;
    }

    private final class FakeTeam {

        private final Team team = mock(Team.class);
        private final Set<String> entries = new LinkedHashSet<>();
        private final String name;
        private Component prefix = Component.empty();
        private Component suffix = Component.empty();
        private NamedTextColor color;

        private FakeTeam(String name) {
            this.name = name;
            when(team.getName()).thenReturn(name);
            when(team.getEntries()).thenAnswer(call -> Set.copyOf(entries));
            when(team.prefix()).thenAnswer(call -> prefix);
            when(team.suffix()).thenAnswer(call -> suffix);
            when(team.hasColor()).thenAnswer(call -> color != null);
            when(team.color()).thenAnswer(call -> {
                if (color == null) {
                    throw new IllegalStateException("no color");
                }
                return color;
            });
            doAnswer(call -> changed("prefix", () -> prefix = call.getArgument(0))).when(team).prefix(any());
            doAnswer(call -> changed("suffix", () -> suffix = call.getArgument(0))).when(team).suffix(any());
            doAnswer(call -> changed("color", () -> color = call.getArgument(0))).when(team).color(any());
            doAnswer(call -> {
                waypoints++;
                return joined(List.of(call.<String>getArgument(0)));
            }).when(team).addEntry(anyString());
            doAnswer(call -> joined(call.getArgument(0))).when(team).addEntries(anyCollection());
            doAnswer(call -> {
                Collection<String> left = call.getArgument(0);
                packets.add("leave " + name);
                return entries.removeAll(left);
            }).when(team).removeEntries(anyCollection());
            doAnswer(call -> {
                packets.add("remove " + name);
                return teams.remove(name);
            }).when(team).unregister();
        }

        private Object joined(Collection<String> names) {
            teams.values().forEach(other -> other.entries.removeAll(names));
            entries.addAll(names);
            packets.add("join " + name);
            return null;
        }

        private Object changed(String what, Runnable change) {
            change.run();
            packets.add(what + " " + name);
            waypoints += entries.size();
            return null;
        }

        @Override
        public String toString() {
            return name + ": " + PlainTextComponentSerializer.plainText().serialize(prefix) + String.join(",", entries)
                    + PlainTextComponentSerializer.plainText().serialize(suffix);
        }
    }
}
