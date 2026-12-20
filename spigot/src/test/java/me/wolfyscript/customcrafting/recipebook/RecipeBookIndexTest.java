package me.wolfyscript.customcrafting.recipebook;

import com.wolfyscript.utilities.bukkit.world.items.reference.BukkitStackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.handlers.ConfigHandler;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.registry.CCRegistries;
import me.wolfyscript.customcrafting.registry.RegistryRecipes;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import me.wolfyscript.utilities.util.NamespacedKey;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.UnsafeValues;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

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
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeBookIndexTest {

    @Test
    void resultSearchUsesVisibleCustomNameAndBothVanillaLocales() {
        CustomCrafting plugin;
        UnsafeValues unsafe = mock();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            plugin = mock();
        }
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(config);
        RecipeBookIndex index = new RecipeBookIndex(plugin);
        Player player = mock();
        ItemStack custom = stack(Material.DIAMOND);
        ItemMeta meta = mock();
        when(custom.getItemMeta()).thenReturn(meta);
        when(meta.displayName()).thenReturn(Component.text("Steel Ingot"));
        when(meta.itemName()).thenReturn(Component.text("Hidden Base Name"));
        StackReference named = bukkitReference(custom);
        when(named.referencedStack()).thenReturn(custom);
        RecipeBookIndex.RecipeItems customOutput = new RecipeBookIndex.RecipeItems(List.of(), List.of(named), false, false);
        assertTrue(index.matchesResultName(customOutput, player, "steel ingot"));
        assertFalse(index.matchesResultName(customOutput, player, "hidden base"));
        assertFalse(index.matchesResultName(customOutput, player, "diamond"));
        assertFalse(index.matchesResultName(customOutput, player, "minecraft:diamond"));

        ItemStack vanilla = stack(Material.DIAMOND);
        StackReference plain = bukkitReference(vanilla);
        when(plain.referencedStack()).thenReturn(vanilla);
        RecipeBookIndex.RecipeItems vanillaOutput = new RecipeBookIndex.RecipeItems(List.of(), List.of(plain), false, false);
        assertTrue(index.matchesResultName(vanillaOutput, player, "diamond"));
        assertTrue(index.matchesResultName(vanillaOutput, player, "алмаз"));
        assertFalse(index.matchesResultName(vanillaOutput, player, "minecraft:diamond"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void searchesRegisteredCustomRecipeForVanillaNetheriteNamesAndConfiguredAlias(boolean wrappedTranslation) {
        CustomCrafting plugin;
        UnsafeValues unsafe = mock();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            plugin = mock();
        }
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        ConfigurationSection aliases = mock();
        when(plugin.getConfigHandler()).thenReturn(config);
        when(config.getConfig().getConfigurationSection("recipe_book.synonyms")).thenReturn(aliases);
        when(aliases.getKeys(false)).thenReturn(Set.of("NETHERITE_INGOT"));
        when(aliases.getStringList("NETHERITE_INGOT")).thenReturn(List.of("Древний сплав"));
        CCRegistries registries = mock();
        RegistryRecipes registry = mock();
        when(plugin.getRegistries()).thenReturn(registries);
        when(registries.getRecipes()).thenReturn(registry);

        ItemStack gold = stack(Material.GOLD_INGOT);
        ItemStack scrap = stack(Material.NETHERITE_SCRAP);
        Ingredient goldInput = ingredient(bukkitReference(gold));
        Ingredient scrapInput = ingredient(bukkitReference(scrap));
        ItemStack vanilla = stack(Material.NETHERITE_INGOT);
        ItemMeta vanillaMeta = mock();
        when(vanilla.getItemMeta()).thenReturn(vanillaMeta);
        if (wrappedTranslation) {
            when(vanillaMeta.displayName()).thenReturn(Component.text(" ").append(Component.empty()));
            when(vanillaMeta.itemName()).thenReturn(Component.text().append(Component.translatable("item.minecraft.netherite_ingot"))
                    .color(net.kyori.adventure.text.format.NamedTextColor.GOLD).build());
            when(vanilla.translationKey()).thenReturn("item.minecraft.netherite_ingot");
        }
        ItemStack named = stack(Material.NETHERITE_INGOT);
        ItemMeta namedMeta = mock();
        when(named.getItemMeta()).thenReturn(namedMeta);
        when(namedMeta.displayName()).thenReturn(Component.text("Звёздный сплав"));
        CraftingRecipe<?, ?> plainRecipe = registeredRecipe(registry, "test:custom_netherite", vanilla, goldInput, scrapInput);
        CraftingRecipe<?, ?> namedRecipe = registeredRecipe(registry, "test:custom_star_alloy", named, goldInput, scrapInput);
        when(registry.getAvailable()).thenReturn(List.of(plainRecipe, namedRecipe));

        RecipeBookIndex index = new RecipeBookIndex(plugin);
        Player player = mock();
        for (String query : List.of("Незеритовый слиток", "незерит", "Netherite Ingot", "древний сплав")) {
            assertEquals(List.of(plainRecipe), index.search(player, new RecipeQuery(query, "", ""), null, null, null), query);
        }
        assertEquals(List.of(namedRecipe), index.search(player, new RecipeQuery("звёздный", "", ""), null, null, null));
        for (String id : List.of("test:custom_netherite", "minecraft:netherite_ingot", "netherite_ingot")) {
            assertEquals(List.of(), index.search(player, new RecipeQuery(id, "", ""), null, null, null), id);
        }
    }

    private static CraftingRecipe<?, ?> registeredRecipe(RegistryRecipes registry, String key, ItemStack result, Ingredient... inputs) {
        CraftingRecipe<?, ?> recipe = mock();
        StackReference output = bukkitReference(result);
        when(output.referencedStack()).thenReturn(result);
        String[] parts = key.split(":");
        NamespacedKey recipeKey = new NamespacedKey(parts[0], parts[1]);
        when(recipe.getNamespacedKey()).thenReturn(recipeKey);
        when(recipe.getIngredients()).thenReturn(List.of(inputs));
        when(recipe.recipeBookStacks()).thenReturn(List.of(output));
        when(recipe.checkCondition(eq("permission"), any(Conditions.Data.class))).thenReturn(true);
        doReturn(recipe).when(registry).get(recipeKey);
        return recipe;
    }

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

    @Test
    void matches_customHeadDoesNotMatchBareMaterialWhenRecipeAllowsVanillaInputs() {
        Player player = mock(Player.class);
        ItemStack plainHead = stack(Material.PLAYER_HEAD);
        ItemStack customHead = stack(Material.PLAYER_HEAD);
        when(customHead.hasItemMeta()).thenReturn(true);
        StackReference material = bukkitReference(plainHead);
        StackReference custom = bukkitReference(customHead);
        when(material.matches(plainHead, false, true)).thenReturn(true);
        when(material.matches(customHead, false, true)).thenReturn(true);
        when(material.matches(customHead, true, true)).thenReturn(true);
        when(custom.matches(customHead, true, true)).thenReturn(true);
        RecipeBookIndex.RecipeItems vanilla = new RecipeBookIndex.RecipeItems(List.of(material), List.of(material), false, false);
        RecipeBookIndex.RecipeItems customRecipe = new RecipeBookIndex.RecipeItems(List.of(custom), List.of(custom), false, false);

        assertTrue(vanilla.matches(player, plainHead, true, false));
        assertFalse(vanilla.matches(player, customHead, true, false));
        assertFalse(vanilla.matches(player, customHead, false, false));
        assertTrue(customRecipe.matches(player, customHead, true, false));
        assertTrue(customRecipe.matches(player, customHead, false, false));
        verify(material, never()).matches(customHead, false, true);
        verify(material, never()).matches(customHead, true, true);
    }

    @Test
    void matches_implicitPotionAllowsBasePotionMetadataButRejectsPdc() {
        RecipeBookIndex.RecipeItems items = new RecipeBookIndex.RecipeItems(List.of(), List.of(), true, true);
        Player player = mock(Player.class);
        ItemStack potion = stack(Material.POTION);
        PotionMeta meta = mock(PotionMeta.class);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class);
        ItemStack copy = stack(Material.POTION);
        when(potion.hasItemMeta()).thenReturn(true);
        when(potion.getItemMeta()).thenReturn(meta);
        when(potion.clone()).thenReturn(copy);
        when(meta.getPersistentDataContainer()).thenReturn(pdc);
        when(copy.setItemMeta(meta)).thenReturn(true);

        when(pdc.isEmpty()).thenReturn(true);
        assertTrue(items.matches(player, potion, true, true));
        assertTrue(items.matches(player, potion, false, true));

        when(pdc.isEmpty()).thenReturn(false);
        assertFalse(items.matches(player, potion, true, false));
        assertFalse(items.matches(player, potion, false, false));
    }

    private static StackReference bukkitReference(ItemStack stack) {
        StackReference reference = mock(StackReference.class);
        BukkitStackIdentifier identifier;
        NamespacedKey key = new NamespacedKey("wolfyutilities", "bukkit");
        try (MockedStatic<NamespacedKey> names = mockStatic(NamespacedKey.class)) {
            names.when(() -> NamespacedKey.wolfyutilties("bukkit")).thenReturn(key);
            identifier = new BukkitStackIdentifier(stack);
        }
        when(reference.identifier()).thenReturn(Optional.of(identifier));
        return reference;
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
