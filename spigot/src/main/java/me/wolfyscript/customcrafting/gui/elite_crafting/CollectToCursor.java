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

import java.util.ArrayList;
import java.util.List;

/**
 * Amounts after collecting compatible stacks in container order.
 * Each remaining amount corresponds to the same index in the input.
 */
record CollectToCursor(int cursorAmount, List<Integer> remaining) {

    CollectToCursor {
        remaining = List.copyOf(remaining);
    }

    static CollectToCursor calculate(int cursorAmount, int limit, List<Integer> amounts) {
        if (limit <= 0 || cursorAmount < 0 || cursorAmount > limit) {
            throw new IllegalArgumentException("Invalid cursor amount or stack limit");
        }
        List<Integer> remaining = new ArrayList<>(amounts);
        for (int amount : remaining) {
            if (amount < 0 || amount > limit) {
                throw new IllegalArgumentException("Slot amount outside stack limit");
            }
        }
        if (cursorAmount > 0) {
            cursorAmount = collect(cursorAmount, limit, remaining, false);
            cursorAmount = collect(cursorAmount, limit, remaining, true);
        }
        return new CollectToCursor(cursorAmount, remaining);
    }

    private static int collect(int cursorAmount, int limit, List<Integer> remaining, boolean fullStacks) {
        for (int i = 0; i < remaining.size() && cursorAmount < limit; i++) {
            int amount = remaining.get(i);
            if ((amount == limit) != fullStacks) continue;
            int moved = Math.min(amount, limit - cursorAmount);
            remaining.set(i, amount - moved);
            cursorAmount += moved;
        }
        return cursorAmount;
    }
}
