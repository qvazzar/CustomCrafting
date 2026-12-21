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

package me.wolfyscript.customcrafting.commands.recipes;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.commands.AbstractSubCommand;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.gui.recipebook.ButtonContainerIngredient;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeView;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.registry.RegistryRecipes;
import me.wolfyscript.customcrafting.utils.ChatUtils;
import me.wolfyscript.customcrafting.utils.NamespacedKeyUtils;
import me.wolfyscript.customcrafting.utils.PlayerUtil;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import me.wolfyscript.utilities.api.chat.Chat;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class RecipeLookupCommand extends AbstractSubCommand {

    private static final String PERMISSION = "customcrafting.cmd.recipes_lookup";
    private final RegistryRecipes registryRecipes;

    public RecipeLookupCommand(CustomCrafting customCrafting) {
        super("lookup", new ArrayList<>(), customCrafting);
        this.registryRecipes = customCrafting.getRegistries().getRecipes();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull String var3, @NotNull String[] args) {
        if (!(sender instanceof Player player) || !ChatUtils.checkPerm(player, PERMISSION)) {
            return true;
        }
        Chat chat = api.getChat();
        if (args.length == 0) {
            chat.sendMessage(player, chat.translated("commands.recipes.lookup.invalid_usage"));
            return true;
        }
        CustomRecipe<?> recipe = recipe(args[0]);
        GuiHandler<CCCache> handler = api.getInventoryAPI(CCCache.class).getGuiHandler(player);
        CacheEliteCraftingTable table = PlayerUtil.getRecipeBookContext(handler);
        if (!customCrafting.getRecipeBookIndex().visible(player, recipe, table)) {
            chat.sendMessage(player, chat.translated("commands.recipes.invalid_recipe", Placeholder.unparsed("recipe", args[0])));
            return true;
        }
        Bukkit.getScheduler().runTask(customCrafting, () -> openRecipe(player, handler, recipe));
        return true;
    }

    private CustomRecipe<?> recipe(String input) {
        try {
            return registryRecipes.get(NamespacedKey.of(input));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void openRecipe(Player player, GuiHandler<CCCache> handler, CustomRecipe<?> recipe) {
        if (!player.isOnline()) {
            return;
        }
        CacheEliteCraftingTable table = PlayerUtil.getRecipeBookContext(handler);
        if (!customCrafting.getRecipeBookIndex().visible(player, recipe, table)) {
            return;
        }
        if (table != null) {
            PlayerUtil.openRecipeBook(player, recipe);
            return;
        }
        handler.getCustomCache().getCacheRecipeView().setRecipe(recipe);
        ButtonContainerIngredient.resetButtons(handler, ClusterRecipeView.KEY);
        recipe.prepareMenu(handler, handler.getInvAPI().getGuiCluster(ClusterRecipeView.KEY));
        handler.openWindow(ClusterRecipeView.RECIPE_SINGLE);
    }

    @Nullable
    @Override
    protected List<String> onTabComplete(@NotNull CommandSender sender, @NotNull String var3, @NotNull String[] args) {
        if (sender instanceof Player player && player.hasPermission(PERMISSION) && args.length == 1) {
            GuiHandler<CCCache> guiHandler = api.getInventoryAPI(CCCache.class).getGuiHandler(player);
            CacheEliteCraftingTable table = PlayerUtil.getRecipeBookContext(guiHandler);
            List<NamespacedKey> keys = registryRecipes.getAvailable().stream()
                    .filter(recipe -> customCrafting.getRecipeBookIndex().visible(player, recipe, table))
                    .map(CustomRecipe::getNamespacedKey)
                    .toList();
            return NamespacedKeyUtils.getPartialMatches(args[0], keys).stream().map(NamespacedKey::toString).toList();
        }
        return List.of();
    }
}
