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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static me.wolfyscript.customcrafting.data.recipebook.RecipeBookDataService.FavoriteChange.ADDED;
import static me.wolfyscript.customcrafting.data.recipebook.RecipeBookDataService.FavoriteChange.LIMIT_REACHED;
import static me.wolfyscript.customcrafting.data.recipebook.RecipeBookDataService.FavoriteChange.NOT_VISIBLE;
import static me.wolfyscript.customcrafting.data.recipebook.RecipeBookDataService.FavoriteChange.REMOVED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(15)
class RecipeBookDataServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-20T00:00:00Z"), ZoneOffset.UTC);
    private static final String FIRST = "test:first";
    private static final String SECOND = "test:second";
    private static final String THIRD = "test:third";
    private static final int FAVORITES_LIMIT = 90;
    private static final int HISTORY_LIMIT = 45;

    @TempDir
    Path tempDir;

    private final UUID playerId = UUID.randomUUID();
    private final UUID anotherPlayerId = UUID.randomUUID();

    @Test
    void initialize_reopenDatabase_keepsOriginalMigrationAndPlayerData() throws SQLException {
        try (RecipeBookDataService service = service(CLOCK)) {
            service.initialize().join();
            service.join(playerId).join();
            assertEquals(ADDED, service.toggleFavorite(playerId, FIRST, Set.of(FIRST), FAVORITES_LIMIT).join());
            service.recordCraft(playerId, SECOND, HISTORY_LIMIT).join();
        }

        try (RecipeBookDataService service = service(Clock.offset(CLOCK, Duration.ofSeconds(1)))) {
            assertEquals(new RecipeBookPlayerData(List.of(FIRST), List.of(SECOND)), service.join(playerId).join());
            assertEquals(new RecipeBookPlayerData(List.of(), List.of()), service.join(anotherPlayerId).join());
        }

        try (Connection connection = open(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT version, applied_at FROM schema_migrations")) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt("version"));
            assertEquals(CLOCK.millis(), rows.getLong("applied_at"));
            assertFalse(rows.next());
        }
    }

    @Test
    void initialize_brokenSchema_rollsBackMigrationAndRetainsExistingRows() throws SQLException {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE recipe_book_history (
                        player_uuid TEXT,
                        recipe_key TEXT,
                        PRIMARY KEY (player_uuid, recipe_key)
                    )
                    """);
            statement.execute("INSERT INTO recipe_book_history VALUES ('legacy-player', 'test:legacy')");
        }

        try (RecipeBookDataService service = service(CLOCK)) {
            assertInstanceOf(SQLException.class, assertThrows(CompletionException.class, () -> service.initialize().join()).getCause());

            try (Connection connection = open(); Statement statement = connection.createStatement()) {
                try (ResultSet tables = statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name")) {
                    assertTrue(tables.next());
                    assertEquals("recipe_book_history", tables.getString(1));
                    assertFalse(tables.next());
                }
                try (ResultSet rows = statement.executeQuery("SELECT recipe_key FROM recipe_book_history")) {
                    assertTrue(rows.next());
                    assertEquals("test:legacy", rows.getString(1));
                }
                statement.execute("ALTER TABLE recipe_book_history ADD COLUMN last_crafted_at INTEGER NOT NULL DEFAULT 0");
            }

            service.initialize().join();
            service.recordCraft(playerId, FIRST, HISTORY_LIMIT).join();
            assertEquals(List.of(FIRST), service.join(playerId).join().history());
        }
    }

    @Test
    void toggleFavorite_hiddenEntries_doesNotCountOrDiscardThem() {
        try (RecipeBookDataService service = service(CLOCK)) {
            service.join(playerId).join();
            assertEquals(NOT_VISIBLE, service.toggleFavorite(playerId, FIRST, Set.of(), 1).join());
            assertEquals(ADDED, service.toggleFavorite(playerId, FIRST, Set.of(FIRST), 1).join());
            assertEquals(ADDED, service.toggleFavorite(playerId, SECOND, Set.of(SECOND), 1).join());
            assertEquals(LIMIT_REACHED, service.toggleFavorite(playerId, THIRD, Set.of(SECOND, THIRD), 1).join());
            assertEquals(List.of(SECOND, FIRST), service.snapshot(playerId).orElseThrow().favorites());
            assertEquals(REMOVED, service.toggleFavorite(playerId, FIRST, Set.of(FIRST, SECOND), 1).join());
            assertEquals(List.of(SECOND), service.snapshot(playerId).orElseThrow().favorites());
        }
    }

    @Test
    void recordCraft_sameTimestampAndRepeatedKeys_ordersAndPrunesPerPlayer() {
        try (RecipeBookDataService service = service(CLOCK)) {
            service.join(playerId).join();
            service.join(anotherPlayerId).join();
            service.recordCraft(anotherPlayerId, FIRST, HISTORY_LIMIT).join();
            for (int i = 0; i <= HISTORY_LIMIT; i++) {
                service.recordCraft(playerId, "test:recipe_" + i, HISTORY_LIMIT).join();
            }
            service.recordCraft(playerId, "test:recipe_1", HISTORY_LIMIT).join();

            List<String> expected = new ArrayList<>();
            expected.add("test:recipe_1");
            for (int i = HISTORY_LIMIT; i >= 2; i--) {
                expected.add("test:recipe_" + i);
            }
            RecipeBookPlayerData snapshot = service.snapshot(playerId).orElseThrow();
            assertEquals(expected, snapshot.history());
            assertThrows(UnsupportedOperationException.class, () -> snapshot.history().add(THIRD));

            service.clearHistory(playerId).join();
            assertTrue(service.snapshot(playerId).orElseThrow().history().isEmpty());
            assertEquals(List.of(FIRST), service.snapshot(anotherPlayerId).orElseThrow().history());
            assertEquals(expected, snapshot.history());
        }

        try (RecipeBookDataService service = service(CLOCK)) {
            assertTrue(service.join(playerId).join().history().isEmpty());
            assertEquals(List.of(FIRST), service.join(anotherPlayerId).join().history());
        }
    }

    @Test
    void toggleFavorite_concurrentCalls_enforcesOneConsistentLimit() {
        try (RecipeBookDataService service = service(CLOCK);
             ExecutorService callers = Executors.newFixedThreadPool(4)) {
            service.join(playerId).join();
            Set<String> visible = IntStream.range(0, 20).mapToObj(index -> "test:recipe_" + index).collect(Collectors.toSet());
            List<CompletableFuture<RecipeBookDataService.FavoriteChange>> changes = visible.stream()
                    .map(key -> CompletableFuture.supplyAsync(() -> service.toggleFavorite(playerId, key, visible, 8), callers)
                            .thenCompose(Function.identity()))
                    .toList();

            assertEquals(8, changes.stream().map(CompletableFuture::join).filter(ADDED::equals).count());
            assertEquals(12, changes.stream().map(CompletableFuture::join).filter(LIMIT_REACHED::equals).count());
            List<String> saved = service.snapshot(playerId).orElseThrow().favorites();
            assertEquals(8, new HashSet<>(saved).size());
            assertEquals(saved, service.join(playerId).join().favorites());
        }
    }

    @Test
    void quit_pendingWriteAndRejoin_preservesWriteAndReplacesSession() throws SQLException {
        try (RecipeBookDataService service = service(CLOCK);
             Connection blocker = open();
             Statement lock = blocker.createStatement()) {
            service.join(playerId).join();
            lock.execute("BEGIN IMMEDIATE");
            CompletableFuture<Void> write = service.recordCraft(playerId, FIRST, HISTORY_LIMIT);
            service.quit(playerId);
            assertTrue(service.snapshot(playerId).isEmpty());
            CompletableFuture<RecipeBookPlayerData> rejoin = service.join(playerId);
            assertTrue(service.snapshot(playerId).isEmpty());
            lock.execute("ROLLBACK");

            write.join();
            assertEquals(List.of(FIRST), rejoin.join().history());
            service.quit(playerId);
            assertTrue(service.snapshot(playerId).isEmpty());
        }
    }

    @Test
    void recordCraft_trimFails_invalidatesCacheAndRollsBackOnlyFailedWrite() throws SQLException {
        try (RecipeBookDataService service = service(CLOCK)) {
            service.join(playerId).join();
            service.join(anotherPlayerId).join();
            service.recordCraft(playerId, FIRST, 1).join();

            try (Connection connection = open(); Statement statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TRIGGER reject_trim BEFORE DELETE ON recipe_book_history
                        WHEN OLD.recipe_key = 'test:first'
                        BEGIN
                            SELECT RAISE(ABORT, 'trim failed');
                        END
                        """);
            }

            assertInstanceOf(SQLException.class, assertThrows(CompletionException.class,
                    () -> service.recordCraft(playerId, SECOND, 1).join()).getCause());
            assertTrue(service.snapshot(playerId).isEmpty());
            service.recordCraft(anotherPlayerId, THIRD, 1).join();
            assertEquals(List.of(THIRD), service.snapshot(anotherPlayerId).orElseThrow().history());
            assertEquals(List.of(FIRST), service.join(playerId).join().history());
        }
    }

    @Test
    void recordCraft_databaseStaysLocked_stopsRetryingAndAcceptsLaterWrites() throws SQLException {
        try (RecipeBookDataService service = service(CLOCK);
             Connection blocker = open();
             Statement lock = blocker.createStatement()) {
            service.join(playerId).join();
            lock.execute("BEGIN IMMEDIATE");
            assertInstanceOf(SQLException.class, assertThrows(CompletionException.class,
                    () -> service.recordCraft(playerId, FIRST, HISTORY_LIMIT).join()).getCause());
            assertTrue(service.snapshot(playerId).isEmpty());
            lock.execute("ROLLBACK");
            service.recordCraft(playerId, SECOND, HISTORY_LIMIT).join();
            assertEquals(List.of(SECOND), service.snapshot(playerId).orElseThrow().history());
        }
    }

    @Test
    void close_queuedWrite_flushesDataAndRejectsLaterOperations() {
        try (RecipeBookDataService service = service(CLOCK)) {
            service.join(playerId).join();
            CompletableFuture<Void> write = service.recordCraft(playerId, FIRST, HISTORY_LIMIT);
            service.close();
            assertTrue(write.isDone());
            write.join();
            assertThrows(CompletionException.class, () -> service.recordCraft(playerId, SECOND, HISTORY_LIMIT).join());
            assertTrue(service.snapshot(playerId).isEmpty());
        }
        try (RecipeBookDataService service = service(CLOCK)) {
            assertEquals(List.of(FIRST), service.join(playerId).join().history());
        }
    }

    private RecipeBookDataService service(Clock clock) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        return new RecipeBookDataService(databasePath(), logger, clock);
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + databasePath());
    }

    private Path databasePath() {
        return tempDir.resolve("recipe-book.db");
    }
}
