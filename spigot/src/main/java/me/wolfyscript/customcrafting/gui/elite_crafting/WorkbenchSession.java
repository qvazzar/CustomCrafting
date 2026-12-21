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

import com.wolfyscript.utilities.bukkit.items.CustomItemBlockData;
import me.wolfyscript.customcrafting.CustomCrafting;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.InventoryView;

import java.util.function.Consumer;

/**
 * Tracks the inventories owned by one workbench across recipe book transitions.
 *
 * @since 4.19.1.4-ELY
 */
public final class WorkbenchSession {

    private Inventory screen;
    private Inventory grid;
    private Inventory opening;
    private WorkbenchCollection layout;
    private boolean closed;
    private Location origin;
    private Material originType;
    private CustomItemBlockData originData;
    private Consumer<InventoryView> pendingAutofill;

    /** @since 4.19.1.4-ELY */
    public void bind(Block block, CustomItemBlockData data) {
        origin = block.getLocation();
        originType = block.getType();
        originData = data;
    }

    /** @since 4.19.1.4-ELY */
    public Block workbench(CustomCrafting plugin, Player player) {
        if (closed || origin == null || !player.getWorld().equals(origin.getWorld())) return null;
        double max = plugin.getConfigHandler().getConfig().getRecipeBookAutofillMaxWorkbenchDistance();
        if (player.getLocation().distanceSquared(origin.clone().add(0.5, 0.5, 0.5)) > max * max) return null;
        if (!player.getWorld().isChunkLoaded(origin.getBlockX() >> 4, origin.getBlockZ() >> 4)) return null;
        Block block = origin.getBlock();
        if (block.getType() != originType) return null;
        return plugin.getApi().getCore().getPersistentStorage().getOrCreateWorldStorage(block.getWorld()).getBlock(origin)
                .flatMap(storage -> storage.getData(CustomItemBlockData.ID, CustomItemBlockData.class))
                .filter(current -> current == originData)
                .map(current -> block).orElse(null);
    }

    boolean requestAutofill(Consumer<InventoryView> transfer) {
        if (closed || pendingAutofill != null) return false;
        pendingAutofill = transfer;
        return true;
    }

    /** @since 4.19.1.4-ELY */
    public boolean hasPendingAutofill() {
        return pendingAutofill != null;
    }

    /** @since 4.19.1.4-ELY */
    public void applyPendingAutofill(InventoryView view) {
        if (pendingAutofill == null || !owns(view.getTopInventory())) return;
        try {
            pendingAutofill.accept(view);
        } finally {
            pendingAutofill = null;
        }
    }

    WorkbenchCollection layout() {
        return layout;
    }

    boolean render(Inventory inventory, WorkbenchCollection collection) {
        if (closed) return false;
        if (inventory.equals(grid)) return owns(inventory);
        if (grid != null && owns(grid)) return false;
        opening = inventory;
        layout = collection;
        return true;
    }

    /** @since 4.19.1.4-ELY */
    public boolean openGrid(Inventory inventory) {
        if (closed || !inventory.equals(opening)) return false;
        screen = inventory;
        grid = inventory;
        opening = null;
        return true;
    }

    /** @since 4.19.1.4-ELY */
    public void openBook(Inventory inventory, ItemStack[] contents) {
        if (closed || grid == null) return;
        if (owns(grid)) takeGrid(contents);
        screen = inventory;
    }

    /** @since 4.19.1.4-ELY */
    public boolean isOpening(Inventory inventory) {
        return !closed && opening != null && opening.equals(inventory);
    }

    /** @since 4.19.1.4-ELY */
    public boolean owns(Inventory inventory) {
        return !closed && screen != null && screen.equals(inventory);
    }

    void finish(Player player, ItemStack[] contents, Runnable detach) {
        if (closed) return;
        closed = true;
        // The last vanilla click may still be awaiting its scheduled cache update.
        if (grid != null && grid.equals(screen)) takeGrid(contents);
        screen = null;
        pendingAutofill = null;
        opening = null;
        grid = null;
        detach.run();
        for (ItemStack stack : contents) {
            if (stack == null || stack.isEmpty()) continue;
            for (ItemStack leftover : player.getInventory().addItem(stack).values()) {
                player.getWorld().dropItem(player.getLocation(), leftover);
            }
        }
    }

    private void takeGrid(ItemStack[] contents) {
        for (int i = 0; i < contents.length; i++) {
            int slot = layout.rawSlot(i);
            ItemStack stack = grid.getItem(slot);
            contents[i] = stack == null || stack.isEmpty() ? null : stack.clone();
            grid.setItem(slot, null);
        }
        grid.setItem(layout.resultSlot(), null);
    }
}
