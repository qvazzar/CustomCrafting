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

package me.wolfyscript.customcrafting.configs;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.recipes.RecipeType;
import me.wolfyscript.utilities.api.config.ConfigAPI;
import me.wolfyscript.utilities.api.config.YamlConfiguration;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

public class MainConfig extends YamlConfiguration {

    private static final String RECIPE_BOOK_FEATURES = "recipe_book.features.";
    private static final int DEFAULT_RECIPE_BOOK_QUERY_LENGTH = 64;
    private static final int DEFAULT_RECIPE_BOOK_FAVORITES_LIMIT = 90;
    private static final int DEFAULT_RECIPE_BOOK_HISTORY_LIMIT = 45;
    private static final int DEFAULT_RECIPE_BOOK_NAVIGATION_DEPTH = 32;
    private static final double DEFAULT_RECIPE_BOOK_WORKBENCH_DISTANCE = 8.0;

    public MainConfig(ConfigAPI configAPI, CustomCrafting customCrafting) {
        super(configAPI, customCrafting.getDataFolder().getPath(), "config", "", "config", false);
    }

    @Override
    public void init() {
    }

    @Override
    public void load() {
        super.load();
    }

    public String getRecipeBookTypeName(RecipeType<?> recipeType) {
        String id = recipeType.getId();
        return resolveRecipeBookTypeName(id, getString("recipe_book.recipe_type_titles." + id));
    }

    static String resolveRecipeBookTypeName(String id, String configured) {
        String legacy = switch (id) {
            case "elite_crafting_shaped" -> "<translate:recipe.type.crafting.elite_crafting_shaped>";
            case "elite_crafting_shapeless" -> "<translate:recipe.type.crafting.crafting_shaped>";
            default -> null;
        };
        if (legacy != null && (configured == null || configured.isBlank() || legacy.equals(configured.strip()))) {
            return "<translate:recipe.type.elite_crafting." + id + ">";
        }
        return configured;
    }

    public boolean isGUIDrawBackground() {
        return getBoolean("gui.draw_background", true);
    }

    public void setGUIDrawBackground(boolean drawBackground) {
        set("gui.draw_background", drawBackground);
    }

    public List<String> getCustomCraftingAlias() {
        return getStringList("commands.alias");
    }

    public String getLanguage() {
        return getString("language");
    }

    public void setLanguage(String lang) {
        set("language", lang);
    }

    @Deprecated
    public int getDataVersion() {
        return getDataSettings().configVersion();
    }

    public void setDataVersion(int version) {
        getDataSettings().configVersion(version);
    }

    public boolean updateOldCustomItems() {
        return getBoolean("custom_items.update", true);
    }

    public boolean isResetCreatorAfterSave() {
        return getBoolean("creator.reset_after_save");
    }

    public void setResetCreatorAfterSave(boolean reset) {
        set("creator.reset_after_save", reset);
    }

    public boolean resetRecipeBook() {
        return getBoolean("recipe_book.reset");
    }

    public void setResetRecipeBook(boolean reset) {
        set("recipe_book.reset", reset);
    }

    public boolean isRecipeBookKeepLastOpen() {
        return getBoolean("recipe_book.keep_last_open");
    }

    public void setRecipeBookKeepLastOpen(boolean keepLastOpen) {
        set("recipe_book.keep_last_open", keepLastOpen);
    }

    /**
     * @return whether recipe book search is enabled
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookSearchEnabled() {
        return getBoolean(RECIPE_BOOK_FEATURES + "search", true);
    }

    /**
     * @return whether displaying recipe uses is enabled
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookUsesEnabled() {
        return getBoolean(RECIPE_BOOK_FEATURES + "uses", true);
    }

    /**
     * @return whether recipe book favorites are enabled
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookFavoritesEnabled() {
        return getBoolean(RECIPE_BOOK_FEATURES + "favorites", true);
    }

    /**
     * @return whether recipe book crafting history is enabled
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookHistoryEnabled() {
        return getBoolean(RECIPE_BOOK_FEATURES + "history", true);
    }

    /**
     * @return whether the recipe book shows missing ingredients
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookMissingIngredientsEnabled() {
        return getBoolean(RECIPE_BOOK_FEATURES + "missing-ingredients", true);
    }

    /**
     * @return whether recipe book autofill is enabled
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookAutofillEnabled() {
        return getBoolean(RECIPE_BOOK_FEATURES + "autofill", true);
    }

    /**
     * @return the maximum permitted length of a search query
     * @since 4.19.1.4-ELY
     */
    public int getRecipeBookMaxQueryLength() {
        return getPositiveInt("recipe_book.search.max-query-length", DEFAULT_RECIPE_BOOK_QUERY_LENGTH);
    }

    /**
     * @return the maximum number of visible favorites
     * @since 4.19.1.4-ELY
     */
    public int getRecipeBookFavoritesLimit() {
        return getPositiveInt("recipe_book.limits.favorites", DEFAULT_RECIPE_BOOK_FAVORITES_LIMIT);
    }

