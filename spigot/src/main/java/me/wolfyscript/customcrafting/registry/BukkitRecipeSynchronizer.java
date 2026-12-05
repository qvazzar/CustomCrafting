/*
 *       ____ _  _ ____ ___ ____ _  _ ____ ____ ____ ____ ___ _ _  _ ____
 *       |    |  | [__   |  |  | |\/| |    |__/ |__| |___  |  | |\ | | __
 *       |___ |__| ___]  |  |__| |  | |___ |  \ |  | |     |  | | \| |__]
 *
 *       CustomCrafting Recipe creation and management tool for Minecraft
 *                      Copyright (C) 2021  WolfyScript
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.wolfyscript.customcrafting.registry;

import com.google.common.base.Preconditions;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.ICustomVanillaRecipe;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.CraftingRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.SmithingRecipe;
import org.bukkit.inventory.SmithingTransformRecipe;
import org.bukkit.inventory.StonecuttingRecipe;
import org.bukkit.inventory.recipe.CookingBookCategory;
import org.bukkit.inventory.recipe.CraftingBookCategory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps the Bukkit recipes of CustomCrafting in sync with the custom recipes.
 * <p>
 * Every call to {@code Bukkit.addRecipe}/{@code Bukkit.removeRecipe} makes the server reload the
 * resources of all online players. This class therefore stores a signature of everything that is
 * registered in Bukkit and only touches Bukkit when the signature of a recipe actually changed.
 * <p>
 * All methods must be called on the primary thread.
 */
public final class BukkitRecipeSynchronizer {

    private final CustomCrafting customCrafting;
    private final Map<NamespacedKey, List<BukkitRecipeSignature>> registeredRecipes = new HashMap<>();
    private final Set<Class<?>> warnedUnknownTypes = new HashSet<>();

    BukkitRecipeSynchronizer(CustomCrafting customCrafting) {
        this.customCrafting = customCrafting;
    }

    /**
     * Synchronizes the Bukkit recipes with the passed recipes.
     * Recipes that are not an {@link ICustomVanillaRecipe}, disabled, or unavailable are removed from Bukkit.
     * This treats the passed recipes as the full target state, so recipes that are not part of it are removed as well.
     *
     * @param recipes All recipes that should be registered in Bukkit.
     * @return The result of the synchronization.
     */
    public SyncResult sync(Collection<CustomRecipe<?>> recipes) {
        checkPrimaryThread();
        long start = System.nanoTime();
        Map<NamespacedKey, BuiltRecipe> target = new LinkedHashMap<>();
        for (CustomRecipe<?> recipe : recipes) {
            if (!(recipe instanceof ICustomVanillaRecipe<?> vanilla) || recipe.isDisabled()) {
                continue;
            }
            BuiltRecipe builtRecipe = build(recipe.getNamespacedKey(), vanilla);
            if (builtRecipe != null) {
                target.put(recipe.getNamespacedKey(), builtRecipe);
            }
        }

        int added = 0;
        int removed = 0;
        int changed = 0;
        int unchanged = 0;

        List<NamespacedKey> toRemove = registeredRecipes.keySet().stream().filter(key -> !target.containsKey(key)).toList();
        for (NamespacedKey key : toRemove) {
            unregister(key);
            removed++;
        }

        for (Map.Entry<NamespacedKey, BuiltRecipe> entry : target.entrySet()) {
            NamespacedKey key = entry.getKey();
            BuiltRecipe builtRecipe = entry.getValue();
            List<BukkitRecipeSignature> current = registeredRecipes.get(key);
            if (current == null) {
                register(key, builtRecipe);
                added++;
            } else if (current.equals(builtRecipe.signatures())) {
                unchanged++;
            } else {
                unregister(key);
                register(key, builtRecipe);
                changed++;
            }
        }

        long time = (System.nanoTime() - start) / 1_000_000;
        customCrafting.getLogger().info(String.format("Synced bukkit recipes: +%d -%d ~%d =%d in %d ms", added, removed, changed, unchanged, time));
        return new SyncResult(added, removed, changed, unchanged, time);
    }

    /**
     * Synchronizes the Bukkit recipes of the passed recipe only.
     * All other recipes that are registered in Bukkit are left untouched.
     *
     * @param recipe The recipe to synchronize.
     */
    public void sync(CustomRecipe<?> recipe) {
        checkPrimaryThread();
        NamespacedKey key = recipe.getNamespacedKey();
        if (!(recipe instanceof ICustomVanillaRecipe<?> vanilla) || recipe.isDisabled()) {
            if (registeredRecipes.containsKey(key)) {
                unregister(key);
            }
            return;
        }
        BuiltRecipe builtRecipe = build(key, vanilla);
        if (builtRecipe == null) {
            if (registeredRecipes.containsKey(key)) {
                unregister(key);
            }
            return;
        }
        List<BukkitRecipeSignature> current = registeredRecipes.get(key);
        if (current == null) {
            register(key, builtRecipe);
        } else if (!current.equals(builtRecipe.signatures())) {
            unregister(key);
            register(key, builtRecipe);
        }
    }

