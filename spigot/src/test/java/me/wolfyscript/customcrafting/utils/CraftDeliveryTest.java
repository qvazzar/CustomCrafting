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

import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.data.CCPlayerData;
import me.wolfyscript.customcrafting.data.recipebook.RecipeBookDataService;
import me.wolfyscript.customcrafting.handlers.ConfigHandler;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.data.CraftingData;
import me.wolfyscript.customcrafting.recipes.items.Result;
import me.wolfyscript.utilities.util.NamespacedKey;
import me.wolfyscript.utilities.util.RandomCollection;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.UnsafeValues;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.UUID;
import java.util.function.IntConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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

    @Test
    void shiftCraftRecordsRecipeOnceAfterDeliveringDifferentOutputs() {
        CustomCrafting plugin;
        UnsafeValues unsafe = mock(UnsafeValues.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            plugin = mock(CustomCrafting.class);
        }
        RecipeBookDataService data = mock(RecipeBookDataService.class);
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getRecipeBookData()).thenReturn(data);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(config.getConfig().isRecipeBookHistoryEnabled()).thenReturn(true);
        when(config.getConfig().getRecipeBookHistoryLimit()).thenReturn(45);
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        when(player.hasPermission("customcrafting.recipebook.history")).thenReturn(true);
        when(player.getInventory()).thenReturn(inventory);
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getClickedInventory()).thenReturn(mock(Inventory.class));
        when(event.isShiftClick()).thenReturn(true);
        CraftingData craft = mock(CraftingData.class);
        CraftingRecipe<?, ?> recipe = mock(CraftingRecipe.class);
        doReturn(recipe).when(craft).getRecipe();
        when(craft.getPossibleResultAmount()).thenReturn(2);
        when(recipe.getNamespacedKey()).thenReturn(new NamespacedKey("test", "mixed"));
        when(recipe.getConditions()).thenReturn(mock(Conditions.class));
        Result result = mock(Result.class);
        when(craft.getResult()).thenReturn(result);
        StackReference first = mock(StackReference.class);
        StackReference second = mock(StackReference.class);
        RandomCollection<StackReference> random = mock();
        when(random.next()).thenReturn(first, second);
        when(result.randomChoices(player)).thenReturn(random);
        ItemStack stone = output(Material.STONE);
        ItemStack dirt = output(Material.DIRT);
        when(result.item(craft, player, null)).thenReturn(stone);
        when(result.item(craft, first, player, null)).thenReturn(stone);
        when(result.item(craft, second, player, null)).thenReturn(dirt);
        when(inventory.addItem(stone)).thenReturn(new HashMap<>());
        when(inventory.addItem(dirt)).thenReturn(new HashMap<>());

        CraftManager manager = new CraftManager(plugin);
        IntConsumer consume = mock(IntConsumer.class);
        CCPlayerData playerStore = mock(CCPlayerData.class);
        ItemStack air = output(Material.AIR);
        when(unsafe.createEmptyStack()).thenReturn(air);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<PlayerUtil> players = mockStatic(PlayerUtil.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            players.when(() -> PlayerUtil.getStore(player)).thenReturn(playerStore);
            when(inventory.getStorageContents()).thenReturn(new ItemStack[0]);
            assertEquals(0, manager.collectResult(event, craft, player, consume));
            verifyNoInteractions(data, consume);

            when(inventory.getStorageContents()).thenReturn(new ItemStack[1]);
            assertEquals(2, manager.collectResult(event, craft, player, consume));
        }
        InOrder order = inOrder(consume, inventory, data);
        order.verify(consume).accept(2);
        order.verify(inventory).addItem(stone);
        order.verify(inventory).addItem(dirt);
        order.verify(data).recordCraft(id, "test:mixed", 45);
        order.verifyNoMoreInteractions();
    }

    private static ItemStack output(Material material) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.getType()).thenReturn(material);
        when(stack.getAmount()).thenReturn(1);
        when(stack.getMaxStackSize()).thenReturn(64);
        when(stack.clone()).thenReturn(stack);
        return stack;
    }
}
