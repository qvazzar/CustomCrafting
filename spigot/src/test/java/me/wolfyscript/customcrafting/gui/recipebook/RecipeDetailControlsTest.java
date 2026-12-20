package me.wolfyscript.customcrafting.gui.recipebook;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecipeDetailControlsTest {

    @Test
    void standardBackButtonIsInSlot45() {
        assertEquals(45, RecipeDetailControls.STANDARD.back());
    }

    @Test
    void eliteControls_fullSixBySixGrid_preserveIngredientsAndResult() {
        Set<Integer> navigation = slots(RecipeDetailControls.ELITE);

        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 6; column++) {
                assertFalse(navigation.contains(row * 9 + column));
            }
        }
        assertFalse(navigation.contains(24)); // Workstation indicator
        assertFalse(navigation.contains(25)); // Result
    }

    @Test
    void cauldronControls_fluidAndSignalFire_preserveIndicators() {
        Set<Integer> navigation = slots(RecipeDetailControls.CAULDRON);

        for (int slot : Set.of(36, 37, 43, 44, 45, 46, 47, 53)) {
            assertFalse(navigation.contains(slot));
        }
    }

    @Test
    void ingredientControlsReserveSeparateSlotsOutsideRecipeItems() {
        for (int slot : Set.of(15, 35)) {
            assertTrue(RecipeDetailControls.allows(BookControl.AVAILABILITY, slot));
            assertFalse(RecipeDetailControls.allows(BookControl.AUTOFILL, slot));
        }
        for (int slot : Set.of(16, 17, 33, 34)) {
            assertTrue(RecipeDetailControls.allows(BookControl.AUTOFILL, slot));
            assertFalse(RecipeDetailControls.allows(BookControl.AVAILABILITY, slot));
        }
        for (int slot : Set.of(8, 24, 25, 26, 45, 53)) {
            assertFalse(RecipeDetailControls.allows(BookControl.AUTOFILL, slot));
            assertFalse(RecipeDetailControls.allows(BookControl.AVAILABILITY, slot));
        }
    }

    private Set<Integer> slots(RecipeDetailControls controls) {
        return Set.of(controls.back(), controls.home(), controls.previous(), controls.next());
    }
}
