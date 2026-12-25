// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import net.prismarin.velocity.ProxyModules;
import net.prismarin.velocity.maintenance.MaintenanceCodec.Document;
import org.slf4j.Logger;

final class MaintenanceBackup {

    static final String FILE_NAME = "maintenance-state.json";
    private static final String MODULES = "proxy-modules";

    private final Path file;
    private final Logger logger;

    MaintenanceBackup(Path dataDirectory, Logger logger) {
        this.file = dataDirectory.resolve(FILE_NAME);
        this.logger = logger;
    }

    Optional<Document> read() {
        try {
            return Files.exists(file)
                    ? Optional.of(MaintenanceCodec.read(Files.readString(file, StandardCharsets.UTF_8)))
                    : Optional.empty();
        } catch (IOException | RuntimeException e) {
            logger.warn("{} could not be read and is ignored: {}", FILE_NAME, e.getMessage());
            return Optional.empty();
        }
    }

    MaintenanceScope scope() {
        try {
            JsonObject modules = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject(MODULES);
            return new MaintenanceScope(modules.get(ProxyModules.MAINTENANCE).getAsBoolean(),
                    modules.get(ProxyModules.SERVER_MAINTENANCE).getAsBoolean());
        } catch (IOException | RuntimeException e) {
            return new MaintenanceScope(true, true);
        }
    }

    static String wayOut(boolean oldSwitch) {
        return "To open it anyway, " + (oldSwitch ? "set maintenance.enabled to false in proxy.yml, " : "")
                + "delete " + FILE_NAME + " and restart the proxy";
    }

    void delete() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            logger.warn("{} could not be deleted: {}", FILE_NAME, e.getMessage());
        }
    }

    void write(String json, MaintenanceScope scope) {
        if (json == null) {
            delete();
            return;
        }
        try {
            JsonObject modules = new JsonObject();
            modules.addProperty(ProxyModules.MAINTENANCE, scope.network());
            modules.addProperty(ProxyModules.SERVER_MAINTENANCE, scope.servers());
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            root.add(MODULES, modules);
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path written = file.resolveSibling(FILE_NAME + ".tmp");
            Files.writeString(written, root.toString(), StandardCharsets.UTF_8);
            Files.move(written, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            logger.warn("{} could not be written, a start without the storage would not know this maintenance state:"
                    + " {}", FILE_NAME, e.getMessage());
        }
    }
}
