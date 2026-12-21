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

package me.wolfyscript.customcrafting.data.cache;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.recipebook.Category;
import me.wolfyscript.customcrafting.configs.recipebook.CategoryFilter;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.recipebook.RecipeQuery;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.IntSupplier;

public class RecipeBookCache {

    private final CustomCrafting customCrafting;
    private final IntSupplier maxNavigationDepth;
    private CacheEliteCraftingTable eliteCraftingTable;
    private Category category;
    private CategoryFilter categoryFilter;

    private int page;
    private int subFolderPage;
    private Map<StackReference, List<CustomRecipe<?>>> cachedSubFolderRecipes;
    private List<StackReference> researchItems;

    private boolean prepareRecipe;
    private final RecipeBookNavigation<BookPage> navigation = new RecipeBookNavigation<>();
    private Section section = Section.MAIN;
    private RecipeQuery query;
    private ItemStack lookupItem;
    private List<CustomRecipe<?>> detailRecipes;
    private CustomRecipe<?> detailSelection;
    private CustomRecipe<?> preparedRecipe;
    private Inventory replacedScreen;
    private long navigationRevision;

    /** @since 4.19.1.4-ELY */
    public enum Section {
        MAIN, CATEGORY, SEARCH, OBTAINING, USES, FAVORITES, HISTORY, RECIPE;

        /** @since 4.19.1.4-ELY */
        public boolean isPersonal() {
            return this == FAVORITES || this == HISTORY;
        }
    }

    private record BookPage(Section section, Category category, CategoryFilter filter, int page,
                            RecipeQuery query, ItemStack lookupItem, List<CustomRecipe<?>> detailRecipes,
                            CustomRecipe<?> detailSelection, int detailPage) {
    }

    public RecipeBookCache(CustomCrafting customCrafting) {
        this(customCrafting, () -> customCrafting.getConfigHandler().getConfig().getRecipeBookNavigationMaxDepth());
    }

    RecipeBookCache(CustomCrafting customCrafting, IntSupplier maxNavigationDepth) {
        this.customCrafting = customCrafting;
        this.maxNavigationDepth = maxNavigationDepth;
        this.page = 0;
        this.subFolderPage = 0;
        this.category = null;
        this.categoryFilter = null;
        this.researchItems = new ArrayList<>();
        this.cachedSubFolderRecipes = new HashMap<>();
        this.eliteCraftingTable = null;
        this.prepareRecipe = true;
    }

    public CustomRecipe<?> getCurrentRecipe() {
        if (section == Section.RECIPE) return preparedRecipe;
        List<CustomRecipe<?>> recipes = getSubFolderRecipes();
        if (getSubFolderPage() >= 0 && getSubFolderPage() < recipes.size()) {
            return recipes.get(getSubFolderPage());
        }
        return null;
    }

    public void setPrepareRecipe(boolean prepareRecipe) {
        this.prepareRecipe = prepareRecipe;
        if (prepareRecipe) preparedRecipe = null;
    }

    public boolean isPrepareRecipe() {
        return prepareRecipe;
    }

    public CacheEliteCraftingTable getEliteCraftingTable() {
        return eliteCraftingTable;
    }

    public void setEliteCraftingTable(CacheEliteCraftingTable eliteCraftingTable) {
        if (this.eliteCraftingTable != eliteCraftingTable) {
            resetIndexedData();
            this.eliteCraftingTable = eliteCraftingTable;
        }
    }

