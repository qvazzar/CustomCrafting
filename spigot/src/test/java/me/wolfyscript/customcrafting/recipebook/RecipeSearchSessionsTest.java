package me.wolfyscript.customcrafting.recipebook;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RecipeSearchSessionsTest {

    private final RecipeSearchSessions<String> sessions = new RecipeSearchSessions<>();
    private final UUID player = UUID.randomUUID();

    @Test
    void replyCanOnlyBeUsedOnceByItsPlayer() {
        UUID other = UUID.randomUUID();
        UUID entry = sessions.open(player, "search");
        sessions.open(other, "search");

        assertNull(sessions.consume(other, entry));
        assertEquals("search", sessions.consume(player, entry));
        assertNull(sessions.consume(player, entry));
        assertEquals("search", sessions.get(other));
    }

    @Test
    void openingTheSameScreenAgainInvalidatesThePreviousReply() {
        UUID first = sessions.open(player, "screen");
        UUID second = sessions.open(player, "screen");

        assertNull(sessions.consume(player, first));
        assertEquals("screen", sessions.consume(player, second));
    }

    @Test
    void invalidationRejectsLateResponsesAfterCloseReloadOrQuit() {
        UUID entry = sessions.open(player, "search");

        assertEquals("search", sessions.invalidate(player));
        assertNull(sessions.consume(player, entry));
        assertNull(sessions.get(player));
    }
}
