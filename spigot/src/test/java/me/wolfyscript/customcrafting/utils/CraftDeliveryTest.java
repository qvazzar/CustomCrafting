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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

class CraftDeliveryTest {

    @ParameterizedTest
    @CsvSource({"0,4,10,0", "2,4,1,0", "4,4,1,1", "14,4,10,3", "64,4,2,2", "64,0,1,0", "64,4,0,0"})
    void limitsWholeCraftsBySpaceAndIngredients(int space, int amount, int available, int expected) {
        assertEquals(expected, CraftManager.Delivery.capacity(space, amount, available));
    }

    @Test
    void failedDeliveryLeavesRecipeAndEffectsUntouched() {
        CraftManager.Delivery delivery = new CraftManager.Delivery(0, () -> fail("Delivered items"));
        assertEquals(0, delivery.complete(count -> fail("Consumed ingredients"), count -> fail("Applied effects")));
    }

    @Test
    void appliesEffectsOnceAfterConsumptionForTheDeliveredCount() {
        List<String> operations = new ArrayList<>();
        CraftManager.Delivery delivery = new CraftManager.Delivery(3, () -> operations.add("deliver"));
        int count = delivery.complete(
                delivered -> operations.add("consume " + delivered),
                delivered -> operations.add("effects " + delivered));

        assertEquals(3, count);
        assertEquals(List.of("consume 3", "deliver", "effects 3"), operations);
    }

    @Test
    void skipsDeliveryAndEffectsIfConsumptionFails() {
        CraftManager.Delivery delivery = new CraftManager.Delivery(1, () -> fail("Delivered items"));
        assertThrows(IllegalStateException.class, () -> delivery.complete(count -> {
            throw new IllegalStateException("Consumption failed");
        }, count -> fail("Applied effects")));
    }
}
