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
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import com.wolfyscript.utilities.bukkit.world.items.reference.WolfyUtilsStackIdentifier;
import com.wolfyscript.utilities.verification.VerificationResult;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.handlers.ResourceLoader;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.ICustomVanillaRecipe;
import me.wolfyscript.customcrafting.recipes.RecipeType;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.settings.AdvancedRecipeSettings;
import me.wolfyscript.customcrafting.utils.NamespacedKeyUtils;
import me.wolfyscript.utilities.api.WolfyUtilCore;
import me.wolfyscript.utilities.api.inventory.custom_items.CustomItem;
import me.wolfyscript.utilities.registry.Registries;
import me.wolfyscript.utilities.registry.RegistrySimple;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The custom Registry for the Recipes of CustomCrafting.
 * Providing a lot of functionality to get the recipes you need.
 */
public final class RegistryRecipes extends RegistrySimple<CustomRecipe<?>> {

    private final CustomCrafting customCrafting;
    private final BukkitRecipeSynchronizer bukkitRecipeSynchronizer;

    private final Map<String, List<CustomRecipe<?>>> BY_NAMESPACE = new HashMap<>();
    private final Map<String, List<CustomRecipe<?>>> BY_GROUP = new HashMap<>();
    private final Map<Class<?>, List<CustomRecipe<?>>> BY_CLASS_TYPE = new HashMap<>();
    private final Map<RecipeType<?>, List<CustomRecipe<?>>> BY_RECIPE_TYPE = new HashMap<>();
    private final Map<RecipeType.Container<?>, List<CustomRecipe<?>>> BY_RECIPE_TYPE_CONTAINER = new HashMap<>();
    private final Map<String, Map<String, List<CustomRecipe<?>>>> BY_NAMESPACE_AND_DIR = new HashMap<>();
    private final Set<String> NAMESPACES = new HashSet<>();
    private final Map<String, List<String>> FOLDERS = new HashMap<>();
    private final Set<String> GROUPS = new HashSet<>();
    private final Map<NamespacedKey, VerificationResult<? extends CustomRecipe<?>>> unavailableRecipes = new ConcurrentHashMap<>();
    private final AtomicLong revision = new AtomicLong();

    RegistryRecipes(CustomCrafting customCrafting, Registries registries) {
        super(new NamespacedKey(customCrafting, "recipe/recipes"), registries);
        this.customCrafting = customCrafting;
        this.bukkitRecipeSynchronizer = new BukkitRecipeSynchronizer(customCrafting);
    }

    /**
     * @return The synchronizer that is responsible for the Bukkit recipes of the custom recipes.
     */
    public BukkitRecipeSynchronizer getBukkitRecipeSynchronizer() {
        return bukkitRecipeSynchronizer;
    }

    public boolean has(NamespacedKey namespacedKey) {
        return this.map.containsKey(namespacedKey);
    }

    public void removeAll(NamespacedKey... keys) {
        for (NamespacedKey key : keys) {
            removeNoUpdate(key);
        }
        updateCache(namespacedKey);
    }

    public void remove(NamespacedKey namespacedKey) {
        removeNoUpdate(namespacedKey);
        updateCache(namespacedKey);
    }

    private void removeNoUpdate(NamespacedKey namespacedKey) {
        if (get(namespacedKey) instanceof ICustomVanillaRecipe) {
            removeBukkitRecipe(namespacedKey);
        }
        this.map.remove(namespacedKey);
    }

    public void updateCache() {
        updateCache(new NamespacedKey[0]);
    }

