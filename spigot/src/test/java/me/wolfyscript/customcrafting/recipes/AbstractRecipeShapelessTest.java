package me.wolfyscript.customcrafting.recipes;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.recipes.data.CraftingData;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import me.wolfyscript.customcrafting.utils.CraftManager;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

class AbstractRecipeShapelessTest {

    @ParameterizedTest
    @ValueSource(ints = {33, 34, 35, 36})
    void backtracksFromIngredientZeroToIngredientThirtyTwo(int size) throws ReflectiveOperationException {
        AbstractRecipeShapeless<?, ?> recipe = mock(AbstractRecipeShapeless.class, CALLS_REAL_METHODS);
        doReturn(false).when(recipe).isDisabled();
        Field maxGridDimension = CraftingRecipe.class.getDeclaredField("maxGridDimension");
        maxGridDimension.setAccessible(true);
        maxGridDimension.setInt(recipe, 6);
        ItemStack[] matrix = new ItemStack[size];
        for (int i = 0; i < size; i++) {
            matrix[i] = mock(ItemStack.class);
        }

        StackReference reference = mock();
        List<Ingredient> ingredients = new ArrayList<>();
        ingredients.add(ingredient(reference, matrix[0], matrix[1]));
        StackReference alternative = mock();
        for (int i = 1; i < size; i++) {
            Ingredient ingredient = ingredient(reference, i == 32 ? matrix[0] : matrix[i < 32 ? i + 1 : i]);
            if (i == 32) when(ingredient.choices()).thenReturn(List.of(reference, alternative));
            ingredients.add(ingredient);
        }
        recipe.setIngredients(ingredients);
        CraftManager.MatrixData data = mock();
        when(data.getItems()).thenReturn(matrix);
        when(data.getGridSize()).thenReturn(6);
        when(data.getWidth()).thenReturn(6);
        when(data.getStrippedSize()).thenReturn((long) size);

        try (MockedConstruction<ItemStack> copies = mockConstruction(ItemStack.class)) {
            Optional<CraftingData> matched = recipe.checkFor(data);

            assertTrue(matched.isPresent());
            assertEquals(size, matched.orElseThrow().getNonNullIngredients().count());
            assertEquals(0, matched.orElseThrow().bySlot(32).orElseThrow().matrixSlot());
            assertEquals(1, matched.orElseThrow().bySlot(0).orElseThrow().matrixSlot());
        }
    }

    private static Ingredient ingredient(StackReference reference, ItemStack... accepted) {
        Ingredient ingredient = mock();
        when(ingredient.choices()).thenReturn(List.of(reference));
        for (ItemStack item : accepted) {
            when(ingredient.checkChoices(item, false)).thenReturn(Optional.of(reference));
        }
        return ingredient;
    }
}
