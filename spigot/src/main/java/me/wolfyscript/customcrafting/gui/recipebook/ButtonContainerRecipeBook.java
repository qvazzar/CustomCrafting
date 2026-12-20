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

package me.wolfyscript.customcrafting.gui.recipebook;

import com.wolfyscript.utilities.bukkit.gui.GUIInventoryHolder;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.recipebook.RecipeContainer;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.utils.PlayerUtil;
import me.wolfyscript.utilities.api.inventory.gui.GuiCluster;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiWindow;
import me.wolfyscript.utilities.api.inventory.gui.button.Button;
import me.wolfyscript.utilities.api.inventory.gui.button.ButtonType;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

class ButtonContainerRecipeBook extends Button<CCCache> {

    private static final String KEY = "recipe_book.container_";
    private final CustomCrafting plugin;
    private final Map<GuiHandler<CCCache>, Card> cards = new WeakHashMap<>();

    ButtonContainerRecipeBook(CustomCrafting plugin, int slot) {
        super(key(slot), ButtonType.DUMMY);
        this.plugin = plugin;
    }

    static String key(int slot) {
        return KEY + slot;
    }

    static NamespacedKey namespacedKey(int slot) {
        return new NamespacedKey(ClusterRecipeBook.KEY, key(slot));
    }

    static void resetButtons(GuiHandler<CCCache> handler) {
        for (int i = 0; i < ClusterRecipeBook.CARDS_PER_PAGE; i++) {
            if (handler.getInvAPI().getButton(namespacedKey(i)) instanceof ButtonContainerRecipeBook button) {
                button.cards.remove(handler);
            }
        }
    }

    @Override
    public void init(GuiWindow guiWindow) {
    }

    @Override
    public void init(GuiCluster<CCCache> guiCluster) {
    }

    @Override
    public void postExecute(GuiHandler<CCCache> handler, Player player, GUIInventory<CCCache> inventory,
                            ItemStack itemStack, int slot, InventoryInteractEvent event) {
    }

    @Override
    public void preRender(GuiHandler<CCCache> handler, Player player, GUIInventory<CCCache> inventory,
                          ItemStack itemStack, int slot, boolean help) {
    }

    @Override
    public boolean execute(GuiHandler<CCCache> handler, Player player, GUIInventory<CCCache> inventory,
                           int slot, InventoryInteractEvent event) {
        Card card = cards.get(handler);
        if (card == null || !inventory.inventory().equals(card.screen)
                || !(event instanceof InventoryClickEvent click)) return true;
        List<CustomRecipe<?>> recipes = card.recipes.stream()
                .filter(recipe -> plugin.getRecipeBookIndex().visible(player, recipe, PlayerUtil.getRecipeBookContext(handler)))
                .toList();
        Display displayed = card.displays.get(card.variant);
        if (!recipes.contains(displayed.recipe())) return true;
        ItemStack clicked = click.getCurrentItem();
        if (clicked == null || clicked.isEmpty()) return true;
        boolean accessible = displayed.stack() == null || displayed.stack().equals(clicked)
                && RecipeContainer.displayItems(displayed.recipe(), player).contains(displayed.stack());
        if (!accessible) return true;
        if (click.getClick() == ClickType.LEFT) {
            ClusterRecipeBook.openDetail(plugin, handler, inventory.inventory(), recipes, recipes.indexOf(displayed.recipe()));
        } else if (click.getClick() == ClickType.RIGHT && displayed.stack() != null) {
            ClusterRecipeBook.openItem(plugin, handler, inventory.inventory(), clicked, true);
        }
        return true;
    }

    @Override
    public void render(GuiHandler<CCCache> handler, Player player, GUIInventory<CCCache> guiInventory,
                       Inventory inventory, ItemStack itemStack, int slot, boolean help) {
        Card card = cards.get(handler);
        if (card == null) return;
        card.slot = slot;
        card.screen = guiInventory.inventory();
        write(inventory, card);
    }

    private void write(Inventory inventory, Card card) {
        ItemStack stack = card.displays.get(card.variant).stack();
        inventory.setItem(card.slot, stack == null ? new ItemStack(Material.STONE) : stack.clone());
    }

    void setRecipes(GuiHandler<CCCache> handler, List<CustomRecipe<?>> recipes, Player player) {
        List<Display> displays = new ArrayList<>();
        for (CustomRecipe<?> recipe : recipes) {
            List<ItemStack> results = RecipeContainer.displayItems(recipe, player);
            if (results.isEmpty()) {
                displays.add(new Display(recipe, null));
            } else {
                results.forEach(stack -> displays.add(new Display(recipe, stack)));
            }
        }
        Card previous = cards.get(handler);
        int variant = previous != null && previous.displays.equals(displays) ? previous.variant : 0;
        cards.put(handler, new Card(List.copyOf(recipes), displays, variant));
    }

    void cycle() {
        cards.entrySet().removeIf(entry -> {
            GuiHandler<CCCache> handler = entry.getKey();
            Player player = handler.getPlayer();
            Card card = entry.getValue();
            if (player == null || handler.getWindow() == null
                    || !ClusterRecipeBook.CATEGORY_OVERVIEW.equals(handler.getWindow().getNamespacedKey())) return true;
            Inventory inventory = player.getOpenInventory().getTopInventory();
            if (!inventory.equals(card.screen)) return false;
            if (!(inventory.getHolder() instanceof GUIInventoryHolder<?> holder) || holder.guiHandler() != handler) return true;
            if (card.displays.size() > 1) {
                card.variant = (card.variant + 1) % card.displays.size();
                Display display = card.displays.get(card.variant);
                if (plugin.getRecipeBookIndex().visible(player, display.recipe(), PlayerUtil.getRecipeBookContext(handler))
                        && (display.stack() == null || RecipeContainer.displayItems(display.recipe(), player).contains(display.stack()))) {
                    write(inventory, card);
                } else {
                    inventory.setItem(card.slot, null);
                }
            }
            return false;
        });
    }

    private record Display(CustomRecipe<?> recipe, ItemStack stack) {
    }

    private static final class Card {
        private final List<CustomRecipe<?>> recipes;
        private final List<Display> displays;
        private int variant;
        private int slot;
        private Inventory screen;

        private Card(List<CustomRecipe<?>> recipes, List<Display> displays, int variant) {
            this.recipes = recipes;
            this.displays = displays;
            this.variant = variant;
        }
    }
}
