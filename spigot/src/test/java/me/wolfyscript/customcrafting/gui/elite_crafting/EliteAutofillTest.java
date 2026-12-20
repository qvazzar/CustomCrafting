package me.wolfyscript.customcrafting.gui.elite_crafting;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.customitem.EliteCraftingTableSettings;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeBook;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.data.CraftingData;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.UnsafeValues;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EliteAutofillTest {

    @Test
    void conflictingPreparedRecipeKeepsLiveItemsAndGoesBackToTheBook() {
        CustomCrafting plugin;
        UnsafeValues unsafe = mock();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            plugin = mock(CustomCrafting.class, RETURNS_DEEP_STUBS);
        }

        GuiHandler<CCCache> handler = mock();
        Player player = mock();
        CCCache cache = mock();
        RecipeBookCache book = mock();
        CacheEliteCraftingTable table = mock();
        WorkbenchSession session = mock();
        Inventory screen = mock();
        Inventory grid = mock();
        InventoryView view = mock();
        PlayerInventory inventory = mock();
        WorkbenchCollection layout = new WorkbenchCollection(2, 3);
        when(handler.getPlayer()).thenReturn(player);
        when(handler.getCustomCache()).thenReturn(cache);
        when(cache.getRecipeBookCache()).thenReturn(book);
        when(cache.getEliteWorkbench()).thenReturn(table);
        when(book.getEliteCraftingTable()).thenReturn(table);
        when(table.getSession()).thenReturn(session);
        when(table.getCurrentGridSize()).thenReturn((byte) 2);
        EliteCraftingTableSettings settings = mock();
        when(table.getSettings()).thenReturn(settings);
        when(session.owns(screen)).thenReturn(true);
        when(session.owns(grid)).thenReturn(true);
        when(session.layout()).thenReturn(layout);
        Block block = mock();
        when(session.workbench(plugin, player)).thenReturn(block);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getOpenInventory()).thenReturn(view);
        when(view.getTopInventory()).thenReturn(grid);
        when(player.hasPermission("customcrafting.recipebook.autofill")).thenReturn(true);
        when(plugin.getConfigHandler().getConfig().isRecipeBookAutofillEnabled()).thenReturn(true);

        ItemStack original = mock();
        when(original.clone()).thenReturn(original);
        when(original.getType()).thenReturn(Material.IRON_INGOT);
        when(original.asQuantity(1)).thenReturn(original);
        when(original.getAmount()).thenReturn(1);
        when(original.getMaxStackSize()).thenReturn(64);
        when(inventory.getStorageContents()).thenReturn(new ItemStack[]{original});
        when(inventory.getMaxStackSize()).thenReturn(64);
        ItemStack[] empty = new ItemStack[4];
        when(table.getContents()).thenReturn(empty);

        CraftingRecipe<?, ?> requested = mock();
        Ingredient ingredient = mock();
        StackReference reference = mock();
        StackIdentifier identifier = mock();
        when(requested.getIngredients()).thenReturn(List.of(ingredient));
        when(requested.checkConditions(any())).thenReturn(true);
        when(ingredient.choices()).thenReturn(List.of(reference));
        when(reference.identifier()).thenReturn(Optional.of(identifier));
        when(identifier.permission()).thenReturn(Optional.empty());
        when(reference.amount()).thenReturn(1);
        when(reference.matches(original, false, true)).thenReturn(true);
        when(plugin.getRecipeBookIndex().visible(player, requested, table)).thenReturn(true);

        CraftingData conflict = mock();
        CraftingRecipe<?, ?> other = mock();
        org.mockito.Mockito.doReturn(other).when(conflict).getRecipe();
        AtomicReference<Consumer<InventoryView>> pending = new AtomicReference<>();
        when(session.requestAutofill(any())).thenAnswer(call -> {
            pending.set(call.getArgument(0));
            return true;
        });

        try (MockedStatic<EliteCraftingCluster> cluster = mockStatic(EliteCraftingCluster.class);
             MockedStatic<ClusterRecipeBook> recipeBook = mockStatic(ClusterRecipeBook.class);
             MockedStatic<ButtonSlotResult> preparation = mockStatic(ButtonSlotResult.class)) {
            preparation.when(() -> ButtonSlotResult.preview(eq(plugin), eq(table), any(Conditions.Data.class), any(ItemStack[].class)))
                    .thenReturn(conflict);
            cluster.when(() -> EliteCraftingCluster.canReturn(plugin, handler, table)).thenReturn(true);
            new EliteAutofill(plugin).request(handler, screen, requested, false);
            assertNotNull(pending.get());
            pending.get().accept(view);

            verify(inventory, never()).setStorageContents(any());
            verify(table, never()).setContents(any());
            verify(view, never()).setItem(anyInt(), any());
            verify(book).setEliteCraftingTable(table);
            recipeBook.verify(() -> ClusterRecipeBook.openCurrent(handler));
        }
    }
}
