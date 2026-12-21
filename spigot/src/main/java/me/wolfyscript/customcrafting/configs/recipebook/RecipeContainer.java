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

package me.wolfyscript.customcrafting.configs.recipebook;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.recipebook.RecipeBookIndex;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.registry.RegistryRecipes;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class RecipeContainer implements Comparable<RecipeContainer> {

    private final RecipeContainerType type;
    private final CustomCrafting customCrafting;
    private final List<CustomRecipe<?>> cachedRecipes;

    private final String group;
    private final NamespacedKey recipe;

    public RecipeContainer(CustomCrafting customCrafting, String group) {
        this.customCrafting = customCrafting;
        RegistryRecipes recipes = customCrafting.getRegistries().getRecipes();
        this.type = RecipeContainerType.GROUP;
        this.group = group;
        this.recipe = null;
        this.cachedRecipes = recipes.getGroup(group);
    }

    public RecipeContainer(CustomCrafting customCrafting, NamespacedKey recipe) {
        this.customCrafting = customCrafting;
        RegistryRecipes recipes = customCrafting.getRegistries().getRecipes();
        this.type = RecipeContainerType.RECIPE;
        this.group = null;
        this.recipe = recipe;
        this.cachedRecipes = Collections.singletonList(recipes.get(recipe));
    }

    public RecipeContainer(CustomCrafting customCrafting, CustomRecipe<?> recipe) {
        this(customCrafting, recipe, true);
    }

    /** @since 4.19.1.4-ELY */
    public RecipeContainer(CustomCrafting customCrafting, CustomRecipe<?> recipe, boolean groupVariants) {
        this.customCrafting = customCrafting;
        RegistryRecipes recipes = customCrafting.getRegistries().getRecipes();
        if (!groupVariants || recipe.getGroup().isEmpty()) {
            this.type = RecipeContainerType.RECIPE;
            this.recipe = recipe.getNamespacedKey();
            this.group = null;
            this.cachedRecipes = Collections.singletonList(recipe);
        } else {
            this.type = RecipeContainerType.GROUP;
            this.recipe = null;
            this.group = recipe.getGroup();
            this.cachedRecipes = recipes.getGroup(group);
        }
    }

    /**
     * @param player The player to get the recipes for.
     * @return The recipes of this container the player has access to.
     */
    public List<CustomRecipe<?>> getRecipes(Player player) {
        return getRecipes(player, null, null);
    }

    /** @since 4.19.1.4-ELY */
    public List<CustomRecipe<?>> getRecipes(Player player, @Nullable CacheEliteCraftingTable table, @Nullable CategoryFilter filter) {
        return cachedRecipes.stream()
                .filter(recipe -> customCrafting.getRecipeBookIndex().visible(player, recipe, table))
                .filter(recipe -> filter == null || filter.matches(recipe, group, player))
                .toList();
    }

    /**
     * Checks if a player can view at least one recipe of this container.
     *
     * @param player The player to check.
     * @return True if the player can view the container.
     */
    public boolean canView(Player player) {
        return !getRecipes(player).isEmpty();
    }

    public @Nullable String getGroup() {
        return group;
    }

    public @Nullable NamespacedKey getRecipe() {
        return recipe;
    }

    public boolean isValid(Set<Material> materials) {
        return materials.isEmpty() || cachedRecipes.stream().filter(Objects::nonNull)
                .flatMap(recipe -> recipe.recipeBookStacks().stream())
                .map(StackReference::referencedStack)
                .filter(Objects::nonNull)
                .anyMatch(stack -> materials.contains(stack.getType()));
    }

    public boolean isValid(CacheEliteCraftingTable cacheEliteCraftingTable) {
        return cachedRecipes.stream().anyMatch(recipe -> customCrafting.getRecipeBookIndex().compatible(recipe, cacheEliteCraftingTable));
    }

    public String getValue() {
        return group != null ? group : recipe.toString();
    }

    public List<ItemStack> getDisplayItems(Player player) {
        return getRecipes(player).stream().flatMap(recipe -> displayItems(recipe, player).stream()).distinct().toList();
    }

    /** @since 4.19.1.4-ELY */
    public static List<ItemStack> displayItems(CustomRecipe<?> recipe, Player player) {
        return displayResults(recipe, player).stream().map(DisplayResult::stack).toList();
    }

    /**
     * Binds each displayed stack to the recipe result that produced it.
     *
     * @since 4.19.1.4-ELY
     */
    public static List<DisplayResult> displayResults(CustomRecipe<?> recipe, Player player) {
        Map<ItemStack, DisplayResult> results = new LinkedHashMap<>();
        for (StackReference reference : recipe.recipeBookStacks()) {
            if (!RecipeBookIndex.canViewItem(reference, player)) continue;
            ItemStack stack = reference.referencedStack();
            if (stack != null && !stack.isEmpty()) {
                results.putIfAbsent(stack, new DisplayResult(reference, stack));
            }
        }
        return List.copyOf(results.values());
    }

    /** @since 4.19.1.4-ELY */
    public record DisplayResult(StackReference reference, ItemStack stack) {
        public boolean canView(Player player) {
            return RecipeBookIndex.canViewItem(reference, player);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RecipeContainer that = (RecipeContainer) o;
        if (type != that.type) return false;
        if (type == RecipeContainerType.GROUP) return Objects.equals(group, that.group);
        return Objects.equals(recipe, that.recipe);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, group, recipe);
    }

    @Override
    public int compareTo(@NotNull RecipeContainer container) {
        return getValue().compareTo(container.getValue());
    }

    @Override
    public String toString() {
        return "RecipeContainer{" +
                "group='" + group + '\'' +
                ", recipe=" + recipe +
                '}';
    }
}
