package me.wolfyscript.customcrafting.recipebook;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecipeQueryTest {

    @Test
    void constructor_formatsTermsAndSplitsIngredientsOnCommas() {
        RecipeQuery query = new RecipeQuery(" <aqua>АлМаз</aqua> ", " §6Палка, , IRON_INGOT, палка ", " §lWeapons ");

        assertEquals("алмаз", query.result());
        assertEquals(List.of("палка", "iron_ingot"), query.ingredientTerms());
        assertEquals("weapons", query.category());
    }

    @Test
    void constructor_blankAndNullFields_areEmpty() {
        RecipeQuery query = new RecipeQuery(null, " , , ", " ");

        assertEquals("", query.result());
        assertEquals(List.of(), query.ingredientTerms());
        assertEquals("", query.category());
    }

    @Test
    void matchesCategory_displayedTranslationWithColors_matchesNameTitleAndId() {
        String id = "blacksmith";
        String name = "<gold>Кузнечное дело</gold>";
        String title = "§8§lСнаряжение кузнеца";

        assertTrue(new RecipeQuery("", "", "КУЗНЕЧНОЕ").matchesCategory(id, name, title));
        assertTrue(new RecipeQuery("", "", "снаряж").matchesCategory(id, name, title));
        assertTrue(new RecipeQuery("", "", "BLACKSMITH").matchesCategory(id, name, title));
        assertTrue(new RecipeQuery("", "", "").matchesCategory(id, name, title));
        assertFalse(new RecipeQuery("", "", "кулинария").matchesCategory(id, name, title));
    }

    @Test
    void matchesContent_resultAndEveryIngredientCanMatchDifferentAlternatives() {
        Predicate<String> result = term -> List.of("боевой топор", "охотничий топор").stream()
                .anyMatch(choice -> choice.contains(term));
        Predicate<String> ingredients = term -> List.of("дубовая доска", "берёзовая доска", "железный слиток").stream()
                .anyMatch(choice -> choice.contains(term));

        assertTrue(new RecipeQuery("БОЕВОЙ", "дубов, железн", "").matchesContent(result, ingredients));
        assertTrue(new RecipeQuery("охотничий", "берёзов, железн", "").matchesContent(result, ingredients));
        assertTrue(new RecipeQuery("топор", "дубов, берёзов, железн", "").matchesContent(result, ingredients));
        assertFalse(new RecipeQuery("лопата", "дубов, железн", "").matchesContent(result, ingredients));
        assertFalse(new RecipeQuery("топор", "дубов, медн", "").matchesContent(result, ingredients));
        assertTrue(new RecipeQuery("", "железн", "").matchesContent(result, ingredients));
        assertTrue(new RecipeQuery("топор", "", "").matchesContent(result, ingredients));
    }
}
