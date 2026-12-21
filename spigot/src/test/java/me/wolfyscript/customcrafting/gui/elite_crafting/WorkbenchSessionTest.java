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

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.HashMap;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class WorkbenchSessionTest {

    private final WorkbenchSession session = new WorkbenchSession();
    private final WorkbenchCollection layout = new WorkbenchCollection(4, 1);
    private final ItemStack[] contents = new ItemStack[16];
    private final Inventory grid = mock();
    private final Player player = mock();
    private final PlayerInventory storage = mock();
    private final Runnable detach = mock();
    private final ItemStack actual = mock();
    private final ItemStack copy = mock();

    @BeforeEach
    void open() {
        when(player.getInventory()).thenReturn(storage);
        when(grid.getItem(31)).thenReturn(actual);
        when(actual.clone()).thenReturn(copy);
        assertTrue(session.render(grid, layout));
        assertTrue(session.openGrid(grid));
    }

    @Test
    void closesOnceUsingActualContentsAndDropsOnlyTheOverflowAfterDetaching() {
        ItemStack stale = mock();
        ItemStack leftover = mock();
        contents[0] = stale;
        World world = mock();
        Location location = mock();
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(location);
        HashMap<Integer, ItemStack> overflow = new HashMap<>();
        overflow.put(0, leftover);
        when(storage.addItem(copy)).thenReturn(overflow);

        session.finish(player, contents, detach);
        session.finish(player, contents, detach);

        InOrder writes = inOrder(detach, storage, world);
        writes.verify(detach).run();
        writes.verify(storage).addItem(copy);
        writes.verify(world).dropItem(location, leftover);
        verifyNoMoreInteractions(detach, storage, world);
        verify(grid).setItem(31, null);
        verify(grid, never()).getItem(25);
        assertFalse(session.owns(grid));
        assertFalse(session.render(grid, layout));
    }

    @Test
    void closingAnyBookPageReturnsTheSavedGridExactlyOnce() {
        Inventory first = mock();
        Inventory last = mock();
        session.openBook(first, contents);
        session.openBook(last, contents);
        assertFalse(session.owns(grid));
        assertFalse(session.owns(first));
        assertTrue(session.owns(last));
        assertSame(copy, contents[15]);

        session.finish(player, contents, detach);

        verify(grid).getItem(31);
        verify(storage).addItem(copy);
        verifyNoMoreInteractions(storage);
        verify(player, never()).getWorld();
    }

    @Test
    void cancelledReturnFromBookReleasesTheSavedGridAndRejectsLateOpening() {
        Inventory book = mock();
        Inventory cancelled = mock();
        session.openBook(book, contents);
        assertTrue(session.render(cancelled, layout));
        assertTrue(session.isOpening(cancelled));
        assertFalse(session.isOpening(grid));

        session.finish(player, contents, detach);

        verify(storage).addItem(copy);
        assertFalse(session.openGrid(cancelled));
        assertFalse(session.isOpening(cancelled));
    }

    @Test
    void pendingTransferRunsOnceAndOnlyForTheOwnedGrid() {
        Consumer<InventoryView> transfer = mock();
        Inventory book = mock();
        Inventory resumed = mock();
        InventoryView view = mock();
        when(view.getTopInventory()).thenReturn(resumed);
        session.openBook(book, contents);
        assertTrue(session.requestAutofill(transfer));
        assertFalse(session.requestAutofill(transfer));
        session.applyPendingAutofill(view);
        verifyNoMoreInteractions(transfer);

        assertTrue(session.render(resumed, layout));
        assertTrue(session.openGrid(resumed));
        session.applyPendingAutofill(view);
        session.applyPendingAutofill(view);

        verify(transfer).accept(view);
        verifyNoMoreInteractions(transfer);
        assertFalse(session.hasPendingAutofill());
    }

    @Test
    void cancellingThePendingTransferReturnsTheOldGrid() {
        Consumer<InventoryView> transfer = mock();
        Inventory book = mock();
        Inventory resumed = mock();
        InventoryView view = mock();
        when(view.getTopInventory()).thenReturn(resumed);
        session.openBook(book, contents);
        assertTrue(session.requestAutofill(transfer));
        assertTrue(session.render(resumed, layout));

        session.finish(player, contents, detach);
        session.applyPendingAutofill(view);

        assertFalse(session.openGrid(resumed));
        assertFalse(session.hasPendingAutofill());
        verifyNoMoreInteractions(transfer);
        verify(storage).addItem(copy);
    }

    @Test
    void ignoresOldScreensWhenReturningToTheWorkbench() {
        Inventory book = mock();
        Inventory resumed = mock();
        session.openBook(book, contents);
        assertTrue(session.render(resumed, layout));
        assertFalse(session.openGrid(grid));
        assertTrue(session.openGrid(resumed));
        assertTrue(session.owns(resumed));
        assertFalse(session.owns(grid));
        assertFalse(session.owns(book));
        assertFalse(session.render(grid, layout));
    }
}
