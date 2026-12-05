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

package me.wolfyscript.customcrafting.listeners;

import me.wolfyscript.customcrafting.CustomCrafting;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;

/**
 * Activates the Bukkit recipe synchronization once the plugins that may affect item contents finished loading.
 * <p>
 * When PlaceholderAPI is enabled, the activation is done by {@link PlaceholderAPIExpansionsListener}. This listener
 * only makes sure the recipes are registered when that event does not arrive.
 */
public class RecipeSynchronizationListener implements Listener {

    private static final int PLACEHOLDER_FALLBACK_DELAY_TICKS = 200;

    private final CustomCrafting customCrafting;

    public RecipeSynchronizationListener(CustomCrafting customCrafting) {
        this.customCrafting = customCrafting;
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        if (event.getType() != ServerLoadEvent.LoadType.STARTUP) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            activate();
            return;
        }
        // PlaceholderAPI fires ExpansionsLoadedEvent after its expansions finished loading.
        // Register the recipes anyway when that event does not arrive.
        Bukkit.getScheduler().runTaskLater(customCrafting, () -> {
            if (customCrafting.getRegistries().getRecipes().getBukkitRecipeSynchronizer().isActive()) {
                return;
            }
            customCrafting.getLogger().warning("PlaceholderAPI expansions did not finish loading in time; registering bukkit recipes now");
            activate();
        }, PLACEHOLDER_FALLBACK_DELAY_TICKS);
    }

    /**
     * Activates the recipe synchronization immediately when the plugin is enabled while the server is already running.
     * In that case neither the server load event nor the PlaceholderAPI event is fired again.
     */
    public void activateIfServerAlreadyLoaded() {
        if (!isServerAlreadyLoaded()) {
            return;
        }
        Bukkit.getScheduler().runTask(customCrafting, this::activate);
    }

    private boolean isServerAlreadyLoaded() {
        if (customCrafting.isPaper()) {
            return PaperServerState.isRunning();
        }
        // Spigot enables its plugins before the worlds are loaded, so an existing world means the server is running.
        return !Bukkit.getWorlds().isEmpty();
    }

    private void activate() {
        customCrafting.getRegistries().getRecipes().getBukkitRecipeSynchronizer().activate();
    }

    /**
     * Kept in its own class so the Paper specific API is only resolved when Paper is actually used.
     */
    private static final class PaperServerState {

        private static boolean isRunning() {
            // Paper counts the server ticks from zero at startup, so plugins enabled during startup still see tick zero.
            return Bukkit.getCurrentTick() > 0;
        }

    }

}
