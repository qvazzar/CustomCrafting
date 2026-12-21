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

package me.wolfyscript.customcrafting.gui.elite_crafting;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.gui.CCCluster;
import me.wolfyscript.customcrafting.gui.recipebook.ButtonContainerIngredient;
import me.wolfyscript.customcrafting.utils.PlayerUtil;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.InventoryAPI;
import me.wolfyscript.utilities.api.inventory.gui.button.buttons.ActionButton;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public class EliteCraftingCluster extends CCCluster {

    public static final String KEY = "crafting";
    public static final NamespacedKey RECIPE_BOOK = new NamespacedKey(KEY, "recipe_book");

    public EliteCraftingCluster(InventoryAPI<CCCache> inventoryAPI, CustomCrafting customCrafting) {
        super(inventoryAPI, KEY, customCrafting);
    }

    @Override
    public void onInit() {
        registerGuiWindow(new CraftingWindow2(this, customCrafting));
        registerGuiWindow(new CraftingWindow3(this, customCrafting));
        registerGuiWindow(new CraftingWindow4(this, customCrafting));
        registerGuiWindow(new CraftingWindow5(this, customCrafting));
        registerGuiWindow(new CraftingWindow6(this, customCrafting));
        setEntry(new NamespacedKey(KEY, "crafting_3"));

        registerButton(new ActionButton<>(RECIPE_BOOK.getKey(), Material.KNOWLEDGE_BOOK, (cache, guiHandler, player, inventory, slot, event) -> {
            openBook(guiHandler);
            return true;
        }));
    }

    static void openBook(GuiHandler<CCCache> handler) {
        CCCache cache = handler.getCustomCache();
        ButtonContainerIngredient.resetButtons(handler);
        cache.getRecipeBookCache().setEliteCraftingTable(cache.getEliteWorkbench());
        PlayerUtil.openRecipeBook(handler.getPlayer());
    }

    private static NamespacedKey gridWindow(CacheEliteCraftingTable table) {
        return new NamespacedKey(KEY, "crafting_grid" + table.getCurrentGridSize());
    }

    /** @since 4.19.1.4-ELY */
    public static boolean canReturn(CustomCrafting plugin, GuiHandler<CCCache> handler, CacheEliteCraftingTable table) {
        var window = handler.getInvAPI().getGuiWindow(gridWindow(table));
        return window != null && handler.getPlayer().hasPermission(window.getPermission())
                && table.getSettings() != null && table.getSettings().isEnabled()
                && table.getSession().workbench(plugin, handler.getPlayer()) != null;
    }

    /** @since 4.19.1.4-ELY */
    public static void openGrid(GuiHandler<CCCache> handler, CacheEliteCraftingTable table) {
        handler.openWindow(gridWindow(table));
    }

    /** @since 4.19.1.4-ELY */
    public static void finishBook(GuiHandler<CCCache> handler, Inventory inventory) {
        CCCache cache = handler.getCustomCache();
        CacheEliteCraftingTable table = cache.getRecipeBookCache().getEliteCraftingTable();
        if (table != null && table == cache.getEliteWorkbench() && table.getSession().owns(inventory)) {
            finish(cache, handler.getPlayer());
        }
    }

    /** @since 4.19.1.4-ELY */
    public static void finish(CCCache cache, Player player) {
        CacheEliteCraftingTable table = cache.getEliteWorkbench();
        if (table == null || table.getContents() == null) return;
        ItemStack[] contents = table.getContents();
        table.getSession().finish(player, contents, () -> {
            table.setContents(null);
            table.setResult(null);
            table.setSettings(null);
            table.setCustomItem(null);
            table.setCurrentGridSize((byte) 0);
            cache.getRecipeBookCache().setEliteCraftingTable(null);
            cache.setEliteWorkbench(new CacheEliteCraftingTable());
        });
    }
}
