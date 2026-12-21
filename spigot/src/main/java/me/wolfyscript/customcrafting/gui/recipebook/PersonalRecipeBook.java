package me.wolfyscript.customcrafting.gui.recipebook;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.MainConfig;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache.Section;
import me.wolfyscript.customcrafting.data.recipebook.RecipeBookPlayerData;
import me.wolfyscript.customcrafting.recipebook.RecipeBookIndex;
import me.wolfyscript.customcrafting.recipebook.RecipeQuery;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiWindow;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.scheduler.BukkitScheduler;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;

final class PersonalRecipeBook {

    private static final String MESSAGE = "recipe_book.personal.";
    private final CustomCrafting plugin;

    PersonalRecipeBook(CustomCrafting plugin) {
        this.plugin = plugin;
    }

    boolean canOpen(Player player, Section section) {
        MainConfig config = plugin.getConfigHandler().getConfig();
        return switch (section) {
            case FAVORITES -> config.isRecipeBookFavoritesEnabled() && player.hasPermission("customcrafting.recipebook.favorites");
            case HISTORY -> config.isRecipeBookHistoryEnabled() && player.hasPermission("customcrafting.recipebook.history");
            default -> false;
        };
    }

    List<CustomRecipe<?>> entries(RecipeBookCache book, Player player) {
        Section section = book.getSection();
        if (!canOpen(player, section)) return List.of();
        RecipeBookPlayerData data = snapshot(player);
        if (data == null) return List.of();
        List<String> keys = section == Section.FAVORITES ? data.favorites() : data.history();
        CacheEliteCraftingTable table = book.getEliteCraftingTable();
        RecipeBookIndex index = plugin.getRecipeBookIndex();
        RecipeQuery query = book.getQuery();
        if (query != null) {
            if (!ClusterRecipeBook.canSearch(plugin, player) || keys.isEmpty()) return List.of();
            Map<String, CustomRecipe<?>> matches = index.search(player, query, null, null, table).stream()
                    .collect(Collectors.toMap(recipe -> recipe.getNamespacedKey().toString(), Function.identity()));
            return keys.stream().map(matches::get).filter(Objects::nonNull).toList();
        }
        return keys.stream()
                .map(NamespacedKey::of)
                .filter(Objects::nonNull)
                .<CustomRecipe<?>>map(key -> plugin.getRegistries().getRecipes().get(key))
                .filter(recipe -> index.visible(player, recipe, table))
                .toList();
    }

    boolean isFavorite(Player player, CustomRecipe<?> recipe) {
        RecipeBookPlayerData data = snapshot(player);
        return data != null && data.favorites().contains(recipe.getNamespacedKey().toString());
    }

    void open(GuiHandler<CCCache> handler, Player player, Section section) {
        if (!canOpen(player, section) || !requireSnapshot(player)) return;
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        if (book.getSection() == section && book.getQuery() == null) return;
        book.openPersonal(section);
        ClusterRecipeBook.openCurrent(handler);
    }

    void toggleFavorite(GuiHandler<CCCache> handler, Player player, Inventory source, CustomRecipe<?> recipe,
                        boolean removeOnly) {
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        RecipeBookIndex index = plugin.getRecipeBookIndex();
        if (!canOpen(player, Section.FAVORITES) || !index.visible(player, recipe, book.getEliteCraftingTable())
                || !requireSnapshot(player)) return;
        // An empty set allows the existing atomic toggle to remove a key without adding it back.
        // Count all available favorites, independently of the current search or workbench.
        Set<String> visibleKeys = removeOnly ? Set.of() : plugin.getRegistries().getRecipes().getAvailable().stream()
                .filter(candidate -> index.visible(player, candidate, null))
                .map(candidate -> candidate.getNamespacedKey().toString())
                .collect(Collectors.toSet());
        int limit = plugin.getConfigHandler().getConfig().getRecipeBookFavoritesLimit();
        complete(handler, player, source, Section.FAVORITES, plugin.getRecipeBookData()
                .toggleFavorite(player.getUniqueId(), recipe.getNamespacedKey().toString(), visibleKeys, limit),
                change -> switch (change) {
                    case ADDED -> "favorite_added";
                    case REMOVED -> "favorite_removed";
                    case LIMIT_REACHED -> "favorite_limit";
                    case NOT_VISIBLE -> removeOnly ? null : "unavailable";
                });
    }

    void confirmClearHistory(GuiHandler<CCCache> handler, Player player, Inventory source) {
        if (!canOpen(player, Section.HISTORY) || !requireSnapshot(player)) return;
        plugin.getRecipeSearchDialog().confirmClearHistory(player, () -> {
            if (requireSnapshot(player)) {
                complete(handler, player, source, Section.HISTORY,
                        plugin.getRecipeBookData().clearHistory(player.getUniqueId()), ignored -> "history_cleared");
            }
        });
    }

    private <T> void complete(GuiHandler<CCCache> handler, Player player, Inventory source, Section section,
                              CompletableFuture<T> operation, Function<T, String> successMessage) {
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        GuiWindow<CCCache> window = handler.getWindow();
        long revision = book.getNavigationRevision();
        BukkitScheduler scheduler = Bukkit.getScheduler();
        operation.whenComplete((result, failure) -> {
            try {
                scheduler.runTask(plugin, () -> {
                    if (window == null || handler.getPlayer() != player || !player.isOnline() || handler.getWindow() != window
                            || !player.hasPermission(window.getPermission()) || !canOpen(player, section)
                            || book.getNavigationRevision() != revision || book.isReplacedScreen(source)
                            || !source.equals(player.getOpenInventory().getTopInventory())) return;
                    String key = failure == null ? successMessage.apply(result) : "unavailable";
                    if (key != null) {
                        message(player, key);
                        ClusterRecipeBook.openCurrent(handler);
                    }
                });
            } catch (IllegalPluginAccessException ignored) {
                // The data service can finish queued writes after the plugin has been disabled.
            }
        });
    }

    private RecipeBookPlayerData snapshot(Player player) {
        return plugin.getRecipeBookData().snapshot(player.getUniqueId()).orElse(null);
    }

    private boolean requireSnapshot(Player player) {
        if (snapshot(player) != null) return true;
        message(player, "unavailable");
        return false;
    }

    private void message(Player player, String key) {
        plugin.getApi().getChat().sendMessage(player, plugin.getApi().getChat().translated(MESSAGE + key));
    }
}
