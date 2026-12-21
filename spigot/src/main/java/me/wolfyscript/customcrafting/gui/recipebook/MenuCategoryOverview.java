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

package me.wolfyscript.customcrafting.gui.recipebook;

import com.wolfyscript.utilities.bukkit.TagResolverUtil;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.recipebook.Category;
import me.wolfyscript.customcrafting.configs.recipebook.CategoryFilter;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache.Section;
import me.wolfyscript.customcrafting.gui.CCWindow;
import me.wolfyscript.customcrafting.gui.main_gui.ClusterMain;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.lib.net.kyori.adventure.platform.bukkit.BukkitComponentSerializer;
import me.wolfyscript.lib.net.kyori.adventure.text.Component;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiUpdate;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class MenuCategoryOverview extends CCWindow {

    private static final String TITLE = "inventories.recipe_book.category_overview.";
    private final BukkitTask containerTask;
    private final ClusterRecipeBook cluster;

    MenuCategoryOverview(ClusterRecipeBook cluster, CustomCrafting customCrafting) {
        super(cluster, ClusterRecipeBook.CATEGORY_OVERVIEW.getKey(), ClusterRecipeBook.INVENTORY_SIZE, customCrafting);
        this.cluster = cluster;
        this.containerTask = Bukkit.getScheduler().runTaskTimer(customCrafting, () -> {
            for (int i = 0; i < ClusterRecipeBook.CARDS_PER_PAGE; i++) {
                if (cluster.getButton(ButtonContainerRecipeBook.key(i)) instanceof ButtonContainerRecipeBook button) {
                    button.cycle();
                }
            }
        }, 1, Math.max(1, customCrafting.getConfigHandler().getRecipeBookConfig().getVariationCycle().getPeriodRecipe()));
    }

    public void reset() {
        containerTask.cancel();
    }

    @Override
    public void onInit() {
    }

    @Override
    public Component onUpdateTitle(Player player, @Nullable GUIInventory<CCCache> inventory, GuiHandler<CCCache> handler) {
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        CacheEliteCraftingTable table = book.getEliteCraftingTable();
        if (table != null && book.getSection() == Section.CATEGORY
                && customCrafting.getConfigHandler().getRecipeBookConfig().getSortedCategories().size() == 1) {
            Component title = wolfyUtilities.getLanguageAPI().getComponent("inventories.recipe_book.main_menu.gui_name");
            return ClusterRecipeBook.eliteCatalogTitle(customCrafting, table, Placeholder.component("title", title));
        }
        String key = switch (book.getSection()) {
            case SEARCH -> "search_title";
            case FAVORITES -> "favorites_title";
            case HISTORY -> "history_title";
            case USES -> "uses_title";
            case OBTAINING -> "obtaining_title";
            default -> "gui_name";
        };
        if (book.getCategory() == null || book.getSection() != Section.CATEGORY) {
            return wolfyUtilities.getLanguageAPI().getComponent(TITLE + key);
        }
        String title = book.getCategory().getTitle();
        if (title.contains("§")) {
            title = getChat().getMiniMessage().serialize(BukkitComponentSerializer.legacy().deserialize(title));
        }
        Component categoryTitle = wolfyUtilities.getLanguageAPI().getComponent(TITLE + key, TagResolverUtil.papi(player),
                Placeholder.parsed("category_name", wolfyUtilities.getLanguageAPI().replaceKeys(title)));
        return table == null ? categoryTitle
                : ClusterRecipeBook.eliteCatalogTitle(customCrafting, table, Placeholder.component("title", categoryTitle));
    }

    @Override
    public void onUpdateAsync(GuiUpdate<CCCache> update) {
        GuiHandler<CCCache> handler = update.getGuiHandler();
        if (!handler.isWindowOpen() || handler.getWindow() != this || handler.getCustomCache().getRecipeBookCache().isReplacedScreen(update.inventory())) return;
        handler.getCustomCache().getButtons(this).clear();
        super.onUpdateAsync(update);
        if (!customCrafting.getConfigHandler().getConfig().isGUIDrawBackground()) {
            for (int slot = 0; slot < ClusterRecipeBook.INVENTORY_SIZE; slot++) {
                update.setButton(slot, ClusterMain.EMPTY);
            }
        }
        Player player = update.getPlayer();
        RecipeBookCache book = update.getGuiHandler().getCustomCache().getRecipeBookCache();
        List<List<CustomRecipe<?>>> entries = entries(book, player);
        int pageSize = ClusterRecipeBook.CARDS_PER_PAGE;
        int lastPage = Math.max(0, (entries.size() - 1) / pageSize);
        book.setPage(Math.clamp(book.getPage(), 0, lastPage));
        int start = book.getPage() * pageSize;
        for (int slot = 0; slot < pageSize && start + slot < entries.size(); slot++) {
            if (cluster.getButton(ButtonContainerRecipeBook.key(slot)) instanceof ButtonContainerRecipeBook button) {
                button.setRecipes(update.getGuiHandler(), entries.get(start + slot), player);
                update.setButton(slot, ButtonContainerRecipeBook.namespacedKey(slot));
            }
        }
        if (entries.isEmpty()) update.setButton(pageSize / 2, ClusterRecipeBook.NO_RESULTS);
        boolean filter = book.getCategory() != null && book.getCategoryFilter().isPresent();
        cluster.listControls(update, book.getPage() > 0, book.getPage() < lastPage, filter);
    }

    private List<List<CustomRecipe<?>>> entries(RecipeBookCache book, Player player) {
        Category category = book.getCategory();
        CategoryFilter filter = category == null ? null : book.getCategoryFilter().orElse(null);
        CacheEliteCraftingTable table = book.getEliteCraftingTable();
        if (book.getSection() == Section.CATEGORY && category != null) {
            return category.getRecipeList(player, filter, table).stream()
                    .map(container -> container.getRecipes(player, table, filter))
                    .filter(recipes -> !recipes.isEmpty())
                    .toList();
        }
        List<CustomRecipe<?>> matches = switch (book.getSection()) {
            case FAVORITES, HISTORY -> cluster.personal().entries(book, player);
            case SEARCH -> ClusterRecipeBook.canSearch(customCrafting, player)
                    ? customCrafting.getRecipeBookIndex().search(player, book.getQuery(), category, book.getSearchFilter().orElse(null), table)
                    : List.of();
            case USES -> ClusterRecipeBook.canUse(customCrafting, player)
                    ? customCrafting.getRecipeBookIndex().lookup(player, book.getLookupItem(), true, table) : List.of();
            case OBTAINING -> customCrafting.getRecipeBookIndex().lookup(player, book.getLookupItem(), false, table);
            default -> List.of();
        };
        return matches.stream().map(recipe -> List.<CustomRecipe<?>>of(recipe)).toList();
    }

    @Override
    protected boolean interceptInteraction(GuiHandler<CCCache> handler, GUIInventory<CCCache> inventory, InventoryInteractEvent event) {
        return ClusterRecipeBook.interceptMiddleClick(customCrafting, handler, inventory, event);
    }

    @Override
    public boolean onClose(GuiHandler<CCCache> handler, GUIInventory<CCCache> inventory, InventoryView view) {
        ClusterRecipeBook.closeBook(customCrafting, handler, view.getTopInventory());
        return super.onClose(handler, inventory, view);
    }
}
