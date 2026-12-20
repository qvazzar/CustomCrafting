package me.wolfyscript.customcrafting.recipebook;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeBookIndexTest {

    @Test
    void hasRecipeAccess_hiddenDisabledOrPermissionRevoked_hidesRecipe() {
        Player player = mock(Player.class);
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        when(recipe.checkCondition(eq("permission"), any(Conditions.Data.class))).thenReturn(true);
        assertTrue(RecipeBookIndex.hasRecipeAccess(player, recipe));

        when(recipe.isHidden()).thenReturn(true);
        assertFalse(RecipeBookIndex.hasRecipeAccess(player, recipe));
        when(recipe.isHidden()).thenReturn(false);
        when(recipe.isDisabled()).thenReturn(true);
        assertFalse(RecipeBookIndex.hasRecipeAccess(player, recipe));

        when(recipe.isDisabled()).thenReturn(false);
        when(recipe.checkCondition(eq("permission"), any(Conditions.Data.class))).thenReturn(false);
        assertFalse(RecipeBookIndex.hasRecipeAccess(player, recipe));
    }

    @Test
    void fitsShape_keepShapeRequiresExactSizeAndOtherShapesCanFitInsideGrid() {
        assertTrue(RecipeBookIndex.fitsShape(6, 2, 4, false));
        assertFalse(RecipeBookIndex.fitsShape(3, 2, 4, false));
        assertFalse(RecipeBookIndex.fitsShape(6, 2, 4, true));
        assertTrue(RecipeBookIndex.fitsShape(6, 6, 6, true));
    }

    @Test
    void choices_multipleInputs_includeEveryAlternativeAndSkipAbsentInputs() {
        StackReference firstBase = mock(StackReference.class);
        StackReference secondBase = mock(StackReference.class);
        StackReference addition = mock(StackReference.class);
        Ingredient left = ingredient(firstBase, secondBase);
        Ingredient right = ingredient(addition);

        assertEquals(List.of(firstBase, secondBase, addition), RecipeBookIndex.choices(Stream.of(left, null, right)).toList());
    }

    @Test
    void recipes_reverseIndexKeepsDynamicCandidatesAndFiltersVanillaMaterials() {
        CustomRecipe<?> ironRecipe = mock(CustomRecipe.class);
        CustomRecipe<?> coalRecipe = mock(CustomRecipe.class);
        CustomRecipe<?> dynamicRecipe = mock(CustomRecipe.class);
        RecipeBookIndex.ItemCandidates candidates = new RecipeBookIndex.ItemCandidates();
        candidates.addMaterial(Material.IRON_INGOT, ironRecipe);
        candidates.addMaterial(Material.COAL, coalRecipe);
        candidates.addMaterial(Material.IRON_INGOT, dynamicRecipe);
        candidates.addDynamic(dynamicRecipe);
        assertEquals(Set.of(ironRecipe, dynamicRecipe), candidates.recipes(Material.IRON_INGOT).collect(Collectors.toSet()));
        assertEquals(Set.of(coalRecipe, dynamicRecipe), candidates.recipes(Material.COAL).collect(Collectors.toSet()));
        assertEquals(List.of(dynamicRecipe), candidates.recipes(Material.GOLD_INGOT).toList());

        candidates.clear();
        assertEquals(List.of(), candidates.recipes(Material.IRON_INGOT).toList());
    }

    @Test
    void hasVisibleOutput_allOutputsRestricted_hidesRecipeUntilPermissionGranted() {
        Player player = mock(Player.class);
        StackReference result = mock(StackReference.class);
        StackIdentifier identifier = mock(StackIdentifier.class);
        when(result.identifier()).thenReturn(Optional.of(identifier));
        when(identifier.permission()).thenReturn(Optional.of("recipebook.test"));
        RecipeBookIndex.RecipeItems items = new RecipeBookIndex.RecipeItems(List.of(), List.of(result), false, false);

        assertFalse(items.hasVisibleOutput(player));
        when(player.hasPermission("recipebook.test")).thenReturn(true);
        assertTrue(items.hasVisibleOutput(player));
    }

    @Test
    void matches_cooking_respectsReferencePermissionsAndSeparatesInputFromOutput() {
        ItemStack fuel = stack(Material.COAL);
        ItemStack sourceItem = stack(Material.RAW_IRON);
        ItemStack resultItem = stack(Material.IRON_INGOT);
        Player player = mock(Player.class);
        StackReference source = mock(StackReference.class);
        StackReference output = mock(StackReference.class);
        StackIdentifier identifier = mock(StackIdentifier.class);
        when(source.identifier()).thenReturn(Optional.of(identifier));
        when(identifier.permission()).thenReturn(Optional.of("recipebook.test"));
        StackIdentifier outputIdentifier = mock(StackIdentifier.class);
        when(output.identifier()).thenReturn(Optional.of(outputIdentifier));
        when(source.matches(sourceItem, false, true)).thenReturn(true);
        when(output.matches(resultItem, true, true)).thenReturn(true);

        RecipeBookIndex.RecipeItems items = new RecipeBookIndex.RecipeItems(List.of(source), List.of(output), false, false);

        assertFalse(items.matches(player, sourceItem, true, false));
        when(player.hasPermission("recipebook.test")).thenReturn(true);
        assertTrue(items.matches(player, sourceItem, true, false));
        assertFalse(items.matches(player, sourceItem, false, false));
        assertFalse(items.matches(player, resultItem, true, false));
        assertTrue(items.matches(player, resultItem, false, false));
        assertFalse(items.matches(player, fuel, true, false));
        verify(source).matches(sourceItem, false, true);
    }

    @Test
    void matches_implicitPotionBases_includePotionVariants() {
        RecipeBookIndex.RecipeItems items = new RecipeBookIndex.RecipeItems(List.of(), List.of(), true, false);
        Player player = mock(Player.class);
        ItemStack splash = stack(Material.SPLASH_POTION);
        assertTrue(items.matches(player, stack(Material.POTION), true, true));
        assertTrue(items.matches(player, splash, true, true));
        assertTrue(items.matches(player, stack(Material.LINGERING_POTION), true, true));
        assertFalse(items.matches(player, splash, false, true));
        assertFalse(items.matches(player, stack(Material.BLAZE_POWDER), true, true));
    }

    private static Ingredient ingredient(StackReference... choices) {
        Ingredient ingredient = mock(Ingredient.class);
        when(ingredient.choicesStream()).thenAnswer(invocation -> Stream.of(choices));
        return ingredient;
    }

    private static ItemStack stack(Material material) {
        ItemStack item = mock(ItemStack.class);
        when(item.getType()).thenReturn(material);
        return item;
    }
}
