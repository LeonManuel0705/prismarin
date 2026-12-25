// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

public class ForwardingDocumentStore implements DocumentStore {

    private final DocumentStore delegate;

    public ForwardingDocumentStore(DocumentStore delegate) {
        this.delegate = delegate;
    }

    @Override
    public void save(String collection, String id, String json) {
        delegate.save(collection, id, json);
    }

    @Override
    public Optional<String> find(String collection, String id) {
        return delegate.find(collection, id);
    }

    @Override
    public List<String> findAll(String collection) {
        return delegate.findAll(collection);
    }

    @Override
    public Map<String, String> entries(String collection) {
        return delegate.entries(collection);
    }

    @Override
    public List<String> findBy(String collection, String field, String value) {
        return delegate.findBy(collection, field, value);
    }

    @Override
    public boolean delete(String collection, String id) {
        return delegate.delete(collection, id);
    }

    @Override
    public boolean deleteIf(String collection, String id, Predicate<String> condition) {
        return delegate.deleteIf(collection, id, condition);
    }

    @Override
    public Optional<String> update(String collection, String id, UnaryOperator<String> change) {
        return delegate.update(collection, id, change);
    }

    @Override
    public List<String> collections() {
        return delegate.collections();
    }

    @Override
    public void close() {
        delegate.close();
    }
}
