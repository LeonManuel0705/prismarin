// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.bson.Document;
import org.bson.conversions.Bson;

public final class MongoDocumentStore implements DocumentStore {

    private static final String PREFIX = "documents_";
    private static final String BODY = "body";
    private static final String FIELDS = "fields";
    private static final int UPDATE_ATTEMPTS = 100;
    private static final long MAX_PAUSE_MILLIS = 20L;

    private final MongoDatabase database;
    private final Set<String> indexed = ConcurrentHashMap.newKeySet();

    public MongoDocumentStore(MongoDatabase database) {
        this.database = database;
    }

    @Override
    public void save(String collection, String id, String json) {
        MongoCollection<Document> target = collectionFor(collection);
        Objects.requireNonNull(json, "json");
        Document document = new Document("_id", DocumentKeys.id(id))
                .append(BODY, json)
                .append(FIELDS, fields(json));
        target.replaceOne(Filters.eq("_id", id), document, new ReplaceOptions().upsert(true));
    }

    @Override
    public Optional<String> find(String collection, String id) {
        MongoCollection<Document> target = collectionFor(collection);
        Document document = target.find(Filters.eq("_id", DocumentKeys.id(id)))
                .projection(Projections.include(BODY))
                .first();
        return Optional.ofNullable(document).map(found -> found.getString(BODY));
    }

    @Override
    public List<String> findAll(String collection) {
        return bodies(collectionFor(collection).find());
    }

    @Override
    public Map<String, String> entries(String collection) {
        Map<String, String> entries = new LinkedHashMap<>();
        collectionFor(collection).find().sort(Sorts.ascending("_id"))
                .forEach(document -> entries.put(document.getString("_id"), document.getString(BODY)));
        return entries;
    }

    @Override
    public List<String> findBy(String collection, String field, String value) {
        MongoCollection<Document> target = collectionFor(collection);
        if (field == null || value == null) {
            return List.of();
        }
        Bson filter = Filters.elemMatch(FIELDS, Filters.and(Filters.eq("k", field), Filters.eq("v", value)));
        return bodies(target.find(filter));
    }

    @Override
    public boolean delete(String collection, String id) {
        MongoCollection<Document> target = collectionFor(collection);
        return target.deleteOne(Filters.eq("_id", DocumentKeys.id(id))).getDeletedCount() > 0;
    }

    @Override
    public boolean deleteIf(String collection, String id, Predicate<String> condition) {
        MongoCollection<Document> target = collectionFor(collection);
        String key = DocumentKeys.id(id);
        Objects.requireNonNull(condition, "condition");
        for (int attempt = 0; attempt < UPDATE_ATTEMPTS; attempt++) {
            Document found = target.find(Filters.eq("_id", key)).projection(Projections.include(BODY)).first();
            String current = found == null ? null : found.getString(BODY);
            if (current == null || !condition.test(current)) {
                return false;
            }
            if (target.deleteOne(Filters.and(Filters.eq("_id", key), Filters.eq(BODY, current)))
                    .getDeletedCount() > 0) {
                return true;
            }
            pause(attempt);
        }
        throw new StorageException("the document " + key + " in " + collection + " changed too often", null);
    }

    @Override
    public Optional<String> update(String collection, String id, UnaryOperator<String> change) {
        MongoCollection<Document> target = collectionFor(collection);
        String key = DocumentKeys.id(id);
        Objects.requireNonNull(change, "change");
        for (int attempt = 0; attempt < UPDATE_ATTEMPTS; attempt++) {
            Document found = target.find(Filters.eq("_id", key)).projection(Projections.include(BODY)).first();
            String current = found == null ? null : found.getString(BODY);
            String updated = change.apply(current);
            if (updated == null || updated.equals(current)) {
                return Optional.ofNullable(current);
            }
            Document document = new Document("_id", key).append(BODY, updated).append(FIELDS, fields(updated));
            if (current == null) {
                try {
                    target.insertOne(document);
                    return Optional.of(updated);
                } catch (MongoWriteException e) {
                    if (e.getError().getCategory() != ErrorCategory.DUPLICATE_KEY) {
                        throw e;
                    }
                }
            } else if (target.replaceOne(Filters.and(Filters.eq("_id", key), Filters.eq(BODY, current)), document)
                    .getMatchedCount() > 0) {
                return Optional.of(updated);
            }
            pause(attempt);
        }
        throw new StorageException("the document " + key + " in " + collection + " changed too often", null);
    }

    @Override
    public List<String> collections() {
        List<String> names = new ArrayList<>();
        for (String name : database.listCollectionNames()) {
            if (name.startsWith(PREFIX)) {
                names.add(name.substring(PREFIX.length()));
            }
        }
        names.sort(null);
        return names;
    }

    @Override
    public void close() {
    }

    // Without a pause, writers of the same document overtake each other until one of them runs out of attempts.
    private static void pause(int attempt) {
        long longest = TimeUnit.MILLISECONDS.toNanos(Math.min(attempt + 1L, MAX_PAUSE_MILLIS));
        LockSupport.parkNanos(ThreadLocalRandom.current().nextLong(longest));
    }

    private MongoCollection<Document> collectionFor(String collection) {
        String name = PREFIX + DocumentKeys.collection(collection);
        MongoCollection<Document> target = database.getCollection(name);
        if (!indexed.contains(name)) {
            target.createIndex(Indexes.ascending(FIELDS + ".k", FIELDS + ".v"));
            indexed.add(name);
        }
        return target;
    }

    private static List<String> bodies(FindIterable<Document> found) {
        List<String> bodies = new ArrayList<>();
        found.projection(Projections.include(BODY))
                .sort(Sorts.ascending("_id"))
                .forEach(document -> bodies.add(document.getString(BODY)));
        return bodies;
    }

    private static List<Document> fields(String json) {
        List<Document> fields = new ArrayList<>();
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            return fields;
        }
        if (root.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject().entrySet()) {
                if (entry.getValue().isJsonPrimitive()) {
                    fields.add(new Document("k", entry.getKey()).append("v", entry.getValue().getAsString()));
                }
            }
        }
        return fields;
    }
}
