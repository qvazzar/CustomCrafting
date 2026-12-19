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

import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkbenchCollectionTest {

    private final WorkbenchCollection collection = new WorkbenchCollection(4, 1);
    private final ItemStack[] contents = new ItemStack[16];
    private final InventoryView view = mock();
    private final ItemStack cursor = stack(50);

    @BeforeEach
    void setUp() {
        Inventory top = mock();
        when(top.getSize()).thenReturn(36);
        when(view.getTopInventory()).thenReturn(top);
        when(view.getCursor()).thenReturn(cursor);
        when(cursor.getMaxStackSize()).thenReturn(64);
    }

    @ParameterizedTest
    @CsvSource({"2,3,18,7", "3,2,27,16", "4,1,36,25", "5,1,45,25", "6,0,54,43"})
    void limitsStartsToTheGridAndVisiblePlayerStorage(int size, int x, int topSize, int result) {
        WorkbenchCollection grid = new WorkbenchCollection(size, x);
        for (int i = 0; i < size * size; i++) {
            assertTrue(grid.allowsStart(grid.rawSlot(i), topSize));
        }
        assertFalse(grid.allowsStart(result, topSize));
        assertFalse(grid.allowsStart(8, topSize));
        assertFalse(grid.allowsStart(-999, topSize));
        assertTrue(grid.allowsStart(topSize, topSize));
        assertTrue(grid.allowsStart(topSize + 35, topSize));
        assertFalse(grid.allowsStart(topSize + 36, topSize));
    }

    @ParameterizedTest
    @CsvSource({"2,3,18,7", "3,2,27,16", "4,1,36,25", "5,1,45,25", "6,0,54,43"})
    void onlyTreatsTheCurrentTopResultAsCraftable(int size, int x, int topSize, int result) {
        WorkbenchCollection grid = new WorkbenchCollection(size, x);
        assertEquals(result, grid.resultSlot());
        InventoryClickEvent event = mock();
        when(event.getRawSlot()).thenReturn(result);
        when(event.getClick()).thenReturn(ClickType.LEFT);
        when(event.getAction()).thenReturn(InventoryAction.PICKUP_ALL);
        assertEquals(WorkbenchCollection.Action.CRAFT, grid.clickAction(event, topSize));

        when(event.getClick()).thenReturn(ClickType.DOUBLE_CLICK);
        when(event.getAction()).thenReturn(InventoryAction.COLLECT_TO_CURSOR);
        assertEquals(WorkbenchCollection.Action.CANCEL, grid.clickAction(event, topSize));

        // Slot 43 is outside player storage, so use the smaller window's result index there.
        int local = result == 43 ? 25 : result;
        int raw = topSize + (local < 9 ? 27 + local : local - 9);
        when(event.getSlot()).thenReturn(local);
        when(event.getRawSlot()).thenReturn(raw);
        assertEquals(WorkbenchCollection.Action.COLLECT, grid.clickAction(event, topSize));
        when(event.getClick()).thenReturn(ClickType.LEFT);
        when(event.getAction()).thenReturn(InventoryAction.PICKUP_ALL);
        assertEquals(WorkbenchCollection.Action.VANILLA, grid.clickAction(event, topSize));
    }

    @Test
    void combinesBothInventoriesWithoutReadingTheResultOrMovingOtherItems() {
        ItemStack full = stack(64);
        ItemStack other = stack(3);
        ItemStack partial = stack(7);
        ItemStack hotbar = stack(5);
        ItemStack remainder = stack(62);
        ItemStack collected = stack(64);
        contents[0] = full;
        contents[1] = other;
        contents[15] = partial;
        when(view.getItem(1)).thenReturn(full);
        when(view.getItem(2)).thenReturn(other);
        when(view.getItem(31)).thenReturn(partial);
        when(view.getItem(71)).thenReturn(hotbar);
        when(cursor.isSimilar(full)).thenReturn(true);
        when(cursor.isSimilar(partial)).thenReturn(true);
        when(cursor.isSimilar(hotbar)).thenReturn(true);
        when(full.asQuantity(62)).thenReturn(remainder);
        when(cursor.asQuantity(64)).thenReturn(collected);

        assertEquals(WorkbenchCollection.Outcome.GRID_CHANGED, collection.collect(view, contents));

        assertSame(remainder, contents[0]);
        assertSame(other, contents[1]);
        assertNull(contents[15]);
        verify(view).setItem(1, remainder);
        verify(view).setItem(31, null);
        verify(view).setItem(71, null);
        verify(view).setCursor(collected);
        verify(view, never()).getItem(25);
        verify(view, never()).getItem(72);
    }

    @Test
    void rejectsLateGridMismatchBeforeChangingAnySlot() {
        contents[0] = stack(5);
        when(view.getItem(1)).thenReturn(contents[0]);
        when(cursor.isSimilar(contents[0])).thenReturn(true);
        ItemStack unexpected = stack(1);
        when(view.getItem(31)).thenReturn(unexpected);

        assertEquals(WorkbenchCollection.Outcome.MISMATCH, collection.collect(view, contents));

        verify(view, never()).setItem(anyInt(), any());
        verify(view, never()).setCursor(any());
        assertEquals(5, contents[0].getAmount());
    }

    @Test
    void restoresBothInventoriesAndCursorWithoutUpdatingCacheWhenCursorWriteFails() {
        ItemStack ingredient = stack(5);
        ItemStack hotbar = stack(3);
        ItemStack collected = stack(58);
        ItemStack originalCursor = stack(50);
        ItemStack originalIngredient = stack(5);
        ItemStack originalHotbar = stack(3);
        contents[0] = ingredient;
        when(view.getItem(1)).thenReturn(ingredient);
        when(view.getItem(71)).thenReturn(hotbar);
        when(cursor.isSimilar(ingredient)).thenReturn(true);
        when(cursor.isSimilar(hotbar)).thenReturn(true);
        when(ingredient.clone()).thenReturn(originalIngredient);
        when(hotbar.clone()).thenReturn(originalHotbar);
        when(cursor.clone()).thenReturn(originalCursor);
        when(cursor.asQuantity(58)).thenReturn(collected);
        IllegalStateException failure = new IllegalStateException("Cursor write failed");
        doThrow(failure).when(view).setCursor(collected);

        assertSame(failure, assertThrows(IllegalStateException.class, () -> collection.collect(view, contents)));

        InOrder writes = inOrder(view);
        writes.verify(view).setItem(1, null);
        writes.verify(view).setItem(71, null);
        writes.verify(view).setCursor(collected);
        writes.verify(view).setCursor(originalCursor);
        writes.verify(view).setItem(71, originalHotbar);
        writes.verify(view).setItem(1, originalIngredient);
        assertSame(ingredient, contents[0]);
    }

    @Test
    void shiftIntoGridTopsUpMultipleStacksBeforeUsingTheFirstVacancy() {
        ItemStack source = stack(10);
        ItemStack first = stack(60);
        ItemStack second = stack(61);
        ItemStack full = stack(64);
        ItemStack remainder = stack(3);
        when(view.getItem(36)).thenReturn(source);
        when(source.getMaxStackSize()).thenReturn(64);
        when(source.isSimilar(first)).thenReturn(true);
        when(source.isSimilar(second)).thenReturn(true);
        when(first.asQuantity(64)).thenReturn(full);
        when(second.asQuantity(64)).thenReturn(full);
        when(source.asQuantity(3)).thenReturn(remainder);
        contents[1] = first;
        contents[15] = second;
        when(view.getItem(2)).thenReturn(first);
        when(view.getItem(31)).thenReturn(second);

        assertEquals(WorkbenchCollection.Outcome.GRID_CHANGED, collection.shift(view, contents, 36));

        verify(view).setItem(36, null);
        verify(view).setItem(2, full);
        verify(view).setItem(31, full);
        verify(view).setItem(1, remainder);
        verify(view, never()).setCursor(any());
        assertSame(remainder, contents[0]);
        assertSame(full, contents[1]);
        assertSame(full, contents[15]);
    }

    @Test
    void shiftFromGridUsesReversePlayerSlotOrderAndPreservesTheRemainder() {
        ItemStack source = stack(10);
        ItemStack other = stack(1);
        ItemStack partial = stack(14);
        ItemStack full = stack(16);
        ItemStack remainder = stack(6);
        contents[15] = source;
        when(view.getItem(31)).thenReturn(source);
        when(source.getMaxStackSize()).thenReturn(16);
        when(source.isSimilar(partial)).thenReturn(true);
        when(partial.asQuantity(16)).thenReturn(full);
        when(source.asQuantity(6)).thenReturn(remainder);
        for (int raw = 36; raw < 72; raw++) {
            when(view.getItem(raw)).thenReturn(other);
        }
        when(view.getItem(36)).thenReturn(partial);
        when(view.getItem(71)).thenReturn(partial);

        assertEquals(WorkbenchCollection.Outcome.GRID_CHANGED, collection.shift(view, contents, 31));

        InOrder writes = inOrder(view);
        writes.verify(view).setItem(31, remainder);
        writes.verify(view).setItem(71, full);
        writes.verify(view).setItem(36, full);
        assertSame(remainder, contents[15]);
        verify(view, never()).setCursor(any());
    }

    @Test
    void shiftIntoFullGridLeavesSourceAndCursorUntouched() {
        ItemStack source = stack(8);
        ItemStack full = stack(64);
        when(source.getMaxStackSize()).thenReturn(64);
        when(source.isSimilar(full)).thenReturn(true);
        when(view.getItem(71)).thenReturn(source);
        for (int index = 0; index < contents.length; index++) {
            contents[index] = full;
            when(view.getItem(collection.rawSlot(index))).thenReturn(full);
        }

        assertEquals(WorkbenchCollection.Outcome.GRID_UNCHANGED, collection.shift(view, contents, 71));

        verify(view, never()).setItem(anyInt(), any());
        verify(view, never()).setCursor(any());
    }

    @ParameterizedTest
    @CsvSource({"SWAP_OFFHAND,HOTBAR_SWAP", "NUMBER_KEY,HOTBAR_SWAP", "NUMBER_KEY,HOTBAR_MOVE_AND_READD",
            "DROP,DROP_ONE_SLOT", "CONTROL_DROP,DROP_ALL_SLOT", "LEFT,PICKUP_ALL", "RIGHT,PICKUP_HALF"})
    void letsVanillaHandleGridActionsButBlocksSpecialKeysOnResult(ClickType type, InventoryAction action) {
        InventoryClickEvent event = mock();
        when(event.getClick()).thenReturn(type);
        when(event.getAction()).thenReturn(action);
        when(event.getRawSlot()).thenReturn(31);
        assertEquals(WorkbenchCollection.Action.SYNC_GRID, collection.clickAction(event, 36));

        when(event.getRawSlot()).thenReturn(25);
        WorkbenchCollection.Action expected = type == ClickType.LEFT || type == ClickType.RIGHT
                ? WorkbenchCollection.Action.CRAFT : WorkbenchCollection.Action.CANCEL;
        assertEquals(expected, collection.clickAction(event, 36));
    }

    @ParameterizedTest
    @CsvSource({"SHIFT_LEFT,MOVE_TO_OTHER_INVENTORY,CRAFT", "SHIFT_RIGHT,MOVE_TO_OTHER_INVENTORY,CRAFT",
            "DOUBLE_CLICK,COLLECT_TO_CURSOR,CANCEL", "MIDDLE,CLONE_STACK,CANCEL", "UNKNOWN,UNKNOWN,CANCEL"})
    void restrictsResultClicks(ClickType type, InventoryAction action, WorkbenchCollection.Action expected) {
        InventoryClickEvent event = mock();
        when(event.getClick()).thenReturn(type);
        when(event.getAction()).thenReturn(action);
        when(event.getRawSlot()).thenReturn(25);
        assertEquals(expected, collection.clickAction(event, 36));
    }

    @Test
    void dragNeverIncludesResultOrDecorations() {
        InventoryDragEvent event = mock();
        when(event.getRawSlots()).thenReturn(Set.of(1, 25, 45));
        assertEquals(WorkbenchCollection.Action.CANCEL, collection.dragAction(event, 36));
        when(event.getRawSlots()).thenReturn(Set.of(1, 8));
        assertEquals(WorkbenchCollection.Action.CANCEL, collection.dragAction(event, 36));
        when(event.getRawSlots()).thenReturn(Set.of(1, 2, 45));
        assertEquals(WorkbenchCollection.Action.SYNC_GRID, collection.dragAction(event, 36));
        when(event.getRawSlots()).thenReturn(Set.of(36, 71));
        assertEquals(WorkbenchCollection.Action.VANILLA, collection.dragAction(event, 36));
    }

    @Test
    void readsAndWritesOnlyTheActualGridWithoutPredictingSlotChanges() {
        ItemStack actual = stack(5);
        ItemStack snapshot = stack(5);
        when(actual.clone()).thenReturn(snapshot);
        when(view.getItem(31)).thenReturn(actual);

        ItemStack[] matrix = collection.readGrid(view);
        assertSame(snapshot, matrix[15]);
        assertNull(matrix[0]);
        verify(view, never()).getItem(25);
        verify(view, never()).getItem(36);

        collection.writeGrid(view, matrix);
        verify(view).setItem(31, snapshot);
        verify(view).setItem(1, null);
        verify(view, never()).setCursor(any());
    }

    private static ItemStack stack(int amount) {
        ItemStack stack = mock();
        when(stack.getAmount()).thenReturn(amount);
        when(stack.isSimilar(stack)).thenReturn(true);
        return stack;
    }
}
