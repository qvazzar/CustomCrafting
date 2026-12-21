package me.wolfyscript.customcrafting.recipebook;

import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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

    @Test
    void textInput_usesConsistentWidthAndEmptyInitialValueForAllFields() {
        for (String key : new String[]{"result", "ingredients", "category"}) {
            Component label = Component.text(key);
            TextDialogInput.Builder builder = mock(TextDialogInput.Builder.class, RETURNS_SELF);
            TextDialogInput input = mock(TextDialogInput.class);
            when(builder.build()).thenReturn(input);
            try (MockedStatic<DialogInput> dialog = mockStatic(DialogInput.class)) {
                dialog.when(() -> DialogInput.text(key, label)).thenReturn(builder);

                assertSame(input, RecipeSearchDialog.textInput(key, label, 64));
                verify(builder).width(RecipeSearchDialog.INPUT_WIDTH);
                verify(builder).initial("");
                verify(builder).maxLength(64);
            }
        }
    }
}
