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

package me.wolfyscript.customcrafting.registry;

import com.google.common.base.Preconditions;
import com.wolfyscript.utilities.bukkit.world.items.reference.BukkitStackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.WolfyUtilsStackIdentifier;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.ICustomVanillaRecipe;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.JsonNode;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.node.ObjectNode;
import me.wolfyscript.utilities.api.WolfyUtilCore;
import me.wolfyscript.utilities.api.inventory.custom_items.CustomItem;
import me.wolfyscript.utilities.util.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.CraftingRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.SmithingRecipe;
import org.bukkit.inventory.SmithingTransformRecipe;
import org.bukkit.inventory.StonecuttingRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.recipe.CookingBookCategory;
import org.bukkit.inventory.recipe.CraftingBookCategory;

import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Keeps the Bukkit recipes of CustomCrafting in sync with the custom recipes.
 * <p>
 * Every call to {@code Bukkit.addRecipe}/{@code Bukkit.removeRecipe} makes the server reload the
 * resources of all online players. This class therefore stores a signature of everything that is
 * registered in Bukkit and only touches Bukkit when the signature of a recipe actually changed.
 * <p>
 * All methods must be called on the primary thread.
 */
public final class BukkitRecipeSynchronizer {

    private static final int DIFF_CONTEXT_LENGTH = 200;
    private static final int DIFF_MIDDLE_LENGTH = 1500;

    private final CustomCrafting customCrafting;
    private final Map<NamespacedKey, List<BukkitRecipeSignature>> registeredRecipes = new HashMap<>();
    private final Set<Class<?>> warnedUnknownTypes = new HashSet<>();
    private final Set<Material> warnedReferenceKeyTypes = new HashSet<>();
    private boolean active;

    BukkitRecipeSynchronizer(CustomCrafting customCrafting) {
        this.customCrafting = customCrafting;
    }

    /**
     * @return Whether the synchronizer is active and registers Bukkit recipes.
     */
    public boolean isActive() {
        return active;
    }

    /**
     * Activates the synchronizer and registers the Bukkit recipes of all recipes of the recipe registry.
     * <p>
     * Bukkit recipes must not be registered before all plugins finished loading, because items of other
     * plugins may change while those plugins start. For example PlaceholderAPI resolves placeholders only
     * after its expansions are loaded, so items built before that contain the raw placeholders.
     * <p>
     * This must be called on the primary thread.
     */
    public void activate() {
        checkPrimaryThread();
        if (active) {
            return;
        }
        active = true;
        customCrafting.getLogger().info("Registering bukkit recipes after plugins finished loading");
        sync(customCrafting.getRegistries().getRecipes().values());
    }

    /**
     * Synchronizes the Bukkit recipes with the passed recipes.
     * Recipes that are not an {@link ICustomVanillaRecipe}, disabled, or unavailable are removed from Bukkit.
     * This treats the passed recipes as the full target state, so recipes that are not part of it are removed as well.
     * <p>
     * Does nothing until the synchronizer is {@link #activate() activated}.
     *
     * @param recipes All recipes that should be registered in Bukkit.
     * @return The result of the synchronization.
     */
    public SyncResult sync(Collection<CustomRecipe<?>> recipes) {
        checkPrimaryThread();
        if (!active) {
            return new SyncResult(0, 0, 0, 0, 0);
        }
        long start = System.nanoTime();
        Map<NamespacedKey, BuiltRecipe> target = new LinkedHashMap<>();
        for (CustomRecipe<?> recipe : recipes) {
            if (!(recipe instanceof ICustomVanillaRecipe<?> vanilla) || recipe.isDisabled()) {
                continue;
            }
            BuiltRecipe builtRecipe = build(recipe.getNamespacedKey(), vanilla);
            if (builtRecipe != null) {
                target.put(recipe.getNamespacedKey(), builtRecipe);
            }
        }

        int added = 0;
        int removed = 0;
        int changed = 0;
        int unchanged = 0;

        List<NamespacedKey> toRemove = registeredRecipes.keySet().stream().filter(key -> !target.containsKey(key)).toList();
        for (NamespacedKey key : toRemove) {
            unregister(key);
            removed++;
        }

        for (Map.Entry<NamespacedKey, BuiltRecipe> entry : target.entrySet()) {
            NamespacedKey key = entry.getKey();
            BuiltRecipe builtRecipe = entry.getValue();
            List<BukkitRecipeSignature> current = registeredRecipes.get(key);
            if (current == null) {
                register(key, builtRecipe);
                added++;
            } else if (current.equals(builtRecipe.signatures())) {
                unchanged++;
            } else {
                logChanges(key, current, builtRecipe.signatures());
                unregister(key);
                register(key, builtRecipe);
                changed++;
            }
        }

        long time = (System.nanoTime() - start) / 1_000_000;
        customCrafting.getLogger().info(String.format("Synced bukkit recipes: +%d -%d ~%d =%d in %d ms", added, removed, changed, unchanged, time));
        return new SyncResult(added, removed, changed, unchanged, time);
    }

