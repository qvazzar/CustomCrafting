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

package me.wolfyscript.customcrafting.utils;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.CCPlayerData;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache.Section;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeBook;
import me.wolfyscript.utilities.api.WolfyUtilCore;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public class PlayerUtil {

    private PlayerUtil() {
    }

    public static CCPlayerData getStore(Player player) {
        if (player == null) {
            return CCPlayerData.createDefault();
        }
        return WolfyUtilCore.getInstance().getPersistentStorage().getOrCreatePlayerStorage(player)
            .computeIfAbsent(CCPlayerData.class, (type) -> CCPlayerData.createDefault())
            .orElseThrow(() -> new IllegalStateException("Failed to get and apply default player data for " + player.getName() + "!"));
    }

    public static CCPlayerData getStore(UUID uuid) {
        return getStore(Bukkit.getPlayer(uuid));
    }

    public static void openRecipeBook(Player player) {
        CustomCrafting plugin = CustomCrafting.inst();
        GuiHandler<CCCache> handler = plugin.getApi().getInventoryAPI(CCCache.class).getGuiHandler(player);
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        CacheEliteCraftingTable table = getRecipeBookContext(handler);
        book.setEliteCraftingTable(table);
        boolean singleCategory = plugin.getConfigHandler().getRecipeBookConfig().getSortedCategories().size() == 1;
        if (!plugin.getConfigHandler().getConfig().isRecipeBookKeepLastOpen() || singleCategory && book.getSection() == Section.MAIN) {
            ClusterRecipeBook.openHome(plugin, handler);
        } else {
            ClusterRecipeBook.openCurrent(handler);
        }
    }

    /** @since 4.19.1.4-ELY */
    public static void openRecipeBook(Player player, CustomRecipe<?> recipe) {
        CustomCrafting plugin = CustomCrafting.inst();
        GuiHandler<CCCache> handler = plugin.getApi().getInventoryAPI(CCCache.class).getGuiHandler(player);
        CacheEliteCraftingTable table = getRecipeBookContext(handler);
        if (!plugin.getRecipeBookIndex().visible(player, recipe, table)) return;
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        book.setEliteCraftingTable(table);
        if (book.getSection() == Section.MAIN && plugin.getConfigHandler().getRecipeBookConfig().getSortedCategories().size() == 1) {
            book.home(plugin.getConfigHandler().getRecipeBookConfig().getCategory(0));
        }
        book.openRecipe(List.of(recipe), 0);
        ClusterRecipeBook.openCurrent(handler);
    }

    /** @since 4.19.1.4-ELY */
    public static CacheEliteCraftingTable getRecipeBookContext(GuiHandler<CCCache> handler) {
        Player player = handler.getPlayer();
        CacheEliteCraftingTable table = handler.getCustomCache().getEliteWorkbench();
        return player != null && table != null && table.getContents() != null
                && table.getSession().owns(player.getOpenInventory().getTopInventory()) ? table : null;
    }
}
