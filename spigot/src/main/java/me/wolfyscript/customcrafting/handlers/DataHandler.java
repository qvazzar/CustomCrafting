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

package me.wolfyscript.customcrafting.handlers;

import com.google.common.base.Preconditions;
import com.google.common.collect.Streams;
import com.wolfyscript.utilities.bukkit.events.compatibility.PluginIntegrationEnableEvent;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.LocalStorageSettings;
import me.wolfyscript.customcrafting.configs.MainConfig;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeBook;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.registry.RegistryRecipes;
import me.wolfyscript.customcrafting.utils.NamespacedKeyUtils;
import me.wolfyscript.utilities.api.WolfyUtilities;
import me.wolfyscript.utilities.api.inventory.gui.GuiWindow;
import me.wolfyscript.utilities.api.inventory.gui.InventoryAPI;
import me.wolfyscript.utilities.registry.RegistryCustomItem;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class DataHandler implements Listener {

    public static final File DATA_FOLDER = new File(CustomCrafting.inst().getDataFolder() + File.separator + "data");
    public static final String JSON_OBJ_PATH = DATA_FOLDER.getPath() + "/%s/%s/%s.json";
    public static final String HOCON_OBJ_PATH = DATA_FOLDER.getPath() + "/%s/%s/%s.conf";
    private final CustomCrafting customCrafting;
    private List<NamespacedKey> minecraftRecipes = new ArrayList<>();

    private final ConfigHandler configHandler;
    private final WolfyUtilities api;
    private final DatabaseLoader databaseLoader;
    private final LocalStorageLoader localStorageLoader;
    private final ExtensionPackLoader extensionPackLoader;
    private final List<ResourceLoader> loaders = new ArrayList<>();
    private Map<NamespacedKey, CustomRecipe<?>> stagedRecipes = new ConcurrentHashMap<>();
    private Set<NamespacedKey> loadedItems = ConcurrentHashMap.newKeySet();
    private SaveDestination saveDestination = SaveDestination.LOCAL;

    public DataHandler(CustomCrafting customCrafting) {
        Bukkit.getPluginManager().registerEvents(this, customCrafting);
        this.api = customCrafting.getApi();
        this.customCrafting = customCrafting;
        this.configHandler = customCrafting.getConfigHandler();

        if (configHandler.getConfig().getDatabaseSettings().isEnabled()) {
            setSaveDestination(SaveDestination.DATABASE);
            //Currently, there is only support for SQL. MongoDB is planned!
            this.databaseLoader = new SQLDatabaseLoader(customCrafting);
            this.databaseLoader.setPriority(2);

            LocalStorageSettings localStorageSettings = configHandler.getConfig().getLocalStorageSettings();
            if (localStorageSettings.isEnabled()) {
                this.localStorageLoader = new LocalStorageLoader(customCrafting);
                this.localStorageLoader.setPriority(localStorageSettings.isBeforeDatabase() ? 3 : 1);
                if (localStorageSettings.isOverride()) {
                    if (localStorageLoader.getPriority() > databaseLoader.getPriority()) {
                        databaseLoader.setReplaceData(true);
                    } else {
                        localStorageLoader.setReplaceData(true);
                    }
                }
            } else {
                this.localStorageLoader = null;
            }
        } else {
            setSaveDestination(SaveDestination.LOCAL);
            this.databaseLoader = null;
            this.localStorageLoader = new LocalStorageLoader(customCrafting);
        }
        this.extensionPackLoader = null; //No extension pack implementation yet. TODO
        initLoaders();
    }

    private void initLoaders() {
        if (localStorageLoader != null) {
            loaders.add(localStorageLoader);
        }
        if (databaseLoader != null) {
            loaders.add(databaseLoader);
        }
        if (extensionPackLoader != null) {
            loaders.add(extensionPackLoader);
        }
        loaders.sort(ResourceLoader::compareTo);
    }

    /**
     * Loads the recipes and custom items of all loaders into the staging collections.
     * The live recipe registry is not modified, so this can run asynchronously.
     * Custom items are registered directly in their registry by the loaders.
     *
     * @return true if all loaders finished successfully; otherwise false (e.g. when a loader timed out).
     */
    public boolean load() {
        MainConfig config = configHandler.getConfig();
        api.getConsole().info("$msg.startup.recipes.title$");
        var lastBukkitVersion = config.getInt("data.bukkit_version");
        var lastVersion = config.getInt("data.version");
        boolean upgrade = lastBukkitVersion < CustomCrafting.BUKKIT_VERSION || lastVersion < CustomCrafting.CONFIG_VERSION;
        // Recipes are collected in the staging collection and applied to the live registry afterwards.
        stagedRecipes = new ConcurrentHashMap<>();
        loadedItems = ConcurrentHashMap.newKeySet();
        boolean successful = true;
        for (ResourceLoader loader : loaders) {
            successful &= loader.load(upgrade, stagedRecipes, loadedItems);
        }
        if (upgrade) {
            config.set("data.version", CustomCrafting.CONFIG_VERSION);
            config.set("data.bukkit_version", CustomCrafting.BUKKIT_VERSION);
            config.save();
        }
        return successful;
    }

    /**
     * Applies the recipes that were loaded by the last {@link #load()} call to the recipe registry.
     * This replaces the recipes of the CustomCrafting namespace, updates the caches and availability,
     * and synchronizes the Bukkit recipes in one step.
     *
     * <p>This must be called on the primary thread!</p>
     *
     * @return The result of applying the loaded recipes.
     */
    public RegistryRecipes.ApplyResult applyLoadedRecipes() {
        RegistryRecipes.ApplyResult result = customCrafting.getRegistries().getRecipes().applyLoadedRecipes(stagedRecipes);
        // Availability is updated while applying, so the invalid recipes are reported only afterwards.
        if (getActiveLoader() instanceof LocalStorageLoader localStorageLoader) {
            localStorageLoader.printInvalidRecipes();
        }
        return result;
    }

    /**
     * Removes the custom items of the {@link NamespacedKeyUtils#NAMESPACE CustomCrafting} namespace
     * that were not loaded by the last {@link #load()} call. Items of other namespaces are left untouched.
     * Items without a data source, e.g. with a deleted file, are removed; items of other loaders are kept.
     *
     * <p>This must be called on the primary thread!</p>
     */
    public void removeMissingLoadedItems() {
        Preconditions.checkState(Bukkit.isPrimaryThread(), "Custom items can only be removed on the primary thread!");
        RegistryCustomItem registry = api.getRegistries().getCustomItems();
        int removed = 0;
        for (NamespacedKey key : new ArrayList<>(registry.keySet())) {
            if (key.getNamespace().equals(NamespacedKeyUtils.NAMESPACE) && !loadedItems.contains(key)) {
                registry.remove(key);
                removed++;
            }
        }
        if (removed > 0) {
            customCrafting.getLogger().info(String.format("Removed %d custom items that were not loaded", removed));
        }
    }

    public void loadRecipesAndItems() {
        if (!load()) {
            customCrafting.getLogger().warning("Data loading did not complete successfully; applying partially loaded recipes and items.");
        }
        applyLoadedRecipes();
        refreshRecipeBook();
    }

    /**
     * Re-indexes the recipe book and invalidates the cached book data of all players.
     * New, removed and toggled recipes are visible without a reload afterwards.
     * The cache of the recipe creator is not touched, so unfinished recipe edits are kept.
     *
     * <p>This must be called on the primary thread!</p>
     */
    public void refreshRecipeBook() {
        Preconditions.checkState(Bukkit.isPrimaryThread(), "The recipe book can only be refreshed on the primary thread!");
        indexRecipeBook();
        InventoryAPI<CCCache> inventoryAPI = api.getInventoryAPI(CCCache.class);
        GuiWindow<CCCache> recipeOverview = inventoryAPI.getGuiWindow(ClusterRecipeBook.RECIPE_OVERVIEW);
        GuiWindow<CCCache> categoryOverview = inventoryAPI.getGuiWindow(ClusterRecipeBook.CATEGORY_OVERVIEW);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!inventoryAPI.hasGuiHandler(player)) {
                continue;
            }
            CCCache cache = inventoryAPI.getGuiHandler(player).getCustomCache();
            cache.getRecipeBookCache().resetIndexedData();
            // The slots of the already rendered windows may still hold buttons of removed recipes.
            cache.getButtons(recipeOverview).clear();
            cache.getButtons(categoryOverview).clear();
        }
    }

    void indexRecipeBook() {
        Preconditions.checkState(Bukkit.isPrimaryThread(), "The recipe book can only be indexed on the primary thread!");
        configHandler.getRecipeBookConfig().index(customCrafting);
        if (customCrafting.getRecipeBookIndex() != null) {
            customCrafting.getRecipeBookIndex().invalidate();
        }
    }

    public DatabaseLoader getDatabaseLoader() {
        return databaseLoader;
    }

    public LocalStorageLoader getLocalStorageLoader() {
        return localStorageLoader;
    }

    public SaveDestination getSaveDestination() {
        return saveDestination;
    }

    public void setSaveDestination(SaveDestination saveDestination) {
        customCrafting.getLogger().info("Data destination: " + saveDestination.toString());
        this.saveDestination = saveDestination;
    }

    @EventHandler
    private void integrationEnable(PluginIntegrationEnableEvent event) {
        for (ResourceLoader loader : loaders) {
            loader.schedulePluginIntegration(new ScheduledPluginIntegrationTask(event.getIntegration(), (integration, amount) -> {
                if (amount > 0) {
                    if (Bukkit.isPrimaryThread()) {
                        indexRecipeBook();
                    } else {
                        Bukkit.getScheduler().runTask(customCrafting, this::indexRecipeBook);
                    }
                }
            }));
        }
        // Items of the enabled plugin may be available now. Re-check recipes that were unavailable before.
        // The event may be fired from a plugin's async loading thread, but the validation requires the primary thread.
        Runnable revalidate = () -> {
            RegistryRecipes recipes = customCrafting.getRegistries().getRecipes();
            long revision = recipes.getRevision();
            recipes.revalidateUnavailable();
            if (recipes.getRevision() != revision) {
                indexRecipeBook();
            }
        };
        if (Bukkit.isPrimaryThread()) {
            revalidate.run();
        } else {
            Bukkit.getScheduler().runTask(customCrafting, revalidate);
        }
    }

    public ResourceLoader getActiveLoader() {
        if (saveDestination == SaveDestination.LOCAL) {
            return localStorageLoader;
        } else {
            return databaseLoader;
        }
    }

    public List<NamespacedKey> getMinecraftRecipes() {
        if (minecraftRecipes.isEmpty()) {
            return Streams.stream(Bukkit.recipeIterator())
                    .filter(recipe -> recipe instanceof Keyed keyed && keyed.getKey().getNamespace().equals("minecraft"))
                    .map(recipe -> NamespacedKey.fromBukkit(((Keyed) recipe).getKey()))
                    .sorted()
                    .toList();
        }
        return minecraftRecipes;
    }

    public List<String> getBukkitNamespacedKeys() {
        return getMinecraftRecipes().stream().filter(Keyed.class::isInstance).map(recipe -> NamespacedKey.fromBukkit(((Keyed) recipe).getKey()).toString()).collect(Collectors.toList());
    }
}
