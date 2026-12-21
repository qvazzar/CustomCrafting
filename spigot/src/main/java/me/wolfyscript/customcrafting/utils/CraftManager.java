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

package me.wolfyscript.customcrafting.utils;

import com.wolfyscript.utilities.bukkit.items.CustomItemBlockData;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.data.CCPlayerData;
import me.wolfyscript.customcrafting.listeners.customevents.CustomPreCraftEvent;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.RecipeType;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.conditions.CraftDelayCondition;
import me.wolfyscript.customcrafting.recipes.data.CraftingData;
import me.wolfyscript.customcrafting.recipes.items.Result;
import me.wolfyscript.utilities.util.RandomCollection;
import me.wolfyscript.utilities.util.inventory.InventoryUtils;
import me.wolfyscript.utilities.util.inventory.ItemUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.function.IntConsumer;

public final class CraftManager {

    private long lastLockDownWarning = 0;
    private final Map<UUID, CraftingData> preCraftedRecipes = new HashMap<>();
    private final Map<InventoryView, MatrixData> currentMatrixData = new HashMap<>();
    private final CustomCrafting customCrafting;

    public CraftManager(CustomCrafting customCrafting) {
        this.customCrafting = customCrafting;
    }

    public MatrixData getMatrixData(InventoryView view, CraftingInventory craftingInventory) {
        return currentMatrixData.computeIfAbsent(view, inventory1 -> MatrixData.of(craftingInventory.getMatrix()));
    }

    public void clearCurrentMatrixData(InventoryView view) {
        currentMatrixData.remove(view);
    }

    /**
     * Checks for a possible {@link CraftingRecipe} and returns the result ItemStack of the {@link CraftingRecipe} that is valid.
     *
     * @param matrix The matrix of the crafting grid.
     * @param data   The context data, that is used for conditions, stats, etc.
     * @param types  The types of crafting containers to include.
     * @return The result ItemStack of the valid {@link CraftingRecipe}.
     */
    public Optional<CraftingData> checkCraftingMatrix(ItemStack[] matrix, Conditions.Data data, RecipeType.Container.CraftingContainer<?>... types) {
        var matrixData = MatrixData.of(matrix);
        return checkCraftingMatrix(matrixData, data, types);
    }

    public Optional<CraftingData> checkCraftingMatrix(MatrixData matrixData, Conditions.Data data, RecipeType.Container.CraftingContainer<?>... types) {
        data.player().ifPresent(player -> remove(player.getUniqueId()));
        Optional<CraftingData> prepared = previewCraftingMatrix(matrixData, data, types);
        data.player().ifPresent(player -> prepared.ifPresent(recipe -> put(player.getUniqueId(), recipe)));
        return prepared;
    }

    /**
     * Runs normal recipe selection and the pre-craft event without recording a prepared recipe.
     *
     * @since 4.19.1.4-ELY
     */
    public Optional<CraftingData> previewCraftingMatrix(MatrixData matrixData, Conditions.Data data,
                                                        RecipeType.Container.CraftingContainer<?>... types) {
        if (!verifyLockdown()) return Optional.empty();
        return customCrafting.getRegistries().getRecipes().get(types)
                .sorted()
                .flatMap(recipe -> evaluateRecipe(recipe, matrixData, data).stream())
                .findFirst();
    }

    private boolean verifyLockdown() {
        if (customCrafting.getConfigHandler().getConfig().isLockedDown()) {
            if (System.currentTimeMillis() > lastLockDownWarning + (1000 * 60 * 60)) {
                customCrafting.getLogger().warning("Lockdown is enabled! All custom recipes are blocked!");
                lastLockDownWarning = System.currentTimeMillis();
            }
            return false;
        }
        return true;
    }

    /**
     * Checks one single {@link CraftingRecipe} and returns the result.
     *
     * @param recipe The {@link CraftingRecipe} to check.
     * @return Optional consisting of the {@link CraftingData}, or empty if the recipe doesn't match.
     */
    public Optional<CraftingData> tryRecipe(CraftingRecipe<?, ?> recipe, MatrixData matrixData, Conditions.Data data) {
        Optional<CraftingData> prepared = evaluateRecipe(recipe, matrixData, data);
        data.player().ifPresent(player -> prepared.ifPresent(result -> put(player.getUniqueId(), result)));
        return prepared;
    }