    public boolean hasEliteCraftingTable() {
        return getEliteCraftingTable() != null;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    @NotNull
    public Optional<CategoryFilter> getCategoryFilter() {
        return Optional.ofNullable(categoryFilter != null ? categoryFilter : customCrafting.getConfigHandler().getRecipeBookConfig().getFilter(0));
    }

    public void setCategoryFilter(CategoryFilter categoryFilter) {
        this.categoryFilter = categoryFilter;
    }

    /** @since 4.19.1.4-ELY */
    public Optional<CategoryFilter> getSearchFilter() {
        return Optional.ofNullable(categoryFilter);
    }

    /** @since 4.19.1.4-ELY */
    public void replaceScreen(Inventory screen) {
        replacedScreen = screen;
    }

    /** @since 4.19.1.4-ELY */
    public boolean isReplacedScreen(Inventory screen) {
        return screen.equals(replacedScreen);
    }

    /** @since 4.19.1.4-ELY */
    public long getNavigationRevision() {
        return navigationRevision;
    }

    /** @since 4.19.1.4-ELY */
    public Section getSection() {
        return section;
    }

    /** @since 4.19.1.4-ELY */
    public RecipeQuery getQuery() {
        return query;
    }

    /** @since 4.19.1.4-ELY */
    public ItemStack getLookupItem() {
        return lookupItem;
    }

    /** @since 4.19.1.4-ELY */
    public void home(Category onlyCategory) {
        navigation.clear();
        clearLegacyLookup();
        restore(new BookPage(onlyCategory == null ? Section.MAIN : Section.CATEGORY,
                onlyCategory, null, 0, null, null, null, null, 0));
    }

    /** @since 4.19.1.4-ELY */
    public void openCategory(Category selectedCategory) {
        navigate(new BookPage(Section.CATEGORY, selectedCategory, null, 0, null, null, null, null, 0));
    }

    /** @since 4.19.1.4-ELY */
    public void openSearch(RecipeQuery search) {
        clearLegacyLookup();
        Section target = section.isPersonal() ? section : Section.SEARCH;
        navigate(new BookPage(target, category, null, 0, search, null, null, null, 0));
    }

    /** @since 4.19.1.4-ELY */
    public void openPersonal(Section personal) {
        if (!personal.isPersonal()) {
            throw new IllegalArgumentException("Expected a personal recipe book section");
        }
        navigate(new BookPage(personal, null, null, 0, null, null, null, null, 0));
    }

    /** @since 4.19.1.4-ELY */
    public void openLookup(ItemStack item, boolean uses) {
        navigate(new BookPage(uses ? Section.USES : Section.OBTAINING, null, null, 0, null, item.clone(), null, null, 0));
    }

    /** @since 4.19.1.4-ELY */
    public void openRecipe(List<CustomRecipe<?>> recipes, int startPage) {
        navigate(new BookPage(Section.RECIPE, category, categoryFilter, 0, null, null, List.copyOf(recipes),
                recipes.isEmpty() ? null : recipes.get(Math.clamp(startPage, 0, recipes.size() - 1)), startPage));
    }

    /** @since 4.19.1.4-ELY */
    public boolean back() {
        BookPage previous = navigation.back();
        if (previous == null) return false;
        restore(previous);
        return true;
    }

    private void navigate(BookPage target) {
        navigation.push(new BookPage(section, category, categoryFilter, page, query, lookupItem, detailRecipes,
                detailSelection, subFolderPage), maxNavigationDepth.getAsInt());
        restore(target);
    }

    private void restore(BookPage restored) {
        navigationRevision++;
        section = restored.section();
        category = restored.category();
        categoryFilter = restored.filter();
        page = restored.page();
        query = restored.query();
        lookupItem = restored.lookupItem();
        detailRecipes = restored.detailRecipes();
        detailSelection = restored.detailSelection();
        subFolderPage = restored.detailPage();
        setPrepareRecipe(true);
    }

    public int getSubFolder() {
        return section == Section.RECIPE ? 1 : researchItems.size();
    }

    public List<CustomRecipe<?>> getSubFolderRecipes() {
        return detailRecipes == null ? cachedSubFolderRecipes.getOrDefault(getResearchItem(), List.of()) : detailRecipes;
    }

    /** @since 4.19.1.4-ELY */
    public List<CustomRecipe<?>> getVisibleDetails(Player player) {
        return getSubFolderRecipes().stream()
                .filter(recipe -> customCrafting.getRecipeBookIndex().visible(player, recipe, eliteCraftingTable))
                .toList();
    }

    /** @since 4.19.1.4-ELY */
    public int getVisibleDetailPage(List<CustomRecipe<?>> recipes) {
        int selected = detailSelection == null ? -1 : recipes.indexOf(detailSelection);
        return selected >= 0 ? selected : Math.clamp(subFolderPage, 0, Math.max(0, recipes.size() - 1));
    }

    /** @since 4.19.1.4-ELY */
    public void selectDetail(List<CustomRecipe<?>> recipes, int selectedPage) {
        subFolderPage = selectedPage;
        detailSelection = recipes.get(selectedPage);
    }

    /** @since 4.19.1.4-ELY */
    public void prepareVisibleRecipe(GuiHandler<CCCache> handler, CustomRecipe<?> recipe) {
        if (prepareRecipe || preparedRecipe != recipe) {
            preparedRecipe = recipe;
            applyRecipeToButtons(handler, recipe);
            prepareRecipe = false;
        }
    }

    /** @since 4.19.1.4-ELY */
    public CustomRecipe<?> getPreparedRecipe() {
        return preparedRecipe;
    }

    public void setSubFolderRecipes(StackReference customItem, List<CustomRecipe<?>> subFolderRecipes) {
        this.cachedSubFolderRecipes.put(customItem, subFolderRecipes);
    }

    public int getSubFolderPage() {
        return subFolderPage;
    }

    public void setSubFolderPage(int subFolderPage) {
        this.subFolderPage = subFolderPage;
    }

    /**
     * Drops navigation states and recipe lists tied to the previous index.
     */
    public void resetIndexedData() {
        replacedScreen = null;
        home(null);
    }

    private void clearLegacyLookup() {
        cachedSubFolderRecipes = new HashMap<>();
        researchItems = new ArrayList<>();
    }

    /**
     * Ends navigation and optionally keeps the last ordinary recipe card for the next open.
     *
     * @since 4.19.1.4-ELY
     */
    public void close(Inventory screen, boolean keepLastOpen) {
        BookPage lastRecipe = keepLastOpen && !hasEliteCraftingTable() && section == Section.RECIPE
                && detailRecipes != null
                ? new BookPage(Section.RECIPE, null, null, 0, null, null, detailRecipes, detailSelection, subFolderPage)
                : null;
        setEliteCraftingTable(null);
        home(null);
        if (lastRecipe != null) {
            restore(lastRecipe);
        }
        replaceScreen(screen);
    }

    public List<StackReference> getResearchItems() {
        return researchItems;
    }

    public void addResearchItem(StackReference item) {
        researchItems.add(0, item);
    }

    public void removePreviousResearchItem() {
        if (!researchItems.isEmpty()) {
            researchItems.remove(0);
        }
    }

    public void setResearchItems(List<StackReference> researchItems) {
        this.researchItems = researchItems;
    }

    public StackReference getResearchItem() {
        return !getResearchItems().isEmpty() ? getResearchItems().get(0) : null;
    }

    public void applyRecipeToButtons(GuiHandler<CCCache> guiHandler, CustomRecipe<?> recipe) {
        recipe.prepareMenu(guiHandler, guiHandler.getInvAPI().getGuiCluster("recipe_book"));
    }

    public void setCachedSubFolderRecipes(Map<StackReference, List<CustomRecipe<?>>> cachedSubFolderRecipes) {
        this.cachedSubFolderRecipes = cachedSubFolderRecipes;
    }
}
