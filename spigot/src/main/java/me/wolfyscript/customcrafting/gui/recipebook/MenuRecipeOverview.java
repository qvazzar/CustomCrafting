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

import com.wolfyscript.utilities.bukkit.TagResolverUtil;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.CCPlayerData;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.recipebook.IngredientAvailability;
import me.wolfyscript.customcrafting.gui.CCWindow;
import me.wolfyscript.customcrafting.gui.main_gui.ClusterMain;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipeCauldron;
import me.wolfyscript.customcrafting.recipes.RecipeType;
import me.wolfyscript.customcrafting.utils.PlayerUtil;
import me.wolfyscript.lib.net.kyori.adventure.platform.bukkit.BukkitComponentSerializer;
import me.wolfyscript.lib.net.kyori.adventure.text.Component;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.MiniMessage;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.Tag;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiUpdate;
import me.wolfyscript.utilities.api.inventory.gui.button.Button;
import me.wolfyscript.utilities.api.inventory.gui.button.CallbackButtonRender;
import me.wolfyscript.utilities.api.language.Language;
import me.wolfyscript.utilities.api.language.LanguageAPI;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import me.wolfyscript.utilities.util.NamespacedKey;
import me.wolfyscript.utilities.util.inventory.PlayerHeadUtils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

public class MenuRecipeOverview extends CCWindow {

    private static final String NEXT_RECIPE = "next_recipe";
    private static final String PREVIOUS_RECIPE = "previous_recipe";
    private final BukkitTask ingredientTask;
    private final ClusterRecipeBook cluster;
    private final Map<GuiHandler<CCCache>, List<IngredientAvailability.IngredientCount>> summaries = new WeakHashMap<>();

    List<IngredientAvailability.IngredientCount> summary(GuiHandler<CCCache> handler) {
        return summaries.get(handler);
    }

    private List<IngredientAvailability.IngredientCount> updateSummary(GuiHandler<CCCache> handler, Player player, CustomRecipe<?> recipe) {
        var config = customCrafting.getConfigHandler().getConfig();
        if (!config.isRecipeBookMissingIngredientsEnabled() || !player.hasPermission("customcrafting.recipebook.missing_ingredients")) {
            summaries.remove(handler);
            return null;
        }
        CacheEliteCraftingTable table = handler.getCustomCache().getRecipeBookCache().getEliteCraftingTable();
        ItemStack[] storage = player.getInventory().getStorageContents();
        if (table != null && table.getContents() != null) {
            ItemStack[] restored = IngredientAvailability.restore(storage, table.getContents(), player.getInventory().getMaxStackSize());
            if (restored != null) storage = restored;
        }
        List<IngredientAvailability.IngredientCount> summary = new IngredientAvailability(player, recipe, config.isRecipeBookAutofillProtectSpecialItems())
                .ingredientCounts(recipe, storage);
        summaries.put(handler, summary);
        return summary;
    }

    MenuRecipeOverview(ClusterRecipeBook cluster, CustomCrafting customCrafting) {
        super(cluster, ClusterRecipeBook.RECIPE_OVERVIEW.getKey(), 54, customCrafting);
        this.cluster = cluster;
        this.ingredientTask = Bukkit.getScheduler().runTaskTimer(customCrafting, () -> {
            for (int i = 0; i < 37; i++) {
                Button<CCCache> btn = cluster.getButton(ButtonContainerIngredient.key(i));
                if (btn instanceof ButtonContainerIngredient ingredient) {
                    ingredient.getTasks().removeIf(Supplier::get);
                }
            }
        }, 1, Math.max(1, customCrafting.getConfigHandler().getRecipeBookConfig().getVariationCycle().getPeriodIngredient()));
    }

    public void reset() {
        this.ingredientTask.cancel();
    }