    private Optional<CraftingData> evaluateRecipe(CraftingRecipe<?, ?> recipe, MatrixData matrixData, Conditions.Data data) {
        if (!recipe.checkConditions(data)) {
            return Optional.empty(); //No longer call Event if recipe is disabled or invalid!
        }
        return recipe.checkFor(matrixData).map(craftingData -> {
            var customPreCraftEvent = new CustomPreCraftEvent(recipe, data.getPlayer(), data.inventoryView().map(InventoryView::getTopInventory).orElse(null), matrixData);
            Bukkit.getPluginManager().callEvent(customPreCraftEvent);
            if (customPreCraftEvent.isCancelled()) return null;

            craftingData.setResult(customPreCraftEvent.getResult());
            return craftingData;
        });
    }

    public int collectResult(InventoryClickEvent event, CraftingData craftingData, Player player) {
        // Legacy callers consume the returned count themselves.
        return collectResult(event, craftingData, player, count -> {});
    }

    /**
     * Prepares the result, consumes ingredients, then delivers the result and applies craft effects.
     *
     * @param consume receives the number of prepared crafts before delivery
     * @return the number of crafts, or zero when no result was delivered
     * @since 4.19.1.4-ELY
     */
    public int collectResult(InventoryClickEvent event, CraftingData craftingData, Player player, IntConsumer consume) {
        Inventory inventory = event.getClickedInventory();
        CraftingRecipe<?, ?> recipe = craftingData.getRecipe();
        if (inventory == null || recipe == null) return 0;
        Result recipeResult = craftingData.getResult();
        Location location = inventory.getLocation();
        Delivery delivery = prepareDelivery(player, event, craftingData, recipeResult);
        return delivery.complete(count -> {
            // Updating a vanilla matrix may synchronously prepare the next recipe.
            remove(player.getUniqueId());
            if (!event.isShiftClick()) recipeResult.removeCachedItem(player);
            consume.accept(count);
        }, count -> {
            if (customCrafting.getConfigHandler().getConfig().isRecipeBookHistoryEnabled()
                    && player.hasPermission("customcrafting.recipebook.history")) {
                customCrafting.getRecipeBookData().recordCraft(player.getUniqueId(), recipe.getNamespacedKey().toString(),
                        customCrafting.getConfigHandler().getConfig().getRecipeBookHistoryLimit());
            }
            editStatistics(player, location, recipe);
            setPlayerCraftTime(player, recipe);
            recipeResult.executeExtensions(location == null ? player.getLocation() : location, location != null, player, count);
        });
    }

    private void editStatistics(Player player, Location location, CraftingRecipe<?, ?> recipe) {
        CCPlayerData playerStore = PlayerUtil.getStore(player);
        playerStore.increaseRecipeCrafts(recipe.getNamespacedKey(), 1);
        playerStore.increaseTotalCrafts(1);

        boolean advanced = location != null && customCrafting.getApi().getCore().getPersistentStorage().getOrCreateWorldStorage(player.getWorld())
            .getBlock(location)
            .flatMap(block -> block.getData(CustomItemBlockData.ID, CustomItemBlockData.class))
            .map(data -> data.getNamespacedKey().equals(CustomCrafting.ADVANCED_CRAFTING_TABLE))
            .orElse(false);
        if (advanced) {
            playerStore.increaseAdvancedCrafts(1);
        } else {
            playerStore.increaseNormalCrafts(1);
        }
    }

    private void setPlayerCraftTime(Player player, CraftingRecipe<?, ?> recipe) {
        CraftDelayCondition condition = recipe.getConditions().getByType(CraftDelayCondition.class);
        if (condition != null && condition.getOption().equals(Conditions.Option.EXACT)) {
            condition.setPlayerCraftTime(player);
        }
    }

