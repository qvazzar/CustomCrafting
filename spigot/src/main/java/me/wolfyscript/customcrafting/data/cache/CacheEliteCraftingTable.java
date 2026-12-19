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

import me.wolfyscript.customcrafting.configs.customitem.EliteCraftingTableSettings;
import me.wolfyscript.utilities.api.inventory.custom_items.CustomItem;
import me.wolfyscript.customcrafting.recipes.data.CraftingData;
import me.wolfyscript.customcrafting.gui.elite_crafting.WorkbenchSession;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public class CacheEliteCraftingTable {

    private final WorkbenchSession session = new WorkbenchSession();
    private byte currentGridSize;
    private EliteCraftingTableSettings settings;
    private CustomItem customItem;
    private ItemStack result;
    private ItemStack[] contents;
    private Inventory pendingGrid;
    private CraftingData preparedRecipe;

    public CacheEliteCraftingTable() {
        this.contents = null;
        this.currentGridSize = 3;
        this.result = new ItemStack(Material.AIR);
        this.settings = null;
    }

    /** @since 4.19.1.4-ELY */
    public WorkbenchSession getSession() {
        return session;
    }

    public ItemStack[] getContents() {
        return contents;
    }

    public void setContents(ItemStack[] contents) {
        this.contents = contents;
        pendingGrid = null;
        preparedRecipe = null;
    }

    public byte getCurrentGridSize() {
        return currentGridSize;
    }

    public void setCurrentGridSize(byte currentGridSize) {
        this.currentGridSize = currentGridSize;
    }

    public ItemStack getResult() {
        return result;
    }

    public void setResult(ItemStack result) {
        this.result = result;
        preparedRecipe = null;
    }

    /** @since 4.19.1.4-ELY */
    public void prepareResult(CraftingData recipe, ItemStack result) {
        this.result = result;
        this.preparedRecipe = recipe;
    }

    /** @since 4.19.1.4-ELY */
    public boolean isPrepared(CraftingData recipe) {
        return recipe != null && recipe == preparedRecipe;
    }

    /** @since 4.19.1.4-ELY */
    public void awaitGridUpdate(Inventory inventory) {
        pendingGrid = inventory;
    }

    /** @since 4.19.1.4-ELY */
    public boolean awaitsGridUpdate(Inventory inventory) {
        return pendingGrid != null && pendingGrid.equals(inventory);
    }

    public boolean isAdvancedCraftingRecipes() {
        return settings != null && settings.isAdvancedRecipes();
    }

    public EliteCraftingTableSettings getSettings() {
        return settings;
    }

    public CustomItem getCustomItem() {
        return customItem;
    }

    public void setCustomItem(CustomItem customItem) {
        this.customItem = customItem;
    }

    public void setSettings(EliteCraftingTableSettings settings) {
        this.settings = settings;
    }
}
