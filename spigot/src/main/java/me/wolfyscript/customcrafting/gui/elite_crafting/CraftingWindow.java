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
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

abstract class CraftingWindow extends CCWindow {

    protected static final String RESULT = "result_slot";
    protected static final Set<Integer> CRAFTING_SLOTS_2 = craftingSlots(2, 3);
    protected static final Set<Integer> CRAFTING_SLOTS_3 = craftingSlots(3, 2);
    protected static final Set<Integer> CRAFTING_SLOTS_4 = craftingSlots(4, 1);
    protected static final Set<Integer> CRAFTING_SLOTS_5 = craftingSlots(5, 1);
    protected static final Set<Integer> CRAFTING_SLOTS_6 = craftingSlots(6, 0);
    protected static final Map<Byte, Set<Integer>> CRAFTING_SLOTS_MAP = Map.of(
            (byte) 2, CRAFTING_SLOTS_2,
            (byte) 3, CRAFTING_SLOTS_3,
            (byte) 4, CRAFTING_SLOTS_4,
            (byte) 5, CRAFTING_SLOTS_5,
            (byte) 6, CRAFTING_SLOTS_6
    );
    private static final long WARNING_INTERVAL = Duration.ofMinutes(1).toMillis();
    private long nextMismatchWarning;
    protected final int gridSize;

    protected CraftingWindow(GuiCluster<CCCache> cluster, String namespace, int size, CustomCrafting customCrafting, int gridSize) {
        super(cluster, namespace, size, customCrafting);
        setForceSyncUpdate(true);
        this.gridSize = gridSize;
    }

    private static Set<Integer> craftingSlots(int size, int x) {
        WorkbenchCollection grid = new WorkbenchCollection(size, x);
        return IntStream.range(0, size * size).mapToObj(grid::rawSlot).collect(Collectors.toUnmodifiableSet());
    }

    private boolean matchesSize(CacheEliteCraftingTable table) {
        if (table == null || table.getCurrentGridSize() != gridSize || table.getContents() == null) return false;
        Set<Integer> slots = CRAFTING_SLOTS_MAP.get(table.getCurrentGridSize());
        return slots != null && slots.size() == table.getContents().length;
    }

    @Override
    protected boolean interceptInteraction(GuiHandler<CCCache> handler, GUIInventory<CCCache> inventory, InventoryInteractEvent event) {
        if (event.isCancelled()) return true;
        InventoryView view = event.getView();
        Player player = handler.getPlayer();
        CCCache cache = handler.getCustomCache();
        CacheEliteCraftingTable table = cache.getEliteWorkbench();
        if (!matchesSize(table) || !table.getSession().owns(view.getTopInventory()) || handler.getWindow() != this) {
            event.setCancelled(true);
            reportMismatch(player);
            return true;
        }

        if (table.getSession().hasPendingAutofill()) {
            event.setCancelled(true);
            return true;
        }

        WorkbenchCollection grid = new WorkbenchCollection(gridSize, getGridX());
        int resultSlot = grid.resultSlot();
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
            case InventoryClickEvent click -> grid.clickAction(click, topSize);
            case InventoryDragEvent drag -> grid.dragAction(drag, topSize);
            default -> WorkbenchCollection.Action.CANCEL;
        };
        if (action == WorkbenchCollection.Action.BUTTON) {
            event.setCancelled(true);
            if (event instanceof InventoryClickEvent click
                    && EliteCraftingCluster.RECIPE_BOOK.toString().equals(cache.getButtons(this).get(click.getRawSlot()))) {
                EliteCraftingCluster.openBook(handler);
            }
            return true;
        }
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
                        || !table.getSession().owns(view.getTopInventory()) || !table.awaitsGridUpdate(view.getTopInventory())
                        || !player.getOpenInventory().getTopInventory().equals(view.getTopInventory())) return;
                table.setContents(grid.readGrid(view));
                refreshResult(table, player, view, resultSlot);
            });
            return true;
        }

        event.setCancelled(true);
        if (action == WorkbenchCollection.Action.CANCEL || !(event instanceof InventoryClickEvent click)) return true;
        if (action == WorkbenchCollection.Action.CRAFT) {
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
        CCCache cache = event.getGuiHandler().getCustomCache();
        CacheEliteCraftingTable cacheEliteCraftingTable = cache.getEliteWorkbench();
        WorkbenchCollection collection = new WorkbenchCollection(gridSize, getGridX());
        if (event.getGuiHandler().getWindow() != this || !matchesSize(cacheEliteCraftingTable)
                || !cacheEliteCraftingTable.getSession().render(event.inventory(), collection)) return;
        for (int i = 0; i < getSize(); i++) {
            event.setButton(i, ClusterMain.GLASS_BLACK);
        }
        InventoryView open = event.getGuiHandler().getPlayer().getOpenInventory();
        if (cacheEliteCraftingTable.awaitsGridUpdate(event.inventory()) && event.inventory().equals(open.getTopInventory())) {
            cacheEliteCraftingTable.setContents(collection.readGrid(open));
        }
        for (int i = 0; i < gridSize * gridSize; i++) {
            int slot = collection.rawSlot(i);
            event.setButton(slot, "crafting.slot_" + i);
        }
        event.setButton(collection.resultSlot(), RESULT);
    }

    public abstract int getGridX();

    @Override
    public boolean onClose(GuiHandler<CCCache> guiHandler, GUIInventory<CCCache> guiInventory, InventoryView transaction) {
        Player player = guiHandler.getPlayer();
        CCCache cache = guiHandler.getCustomCache();
        CacheEliteCraftingTable closing = cache.getEliteWorkbench();
        if (closing != null && closing.getSession().owns(transaction.getTopInventory())) {
            customCrafting.getCraftManager().remove(player.getUniqueId());
            EliteCraftingCluster.finish(cache, player);
        }
        return false;
    }
}
