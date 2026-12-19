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
import me.wolfyscript.customcrafting.gui.CCWindow;
import me.wolfyscript.customcrafting.gui.main_gui.ClusterMain;
import me.wolfyscript.customcrafting.recipes.data.CraftingData;
import me.wolfyscript.utilities.api.inventory.gui.GuiCluster;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiUpdate;
import me.wolfyscript.utilities.api.inventory.gui.button.ButtonState;
import me.wolfyscript.utilities.api.inventory.gui.button.CallbackButtonRender;
import me.wolfyscript.utilities.api.inventory.gui.button.buttons.DummyButton;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.util.List;
import java.util.Map;

abstract class CraftingWindow extends CCWindow {

    protected static final String RESULT = "result_slot";
    static final List<Integer> RESULT_SLOTS = List.of(16, 25, 43);
    private static final long WARNING_INTERVAL = Duration.ofMinutes(1).toMillis();
    private long nextMismatchWarning;
    protected final int gridSize;

    protected CraftingWindow(GuiCluster<CCCache> cluster, String namespace, int size, CustomCrafting customCrafting, int gridSize) {
        super(cluster, namespace, size, customCrafting);
        setForceSyncUpdate(true);
        this.gridSize = gridSize;
    }

    @Override
    protected boolean interceptInteraction(GuiHandler<CCCache> handler, GUIInventory<CCCache> inventory, InventoryInteractEvent event) {
        if (event.isCancelled()) return true;
        InventoryView view = event.getView();
        Player player = handler.getPlayer();
        CCCache cache = handler.getCustomCache();
        CacheEliteCraftingTable table = cache.getEliteWorkbench();
        int resultSlot = cache.getButtons(this).entrySet().stream()
                .filter(entry -> RESULT.equals(entry.getValue()))
                .mapToInt(Map.Entry::getKey).findFirst().orElse(-1);
        if (table == null || resultSlot < 0 || table.getCurrentGridSize() != gridSize || table.getContents() == null) {
            event.setCancelled(true);
            reportMismatch(player);
            return true;
        }

        WorkbenchCollection grid = new WorkbenchCollection(gridSize, getGridX());
        if (table.awaitsGridUpdate(view.getTopInventory())) {
            table.setContents(grid.readGrid(view));
            refreshResult(table, player, view, resultSlot);
            if (event instanceof InventoryClickEvent click && click.getRawSlot() == resultSlot) {
                // The result was empty when this click arrived.
                event.setCancelled(true);
                return true;
            }
        }
        int topSize = view.getTopInventory().getSize();
        WorkbenchCollection.Action action = switch (event) {
            case InventoryClickEvent click -> grid.clickAction(click, topSize, resultSlot);
            case InventoryDragEvent drag -> grid.dragAction(drag, topSize);
            default -> WorkbenchCollection.Action.CANCEL;
        };
        if (action == WorkbenchCollection.Action.BUTTON) return false;
        if (action == WorkbenchCollection.Action.VANILLA) return true;
        if (action == WorkbenchCollection.Action.SYNC_GRID) {
            if (!grid.matchesGrid(view, table.getContents())) {
                event.setCancelled(true);
                clearResult(table, player, view, resultSlot);
                reportMismatch(player);
                return true;
            }
            clearResult(table, player, view, resultSlot);
            table.awaitGridUpdate(view.getTopInventory());
            ItemStack[] contents = table.getContents();
            Bukkit.getScheduler().runTask(customCrafting, () -> {
                if (handler.getWindow() != this || cache.getEliteWorkbench() != table || table.getContents() != contents
                        || !table.awaitsGridUpdate(view.getTopInventory())
                        || !player.getOpenInventory().getTopInventory().equals(view.getTopInventory())) return;
                table.setContents(grid.readGrid(view));
                refreshResult(table, player, view, resultSlot);
            });
            return true;
        }

        event.setCancelled(true);
        if (action == WorkbenchCollection.Action.CANCEL || !(event instanceof InventoryClickEvent click)) return true;
        if (action == WorkbenchCollection.Action.CRAFT) {
            if (!RESULT_SLOTS.contains(resultSlot)) return true;
            CraftingData recipe = customCrafting.getCraftManager().get(player.getUniqueId()).orElse(null);
            if (!grid.matchesGrid(view, table.getContents()) || !table.isPrepared(recipe)
                    || table.getResult() == null || !table.getResult().equals(click.getCurrentItem())) {
                clearResult(table, player, view, resultSlot);
                return true;
            }
            int delivered = customCrafting.getCraftManager().collectResult(click, recipe, player, count -> {
                ItemStack[] remaining = recipe.getRecipe().shrinkMatrix(player, inventory, count, recipe, gridSize);
                table.setResult(null);
                view.setItem(resultSlot, null);
                table.setContents(remaining);
                grid.writeGrid(view, remaining);
            });
            if (delivered > 0) refreshResult(table, player, view, resultSlot);
            return true;
        }

        WorkbenchCollection.Outcome outcome = action == WorkbenchCollection.Action.SHIFT
                ? grid.shift(view, table.getContents(), click.getRawSlot())
                : grid.collect(view, table.getContents());
        if (outcome == WorkbenchCollection.Outcome.GRID_UNCHANGED) return true;
        clearResult(table, player, view, resultSlot);
        if (outcome == WorkbenchCollection.Outcome.MISMATCH) {
            reportMismatch(player);
            return true;
        }
        refreshResult(table, player, view, resultSlot);
        return true;
    }