    /**
     * Synchronizes the Bukkit recipes of the passed recipe only.
     * All other recipes that are registered in Bukkit are left untouched.
     * <p>
     * Does nothing until the synchronizer is {@link #activate() activated}.
     *
     * @param recipe The recipe to synchronize.
     */
    public void sync(CustomRecipe<?> recipe) {
        checkPrimaryThread();
        if (!active) {
            return;
        }
        NamespacedKey key = recipe.getNamespacedKey();
        if (!(recipe instanceof ICustomVanillaRecipe<?> vanilla) || recipe.isDisabled()) {
            if (registeredRecipes.containsKey(key)) {
                unregister(key);
            }
            return;
        }
        BuiltRecipe builtRecipe = build(key, vanilla);
        if (builtRecipe == null) {
            if (registeredRecipes.containsKey(key)) {
                unregister(key);
            }
            return;
        }
        List<BukkitRecipeSignature> current = registeredRecipes.get(key);
        if (current == null) {
            register(key, builtRecipe);
        } else if (!current.equals(builtRecipe.signatures())) {
            logChanges(key, current, builtRecipe.signatures());
            unregister(key);
            register(key, builtRecipe);
        }
    }

    /**
     * Removes the Bukkit recipes of the specified recipe, if they were registered by this synchronizer.
     * Recipes that are not tracked (e.g. left behind by an older version) are removed by their
     * placeholder and display keys.
     * <p>
     * Until the synchronizer is {@link #activate() activated}, nothing is registered in Bukkit, so only
     * the tracked state is dropped.
     *
     * @param key The key of the recipe.
     */
    public void remove(NamespacedKey key) {
        checkPrimaryThread();
        if (!active) {
            registeredRecipes.remove(key);
            return;
        }
        unregister(key);
    }

    private void checkPrimaryThread() {
        Preconditions.checkState(Bukkit.isPrimaryThread(), "Bukkit recipes can only be synchronized on the primary thread!");
    }

    private BuiltRecipe build(NamespacedKey key, ICustomVanillaRecipe<?> vanilla) {
        try {
            List<Recipe> recipes = vanilla.createBukkitRecipes();
            List<BukkitRecipeSignature> signatures = new ArrayList<>(recipes.size());
            for (Recipe recipe : recipes) {
                BukkitRecipeSignature signature = signatureOf(recipe);
                if (signature != null) {
                    signatures.add(signature);
                }
            }
            if (signatures.isEmpty()) {
                return null;
            }
            return new BuiltRecipe(recipes, List.copyOf(signatures));
        } catch (Exception ex) {
            customCrafting.getLogger().warning(String.format("Failed to build bukkit recipes for '%s': %s", key, ex.getMessage()));
            return null;
        }
    }

