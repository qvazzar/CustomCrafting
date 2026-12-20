package me.wolfyscript.customcrafting.data.cache;

import java.util.ArrayDeque;
import java.util.Deque;

final class RecipeBookNavigation<T> {

    private final Deque<T> previous = new ArrayDeque<>();

    void push(T current, int maxDepth) {
        previous.addFirst(current);
        while (previous.size() > maxDepth) {
            previous.removeLast();
        }
    }

    T back() {
        return previous.pollFirst();
    }

    void clear() {
        previous.clear();
    }
}