    private void clearResult(CacheEliteCraftingTable table, Player player, InventoryView view, int resultSlot) {
        table.setResult(null);
        view.setItem(resultSlot, null);
        customCrafting.getCraftManager().remove(player.getUniqueId());
    }

    private void refreshResult(CacheEliteCraftingTable table, Player player, InventoryView view, int resultSlot) {
        ButtonSlotResult.prepare(customCrafting, table, player, view);
        view.setItem(resultSlot, table.getResult());
    }

    private void reportMismatch(Player player) {
        player.updateInventory();
        long now = System.currentTimeMillis();
        if (now >= nextMismatchWarning) {
            nextMismatchWarning = now + WARNING_INTERVAL;
            customCrafting.getLogger().warning("Skipped item transfer due to inconsistent crafting grid for " + player.getUniqueId());
        }
    }

    @Override
    public void onInit() {
        for (int i = 0; i < gridSize * gridSize; i++) {
            final int recipeSlot = i;
            getButtonBuilder().itemInput("crafting.slot_" + recipeSlot).state(state -> state.icon(Material.AIR)
                    .action((cache, guiHandler, player, inventory, slot, event) -> true)
                    .render((cache, guiHandler, player, guiInventory, itemStack, i1) -> {
                        CacheEliteCraftingTable cacheEliteCraftingTable = cache.getEliteWorkbench();
                        if (cacheEliteCraftingTable.getContents() != null) {
                            ItemStack slotItem = cacheEliteCraftingTable.getContents()[recipeSlot];
                            return CallbackButtonRender.UpdateResult.of(slotItem == null ? new ItemStack(Material.AIR) : slotItem);
                        }
                        return CallbackButtonRender.UpdateResult.of(new ItemStack(Material.AIR));
                    })).register();
        }
        registerButton(new ButtonSlotResult(customCrafting));
        registerButton(new DummyButton<>("texture_dark", new ButtonState<>(ClusterMain.BACKGROUND, Material.BLACK_STAINED_GLASS_PANE)));
        registerButton(new DummyButton<>("texture_light", new ButtonState<>(ClusterMain.BACKGROUND, Material.BLACK_STAINED_GLASS_PANE)));
    }

    @Override
    public void onUpdateAsync(GuiUpdate<CCCache> update) {
        //Prevent super class from rendering
    }

    @Override
    public void onUpdateSync(GuiUpdate<CCCache> event) {
        for (int i = 0; i < getSize(); i++) {
            event.setButton(i, ClusterMain.GLASS_BLACK);
        }
        CCCache cache = event.getGuiHandler().getCustomCache();
        CacheEliteCraftingTable cacheEliteCraftingTable = cache.getEliteWorkbench();
        if (cacheEliteCraftingTable.getContents() == null || cacheEliteCraftingTable.getCurrentGridSize() <= 0) {
            cacheEliteCraftingTable.setCurrentGridSize((byte) gridSize);
            cacheEliteCraftingTable.setContents(new ItemStack[gridSize * gridSize]);
        }
        WorkbenchCollection collection = new WorkbenchCollection(gridSize, getGridX());
        InventoryView open = event.getGuiHandler().getPlayer().getOpenInventory();
        if (cacheEliteCraftingTable.awaitsGridUpdate(event.inventory()) && event.inventory().equals(open.getTopInventory())) {
            cacheEliteCraftingTable.setContents(collection.readGrid(open));
        }
        for (int i = 0; i < gridSize * gridSize; i++) {
            int slot = collection.rawSlot(i);
            event.setButton(slot, "crafting.slot_" + i);
        }
    }

    public abstract int getGridX();

    @Override
    public boolean onClose(GuiHandler<CCCache> guiHandler, GUIInventory<CCCache> guiInventory, InventoryView transaction) {
        Player player = guiHandler.getPlayer();
        CCCache cache = guiHandler.getCustomCache();
        CacheEliteCraftingTable closing = cache.getEliteWorkbench();
        if (closing.awaitsGridUpdate(transaction.getTopInventory())) {
            closing.setContents(new WorkbenchCollection(gridSize, getGridX()).readGrid(transaction));
        }
        customCrafting.getCraftManager().remove(player.getUniqueId());
        Bukkit.getScheduler().runTaskLater(customCrafting, () -> {
            CacheEliteCraftingTable cacheEliteCraftingTable = cache.getEliteWorkbench();
            if (cacheEliteCraftingTable.getContents() != null) {
                for (ItemStack itemStack : cacheEliteCraftingTable.getContents()) {
                    if (itemStack != null && !itemStack.getType().equals(Material.AIR)) {
                        player.getInventory().addItem(itemStack);
                    }
                }
            }
            cacheEliteCraftingTable.setCustomItem(null);
            cacheEliteCraftingTable.setSettings(null);
            cacheEliteCraftingTable.setResult(new ItemStack(Material.AIR));
            cacheEliteCraftingTable.setContents(null);
            cacheEliteCraftingTable.setCurrentGridSize((byte) 0);
        }, 1);
        return false;
    }

}
