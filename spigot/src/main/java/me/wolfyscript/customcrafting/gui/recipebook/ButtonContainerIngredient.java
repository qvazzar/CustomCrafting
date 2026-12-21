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
import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipeAnvil;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import me.wolfyscript.customcrafting.recipebook.IngredientAvailability;
import me.wolfyscript.customcrafting.utils.PlayerUtil;
import me.wolfyscript.customcrafting.recipes.items.RecipeItemStack;
import me.wolfyscript.utilities.api.inventory.gui.GuiCluster;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiWindow;
import me.wolfyscript.utilities.api.inventory.gui.button.Button;
import me.wolfyscript.utilities.api.inventory.gui.button.ButtonType;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import me.wolfyscript.utilities.util.NamespacedKey;
import me.wolfyscript.utilities.util.inventory.ItemUtils;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

public class ButtonContainerIngredient extends Button<CCCache> {

    private static final String KEY = "ingredient.container_";
    private final CustomCrafting plugin;
    private final int ingredient;
    private boolean recipeBookCluster;
    private final Map<GuiHandler<CCCache>, ItemStack> displayedItems = new WeakHashMap<>();
    private final Set<GuiHandler<CCCache>> assignedInputs = Collections.newSetFromMap(new WeakHashMap<>());

    ButtonContainerIngredient(CustomCrafting plugin, int slot) {
        super(key(slot), ButtonType.DUMMY);
        this.plugin = plugin;
        this.ingredient = slot;
    }

    private final Map<GuiHandler<CCCache>, List<StackReference>> variantsMap = new WeakHashMap<>();
    private final Map<GuiHandler<CCCache>, Integer> timings = new WeakHashMap<>();
    private final Map<GuiHandler<CCCache>, Supplier<Boolean>> tasks = new WeakHashMap<>();

    public static NamespacedKey namespacedKey(int slot) {
        return new NamespacedKey(ClusterRecipeBook.KEY, key(slot));
    }

    public static String key(int slot) {
        return KEY + slot;
    }

    public static NamespacedKey key(GuiCluster<CCCache> cluster, int slot) {
        return new NamespacedKey(cluster.getId(), key(slot));
    }

    @Override
    public void init(GuiWindow guiWindow) {
        //NOT NEEDED
    }

    @Override
    public void init(GuiCluster<CCCache> guiCluster) {
        recipeBookCluster = ClusterRecipeBook.KEY.equals(guiCluster.getId());
    }

    public static void removeTasks(GuiHandler<CCCache> guiHandler) {
        removeTasks(guiHandler, ClusterRecipeBook.KEY);
    }

    public static void removeTasks(GuiHandler<CCCache> guiHandler, String clusterID) {
        GuiCluster<CCCache> cluster = guiHandler.getInvAPI().getGuiCluster(clusterID);
        for (int i = 0; i < 54; i++) {
            if (cluster.getButton(key(i)) instanceof ButtonContainerIngredient button) {
                button.removeTask(guiHandler);
                button.setTiming(guiHandler, 0);
            }
        }
    }

    public static void resetButtons(GuiHandler<CCCache> guiHandler) {
        resetButtons(guiHandler, ClusterRecipeBook.KEY);
    }

    public static void resetButtons(GuiHandler<CCCache> guiHandler, String clusterID) {
        GuiCluster<CCCache> cluster = guiHandler.getInvAPI().getGuiCluster(clusterID);
        for (int i = 0; i < 54; i++) {
            if (cluster.getButton(key(i)) instanceof ButtonContainerIngredient button) {
                button.removeTask(guiHandler);
                button.setTiming(guiHandler, 0);
                button.removeVariants(guiHandler);
            }
        }
    }

    @Override
    public void postExecute(GuiHandler<CCCache> guiHandler, Player player, GUIInventory<CCCache> inventory, ItemStack itemStack, int slot, InventoryInteractEvent event) throws IOException {

    }

    @Override
    public void preRender(GuiHandler<CCCache> guiHandler, Player player, GUIInventory<CCCache> inventory, ItemStack itemStack, int slot, boolean help) {

    }

    @Override
    public boolean execute(GuiHandler<CCCache> guiHandler, Player player, GUIInventory<CCCache> inventory, int slot, InventoryInteractEvent event) {
        if (!(event instanceof InventoryClickEvent click)
                || click.getClick() != ClickType.LEFT && click.getClick() != ClickType.RIGHT) return true;
        List<StackReference> variants = getVariantsMap(guiHandler);
        int timing = getTiming(guiHandler);
        if (timing < variants.size() && canView(player, variants.get(timing)) && canViewRecipe(guiHandler, inventory)) {
            ItemStack displayed = displayedItems.get(guiHandler);
            boolean uses = click.getClick() == ClickType.RIGHT;
            if (!uses && assignedInputs.contains(guiHandler)) {
                ClusterRecipeBook.openIngredient(plugin, guiHandler, inventory.inventory(), displayed);
            } else {
                ClusterRecipeBook.openItem(plugin, guiHandler, inventory.inventory(), displayed, uses);
            }
        }
        return true;
    }

