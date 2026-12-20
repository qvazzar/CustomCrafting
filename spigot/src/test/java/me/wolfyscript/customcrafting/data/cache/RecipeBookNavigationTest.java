package me.wolfyscript.customcrafting.data.cache;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.configs.recipebook.Category;
import me.wolfyscript.customcrafting.configs.recipebook.CategoryFilter;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipebook.RecipeQuery;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

    @Test
    void home_clearsBothLookupPathsWithoutAffectingAnotherBook() {
        RecipeBookCache book = book();
        RecipeBookCache otherBook = book();
        Category category = mock(Category.class);
        StackReference reference = mock(StackReference.class);
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        book.setResearchItems(new ArrayList<>(List.of(reference)));
        book.setSubFolderRecipes(reference, List.of(recipe));
        book.openLookup(lookupItem(), true);
        otherBook.openLookup(lookupItem(), true);

        book.home(category);

        assertEquals(RecipeBookCache.Section.CATEGORY, book.getSection());
        assertSame(category, book.getCategory());
        assertNull(book.getLookupItem());
        assertNull(book.getQuery());
        assertNull(book.getResearchItem());
        book.addResearchItem(reference);
        assertTrue(book.getSubFolderRecipes().isEmpty());
        assertFalse(book.back());
        assertEquals(RecipeBookCache.Section.USES, otherBook.getSection());
    }

    @Test
    void openSearch_startsWithoutLookupOrCategoryFilterAndBackRestoresFilter() {
        RecipeBookCache book = book();
        Category category = mock(Category.class);
        CategoryFilter filter = mock(CategoryFilter.class);
        RecipeQuery query = new RecipeQuery("helmet", "", "");
        book.openCategory(category);
        book.setCategoryFilter(filter);
        book.addResearchItem(mock(StackReference.class));

        book.openSearch(query);

        assertEquals(RecipeBookCache.Section.SEARCH, book.getSection());
        assertSame(category, book.getCategory());
        assertSame(query, book.getQuery());
        assertTrue(book.getSearchFilter().isEmpty());
        assertNull(book.getResearchItem());
        assertTrue(book.back());
        assertSame(filter, book.getCategoryFilter().orElseThrow());

        book.openLookup(lookupItem(), true);
        book.openSearch(query);
        assertNull(book.getLookupItem());
        assertNull(book.getCategory());
    }

    @Test
    void closeAndContextChange_isolateOrdinaryRecipeFromElite() {
        RecipeBookCache book = book();
        Inventory ordinaryScreen = mock(Inventory.class);
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        book.openLookup(lookupItem(), true);
        book.openRecipe(List.of(recipe), 0);

        book.close(ordinaryScreen, true);

        assertTrue(book.isReplacedScreen(ordinaryScreen));
        assertEquals(RecipeBookCache.Section.RECIPE, book.getSection());
        assertEquals(List.of(recipe), book.getSubFolderRecipes());
        assertFalse(book.back());

        CacheEliteCraftingTable elite = mock(CacheEliteCraftingTable.class);
        book.setEliteCraftingTable(elite);
        assertEquals(RecipeBookCache.Section.MAIN, book.getSection());
        assertTrue(book.getSubFolderRecipes().isEmpty());

        book.openRecipe(List.of(recipe), 0);
        book.setEliteCraftingTable(elite);
        assertEquals(RecipeBookCache.Section.RECIPE, book.getSection());
        book.close(mock(Inventory.class), true);
        assertEquals(RecipeBookCache.Section.MAIN, book.getSection());
        assertFalse(book.hasEliteCraftingTable());
        assertTrue(book.getSubFolderRecipes().isEmpty());
    }

    @Test
    void resetIndexedData_clearsLookupAndInvalidatesPreviouslyScheduledActions() {
        RecipeBookCache book = book();
        book.openLookup(lookupItem(), true);
        book.addResearchItem(mock(StackReference.class));
        long revision = book.getNavigationRevision();

        book.resetIndexedData();

        assertEquals(RecipeBookCache.Section.MAIN, book.getSection());
        assertNull(book.getLookupItem());
        assertNull(book.getResearchItem());
        assertFalse(book.back());
        assertTrue(book.getNavigationRevision() > revision);
    }

    private static RecipeBookCache book() {
        return new RecipeBookCache(null, () -> 32);
    }

    private static ItemStack lookupItem() {
        ItemStack item = mock(ItemStack.class);
        ItemStack snapshot = mock(ItemStack.class);
        when(item.clone()).thenReturn(snapshot);
        return item;
    }

    private record Page(String section, int page, String filter) {
    }
}
