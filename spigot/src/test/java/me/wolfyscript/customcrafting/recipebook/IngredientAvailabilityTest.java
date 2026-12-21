package me.wolfyscript.customcrafting.recipebook;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.recipes.AbstractRecipeShaped;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IngredientAvailabilityTest {

    private final Player player = mock();

    @Test
    void returnsOldGridToStorageAndReusesItWithoutTouchingTheInputs() {
        ItemStack existing = stack("custom", 14, 16, true);
        ItemStack old = stack("custom", 5, 16, true);
        ItemStack[] storage = {existing, null};
        ItemStack[] matrix = {old, null, null, null};
        CraftingRecipe<?, ?> recipe = mock();
        StackIdentifier custom = mock();
        when(custom.matchesIgnoreCount(any(), eq(true))).thenReturn(true);
        Ingredient customIngredient = ingredient(reference(custom, "custom", 2));
        when(recipe.getIngredients()).thenReturn(List.of(customIngredient));

        IngredientAvailability.Transfer single = new IngredientAvailability(player, recipe, true)
                .transfer(recipe, storage, matrix, 2, 64, false);
        IngredientAvailability.Transfer maximum = new IngredientAvailability(player, recipe, true)
                .transfer(recipe, storage, matrix, 2, 64, true);

        assertNull(single.failure());
        assertNull(maximum.failure());
        assertEquals(1, single.copies());
        assertEquals(8, maximum.copies());
        assertEquals(2, single.matrix()[0].getAmount());
        assertEquals(16, maximum.matrix()[0].getAmount());
        assertEquals(19, single.storage()[0].getAmount() + single.storage()[1].getAmount() + single.matrix()[0].getAmount());
        assertEquals(19, maximum.storage()[1].getAmount() + maximum.matrix()[0].getAmount());
        assertTrue(maximum.matrix()[0].isSimilar(old));
        assertTrue(maximum.storage()[1].isSimilar(old));
        assertSame(existing, storage[0]);
        assertSame(old, matrix[0]);
        assertNotSame(old, maximum.matrix()[0]);
        assertEquals(14, existing.getAmount());
        assertEquals(5, old.getAmount());
    }

    @Test
    void fullStorageRefusesTransferEvenIfGridItemsCouldBeUsed() {
        ItemStack full = stack("iron", 64, 64, false);
        ItemStack old = stack("gold", 1, 64, false);
        CraftingRecipe<?, ?> recipe = mock();
        ItemStack[] storage = {full};
        ItemStack[] matrix = {old, null, null, null};

        IngredientAvailability.Transfer result = new IngredientAvailability(player, recipe, true)
                .transfer(recipe, storage, matrix, 2, 64, false);

        assertEquals(IngredientAvailability.Failure.SPACE, result.failure());
        assertSame(full, storage[0]);
        assertSame(old, matrix[0]);
    }

    @Test
    void doesNotMixDistinctMetadataIntoOnePositionAndProtectsNamedItems() {
        ItemStack first = stack("iron:first", 1, 64, true);
        ItemStack second = stack("iron:second", 1, 64, true);
        CraftingRecipe<?, ?> recipe = mock();
        StackIdentifier generic = mock();
        Ingredient genericIngredient = ingredient(reference(generic, "iron", 2));
        when(recipe.getIngredients()).thenReturn(List.of(genericIngredient));
        IngredientAvailability availability = new IngredientAvailability(player, recipe, true);

        assertEquals(IngredientAvailability.Failure.MISSING,
                availability.transfer(recipe, new ItemStack[]{first, second}, new ItemStack[4], 2, 64, false).failure());
        assertEquals(IngredientAvailability.Failure.PROTECTED,
                availability.transfer(recipe, new ItemStack[]{first, first}, new ItemStack[4], 2, 64, false).failure());
    }

    @Test
    void shapedLayoutKeepsOffsetsAndShapelessLeavesOptionalSlotsOut() {
        ItemStack iron = stack("iron", 3, 64, false);
        StackReference reference = reference(mock(StackIdentifier.class), "iron", 1);
        Ingredient required = ingredient(reference);
        Ingredient empty = mock();
        when(empty.isEmpty()).thenReturn(true);
        AbstractRecipeShaped<?, ?> shaped = mock();
        AbstractRecipeShaped<?, ?>.Shape shape = mock();
        when(shape.getWidth()).thenReturn(2);
        org.mockito.Mockito.doReturn(shape).when(shaped).getInternalShape();
        when(shaped.getIngredients()).thenReturn(List.of(empty, empty, empty, required));

        IngredientAvailability.Transfer matrix = new IngredientAvailability(player, shaped, true)
                .transfer(shaped, new ItemStack[]{iron}, new ItemStack[9], 3, 64, false);

        assertNull(matrix.failure());
        assertNull(matrix.matrix()[0]);
        assertEquals(1, matrix.matrix()[4].getAmount());

        CraftingRecipe<?, ?> shapeless = mock();
        Ingredient optional = ingredient(reference);
        when(optional.isAllowEmpty()).thenReturn(true);
        when(shapeless.getIngredients()).thenReturn(List.of(optional, required));
        IngredientAvailability availability = new IngredientAvailability(player, shapeless, true);
        IngredientAvailability.Transfer compact = availability.transfer(shapeless, new ItemStack[]{iron}, new ItemStack[4], 2, 64, false);

        assertEquals(1, compact.matrix()[0].getAmount());
        assertNull(compact.matrix()[1]);
        assertEquals(IngredientAvailability.Status.OPTIONAL, availability.summarize(shapeless, new ItemStack[]{iron}).slots().get(0));
    }

    @Test
    void shortagesSumRepeatedIngredientsAndRecalculateAfterPickingUpItems() {
        CraftingRecipe<?, ?> recipe = mock();
        ItemStack diamonds = stack("diamond", 2, 64, false);
        ItemStack iron = stack("iron", 1, 64, false);
        StackReference diamond = reference(mock(StackIdentifier.class), "diamond", 3);
        StackReference ingot = reference(mock(StackIdentifier.class), "iron", 2);
        when(diamond.referencedStack()).thenReturn(diamonds);
        when(ingot.referencedStack()).thenReturn(iron);
        Ingredient repeated = ingredient(diamond);
        Ingredient other = ingredient(ingot);
        when(recipe.getIngredients()).thenReturn(List.of(repeated, repeated, other));
        IngredientAvailability availability = new IngredientAvailability(player, recipe, true);

        assertEquals(List.of(new IngredientAvailability.IngredientCount(diamonds, 6, 1),
                        new IngredientAvailability.IngredientCount(iron, 2, 0)),
                availability.ingredientCounts(recipe, new ItemStack[]{diamonds.asQuantity(5), iron.asQuantity(2)}));
        assertEquals(List.of(new IngredientAvailability.MissingIngredient(diamonds, 4),
                        new IngredientAvailability.MissingIngredient(iron, 1)),
                availability.shortages(recipe, new ItemStack[]{diamonds, iron}));
        assertEquals(List.of(),
                availability.shortages(recipe, new ItemStack[]{diamonds, diamonds.asQuantity(4), iron.asQuantity(2)}));
        assertEquals(2, diamonds.getAmount());
        assertEquals(1, iron.getAmount());
    }

    @Test
    void shortagesUseRemainingAlternativesAndSkipOptionalAndProtectedItems() {
        CraftingRecipe<?, ?> recipe = mock();
        ItemStack diamond = stack("diamond", 2, 64, false);
        ItemStack emerald = stack("emerald", 3, 64, false);
        ItemStack protectedEmerald = stack("emerald:named", 10, 64, true);
        StackReference diamondChoice = reference(mock(), "diamond", 2);
        StackReference emeraldChoice = reference(mock(), "emerald", 4);
        when(diamondChoice.referencedStack()).thenReturn(diamond);
        when(emeraldChoice.referencedStack()).thenReturn(emerald);
        Ingredient choice = ingredient(diamondChoice);
        when(choice.choices()).thenReturn(List.of(diamondChoice, emeraldChoice));
        Ingredient optional = ingredient(diamondChoice);
        when(optional.isAllowEmpty()).thenReturn(true);
        Ingredient onlyDiamond = ingredient(diamondChoice);
        when(recipe.getIngredients()).thenReturn(List.of(choice, onlyDiamond, optional));
        IngredientAvailability availability = new IngredientAvailability(player, recipe, true);

        assertEquals(List.of(new IngredientAvailability.MissingIngredient(emerald, 1)),
                availability.shortages(recipe, new ItemStack[]{diamond, emerald, protectedEmerald}));
    }

    @Test
    void ingredientButtonsExcludeTheResult() {
        CraftingRecipe<?, ?> recipe = mock();
        Ingredient diamond = ingredient(reference(mock(), "diamond", 1));
        when(recipe.getIngredients()).thenReturn(List.of(diamond));

        assertTrue(IngredientAvailability.isIngredientButton(recipe, 0));
        assertFalse(IngredientAvailability.isIngredientButton(recipe, 1));
    }

    private static Ingredient ingredient(StackReference reference) {
        Ingredient ingredient = mock();
        when(ingredient.choices()).thenReturn(List.of(reference));
        return ingredient;
    }

    private static StackReference reference(StackIdentifier identifier, String material, int amount) {
        when(identifier.permission()).thenReturn(Optional.empty());
        StackReference reference = mock();
        when(reference.identifier()).thenReturn(Optional.of(identifier));
        when(reference.amount()).thenReturn(amount);
        when(reference.matches(any(), anyBoolean(), eq(true))).thenAnswer(call -> call.getArgument(0, ItemStack.class).toString().startsWith(material));
        return reference;
    }

    private static ItemStack stack(String name, int amount, int limit, boolean special) {
        ItemStack item = mock();
        when(item.toString()).thenReturn(name);
        when(item.getAmount()).thenReturn(amount);
        when(item.getMaxStackSize()).thenReturn(limit);
        when(item.hasItemMeta()).thenReturn(special);
        when(item.isSimilar(any())).thenAnswer(call -> name.equals(call.getArgument(0).toString()));
        when(item.clone()).thenAnswer(call -> stack(name, amount, limit, special));
        when(item.asQuantity(anyInt())).thenAnswer(call -> stack(name, call.getArgument(0), limit, special));
        return item;
    }
}