    private void register(NamespacedKey key, BuiltRecipe builtRecipe) {
        for (Recipe recipe : builtRecipe.recipes()) {
            if (!(recipe instanceof Keyed keyed)) {
                continue;
            }
            try {
                // A recipe with the same key may have been left behind by older code.
                if (Bukkit.getRecipe(keyed.getKey()) != null) {
                    Bukkit.removeRecipe(keyed.getKey());
                }
                if (!Bukkit.addRecipe(recipe)) {
                    customCrafting.getLogger().warning(String.format("Didn't add recipe '%s' to Bukkit! Most likely already exists!", keyed.getKey()));
                }
            } catch (Exception ex) {
                customCrafting.getLogger().warning(String.format("Failed to add recipe '%s' to Bukkit: %s", keyed.getKey(), ex.getMessage()));
            }
        }
        registeredRecipes.put(key, builtRecipe.signatures());
    }

    private void unregister(NamespacedKey key) {
        List<BukkitRecipeSignature> signatures = registeredRecipes.remove(key);
        if (signatures != null) {
            signatures.forEach(signature -> Bukkit.removeRecipe(signature.key()));
        } else {
            // Not tracked by this synchronizer, e.g. registered by older code. Remove the known keys.
            Bukkit.removeRecipe(ICustomVanillaRecipe.toPlaceholder(key).bukkit());
            Bukkit.removeRecipe(ICustomVanillaRecipe.toDisplayKey(key).bukkit());
        }
    }

    private BukkitRecipeSignature signatureOf(Recipe recipe) {
        if (!(recipe instanceof Keyed keyed)) {
            customCrafting.getLogger().warning(String.format("Cannot synchronize bukkit recipe of type '%s': it is not keyed", recipe.getClass().getName()));
            return null;
        }
        org.bukkit.NamespacedKey key = keyed.getKey();
        if (recipe instanceof ShapedRecipe shapedRecipe) {
            Map<Character, ChoiceSignature> ingredients = new HashMap<>();
            shapedRecipe.getChoiceMap().forEach((character, choice) -> ingredients.put(character, choiceSignature(choice)));
            return new ShapedSignature(key, itemKey(shapedRecipe.getResult()), shapedRecipe.getGroup(), shapedRecipe.getCategory(),
                List.of(shapedRecipe.getShape()), ingredients);
        }
        if (recipe instanceof ShapelessRecipe shapelessRecipe) {
            List<ChoiceSignature> ingredients = shapelessRecipe.getChoiceList().stream().map(this::choiceSignature).toList();
            return new ShapelessSignature(key, itemKey(shapelessRecipe.getResult()), shapelessRecipe.getGroup(), shapelessRecipe.getCategory(), ingredients);
        }
        if (recipe instanceof CookingRecipe<?> cookingRecipe) {
            return new CookingSignature(recipe.getClass(), key, itemKey(cookingRecipe.getResult()), choiceSignature(cookingRecipe.getInputChoice()),
                cookingRecipe.getExperience(), cookingRecipe.getCookingTime(), cookingRecipe.getGroup(), cookingRecipe.getCategory());
        }
        if (recipe instanceof StonecuttingRecipe stonecuttingRecipe) {
            return new StonecuttingSignature(key, itemKey(stonecuttingRecipe.getResult()), choiceSignature(stonecuttingRecipe.getInputChoice()), stonecuttingRecipe.getGroup());
        }
        if (recipe instanceof SmithingTransformRecipe transformRecipe) {
            return new SmithingTransformSignature(key, itemKey(transformRecipe.getResult()), choiceSignature(transformRecipe.getTemplate()),
                choiceSignature(transformRecipe.getBase()), choiceSignature(transformRecipe.getAddition()));
        }
        if (recipe instanceof SmithingRecipe smithingRecipe) {
            return new SmithingSignature(key, itemKey(smithingRecipe.getResult()), choiceSignature(smithingRecipe.getBase()), choiceSignature(smithingRecipe.getAddition()));
        }
        if (warnedUnknownTypes.add(recipe.getClass())) {
            customCrafting.getLogger().warning(String.format("Unknown bukkit recipe type '%s'; tracking it by type, key, and result only", recipe.getClass().getName()));
        }
        return new UnknownSignature(recipe.getClass(), key, resultOf(recipe));
    }

