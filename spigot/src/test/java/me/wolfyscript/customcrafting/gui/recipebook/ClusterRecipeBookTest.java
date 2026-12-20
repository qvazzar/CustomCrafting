package me.wolfyscript.customcrafting.gui.recipebook;

import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache.Section;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.utilities.api.inventory.gui.GuiCluster;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.InventoryAPI;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClusterRecipeBookTest {

    @Test
    void openCurrent_lastRecipeIsStillSelected_preparesItsIngredientsAgain() {
        RecipeBookCache book = spy(new RecipeBookCache(null));
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        CCCache cache = mock(CCCache.class);
        Player player = mock(Player.class);
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(mock(Inventory.class));
        when(player.getOpenInventory()).thenReturn(view);
        when(cache.getRecipeBookCache()).thenReturn(book);
        doReturn(Section.RECIPE).when(book).getSection();
        GuiHandler<CCCache> handler = mock();
        InventoryAPI<CCCache> inventoryAPI = mock();
        GuiCluster<CCCache> cluster = mock();
        when(handler.getCustomCache()).thenReturn(cache);
        when(handler.getPlayer()).thenReturn(player);
        when(handler.getInvAPI()).thenReturn(inventoryAPI);
        when(inventoryAPI.getGuiCluster(ClusterRecipeBook.KEY)).thenReturn(cluster);
        when(handler.getHistory(cluster)).thenReturn(new ArrayList<>());
        doNothing().when(book).applyRecipeToButtons(handler, recipe);

        book.prepareVisibleRecipe(handler, recipe);
        ClusterRecipeBook.openCurrent(handler);
        book.prepareVisibleRecipe(handler, recipe);
        book.prepareVisibleRecipe(handler, recipe);

        verify(handler).openWindow(ClusterRecipeBook.RECIPE_OVERVIEW);
        verify(book, times(2)).applyRecipeToButtons(handler, recipe);
    }
}