    /**
     * Clears the cache, so it can update with the added/removed value.<br>
     * <br>
     * This is needed as the cache needs to be updated with the possible new values.<br>
     * Of course, you could check if the specific caches must be cleared, but that would be at the cost of register/remove performance.<br>
     * (Most servers have a fixed set of recipes that they use and don't frequently change in production... well at least they shouldn't)
     *
     * @param keys The recipe keys whose namespaces changed, or no keys to clear all namespace caches.
     */
    private void updateCache(NamespacedKey... keys) {
        if (keys.length == 0) {
            BY_NAMESPACE.clear();
            FOLDERS.clear();
            BY_NAMESPACE_AND_DIR.clear();
        } else {
            for (NamespacedKey key : keys) {
                BY_NAMESPACE.remove(key.getNamespace());
                FOLDERS.remove(key.getNamespace());
                BY_NAMESPACE_AND_DIR.remove(key.getNamespace());
            }
        }
        BY_GROUP.clear();
        NAMESPACES.clear();
        GROUPS.clear();
        BY_CLASS_TYPE.clear();
        BY_RECIPE_TYPE.clear();
        for (RecipeType<? extends CustomRecipe<?>> type : RecipeType.values()) {
            BY_RECIPE_TYPE.put(type, values().stream().filter(type::isInstance).toList());
        }
        BY_RECIPE_TYPE_CONTAINER.clear();
        for (RecipeType.Container<? extends CustomRecipe<?>> container : RecipeType.Container.values()) {
            BY_RECIPE_TYPE_CONTAINER.put(container, values().stream().filter(container::isInstance).toList());
        }
        revision.incrementAndGet();
    }

    /**
     * @return The current revision of the recipe registry caches.
     * @since 4.19.1.4-ELY
     */
    public long getRevision() {
        return revision.get();
    }

    public synchronized void bulkRegister(List<CustomRecipe<?>> recipes) {
        var keys = new NamespacedKey[recipes.size()];
        for (int i = 0; i < recipes.size(); i++) {
            var recipe = recipes.get(i);
            registerNoUpdateSilent(recipe.getNamespacedKey(), recipe);
            keys[i] = recipe.getNamespacedKey();
        }
        updateCache(keys);
        if (Bukkit.isPrimaryThread()) {
            recipes.forEach(bukkitRecipeSynchronizer::sync);
        } else {
            Bukkit.getScheduler().runTask(customCrafting, () -> recipes.forEach(bukkitRecipeSynchronizer::sync));
        }
    }

    @Override
    public synchronized void register(NamespacedKey namespacedKey, CustomRecipe<?> value) {
        // Validate before the Bukkit recipe is registered, so unavailable recipes are not added to Bukkit.
        updateAvailability(List.of(value));
        registerNoUpdate(namespacedKey, value);
        updateCache(namespacedKey);
    }

    @Override
    public void register(CustomRecipe<?> value) {
        this.register(value.getNamespacedKey(), value);
    }

    public synchronized void registerNoUpdate(NamespacedKey namespacedKey, CustomRecipe<?> value) {
        Preconditions.checkArgument(namespacedKey != null, "Invalid NamespacedKey! The namespaced key cannot be null!");
        Preconditions.checkArgument(!namespacedKey.getNamespace().equalsIgnoreCase("minecraft"), "Invalid NamespacedKey! Cannot register recipe under minecraft namespace!");
        this.map.remove(namespacedKey);
        super.register(namespacedKey, value);
        revision.incrementAndGet();
        scheduleBukkitRecipe(value);
    }

    /**
     * Synchronizes the Bukkit recipe of the recipe.
     * The call is deferred to the next tick when it is not made on the primary thread,
     * because the synchronizer must only touch the Bukkit recipe manager on the primary thread.
     *
     * @param value The recipe to synchronize.
     */
    private void scheduleBukkitRecipe(CustomRecipe<?> value) {
        if (Bukkit.isPrimaryThread()) {
            bukkitRecipeSynchronizer.sync(value);
        } else {
            Bukkit.getScheduler().runTask(customCrafting, () -> bukkitRecipeSynchronizer.sync(value));
        }
    }

