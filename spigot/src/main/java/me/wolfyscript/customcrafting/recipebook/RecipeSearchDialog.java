package me.wolfyscript.customcrafting.recipebook;

import com.wolfyscript.utilities.bukkit.gui.GUIInventoryHolder;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.recipebook.Category;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.gui.elite_crafting.EliteCraftingCluster;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeBook;
import me.wolfyscript.customcrafting.gui.recipebook.ClusterRecipeView;
import me.wolfyscript.lib.net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiWindow;
import me.wolfyscript.utilities.api.inventory.gui.InventoryAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.serializer.json.JSONComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Opens localized recipe book dialogs with single-use responses tied to the originating screen.
 *
 * @since 4.19.1.4-ELY
 */
public final class RecipeSearchDialog implements Listener {

    public static final String PERMISSION = "customcrafting.recipebook.search";
    private static final String LANGUAGE = "recipe_book.";
    private static final String RESULT = "result";
    private static final String INGREDIENTS = "ingredients";
    private static final String CATEGORY = "category";
    static final int INPUT_WIDTH = 300;

    private final CustomCrafting plugin;
    private final RecipeSearchSessions<Session> sessions = new RecipeSearchSessions<>();

    public RecipeSearchDialog(CustomCrafting plugin) {
        this.plugin = plugin;
    }

    /**
     * Opens a blank form, scoped to the current category when supplied.
     */
    public void open(Player player, @Nullable Category category, Consumer<RecipeQuery> submit, Runnable cancel) {
        if (!canSearch(player)) {
            return;
        }

        int maxLength = plugin.getConfigHandler().getConfig().getRecipeBookMaxQueryLength();
        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(input(RESULT, maxLength));
        inputs.add(input(INGREDIENTS, maxLength));
        if (category == null) {
            inputs.add(input(CATEGORY, maxLength));
        }

        open(player, "search_dialog", inputs, this::canSearch, response -> {
            int limit = plugin.getConfigHandler().getConfig().getRecipeBookMaxQueryLength();
            submit.accept(new RecipeQuery(text(response, RESULT, limit), text(response, INGREDIENTS, limit),
                    category == null ? text(response, CATEGORY, limit) : ""));
        }, cancel);
    }

    /**
     * Asks for confirmation before removing the player's history.
     *
     * @since 4.19.1.4-ELY
     */
    public void confirmClearHistory(Player player, Runnable confirm) {
        open(player, "clear_history_dialog", List.of(), candidate ->
                        plugin.getConfigHandler().getConfig().isRecipeBookHistoryEnabled()
                                && candidate.hasPermission("customcrafting.recipebook.history"),
                response -> confirm.run(), () -> {});
    }

    private void open(Player player, String dialogKey, List<DialogInput> inputs, Predicate<Player> allowed,
                      Consumer<DialogResponseView> submit, Runnable cancel) {
        if (!allowed.test(player)) return;
        Inventory source = player.getOpenInventory().getTopInventory();
        InventoryAPI<CCCache> inventoryAPI = plugin.getApi().getInventoryAPI(CCCache.class);
        if (!inventoryAPI.hasGuiHandler(player)) return;
        GuiHandler<CCCache> handler = inventoryAPI.getGuiHandler(player);
        GuiWindow<CCCache> window = handler.getWindow();
        if (!isBookScreen(source, handler) || window == null || !player.hasPermission(window.getPermission())) return;

        UUID playerId = player.getUniqueId();
        long revision = handler.getCustomCache().getRecipeBookCache().getNavigationRevision();
        UUID token = sessions.open(playerId, new Session(handler, window, source, revision, allowed, submit, cancel));
        try {
            ActionButton confirm = action(dialogKey + ".submit", callback(this, playerId, token, true));
            ActionButton dismiss = action(dialogKey + ".cancel", callback(this, playerId, token, false));
            Dialog dialog = Dialog.create(factory -> factory.empty()
                    .base(DialogBase.builder(label(dialogKey + ".title"))
                            .canCloseWithEscape(true)
                            .afterAction(DialogBase.DialogAfterAction.CLOSE)
                            .inputs(inputs)
                            .build())
                    .type(DialogType.multiAction(List.of(confirm), dismiss, 2)));
            // The client keeps the book as its previous screen while the dialog is displayed.
            player.showDialog(dialog);
        } catch (RuntimeException exception) {
            sessions.consume(playerId, token);
            throw exception;
        }
    }

    private static DialogActionCallback callback(RecipeSearchDialog dialog, UUID playerId, UUID token, boolean submit) {
        WeakReference<RecipeSearchDialog> reference = new WeakReference<>(dialog);
        return (response, audience) -> {
            RecipeSearchDialog service = reference.get();
            if (service != null && audience instanceof Player player && service.plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(service.plugin, () -> {
                    if (playerId.equals(player.getUniqueId())) {
                        service.respond(player, token, submit, response);
                    }
                });
            }
        };
    }

