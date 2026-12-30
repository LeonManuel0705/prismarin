// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransactionRollbackException;
import java.sql.SQLTransientConnectionException;
import net.prismarin.shared.config.SqlSettings;
import org.mariadb.jdbc.Driver;

public final class SqlDatabase implements AutoCloseable {

    static final String SQLITE_DRIVER = "org.sqlite.JDBC";

    private static final int MAX_ATTEMPTS = 3;

    private final HikariDataSource dataSource;
    private final SqlDialect dialect;

    private SqlDatabase(HikariConfig config, SqlDialect dialect) {
        this.dataSource = new HikariDataSource(config);
        this.dialect = dialect;
    }

    public static SqlDatabase mysql(SqlSettings settings) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("prismarin-mysql");
        config.setDriverClassName(Driver.class.getName());
        config.setJdbcUrl("jdbc:mariadb://" + settings.host() + ":" + settings.port() + "/" + settings.database());
        config.setUsername(settings.username());
        config.setPassword(settings.password());
        config.setMaximumPoolSize(settings.poolSize());
        config.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
        MySqlOptions.of(settings).forEach(config::addDataSourceProperty);
        try {
            return new SqlDatabase(config, SqlDialect.MYSQL);
        } catch (RuntimeException e) {
            throw MySqlOptions.explain(settings, e);
        }
    }

    public static SqlDatabase sqlite(Path file) {
        Path absolute = file.toAbsolutePath();
        try {
            Path parent = absolute.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        HikariConfig config = new HikariConfig();
        config.setPoolName("prismarin-sqlite");
        config.setDriverClassName(SQLITE_DRIVER);
        config.setJdbcUrl("jdbc:sqlite:" + absolute);
        config.setMaximumPoolSize(1);
        config.addDataSourceProperty("journal_mode", "WAL");
        config.addDataSourceProperty("synchronous", "NORMAL");
        config.addDataSourceProperty("busy_timeout", "10000");
        config.addDataSourceProperty("transaction_mode", "IMMEDIATE");
        return new SqlDatabase(config, SqlDialect.SQLITE);
    }

    SqlDialect dialect() {
        return dialect;
    }

    <T> T execute(SqlWork<T> work) {
        return run(work, false);
    }

    <T> T transaction(SqlWork<T> work) {
        return run(work, true);
    }

    @Override
    public void close() {
        dataSource.close();
    }

    private <T> T run(SqlWork<T> work, boolean transactional) {
        for (int attempt = 1; ; attempt++) {
            try (Connection connection = dataSource.getConnection()) {
                return transactional ? inTransaction(connection, work) : work.run(connection);
            } catch (SQLException e) {
                if (attempt >= MAX_ATTEMPTS || !retryable(e)) {
                    String message = "SQL storage operation failed: " + e.getMessage();
                    throw unreachable(e) ? StorageException.outage(message, e) : new StorageException(message, e);
                }
            }
        }
    }

    private static <T> T inTransaction(Connection connection, SqlWork<T> work) throws SQLException {
        connection.setAutoCommit(false);
        try {
            T result = work.run(connection);
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            try {
                connection.rollback();
            } catch (SQLException rollback) {
                e.addSuppressed(rollback);
            }
            throw e;
        }
    }

    private static boolean unreachable(SQLException e) {
        return e instanceof SQLTransientConnectionException || e instanceof SQLNonTransientConnectionException
                || e.getSQLState() != null && e.getSQLState().startsWith("08");
    }

    private static boolean retryable(SQLException e) {
        String state = e.getSQLState();
        return e instanceof SQLTransactionRollbackException
                || e instanceof SQLIntegrityConstraintViolationException
                || state != null && (state.startsWith("40") || state.startsWith("23"));
    }

    @FunctionalInterface
    interface SqlWork<T> {

        T run(Connection connection) throws SQLException;
    }
}
