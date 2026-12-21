package me.wolfyscript.customcrafting.recipebook;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AutofillPlannerTest {

    @Test
    void picksAlternativeToSaveSharedSupplyForOtherSlots() {
        AutofillPlanner.Option iron = new AutofillPlanner.Option(0, 1);
        AutofillPlanner.Option gold = new AutofillPlanner.Option(1, 1);
        AutofillPlanner.Option copper = new AutofillPlanner.Option(2, 1);
        AutofillPlanner.Allocation result = AutofillPlanner.allocate(List.of(
                List.of(iron, gold), List.of(iron, copper), List.of(iron, copper)), new int[]{1, 1, 1});

        assertEquals(3, result.count());
        assertEquals(gold, result.slots()[0]);
        assertFalse(result.limited());
    }

    @Test
    void repeatedIngredientCountsEachAvailableItemOnce() {
        AutofillPlanner.Option iron = new AutofillPlanner.Option(0, 2);
        int[] supplies = {5};
        AutofillPlanner.Allocation result = AutofillPlanner.allocate(Collections.nCopies(3, List.of(iron)), supplies);

        assertEquals(2, result.count());
        assertArrayEquals(new AutofillPlanner.Option[]{iron, iron, null}, result.slots());
        assertArrayEquals(new int[]{5}, supplies);
    }

    @Test
    void sixBySixAccountsForAllThirtySixSlots() {
        List<List<AutofillPlanner.Option>> slots = new ArrayList<>();
        for (int i = 0; i < 36; i++) slots.add(List.of(new AutofillPlanner.Option(0, 1)));
        assertEquals(36, AutofillPlanner.allocate(slots, new int[]{36}).count());
    }
}