    /**
     * Invalidates replies and ends active recipe book and Elite workbench sessions.
     */
    public void endSessions() {
        InventoryAPI<CCCache> inventoryAPI = plugin.getApi().getInventoryAPI(CCCache.class);
        for (Player player : Bukkit.getOnlinePlayers()) {
            Session dialog = sessions.invalidate(player.getUniqueId());
            if (dialog != null) {
                player.closeDialog();
            }
            if (!inventoryAPI.hasGuiHandler(player)) {
                continue;
            }

            GuiHandler<CCCache> handler = inventoryAPI.getGuiHandler(player);
            Inventory top = player.getOpenInventory().getTopInventory();
            CCCache cache = handler.getCustomCache();
            CacheEliteCraftingTable elite = cache.getEliteWorkbench();
            boolean eliteScreen = elite != null && elite.getSession().owns(top);
            EliteCraftingCluster.finish(cache, player);
            if (eliteScreen || isBookScreen(top, handler)) {
                handler.close();
            }
            ClusterRecipeBook.resetSession(handler);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    private void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player) {
            invalidate(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    private void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        Session session = sessions.get(player.getUniqueId());
        if (session != null && session.source().equals(event.getInventory())) {
            invalidate(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    private void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        invalidate(player);
        InventoryAPI<CCCache> inventoryAPI = plugin.getApi().getInventoryAPI(CCCache.class);
        if (inventoryAPI.hasGuiHandler(player)) {
            GuiHandler<CCCache> handler = inventoryAPI.getGuiHandler(player);
            EliteCraftingCluster.finish(handler.getCustomCache(), player);
            ClusterRecipeBook.resetSession(handler);
        }
    }

    private void invalidate(Player player) {
        if (sessions.invalidate(player.getUniqueId()) != null && player.isOnline()) {
            player.closeDialog();
        }
    }

    private void respond(Player player, UUID token, boolean submit, @Nullable DialogResponseView response) {
        Session session = sessions.consume(player.getUniqueId(), token);
        if (session == null || !player.isOnline() || !session.allowed().test(player)) {
            return;
        }

        InventoryAPI<CCCache> inventoryAPI = plugin.getApi().getInventoryAPI(CCCache.class);
        if (!inventoryAPI.hasGuiHandler(player) || inventoryAPI.getGuiHandler(player) != session.handler()
                || session.handler().getWindow() != session.window() || !player.hasPermission(session.window().getPermission())
                || !session.source().equals(player.getOpenInventory().getTopInventory())
                || session.handler().getCustomCache().getRecipeBookCache().getNavigationRevision() != session.revision()) {
            return;
        }

        if (submit) {
            session.submit().accept(response);
        } else {
            session.cancel().run();
        }
    }

    private boolean canSearch(Player player) {
        return plugin.getConfigHandler().getConfig().isRecipeBookSearchEnabled() && player.hasPermission(PERMISSION);
    }

    private static boolean isBookScreen(Inventory inventory, GuiHandler<CCCache> handler) {
        if (!(inventory.getHolder() instanceof GUIInventoryHolder<?> holder) || holder.guiHandler() != handler) {
            return false;
        }
        String id = holder.window().getCluster().getId();
        return ClusterRecipeBook.KEY.equals(id) || ClusterRecipeView.KEY.equals(id);
    }

    private DialogInput input(String key, int maxLength) {
        return textInput(key, label("search_dialog." + key), maxLength);
    }

    static DialogInput textInput(String key, Component label, int maxLength) {
        return DialogInput.text(key, label).width(INPUT_WIDTH).initial("").maxLength(maxLength).build();
    }

    private ActionButton action(String key, DialogActionCallback callback) {
        return ActionButton.builder(label(key))
                .action(DialogAction.customClick(callback, ClickCallback.Options.builder().build()))
                .build();
    }

    private Component label(String key) {
        return JSONComponentSerializer.json().deserialize(
                GsonComponentSerializer.gson().serialize(plugin.getApi().getLanguageAPI().getComponent(LANGUAGE + key)));
    }

    private static String text(@Nullable DialogResponseView response, String key, int limit) {
        String value = response == null ? null : response.getText(key);
        if (value == null) {
            return "";
        }
        return value.substring(0, Math.min(value.length(), limit)).strip();
    }

    private record Session(GuiHandler<CCCache> handler, GuiWindow<CCCache> window, Inventory source, long revision,
                           Predicate<Player> allowed, Consumer<DialogResponseView> submit, Runnable cancel) {
    }
}