    private ItemKey resultOf(Recipe recipe) {
        if (recipe instanceof CraftingRecipe craftingRecipe) {
            return itemKey(craftingRecipe.getResult());
        }
        if (recipe instanceof CookingRecipe<?> cookingRecipe) {
            return itemKey(cookingRecipe.getResult());
        }
        if (recipe instanceof StonecuttingRecipe stonecuttingRecipe) {
            return itemKey(stonecuttingRecipe.getResult());
        }
        if (recipe instanceof SmithingRecipe smithingRecipe) {
            return itemKey(smithingRecipe.getResult());
        }
        return null;
    }

    /**
     * Builds the key that represents an item inside the recipe signatures.
     * <p>
     * Vanilla items and CustomItems are compared by their full stack, so changing them is noticed. Items of other
     * plugins are compared by the item they reference instead, because their stacks are not stable: they may contain
     * placeholders that are only resolved while players are online, so the same item is built differently depending
     * on the online players.
     *
     * @param itemStack The item to build the key for.
     * @return The key of the item, or null if the stack is null.
     */
    private ItemKey itemKey(ItemStack itemStack) {
        if (itemStack == null) {
            return null;
        }
        ItemStack stack = itemStack.clone();
        // CustomItems are checked first: their stacks can also be recognized by the parser of the wrapped plugin.
        if (!stack.hasItemMeta() || CustomItem.getByItemStack(stack) != null) {
            return new StackItemKey(stack);
        }
        try {
            StackIdentifier identifier = WolfyUtilCore.getInstance().getRegistries().getStackIdentifierParsers().parseIdentifier(stack);
            if (identifier instanceof BukkitStackIdentifier || identifier instanceof WolfyUtilsStackIdentifier) {
                return new StackItemKey(stack);
            }
            return new ReferenceItemKey(identifier.getNamespacedKey().toString(), stack.getAmount(), referenceData(identifier));
        } catch (RuntimeException ex) {
            if (warnedReferenceKeyTypes.add(stack.getType())) {
                customCrafting.getLogger().warning(String.format("Failed to build a reference key for item '%s'; comparing the built stack instead: %s", stack.getType(), ex.getMessage()));
            }
            return new StackItemKey(stack);
        }
    }

    /**
     * Serializes the identifier of an item to its own data, so only the reference and not the built item is compared.
     * Placeholders, lore, and display names of the built item do not take part in the comparison.
     */
    private Map<String, String> referenceData(StackIdentifier identifier) {
        JsonNode node = customCrafting.getApi().getJacksonMapperUtil().getGlobalMapper().valueToTree(identifier);
        Map<String, String> data = new LinkedHashMap<>();
        if (node instanceof ObjectNode objectNode) {
            objectNode.fields().forEachRemaining(entry -> {
                if (!entry.getKey().equals("key")) {
                    data.put(entry.getKey(), entry.getValue().toString());
                }
            });
        } else if (!node.isNull()) {
            data.put("value", node.toString());
        }
        return Map.copyOf(data);
    }

    private ChoiceSignature choiceSignature(RecipeChoice choice) {
        if (choice == null) {
            return new ChoiceSignature("empty", List.of(), List.of());
        }
        if (choice instanceof RecipeChoice.ExactChoice exactChoice) {
            return new ChoiceSignature("exact", exactChoice.getChoices().stream().map(this::itemKey).toList(), List.of());
        }
        if (choice instanceof RecipeChoice.MaterialChoice materialChoice) {
            return new ChoiceSignature("material", List.of(), List.copyOf(materialChoice.getChoices()));
        }
        ItemStack itemStack = choice.getItemStack();
        return new ChoiceSignature(choice.getClass().getName(), itemStack != null ? List.of(itemKey(itemStack)) : List.of(), List.of());
    }