    /**
     * Like {@link #registerNoUpdate(NamespacedKey, CustomRecipe)} but does NOT schedule
     * any Bukkit recipe sync task. Used during batch reload ({@code /cc reload})
     * where {@link #reloadRecipesOnce()} is called once at the end.
     */
    public synchronized void registerNoUpdateSilent(NamespacedKey namespacedKey, CustomRecipe<?> value) {
        Preconditions.checkArgument(namespacedKey != null, "Invalid NamespacedKey! The namespaced key cannot be null!");
        Preconditions.checkArgument(!namespacedKey.getNamespace().equalsIgnoreCase("minecraft"), "Invalid NamespacedKey! Cannot register recipe under minecraft namespace!");
        this.map.remove(namespacedKey);
        super.register(namespacedKey, value);
        revision.incrementAndGet();
    }

    /**
     * Synchronizes the Bukkit recipes of all current recipes.
     * Recipes that did not change are not touched.
     *
     * @deprecated The Bukkit recipes are synchronized after applying loaded recipes via
     * {@link #applyLoadedRecipes(Map)} or {@link #registerLoadedRecipe(NamespacedKey, CustomRecipe)}.
     */
    @Deprecated
    public void reloadRecipesOnce() {
        if (Bukkit.isPrimaryThread()) {
            bukkitRecipeSynchronizer.sync(values());
        } else {
            var recipes = new ArrayList<>(values());
            Bukkit.getScheduler().runTask(customCrafting, () -> bukkitRecipeSynchronizer.sync(recipes));
        }
    }

    /**
     * Applies the recipes of a completed data load to this registry in one step.
     * <p>
     * Recipes of the {@link NamespacedKeyUtils#NAMESPACE CustomCrafting} namespace that are missing from the loaded recipes
     * are removed, and the loaded recipes are added or replace their previous version. Recipes of other namespaces are
     * left untouched. The caches, player availability, and Bukkit recipes are updated once at the end.
     * </p>
     *
     * <p>This must be called on the primary thread!</p>
     *
     * @param loadedRecipes The recipes that were loaded, mapped by their key.
     * @return The result of applying the loaded recipes.
     */
    public synchronized ApplyResult applyLoadedRecipes(Map<NamespacedKey, CustomRecipe<?>> loadedRecipes) {
        Preconditions.checkState(Bukkit.isPrimaryThread(), "Recipes can only be applied on the primary thread!");
        int removed = 0;
        var loader = customCrafting.getDataHandler().getActiveLoader();
        for (NamespacedKey key : new ArrayList<>(keySet())) {
            if (key.getNamespace().equalsIgnoreCase(NamespacedKeyUtils.NAMESPACE) && !loadedRecipes.containsKey(key)) {
                this.map.remove(key);
                // A deleted recipe must not stay in the availability or invalid lists.
                unavailableRecipes.remove(key);
                loader.unmarkInvalid(key);
                removed++;
            }
        }
        for (Map.Entry<NamespacedKey, CustomRecipe<?>> entry : loadedRecipes.entrySet()) {
            registerNoUpdateSilent(entry.getKey(), entry.getValue());
        }
        updateCache();
        updateAvailability(values());
        var syncResult = bukkitRecipeSynchronizer.sync(values());
        customCrafting.getLogger().info(String.format("Applied loaded recipes: %d loaded/replaced, %d removed", loadedRecipes.size(), removed));
        return new ApplyResult(loadedRecipes.size(), removed, syncResult);
    }

    /**
     * Adds a single loaded recipe to the registry and updates its caches, availability, and Bukkit recipe.
     * Used for recipes that are loaded after the initial data load, e.g. recipes that were deferred until a plugin integration became available.
     *
     * <p>This must be called on the primary thread!</p>
     *
     * @param namespacedKey The key of the recipe.
     * @param recipe        The recipe to add.
     */
    public synchronized void registerLoadedRecipe(NamespacedKey namespacedKey, CustomRecipe<?> recipe) {
        Preconditions.checkState(Bukkit.isPrimaryThread(), "Recipes can only be applied on the primary thread!");
        registerNoUpdateSilent(namespacedKey, recipe);
        updateCache(namespacedKey);
        updateAvailability(List.of(recipe));
        bukkitRecipeSynchronizer.sync(recipe);
    }