    /**
     * @return the number of recent recipes retained per player
     * @since 4.19.1.4-ELY
     */
    public int getRecipeBookHistoryLimit() {
        return getPositiveInt("recipe_book.limits.history", DEFAULT_RECIPE_BOOK_HISTORY_LIMIT);
    }

    /**
     * @return the maximum number of entries in the recipe book navigation stack
     * @since 4.19.1.4-ELY
     */
    public int getRecipeBookNavigationMaxDepth() {
        return getPositiveInt("recipe_book.navigation.max-depth", DEFAULT_RECIPE_BOOK_NAVIGATION_DEPTH);
    }

    /**
     * @return whether inventory items can be clicked to navigate the recipe book
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookNavigationInventoryClicksEnabled() {
        return getBoolean("recipe_book.navigation.inventory-clicks", true);
    }

    /**
     * @return whether shift-click can request multiple crafts during autofill
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookAutofillShiftClickEnabled() {
        return getBoolean("recipe_book.autofill.shift-click", true);
    }

    /**
     * @return whether autofill protects special items
     * @since 4.19.1.4-ELY
     */
    public boolean isRecipeBookAutofillProtectSpecialItems() {
        return getBoolean("recipe_book.autofill.protect-special-items", true);
    }

    /**
     * @return the maximum workbench distance in blocks for autofill
     * @since 4.19.1.4-ELY
     */
    public double getRecipeBookAutofillMaxWorkbenchDistance() {
        double distance = getDouble("recipe_book.autofill.max-workbench-distance", DEFAULT_RECIPE_BOOK_WORKBENCH_DISTANCE);
        return Double.isFinite(distance) && distance >= 0 ? distance : DEFAULT_RECIPE_BOOK_WORKBENCH_DISTANCE;
    }

    private int getPositiveInt(String key, int fallback) {
        int value = getInt(key, fallback);
        return value > 0 ? value : fallback;
    }

    public boolean isAdvancedWorkbenchEnabled() {
        return getBoolean("crafting_table.enable");
    }

    public void setAdvancedWorkbenchEnabled(boolean enabled) {
        set("crafting_table.enable", enabled);
    }

    public boolean resetAdvancedWorkbench() {
        return getBoolean("crafting_table.reset");
    }

    public void setResetAdvancedWorkbench(boolean reset) {
        set("crafting_table.reset", reset);
    }

    @Deprecated
    public boolean isPrintingStacktrace() {
        return getDataSettings().printStackTrace();
    }

    public Set<String> getDisabledRecipes() {
        return new HashSet<>(getStringList("recipes.disabled_recipes"));
    }

    public void setDisabledRecipes(Set<NamespacedKey> recipes) {
        set("recipes.disabled_recipes", recipes.parallelStream().map(NamespacedKey::toString).toList());
    }

    public boolean isPrettyPrinting() {
        return getBoolean("recipes.pretty_printing");
    }

    public boolean isIaFix(){
        return getBoolean("recipes.ia_fix");
    }

    @Deprecated(forRemoval = true)
    public boolean isNMSBasedCrafting() {
        return false;
    }

    public void setPrettyPrinting(boolean prettyPrinting) {
        set("recipes.pretty_printing", prettyPrinting);
    }

    public boolean isDebug() {
        return getBoolean("debug");
    }

    public void setDebug(boolean debug) {
        set("debug", debug);
    }

    public boolean isLockedDown() {
        return getBoolean("recipes.lockdown");
    }

    public void toggleLockDown() {
        setLockDown(!isLockedDown());
    }

    public void setLockDown(boolean lockdown) {
        set("recipes.lockdown", lockdown);
    }

    public boolean isBrewingRecipes() {
        return getBoolean("recipes.brewing");
    }

    private <T> T getSetting(String key, Function<ConfigurationSection, T> creator) {
        ConfigurationSection section = getConfigurationSection(key);
        return section != null ? creator.apply(section) : null;
    }

    public DataSettings getDataSettings() {
        return getSetting("data", DataSettings::new);
    }

    public LocalStorageSettings getLocalStorageSettings() {
        return getSetting("local_storage", LocalStorageSettings::new);
    }

    public DatabaseSettings getDatabaseSettings() {
        return getSetting("database", DatabaseSettings::new);
    }

    public CookingSettings getFurnacesSettings() {
        return getSetting("cooking", CookingSettings::new);
    }

    public CauldronInteraction getCauldronInteraction() {
        return CauldronInteraction.valueOf(getString("workstation.cauldron.interaction", "NORMAL").toUpperCase(Locale.ROOT));
    }

    public void setCauldronInteraction(CauldronInteraction interaction) {
        set("workstation.cauldron.interaction", interaction.toString());
    }

    public enum CauldronInteraction {

        NORMAL,
        SNEAKING

    }

}