    private void logChanges(NamespacedKey key, List<BukkitRecipeSignature> previous, List<BukkitRecipeSignature> updated) {
        List<String> groups = new ArrayList<>();
        Map<String, String> details = new LinkedHashMap<>();
        Map<org.bukkit.NamespacedKey, BukkitRecipeSignature> previousByKey = indexByKey(previous);
        Map<org.bukkit.NamespacedKey, BukkitRecipeSignature> updatedByKey = indexByKey(updated);

        List<String> signatureChanges = new ArrayList<>();
        if (previous.size() != updated.size()) {
            signatureChanges.add("count " + previous.size() + " -> " + updated.size());
        }
        if (!previousByKey.keySet().equals(updatedByKey.keySet())) {
            signatureChanges.add("keys " + previousByKey.keySet() + " -> " + updatedByKey.keySet());
        }
        if (!signatureChanges.isEmpty()) {
            groups.add("signatures: " + String.join(", ", signatureChanges));
            details.put("signatures", String.join(", ", signatureChanges));
        }

        for (Map.Entry<org.bukkit.NamespacedKey, BukkitRecipeSignature> entry : previousByKey.entrySet()) {
            BukkitRecipeSignature updatedSignature = updatedByKey.get(entry.getKey());
            if (updatedSignature != null) {
                collectSignatureChanges(entry.getValue(), updatedSignature, groups, details);
            }
        }

        customCrafting.getLogger().info(String.format("Bukkit recipe '%s' changed: %s", key, groups.isEmpty() ? "unknown" : String.join("; ", groups)));
        if (customCrafting.getConfigHandler().getConfig().isDebug()) {
            details.forEach((field, detail) -> customCrafting.getLogger().info(String.format("Bukkit recipe '%s' change detail %s: %s", key, field, detail)));
        }
    }

    private static Map<org.bukkit.NamespacedKey, BukkitRecipeSignature> indexByKey(List<BukkitRecipeSignature> signatures) {
        Map<org.bukkit.NamespacedKey, BukkitRecipeSignature> indexed = new LinkedHashMap<>();
        for (BukkitRecipeSignature signature : signatures) {
            indexed.put(signature.key(), signature);
        }
        return indexed;
    }

    private static void collectSignatureChanges(BukkitRecipeSignature previous, BukkitRecipeSignature updated, List<String> groups, Map<String, String> details) {
        String label = signatureLabel(updated.key());
        if (previous.getClass() != updated.getClass()) {
            String change = "type " + previous.getClass().getSimpleName() + " -> " + updated.getClass().getSimpleName();
            groups.add(label + ": " + change);
            details.put(label, change);
            return;
        }
        List<String> fields = new ArrayList<>();
        for (RecordComponent component : previous.getClass().getRecordComponents()) {
            if (component.getName().equals("key")) {
                continue;
            }
            collectValueChanges(label + "." + component.getName(), readComponent(component, previous), readComponent(component, updated), fields, details);
        }
        if (!fields.isEmpty()) {
            groups.add(label + ": " + String.join(", ", fields));
        }
    }

    private static void collectValueChanges(String field, Object previousValue, Object updatedValue, List<String> fields, Map<String, String> details) {
        if (previousValue instanceof Map<?, ?> previousMap && updatedValue instanceof Map<?, ?> updatedMap) {
            Set<Object> keys = new LinkedHashSet<>(previousMap.keySet());
            keys.addAll(updatedMap.keySet());
            for (Object key : keys) {
                boolean inPrevious = previousMap.containsKey(key);
                boolean inUpdated = updatedMap.containsKey(key);
                String child = field + "['" + key + "']";
                if (inPrevious != inUpdated) {
                    fields.add(child);
                    details.put(child, describeChange(inPrevious ? previousMap.get(key) : null, inUpdated ? updatedMap.get(key) : null));
                } else {
                    collectValueChanges(child, previousMap.get(key), updatedMap.get(key), fields, details);
                }
            }
            return;
        }
        if (previousValue instanceof List<?> previousList && updatedValue instanceof List<?> updatedList) {
            if (previousList.size() != updatedList.size()) {
                fields.add(field);
                details.put(field, "count " + previousList.size() + " -> " + updatedList.size());
            }
            int size = Math.min(previousList.size(), updatedList.size());
            for (int index = 0; index < size; index++) {
                collectValueChanges(field + "[" + index + "]", previousList.get(index), updatedList.get(index), fields, details);
            }
            return;
        }
        if (previousValue instanceof ChoiceSignature previousChoice && updatedValue instanceof ChoiceSignature updatedChoice) {
            if (!previousChoice.equals(updatedChoice)) {
                fields.add(field);
                details.put(field, describeChange(previousChoice, updatedChoice));
            }
            return;
        }
        if (!Objects.equals(previousValue, updatedValue)) {
            fields.add(field);
            details.put(field, describeChange(previousValue, updatedValue));
        }
    }

