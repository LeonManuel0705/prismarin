// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.prismarin.api.teleport.NetworkLocation;

public final class ImportReport {

    public enum Kind {
        HOME("home"),
        WARP("warp"),
        SPAWN("spawn");

        private final String text;

        Kind(String text) {
            this.text = text;
        }
    }

    public enum SpawnResult {
        NONE,
        CREATED,
        PRESENT,
        KNOWN,
        MOVED,
        KEPT,
        LOBBY,
        SKIPPED,
        FAILED
    }

    public enum DefaultWorld {
        UNCHANGED,
        SET,
        EMPTY,
        OTHER,
        FAILED
    }

    public static final class Names {

        private static final int SHOWN = 10;

        private final List<String> first = new ArrayList<>();
        private int count;

        void add(String name) {
            count++;
            if (first.size() < SHOWN) {
                first.add(name);
            }
        }

        public boolean empty() {
            return count == 0;
        }

        public String text() {
            return String.join(", ", first) + (count > first.size() ? " (+" + (count - first.size()) + ")" : "");
        }
    }

    private final Consumer<String> log;
    private final Map<Kind, Map<ImportStatus, Integer>> counts = new EnumMap<>(Kind.class);
    private final Names taken = new Names();
    private final Names adjusted = new Names();
    private final Names permissions = new Names();
    private final Set<String> unloaded = new TreeSet<>();
    private boolean permissionsUnknown;
    private SpawnResult spawn = SpawnResult.NONE;
    private String spawnWorld = "";
    private DefaultWorld defaultWorld = DefaultWorld.UNCHANGED;
    private int players;
    private int offlinePlayers;
    private int importedPlayers;
    private int openWarps;
    private int unnoted;
    private int done;
    private int total;
    private boolean stopped;

    public ImportReport(Consumer<String> log) {
        this.log = log;
    }

    void entry(Kind kind, ImportStatus status, String owner, String source, String target,
               Optional<NetworkLocation> at, String note) {
        counts.computeIfAbsent(kind, unused -> new EnumMap<>(ImportStatus.class)).merge(status, 1, Integer::sum);
        StringBuilder line = new StringBuilder(status.text()).append(": ").append(kind.text).append(' ')
                .append(source);
        if (!owner.isEmpty()) {
            line.append(" of ").append(owner);
        }
        if (!target.isEmpty() && !target.equals(source)) {
            line.append(" as ").append(target);
        }
        at.ifPresent(place -> line.append(" at ").append(text(place)));
        if (!note.isEmpty()) {
            line.append(", ").append(note);
        }
        log.accept(line.toString());
    }

    void skipped(Kind kind, String owner, EssentialsFiles.Problem problem) {
        entry(kind, ImportStatus.SKIPPED, owner, problem.entry(), "", Optional.empty(), problem.reason());
    }

    void note(String text) {
        log.accept("note: " + text);
    }

    void taken(String warp) {
        taken.add(warp);
    }

    void adjusted(String source, String target) {
        adjusted.add(source + " \u00bb " + target);
    }

    void permission(String warp, String permission) {
        permissions.add(warp + " \u00bb " + permission);
    }

    void permissionsUnknown() {
        permissionsUnknown = true;
    }

    void openWarp() {
        openWarps++;
    }

    void unnoted() {
        unnoted++;
    }

    void unloaded(String world) {
        unloaded.add(world);
    }

    void spawn(SpawnResult result, String world) {
        spawn = result;
        spawnWorld = world;
    }

    void defaultWorld(DefaultWorld result) {
        defaultWorld = result;
    }

    void player(boolean offlineId, boolean imported) {
        players++;
        offlinePlayers += offlineId ? 1 : 0;
        importedPlayers += imported ? 1 : 0;
    }

    void progress(int done, int total) {
        this.done = done;
        this.total = total;
    }

    void stop() {
        stopped = true;
    }

    public int count(Kind kind, ImportStatus status) {
        return counts.getOrDefault(kind, Map.of()).getOrDefault(status, 0);
    }

    public int count(ImportStatus status) {
        int count = 0;
        for (Kind kind : Kind.values()) {
            count += count(kind, status);
        }
        return count;
    }

    public int failures() {
        return count(ImportStatus.FAILED) + unnoted;
    }

    public int openWarps() {
        return openWarps;
    }

    public Names taken() {
        return taken;
    }

    public Names adjusted() {
        return adjusted;
    }

    public Names permissions() {
        return permissions;
    }

    public boolean unknownPermissions() {
        return permissionsUnknown;
    }

    public List<String> unloadedWorlds() {
        return List.copyOf(unloaded);
    }

    public SpawnResult spawn() {
        return spawn;
    }

    public String spawnWorld() {
        return spawnWorld;
    }

    public DefaultWorld defaultWorld() {
        return defaultWorld;
    }

    public int importedPlayers() {
        return importedPlayers;
    }

    public boolean mostlyOfflineIds() {
        return offlinePlayers > 0 && offlinePlayers * 2 >= players;
    }

    public int done() {
        return done;
    }

    public int total() {
        return total;
    }

    public boolean stopped() {
        return stopped;
    }

    public String summary() {
        List<String> parts = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            StringBuilder part = new StringBuilder(kind.text).append("s ")
                    .append(count(kind, ImportStatus.CREATED)).append(" new, ")
                    .append(count(kind, ImportStatus.PRESENT)).append(" already there, ")
                    .append(count(kind, ImportStatus.KNOWN)).append(" imported earlier, ");
            if (count(kind, ImportStatus.MOVED) > 0) {
                part.append(count(kind, ImportStatus.MOVED)).append(" moved in EssentialsX since, ");
            }
            parts.add(part.append(count(kind, ImportStatus.SKIPPED)).append(" skipped").toString());
        }
        return String.join("; ", parts) + (failures() > 0 ? "; storage failures " + failures() : "")
                + (stopped ? "; stopped after " + done + " of " + total + " players" : "");
    }

    static String text(NetworkLocation place) {
        return place.world() + " " + place.blockX() + " " + place.blockY() + " " + place.blockZ();
    }
}
