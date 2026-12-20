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

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Serializes recipe book I/O and caches committed snapshots for online players.
 * Callers using Bukkit must schedule future callbacks that access the server on the main thread.
 *
 * @since 4.19.1.4-ELY
 */
public final class RecipeBookDataService implements AutoCloseable {

    private static final int MAX_ATTEMPTS = 3;
    private static final int SHUTDOWN_TIMEOUT_SECONDS = 5;
    private static final int SQLITE_BUSY = 5;
    private static final int SQLITE_LOCKED = 6;
    private static final int SQLITE_PRIMARY_CODE_MASK = 0xff;

    private final RecipeBookDatabase database;
    private final Logger logger;
    private final ExecutorService io;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private boolean closed;

    public RecipeBookDataService(Path file, Logger logger, Clock clock) {
        this.database = new RecipeBookDatabase(file, clock);
        this.logger = logger;
        this.io = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "CustomCrafting-RecipeBook");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Opens the database and applies pending migrations on the I/O thread.
     */
    public synchronized CompletableFuture<Void> initialize() {
        return submit("initialize", connection -> null, null, Function.identity());
    }

    /**
     * Starts loading a player's snapshot. Operations queued after this call run after the load.
     */
    public synchronized CompletableFuture<RecipeBookPlayerData> join(UUID playerId) {
        if (closed) {
            return CompletableFuture.failedFuture(closedException());
        }
        Session session = sessions.computeIfAbsent(playerId, ignored -> new Session());
        return submit("load data for " + playerId, connection -> database.load(connection, playerId), session, data -> {
            session.data = data;
            return data;
        });
    }

    /**
     * Evicts the cached snapshot immediately. Previously submitted writes still finish.
     */
    public synchronized void quit(UUID playerId) {
        sessions.remove(playerId);
    }

    /**
     * Gets the current committed snapshot without waiting for I/O.
     *
     * @return the snapshot if an active session has loaded successfully
     */
    public Optional<RecipeBookPlayerData> snapshot(UUID playerId) {
        Session session = sessions.get(playerId);
        return session == null ? Optional.empty() : Optional.ofNullable(session.data);
    }

    /**
     * Toggles a favorite using the caller's current set of visible recipe keys to enforce the limit.
     */
    public synchronized CompletableFuture<FavoriteChange> toggleFavorite(UUID playerId, String recipeKey,
                                                                          Set<String> visibleRecipeKeys, int visibleLimit) {
        Set<String> visibleKeys = Set.copyOf(visibleRecipeKeys);
        Objects.requireNonNull(recipeKey, "recipeKey");
        requirePositiveLimit(visibleLimit);
        return update(playerId, "toggle favorite", connection ->
                database.toggleFavorite(connection, playerId, recipeKey, visibleKeys, visibleLimit));
    }

    /**
     * Moves a crafted recipe to the front of history and removes entries beyond the retention limit.
     */
    public synchronized CompletableFuture<Void> recordCraft(UUID playerId, String recipeKey, int limit) {
        Objects.requireNonNull(recipeKey, "recipeKey");
        requirePositiveLimit(limit);
        return update(playerId, "record craft", connection -> {
            database.recordCraft(connection, playerId, recipeKey, limit);
            return null;
        });
    }

    /**
     * Clears a player's history.
     */
    public synchronized CompletableFuture<Void> clearHistory(UUID playerId) {
        return update(playerId, "clear history", connection -> {
            database.clearHistory(connection, playerId);
            return null;
        });
    }

    private <T> CompletableFuture<T> update(UUID playerId, String operation, RecipeBookDatabase.Work<T> work) {
        Session session = sessions.get(playerId);
        return submit(operation + " for " + playerId, connection -> {
            T result = work.run(connection);
            return new Update<>(result, session == null ? null : database.load(connection, playerId));
        }, session, update -> {
            if (session != null) {
                session.data = update.data();
            }
            return update.result();
        });
    }

    private <T, R> CompletableFuture<R> submit(String operation, RecipeBookDatabase.Work<T> work,
                                                Session session, Function<T, R> afterCommit) {
        if (closed) {
            return CompletableFuture.failedFuture(closedException());
        }
        CompletableFuture<R> result = new CompletableFuture<>();
        io.execute(new PendingOperation<>(result, () -> {
            try {
                return afterCommit.apply(execute(operation, work));
            } catch (RuntimeException | LinkageError e) {
                if (session != null) {
                    session.data = null;
                }
                throw e;
            }
        }));
        return result;
    }

    private <T> T execute(String operation, RecipeBookDatabase.Work<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return database.execute(work);
            } catch (SQLException e) {
                int code = e.getErrorCode() & SQLITE_PRIMARY_CODE_MASK;
                if (attempt < MAX_ATTEMPTS && (code == SQLITE_BUSY || code == SQLITE_LOCKED)) {
                    continue;
                }
                logger.log(Level.WARNING, "Could not " + operation + " in the recipe book database", e);
                throw new CompletionException(e);
            } catch (RuntimeException | LinkageError e) {
                logger.log(Level.WARNING, "Could not " + operation + " in the recipe book database", e);
                throw e;
            }
        }
    }

    private void requirePositiveLimit(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("Recipe book limit must be positive");
        }
    }

    private IllegalStateException closedException() {
        return new IllegalStateException("Recipe book data service is closed");
    }

    /**
     * Stops accepting operations and waits for queued writes to finish.
     */
    @Override
    public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            sessions.clear();
            io.shutdown();
        }
        try {
            if (io.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                return;
            }
            logger.warning("Timed out saving queued recipe book data during shutdown");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.log(Level.WARNING, "Interrupted while saving queued recipe book data during shutdown", e);
        }
        for (Runnable pending : io.shutdownNow()) {
            if (pending instanceof PendingOperation<?> operation) {
                operation.result().completeExceptionally(closedException());
            }
        }
    }

    /**
     * The persisted outcome of toggling a favorite.
     *
     * @since 4.19.1.4-ELY
     */
    public enum FavoriteChange {
        ADDED,
        REMOVED,
        LIMIT_REACHED,
        NOT_VISIBLE
    }

    private static final class Session {
        private volatile RecipeBookPlayerData data;
    }

    private record Update<T>(T result, RecipeBookPlayerData data) {

    }

    private record PendingOperation<T>(CompletableFuture<T> result, Supplier<T> work) implements Runnable {

        @Override
        public void run() {
            try {
                result.complete(work.get());
            } catch (RuntimeException | LinkageError e) {
                result.completeExceptionally(e);
            }
        }
    }
}
