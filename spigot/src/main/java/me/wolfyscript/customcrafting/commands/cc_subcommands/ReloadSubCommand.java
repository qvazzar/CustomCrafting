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

package me.wolfyscript.customcrafting.commands.cc_subcommands;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.commands.AbstractSubCommand;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeBook;
import me.wolfyscript.customcrafting.gui.recipebook.MenuCategoryOverview;
import me.wolfyscript.customcrafting.gui.recipebook.MenuRecipeOverview;
import me.wolfyscript.customcrafting.handlers.DataHandler;
import me.wolfyscript.customcrafting.registry.BukkitRecipeSynchronizer;
import me.wolfyscript.customcrafting.registry.RegistryRecipes;
import me.wolfyscript.customcrafting.utils.ChatUtils;
import me.wolfyscript.lib.net.kyori.adventure.text.Component;
import me.wolfyscript.lib.net.kyori.adventure.text.TextComponent;
import me.wolfyscript.lib.net.kyori.adventure.text.format.NamedTextColor;
import me.wolfyscript.utilities.api.WolfyUtilities;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

public class ReloadSubCommand extends AbstractSubCommand {

    private final AtomicBoolean reloading = new AtomicBoolean(false);

    public ReloadSubCommand(CustomCrafting customCrafting) {
        super("reload", new ArrayList<>(), customCrafting);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull String var3, @NotNull String[] var4) {
        if (sender instanceof Player p && !ChatUtils.checkPerm(p, "customcrafting.cmd.reload")) {
            return true;
        }
        if (!reloading.compareAndSet(false, true)) {
            sendMessage(sender, Component.text("Reload already in progress!", NamedTextColor.RED));
            return true;
        }

        WolfyUtilities api = customCrafting.getApi();
        var configHandler = customCrafting.getConfigHandler();

        customCrafting.getRecipeSearchDialog().endSessions();

        CompletableFuture<Boolean> chain = CompletableFuture.runAsync(() -> {
            // Phase 1: Languages + Config (I/O, async-safe)
            sendMessage(sender, "Unloading Languages...");
            api.getLanguageAPI().unregisterLanguages();

            sendMessage(sender, "Reloading Config...");
            configHandler.load();
        }).thenApplyAsync(v -> {
            // Phase 2: Data loading (I/O heavy) — awaitTermination blocks THIS async thread.
            // The recipes are collected in the staging collection and only applied in the next phase.
            sendMessage(sender, "Loading Recipe & Items...");
            return customCrafting.getDataHandler().load();
        }).thenCompose(successful -> {
            if (!successful) {
                // The staging may be incomplete, so the live registries are left untouched.
                customCrafting.getLogger().warning("Reload aborted: data loading did not complete successfully.");
                return CompletableFuture.completedFuture(false);
            }
            return completeOnMainThread(() -> {
                // Phase 3: Apply the loaded data (main thread) and reset the GUIs
                sendMessage(sender, "Syncing recipes to players...");
                DataHandler dataHandler = customCrafting.getDataHandler();
                customCrafting.getRecipeSearchDialog().endSessions();
                dataHandler.removeMissingLoadedItems();
                RegistryRecipes.ApplyResult result = dataHandler.applyLoadedRecipes();
                dataHandler.refreshRecipeBook();

                sendMessage(sender, "Reloading GUIs");
                var invAPI = api.getInventoryAPI(CCCache.class);
                ((MenuRecipeOverview) invAPI.getGuiWindow(ClusterRecipeBook.RECIPE_OVERVIEW)).reset();
                ((MenuCategoryOverview) invAPI.getGuiWindow(ClusterRecipeBook.CATEGORY_OVERVIEW)).reset();
                invAPI.reset();

                BukkitRecipeSynchronizer.SyncResult sync = result.sync();
                sendMessage(sender, Component.text(String.format("Recipes: %d loaded, %d removed; Bukkit: +%d -%d ~%d =%d",
                        result.loaded(), result.removed(), sync.added(), sync.removed(), sync.changed(), sync.unchanged()), NamedTextColor.GREEN));
                sendMessage(sender, "Reload done!");
            }).thenApply(v -> true);
        });

        chain.whenComplete((successful, ex) -> {
            if (ex != null) {
                customCrafting.getLogger().log(Level.SEVERE, "Reload failed: ", ex);
                sendMessage(sender, Component.text("Reload failed, nothing was changed. Check console.", NamedTextColor.RED));
            } else if (!Boolean.TRUE.equals(successful)) {
                sendMessage(sender, Component.text("Reload failed, nothing was changed. Check console.", NamedTextColor.RED));
            }
            reloading.set(false);
        });

        return true;
    }

    private void sendMessage(CommandSender sender, TextComponent message) {
        if (sender instanceof Player player) {
            customCrafting.getApi().getChat().sendMessage(player, message);
        } else {
            customCrafting.getLogger().info(message.content());
        }
    }

    private void sendMessage(CommandSender sender, String text) {
        sendMessage(sender, Component.text(text, NamedTextColor.YELLOW));
    }

    private CompletableFuture<Void> completeOnMainThread(Runnable runnable) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(customCrafting, () -> {
            try {
                runnable.run();
                future.complete(null);
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    @Override
    protected @Nullable List<String> onTabComplete(@NotNull CommandSender var1, @NotNull String var3, @NotNull String[] var4) {
        return null;
    }
}