    /**
     * Checks if the recipe is currently unavailable to players.
     * A recipe is unavailable when it references an item that could not be found, e.g. because the plugin providing it is not installed.
     *
     * @param namespacedKey The key of the recipe.
     * @return true if the recipe is unavailable to players; otherwise false.
     */
    public boolean isUnavailable(NamespacedKey namespacedKey) {
        return unavailableRecipes.containsKey(namespacedKey);
    }

    /**
     * Validates the passed recipes and updates their availability to players accordingly.<br>
     * Invalid recipes are marked as unavailable, reported to the active {@link ResourceLoader}, logged, and their Bukkit recipes are removed.
     * Recipes that are valid again are removed from the unavailable list.
     *
     * <p><b>This must be called on the primary thread!</b> The validation may build items of third-party plugins and Bukkit recipes are removed.</p>
     *
     * @param recipes The recipes to check.
     * @return The recipes that were unavailable before and are valid again.
     */
    public List<CustomRecipe<?>> updateAvailability(Collection<CustomRecipe<?>> recipes) {
        Preconditions.checkState(Bukkit.isPrimaryThread(), "Recipe availability can only be checked on the primary thread!");
        var loader = customCrafting.getDataHandler().getActiveLoader();
        var availableAgain = new ArrayList<CustomRecipe<?>>();
        int unavailableAmount = 0;
        boolean availabilityChanged = false;
        for (CustomRecipe<?> recipe : recipes) {
            var namespacedKey = recipe.getNamespacedKey();
            Optional<VerificationResult<CustomRecipe<?>>> validation = ResourceLoader.validateRecipe(recipe);
            if (validation.isPresent() && validation.get().type() == VerificationResult.ResultType.INVALID) {
                var result = validation.get();
                boolean newlyUnavailable = unavailableRecipes.put(namespacedKey, result) == null;
                availabilityChanged |= newlyUnavailable;
                loader.markInvalid(result);
                // The Bukkit recipes of a recipe that is still unavailable were already removed, so only touch Bukkit for newly unavailable recipes.
                if (newlyUnavailable && recipe instanceof ICustomVanillaRecipe<?>) {
                    removeBukkitRecipe(namespacedKey);
                }
                customCrafting.getLogger().warning(String.format("Recipe '%s' is unavailable to players: %s", namespacedKey, formatFaults(result)));
                unavailableAmount++;
            } else if (unavailableRecipes.remove(namespacedKey) != null) {
                loader.unmarkInvalid(namespacedKey);
                availableAgain.add(recipe);
                availabilityChanged = true;
            }
        }
        if (availabilityChanged) {
            revision.incrementAndGet();
        }
        customCrafting.getLogger().info(String.format("Checked %d recipes: %d are unavailable to players", recipes.size(), unavailableAmount));
        return availableAgain;
    }

    /**
     * Re-checks all recipes that are currently unavailable.
     * Recipes that became valid again are removed from the unavailable list and registered in the Bukkit recipe manager.
     */
    public void revalidateUnavailable() {
        var recipes = new ArrayList<CustomRecipe<?>>(unavailableRecipes.size());
        for (NamespacedKey namespacedKey : unavailableRecipes.keySet()) {
            CustomRecipe<?> recipe = get(namespacedKey);
            if (recipe != null) {
                recipes.add(recipe);
            }
        }
        updateAvailability(recipes).forEach(this::scheduleBukkitRecipe);
    }

    private static String formatFaults(VerificationResult<?> result) {
        var lines = new ArrayList<String>();
        result.printToOut(0, false, "", lines::add);
        if (lines.isEmpty()) {
            return String.join(", ", result.faults());
        }
        return String.join(" | ", lines.stream().map(String::strip).filter(line -> !line.isEmpty()).toList());
    }

    /**
     * @return A list of all available namespaces.
     */
    public List<String> namespaces() {
        if (NAMESPACES.isEmpty()) {
            NAMESPACES.addAll(keySet().stream().map(NamespacedKey::getNamespace).distinct().toList());
        }
        return new ArrayList<>(NAMESPACES);
    }

