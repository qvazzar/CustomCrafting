package me.wolfyscript.customcrafting.registry;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.handlers.ResourceLoader;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.utilities.registry.Registries;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.UnsafeValues;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class RegistryRecipesTest {

    @Test
    void fullRefreshReplacesCachedRecipesAcrossRepeatedReloads() {
        CustomCrafting plugin = plugin();
        RegistryRecipes registry = registry(plugin);
        NamespacedKey key = new NamespacedKey("customcrafting", "tools/example");
        CustomRecipe<?> original = recipe(key);
        registry.registerNoUpdateSilent(key, original);
        assertCachedRecipe(registry, original);

        CustomRecipe<?> firstReload = recipe(key);
        applyLoadedRecipes(plugin, registry, Map.of(key, firstReload));
        assertSame(firstReload, registry.get(key));
        assertCachedRecipe(registry, firstReload);

        CustomRecipe<?> secondReload = recipe(key);
        applyLoadedRecipes(plugin, registry, Map.of(key, secondReload));
        assertSame(secondReload, registry.get(key));
        assertCachedRecipe(registry, secondReload);
    }

    @Test
    void fullRefreshRemovesDeletedRecipesAndRebuildsFolderNames() {
        CustomCrafting plugin = plugin();
        RegistryRecipes registry = registry(plugin);
        NamespacedKey key = new NamespacedKey("customcrafting", "tools/example");
        CustomRecipe<?> original = recipe(key);
        registry.registerNoUpdateSilent(key, original);
        assertCachedRecipe(registry, original);
        assertTrue(registry.folders("customcrafting").contains("tools"));

        applyLoadedRecipes(plugin, registry, Map.of());

        assertFalse(registry.has(key));
        assertTrue(registry.get("customcrafting").isEmpty());
        assertTrue(registry.getFromDir("customcrafting", "tools").isEmpty());
        assertFalse(registry.folders("customcrafting").contains("tools"));
    }

    private static void assertCachedRecipe(RegistryRecipes registry, CustomRecipe<?> expected) {
        assertEquals(List.of(expected), registry.get("customcrafting"));
        assertEquals(List.of(expected), registry.getFromDir("customcrafting", "tools"));
    }

    private static CustomRecipe<?> recipe(NamespacedKey key) {
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        when(recipe.getNamespacedKey()).thenReturn(key);
        return recipe;
    }

    private static void applyLoadedRecipes(CustomCrafting plugin, RegistryRecipes registry,
                                           Map<NamespacedKey, CustomRecipe<?>> recipes) {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<ResourceLoader> resourceLoader = mockStatic(ResourceLoader.class);
             MockedStatic<CustomCrafting> customCrafting = mockStatic(CustomCrafting.class)) {
            customCrafting.when(CustomCrafting::inst).thenReturn(plugin);
            resourceLoader.when(() -> ResourceLoader.validateRecipe(any())).thenReturn(Optional.empty());
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            registry.applyLoadedRecipes(recipes);
        }
    }

    private static CustomCrafting plugin() {
        UnsafeValues unsafeValues = mock(UnsafeValues.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafeValues);
            CustomCrafting plugin = mock(CustomCrafting.class, RETURNS_DEEP_STUBS);
            when(plugin.getName()).thenReturn("CustomCrafting");
            when(plugin.getLogger()).thenReturn(Logger.getLogger(RegistryRecipesTest.class.getName()));
            when(plugin.getDataFolder()).thenReturn(new File("build"));
            return plugin;
        }
    }

    private static RegistryRecipes registry(CustomCrafting plugin) {
        Registries registries;
        try (MockedStatic<NamespacedKey> names = mockStatic(NamespacedKey.class)) {
            names.when(() -> NamespacedKey.wolfyutilties("root")).thenReturn(new NamespacedKey("wolfyutilities", "root"));
            registries = mock(Registries.class);
        }
        try (MockedConstruction<BukkitRecipeSynchronizer> ignored = mockConstruction(BukkitRecipeSynchronizer.class)) {
            return new RegistryRecipes(plugin, registries);
        }
    }
}
