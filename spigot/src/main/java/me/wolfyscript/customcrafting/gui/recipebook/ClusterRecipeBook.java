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

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.recipebook.Category;
import me.wolfyscript.customcrafting.configs.recipebook.RecipeBookConfig;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache.Section;
import me.wolfyscript.customcrafting.gui.CCCluster;
import me.wolfyscript.customcrafting.gui.elite_crafting.EliteCraftingCluster;
import me.wolfyscript.customcrafting.gui.elite_crafting.EliteAutofill;
import me.wolfyscript.customcrafting.recipebook.IngredientAvailability;
import me.wolfyscript.customcrafting.recipes.*;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.conditions.PermissionCondition;
import me.wolfyscript.customcrafting.recipes.conditions.WeatherCondition;
import me.wolfyscript.customcrafting.recipes.conditions.WorldTimeCondition;
import me.wolfyscript.lib.net.kyori.adventure.text.Component;
import me.wolfyscript.lib.net.kyori.adventure.text.TextComponent;
import me.wolfyscript.lib.net.kyori.adventure.text.TranslatableComponent;
import me.wolfyscript.lib.net.kyori.adventure.text.format.Style;
import me.wolfyscript.lib.net.kyori.adventure.text.format.TextDecoration;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import me.wolfyscript.lib.net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiUpdate;
import me.wolfyscript.utilities.api.inventory.gui.InventoryAPI;
import me.wolfyscript.utilities.api.inventory.gui.button.CallbackButtonRender;
import me.wolfyscript.utilities.api.language.LanguageAPI;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import me.wolfyscript.utilities.util.NamespacedKey;
import me.wolfyscript.utilities.util.inventory.PlayerHeadUtils;
import net.kyori.adventure.text.serializer.json.JSONComponentSerializer;
import org.apache.commons.lang3.StringUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class ClusterRecipeBook extends CCCluster {

    public static final String KEY = "recipe_book";
    static final int CARDS_PER_PAGE = 45;
    static final int INVENTORY_SIZE = 54;
    static final Material CLEAR_HISTORY_ICON = Material.LAVA_BUCKET;

    public static final NamespacedKey MAIN_MENU = new NamespacedKey(KEY, "main_menu");
    public static final NamespacedKey RECIPE_OVERVIEW = new NamespacedKey(KEY, "recipe_book");
    public static final NamespacedKey CATEGORY_OVERVIEW = new NamespacedKey(KEY, "category_overview");

    static final NamespacedKey HOME = new NamespacedKey(KEY, "home");
    static final NamespacedKey SEARCH = new NamespacedKey(KEY, "search");
    private static final NamespacedKey FAVORITES = new NamespacedKey(KEY, "favorites");
    private static final NamespacedKey HISTORY = new NamespacedKey(KEY, "history");
    private static final NamespacedKey CLEAR_HISTORY = new NamespacedKey(KEY, "clear_history");
    private static final NamespacedKey ADD_FAVORITE = new NamespacedKey(KEY, "add_favorite");
    private static final NamespacedKey REMOVE_FAVORITE = new NamespacedKey(KEY, "remove_favorite");
    private static final NamespacedKey AVAILABILITY = new NamespacedKey(KEY, "availability");
    private static final NamespacedKey AUTOFILL = new NamespacedKey(KEY, "autofill");
    static final NamespacedKey NO_RESULTS = new NamespacedKey(KEY, "no_results");

    public static final NamespacedKey BACK_TO_LIST = new NamespacedKey(KEY, "back_to_list");
    public static final NamespacedKey NEXT_PAGE = new NamespacedKey(KEY, "next_page");
    public static final NamespacedKey PREVIOUS_PAGE = new NamespacedKey(KEY, "previous_page");
    public static final NamespacedKey ITEM_CATEGORY = new NamespacedKey(KEY, "item_category");
    public static final NamespacedKey PERMISSION = new NamespacedKey(KEY, "permission");

    public static final NamespacedKey COOKING_ICON = new NamespacedKey(ClusterRecipeBook.KEY, "cooking.icon");
    public static final NamespacedKey STONECUTTER = new NamespacedKey(ClusterRecipeBook.KEY, "stonecutter");
    public static final NamespacedKey FURNACE = new NamespacedKey(ClusterRecipeBook.KEY, "furnace");
    public static final NamespacedKey BLAST_FURNACE = new NamespacedKey(ClusterRecipeBook.KEY, "blast_furnace");
    public static final NamespacedKey CAMPFIRE = new NamespacedKey(ClusterRecipeBook.KEY, "campfire");
    public static final NamespacedKey GRINDSTONE = new NamespacedKey(ClusterRecipeBook.KEY, "grindstone");
    public static final NamespacedKey SMOKER = new NamespacedKey(ClusterRecipeBook.KEY, "smoker");
    public static final NamespacedKey SMITHING = new NamespacedKey(ClusterRecipeBook.KEY, "smithing");

    public static final NamespacedKey CAULDRON_CAMPFIRE = new NamespacedKey(KEY, "cauldron.campfire");
    public static final NamespacedKey CAULDRON_SOUL_CAMPFIRE = new NamespacedKey(KEY, "cauldron.soul_campfire");
    public static final NamespacedKey CAULDRON_SIGNAL_FIRE = new NamespacedKey(KEY, "cauldron.signal_fire");

    public static final NamespacedKey CAULDRON_COOK_WATER = new NamespacedKey(KEY, "cauldron.can_cook_in_water");
    public static final NamespacedKey CAULDRON_COOK_LAVA = new NamespacedKey(KEY, "cauldron.can_cook_in_lava");
    public static final NamespacedKey CAULDRON_EMPTY = new NamespacedKey(KEY, "cauldron.empty_cauldron");

    public ClusterRecipeBook(InventoryAPI<CCCache> inventoryAPI, CustomCrafting customCrafting) {
        super(inventoryAPI, KEY, customCrafting);
        this.personal = new PersonalRecipeBook(customCrafting);
        this.autofill = new EliteAutofill(customCrafting);
    }

    static boolean interceptMiddleClick(CustomCrafting plugin, GuiHandler<CCCache> handler,
                                        GUIInventory<CCCache> inventory, InventoryInteractEvent event) {
        if (!(event instanceof InventoryClickEvent click) || click.getClick() != ClickType.MIDDLE) {
            return false;
        }
        event.setCancelled(true);
        Inventory screen = inventory.inventory();
        afterClick(plugin, handler, screen, () -> leaveBook(plugin, handler, screen));
        return true;
    }

    private static void leaveBook(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory screen) {
        CCCache cache = handler.getCustomCache();
        RecipeBookCache book = cache.getRecipeBookCache();
        CacheEliteCraftingTable table = book.getEliteCraftingTable();
        if (table != null && cache.getEliteWorkbench() == table && table.getSession().owns(screen)) {
            if (!EliteCraftingCluster.canReturn(plugin, handler, table)) {
                EliteAutofill.message(handler.getPlayer(), plugin, "workbench");
                EliteCraftingCluster.finishBook(handler, screen);
                handler.close();
                return;
            }
            book.home(null);
            book.replaceScreen(screen);
            resetButtons(handler);
            EliteCraftingCluster.openGrid(handler, table);
        } else {
            handler.close();
        }
    }

    static void closeBook(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory screen) {
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        if (book.isReplacedScreen(screen)) {
            CacheEliteCraftingTable table = book.getEliteCraftingTable();
            if (table == null || !table.getSession().hasPendingAutofill() || !table.getSession().owns(screen)) return;
        }
        boolean keepLastOpen = !book.hasEliteCraftingTable()
                && plugin.getConfigHandler().getConfig().isRecipeBookKeepLastOpen();
        EliteCraftingCluster.finishBook(handler, screen);
        book.close(screen, keepLastOpen);
        resetButtons(handler);
    }

    private static void resetButtons(GuiHandler<CCCache> handler) {
        ButtonContainerIngredient.resetButtons(handler);
        ButtonContainerRecipeBook.resetButtons(handler);
    }

    /** @since 4.19.1.4-ELY */
    public static void resetSession(GuiHandler<CCCache> handler) {
        handler.getCustomCache().getRecipeBookCache().setEliteCraftingTable(null);
        handler.getCustomCache().getRecipeBookCache().resetIndexedData();
        resetButtons(handler);
    }

    /** @since 4.19.1.4-ELY */
    public static void openCurrent(GuiHandler<CCCache> handler) {
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        Player player = handler.getPlayer();
        if (player == null) return;
        book.replaceScreen(player.getOpenInventory().getTopInventory());
        resetButtons(handler);
        book.setPrepareRecipe(true);
        List<?> history = handler.getHistory(handler.getInvAPI().getGuiCluster(KEY));
        history.clear();
        handler.openWindow(switch (book.getSection()) {
            case MAIN -> MAIN_MENU;
            case RECIPE -> RECIPE_OVERVIEW;
            default -> CATEGORY_OVERVIEW;
        });
    }

    /** @since 4.19.1.4-ELY */
    public static void openHome(CustomCrafting plugin, GuiHandler<CCCache> handler) {
        handler.getCustomCache().getRecipeBookCache().home(homeCategory(plugin));
        openCurrent(handler);
    }

    private static Category homeCategory(CustomCrafting plugin) {
        RecipeBookConfig config = plugin.getConfigHandler().getRecipeBookConfig();
        return config.getSortedCategories().size() == 1 ? config.getCategory(0) : null;
    }

    static Component eliteCatalogTitle(CustomCrafting plugin, CacheEliteCraftingTable table, TagResolver title) {
        return plugin.getApi().getLanguageAPI().getComponent("inventories.recipe_book.main_menu.elite_title", title,
                Placeholder.unparsed("size", Byte.toString(table.getCurrentGridSize())));
    }

    static Component eliteDetailTitle(CustomCrafting plugin, CacheEliteCraftingTable table, Component title) {
        Component formatted = eliteCatalogTitle(plugin, table, Placeholder.component("title", title));
        if (!isBlankTitle(formatted)) return formatted;
        byte size = table.getCurrentGridSize();
        return title.append(Component.text(" (" + size + "×" + size + ")"));
    }

    static boolean isBlankTitle(Component title) {
        return title == null || title instanceof TextComponent text && text.content().isBlank()
                && text.children().stream().allMatch(ClusterRecipeBook::isBlankTitle);
    }

    /** @since 4.19.1.4-ELY */
    public static void openItem(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory source,
                                ItemStack stack, boolean uses) {
        openItem(plugin, handler, source, stack, uses, false);
    }

    static void openIngredient(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory source,
                               ItemStack stack) {
        openItem(plugin, handler, source, stack, false, true);
    }

    private static void openItem(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory source,
                                 ItemStack stack, boolean uses, boolean openSingleRecipe) {
        if (stack == null || stack.isEmpty()) return;
        ItemStack snapshot = stack.clone();
        afterClick(plugin, handler, source, () -> {
            Player player = handler.getPlayer();
            if (uses && !canUse(plugin, player)) return;
            RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
            if (!uses && openSingleRecipe) {
                List<CustomRecipe<?>> matches = plugin.getRecipeBookIndex().lookup(player, snapshot, false, book.getEliteCraftingTable());
                if (!matches.isEmpty() && matches.stream().allMatch(recipe ->
                        matches.getFirst().getNamespacedKey().equals(recipe.getNamespacedKey()))) {
                    book.openRecipe(List.of(matches.getFirst()), 0);
                    openCurrent(handler);
                    return;
                }
            }
            book.openLookup(snapshot, uses);
            openCurrent(handler);
        });
    }

    static void openDetail(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory source,
                           List<CustomRecipe<?>> recipes, int startPage) {
        afterClick(plugin, handler, source, () -> {
            RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
            if (plugin.getRecipeBookIndex().visible(handler.getPlayer(), recipes.get(startPage), book.getEliteCraftingTable())) {
                book.openRecipe(recipes, startPage);
                openCurrent(handler);
            }
        });
    }

    static void goBack(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory screen) {
        afterClick(plugin, handler, screen, () -> {
            RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
            if (book.back()) {
                openCurrent(handler);
            } else if (book.getSection() != RecipeBookCache.Section.MAIN
                    && (book.getSection() != RecipeBookCache.Section.CATEGORY || book.getCategory() != homeCategory(plugin))) {
                openHome(plugin, handler);
            } else {
                leaveBook(plugin, handler, screen);
            }
        });
    }

    static void backClick(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory screen, ClickType click) {
        if (click == ClickType.LEFT) {
            goBack(plugin, handler, screen);
        } else if (click == ClickType.RIGHT) {
            afterClick(plugin, handler, screen, () -> leaveBook(plugin, handler, screen));
        }
    }

    static void afterClick(CustomCrafting plugin, GuiHandler<CCCache> handler, Inventory source, Runnable action) {
        RecipeBookCache book = handler.getCustomCache().getRecipeBookCache();
        long revision = book.getNavigationRevision();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = handler.getPlayer();
            if (player != null && source.equals(player.getOpenInventory().getTopInventory())
                    && book.getNavigationRevision() == revision && !book.isReplacedScreen(source)) {
                action.run();
            }
        });
    }

    static boolean canUse(CustomCrafting plugin, Player player) {
        return plugin.getConfigHandler().getConfig().isRecipeBookUsesEnabled()
                && player.hasPermission("customcrafting.recipebook.uses");
    }

    static boolean canSearch(CustomCrafting plugin, Player player) {
        return plugin.getConfigHandler().getConfig().isRecipeBookSearchEnabled()
                && player.hasPermission("customcrafting.recipebook.search");
    }

    void listControls(GuiUpdate<CCCache> update, boolean previous, boolean next, boolean filter) {
        update.setButton(layout.slot(BookControl.BACK), BACK_TO_LIST);
        update.setButton(layout.slot(BookControl.HOME), HOME);
        if (previous) update.setButton(layout.slot(BookControl.PREVIOUS), PREVIOUS_PAGE);
        if (next) update.setButton(layout.slot(BookControl.NEXT), NEXT_PAGE);
        if (filter) update.setButton(layout.slot(BookControl.FILTER), ITEM_CATEGORY);
        Player player = update.getPlayer();
        Section section = update.getGuiHandler().getCustomCache().getRecipeBookCache().getSection();
        if (personal.canOpen(player, Section.FAVORITES)) update.setButton(layout.slot(BookControl.FAVORITES), FAVORITES);
        if (personal.canOpen(player, Section.HISTORY)) {
            update.setButton(layout.slot(BookControl.HISTORY), HISTORY);
            if (section == Section.HISTORY) update.setButton(layout.slot(BookControl.CLEAR_HISTORY), CLEAR_HISTORY);
        }
        if (canSearch(customCrafting, player) && (!section.isPersonal() || personal.canOpen(player, section))) {
            update.setButton(layout.slot(BookControl.SEARCH), SEARCH);
        }
    }

    void favoriteControl(GuiUpdate<CCCache> update, CustomRecipe<?> recipe) {
        Player player = update.getPlayer();
        if (personal.canOpen(player, Section.FAVORITES)) {
            update.setButton(layout.slot(BookControl.FAVORITE_TOGGLE),
                    personal.isFavorite(player, recipe) ? REMOVE_FAVORITE : ADD_FAVORITE);
        }
    }

    void ingredientControls(GuiUpdate<CCCache> update, boolean showAvailability) {
        if (showAvailability) update.setButton(layout.slot(BookControl.AVAILABILITY), AVAILABILITY);
        RecipeBookCache book = update.getGuiHandler().getCustomCache().getRecipeBookCache();
        if (book.hasEliteCraftingTable() && autofill.canUse(update.getPlayer())) {
            update.setButton(layout.slot(BookControl.AUTOFILL), AUTOFILL);
        }
    }

    private void registerIngredientControls(ButtonBuilder<CCCache> builder) {
        ItemStack summaryIcon = BookControl.AVAILABILITY.icon(customCrafting, new ItemStack(Material.PAPER));
        builder.action(AVAILABILITY.getKey()).state(state -> state
                .icon(summaryIcon)
                .action((cache, handler, player, gui, slot, event) -> true)
                .render((cache, handler, player, gui, item, slot) -> {
                    List<IngredientAvailability.IngredientCount> counts = ((MenuRecipeOverview) gui.getWindow()).summary(handler);
                    return counts == null ? CallbackButtonRender.UpdateResult.of()
                            : CallbackButtonRender.UpdateResult.of(renderSummary(customCrafting.getApi().getLanguageAPI(), summaryIcon, counts));
                })).register();
        builder.action(AUTOFILL.getKey()).state(state -> state
                .icon(BookControl.AUTOFILL.icon(customCrafting, new ItemStack(Material.HOPPER)))
                .action((cache, handler, player, gui, slot, event) -> {
                    if (event instanceof InventoryClickEvent click
                            && (click.getClick() == ClickType.LEFT || click.getClick() == ClickType.SHIFT_LEFT)) {
                        RecipeBookCache book = cache.getRecipeBookCache();
                        CustomRecipe<?> recipe = book.getCurrentRecipe();
                        afterClick(customCrafting, handler, gui.inventory(), () -> {
                            if (book.getCurrentRecipe() == recipe) {
                                autofill.request(handler, gui.inventory(), recipe, click.getClick() == ClickType.SHIFT_LEFT);
                            }
                        });
                    }
                    return true;
                })).register();
    }

    static ItemStack renderSummary(LanguageAPI language, ItemStack icon, List<IngredientAvailability.IngredientCount> counts) {
        ItemStack stack = icon.clone();
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        meta.displayName(paperComponent(language.getComponent("inventories.recipe_book.global_items.availability.name")
                .decoration(TextDecoration.ITALIC, false)));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        boolean allAvailable = true;
        for (IngredientAvailability.IngredientCount ingredient : counts) {
            Component name = ingredient.item() == null ? language.getComponent("recipe_book.ingredients.unknown")
                    : GsonComponentSerializer.gson().deserialize(JSONComponentSerializer.json().serialize(ingredient.item().effectiveName()));
            boolean available = ingredient.missing() == 0;
            allAvailable &= available;
            String key = available ? "available_count" : "missing_count";
            lore.add(paperComponent(language.getComponent("recipe_book.ingredients." + key,
                    Placeholder.component("ingredient", stripFormatting(name)),
                    Placeholder.unparsed("amount", Integer.toString(ingredient.required())),
                    Placeholder.unparsed("missing", Integer.toString(ingredient.missing())))
                    .decoration(TextDecoration.ITALIC, false)));
        }
        if (allAvailable) {
            lore.add(paperComponent(language.getComponent("recipe_book.ingredients.all_available")
                    .decoration(TextDecoration.ITALIC, false)));
        }
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private static Component stripFormatting(Component component) {
        Component plain = component.style(Style.empty()).children(component.children().stream()
                .map(ClusterRecipeBook::stripFormatting).toList());
        if (plain instanceof TranslatableComponent translated) {
            return translated.args(translated.args().stream().map(ClusterRecipeBook::stripFormatting).toList());
        }
        return plain;
    }

    private static net.kyori.adventure.text.Component paperComponent(Component component) {
        return JSONComponentSerializer.json().deserialize(GsonComponentSerializer.gson().serialize(component));
    }

    private final EliteAutofill autofill;
    private final BookControl.Layout layout = new BookControl.Layout();
    private final PersonalRecipeBook personal;

    PersonalRecipeBook personal() {
        return personal;
    }

    @Override
    public void onInit() {
        registerGuiWindow(new MenuRecipeOverview(this, customCrafting));
        registerGuiWindow(new MenuCategoryOverview(this, customCrafting));
        registerGuiWindow(new MenuMain(this, customCrafting));
        setEntry(MAIN_MENU);
        layout.load(customCrafting.getConfigHandler().getConfig());
        var btnB = getButtonBuilder();
        registerIngredientControls(btnB);
        registerButton(new ButtonCategoryItem(customCrafting));
        btnB.action(NEXT_PAGE.getKey()).state(s -> s.icon(BookControl.NEXT.icon(customCrafting, PlayerHeadUtils.getViaURL("c86185b1d519ade585f184c34f3f3e20bb641deb879e81378e4eaf209287"))).action((cache, guiHandler, player, guiInventory, i, inventoryInteractEvent) -> {
            ButtonContainerRecipeBook.resetButtons(guiHandler);
            var book = guiHandler.getCustomCache().getRecipeBookCache();
            book.setPage(book.getPage() + 1);
            return true;
        })).register();
        btnB.action(PREVIOUS_PAGE.getKey()).state(s -> s.icon(BookControl.PREVIOUS.icon(customCrafting, PlayerHeadUtils.getViaURL("ad73cf66d31b83cd8b8644c15958c1b73c8d97323b801170c1d8864bb6a846d"))).action((cache, guiHandler, player, guiInventory, i, inventoryInteractEvent) -> {
            ButtonContainerRecipeBook.resetButtons(guiHandler);
            var book = guiHandler.getCustomCache().getRecipeBookCache();
            book.setPage(book.getPage() - 1);
            return true;
        })).register();
        btnB.action(BACK_TO_LIST.getKey()).state(s -> s.icon(BookControl.BACK.icon(customCrafting, new ItemStack(Material.BARRIER)))
                .action((cache, handler, player, gui, i, event) -> {
                    if (event instanceof InventoryClickEvent click) {
                        backClick(customCrafting, handler, gui.inventory(), click.getClick());
                    }
                    return true;
                })).register();
        btnB.action(HOME.getKey()).state(s -> s.icon(BookControl.HOME.icon(customCrafting, new ItemStack(Material.BOOK)))
                .action((cache, handler, player, gui, i, event) -> {
                    afterClick(customCrafting, handler, gui.inventory(), () -> openHome(customCrafting, handler));
                    return true;
                })).register();
        btnB.action(SEARCH.getKey()).state(s -> s.icon(BookControl.SEARCH.icon(customCrafting, new ItemStack(Material.COMPASS)))
                .action((cache, handler, player, gui, i, event) -> {
                    afterClick(customCrafting, handler, gui.inventory(), () -> {
                        RecipeBookCache book = cache.getRecipeBookCache();
                        Section section = book.getSection();
                        if (!canSearch(customCrafting, player) || (section.isPersonal() && !personal.canOpen(player, section))) return;
                        Category category = book.getCategory();
                        customCrafting.getRecipeSearchDialog().open(player, category, query -> {
                            if (canSearch(customCrafting, player) && (!section.isPersonal() || personal.canOpen(player, section))) {
                                book.openSearch(query);
                                openCurrent(handler);
                            }
                        }, () -> {
                            if (!gui.inventory().equals(player.getOpenInventory().getTopInventory())) openCurrent(handler);
                        });
                    });
                    return true;
                })).register();
        registerPersonalControls(btnB);
        btnB.dummy(NO_RESULTS.getKey()).state(s -> s.icon(Material.PAPER)).register();
        btnB.toggle(PERMISSION.getKey()).enabledState(s -> s.subKey("enabled").icon(Material.GREEN_CONCRETE).action((cache, guiHandler, player, guiInventory, i, inventoryInteractEvent) -> true)).disabledState(s -> s.subKey("disabled").icon(Material.RED_CONCRETE).action((cache, guiHandler, player, guiInventory, i, inventoryInteractEvent) -> true)).register();

        registerRecipeIcons(btnB);
        for (int i = 0; i < 37; i++) {
            registerButton(new ButtonContainerIngredient(customCrafting, i));
        }
        for (int i = 0; i < 45; i++) {
            registerButton(new ButtonContainerRecipeBook(customCrafting, personal, i));
        }
        registerConditionDisplays(btnB);
    }

    private void registerPersonalControls(ButtonBuilder<CCCache> builder) {
        registerPersonalLink(builder, FAVORITES, BookControl.FAVORITES, Material.NETHER_STAR, Section.FAVORITES);
        registerPersonalLink(builder, HISTORY, BookControl.HISTORY, Material.CLOCK, Section.HISTORY);
        builder.action(CLEAR_HISTORY.getKey()).state(state -> state
                .icon(BookControl.CLEAR_HISTORY.icon(customCrafting, new ItemStack(CLEAR_HISTORY_ICON)))
                .action((cache, handler, player, gui, slot, event) -> {
                    if (event instanceof InventoryClickEvent click && click.getClick() == ClickType.LEFT) {
                        afterClick(customCrafting, handler, gui.inventory(), () -> personal.confirmClearHistory(handler, player, gui.inventory()));
                    }
                    return true;
                })).register();
        registerFavoriteToggle(builder, ADD_FAVORITE);
        registerFavoriteToggle(builder, REMOVE_FAVORITE);
    }

    private void registerPersonalLink(ButtonBuilder<CCCache> builder, NamespacedKey key, BookControl control,
                                      Material icon, Section target) {
        builder.action(key.getKey()).state(state -> state.icon(control.icon(customCrafting, new ItemStack(icon)))
                .action((cache, handler, player, gui, slot, event) -> {
                    if (event instanceof InventoryClickEvent click && click.getClick() == ClickType.LEFT) {
                        afterClick(customCrafting, handler, gui.inventory(), () -> personal.open(handler, player, target));
                    }
                    return true;
                })).register();
    }

    private void registerFavoriteToggle(ButtonBuilder<CCCache> builder, NamespacedKey key) {
        builder.action(key.getKey()).state(state -> state
                .icon(BookControl.FAVORITE_TOGGLE.icon(customCrafting, new ItemStack(Material.NETHER_STAR)))
                .action((cache, handler, player, gui, slot, event) -> {
                    RecipeBookCache book = cache.getRecipeBookCache();
                    CustomRecipe<?> recipe = book.getCurrentRecipe();
                    if (recipe != null && event instanceof InventoryClickEvent click && click.getClick() == ClickType.LEFT) {
                        afterClick(customCrafting, handler, gui.inventory(), () -> {
                            if (book.getCurrentRecipe() == recipe) {
                                personal.toggleFavorite(handler, player, gui.inventory(), recipe, false);
                            }
                        });
                    }
                    return true;
                })).register();
    }

    private void registerRecipeIcons(ButtonBuilder<CCCache> btnB) {
        btnB.dummy("workbench.shapeless_on").state(s -> s.icon(Material.CRAFTING_TABLE)).register();
        btnB.dummy("workbench.shapeless_off").state(s -> s.icon(Material.CRAFTING_TABLE)).register();
        btnB.dummy("anvil.durability").state(s -> s.icon(Material.ANVIL).render((cache, guiHandler, player, guiInventory, itemStack, i) -> CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("var", String.valueOf(((CustomRecipeAnvil) guiHandler.getCustomCache().getRecipeBookCache().getCurrentRecipe()).getDurability()))))).register();
        btnB.dummy("anvil.result").state(s -> s.icon(Material.ANVIL)).register();
        btnB.dummy("anvil.none").state(s -> s.icon(Material.ANVIL)).register();
        btnB.dummy(COOKING_ICON.getKey()).state(s -> s.icon(Material.FURNACE).render((cache, guiHandler, player, guiInventory, itemStack, i) -> {
            var knowledgeBook = cache.getRecipeBookCache();
            RecipeType<?> recipeType = knowledgeBook.getCurrentRecipe().getRecipeType();
            CustomRecipeCooking<?, ?> cookingRecipe = ((CustomRecipeCooking<?, ?>) knowledgeBook.getCurrentRecipe());
            itemStack.setType(Material.matchMaterial(recipeType.name()));
            return CallbackButtonRender.UpdateResult.of(itemStack,
                    Placeholder.unparsed("type", StringUtils.capitalize(recipeType.getId().replace("_", " "))),
                    Placeholder.unparsed("time", String.valueOf(cookingRecipe.getCookingTime())),
                    Placeholder.unparsed("xp", String.valueOf(cookingRecipe.getExp()))
            );
        })).register();
        btnB.dummy(FURNACE.getKey()).state(s -> s.icon(Material.FURNACE)).register();
        btnB.dummy(STONECUTTER.getKey()).state(s -> s.icon(Material.STONECUTTER)).register();
        btnB.dummy(BLAST_FURNACE.getKey()).state(s -> s.icon(Material.BLAST_FURNACE)).register();
        btnB.dummy(CAMPFIRE.getKey()).state(s -> s.icon(Material.CAMPFIRE)).register();
        btnB.dummy(GRINDSTONE.getKey()).state(s -> s.icon(Material.GRINDSTONE)).register();
        btnB.dummy(SMOKER.getKey()).state(s -> s.icon(Material.SMOKER)).register();
        btnB.dummy(SMITHING.getKey()).state(s -> s.icon(Material.SMITHING_TABLE)).register();

        // Register Cauldron Menu Buttons
        btnB.dummy("cauldron.water.disabled").state(s -> s.icon(Material.CAULDRON)).register();
        btnB.dummy("cauldron.water.enabled").state(s -> s.icon(PlayerHeadUtils.getViaURL("848a19cdf42d748b41b72fb4376ae3f63c1165d2dce0651733df263446c77ba6")).render((cache, guiHandler, player, guiInventory, itemStack, i) -> {
            var knowledgeBook = cache.getRecipeBookCache();
            return CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("time", String.valueOf(((CustomRecipeCauldron) knowledgeBook.getCurrentRecipe()).getCookingTime())), Placeholder.unparsed("lvl", String.valueOf(((CustomRecipeCauldron) knowledgeBook.getCurrentRecipe()).getFluidLevel())));
        })).register();
        btnB.dummy(CAULDRON_CAMPFIRE.getKey()).state(s -> s.icon(Material.CAMPFIRE)).register();
        btnB.dummy(CAULDRON_SOUL_CAMPFIRE.getKey()).state(s -> s.icon(Material.SOUL_CAMPFIRE)).register();
        btnB.dummy(CAULDRON_SIGNAL_FIRE.getKey()).state(s -> s.icon(Material.HAY_BLOCK)).register();

        btnB.dummy(CAULDRON_COOK_WATER.getKey()).state(s -> s.icon(Material.WATER_BUCKET)).register();
        btnB.dummy(CAULDRON_COOK_LAVA.getKey()).state(s -> s.icon(Material.LAVA_BUCKET)).register();
        btnB.dummy(CAULDRON_EMPTY.getKey()).state(s -> s.icon(Material.BUCKET)).register();

        // Register Brewing Menu Buttons
        btnB.dummy("brewing.icon").state(s -> s.icon(Material.BREWING_STAND).render((cache, guiHandler, player, guiInventory, itemStack, i) -> {
            CustomRecipeBrewing cookingRecipe = (CustomRecipeBrewing) (cache.getRecipeBookCache()).getCurrentRecipe();
            return CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("time", String.valueOf(cookingRecipe.getBrewTime())), Placeholder.unparsed("cost", String.valueOf(cookingRecipe.getFuelCost())));
        })).register();
        btnB.dummy("brewing.potion_duration").state(s -> s.icon(Material.CLOCK).render((cache, guiHandler, player, inv, stack, i) -> CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("value", String.valueOf(((CustomRecipeBrewing) (cache.getRecipeBookCache()).getCurrentRecipe()).getDurationChange()))))).register();
        btnB.dummy("brewing.potion_amplifier").state(s -> s.icon(Material.CLOCK).render((cache, guiHandler, player, inv, stack, i) -> CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("value", String.valueOf(((CustomRecipeBrewing) (cache.getRecipeBookCache()).getCurrentRecipe()).getAmplifierChange()))))).register();
    }

    private void registerConditionDisplays(ButtonBuilder<CCCache> btnB) {
        btnB.dummy("conditions.world_time").state(s -> s.icon(Material.CLOCK).render((cache, guiHandler, player, guiInventory, itemStack, i) -> {
            CustomRecipe<?> recipe = (cache.getRecipeBookCache()).getCurrentRecipe();
            var option = recipe.getConditions().getByType(WorldTimeCondition.class).getOption();
            return CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("value", String.valueOf(recipe.getConditions().getByType(WorldTimeCondition.class).getTime())), Placeholder.unparsed("mode", option.equals(Conditions.Option.EXACT) ? "" : option.getDisplayString(wolfyUtilities)));
        })).register();
        btnB.dummy("conditions.weather").state(s -> s.icon(Material.WATER_BUCKET).render((cache, guiHandler, player, inv, stack, i) -> CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("value", (cache.getRecipeBookCache()).getCurrentRecipe().getConditions().getByType(WeatherCondition.class).getWeather().getDisplay(wolfyUtilities))))).register();
        btnB.dummy("conditions.permission").state(s -> s.icon(Material.REDSTONE).render((cache, guiHandler, player, inv, stack, i) -> CallbackButtonRender.UpdateResult.of(Placeholder.unparsed("value", (cache.getRecipeBookCache()).getCurrentRecipe().getConditions().getByType(PermissionCondition.class).getPermission())))).register();
    }
}