    private Delivery prepareDelivery(Player player, InventoryClickEvent event, CraftingData craftingData, Result recipeResult) {
        ItemStack result = recipeResult.item(craftingData, player, null);
        if (ItemUtils.isAirOrNull(result)) return Delivery.NONE;
        if (event.isShiftClick()) {
            int possible = Delivery.capacity(InventoryUtils.getInventorySpace(player.getInventory(), result),
                    result.getAmount(), craftingData.getPossibleResultAmount());
            if (possible == 0) return Delivery.NONE;
            RandomCollection<StackReference> results = recipeResult.randomChoices(player);
            List<ItemStack> items = new ArrayList<>();
            for (int i = 0; i < possible; i++) {
                StackReference reference = results.next();
                if (reference == null) continue;
                ItemStack item = recipeResult.item(craftingData, reference, player, null);
                if (!ItemUtils.isAirOrNull(item)) items.add(item.clone());
            }
            return new Delivery(items.size(), () -> deliverItems(player, items));
        }

        ItemStack cursor = event.getCursor();
        boolean empty = ItemUtils.isAirOrNull(cursor);
        if (!empty && !result.isSimilar(cursor)) return Delivery.NONE;
        int space = empty ? result.getMaxStackSize() : cursor.getMaxStackSize() - cursor.getAmount();
        if (Delivery.capacity(space, result.getAmount(), 1) == 0) return Delivery.NONE;
        ItemStack collected = empty ? result.clone() : cursor.asQuantity(cursor.getAmount() + result.getAmount());
        return new Delivery(1, () -> event.getView().setCursor(collected));
    }

    private void deliverItems(Player player, List<ItemStack> items) {
        for (ItemStack item : items) {
            if (InventoryUtils.hasInventorySpace(player, item)) {
                for (ItemStack leftover : player.getInventory().addItem(item).values()) {
                    player.getWorld().dropItem(player.getLocation(), leftover);
                }
            } else {
                player.getWorld().dropItem(player.getLocation(), item);
            }
        }
    }

    record Delivery(int count, Runnable deliver) {

        private static final Delivery NONE = new Delivery(0, () -> {});

        static int capacity(int space, int amount, int available) {
            if (space <= 0 || amount <= 0 || available <= 0) return 0;
            return Math.min(space / amount, available);
        }

        int complete(IntConsumer consume, IntConsumer effects) {
            if (count <= 0) return 0;
            consume.accept(count);
            deliver.run();
            effects.accept(count);
            return count;
        }
    }

    /**
     * Sets the current active {@link CraftingData} for the player.
     *
     * @param uuid         The {@link UUID} of the player.
     * @param craftingData The {@link CraftingData} of the latest check.
     */
    public void put(UUID uuid, CraftingData craftingData) {
        preCraftedRecipes.put(uuid, craftingData);
    }

    /**
     * Removes the active CustomRecipe of the specified player.
     *
     * @param uuid The UUID of the player.
     */
    public void remove(UUID uuid) {
        preCraftedRecipes.remove(uuid);
    }

    /**
     * @param uuid The uuid of the player.
     * @return If the player has an active CustomRecipe.
     */
    public boolean has(UUID uuid) {
        return preCraftedRecipes.containsKey(uuid);
    }

    /**
     * Gets the current data that is available under the specified uuid.
     *
     * @param uuid The uuid to get the data for.
     * @return An Optional of the available data for the specified uuid.
     */
    public Optional<CraftingData> get(UUID uuid) {
        return Optional.ofNullable(preCraftedRecipes.get(uuid));
    }

    private static int gridSize(ItemStack[] ingredients) {
        return switch (ingredients.length) {
            case 4 -> 2;
            case 9 -> 3;
            case 16 -> 4;
            case 25 -> 5;
            case 36 -> 6;
            default -> (int) Math.sqrt(ingredients.length);
        };
    }

    /**
     * Generates the {@link MatrixData} from the specified ingredient array.
     * This is quite resource intensive and should not be called too much.
     * <p>
     * Run it once for each inventory change and then use the generated value, till the next inventory update.
     *
     * @param ingredients The ingredients to generate the data for.
     * @return The newly generated MatrixData representing the shape and stripped ingredients.
     */
    @Deprecated
    public MatrixData getIngredients(ItemStack[] ingredients) {
        return MatrixData.of(ingredients);
    }

    /**
     * This object contains all necessary data of the crafting matrix like the width and height of the ingredients' area. <br>
     * <p>
     * The contained matrix is already stripped down to the smallest possible dimensions.<br>
     * Which means that it can be smaller than the actual grid!<br>
     */
    public static class MatrixData {

        private final ItemStack[] matrix;
        private final ItemStack[] originalMatrix;
        private final int gridSize;
        private final int height;
        private final int width;
        private final int offsetY;
        private final int offsetX;
        private final long strippedSize;
        private final ItemStack[] items;

