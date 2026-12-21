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

package me.wolfyscript.customcrafting.listeners;

import com.wolfyscript.utilities.bukkit.gui.GUIInventoryHolder;
import com.wolfyscript.utilities.bukkit.items.CustomItemBlockData;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.customitem.EliteCraftingTableSettings;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.gui.elite_crafting.EliteCraftingCluster;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeBook;
import me.wolfyscript.utilities.api.WolfyUtilities;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

public class EliteWorkbenchListener implements Listener {

    private final WolfyUtilities api;

    public EliteWorkbenchListener(WolfyUtilities api) {
        this.api = api;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (!event.useInteractedBlock().equals(Event.Result.DENY) && event.getAction().equals(Action.RIGHT_CLICK_BLOCK) && !event.getPlayer().isSneaking()) {
            var block = event.getClickedBlock();
            if (block == null) {
                return;
            }
            api.getCore().getPersistentStorage().getOrCreateWorldStorage(block.getWorld()).getBlock(block.getLocation())
                .flatMap(blockData -> blockData.getData(CustomItemBlockData.ID, CustomItemBlockData.class))
                .ifPresent(blockData -> blockData.getCustomItem().ifPresent(customItem -> customItem.getData(EliteCraftingTableSettings.class).ifPresent(settings -> {
                    if (settings.isEnabled()) {
                        event.setCancelled(true);
                        GuiHandler<CCCache> guiHandler = api.getInventoryAPI(CCCache.class).getGuiHandler(event.getPlayer());
                        int size = settings.getGridSize();
                        if (size < 2 || size > 6) return;
                        finish(guiHandler.getCustomCache(), event.getPlayer());
                        CacheEliteCraftingTable table = new CacheEliteCraftingTable();
                        table.getSession().bind(block, blockData);
                        table.setCustomItem(customItem);
                        table.setSettings(settings);
                        table.setCurrentGridSize((byte) size);
                        table.setContents(new ItemStack[size * size]);
                        guiHandler.getCustomCache().setEliteWorkbench(table);
                        guiHandler.openWindow(new NamespacedKey(EliteCraftingCluster.KEY, "crafting_grid" + size));
                    }
                })));
        }
    }

    /** @since 4.19.1.4-ELY */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player) || !api.getInventoryAPI(CCCache.class).hasGuiHandler(player)) return;
        GuiHandler<CCCache> handler = api.getInventoryAPI(CCCache.class).getGuiHandler(player);
        CCCache cache = handler.getCustomCache();
        CacheEliteCraftingTable table = cache.getEliteWorkbench();
        if (event.getInventory().getHolder() instanceof GUIInventoryHolder<?> holder && holder.guiHandler() == handler) {
            String cluster = holder.window().getCluster().getId();
            if (EliteCraftingCluster.KEY.equals(cluster)) {
                if (handler.getWindow() != holder.window() || table == null || !table.getSession().openGrid(event.getInventory())) {
                    event.setCancelled(true);
                } else if (table.getSession().hasPendingAutofill() && api.getInventoryAPI(CCCache.class).getPlugin() instanceof CustomCrafting plugin) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (cache.getEliteWorkbench() == table && player.getOpenInventory().getTopInventory().equals(event.getInventory())) {
                            table.getSession().applyPendingAutofill(player.getOpenInventory());
                        }
                    });
                } else {
                    cache.getRecipeBookCache().setEliteCraftingTable(null);
                }
                return;
            }
            if (ClusterRecipeBook.KEY.equals(cluster) && table != null && cache.getRecipeBookCache().getEliteCraftingTable() == table) {
                table.getSession().openBook(event.getInventory(), table.getContents());
                table.setResult(null);
                clearRecipe(player);
                return;
            }
        }
        finish(cache, player);
    }

    /** @since 4.19.1.4-ELY */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCancelledOpen(InventoryOpenEvent event) {
        if (!event.isCancelled() || !(event.getPlayer() instanceof Player player)
                || !(event.getInventory().getHolder() instanceof GUIInventoryHolder<?> holder)
                || !api.getInventoryAPI(CCCache.class).hasGuiHandler(player)) return;
        GuiHandler<CCCache> handler = api.getInventoryAPI(CCCache.class).getGuiHandler(player);
        if (holder.guiHandler() != handler || holder.window() != handler.getWindow()) return;
        CCCache cache = handler.getCustomCache();
        CacheEliteCraftingTable table = cache.getEliteWorkbench();
        if (table == null) return;
        if (table.getSession().isOpening(event.getInventory()) || table.getSession().owns(event.getInventory())
                || (ClusterRecipeBook.KEY.equals(holder.window().getCluster().getId())
                && cache.getRecipeBookCache().getEliteCraftingTable() == table)) {
            finish(cache, player);
        }
    }

    /** @since 4.19.1.4-ELY */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (api.getInventoryAPI(CCCache.class).hasGuiHandler(player)) {
            finish(api.getInventoryAPI(CCCache.class).getGuiHandler(player).getCustomCache(), player);
        }
    }

    private void finish(CCCache cache, Player player) {
        if (cache.getEliteWorkbench() == null || cache.getEliteWorkbench().getContents() == null) return;
        clearRecipe(player);
        EliteCraftingCluster.finish(cache, player);
    }

    private void clearRecipe(Player player) {
        if (api.getInventoryAPI(CCCache.class).getPlugin() instanceof CustomCrafting plugin) {
            plugin.getCraftManager().remove(player.getUniqueId());
        }
    }
}