    /**
     * Gets the folders available in the specified namespace.<br>
     * This will return a tree list of the available folders separated by "/".<br>
     * For example:<br>
     * A single namespaced key like this:
     * <pre>&lt;namespace&gt;:&lt;root_folder&gt;/&lt;folder&gt;/&lt;sub_folder&gt;/&lt;recipe_name&gt;</pre>
     * will result in
     * <pre>["", "root_folder", "root_folder/folder", "root_folder/folder/sub_folder"]</pre>
     *
     * @param namespace The namespace to index the folders for.
     * @return A list of all available folders and sub folders.
     * @deprecated Replaced by {@link #dirs(String)}
     */
    @Deprecated
    public List<String> folders(String namespace) {
        return FOLDERS.computeIfAbsent(namespace, s -> {
            Set<String> folders = new HashSet<>();
            folders.add("");
            for (CustomRecipe<?> recipe : get(s)) {
                String[] parts = recipe.getNamespacedKey().getKey().split("/");
                if (parts.length > 0) {
                    StringBuilder path = new StringBuilder(parts[0]);
                    folders.add(path.toString());
                    for (int i = 1; i < parts.length - 1; i++) {
                        folders.add(path.append("/").append(parts[i]).toString());
                    }
                }
            }
            return List.copyOf(folders);
        });
    }

    /**
     * Gets the directories available in the specified namespace.<br>
     * This will return a list of the available directories separated by "/".<br>
     * <br>
     * For example:<br>
     * A registry with a single namespaced key like this:
     * <pre>&lt;namespace&gt;:&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/&lt;recipe_name&gt;</pre>
     * will result in
     * <pre>
     * [
     *  "/",
     *  "/&lt;root_dir&gt;/",
     *  "/&lt;root_dir&gt;/&lt;sec_dir&gt;/",
     *  "/&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/"
     * ]</pre>
     *
     * @param namespace The namespace to index the folders for.
     * @return A list of all available folders and sub folders.
     */
    public List<String> dirs(String namespace) {
        return dirs(namespace, 64);
    }

    /**
     * Gets the directories available in the specified namespace.<br>
     * This will return a list of the available directories separated by "/".<br>
     * <br>
     * For example:<br>
     * A registry with a single namespaced key like this:
     * <pre>&lt;namespace&gt;:&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/&lt;recipe_name&gt;</pre>
     * will result in
     * <pre>
     * [
     *  "/",
     *  "/&lt;root_dir&gt;/",
     *  "/&lt;root_dir&gt;/&lt;sec_dir&gt;/",
     *  "/&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/"
     * ]</pre>
     * <br>
     * The <b>max depth</b> limits how many levels it goes down the directories.<br>
     * So a max depth of 2 will return:<br>
     * <pre>
     * [
     * "/",
     * "/&lt;root_dir&gt;/",
     * "/&lt;root_dir&gt;/&lt;sec_dir&gt;/"
     * ]</pre>
     *
     * @param namespace The namespace to index the folders for.
     * @param maxDepth  The max depth of directory levels.
     * @return A list of all available folders and sub folders.
     */
    public List<String> dirs(String namespace, int maxDepth) {
        return dirs(namespace, maxDepth, true);
    }