    @Override
    public Component onUpdateTitle(Player player, @Nullable GUIInventory<CCCache> inventory, GuiHandler<CCCache> guiHandler) {
        RecipeBookCache book = guiHandler.getCustomCache().getRecipeBookCache();
        List<CustomRecipe<?>> recipes = book.getVisibleDetails(player);
        CustomRecipe<?> recipe = recipes.isEmpty() ? null : recipes.get(book.getVisibleDetailPage(recipes));
        String configured = recipe == null ? null
                : customCrafting.getConfigHandler().getConfig().getRecipeBookTypeName(recipe.getRecipeType());
        Component title = recipeTitle(wolfyUtilities.getLanguageAPI(), getChat().getMiniMessage(),
                TagResolverUtil.papi(player), configured);
        CacheEliteCraftingTable table = book.getEliteCraftingTable();
        return table == null ? title : ClusterRecipeBook.eliteDetailTitle(customCrafting, table, title);
    }

    static Component recipeTitle(LanguageAPI language, MiniMessage miniMessage, TagResolver papi, @Nullable String configured) {
        TagResolver lang = TagResolver.resolver("translate", (args, context) -> {
            String key = args.popOr("The <translate> tag requires a language key.").value();
            return Tag.selfClosingInserting(translatedTitle(language, key, papi));
        });
        Component type = configured == null ? Component.empty() : miniMessage.deserialize(configured, papi, lang);
        if (ClusterRecipeBook.isBlankTitle(type)) {
            type = translatedTitle(language, "recipe_book.category.main.name", papi);
        }
        if (ClusterRecipeBook.isBlankTitle(type)) {
            type = translatedTitle(language, "inventories.recipe_book.main_menu.gui_name", papi);
        }
        Component title = translatedTitle(language, "inventories.recipe_book.recipe_book.gui_name",
                TagResolver.resolver(Placeholder.component("recipe_type_title", type), papi));
        return ClusterRecipeBook.isBlankTitle(title) ? type : title;
    }

    private static Component translatedTitle(LanguageAPI language, String key, TagResolver resolver) {
        Component text = language.getComponent(key, resolver);
        if (!ClusterRecipeBook.isBlankTitle(text)) return text;
        Language fallback = language.getFallbackLanguage();
        return fallback == null ? Component.empty() : fallback.getNode(key).getComponent(resolver);
    }