    private boolean canViewRecipe(GuiHandler<CCCache> handler, GUIInventory<CCCache> inventory) {
        CustomRecipe<?> recipe = viewedRecipe(handler, inventory);
        return recipe != null && plugin.getRecipeBookIndex().visible(handler.getPlayer(), recipe, PlayerUtil.getRecipeBookContext(handler));
    }

    private CustomRecipe<?> viewedRecipe(GuiHandler<CCCache> handler, GUIInventory<CCCache> inventory) {
        CCCache cache = handler.getCustomCache();
        return ClusterRecipeBook.KEY.equals(inventory.getWindow().getNamespacedKey().getNamespace())
                ? cache.getRecipeBookCache().getCurrentRecipe() : cache.getCacheRecipeView().getRecipe().orElse(null);
    }

    private boolean canView(Player player, StackReference reference) {
        return reference.identifier().flatMap(StackIdentifier::permission).map(player::hasPermission).orElse(true);
    }

    @Override
    public void render(GuiHandler<CCCache> handler, Player player, GUIInventory<CCCache> guiInventory,
                       Inventory inventory, ItemStack itemStack, int slot, boolean help) {
        List<StackReference> variants = getVariantsMap(handler);
        if (variants.isEmpty()) {
            displayedItems.remove(handler);
            inventory.setItem(slot, ItemUtils.AIR);
            return;
        }
        write(handler, player, inventory, slot, variants.get(getTiming(handler)));
        if (variants.size() > 1) {
            Inventory screen = guiInventory.inventory();
            tasks.put(handler, () -> {
                Player online = handler.getPlayer();
                if (online == null || handler.getWindow() != guiInventory.getWindow()
                        || handler.getCustomCache().getRecipeBookCache().isReplacedScreen(screen)) return true;
                if (!screen.equals(online.getOpenInventory().getTopInventory())) return false;
                if (!(screen.getHolder() instanceof GUIInventoryHolder<?> holder) || holder.guiHandler() != handler
                        || !canViewRecipe(handler, guiInventory)) return true;
                int variant = (getTiming(handler) + 1) % variants.size();
                write(handler, online, screen, slot, variants.get(variant));
                setTiming(handler, variant);
                return false;
            });
        }
    }

    private void write(GuiHandler<CCCache> handler, Player player, Inventory inventory,
                       int slot, StackReference reference) {
        ItemStack stack = canView(player, reference) ? reference.referencedStack() : null;
        if (stack == null || stack.isEmpty()) {
            displayedItems.remove(handler);
            inventory.setItem(slot, ItemUtils.AIR);
            return;
        }

        displayedItems.put(handler, stack.clone());
        inventory.setItem(slot, stack.clone());
    }

    public void setTiming(GuiHandler<CCCache> guiHandler, int timing) {
        timings.put(guiHandler, timing);
    }

    public int getTiming(GuiHandler<CCCache> guiHandler) {
        return timings.getOrDefault(guiHandler, 0);
    }

    @NotNull
    public List<StackReference> getVariantsMap(GuiHandler<CCCache> guiHandler) {
        return variantsMap.getOrDefault(guiHandler, List.of());
    }

    public void removeVariants(GuiHandler<CCCache> guiHandler) {
        assignedInputs.remove(guiHandler);
        variantsMap.remove(guiHandler);
        displayedItems.remove(guiHandler);
    }

    public void setVariants(GuiHandler<CCCache> guiHandler, RecipeItemStack recipeItemStack) {
        boolean anvilResult = ingredient == 34 && assignedRecipe(guiHandler) instanceof CustomRecipeAnvil;
        setVariants(guiHandler, recipeItemStack.choices(), recipeItemStack instanceof Ingredient && !anvilResult);
    }

    public void setVariants(GuiHandler<CCCache> guiHandler, List<StackReference> variants) {
        CustomRecipe<?> recipe = assignedRecipe(guiHandler);
        setVariants(guiHandler, variants, recipe != null && IngredientAvailability.isIngredientButton(recipe, ingredient));
    }

    private CustomRecipe<?> assignedRecipe(GuiHandler<CCCache> handler) {
        CCCache cache = handler.getCustomCache();
        return recipeBookCluster ? cache.getRecipeBookCache().getCurrentRecipe() : cache.getCacheRecipeView().getRecipe().orElse(null);
    }

    private void setVariants(GuiHandler<CCCache> guiHandler, List<StackReference> variants, boolean input) {
        List<StackReference> visible = variants == null ? List.of() : variants.stream()
                .filter(Objects::nonNull)
                .filter(reference -> canView(guiHandler.getPlayer(), reference))
                .toList();
        variantsMap.put(guiHandler, visible);
        displayedItems.remove(guiHandler);
        if (input) {
            assignedInputs.add(guiHandler);
        } else {
            assignedInputs.remove(guiHandler);
        }
        removeTask(guiHandler);
        setTiming(guiHandler, 0);
    }

    public void removeTask(GuiHandler<CCCache> guiHandler) {
        synchronized (tasks) {
            tasks.remove(guiHandler);
        }
    }

    public Collection<Supplier<Boolean>> getTasks() {
        synchronized (tasks) {
            return tasks.values();
        }
    }
}
