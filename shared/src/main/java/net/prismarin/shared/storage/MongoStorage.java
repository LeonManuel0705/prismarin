// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import java.util.concurrent.TimeUnit;
import net.prismarin.shared.config.CoreConfig;

final class MongoStorage {

    private static final int ANSWER_SECONDS = 60;

    private MongoStorage() {
        throw new AssertionError();
    }

    static ProfileStorage open(CoreConfig config) {
        MongoClient client = MongoClients.create(settings(config.mongoUri()));
        MongoDatabase database = client.getDatabase(config.mongoDatabase());
        return new ProfileStorage(new MongoProfileRepository(database), new MongoDocumentStore(database),
                client::close);
    }

    // The driver waits forever for an answer unless the address says socketTimeoutMS, see MySqlOptions.
    static MongoClientSettings settings(String uri) {
        ConnectionString address = new ConnectionString(uri);
        MongoClientSettings.Builder settings = MongoClientSettings.builder().applyConnectionString(address);
        if (address.getSocketTimeout() == null) {
            settings.applyToSocketSettings(socket -> socket.readTimeout(ANSWER_SECONDS, TimeUnit.SECONDS));
        }
        return settings.build();
    }
}