    /**
     * Removes the Bukkit recipes of the specified recipe, if they were registered by this synchronizer.
     * Recipes that are not tracked (e.g. left behind by an older version) are removed by their
     * placeholder and display keys.
     *
     * @param key The key of the recipe.
     */
    public void remove(NamespacedKey key) {
        checkPrimaryThread();
        unregister(key);
    }

    private void checkPrimaryThread() {
        Preconditions.checkState(Bukkit.isPrimaryThread(), "Bukkit recipes can only be synchronized on the primary thread!");
    }

    private BuiltRecipe build(NamespacedKey key, ICustomVanillaRecipe<?> vanilla) {
        try {
            List<Recipe> recipes = vanilla.createBukkitRecipes();
            List<BukkitRecipeSignature> signatures = new ArrayList<>(recipes.size());
            for (Recipe recipe : recipes) {
                BukkitRecipeSignature signature = signatureOf(recipe);
                if (signature != null) {
                    signatures.add(signature);
                }
            }
            if (signatures.isEmpty()) {
                return null;
            }
            return new BuiltRecipe(recipes, List.copyOf(signatures));
        } catch (Exception ex) {
            customCrafting.getLogger().warning(String.format("Failed to build bukkit recipes for '%s': %s", key, ex.getMessage()));
            return null;
        }
    }

    private void register(NamespacedKey key, BuiltRecipe builtRecipe) {
        for (Recipe recipe : builtRecipe.recipes()) {
            if (!(recipe instanceof Keyed keyed)) {
                continue;
            }
            try {
                // A recipe with the same key may have been left behind by older code.
                if (Bukkit.getRecipe(keyed.getKey()) != null) {
                    Bukkit.removeRecipe(keyed.getKey());
                }
                if (!Bukkit.addRecipe(recipe)) {
                    customCrafting.getLogger().warning(String.format("Didn't add recipe '%s' to Bukkit! Most likely already exists!", keyed.getKey()));
                }
            } catch (Exception ex) {
                customCrafting.getLogger().warning(String.format("Failed to add recipe '%s' to Bukkit: %s", keyed.getKey(), ex.getMessage()));
            }
        }
        registeredRecipes.put(key, builtRecipe.signatures());
    }

    private void unregister(NamespacedKey key) {
        List<BukkitRecipeSignature> signatures = registeredRecipes.remove(key);
        if (signatures != null) {
            signatures.forEach(signature -> Bukkit.removeRecipe(signature.key()));
        } else {
            // Not tracked by this synchronizer, e.g. registered by older code. Remove the known keys.
            Bukkit.removeRecipe(ICustomVanillaRecipe.toPlaceholder(key).bukkit());
            Bukkit.removeRecipe(ICustomVanillaRecipe.toDisplayKey(key).bukkit());
        }
    }

    private BukkitRecipeSignature signatureOf(Recipe recipe) {
        if (!(recipe instanceof Keyed keyed)) {
            customCrafting.getLogger().warning(String.format("Cannot synchronize bukkit recipe of type '%s': it is not keyed", recipe.getClass().getName()));
            return null;
        }
        org.bukkit.NamespacedKey key = keyed.getKey();
        if (recipe instanceof ShapedRecipe shapedRecipe) {
            Map<Character, ChoiceSignature> ingredients = new HashMap<>();
            shapedRecipe.getChoiceMap().forEach((character, choice) -> ingredients.put(character, ChoiceSignature.of(choice)));
            return new ShapedSignature(key, clone(shapedRecipe.getResult()), shapedRecipe.getGroup(), shapedRecipe.getCategory(),
                List.of(shapedRecipe.getShape()), ingredients);
        }
        if (recipe instanceof ShapelessRecipe shapelessRecipe) {
            List<ChoiceSignature> ingredients = shapelessRecipe.getChoiceList().stream().map(ChoiceSignature::of).toList();
            return new ShapelessSignature(key, clone(shapelessRecipe.getResult()), shapelessRecipe.getGroup(), shapelessRecipe.getCategory(), ingredients);
        }
        if (recipe instanceof CookingRecipe<?> cookingRecipe) {
            return new CookingSignature(recipe.getClass(), key, clone(cookingRecipe.getResult()), ChoiceSignature.of(cookingRecipe.getInputChoice()),
                cookingRecipe.getExperience(), cookingRecipe.getCookingTime(), cookingRecipe.getGroup(), cookingRecipe.getCategory());
        }
        if (recipe instanceof StonecuttingRecipe stonecuttingRecipe) {
            return new StonecuttingSignature(key, clone(stonecuttingRecipe.getResult()), ChoiceSignature.of(stonecuttingRecipe.getInputChoice()), stonecuttingRecipe.getGroup());
        }
        if (recipe instanceof SmithingTransformRecipe transformRecipe) {
            return new SmithingTransformSignature(key, clone(transformRecipe.getResult()), ChoiceSignature.of(transformRecipe.getTemplate()),
                ChoiceSignature.of(transformRecipe.getBase()), ChoiceSignature.of(transformRecipe.getAddition()));
        }
        if (recipe instanceof SmithingRecipe smithingRecipe) {
            return new SmithingSignature(key, clone(smithingRecipe.getResult()), ChoiceSignature.of(smithingRecipe.getBase()), ChoiceSignature.of(smithingRecipe.getAddition()));
        }
        if (warnedUnknownTypes.add(recipe.getClass())) {
            customCrafting.getLogger().warning(String.format("Unknown bukkit recipe type '%s'; tracking it by type, key, and result only", recipe.getClass().getName()));
        }
        return new UnknownSignature(recipe.getClass(), key, resultOf(recipe));
    }

