package me.wolfyscript.customcrafting.data.cache;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RecipeBookNavigationTest {

    private final RecipeBookNavigation<Page> navigation = new RecipeBookNavigation<>();

    @Test
    void back_distinctLookupDirections_restoresPriorPageAndFilter() {
        Page category = new Page("category", 2, "tools");
        Page search = new Page("search", 1, "tools");
        Page obtaining = new Page("obtaining", 3, null);
        Page uses = new Page("uses", 0, null);
        navigation.push(category, 32);
        navigation.push(search, 32);
        navigation.push(obtaining, 32);
        navigation.push(uses, 32);

        assertEquals(uses, navigation.back());
        assertEquals(obtaining, navigation.back());
        assertEquals(search, navigation.back());
        assertEquals(category, navigation.back());
        assertNull(navigation.back());
    }

    @Test
    void push_atDepthLimit_discardsOldestPage() {
        for (int i = 0; i <= 32; i++) {
            navigation.push(new Page("category", i, null), 32);
        }

        for (int i = 32; i > 0; i--) {
            assertEquals(new Page("category", i, null), navigation.back());
        }
        assertNull(navigation.back());
    }

    @Test
    void clear_homeSelection_discardsAllPreviousPages() {
        navigation.push(new Page("uses", 4, null), 32);
        navigation.push(new Page("search", 1, "tools"), 32);

        navigation.clear();

        assertNull(navigation.back());
    }

    private record Page(String section, int page, String filter) {
    }
}