    @Override
    public void onInit() {
        getButtonBuilder().action(NEXT_RECIPE).state(state -> state.icon(BookControl.NEXT.icon(customCrafting, PlayerHeadUtils.getViaURL("c86185b1d519ade585f184c34f3f3e20bb641deb879e81378e4eaf209287"))).action((cache, guiHandler, player, guiInventory, i, inventoryInteractEvent) -> {
            var book = cache.getRecipeBookCache();
            List<CustomRecipe<?>> recipes = book.getVisibleDetails(player);
            int nextPage = book.getVisibleDetailPage(recipes) + 1;
            if (nextPage < recipes.size()) {
                ButtonContainerIngredient.resetButtons(guiHandler);
                book.selectDetail(recipes, nextPage);
                book.setPrepareRecipe(true);
                updateTitle(guiHandler, player, guiInventory);
            }
            return true;
        }).render((cache, guiHandler, player, guiInventory, itemStack, i) -> {
            var book = guiHandler.getCustomCache().getRecipeBookCache();
            return CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("page", String.valueOf(book.getSubFolderPage() + 1)), Placeholder.unparsed("max_pages", String.valueOf(book.getVisibleDetails(player).size())));
        })).register();
        getButtonBuilder().action(PREVIOUS_RECIPE).state(state -> state.icon(BookControl.PREVIOUS.icon(customCrafting, PlayerHeadUtils.getViaURL("ad73cf66d31b83cd8b8644c15958c1b73c8d97323b801170c1d8864bb6a846d"))).action((cache, guiHandler, player, guiInventory, i, inventoryInteractEvent) -> {
            var book = cache.getRecipeBookCache();
            List<CustomRecipe<?>> recipes = book.getVisibleDetails(player);
            int previousPage = book.getVisibleDetailPage(recipes) - 1;
            if (previousPage >= 0) {
                ButtonContainerIngredient.resetButtons(guiHandler);
                book.selectDetail(recipes, previousPage);
                book.setPrepareRecipe(true);
                updateTitle(guiHandler, player, guiInventory);
            }
            return true;
        }).render((cache, guiHandler, player, guiInventory, itemStack, i) -> {
            var book = guiHandler.getCustomCache().getRecipeBookCache();
            return CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("page", String.valueOf(book.getSubFolderPage() + 1)), Placeholder.unparsed("max_pages", String.valueOf(book.getVisibleDetails(player).size())));
        })).register();
    }

    void updateTitle(GuiHandler<CCCache> guiHandler, Player player, GUIInventory<CCCache> inventory) {
        try {
            // TODO: Check why the setTitle method is deprecated. Are there alternatives?
            player.getOpenInventory().setTitle(BukkitComponentSerializer.legacy().serialize(onUpdateTitle(player, inventory, guiHandler)));
        } catch (IllegalArgumentException exception) {
            // EMPTY! This shouldn't happen, just make sure to catch it.
        }
    }

    @Override
    public void onUpdateAsync(GuiUpdate<CCCache> event) {
        GuiHandler<CCCache> handler = event.getGuiHandler();
        if (!handler.isWindowOpen() || handler.getWindow() != this || handler.getCustomCache().getRecipeBookCache().isReplacedScreen(event.inventory())) return;
        handler.getCustomCache().getButtons(this).clear();
        super.onUpdateAsync(event);
        Player player = event.getPlayer();
        RecipeBookCache book = event.getGuiHandler().getCustomCache().getRecipeBookCache();
        if (!customCrafting.getConfigHandler().getConfig().isGUIDrawBackground()) {
            for (int slot = 0; slot < getSize(); slot++) {
                event.setButton(slot, ClusterMain.EMPTY);
            }
        }
        List<CustomRecipe<?>> recipes = book.getVisibleDetails(player);
        if (recipes.isEmpty()) {
            summaries.remove(handler);
            ButtonContainerIngredient.resetButtons(event.getGuiHandler());
            book.setPrepareRecipe(true);
            event.setButton(22, ClusterRecipeBook.NO_RESULTS);
            event.setButton(45, ClusterRecipeBook.BACK_TO_LIST);
            event.setButton(46, ClusterRecipeBook.HOME);
            return;
        }
        int page = book.getVisibleDetailPage(recipes);
        book.selectDetail(recipes, page);
        CustomRecipe<?> recipe = recipes.get(page);
        if (book.getPreparedRecipe() != recipe) ButtonContainerIngredient.resetButtons(event.getGuiHandler());
        book.prepareVisibleRecipe(event.getGuiHandler(), recipe);
        if (customCrafting.getConfigHandler().getConfig().isGUIDrawBackground()) {
            CCPlayerData playerStore = PlayerUtil.getStore(player);
            NamespacedKey light = playerStore.getLightBackground();
            for (int slot = 1; slot < 9; slot++) event.setButton(slot, light);
            for (int slot = 36; slot < 45; slot++) event.setButton(slot, light);
        }
        recipe.renderMenu(this, event);
        cluster.favoriteControl(event, recipe);
        cluster.ingredientControls(event, updateSummary(handler, player, recipe) != null);
        RecipeDetailControls controls = recipe instanceof CustomRecipeCauldron ? RecipeDetailControls.CAULDRON
                : RecipeType.Container.ELITE_CRAFTING.isInstance(recipe) ? RecipeDetailControls.ELITE : RecipeDetailControls.STANDARD;
        event.setButton(controls.back(), ClusterRecipeBook.BACK_TO_LIST);
        event.setButton(controls.home(), ClusterRecipeBook.HOME);
        if (book.getSubFolderPage() > 0) event.setButton(controls.previous(), PREVIOUS_RECIPE);
        if (book.getSubFolderPage() + 1 < recipes.size()) event.setButton(controls.next(), NEXT_RECIPE);
    }

    @Override
    protected boolean interceptInteraction(GuiHandler<CCCache> handler, GUIInventory<CCCache> inventory, InventoryInteractEvent event) {
        return ClusterRecipeBook.interceptMiddleClick(customCrafting, handler, inventory, event);
    }

    @Override
    public boolean onClose(GuiHandler<CCCache> guiHandler, GUIInventory<CCCache> guiInventory, InventoryView transaction) {
        ClusterRecipeBook.closeBook(customCrafting, guiHandler, transaction.getTopInventory());
        return super.onClose(guiHandler, guiInventory, transaction);
    }
}
