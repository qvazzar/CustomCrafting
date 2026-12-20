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
import me.wolfyscript.customcrafting.recipes.RecipeType;
import me.wolfyscript.customcrafting.recipes.data.CraftingData;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.utils.CraftManager;
import me.wolfyscript.utilities.api.inventory.gui.button.ButtonState;
import me.wolfyscript.utilities.api.inventory.gui.button.buttons.ItemInputButton;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

class ButtonSlotResult extends ItemInputButton<CCCache> {

    ButtonSlotResult(CustomCrafting customCrafting) {
        super("result_slot", new ButtonState<>("", Material.AIR,
                (cache, guiHandler, player, inventory, slot, event) -> true,
                (cache, guiHandler, player, inventory, itemStack, slot, b) ->
                        prepare(customCrafting, cache.getEliteWorkbench(), player, player.getOpenInventory()),
                (hashMap, cache, guiHandler, player, inventory, itemStack, slot, help) -> {
                    ItemStack result = cache.getEliteWorkbench().getResult();
                    return result != null ? result : new ItemStack(Material.AIR);
                }));
    }

    static CraftingData preview(CustomCrafting plugin, CacheEliteCraftingTable table,
                                Conditions.Data conditions, ItemStack[] matrix) {
        return plugin.getCraftManager().previewCraftingMatrix(CraftManager.MatrixData.of(matrix), conditions,
                RecipeType.Container.ELITE_CRAFTING,
                table.isAdvancedCraftingRecipes() ? RecipeType.Container.CRAFTING : null).orElse(null);
    }

    static void prepare(CustomCrafting customCrafting, CacheEliteCraftingTable table, Player player, InventoryView view) {
        if (table.getSession().hasPendingAutofill()) return;
        Block block = table.getSession().workbench(customCrafting, player);
        if (block == null) {
            customCrafting.getCraftManager().remove(player.getUniqueId());
            table.setResult(null);
            return;
        }
        CraftingData recipe = customCrafting.getCraftManager().checkCraftingMatrix(
                table.getContents(),
                Conditions.Data.of(player).setBlock(block).setInventoryView(view).setEliteCraftingTableSettings(table.getSettings()),
                RecipeType.Container.ELITE_CRAFTING,
                table.isAdvancedCraftingRecipes() ? RecipeType.Container.CRAFTING : null
        ).orElse(null);
        table.prepareResult(recipe, recipe == null ? null : recipe.getResult().item(recipe, player, block));
    }
}
