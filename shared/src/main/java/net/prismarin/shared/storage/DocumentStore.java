// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

public interface DocumentStore extends AutoCloseable {

    void save(String collection, String id, String json);

    Optional<String> find(String collection, String id);

    List<String> findAll(String collection);

    Map<String, String> entries(String collection);

    List<String> findBy(String collection, String field, String value);

    boolean delete(String collection, String id);

    boolean deleteIf(String collection, String id, Predicate<String> condition);

    Optional<String> update(String collection, String id, UnaryOperator<String> change);

    List<String> collections();

    @Override
    void close();
}
