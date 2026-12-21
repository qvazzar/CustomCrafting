/*
 *       ____ _  _ ____ ___ ____ _  _ ____ ____ ____ ____ ___ _ _  _ ____
 *       |    |  | [__   |  |  | |\/| |    |__/ |__| |___  |  | |\ | | __
 *       |___ |__| ___]  |  |__| |  | |___ |  \ |  | |     |  | | \| |__]
 *
 *       CustomCrafting Recipe creation and management tool for Minecraft
 *                      Copyright (C) 2021  WolfyScript
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.wolfyscript.customcrafting.data.recipebook;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class RecipeBookDatabase {

    private static final int SCHEMA_VERSION = 1;
    private static final int BUSY_TIMEOUT_MILLIS = 250;

    private final Path file;
    private final Clock clock;
    private boolean migrated;

    RecipeBookDatabase(Path file, Clock clock) {
        this.file = file.toAbsolutePath().normalize();
        this.clock = clock;
    }

    <T> T execute(Work<T> work) throws SQLException {
        if (!migrated) {
            try {
                Files.createDirectories(file.getParent());
                Class.forName("org.sqlite.JDBC");
            } catch (IOException | ClassNotFoundException e) {
                throw new SQLException("Could not initialize the recipe book database at " + file, e);
            }
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA busy_timeout = " + BUSY_TIMEOUT_MILLIS);
            }
            if (!migrated) {
                transaction(connection, database -> {
                    migrate(database);
                    return null;
                });
                migrated = true;
            }
            return transaction(connection, work);
        }
    }

    private void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS schema_migrations (
                        version INTEGER PRIMARY KEY,
                        applied_at INTEGER NOT NULL
                    )
                    """);
            int version;
            try (ResultSet versions = statement.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_migrations")) {
                versions.next();
                version = versions.getInt(1);
            }
            if (version > SCHEMA_VERSION) {
                throw new SQLException("Unsupported recipe book schema version " + version + " in " + file);
            }
            if (version < SCHEMA_VERSION) {
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS recipe_book_favorites (
                            player_uuid TEXT NOT NULL,
                            recipe_key TEXT NOT NULL,
                            added_at INTEGER NOT NULL,
                            PRIMARY KEY (player_uuid, recipe_key)
                        )
                        """);
                statement.execute("""
                        CREATE INDEX IF NOT EXISTS recipe_book_favorites_recent
                        ON recipe_book_favorites (player_uuid, added_at DESC, recipe_key)
                        """);
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS recipe_book_history (
                            player_uuid TEXT NOT NULL,
                            recipe_key TEXT NOT NULL,
                            last_crafted_at INTEGER NOT NULL,
                            PRIMARY KEY (player_uuid, recipe_key)
                        )
                        """);
                statement.execute("""
                        CREATE INDEX IF NOT EXISTS recipe_book_history_recent
                        ON recipe_book_history (player_uuid, last_crafted_at DESC, recipe_key)
                        """);
                try (PreparedStatement applied = connection.prepareStatement(
                        "INSERT INTO schema_migrations (version, applied_at) VALUES (?, ?)")) {
                    applied.setInt(1, SCHEMA_VERSION);
                    applied.setLong(2, clock.millis());
                    applied.executeUpdate();
                }
            }
        }
    }

    RecipeBookPlayerData load(Connection connection, UUID playerId) throws SQLException {
        return new RecipeBookPlayerData(
                loadKeys(connection, playerId, """
                        SELECT recipe_key FROM recipe_book_favorites
                        WHERE player_uuid = ?
                        ORDER BY added_at DESC, recipe_key
                        """),
                loadKeys(connection, playerId, """
                        SELECT recipe_key FROM recipe_book_history
                        WHERE player_uuid = ?
                        ORDER BY last_crafted_at DESC, recipe_key
                        """));
    }

    RecipeBookDataService.FavoriteChange toggleFavorite(Connection connection, UUID playerId, String recipeKey,
                                                        Set<String> visibleRecipeKeys, int visibleLimit) throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement("""
                DELETE FROM recipe_book_favorites WHERE player_uuid = ? AND recipe_key = ?
                """)) {
            delete.setString(1, playerId.toString());
            delete.setString(2, recipeKey);
            if (delete.executeUpdate() != 0) {
                return RecipeBookDataService.FavoriteChange.REMOVED;
            }
        }
        if (!visibleRecipeKeys.contains(recipeKey)) {
            return RecipeBookDataService.FavoriteChange.NOT_VISIBLE;
        }
        List<String> favorites = loadKeys(connection, playerId, """
                SELECT recipe_key FROM recipe_book_favorites WHERE player_uuid = ?
                """);
        if (favorites.stream().filter(visibleRecipeKeys::contains).count() >= visibleLimit) {
            return RecipeBookDataService.FavoriteChange.LIMIT_REACHED;
        }
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO recipe_book_favorites (player_uuid, recipe_key, added_at)
                SELECT ?, ?, MAX(?, COALESCE(MAX(added_at), 0) + 1)
                FROM recipe_book_favorites WHERE player_uuid = ?
                """)) {
            bindEntry(insert, playerId, recipeKey);
            insert.executeUpdate();
        }
        return RecipeBookDataService.FavoriteChange.ADDED;
    }

    void recordCraft(Connection connection, UUID playerId, String recipeKey, int limit) throws SQLException {
        try (PreparedStatement upsert = connection.prepareStatement("""
                INSERT INTO recipe_book_history (player_uuid, recipe_key, last_crafted_at)
                SELECT ?, ?, MAX(?, COALESCE(MAX(last_crafted_at), 0) + 1)
                FROM recipe_book_history WHERE player_uuid = ?
                ON CONFLICT (player_uuid, recipe_key) DO UPDATE SET last_crafted_at = excluded.last_crafted_at
                """);
             PreparedStatement trim = connection.prepareStatement("""
                DELETE FROM recipe_book_history WHERE rowid IN (
                    SELECT rowid FROM recipe_book_history WHERE player_uuid = ?
                    ORDER BY last_crafted_at DESC, recipe_key LIMIT -1 OFFSET ?
                )
                """)) {
            bindEntry(upsert, playerId, recipeKey);
            upsert.executeUpdate();

            trim.setString(1, playerId.toString());
            trim.setInt(2, limit);
            trim.executeUpdate();
        }
    }

    void clearHistory(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement("DELETE FROM recipe_book_history WHERE player_uuid = ?")) {
            delete.setString(1, playerId.toString());
            delete.executeUpdate();
        }
    }

    private void bindEntry(PreparedStatement statement, UUID playerId, String recipeKey) throws SQLException {
        statement.setString(1, playerId.toString());
        statement.setString(2, recipeKey);
        // Keep writes ordered even when they share a millisecond or the clock moves backwards.
        statement.setLong(3, clock.millis());
        statement.setString(4, playerId.toString());
    }

    private List<String> loadKeys(Connection connection, UUID playerId, String query) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setString(1, playerId.toString());
            try (ResultSet rows = statement.executeQuery()) {
                List<String> keys = new ArrayList<>();
                while (rows.next()) {
                    keys.add(rows.getString(1));
                }
                return keys;
            }
        }
    }

    private <T> T transaction(Connection connection, Work<T> work) throws SQLException {
        connection.setAutoCommit(false);
        try {
            T result = work.run(connection);
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            try {
                connection.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            throw e;
        }
    }

    @FunctionalInterface
    interface Work<T> {
        T run(Connection connection) throws SQLException;
    }
}
