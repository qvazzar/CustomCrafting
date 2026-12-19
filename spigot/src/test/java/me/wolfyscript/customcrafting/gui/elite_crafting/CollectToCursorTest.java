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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollectToCursorTest {

    private static final int RANDOM_CASES = 10_000;
    private static final int PLAYER_SLOTS = 36;
    private static final long SEED = 20261220L;

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 5, 6})
    void collectsAllSingleItemsAcrossTheGrid(int size) {
        int slots = size * size;
        List<Integer> amounts = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            amounts.add(1);
        }
        CollectToCursor result = CollectToCursor.calculate(1, 64, amounts);
        assertEquals(slots + 1, result.cursorAmount());
        assertTrue(result.remaining().stream().allMatch(amount -> amount == 0));
        assertTrue(amounts.stream().allMatch(amount -> amount == 1));
    }

    @Test
    void drainsPartialStacksInOrderBeforeTheFirstFullStack() {
        CollectToCursor result = CollectToCursor.calculate(3, 16, List.of(16, 5, 16, 6));
        assertEquals(16, result.cursorAmount());
        assertEquals(List.of(14, 0, 16, 0), result.remaining());
    }

    @Test
    void stopsInsideAPartialStackAtTheCursorLimit() {
        CollectToCursor result = CollectToCursor.calculate(60, 64, List.of(64, 0, 2, 10, 3));
        assertEquals(64, result.cursorAmount());
        assertEquals(List.of(64, 0, 0, 8, 3), result.remaining());
    }

    @Test
    void leavesSlotsAloneWithoutACursorItemOrFreeSpace() {
        List<Integer> amounts = List.of(1, 0, 1);
        assertEquals(amounts, CollectToCursor.calculate(0, 64, amounts).remaining());
        assertEquals(amounts, CollectToCursor.calculate(1, 1, amounts).remaining());
    }

    @Test
    void rejectsInvalidAmountsEvenAfterTheCursorWouldFill() {
        assertThrows(IllegalArgumentException.class, () -> CollectToCursor.calculate(0, 0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> CollectToCursor.calculate(17, 16, List.of()));
        assertThrows(IllegalArgumentException.class, () -> CollectToCursor.calculate(15, 16, List.of(1, -1)));
        assertThrows(IllegalArgumentException.class, () -> CollectToCursor.calculate(15, 16, List.of(1, 17)));
    }

    @Test
    void conservesItemsAndRespectsLimitsAcrossRandomInventories() {
        Random random = new Random(SEED);
        for (int iteration = 0; iteration < RANDOM_CASES; iteration++) {
            int size = random.nextInt(2, 7);
            int limit = random.nextInt(1, 100);
            int cursor = random.nextInt(1, limit + 1);
            int slots = random.nextInt(size * size + PLAYER_SLOTS + 1);
            List<Integer> amounts = random.ints(slots, 0, limit + 1).boxed().toList();
            int total = cursor + amounts.stream().mapToInt(Integer::intValue).sum();
            CollectToCursor result = CollectToCursor.calculate(cursor, limit, amounts);
            String context = "Iteration " + iteration;
            assertEquals(Math.min(total, limit), result.cursorAmount(), context);
            assertEquals(slots, result.remaining().size(), context);
            int after = result.cursorAmount();
            for (int i = 0; i < slots; i++) {
                int remaining = result.remaining().get(i);
                assertTrue(remaining >= 0 && remaining <= amounts.get(i), context);
                after += remaining;
            }
            assertEquals(total, after, context);
            assertEquals(result, CollectToCursor.calculate(result.cursorAmount(), limit, result.remaining()), context);
        }
    }
}