    private static Object readComponent(RecordComponent component, Object record) {
        try {
            return component.getAccessor().invoke(record);
        } catch (ReflectiveOperationException ex) {
            return "<error: " + ex.getMessage() + ">";
        }
    }

    private static String signatureLabel(org.bukkit.NamespacedKey key) {
        if (ICustomVanillaRecipe.isPlaceholderRecipe(key)) {
            return "placeholder";
        }
        if (ICustomVanillaRecipe.isDisplayRecipe(key)) {
            return "display";
        }
        return key.toString();
    }

    private static String describeValue(Object value, boolean truncated) {
        if (value == null) {
            return "null";
        }
        if (value instanceof ItemKey itemKey) {
            return describeItemKey(itemKey, truncated);
        }
        if (value instanceof ChoiceSignature choice) {
            return choice.type() + " items=" + describeValue(choice.items(), truncated) + " materials=" + describeValue(choice.materials(), truncated);
        }
        if (value instanceof Collection<?> collection) {
            StringBuilder builder = new StringBuilder("[");
            boolean first = true;
            for (Object element : collection) {
                if (!first) {
                    builder.append(", ");
                }
                first = false;
                builder.append(describeValue(element, truncated));
            }
            String text = builder.append(']').toString();
            return truncated ? truncate(text) : text;
        }
        if (value instanceof Map<?, ?> map) {
            StringBuilder builder = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) {
                    builder.append(", ");
                }
                first = false;
                builder.append(entry.getKey()).append('=').append(describeValue(entry.getValue(), truncated));
            }
            String text = builder.append('}').toString();
            return truncated ? truncate(text) : text;
        }
        String text = String.valueOf(value);
        return truncated ? truncate(text) : text;
    }

    private static String describeItemKey(ItemKey itemKey, boolean truncated) {
        if (itemKey instanceof StackItemKey stackKey) {
            return describeItemStack(stackKey.stack(), truncated);
        }
        ReferenceItemKey reference = (ReferenceItemKey) itemKey;
        return "reference " + reference.identifier() + " x" + reference.amount() + " " + describeValue(reference.data(), truncated);
    }

    private static String describeItemStack(ItemStack itemStack, boolean truncated) {
        StringBuilder builder = new StringBuilder();
        builder.append(itemStack.getType()).append(" x").append(itemStack.getAmount());
        ItemMeta meta = itemStack.getItemMeta();
        if (meta != null) {
            builder.append(" meta=").append(describeMeta(meta, truncated));
        }
        String text = builder.toString();
        return truncated ? truncate(text) : text;
    }

    private static String describeMeta(ItemMeta meta, boolean truncated) {
        try {
            Method componentString = ItemMeta.class.getMethod("getAsComponentString");
            Object value = componentString.invoke(meta);
            if (value != null) {
                String text = value.toString();
                return truncated ? truncate(text) : text;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Not available on Spigot, fall back to the serialized meta below.
        }
        try {
            String text = String.valueOf(meta.serialize());
            return truncated ? truncate(text) : text;
        } catch (RuntimeException ex) {
            String text = String.valueOf(meta);
            return truncated ? truncate(text) : text;
        }
    }

    private static String truncate(String value) {
        int maxLength = 1000;
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength) + "...(" + value.length() + " chars)";
    }

    private static String describeChange(Object previousValue, Object updatedValue) {
        String previousDescription = describeValue(previousValue, false);
        String updatedDescription = describeValue(updatedValue, false);
        if (previousDescription.equals(updatedDescription)) {
            return describeIdenticalDescriptions(previousValue, updatedValue);
        }
        return describeDifference(previousDescription, updatedDescription);
    }

    private static String describeIdenticalDescriptions(Object previousValue, Object updatedValue) {
        StringBuilder builder = new StringBuilder("descriptions are identical, but objects are not equal (")
            .append(className(previousValue)).append(" / ").append(className(updatedValue)).append(')');
        if (previousValue instanceof StackItemKey previousItem && updatedValue instanceof StackItemKey updatedItem) {
            builder.append("; ").append(describeItemStackDifference(previousItem.stack(), updatedItem.stack()));
        } else if (previousValue instanceof ChoiceSignature previousChoice && updatedValue instanceof ChoiceSignature updatedChoice) {
            int sharedSize = Math.min(previousChoice.items().size(), updatedChoice.items().size());
            for (int index = 0; index < sharedSize; index++) {
                ItemKey previousItem = previousChoice.items().get(index);
                ItemKey updatedItem = updatedChoice.items().get(index);
                if (!Objects.equals(previousItem, updatedItem)) {
                    builder.append("; items[").append(index).append("] ").append(describeItemKeyDifference(previousItem, updatedItem));
                }
            }
            if (previousChoice.items().size() != updatedChoice.items().size()) {
                builder.append("; items count ").append(previousChoice.items().size()).append(" -> ").append(updatedChoice.items().size());
            }
        }
        return builder.toString();
    }

    private static String describeItemKeyDifference(ItemKey previous, ItemKey updated) {
        if (previous instanceof StackItemKey previousItem && updated instanceof StackItemKey updatedItem) {
            return describeItemStackDifference(previousItem.stack(), updatedItem.stack());
        }
        return "identifiers " + className(previous) + " / " + className(updated);
    }

    private static String className(Object value) {
        return value == null ? "null" : value.getClass().getName();
    }

    private static String describeItemStackDifference(ItemStack previous, ItemStack updated) {
        return "isSimilar=" + previous.isSimilar(updated)
            + " amounts=" + previous.getAmount() + '/' + updated.getAmount()
            + " serializeAsBytes=" + describeSerializedBytes(previous, updated);
    }

    private static String describeSerializedBytes(ItemStack previous, ItemStack updated) {
        try {
            Method serializeAsBytes = ItemStack.class.getMethod("serializeAsBytes");
            byte[] previousBytes = (byte[]) serializeAsBytes.invoke(previous);
            byte[] updatedBytes = (byte[]) serializeAsBytes.invoke(updated);
            if (Arrays.equals(previousBytes, updatedBytes)) {
                return "equal (length " + previousBytes.length + ')';
            }
            int firstDifference = firstDifferentByte(previousBytes, updatedBytes);
            return "unequal, first difference at byte " + firstDifference + " (length " + previousBytes.length + '/' + updatedBytes.length + ')';
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return "unavailable";
        }
    }

    private static int firstDifferentByte(byte[] previous, byte[] updated) {
        int sharedSize = Math.min(previous.length, updated.length);
        for (int index = 0; index < sharedSize; index++) {
            if (previous[index] != updated[index]) {
                return index;
            }
        }
        return sharedSize;
    }

    private static String describeDifference(String previous, String updated) {
        int prefixLength = commonPrefixLength(previous, updated);
        int suffixLength = commonSuffixLength(previous, updated, prefixLength);
        return "differs at char " + prefixLength
            + " (old length " + previous.length() + ", new length " + updated.length() + "): old='"
            + describeFragment(previous, prefixLength, suffixLength)
            + "' new='" + describeFragment(updated, prefixLength, suffixLength) + '\'';
    }

    private static int commonPrefixLength(String previous, String updated) {
        int maxLength = Math.min(previous.length(), updated.length());
        int index = 0;
        while (index < maxLength && previous.charAt(index) == updated.charAt(index)) {
            index++;
        }
        return index;
    }

    private static int commonSuffixLength(String previous, String updated, int prefixLength) {
        int maxLength = Math.min(previous.length(), updated.length()) - prefixLength;
        int index = 0;
        while (index < maxLength && previous.charAt(previous.length() - 1 - index) == updated.charAt(updated.length() - 1 - index)) {
            index++;
        }
        return index;
    }

    private static String describeFragment(String value, int prefixLength, int suffixLength) {
        int beforeStart = Math.max(0, prefixLength - DIFF_CONTEXT_LENGTH);
        int middleEnd = value.length() - suffixLength;
        int middleLength = Math.min(middleEnd - prefixLength, DIFF_MIDDLE_LENGTH);
        int afterEnd = Math.min(value.length(), middleEnd + DIFF_CONTEXT_LENGTH);
        return value.substring(beforeStart, prefixLength)
            + value.substring(prefixLength, prefixLength + middleLength)
            + value.substring(middleEnd, afterEnd);
    }

    /**
     * The number of Bukkit recipes that were added, removed, changed, or left unchanged during a synchronization.
     *
     * @param added     The number of added recipes.
     * @param removed   The number of removed recipes.
     * @param changed   The number of changed recipes.
     * @param unchanged The number of unchanged recipes.
     * @param timeMs    The duration of the synchronization in milliseconds.
     */
    public record SyncResult(int added, int removed, int changed, int unchanged, long timeMs) {
    }

    private record BuiltRecipe(List<Recipe> recipes, List<BukkitRecipeSignature> signatures) {
    }

    private sealed interface BukkitRecipeSignature permits ShapedSignature, ShapelessSignature, CookingSignature, StonecuttingSignature,
        SmithingSignature, SmithingTransformSignature, UnknownSignature {

        org.bukkit.NamespacedKey key();
    }

    private record ShapedSignature(org.bukkit.NamespacedKey key, ItemKey result, String group, CraftingBookCategory category,
                                   List<String> shape, Map<Character, ChoiceSignature> ingredients) implements BukkitRecipeSignature {
    }

    private record ShapelessSignature(org.bukkit.NamespacedKey key, ItemKey result, String group, CraftingBookCategory category,
                                      List<ChoiceSignature> ingredients) implements BukkitRecipeSignature {
    }

    private record CookingSignature(Class<? extends Recipe> type, org.bukkit.NamespacedKey key, ItemKey result, ChoiceSignature input,
                                    float experience, int cookingTime, String group, CookingBookCategory category) implements BukkitRecipeSignature {
    }

    private record StonecuttingSignature(org.bukkit.NamespacedKey key, ItemKey result, ChoiceSignature input,
                                         String group) implements BukkitRecipeSignature {
    }

    private record SmithingSignature(org.bukkit.NamespacedKey key, ItemKey result, ChoiceSignature base,
                                     ChoiceSignature addition) implements BukkitRecipeSignature {
    }

    private record SmithingTransformSignature(org.bukkit.NamespacedKey key, ItemKey result, ChoiceSignature template,
                                              ChoiceSignature base, ChoiceSignature addition) implements BukkitRecipeSignature {
    }

    private record UnknownSignature(Class<? extends Recipe> type, org.bukkit.NamespacedKey key,
                                    ItemKey result) implements BukkitRecipeSignature {
    }

    private sealed interface ItemKey permits StackItemKey, ReferenceItemKey {
    }

    /**
     * A vanilla item or CustomItem, compared by the full stack.
     */
    private record StackItemKey(ItemStack stack) implements ItemKey {
    }

    /**
     * An item of another plugin, compared by the identifier it references and its amount.
     */
    private record ReferenceItemKey(String identifier, int amount, Map<String, String> data) implements ItemKey {
    }

    private record ChoiceSignature(String type, List<ItemKey> items, List<Material> materials) {
    }
}
