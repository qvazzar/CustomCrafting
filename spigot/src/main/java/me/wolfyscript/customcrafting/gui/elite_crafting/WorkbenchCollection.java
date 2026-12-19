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
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Collects from the ingredient grid and the visible player storage in raw slot order. */
record WorkbenchCollection(int gridSize, int gridX) {

    private static final int ROW_WIDTH = 9;
    private static final int PLAYER_STORAGE_SIZE = 36;

    enum Outcome {
        GRID_CHANGED, GRID_UNCHANGED, MISMATCH
    }

    private record Source(int rawSlot, int matrixIndex, ItemStack stack) {
    }

    private record Change(int rawSlot, int matrixIndex, ItemStack original, ItemStack replacement) {
    }

    int resultSlot() {
        return switch (gridSize) {
            case 2 -> 7;
            case 3 -> 16;
            case 4, 5 -> 25;
            case 6 -> 43;
            default -> throw new IllegalArgumentException("Unsupported grid size: " + gridSize);
        };
    }

    int rawSlot(int index) {
        return gridX + index / gridSize * ROW_WIDTH + index % gridSize;
    }

    boolean allowsStart(int rawSlot, int topSize) {
        if (rawSlot < 0) return false;
        if (rawSlot >= topSize) return rawSlot < topSize + PLAYER_STORAGE_SIZE;
        int column = rawSlot % ROW_WIDTH - gridX;
        return rawSlot / ROW_WIDTH < gridSize && column >= 0 && column < gridSize;
    }

    enum Action {
        VANILLA, SYNC_GRID, COLLECT, SHIFT, CRAFT, CANCEL, BUTTON
    }

