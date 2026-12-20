package me.wolfyscript.customcrafting.gui.elite_crafting;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.MainConfig;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeBook;
import me.wolfyscript.customcrafting.recipebook.IngredientAvailability;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.data.CraftingData;
import me.wolfyscript.customcrafting.utils.CraftManager;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/**
 * Transfers a book recipe into a live Elite session.
 *
 * @since 4.19.1.4-ELY
 */
public final class EliteAutofill {

    private final CustomCrafting plugin;

    public EliteAutofill(CustomCrafting plugin) {
        this.plugin = plugin;
    }

    /** @since 4.19.1.4-ELY */
    public boolean canUse(Player player) {
        return config().isRecipeBookAutofillEnabled() && player.hasPermission("customcrafting.recipebook.autofill");
    }

    /** @since 4.19.1.4-ELY */
    public void request(GuiHandler<CCCache> handler, Inventory screen, CustomRecipe<?> selected, boolean maximum) {
        Player player = handler.getPlayer();
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        CacheEliteCraftingTable table = book.getEliteCraftingTable();
        if (!(selected instanceof CraftingRecipe<?, ?> recipe) || !canUse(player)
                || maximum && !config().isRecipeBookAutofillShiftClickEnabled()
                || table == null || table != handler.getCustomCache().getEliteWorkbench()
                || table.getContents() == null || !table.getSession().owns(screen) || table.getSession().hasPendingAutofill()) return;
        if (!EliteCraftingCluster.canReturn(plugin, handler, table)) {
            endSession(handler);
            return;
        }
        if (!plugin.getRecipeBookIndex().visible(player, recipe, table)) {
            message(player, "conditions");
            return;
        }

        ItemStack[] storage = IngredientAvailability.copy(player.getInventory().getStorageContents());
        ItemStack[] matrix = IngredientAvailability.copy(table.getContents());
        IngredientAvailability.Transfer transfer = new IngredientAvailability(player, recipe, config().isRecipeBookAutofillProtectSpecialItems())
                .transfer(recipe, storage, matrix, table.getCurrentGridSize(), player.getInventory().getMaxStackSize(), maximum);
        if (transfer.failure() != null) {
            message(player, transfer.failure().name().toLowerCase(Locale.ROOT));
            return;
        }

        if (table.getSession().requestAutofill(view -> apply(handler, table, view, recipe, transfer, storage, matrix))) {
            book.replaceScreen(screen);
            EliteCraftingCluster.openGrid(handler, table);
        }
    }

    private void apply(GuiHandler<CCCache> handler, CacheEliteCraftingTable table, InventoryView view,
                       CraftingRecipe<?, ?> recipe, IngredientAvailability.Transfer transfer,
                       ItemStack[] storage, ItemStack[] matrix) {
        Player player = handler.getPlayer();
        Block block = table.getSession().workbench(plugin, player);
        if (block == null || !EliteCraftingCluster.canReturn(plugin, handler, table)) {
            endSession(handler);
            return;
        }
        if (!canUse(player) || !plugin.getRecipeBookIndex().visible(player, recipe, table)) {
            reopenBook(handler, table, "conditions");
            return;
        }
        if (!isCurrent(handler, table, view, storage, matrix)) {
            returnAfterConflict(handler, table, view, "conflict");
            return;
        }

        Conditions.Data conditions = Conditions.Data.of(player).setBlock(block).setInventoryView(view)
                .setEliteCraftingTableSettings(table.getSettings());
        if (!recipe.checkConditions(conditions)) {
            returnAfterConflict(handler, table, view, "conditions");
            return;
        }
        CraftManager manager = plugin.getCraftManager();
        CraftingData prepared = ButtonSlotResult.preview(plugin, table, conditions, IngredientAvailability.copy(transfer.matrix()));
        ItemStack result = prepared == null || prepared.getRecipe() != recipe ? null : prepared.getResult().item(prepared, player, block);

        if (!isCurrent(handler, table, view, storage, matrix)) {
            returnAfterConflict(handler, table, view, "conflict");
            return;
        }
        if (!EliteCraftingCluster.canReturn(plugin, handler, table)) {
            endSession(handler);
            return;
        }
        if (!canUse(player) || !plugin.getRecipeBookIndex().visible(player, recipe, table)) {
            returnAfterConflict(handler, table, view, "conditions");
            return;
        }
        if (result == null || result.isEmpty() || prepared.getPossibleResultAmount() != transfer.copies()
                || prepared.getNonNullIngredients().anyMatch(ingredient ->
                        !Objects.equals(ingredient.itemStack(), transfer.matrix()[ingredient.matrixSlot()]))) {
            returnAfterConflict(handler, table, view, "conflict");
            return;
        }

        WorkbenchCollection layout = table.getSession().layout();
        player.getInventory().setStorageContents(transfer.storage());
        layout.writeGrid(view, transfer.matrix());
        table.setContents(transfer.matrix());
        manager.put(player.getUniqueId(), prepared);
        table.prepareResult(prepared, result);
        view.setItem(layout.resultSlot(), result);
        handler.getCustomCache().getRecipeBookCache().setEliteCraftingTable(null);
    }

    private boolean isCurrent(GuiHandler<CCCache> handler, CacheEliteCraftingTable table, InventoryView view,
                              ItemStack[] storage, ItemStack[] matrix) {
        Player player = handler.getPlayer();
        return sessionStillOpen(handler, table, view)
                && table.getContents() != null
                && Arrays.equals(matrix, table.getContents())
                && table.getSession().layout().matchesGrid(view, matrix)
                && Arrays.equals(storage, IngredientAvailability.copy(player.getInventory().getStorageContents()));
    }

    private static boolean sessionStillOpen(GuiHandler<CCCache> handler, CacheEliteCraftingTable table, InventoryView view) {
        Player player = handler.getPlayer();
        return player != null && handler.getCustomCache().getEliteWorkbench() == table
                && table.getSession().owns(view.getTopInventory())
                && view.getTopInventory().equals(player.getOpenInventory().getTopInventory());
    }

    private void returnAfterConflict(GuiHandler<CCCache> handler, CacheEliteCraftingTable table, InventoryView view, String reason) {
        if (sessionStillOpen(handler, table, view)) reopenBook(handler, table, reason);
    }

    private void reopenBook(GuiHandler<CCCache> handler, CacheEliteCraftingTable table, String reason) {
        message(handler.getPlayer(), reason);
        handler.getCustomCache().getRecipeBookCache().setEliteCraftingTable(table);
        ClusterRecipeBook.openCurrent(handler);
    }

    private void endSession(GuiHandler<CCCache> handler) {
        Player player = handler.getPlayer();
        message(player, "workbench");
        plugin.getCraftManager().remove(player.getUniqueId());
        EliteCraftingCluster.finish(handler.getCustomCache(), player);
        handler.close();
    }

    private MainConfig config() {
        return plugin.getConfigHandler().getConfig();
    }

    /** @since 4.19.1.4-ELY */
    public static void message(Player player, CustomCrafting plugin, String reason) {
        plugin.getApi().getChat().sendMessage(player, plugin.getApi().getChat().translated("recipe_book.autofill." + reason));
    }

    private void message(Player player, String reason) {
        message(player, plugin, reason);
    }
}