    /**
     * Gets the directories available in the specified namespace.<br>
     * This will return a list of the available directories separated by "/".<br>
     * <br>
     * A registry with a single namespaced key like this:
     * <pre>&lt;namespace&gt;:&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/&lt;recipe_name&gt;</pre>
     * will result in:<br>
     *
     * <pre>
     * [
     *  "/",
     *  "/&lt;root_dir&gt;/",
     *  "/&lt;root_dir&gt;/&lt;sec_dir&gt;/",
     *  "/&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/"
     * ]</pre>
     * or
     * <pre>
     * [
     *  "&lt;root_dir&gt;/",
     *  "&lt;root_dir&gt;/&lt;sec_dir&gt;/",
     *  "&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/"
     * ]</pre>
     * when <b>includeRoot</b> is <b>false</b>
     * <br>
     * The <b>max depth</b> limits how many levels it goes down the directories.<br>
     * So a max depth of 2 will return:<br>
     * <pre>
     * [
     * "/",
     * "/&lt;root_dir&gt;/",
     * "/&lt;root_dir&gt;/&lt;sec_dir&gt;/"
     * ]</pre>
     *
     * @param namespace   The namespace to index the folders for.
     * @param maxDepth    The max depth of directory levels.
     * @param includeRoot Specifies if the root '/' should be included.
     * @return A list of all available folders and sub folders.
     */
    public List<String> dirs(String namespace, int maxDepth, boolean includeRoot) {
        final String root = includeRoot ? "/" : "";
        return get(namespace).stream().<String>mapMulti((customRecipe, consumer) -> {
            String[] parts = customRecipe.getNamespacedKey().getKeyComponent().getFolder().split("/");
            if (includeRoot) consumer.accept(root);
            StringBuilder path = new StringBuilder(root);
            for (int i = 0; i < parts.length && i < maxDepth; i++) {
                consumer.accept(path.append(parts[i]).append("/").toString());
            }
        }).distinct().toList();
    }

    /**
     * Gets the subdirectories available in the specified namespace and directory.<br>
     * This will return a list of the available directories separated by "/".<br>
     * <br>
     * A registry with a single namespaced key like this:
     * <pre>&lt;namespace&gt;:&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/&lt;recipe_name&gt;</pre>
     * will result in:<br>
     *
     * <pre>
     * [
     *  "/",
     *  "/&lt;root_dir&gt;/",
     *  "/&lt;root_dir&gt;/&lt;sec_dir&gt;/",
     *  "/&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/"
     * ]</pre>
     * or
     * <pre>
     * [
     *  "&lt;root_dir&gt;/",
     *  "&lt;root_dir&gt;/&lt;sec_dir&gt;/",
     *  "&lt;root_dir&gt;/&lt;sec_dir&gt;/&lt;third_dir&gt;/"
     * ]</pre>
     * when <b>includeRoot</b> is <b>false</b>
     * <br>
     *
     * @param namespace The namespace to index the folders for.
     * @return A list of all available folders and sub folders.
     */
    public List<String> dirs(String namespace, final String directory, boolean includeRoot) {
        boolean hasRoot = directory.startsWith("/");
        // Clear the folder, so it is in proper format.
        final String dir = (
            includeRoot ?
                (!hasRoot ? "/" + directory : directory) :
                (hasRoot ? directory.substring(1) : directory)
        ) + (!directory.endsWith("/") ? "/" : "");
        return dirs(namespace, 64, includeRoot).stream().filter(sub -> sub.startsWith(dir) && (sub.length() != dir.length() || includeRoot)).toList();
    }

    /**
     * @return A list of all available groups.
     */
    public List<String> groups() {
        if (GROUPS.isEmpty()) {
            GROUPS.addAll(values().stream().map(CustomRecipe::getGroup).filter(group -> !group.isEmpty()).distinct().toList());
        }
        return new ArrayList<>(GROUPS);
    }

    /**
     * Get all the Recipes from this group
     *
     * @param group The group to get recipes from.
     * @return The recipes contained in the group.
     */
    public List<CustomRecipe<?>> getGroup(String group) {
        return BY_GROUP.computeIfAbsent(group, s -> values().stream().filter(r -> r.getGroup().equals(s)).toList());
    }

    /**
     * Gets all recipes from the specified namespace and folder.
     *
     * @param namespace The namespace of the recipes.
     * @param dir       The folder of the recipes.
     * @return A list of all recipes in the folder inside the namespace.
     */
    public List<CustomRecipe<?>> getFromDir(String namespace, String dir) {
        dir = cleanDir(dir);
        return BY_NAMESPACE_AND_DIR.computeIfAbsent(namespace, s -> {
            Map<String, List<CustomRecipe<?>>> folderIndex = new HashMap<>();
            get(s).forEach(recipe -> {
                String key = recipe.getNamespacedKey().getKey();
                String recipeFolder = "/" + (key.contains("/") ? key.substring(0, key.lastIndexOf("/") + 1) : "");
                folderIndex.computeIfAbsent(recipeFolder, s1 -> new ArrayList<>()).add(recipe);
            });
            return folderIndex;
        }).getOrDefault(dir, new ArrayList<>());
    }

