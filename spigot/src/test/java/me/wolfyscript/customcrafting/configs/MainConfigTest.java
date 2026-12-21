package me.wolfyscript.customcrafting.configs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MainConfigTest {

    @Test
    void normalizesLegacyEliteDefaultsAndKeepsCustomTitles() {
        assertEquals("<translate:recipe.type.elite_crafting.elite_crafting_shaped>",
                MainConfig.resolveRecipeBookTypeName("elite_crafting_shaped", "<translate:recipe.type.crafting.elite_crafting_shaped>"));
        assertEquals("<translate:recipe.type.elite_crafting.elite_crafting_shapeless>",
                MainConfig.resolveRecipeBookTypeName("elite_crafting_shapeless", "<translate:recipe.type.crafting.crafting_shaped>"));
        assertEquals("<translate:recipe.type.elite_crafting.elite_crafting_shapeless>",
                MainConfig.resolveRecipeBookTypeName("elite_crafting_shapeless", null));
        assertEquals("<gold>My title</gold>",
                MainConfig.resolveRecipeBookTypeName("elite_crafting_shaped", "<gold>My title</gold>"));
    }
}