        @Deprecated
        public MatrixData(ItemStack[] matrix, int height, int width) {
            this(matrix, matrix, height, width, 3, 0, 0);
        }

        public MatrixData(ItemStack[] originalMatrix, ItemStack[] matrix, int height, int width, int gridSize, int offsetX, int offsetY) {
            this.originalMatrix = originalMatrix;
            this.matrix = matrix;
            this.height = height;
            this.width = width;
            this.gridSize = gridSize;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.items = Arrays.stream(matrix).filter(itemStack -> !ItemUtils.isAirOrNull(itemStack)).toArray(ItemStack[]::new);
            this.strippedSize = this.items.length;
        }

        /**
         * @return The height of the matrix.
         */
        public int getHeight() {
            return height;
        }

        /**
         * @return The width of the matrix.
         */
        public int getWidth() {
            return width;
        }

        /**
         * The original grid size of the matrix.
         *
         * @return The grid dimension.
         */
        public int getGridSize() {
            return gridSize;
        }

        /**
         * The offset specifies by how much the shape is shifted in the recipe.<br>
         * This is used to place the items into the correct inventory slot for shaped recipes.<br>
         * Shapeless recipes ignore these.
         *
         * @return The x offset (from the left) of the shape in the matrix.
         */
        public int getOffsetX() {
            return offsetX;
        }

        /**
         * The offset specifies by how much the shape is shifted in the recipe.<br>
         * This is used to place the items into the correct inventory slot for shaped recipes.<br>
         * Shapeless recipes ignore these.
         *
         * @return The y offset (from the top) of the shape in the matrix.
         */
        public int getOffsetY() {
            return offsetY;
        }

        /**
         * @return The matrix size with all empty air/null values removed.
         */
        public long getStrippedSize() {
            return strippedSize;
        }

        /**
         * @return The non-null/air items from the matrix in order of appearance.
         */
        public ItemStack[] getItems() {
            return items;
        }

        /**
         * @return The matrix of the crafting grid. Stripped to the smallest possible dimensions.
         */
        public ItemStack[] getMatrix() {
            return matrix;
        }

        public ItemStack[] getOriginalMatrix() {
            return originalMatrix;
        }

        public static MatrixData of(ItemStack[] ingredients) {
            int gridSize = gridSize(ingredients);
            ItemStack[][] itemMatrix = new ItemStack[gridSize][gridSize];
            for (int y = 0; y < gridSize; y++) {
                itemMatrix[y] = Arrays.copyOfRange(ingredients, y * gridSize, gridSize + y * gridSize);
            }
            int top = 0;
            int bottom = gridSize;
            int left = 0;
            int right = gridSize;
            topCheck:
            for (; top < gridSize; top++) {
                for (ItemStack stack : itemMatrix[top]) {
                    if (stack != null) break topCheck;
                }
            }
            bottomCheck:
            for (; bottom > 0; bottom--) {
                for (ItemStack stack : itemMatrix[bottom - 1]) {
                    if (stack != null) break bottomCheck;
                }
            }
            if (top > bottom)
                return new MatrixData(ingredients, new ItemStack[0], 0, 0, gridSize, 0, 0); // No item inside the grid, do not do further calculations!
            itemMatrix = Arrays.copyOfRange(itemMatrix, top, bottom);
            leftCheck:
            for (; left < gridSize; left++) {
                for (ItemStack[] row : itemMatrix) {
                    if (row[left] != null) break leftCheck;
                }
            }
            rightCheck:
            for (; right > 0; right--) {
                for (ItemStack[] row : itemMatrix) {
                    if (row[right - 1] != null) break rightCheck;
                }
            }
            var width = right > left ? right - left : 0; // It should already be caught by the (top > bottom) check, but just make sure.
            var flatList = new ItemStack[itemMatrix.length * width];
            for (int i = 0; i < itemMatrix.length; i++) {
                System.arraycopy(itemMatrix[i], left, flatList, i*width, width);
            }
            return new MatrixData(ingredients, flatList, itemMatrix.length, width, gridSize, left, top);
        }

        @Override
        public String toString() {
            return "MatrixData{" +
                    "matrix=" + Arrays.toString(matrix) +
                    ", height=" + height +
                    ", width=" + width +
                    '}';
        }
    }

}