    private String cleanDir(String dir) {
        // Clear the folder, so it is in proper format.
        return (!dir.startsWith("/") ? "/" : "") + dir + (!dir.endsWith("/") ? "/" : "");
    }

    /**
     * Gets all recipes from the specified namespace and folder.
     *
     * @param namespace The namespace of the recipes.
     * @param folder    The folder of the recipes.
     * @return A list of all recipes in the folder inside the namespace.
     */
    public List<CustomRecipe<?>> get(String namespace, String folder) {
        return getFromDir(namespace, folder);
    }

    /**
     * Returns a List of all recipes contained in the namespace.
     *
     * @param namespace The namespace to get recipes from.
     * @return The recipes contained in the namespace.
     */
    public List<CustomRecipe<?>> get(String namespace) {
        return BY_NAMESPACE.computeIfAbsent(namespace, s -> entrySet().stream()
            .filter(entry -> entry.getKey().getNamespace().equalsIgnoreCase(s))
            .map(Map.Entry::getValue).collect(Collectors.toUnmodifiableList()));
    }

    /**
     * @deprecated Not used anywhere and fundamentally flawed. Do not use!
     */
    @Deprecated(forRemoval = true)
    public List<CustomRecipe<?>> get(CustomItem result) {
        return get(result.hasNamespacedKey() ?
            new StackReference(
                WolfyUtilCore.getInstance(),
                new WolfyUtilsStackIdentifier(result.getNamespacedKey()), result.getWeight(), result.getAmount(), result.getItemStack()
            ) : result.stackReference()
        );
    }

    /**
     * @deprecated Not used anywhere and fundamentally flawed. Do not use!
     */
    @Deprecated(forRemoval = true)
    public List<CustomRecipe<?>> get(StackReference reference) {
        return values().stream().filter(recipe -> recipe.getResult().choices().contains(reference)).toList();
    }

    @SuppressWarnings("unchecked")
    public <T extends CustomRecipe<?>> List<T> get(Class<T> type) {
        return (List<T>) BY_CLASS_TYPE.computeIfAbsent(type, aClass -> values().stream()
            .filter(aClass::isInstance)
            .map(recipe -> ((Class<T>) aClass).cast(recipe))
            .collect(Collectors.toUnmodifiableList()));
    }

    /**
     * @param type The type of the recipe.
     * @param <T>  The type passed via the {@link RecipeType}
     * @return A list including the {@link CustomRecipe}s of the specified {@link RecipeType}
     */
    @SuppressWarnings("unchecked")
    public <T extends CustomRecipe<?>> List<T> get(RecipeType<T> type) {
        return (List<T>) BY_RECIPE_TYPE.getOrDefault(type, Collections.emptyList());
    }

    /**
     * @param type The type of the recipe.
     * @param <T>  The type passed via the {@link RecipeType}
     * @return A list including the {@link CustomRecipe}s of the specified {@link RecipeType}
     */
    @SuppressWarnings("unchecked")
    public <T extends CustomRecipe<?>> List<T> get(RecipeType.Container<T> type) {
        return (List<T>) BY_RECIPE_TYPE_CONTAINER.getOrDefault(type, Collections.emptyList());
    }

    @SafeVarargs
    public final <T extends CustomRecipe<?>> Stream<? extends T> get(RecipeType.Container<? extends T>... types) {
        return Arrays.stream(types).filter(Objects::nonNull).flatMap(container -> get(container).stream());
    }

    public CraftingRecipe<?, AdvancedRecipeSettings> getAdvancedCrafting(NamespacedKey recipeKey) {
        CustomRecipe<?> customRecipe = get(recipeKey);
        return RecipeType.Container.CRAFTING.isInstance(customRecipe) ? RecipeType.Container.CRAFTING.cast(customRecipe) : null;
    }

