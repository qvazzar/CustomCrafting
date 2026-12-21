package me.wolfyscript.customcrafting.gui.recipebook;

import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.MainConfig;
import me.wolfyscript.customcrafting.configs.customitem.EliteCraftingTableSettings;
import me.wolfyscript.customcrafting.configs.recipebook.Category;
import me.wolfyscript.customcrafting.configs.recipebook.CategoryFilter;
import me.wolfyscript.customcrafting.configs.recipebook.RecipeBookConfig;
import me.wolfyscript.customcrafting.configs.recipebook.RecipeContainer;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.recipebook.IngredientAvailability;
import me.wolfyscript.customcrafting.recipebook.RecipeBookIndex;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache;
import me.wolfyscript.customcrafting.data.cache.RecipeBookCache.Section;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.data.recipebook.RecipeBookDataService;
import me.wolfyscript.customcrafting.data.recipebook.RecipeBookPlayerData;
import me.wolfyscript.customcrafting.recipebook.RecipeQuery;
import me.wolfyscript.customcrafting.recipebook.RecipeSearchDialog;
import me.wolfyscript.customcrafting.handlers.ConfigHandler;
import me.wolfyscript.customcrafting.gui.elite_crafting.EliteCraftingCluster;
import me.wolfyscript.customcrafting.gui.elite_crafting.WorkbenchSession;
import me.wolfyscript.customcrafting.recipes.AbstractRecipeShaped;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import me.wolfyscript.customcrafting.registry.CCRegistries;
import me.wolfyscript.customcrafting.registry.RegistryRecipes;
import me.wolfyscript.lib.net.kyori.adventure.text.Component;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.MiniMessage;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import me.wolfyscript.lib.net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import me.wolfyscript.lib.net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import me.wolfyscript.utilities.api.WolfyUtilities;
import me.wolfyscript.utilities.api.inventory.gui.GuiCluster;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiWindow;
import me.wolfyscript.utilities.api.inventory.gui.InventoryAPI;
import me.wolfyscript.utilities.api.language.LanguageAPI;
import me.wolfyscript.utilities.api.nms.inventory.GUIInventory;
import me.wolfyscript.utilities.util.NamespacedKey;
import net.kyori.adventure.text.serializer.json.JSONComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.UnsafeValues;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.permissions.Permission;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClusterRecipeBookTest {

    @Test
    void openCurrent_lastRecipeIsStillSelected_preparesItsIngredientsAgain() {
        RecipeBookCache book = spy(new RecipeBookCache(null));
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        CCCache cache = mock(CCCache.class);
        Player player = mock(Player.class);
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(mock(Inventory.class));
        when(player.getOpenInventory()).thenReturn(view);
        when(cache.getRecipeBookCache()).thenReturn(book);
        doReturn(Section.RECIPE).when(book).getSection();
        GuiHandler<CCCache> handler = mock();
        InventoryAPI<CCCache> inventoryAPI = mock();
        GuiCluster<CCCache> cluster = mock();
        when(handler.getCustomCache()).thenReturn(cache);
        when(handler.getPlayer()).thenReturn(player);
        when(handler.getInvAPI()).thenReturn(inventoryAPI);
        when(inventoryAPI.getGuiCluster(ClusterRecipeBook.KEY)).thenReturn(cluster);
        when(handler.getHistory(cluster)).thenReturn(new ArrayList<>());
        doNothing().when(book).applyRecipeToButtons(handler, recipe);

        book.prepareVisibleRecipe(handler, recipe);
        ClusterRecipeBook.openCurrent(handler);
        book.prepareVisibleRecipe(handler, recipe);
        book.prepareVisibleRecipe(handler, recipe);

        verify(handler).openWindow(ClusterRecipeBook.RECIPE_OVERVIEW);
        verify(book, times(2)).applyRecipeToButtons(handler, recipe);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void ingredientLookupSkipsTheListOnlyForOneAccessibleRecipe(int count) {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(config.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        RecipeBookIndex index = mock(RecipeBookIndex.class);
        when(plugin.getRecipeBookIndex()).thenReturn(index);
        Fixture fixture = new Fixture(plugin);
        CacheEliteCraftingTable table = mock();
        fixture.book.setEliteCraftingTable(table);
        CustomRecipe<?> original = personalRecipe("original");
        CustomRecipe<?> alternative = personalRecipe("original_alternative");
        CustomRecipe<?> ingredient = personalRecipe("ingredient");
        fixture.book.openRecipe(List.of(alternative, original), 1);
        ItemStack shown = mock();
        ItemStack snapshot = mock();
        when(shown.clone()).thenReturn(snapshot);
        when(snapshot.clone()).thenReturn(snapshot);
        when(index.lookup(fixture.player, snapshot, false, table)).thenReturn(
                List.<CustomRecipe<?>>of(ingredient, alternative).subList(0, count));
        Inventory ingredientScreen = mock();
        doAnswer(call -> {
            when(fixture.view.getTopInventory()).thenReturn(ingredientScreen);
            return null;
        }).when(fixture.handler).openWindow(any(NamespacedKey.class));

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            ClusterRecipeBook.openIngredient(plugin, fixture.handler, fixture.screen, shown);

            if (count == 1) {
                verify(fixture.handler).openWindow(ClusterRecipeBook.RECIPE_OVERVIEW);
                assertEquals(Section.RECIPE, fixture.book.getSection());
                assertEquals(List.of(ingredient), fixture.book.getSubFolderRecipes());
            } else {
                verify(fixture.handler).openWindow(ClusterRecipeBook.CATEGORY_OVERVIEW);
                assertEquals(Section.OBTAINING, fixture.book.getSection());
            }
            ClusterRecipeBook.goBack(plugin, fixture.handler, ingredientScreen);
            assertEquals(Section.RECIPE, fixture.book.getSection());
            assertEquals(List.of(alternative, original), fixture.book.getSubFolderRecipes());
            assertEquals(1, fixture.book.getSubFolderPage());
            assertSame(table, fixture.book.getEliteCraftingTable());
        }
    }

    @Test
    void lowerInventoryLeftClickKeepsItsObtainingList() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(config.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        Fixture fixture = new Fixture(plugin);
        RecipeBookIndex index = mock();
        when(plugin.getRecipeBookIndex()).thenReturn(index);
        ItemStack item = mock();
        when(item.clone()).thenReturn(item);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            ClusterRecipeBook.openItem(plugin, fixture.handler, fixture.screen, item, false);

            verify(index, never()).lookup(any(), any(), anyBoolean(), any());
            verify(fixture.handler).openWindow(ClusterRecipeBook.CATEGORY_OVERVIEW);
            assertEquals(Section.OBTAINING, fixture.book.getSection());
        }
    }

    @Test
    void ingredientSummarySeparatesRowsAndStripsFormattingFromItemNames() {
        LanguageAPI language = mock();
        ItemStack paper = mock();
        ItemStack rendered = mock();
        ItemMeta meta = mock();
        ItemStack diamond = mock();
        ItemStack ingot = mock();
        when(paper.clone()).thenReturn(rendered);
        when(rendered.getItemMeta()).thenReturn(meta);
        when(language.getComponent("inventories.recipe_book.global_items.availability.name"))
                .thenReturn(Component.text("Ingredients"));
        when(language.getComponent("recipe_book.ingredients.all_available")).thenReturn(Component.text("All available"));
        when(language.getComponent(eq("recipe_book.ingredients.missing_count"), any(TagResolver.class), any(TagResolver.class), any(TagResolver.class)))
                .thenAnswer(call -> MiniMessage.miniMessage().deserialize("<red>- <ingredient> ×<amount> (-<missing>)</red>",
                        call.<TagResolver>getArgument(1), call.<TagResolver>getArgument(2), call.<TagResolver>getArgument(3)));
        when(language.getComponent(eq("recipe_book.ingredients.available_count"), any(TagResolver.class), any(TagResolver.class), any(TagResolver.class)))
                .thenAnswer(call -> MiniMessage.miniMessage().deserialize("<green>- <ingredient> ×<amount> (✔)</green>",
                        call.<TagResolver>getArgument(1), call.<TagResolver>getArgument(2)));
        when(diamond.effectiveName()).thenReturn(net.kyori.adventure.text.Component.translatable("item.minecraft.diamond"));
        when(ingot.effectiveName()).thenReturn(net.kyori.adventure.text.Component.text("Steel")
                .color(net.kyori.adventure.text.format.NamedTextColor.BLUE)
                .append(net.kyori.adventure.text.Component.text(" Ingot", net.kyori.adventure.text.format.NamedTextColor.GOLD)));

        ClusterRecipeBook.renderSummary(language, paper, List.of(
                new IngredientAvailability.IngredientCount(diamond, 3, 0),
                new IngredientAvailability.IngredientCount(ingot, 2, 1)));
        ClusterRecipeBook.renderSummary(language, paper, List.of(new IngredientAvailability.IngredientCount(ingot, 2, 0)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<net.kyori.adventure.text.Component>> lore = ArgumentCaptor.forClass(List.class);
        verify(meta, times(2)).lore(lore.capture());
        List<net.kyori.adventure.text.Component> partial = lore.getAllValues().getFirst();
        assertEquals(2, partial.size());
        assertTrue(JSONComponentSerializer.json().serialize(partial.getFirst()).contains("item.minecraft.diamond"));
        assertEquals("- Steel Ingot ×2 (-1)", PlainTextComponentSerializer.plainText().serialize(partial.getLast()));
        String serialized = JSONComponentSerializer.json().serialize(partial.getLast());
        assertTrue(serialized.contains("\"color\":\"red\""));
        assertTrue(serialized.contains("\"italic\":false"));
        assertFalse(serialized.contains("\"blue\""));
        assertFalse(serialized.contains("\"gold\""));
        assertEquals("All available", PlainTextComponentSerializer.plainText()
                .serialize(lore.getAllValues().getLast().getLast()));
    }

    @Test
    void assignedIngredientAtCenteredButtonOpensTheOnlyRecipeKey() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(config.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        RecipeBookIndex index = mock();
        when(plugin.getRecipeBookIndex()).thenReturn(index);
        Fixture fixture = new Fixture(plugin);
        AbstractRecipeShaped<?, ?> original = mock();
        Ingredient input = mock();
        StackReference reference = mock();
        StackIdentifier identifier = mock();
        ItemStack shown = mock();
        when(original.getIngredients()).thenReturn(List.of(input));
        when(input.choices()).thenReturn(List.of(reference));
        when(reference.identifier()).thenReturn(Optional.of(identifier));
        when(identifier.permission()).thenReturn(Optional.empty());
        when(reference.referencedStack()).thenReturn(shown);
        when(shown.clone()).thenReturn(shown);
        GuiWindow<CCCache> window = mock();
        when(fixture.gui.getWindow()).thenReturn(window);
        when(window.getNamespacedKey()).thenReturn(ClusterRecipeBook.RECIPE_OVERVIEW);
        when(index.visible(fixture.player, original, null)).thenReturn(true);
        when(fixture.click.getClick()).thenReturn(ClickType.LEFT);
        CustomRecipe<?> target = personalRecipe("source");
        fixture.book.openRecipe(List.of(original), 0);
        fixture.book.prepareVisibleRecipe(fixture.handler, original);
        when(index.lookup(fixture.player, shown, false, null)).thenReturn(List.of(target, target));
        // A 1×1 pattern is centered at button 4 in a 3×3 recipe view.
        ButtonContainerIngredient button = new ButtonContainerIngredient(plugin, 4);
        button.setVariants(fixture.handler, input);
        button.render(fixture.handler, fixture.player, fixture.gui, fixture.screen, null, 14, false);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            button.execute(fixture.handler, fixture.player, fixture.gui, 14, fixture.click);

            assertEquals(Section.RECIPE, fixture.book.getSection());
            assertEquals(List.of(target), fixture.book.getSubFolderRecipes());
        }
    }

    @Test
    void missingOrBlankRecipeTypeTranslationFallsBackToTheCatalogTitle() {
        LanguageAPI language = mock();
        when(language.getComponent(eq("recipe.type.missing"), any(TagResolver.class))).thenReturn(Component.text(" "));
        when(language.getComponent(eq("inventories.recipe_book.main_menu.gui_name"), any(TagResolver.class)))
                .thenReturn(Component.text("Recipe Book"));

        assertEquals(Component.text("Recipe Book"), MenuRecipeOverview.recipeTitle(language, MiniMessage.miniMessage(),
                TagResolver.empty(), "<gold><translate:recipe.type.missing></gold>"));
        assertEquals(Component.text("My crafting title"), MenuRecipeOverview.recipeTitle(language, MiniMessage.miniMessage(),
                TagResolver.empty(), "My crafting title"));
    }

    @Test
    void eliteCardKeepsItsSizeWhenTheTitleTemplateIsMissing() {
        CustomCrafting plugin = mockPlugin();
        WolfyUtilities api = mock();
        LanguageAPI language = mock();
        CacheEliteCraftingTable table = mock();
        when(plugin.getApi()).thenReturn(api);
        when(api.getLanguageAPI()).thenReturn(language);
        when(table.getCurrentGridSize()).thenReturn((byte) 4);

        Component title = ClusterRecipeBook.eliteDetailTitle(plugin, table, Component.text("Elite recipe"));

        net.kyori.adventure.text.Component paperTitle = JSONComponentSerializer.json()
                .deserialize(GsonComponentSerializer.gson().serialize(title));
        assertEquals("Elite recipe (4×4)", PlainTextComponentSerializer.plainText().serialize(paperTitle));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 5, 6})
    void eliteCatalogTitleIncludesTheActiveGridSize(int gridSize) {
        CustomCrafting plugin = mockPlugin();
        WolfyUtilities api = mock();
        LanguageAPI language = mock();
        CacheEliteCraftingTable table = mock();
        when(plugin.getApi()).thenReturn(api);
        when(api.getLanguageAPI()).thenReturn(language);
        when(table.getCurrentGridSize()).thenReturn((byte) gridSize);
        when(language.getComponent(eq("inventories.recipe_book.main_menu.elite_title"), any(TagResolver.class), any(TagResolver.class)))
                .thenAnswer(call -> MiniMessage.miniMessage().deserialize("<title> (<size>×<size>)",
                        call.<TagResolver>getArgument(1), call.<TagResolver>getArgument(2)));

        Component title = ClusterRecipeBook.eliteCatalogTitle(plugin, table, Placeholder.component("title", Component.text("Recipe Book")));

        net.kyori.adventure.text.Component paperTitle = JSONComponentSerializer.json()
                .deserialize(GsonComponentSerializer.gson().serialize(title));
        assertEquals("Recipe Book (" + gridSize + "×" + gridSize + ")", PlainTextComponentSerializer.plainText().serialize(paperTitle));
    }

    @Test
    void middleClick_isConsumedAndClosesTheBookOnTheNextTick() {
        CustomCrafting plugin = mockPlugin();
        Fixture fixture = new Fixture();
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(fixture.click.getClick()).thenReturn(ClickType.LEFT, ClickType.MIDDLE);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            assertFalse(ClusterRecipeBook.interceptMiddleClick(plugin, fixture.handler, fixture.gui, fixture.click));
            assertTrue(ClusterRecipeBook.interceptMiddleClick(plugin, fixture.handler, fixture.gui, fixture.click));

            verify(fixture.click).setCancelled(true);
            verify(fixture.handler, never()).close();
            ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), action.capture());
            action.getValue().run();
            verify(fixture.handler).close();
        }
    }

    @Test
    void scheduledClick_isIgnoredAfterBookStateIsResetEvenIfScreenIsStillOpen() {
        CustomCrafting plugin = mockPlugin();
        Fixture fixture = new Fixture();
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        Runnable click = mock(Runnable.class);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            ClusterRecipeBook.afterClick(plugin, fixture.handler, fixture.screen, click);
            fixture.book.resetIndexedData();

            ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), action.capture());
            action.getValue().run();
            verify(click, never()).run();
        }
    }

    @Test
    void cardClick_checksTheRenderedReferenceWithoutGeneratingItsStackAgain() {
        CustomCrafting plugin = mockPlugin();
        RecipeBookIndex index = mock(RecipeBookIndex.class);
        when(plugin.getRecipeBookIndex()).thenReturn(index);
        Fixture fixture = new Fixture();
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        StackReference reference = mock(StackReference.class);
        StackIdentifier identifier = mock(StackIdentifier.class);
        ItemStack snapshot = mock(ItemStack.class);
        ItemStack inventoryItem = mock(ItemStack.class);
        when(recipe.recipeBookStacks()).thenReturn(List.of(reference));
        when(reference.identifier()).thenReturn(Optional.of(identifier));
        when(identifier.permission()).thenReturn(Optional.of("recipebook.result"));
        ItemStack differentSnapshot = mock(ItemStack.class);
        when(reference.referencedStack()).thenReturn(snapshot, differentSnapshot);
        when(snapshot.clone()).thenReturn(inventoryItem);
        when(index.visible(fixture.player, recipe, null)).thenReturn(true);
        when(fixture.player.hasPermission("recipebook.result")).thenReturn(true);
        when(fixture.click.getClick()).thenReturn(ClickType.LEFT);
        when(fixture.click.getCurrentItem()).thenReturn(inventoryItem);
        ButtonContainerRecipeBook button = new ButtonContainerRecipeBook(plugin, new PersonalRecipeBook(plugin), 0);
        button.setRecipes(fixture.handler, List.of(recipe), fixture.player);
        button.render(fixture.handler, fixture.player, fixture.gui, fixture.screen, null, 0, false);

        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            button.execute(fixture.handler, fixture.player, fixture.gui, 0, fixture.click);
            when(fixture.player.hasPermission("recipebook.result")).thenReturn(false);
            button.execute(fixture.handler, fixture.player, fixture.gui, 0, fixture.click);

            verify(scheduler).runTask(eq(plugin), any(Runnable.class));
            verify(reference).referencedStack();
            verify(fixture.screen).setItem(0, inventoryItem);
        }
    }

    @Test
    void categoryButtonsReadCurrentCategoryAndFiltersAfterRepeatedReloads() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler configHandler = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(configHandler);
        when(configHandler.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        Fixture fixture = new Fixture(plugin);
        CCRegistries registries = mock(CCRegistries.class);
        RegistryRecipes recipes = mock(RegistryRecipes.class);
        RecipeBookIndex index = mock(RecipeBookIndex.class);
        when(plugin.getRegistries()).thenReturn(registries);
        when(registries.getRecipes()).thenReturn(recipes);
        when(plugin.getRecipeBookIndex()).thenReturn(index);
        NamespacedKey key = new NamespacedKey("recipes", "example");
        when(index.visible(eq(fixture.player), any(), eq(null))).thenAnswer(
                call -> call.getArgument(1) == recipes.get(key));
        try (MockedConstruction<ItemStack> stacks = mockConstruction(ItemStack.class);
             MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            RecipeBookConfig initial = new RecipeBookConfig();
            CustomRecipe<?> beforeReload = mock(CustomRecipe.class);
            doReturn(beforeReload).when(recipes).get(key);
            initial.registerCategory("crafting", new IndexedCategory(new RecipeContainer(plugin, key), null));
            when(configHandler.getRecipeBookConfig()).thenReturn(initial);
            ButtonCategoryMain categoryButton = new ButtonCategoryMain("crafting", plugin);
            ButtonCategoryItem filterButton = new ButtonCategoryItem(plugin);
            when(fixture.click.isLeftClick()).thenReturn(true);

            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            for (int reload = 0; reload < 2; reload++) {
                fixture.book.resetIndexedData();
                RecipeBookConfig updated = new RecipeBookConfig();
                CustomRecipe<?> recipe = mock(CustomRecipe.class);
                doReturn(recipe).when(recipes).get(key);
                ItemStack icon = mock(ItemStack.class);
                Category category = new IndexedCategory(new RecipeContainer(plugin, key), icon);
                updated.registerCategory("crafting", category);
                updated.registerFilter("all", new CategoryFilter());
                CategoryFilter filter = new CategoryFilter();
                updated.registerFilter("selected_" + reload, filter);
                when(configHandler.getRecipeBookConfig()).thenReturn(updated);

                categoryButton.render(fixture.handler, fixture.player, fixture.gui, fixture.screen, null, reload, false);
                categoryButton.execute(fixture.handler, fixture.player, fixture.gui, reload, fixture.click);
                filterButton.execute(fixture.handler, fixture.player, fixture.gui, 49, fixture.click);

                verify(fixture.screen).setItem(reload, icon);
                assertSame(category, fixture.book.getCategory());
                assertSame(filter, fixture.book.getCategoryFilter().orElseThrow());
                assertEquals(List.of(recipe), fixture.book.getCategory().getRecipes(fixture.player, filter, null));
            }
        }
    }

    @Test
    void backRestoresPagesEvenWhenWindowReplacementClosesThePreviousInventory() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler configHandler = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(configHandler);
        when(configHandler.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        Fixture fixture = new Fixture(plugin);
        doAnswer(call -> {
            Inventory previous = fixture.view.getTopInventory();
            Inventory next = mock(Inventory.class);
            when(fixture.view.getTopInventory()).thenReturn(next);
            ClusterRecipeBook.closeBook(plugin, fixture.handler, previous);
            return null;
        }).when(fixture.handler).openWindow(any(NamespacedKey.class));
        Category category = mock(Category.class);
        CategoryFilter filter = mock(CategoryFilter.class);
        fixture.book.openCategory(category);
        fixture.book.setCategoryFilter(filter);
        fixture.book.setPage(2);
        ClusterRecipeBook.openCurrent(fixture.handler);
        fixture.book.openRecipe(List.of(mock(CustomRecipe.class)), 0);
        ClusterRecipeBook.openCurrent(fixture.handler);
        ItemStack lookup = mock(ItemStack.class);
        ItemStack snapshot = mock(ItemStack.class);
        when(lookup.clone()).thenReturn(snapshot);
        fixture.book.openLookup(lookup, true);
        ClusterRecipeBook.openCurrent(fixture.handler);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            ClusterRecipeBook.goBack(plugin, fixture.handler, fixture.view.getTopInventory());
            assertEquals(Section.RECIPE, fixture.book.getSection());
            ClusterRecipeBook.goBack(plugin, fixture.handler, fixture.view.getTopInventory());
            assertEquals(Section.CATEGORY, fixture.book.getSection());
            assertSame(category, fixture.book.getCategory());
            assertSame(filter, fixture.book.getCategoryFilter().orElseThrow());
            assertEquals(2, fixture.book.getPage());
            ClusterRecipeBook.goBack(plugin, fixture.handler, fixture.view.getTopInventory());
            assertEquals(Section.MAIN, fixture.book.getSection());
            ClusterRecipeBook.goBack(plugin, fixture.handler, fixture.view.getTopInventory());
            verify(fixture.handler, times(1)).openWindow(ClusterRecipeBook.MAIN_MENU);
            verify(fixture.handler).close();
        }
    }

    @Test
    void backWithoutHistoryReturnsToHomeWithoutClosing() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler configHandler = mock(ConfigHandler.class);
        when(plugin.getConfigHandler()).thenReturn(configHandler);
        when(configHandler.getRecipeBookConfig()).thenReturn(new RecipeBookConfig());
        Fixture fixture = new Fixture(plugin);
        fixture.book.home(mock(Category.class));

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            ClusterRecipeBook.goBack(plugin, fixture.handler, fixture.screen);

            assertEquals(Section.MAIN, fixture.book.getSection());
            verify(fixture.handler).openWindow(ClusterRecipeBook.MAIN_MENU);
            verify(fixture.handler, never()).close();
        }
    }

    @Test
    void backOnSingleCategoryHomeClosesEvenOnAnotherPage() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler configHandler = mock(ConfigHandler.class);
        when(plugin.getConfigHandler()).thenReturn(configHandler);
        RecipeBookConfig config = new RecipeBookConfig();
        Category onlyCategory = mock(Category.class);
        config.registerCategory("crafting", onlyCategory);
        when(configHandler.getRecipeBookConfig()).thenReturn(config);
        Fixture fixture = new Fixture(plugin);
        fixture.book.home(onlyCategory);
        fixture.book.setPage(2);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            ClusterRecipeBook.goBack(plugin, fixture.handler, fixture.screen);

            verify(fixture.handler, never()).openWindow(any(NamespacedKey.class));
            verify(fixture.handler).close();
        }
    }

    @Test
    void backFromHistoryReturnsToMainBeforeClosingTheBook() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(config.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        Fixture fixture = new Fixture(plugin);
        fixture.book.openPersonal(Section.HISTORY);
        Inventory mainScreen = mock(Inventory.class);
        doAnswer(call -> {
            when(fixture.view.getTopInventory()).thenReturn(mainScreen);
            return null;
        }).when(fixture.handler).openWindow(ClusterRecipeBook.MAIN_MENU);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            ClusterRecipeBook.backClick(plugin, fixture.handler, fixture.screen, ClickType.LEFT);
            assertEquals(Section.MAIN, fixture.book.getSection());
            verify(fixture.handler).openWindow(ClusterRecipeBook.MAIN_MENU);
            verify(fixture.handler, never()).close();

            ClusterRecipeBook.backClick(plugin, fixture.handler, mainScreen, ClickType.LEFT);
            verify(fixture.handler).close();
        }
    }

    @Test
    void rightClickBackLeavesTheOrdinaryBookFromARecipe() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(config.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        Fixture fixture = new Fixture(plugin);
        fixture.book.openRecipe(List.of(mock(CustomRecipe.class)), 0);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            ClusterRecipeBook.backClick(plugin, fixture.handler, fixture.screen, ClickType.RIGHT);
            verify(fixture.handler).close();
            verify(fixture.handler, never()).openWindow(any(NamespacedKey.class));
        }
    }

    @ParameterizedTest
    @EnumSource(value = ClickType.class, names = {"LEFT", "RIGHT"})
    void backReturnsToTheActiveEliteGridWithoutFinishingTheSession(ClickType click) {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(config.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        Fixture fixture = new Fixture(plugin);
        CacheEliteCraftingTable table = mock(CacheEliteCraftingTable.class);
        WorkbenchSession session = mock(WorkbenchSession.class);
        when(table.getSession()).thenReturn(session);
        when(table.getCurrentGridSize()).thenReturn((byte) 4);
        when(session.owns(fixture.screen)).thenReturn(true);
        when(fixture.handler.getCustomCache().getEliteWorkbench()).thenReturn(table);
        fixture.book.setEliteCraftingTable(table);
        if (click == ClickType.RIGHT) {
            fixture.book.openPersonal(Section.HISTORY);
        }
        NamespacedKey grid = new NamespacedKey(EliteCraftingCluster.KEY, "crafting_grid4");
        GuiWindow<CCCache> window = mock();
        Permission gridPermission = mock();
        EliteCraftingTableSettings settings = mock();
        when(fixture.handler.getInvAPI().getGuiWindow(grid)).thenReturn(window);
        when(window.getPermission()).thenReturn(gridPermission);
        when(fixture.player.hasPermission(gridPermission)).thenReturn(true);
        when(table.getSettings()).thenReturn(settings);
        when(settings.isEnabled()).thenReturn(true);
        when(session.workbench(plugin, fixture.player)).thenReturn(mock(Block.class));
        doAnswer(call -> {
            ClusterRecipeBook.closeBook(plugin, fixture.handler, fixture.screen);
            return null;
        }).when(fixture.handler).openWindow(grid);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            ClusterRecipeBook.backClick(plugin, fixture.handler, fixture.screen, click);
            verify(fixture.handler).openWindow(grid);
            verify(fixture.handler, never()).close();
            verify(table, never()).getContents();
            verify(table, never()).setContents(any());
            verify(fixture.player, never()).getInventory();
            assertTrue(fixture.book.isReplacedScreen(fixture.screen));
            assertSame(table, fixture.book.getEliteCraftingTable());
            assertEquals(Section.MAIN, fixture.book.getSection());
            assertFalse(fixture.book.back());
        }
    }

    @ParameterizedTest
    @EnumSource(value = ClickType.class, names = {"LEFT", "RIGHT"})
    void staleBackClickDoesNotCloseOrOpenAnotherWindow(ClickType click) {
        CustomCrafting plugin = mockPlugin();
        Fixture fixture = new Fixture();
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            ClusterRecipeBook.backClick(plugin, fixture.handler, fixture.screen, click);
            fixture.book.resetIndexedData();

            ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), action.capture());
            action.getValue().run();
            verify(fixture.handler, never()).close();
            verify(fixture.handler, never()).openWindow(any(NamespacedKey.class));
        }
    }

    @Test
    void clearHistoryIconDefaultsToLavaBucketAndHonorsAnOverride() {
        MainConfig config = mock(MainConfig.class);
        String iconPath = "recipe_book.navigation.icons.clear_history";
        Material override = mock(Material.class);
        when(override.isItem()).thenReturn(true);
        List<Material> constructed = new ArrayList<>();
        try (MockedConstruction<ItemStack> stacks = mockConstruction(ItemStack.class,
                (stack, context) -> constructed.add((Material) context.arguments().getFirst()));
             MockedStatic<Material> materials = mockStatic(Material.class)) {
            ItemStack fallback = new ItemStack(ClusterRecipeBook.CLEAR_HISTORY_ICON);
            assertSame(fallback, BookControl.CLEAR_HISTORY.icon(config, fallback));

            when(config.getString(iconPath)).thenReturn("CLOCK");
            materials.when(() -> Material.matchMaterial("CLOCK")).thenReturn(override);
            ItemStack configured = BookControl.CLEAR_HISTORY.icon(config, fallback);
            assertSame(stacks.constructed().getLast(), configured);
            assertEquals(List.of(Material.LAVA_BUCKET, override), constructed);
        }
    }

    @Test
    void personalSearchUsesSavedOrderAndRestoresItsPageAfterDetail() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        RecipeBookIndex index = mock(RecipeBookIndex.class);
        RecipeBookDataService data = mock(RecipeBookDataService.class);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(plugin.getRecipeBookIndex()).thenReturn(index);
        when(plugin.getRecipeBookData()).thenReturn(data);
        when(config.getConfig().getRecipeBookNavigationMaxDepth()).thenReturn(32);
        when(config.getConfig().isRecipeBookFavoritesEnabled()).thenReturn(true);
        when(config.getConfig().isRecipeBookSearchEnabled()).thenReturn(true);
        Fixture fixture = new Fixture(plugin);
        Player player = fixture.player;
        UUID playerId = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.hasPermission("customcrafting.recipebook.favorites")).thenReturn(true);
        when(player.hasPermission("customcrafting.recipebook.search")).thenReturn(true);
        CustomRecipe<?> first = personalRecipe("first");
        CustomRecipe<?> second = personalRecipe("second");
        CustomRecipe<?> other = personalRecipe("other");
        when(data.snapshot(playerId)).thenReturn(Optional.of(new RecipeBookPlayerData(
                List.of("test:second", "test:missing", "test:first"), List.of())));
        CacheEliteCraftingTable elite = mock(CacheEliteCraftingTable.class);
        RecipeBookCache book = fixture.book;
        book.setEliteCraftingTable(elite);
        book.openPersonal(Section.FAVORITES);
        RecipeQuery query = new RecipeQuery("test", "", "");
        book.openSearch(query);
        when(index.search(player, query, null, null, elite)).thenReturn(List.of(first, other, second));
        PersonalRecipeBook personal = new PersonalRecipeBook(plugin);
        assertEquals(List.of(second, first), personal.entries(book, player));

        book.setPage(1);
        book.openRecipe(List.of(second), 0);
        assertTrue(book.back());
        assertEquals(Section.FAVORITES, book.getSection());
        assertEquals(1, book.getPage());
        assertSame(query, book.getQuery());
        assertSame(elite, book.getEliteCraftingTable());

        when(player.hasPermission("customcrafting.recipebook.favorites")).thenReturn(false);
        assertTrue(personal.entries(book, player).isEmpty());
    }

    @Test
    void favoriteLimitUsesAllVisibleKeysAndStaleWriteDoesNotReopenBook() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        RecipeBookIndex index = mock(RecipeBookIndex.class);
        RecipeBookDataService data = mock(RecipeBookDataService.class);
        CCRegistries registries = mock(CCRegistries.class);
        RegistryRecipes recipes = mock(RegistryRecipes.class);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(plugin.getRecipeBookIndex()).thenReturn(index);
        when(plugin.getRecipeBookData()).thenReturn(data);
        when(plugin.getRegistries()).thenReturn(registries);
        when(registries.getRecipes()).thenReturn(recipes);
        when(config.getConfig().isRecipeBookFavoritesEnabled()).thenReturn(true);
        when(config.getConfig().getRecipeBookFavoritesLimit()).thenReturn(2);
        Fixture fixture = new Fixture(plugin);
        Player player = fixture.player;
        UUID playerId = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.isOnline()).thenReturn(true);
        when(player.hasPermission("customcrafting.recipebook.favorites")).thenReturn(true);
        GuiWindow<CCCache> window = mock();
        Permission bookPermission = new Permission("test.book");
        when(window.getPermission()).thenReturn(bookPermission);
        when(player.hasPermission(bookPermission)).thenReturn(true);
        when(fixture.handler.getWindow()).thenReturn(window);
        CustomRecipe<?> first = personalRecipe("first");
        CustomRecipe<?> second = personalRecipe("second");
        CustomRecipe<?> hidden = personalRecipe("hidden");
        when(recipes.getAvailable()).thenReturn(List.of(first, second, hidden));
        when(index.visible(player, first, null)).thenReturn(true);
        when(index.visible(player, second, null)).thenReturn(true);
        when(data.snapshot(playerId)).thenReturn(Optional.of(new RecipeBookPlayerData(List.of("test:first"), List.of())));
        Set<String> visible = Set.of("test:first", "test:second");
        CompletableFuture<RecipeBookDataService.FavoriteChange> pending = new CompletableFuture<>();
        when(data.toggleFavorite(playerId, "test:second", visible, 2)).thenReturn(pending);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            PersonalRecipeBook personal = new PersonalRecipeBook(plugin);
            personal.toggleFavorite(fixture.handler, player, fixture.screen, second, false);
            verify(data).toggleFavorite(playerId, "test:second", visible, 2);
            when(fixture.view.getTopInventory()).thenReturn(mock(Inventory.class));
            pending.complete(RecipeBookDataService.FavoriteChange.ADDED);
            verify(fixture.handler, never()).openWindow(any(NamespacedKey.class));
        }
    }

    @Test
    void historyIsOnlyClearedAfterDialogConfirmation() {
        CustomCrafting plugin = mockPlugin();
        ConfigHandler config = mock(ConfigHandler.class, RETURNS_DEEP_STUBS);
        RecipeBookDataService data = mock(RecipeBookDataService.class);
        RecipeSearchDialog dialog = mock(RecipeSearchDialog.class);
        when(plugin.getConfigHandler()).thenReturn(config);
        when(plugin.getRecipeBookData()).thenReturn(data);
        when(plugin.getRecipeSearchDialog()).thenReturn(dialog);
        when(config.getConfig().isRecipeBookHistoryEnabled()).thenReturn(true);
        Fixture fixture = new Fixture(plugin);
        Player player = fixture.player;
        UUID playerId = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.hasPermission("customcrafting.recipebook.history")).thenReturn(true);
        when(data.snapshot(playerId)).thenReturn(Optional.of(new RecipeBookPlayerData(List.of(), List.of("test:first"))));
        when(data.clearHistory(playerId)).thenReturn(new CompletableFuture<>());

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            BukkitScheduler scheduler = immediateScheduler(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            PersonalRecipeBook personal = new PersonalRecipeBook(plugin);
            personal.confirmClearHistory(fixture.handler, player, fixture.screen);
            ArgumentCaptor<Runnable> confirmation = ArgumentCaptor.forClass(Runnable.class);
            verify(dialog).confirmClearHistory(eq(player), confirmation.capture());
            verify(data, never()).clearHistory(playerId);
            confirmation.getValue().run();
            verify(data).clearHistory(playerId);
        }
    }

    private static CustomRecipe<?> personalRecipe(String key) {
        CustomRecipe<?> recipe = mock(CustomRecipe.class);
        when(recipe.getNamespacedKey()).thenReturn(new NamespacedKey("test", key));
        return recipe;
    }

    private static final class IndexedCategory extends Category {

        private final ItemStack icon;

        private IndexedCategory(RecipeContainer container, ItemStack icon) {
            containers.add(container);
            this.icon = icon;
        }

        @Override
        public ItemStack createItemStack(CustomCrafting plugin) {
            return icon;
        }
    }

    private static BukkitScheduler immediateScheduler(CustomCrafting plugin) {
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return null;
        }).when(scheduler).runTask(eq(plugin), any(Runnable.class));
        return scheduler;
    }

    private static CustomCrafting mockPlugin() {
        UnsafeValues unsafeValues = mock(UnsafeValues.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafeValues);
            return mock(CustomCrafting.class);
        }
    }

    private static final class Fixture {

        private final GuiHandler<CCCache> handler = mock();
        private final Player player = mock(Player.class);
        private final Inventory screen = mock(Inventory.class);
        private final GUIInventory<CCCache> gui = mock();
        private final RecipeBookCache book;
        private final InventoryView view = mock(InventoryView.class);
        private final InventoryClickEvent click = mock(InventoryClickEvent.class);

        private Fixture() {
            this(null);
        }

        private Fixture(CustomCrafting plugin) {
            book = new RecipeBookCache(plugin);
            CCCache cache = mock(CCCache.class);
            InventoryAPI<CCCache> inventoryAPI = mock();
            GuiCluster<CCCache> cluster = mock();
            when(handler.getInvAPI()).thenReturn(inventoryAPI);
            when(inventoryAPI.getGuiCluster(ClusterRecipeBook.KEY)).thenReturn(cluster);
            when(handler.getHistory(cluster)).thenReturn(new ArrayList<>());
            when(handler.getCustomCache()).thenReturn(cache);
            when(handler.getPlayer()).thenReturn(player);
            when(cache.getRecipeBookCache()).thenReturn(book);
            when(player.getOpenInventory()).thenReturn(view);
            when(view.getTopInventory()).thenReturn(screen);
            when(gui.inventory()).thenReturn(screen);
        }
    }
}