    Action clickAction(InventoryClickEvent event, int topSize) {
        int raw = event.getRawSlot();
        boolean allowed = allowsStart(raw, topSize);
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR || event.getClick() == ClickType.DOUBLE_CLICK) {
            return allowed ? Action.COLLECT : Action.CANCEL;
        }
        if (raw == resultSlot()) {
            return switch (event.getClick()) {
                case LEFT, RIGHT, SHIFT_LEFT, SHIFT_RIGHT -> Action.CRAFT;
                default -> Action.CANCEL;
            };
        }
        if (raw < 0) return Action.VANILLA;
        if (!allowed) return raw < topSize ? Action.BUTTON : Action.CANCEL;
        if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) return Action.SHIFT;
        return raw < topSize ? Action.SYNC_GRID : Action.VANILLA;
    }

    Action dragAction(InventoryDragEvent event, int topSize) {
        boolean grid = false;
        for (int raw : event.getRawSlots()) {
            if (!allowsStart(raw, topSize)) return Action.CANCEL;
            if (raw < topSize) grid = true;
        }
        return grid ? Action.SYNC_GRID : Action.VANILLA;
    }

    ItemStack[] readGrid(InventoryView view) {
        ItemStack[] matrix = new ItemStack[gridSize * gridSize];
        for (int i = 0; i < matrix.length; i++) {
            ItemStack stack = view.getItem(rawSlot(i));
            matrix[i] = empty(stack) ? null : stack.clone();
        }
        return matrix;
    }

    void writeGrid(InventoryView view, ItemStack[] matrix) {
        for (int i = 0; i < matrix.length; i++) {
            view.setItem(rawSlot(i), matrix[i]);
        }
    }

    boolean matchesGrid(InventoryView view, ItemStack[] contents) {
        if (contents == null || contents.length != gridSize * gridSize) return false;
        for (int i = 0; i < contents.length; i++) {
            if (!matches(view.getItem(rawSlot(i)), contents[i])) return false;
        }
        return true;
    }

    Outcome shift(InventoryView view, ItemStack[] contents, int raw) {
        int topSize = view.getTopInventory().getSize();
        if (!allowsStart(raw, topSize)) return Outcome.GRID_UNCHANGED;
        if (!matchesGrid(view, contents)) return Outcome.MISMATCH;
        ItemStack source = view.getItem(raw);
        if (empty(source)) return Outcome.GRID_UNCHANGED;
        boolean fromGrid = raw < topSize;
        int targetCount = fromGrid ? PLAYER_STORAGE_SIZE : contents.length;
        int remaining = source.getAmount();
        int limit = source.getMaxStackSize();
        if (remaining <= 0 || remaining > limit) return Outcome.MISMATCH;

        List<Change> changes = new ArrayList<>();
        int firstEmpty = -1;
        for (int i = 0; i < targetCount && remaining > 0; i++) {
            int target = fromGrid ? topSize + PLAYER_STORAGE_SIZE - 1 - i : rawSlot(i);
            ItemStack stack = view.getItem(target);
            if (empty(stack)) {
                if (firstEmpty < 0) firstEmpty = target;
            } else if (source.isSimilar(stack) && stack.getAmount() < limit) {
                int moved = Math.min(remaining, limit - stack.getAmount());
                changes.add(new Change(target, fromGrid ? -1 : i, stack.clone(), stack.asQuantity(stack.getAmount() + moved)));
                remaining -= moved;
            }
        }
        if (remaining > 0 && firstEmpty >= 0) {
            changes.add(new Change(firstEmpty, fromGrid ? -1 : matrixIndex(firstEmpty), null, source.asQuantity(remaining)));
            remaining = 0;
        }
        if (remaining == source.getAmount()) return Outcome.GRID_UNCHANGED;
        ItemStack remainder = remaining == 0 ? null : source.asQuantity(remaining);
        changes.addFirst(new Change(raw, fromGrid ? matrixIndex(raw) : -1, source.clone(), remainder));
        return apply(view, contents, changes, null, null);
    }

    private int matrixIndex(int raw) {
        return raw / ROW_WIDTH * gridSize + raw % ROW_WIDTH - gridX;
    }

    Outcome collect(InventoryView view, ItemStack[] contents) {
        if (!matchesGrid(view, contents)) return Outcome.MISMATCH;
        ItemStack cursor = view.getCursor();
        if (empty(cursor) || cursor.getAmount() >= cursor.getMaxStackSize()) return Outcome.GRID_UNCHANGED;

        List<Source> sources = new ArrayList<>();
        for (int index = 0; index < contents.length; index++) {
            int raw = rawSlot(index);
            ItemStack stack = view.getItem(raw);
            if (!empty(stack) && cursor.isSimilar(stack)) sources.add(new Source(raw, index, stack));
        }
        int topSize = view.getTopInventory().getSize();
        for (int raw = topSize; raw < topSize + PLAYER_STORAGE_SIZE; raw++) {
            ItemStack stack = view.getItem(raw);
            if (!empty(stack) && cursor.isSimilar(stack)) sources.add(new Source(raw, -1, stack));
        }

        int limit = cursor.getMaxStackSize();
        List<Integer> amounts = sources.stream().map(source -> source.stack().getAmount()).toList();
        if (amounts.stream().anyMatch(amount -> amount < 0 || amount > limit)) return Outcome.MISMATCH;
        CollectToCursor result = CollectToCursor.calculate(cursor.getAmount(), limit, amounts);
        if (cursor.getAmount() == result.cursorAmount()) return Outcome.GRID_UNCHANGED;

        List<Change> changes = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            Source source = sources.get(i);
            int remaining = result.remaining().get(i);
            if (remaining == amounts.get(i)) continue;
            ItemStack replacement = remaining == 0 ? null : source.stack().asQuantity(remaining);
            changes.add(new Change(source.rawSlot(), source.matrixIndex(), source.stack().clone(), replacement));
        }
        return apply(view, contents, changes, cursor.clone(), cursor.asQuantity(result.cursorAmount()));
    }

    private static Outcome updateGrid(ItemStack[] contents, List<Change> changes) {
        boolean gridChanged = false;
        for (Change change : changes) {
            if (change.matrixIndex() >= 0) {
                contents[change.matrixIndex()] = change.replacement();
                gridChanged = true;
            }
        }
        return gridChanged ? Outcome.GRID_CHANGED : Outcome.GRID_UNCHANGED;
    }

    private static Outcome apply(InventoryView view, ItemStack[] contents, List<Change> changes, ItemStack cursor, ItemStack collected) {
        int attempted = 0;
        boolean cursorAttempted = false;
        try {
            for (Change change : changes) {
                attempted++;
                view.setItem(change.rawSlot(), change.replacement());
            }
            if (collected != null) {
                cursorAttempted = true;
                view.setCursor(collected);
            }
        } catch (RuntimeException failure) {
            if (cursorAttempted) restore(() -> view.setCursor(cursor), failure);
            for (int i = attempted - 1; i >= 0; i--) {
                Change change = changes.get(i);
                restore(() -> view.setItem(change.rawSlot(), change.original()), failure);
            }
            throw failure;
        }
        return updateGrid(contents, changes);
    }

    private static void restore(Runnable action, RuntimeException failure) {
        try {
            action.run();
        } catch (RuntimeException rollbackFailure) {
            if (rollbackFailure != failure) failure.addSuppressed(rollbackFailure);
        }
    }

    private static boolean matches(ItemStack actual, ItemStack cached) {
        if (empty(actual)) return empty(cached);
        return !empty(cached) && actual.getAmount() == cached.getAmount() && actual.isSimilar(cached);
    }

    private static boolean empty(ItemStack stack) {
        return stack == null || stack.isEmpty();
    }
}
