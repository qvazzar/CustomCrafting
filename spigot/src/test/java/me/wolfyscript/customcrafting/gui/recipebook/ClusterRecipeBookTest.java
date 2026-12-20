package me.wolfyscript.customcrafting.gui.recipebook;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.recipebook.RecipeBookIndex;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache.Section;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.utilities.api.inventory.gui.GuiCluster;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.InventoryAPI;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import org.bukkit.Bukkit;
import org.bukkit.UnsafeValues;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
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

    @Test
    void middleClick_isConsumedAndClosesTheBookOnTheNextTick() {
        CustomCrafting plugin = mockPlugin();
        Fixture fixture = new Fixture();
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(fixture.click.getClick()).thenReturn(ClickType.LEFT, ClickType.MIDDLE);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            assertFalse(ClusterRecipeBook.interceptMiddleClick(plugin, fixture.handler, fixture.gui, fixture.click));
            assertTrue(ClusterRecipeBook.interceptMiddleClick(plugin, fixture.handler, fixture.gui, fixture.click));

            verify(fixture.click).setCancelled(true);
            verify(fixture.handler, never()).close();
            ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), action.capture());
            action.getValue().run();
            verify(fixture.handler).close();
        }
    }

    @Test
    void scheduledClick_isIgnoredAfterBookStateIsResetEvenIfScreenIsStillOpen() {
        CustomCrafting plugin = mockPlugin();
        Fixture fixture = new Fixture();
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        Runnable click = mock(Runnable.class);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            ClusterRecipeBook.afterClick(plugin, fixture.handler, fixture.screen, click);
            fixture.book.resetIndexedData();

            ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), action.capture());
            action.getValue().run();
            verify(click, never()).run();
        }
    }

    @Test
    void cardClick_checksTheRenderedReferenceWithoutGeneratingItsStackAgain() {
        CustomCrafting plugin = mockPlugin();
        RecipeBookIndex index = mock(RecipeBookIndex.class);
        when(plugin.getRecipeBookIndex()).thenReturn(index);
        Fixture fixture = new Fixture();
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        StackReference reference = mock(StackReference.class);
        StackIdentifier identifier = mock(StackIdentifier.class);
        ItemStack snapshot = mock(ItemStack.class);
        ItemStack inventoryItem = mock(ItemStack.class);
        when(recipe.recipeBookStacks()).thenReturn(List.of(reference));
        when(reference.identifier()).thenReturn(Optional.of(identifier));
        when(identifier.permission()).thenReturn(Optional.of("recipebook.result"));
        ItemStack differentSnapshot = mock(ItemStack.class);
        when(reference.referencedStack()).thenReturn(snapshot, differentSnapshot);
        when(snapshot.clone()).thenReturn(inventoryItem);
        when(index.visible(fixture.player, recipe, null)).thenReturn(true);
        when(fixture.player.hasPermission("recipebook.result")).thenReturn(true);
        when(fixture.click.getClick()).thenReturn(ClickType.LEFT);
        when(fixture.click.getCurrentItem()).thenReturn(inventoryItem);
        ButtonContainerRecipeBook button = new ButtonContainerRecipeBook(plugin, 0);
        button.setRecipes(fixture.handler, List.of(recipe), fixture.player);
        button.render(fixture.handler, fixture.player, fixture.gui, fixture.screen, null, 0, false);

        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            button.execute(fixture.handler, fixture.player, fixture.gui, 0, fixture.click);
            when(fixture.player.hasPermission("recipebook.result")).thenReturn(false);
            button.execute(fixture.handler, fixture.player, fixture.gui, 0, fixture.click);

            verify(scheduler).runTask(eq(plugin), any(Runnable.class));
            verify(reference).referencedStack();
            verify(fixture.screen).setItem(0, inventoryItem);
        }
    }

    private static CustomCrafting mockPlugin() {
        UnsafeValues unsafeValues = mock(UnsafeValues.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafeValues);
            return mock(CustomCrafting.class);
        }
    }

    private static final class Fixture {

        private final GuiHandler<CCCache> handler = mock();
        private final Player player = mock(Player.class);
        private final Inventory screen = mock(Inventory.class);
        private final GUIInventory<CCCache> gui = mock();
        private final RecipeBookCache book = new RecipeBookCache(null);
        private final InventoryClickEvent click = mock(InventoryClickEvent.class);

        private Fixture() {
            CCCache cache = mock(CCCache.class);
            InventoryView view = mock(InventoryView.class);
            when(handler.getCustomCache()).thenReturn(cache);
            when(handler.getPlayer()).thenReturn(player);
            when(cache.getRecipeBookCache()).thenReturn(book);
            when(player.getOpenInventory()).thenReturn(view);
            when(view.getTopInventory()).thenReturn(screen);
            when(gui.inventory()).thenReturn(screen);
        }
    }
}
