package me.wolfyscript.customcrafting.recipebook;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks the single outstanding search response for each player on the primary thread.
 */
final class RecipeSearchSessions<T> {

    private final Map<UUID, Entry<T>> sessions = new HashMap<>();

    UUID open(UUID player, T value) {
        UUID token = UUID.randomUUID();
        sessions.put(player, new Entry<>(token, value));
        return token;
    }

    T get(UUID player) {
        Entry<T> entry = sessions.get(player);
        return entry == null ? null : entry.value();
    }

    T consume(UUID player, UUID token) {
        Entry<T> entry = sessions.get(player);
        if (entry == null || !entry.token().equals(token)) {
            return null;
        }
        sessions.remove(player);
        return entry.value();
    }

    T invalidate(UUID player) {
        Entry<T> entry = sessions.remove(player);
        return entry == null ? null : entry.value();
    }

    private record Entry<T>(UUID token, T value) {
    }
}