    /**
     * Filters the Recipes stream from disabled or hidden recipes, and sorts the list according to the {@link me.wolfyscript.customcrafting.recipes.RecipePriority}!
     *
     * @param recipes The Stream of Recipes to filter.
     * @param <T>     The type of the {@link CustomRecipe}
     * @return A filtered {@link List} containing only visible and enabled recipes.
     */
    public <T extends CustomRecipe<?>> Stream<T> filterAvailable(Stream<T> recipes) {
        return recipes.filter(recipe -> !recipe.isHidden() && !recipe.isDisabled());
    }

    /**
     * Get all the recipes that are available.
     * Recipes that are hidden or disabled are not included.
     *
     * @return The recipes that are available and are not hidden or disabled.
     */
    public List<CustomRecipe<?>> getAvailable() {
        return filterAvailable(values().stream()).sorted().toList();
    }

    /**
     * Similar to {@link #getAvailable()} only includes the visible and enabled recipes, but also takes the player into account.
     * Recipes that the player has no permission to view are not included.
     *
     * @param player The player to get the recipes for.
     * @return The recipes that are available and the player has permission to view.
     */
    @Deprecated
    public List<CustomRecipe<?>> getAvailable(Player player) {
        return getAvailable(getAvailable(), player);
    }

    /**
     * Same as {@link #get(RecipeType)}, but only includes the visible and enabled recipes.
     *
     * @param type The type of the recipe.
     * @param <T>  The type passed via the {@link RecipeType}
     * @return A list only including the {@link CustomRecipe}s of the specified {@link RecipeType}, which are enabled and visible.
     */
    public <T extends CustomRecipe<?>> List<T> getAvailable(RecipeType<T> type) {
        return filterAvailable(get(type.getRecipeClass()).stream()).sorted().toList();
    }

    /**
     * Same as {@link #getAvailable(RecipeType)}, but additionally only includes recipes the player has permission to view.
     *
     * @param type   The type of the recipe.
     * @param <T>    The type passed via the {@link RecipeType}
     * @param player The player to get the recipes for.
     * @return A list only including the {@link CustomRecipe}s of the specified {@link RecipeType}, which are enabled, visible and the Player has permission to view.
     */
    @Deprecated
    public <T extends CustomRecipe<?>> List<T> getAvailable(RecipeType<T> type, Player player) {
        return getAvailable(getAvailable(type), player);
    }

    /**
     * The same as {@link #getAvailable(Player)}, but only includes the recipes that contain the similar ItemStack in the result List.
     *
     * @param result The result ItemsStack to look for.
     * @param player The player to get the recipes for.
     * @return All the recipes, that have the specified Result, are not hidden, and the player has permission to view.
     */
    @Deprecated
    public List<CustomRecipe<?>> getAvailable(ItemStack result, Player player) {
        return getAvailable(player).stream().filter(recipe -> recipe.findResultItem(result)).collect(Collectors.toList());
    }

    @Deprecated
    public synchronized <T extends CustomRecipe<?>> List<T> getAvailable(List<T> recipes, @Nullable Player player) {
        return filterAvailable(recipes.stream()).filter(recipe -> recipe.checkCondition("permission", Conditions.Data.of(player))).sorted().toList();
    }

    public int size() {
        return this.map.size();
    }

    /**
     * The result of applying a completed data load to this registry.
     *
     * @param loaded   The number of loaded recipes that were added or replaced.
     * @param removed  The number of recipes that were removed because they were not part of the loaded recipes.
     * @param sync     The result of the Bukkit recipe synchronization.
     */
    public record ApplyResult(int loaded, int removed, BukkitRecipeSynchronizer.SyncResult sync) {
    }

    private void removeBukkitRecipe(NamespacedKey namespacedKey) {
        bukkitRecipeSynchronizer.remove(namespacedKey);
    }
}
