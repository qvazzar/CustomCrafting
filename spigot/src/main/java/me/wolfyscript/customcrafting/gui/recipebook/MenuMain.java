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

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.recipebook.RecipeBookConfig;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.gui.CCWindow;
import me.wolfyscript.customcrafting.gui.main_gui.ClusterMain;
import me.wolfyscript.lib.net.kyori.adventure.text.Component;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiUpdate;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.InventoryView;
import org.jetbrains.annotations.Nullable;

import java.util.List;

class MenuMain extends CCWindow {

    private final ClusterRecipeBook cluster;

    MenuMain(ClusterRecipeBook cluster, CustomCrafting customCrafting) {
        super(cluster, ClusterRecipeBook.MAIN_MENU.getKey(), ClusterRecipeBook.INVENTORY_SIZE, customCrafting);
        this.cluster = cluster;
    }

    @Override
    public void onInit() {
        RecipeBookConfig config = customCrafting.getConfigHandler().getRecipeBookConfig();
        for (String categoryId : config.getSortedCategories()) {
            registerButton(new ButtonCategoryMain(categoryId, customCrafting));
        }
    }

    @Override
    public Component onUpdateTitle(Player player, @Nullable GUIInventory<CCCache> inventory, GuiHandler<CCCache> handler) {
        Component title = super.onUpdateTitle(player, inventory, handler);
        CacheEliteCraftingTable table = handler.getCustomCache().getRecipeBookCache().getEliteCraftingTable();
        return table == null ? title : ClusterRecipeBook.eliteCatalogTitle(customCrafting, table, Placeholder.component("title", title));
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
        RecipeBookConfig config = customCrafting.getConfigHandler().getRecipeBookConfig();
        RecipeBookConfig.CategoryAlign align = config.getCategoryAlign();
        List<String> categories = config.getSortedCategories();
        RecipeBookCache book = update.getGuiHandler().getCustomCache().getRecipeBookCache();
        int perRow = Math.clamp(align.getMaxPerRow(), 1, 9);
        int pageSize = perRow * 5;
        int lastPage = Math.max(0, (categories.size() - 1) / pageSize);
        book.setPage(Math.clamp(book.getPage(), 0, lastPage));
        int first = book.getPage() * pageSize;
        int end = Math.min(categories.size(), first + pageSize);
        int index = first;
        for (int row = 0; index < end; row++) {
            int[] slots = align.getAlign().getSlotsForAmount(Math.min(perRow, end - index));
            for (int offset : slots) {
                String categoryId = categories.get(index++);
                int defaultSlot = row * 9 + offset;
                int slot = align.getCustomSlot(categoryId).filter(value -> value >= 0 && value < ClusterRecipeBook.CARDS_PER_PAGE)
                        .orElse(defaultSlot);
                update.setButton(slot, "main_category." + categoryId);
            }
        }
        cluster.listControls(update, book.getPage() > 0, book.getPage() < lastPage, false);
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
