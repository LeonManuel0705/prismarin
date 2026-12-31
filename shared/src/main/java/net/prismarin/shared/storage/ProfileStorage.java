// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import java.nio.file.Path;
import net.prismarin.shared.config.CoreConfig;

public final class ProfileStorage implements AutoCloseable {

    private final ProfileRepository repository;
    private final DocumentStore documents;
    private final Runnable closer;

    ProfileStorage(ProfileRepository repository, DocumentStore documents, Runnable closer) {
        this.repository = repository;
        this.documents = documents;
        this.closer = closer;
    }

    public static ProfileStorage create(CoreConfig config, Path dataDirectory) {
        return switch (config.storageMode()) {
            case LOCAL -> local(dataDirectory);
            case MONGO -> mongo(config);
            case MYSQL -> sql(SqlDatabase.mysql(config.sql()));
            case SQLITE -> sql(SqlDatabase.sqlite(dataDirectory.resolve(config.sql().sqliteFile())));
        };
    }

    public ProfileRepository repository() {
        return repository;
    }

    public DocumentStore documents() {
        return documents;
    }

    @Override
    public void close() {
        try {
            documents.close();
        } finally {
            closer.run();
        }
    }

    private static ProfileStorage local(Path dataDirectory) {
        JsonFileProfileRepository profiles = new JsonFileProfileRepository(dataDirectory);
        return new ProfileStorage(profiles, new JsonFileDocumentStore(dataDirectory), profiles::close);
    }

    private static ProfileStorage mongo(CoreConfig config) {
        return MongoStorage.open(config);
    }

    private static ProfileStorage sql(SqlDatabase database) {
        try {
            return new ProfileStorage(new SqlProfileRepository(database), new SqlDocumentStore(database),
                    database::close);
        } catch (RuntimeException e) {
            database.close();
            throw e;
        }
    }
}
