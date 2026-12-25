// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.shared.storage.DocumentStore;

final class TestDocuments implements DocumentStore {

    private final DocumentStore documents;
    boolean down;
    boolean failWrites;
    boolean failAfterWrite;
    int writes;
    Runnable beforeUpdate = () -> { };

    TestDocuments(DocumentStore documents) {
        this.documents = documents;
    }

    private DocumentStore open() {
        if (down) {
            throw new IllegalStateException("storage is down");
        }
        return documents;
    }

    @Override
    public void save(String collection, String id, String json) {
        open().save(collection, id, json);
    }

    @Override
    public Optional<String> find(String collection, String id) {
        return open().find(collection, id);
    }

    @Override
    public List<String> findAll(String collection) {
        return open().findAll(collection);
    }

    @Override
    public Map<String, String> entries(String collection) {
        return open().entries(collection);
    }

    @Override
    public List<String> findBy(String collection, String field, String value) {
        return open().findBy(collection, field, value);
    }

    @Override
    public boolean delete(String collection, String id) {
        return open().delete(collection, id);
    }

    @Override
    public boolean deleteIf(String collection, String id, Predicate<String> condition) {
        return open().deleteIf(collection, id, condition);
    }

    @Override
    public Optional<String> update(String collection, String id, UnaryOperator<String> change) {
        if (failWrites) {
            throw new IllegalStateException("storage is read only");
        }
        change.apply(open().find(collection, id).orElse(null));
        Runnable between = beforeUpdate;
        beforeUpdate = () -> { };
        between.run();
        Optional<String> stored = open().update(collection, id, json -> {
            String changed = change.apply(json);
            if (changed != null && !changed.equals(json)) {
                writes++;
            }
            return changed;
        });
        if (failAfterWrite) {
            failAfterWrite = false;
            throw new IllegalStateException("connection lost");
        }
        return stored;
    }

    @Override
    public List<String> collections() {
        return open().collections();
    }

    @Override
    public void close() {
        documents.close();
    }
}
