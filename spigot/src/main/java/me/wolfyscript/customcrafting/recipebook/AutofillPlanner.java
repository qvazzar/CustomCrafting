package me.wolfyscript.customcrafting.recipebook;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Allocates ingredients from groups of interchangeable inventory stacks. */
final class AutofillPlanner {

    // Prevent pathological overlapping alternatives from stalling the server tick.
    private static final int SEARCH_LIMIT = 25_000;

    record Option(int supply, int amount) {}
    record Allocation(Option[] slots, int count, boolean limited) {}

    static Allocation allocate(List<List<Option>> requirements, int[] available) {
        Integer[] order = new Integer[requirements.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, Comparator.comparingInt(slot -> requirements.get(slot).size()));
        Search search = new Search(requirements, order, available.clone());
        search.visit(0, 0);
        return new Allocation(search.best, search.count, search.limit <= 0);
    }

    private static final class Search {

        private final List<List<Option>> requirements;
        private final Integer[] order;
        private final int[] remaining;
        private final Option[] slots;
        private Option[] best;
        private int count;
        private int limit = SEARCH_LIMIT;

        private Search(List<List<Option>> requirements, Integer[] order, int[] remaining) {
            this.requirements = requirements;
            this.order = order;
            this.remaining = remaining;
            this.slots = new Option[order.length];
            this.best = slots.clone();
        }

        private void visit(int index, int assigned) {
            if (limit <= 0 || count == order.length || assigned + order.length - index <= count) return;
            limit--;
            if (assigned > count) {
                count = assigned;
                best = slots.clone();
            }
            if (index == order.length) return;
            int slot = order[index];
            for (Option option : requirements.get(slot)) {
                if (remaining[option.supply()] < option.amount()) continue;
                remaining[option.supply()] -= option.amount();
                slots[slot] = option;
                visit(index + 1, assigned + 1);
                slots[slot] = null;
                remaining[option.supply()] += option.amount();
                if (count == order.length || limit <= 0) return;
            }
            visit(index + 1, assigned);
        }
    }

}