    private static ItemStack resultOf(Recipe recipe) {
        if (recipe instanceof CraftingRecipe craftingRecipe) {
            return clone(craftingRecipe.getResult());
        }
        if (recipe instanceof CookingRecipe<?> cookingRecipe) {
            return clone(cookingRecipe.getResult());
        }
        if (recipe instanceof StonecuttingRecipe stonecuttingRecipe) {
            return clone(stonecuttingRecipe.getResult());
        }
        if (recipe instanceof SmithingRecipe smithingRecipe) {
            return clone(smithingRecipe.getResult());
        }
        return null;
    }

    private static ItemStack clone(ItemStack itemStack) {
        return itemStack != null ? itemStack.clone() : null;
    }

    /**
     * The number of Bukkit recipes that were added, removed, changed, or left unchanged during a synchronization.
     *
     * @param added     The number of added recipes.
     * @param removed   The number of removed recipes.
     * @param changed   The number of changed recipes.
     * @param unchanged The number of unchanged recipes.
     * @param timeMs    The duration of the synchronization in milliseconds.
     */
    public record SyncResult(int added, int removed, int changed, int unchanged, long timeMs) {
    }

    private record BuiltRecipe(List<Recipe> recipes, List<BukkitRecipeSignature> signatures) {
    }

    private sealed interface BukkitRecipeSignature permits ShapedSignature, ShapelessSignature, CookingSignature, StonecuttingSignature,
        SmithingSignature, SmithingTransformSignature, UnknownSignature {

        org.bukkit.NamespacedKey key();
    }

    private record ShapedSignature(org.bukkit.NamespacedKey key, ItemStack result, String group, CraftingBookCategory category,
                                   List<String> shape, Map<Character, ChoiceSignature> ingredients) implements BukkitRecipeSignature {
    }

    private record ShapelessSignature(org.bukkit.NamespacedKey key, ItemStack result, String group, CraftingBookCategory category,
                                      List<ChoiceSignature> ingredients) implements BukkitRecipeSignature {
    }

    private record CookingSignature(Class<? extends Recipe> type, org.bukkit.NamespacedKey key, ItemStack result, ChoiceSignature input,
                                    float experience, int cookingTime, String group, CookingBookCategory category) implements BukkitRecipeSignature {
    }

    private record StonecuttingSignature(org.bukkit.NamespacedKey key, ItemStack result, ChoiceSignature input,
                                         String group) implements BukkitRecipeSignature {
    }

    private record SmithingSignature(org.bukkit.NamespacedKey key, ItemStack result, ChoiceSignature base,
                                     ChoiceSignature addition) implements BukkitRecipeSignature {
    }

    private record SmithingTransformSignature(org.bukkit.NamespacedKey key, ItemStack result, ChoiceSignature template,
                                              ChoiceSignature base, ChoiceSignature addition) implements BukkitRecipeSignature {
    }

    private record UnknownSignature(Class<? extends Recipe> type, org.bukkit.NamespacedKey key,
                                    ItemStack result) implements BukkitRecipeSignature {
    }

    private record ChoiceSignature(String type, List<ItemStack> items, List<Material> materials) {

        private static ChoiceSignature of(RecipeChoice choice) {
            if (choice == null) {
                return new ChoiceSignature("empty", List.of(), List.of());
            }
            if (choice instanceof RecipeChoice.ExactChoice exactChoice) {
                return new ChoiceSignature("exact", exactChoice.getChoices().stream().map(ItemStack::clone).toList(), List.of());
            }
            if (choice instanceof RecipeChoice.MaterialChoice materialChoice) {
                return new ChoiceSignature("material", List.of(), List.copyOf(materialChoice.getChoices()));
            }
            ItemStack itemStack = choice.getItemStack();
            return new ChoiceSignature(choice.getClass().getName(), itemStack != null ? List.of(itemStack.clone()) : List.of(), List.of());
        }
    }
}
