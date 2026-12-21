package me.wolfyscript.customcrafting.recipebook;

import com.wolfyscript.utilities.bukkit.world.items.reference.BukkitStackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import com.wolfyscript.utilities.bukkit.world.items.reference.WolfyUtilsStackIdentifier;
import com.wolfyscript.utilities.json.jackson.MissingImplementationException;
import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.recipebook.Category;
import me.wolfyscript.customcrafting.configs.recipebook.CategoryFilter;
import me.wolfyscript.customcrafting.data.cache.CacheEliteCraftingTable;
import me.wolfyscript.customcrafting.recipes.AbstractRecipeShaped;
import me.wolfyscript.customcrafting.recipes.AbstractRecipeShapeless;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipeAnvil;
import me.wolfyscript.customcrafting.recipes.CustomRecipeBrewing;
import me.wolfyscript.customcrafting.recipes.CustomRecipeCauldron;
import me.wolfyscript.customcrafting.recipes.CustomRecipeCooking;
import me.wolfyscript.customcrafting.recipes.CustomRecipeGrindstone;
import me.wolfyscript.customcrafting.recipes.CustomRecipeSmithing;
import me.wolfyscript.customcrafting.recipes.CustomRecipeStonecutter;
import me.wolfyscript.customcrafting.recipes.RecipeType;
import me.wolfyscript.customcrafting.recipes.conditions.AdvancedWorkbenchCondition;
import me.wolfyscript.customcrafting.recipes.conditions.Conditions;
import me.wolfyscript.customcrafting.recipes.conditions.EliteWorkbenchCondition;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import me.wolfyscript.customcrafting.recipes.items.Result;
import me.wolfyscript.customcrafting.registry.RegistryRecipes;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.JsonNode;
import me.wolfyscript.utilities.util.NamespacedKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.stream.Stream;

/**
 * Resolves the recipes and item alternatives available in the recipe book.
 * The index is accessed on the primary server thread.
 *
 * @since 4.19.1.4-ELY
 */
public final class RecipeBookIndex {

    private static final Set<Material> POTION_BASES = Set.of(Material.POTION, Material.SPLASH_POTION, Material.LINGERING_POTION);
    private static final List<String> ITEM_ID_PROPERTIES = List.of("id", "item", "itemKey", "name", "script");
    private static final Comparator<CustomRecipe<?>> RECIPE_ORDER = Comparator
            .comparing((CustomRecipe<?> recipe) -> recipe.getPriority()).thenComparing(CustomRecipe::getNamespacedKey);

    private final CustomCrafting plugin;
    private final MinecraftNames minecraftNames;
    private final Map<NamespacedKey, RecipeItems> entries = new HashMap<>();
    private final Map<StackReference, List<String>> searchTerms = new IdentityHashMap<>();
    private final Map<StackReference, List<String>> resultNames = new IdentityHashMap<>();
    private final ItemCandidates inputs = new ItemCandidates();
    private final ItemCandidates outputs = new ItemCandidates();
    private long revision = -1;
    private boolean lookupIndexed;

    public RecipeBookIndex(CustomCrafting plugin) {
        this.plugin = plugin;
        this.minecraftNames = new MinecraftNames(plugin);
    }

    public void invalidate() {
        clearIndex();
        minecraftNames.reload();
    }

    public boolean visible(Player player, CustomRecipe<?> recipe, @Nullable CacheEliteCraftingTable table) {
        return recipe != null && registry().get(recipe.getNamespacedKey()) == recipe
                && hasRecipeAccess(player, recipe) && (table == null || compatible(recipe, table))
                && items(recipe).hasVisibleOutput(player);
    }

    static boolean hasRecipeAccess(Player player, CustomRecipe<?> recipe) {
        return !recipe.isHidden() && !recipe.isDisabled() && recipe.checkCondition("permission", Conditions.Data.of(player));
    }

    public boolean compatible(CustomRecipe<?> recipe, CacheEliteCraftingTable table) {
        if (!(recipe instanceof CraftingRecipe<?, ?>) || table.getSettings() == null || !table.getSettings().isEnabled()) {
            return false;
        }
        NamespacedKey workbenchKey = table.getCustomItem() == null ? null : table.getCustomItem().getNamespacedKey();
        if (RecipeType.Container.ELITE_CRAFTING.isInstance(recipe)) {
            EliteWorkbenchCondition condition = recipe.getConditions().getByType(EliteWorkbenchCondition.class);
            if (condition != null && !condition.getEliteWorkbenches().contains(workbenchKey)) {
                return false;
            }
        } else if (!RecipeType.Container.CRAFTING.isInstance(recipe) || !table.isAdvancedCraftingRecipes()
                || (recipe.getConditions().has(AdvancedWorkbenchCondition.KEY)
                    && !Objects.equals(workbenchKey, CustomCrafting.ADVANCED_WORKBENCH)
                    && !Objects.equals(workbenchKey, CustomCrafting.ADVANCED_CRAFTING_TABLE))) {
            return false;
        }
        int gridSize = table.getCurrentGridSize();
        return switch (recipe) {
            case AbstractRecipeShaped<?, ?> shaped -> {
                AbstractRecipeShaped<?, ?>.Shape shape = shaped.getInternalShape();
                yield shape != null && fitsShape(gridSize, shape.getWidth(), shape.getHeight(), shaped.isKeepShapeAsIs());
            }
            case AbstractRecipeShapeless<?, ?> shapeless -> shapeless.getIngredients().stream()
                    .filter(ingredient -> !ingredient.isAllowEmpty()).count() <= gridSize * gridSize;
            default -> false;
        };
    }

    static boolean fitsShape(int gridSize, int width, int height, boolean keepShapeAsIs) {
        return keepShapeAsIs ? width == gridSize && height == gridSize : width <= gridSize && height <= gridSize;
    }

    public List<CustomRecipe<?>> lookup(Player player, ItemStack item, boolean uses, @Nullable CacheEliteCraftingTable table) {
        if (item == null || item.getType().isAir()) {
            return List.of();
        }
        refreshRegistryRevision();
        buildLookupIndex();
        ItemCandidates candidates = uses ? inputs : outputs;
        return candidates.recipes(item.getType())
                .filter(recipe -> visible(player, recipe, table))
                .filter(recipe -> items(recipe).matches(player, item, uses, recipe.isCheckNBT()))
                .sorted(RECIPE_ORDER)
                .toList();
    }

    public List<CustomRecipe<?>> search(Player player, RecipeQuery query, @Nullable Category category,
                                        @Nullable CategoryFilter filter, @Nullable CacheEliteCraftingTable table) {
        refreshRegistryRevision();
        Stream<CustomRecipe<?>> candidates;
        if (category != null) {
            candidates = categoryMatches(category, query) ? category.getRecipes(player, filter, table).stream() : Stream.empty();
        } else if (query.category().isEmpty() && filter == null) {
            candidates = registry().getAvailable().stream();
        } else {
            candidates = plugin.getConfigHandler().getRecipeBookConfig().getCategories().values().stream()
                    .filter(option -> categoryMatches(option, query))
                    .flatMap(option -> option.getRecipes(player, filter, table).stream())
                    .distinct();
        }
        return candidates.filter(recipe -> visible(player, recipe, table))
                .filter(recipe -> matchesQuery(player, recipe, query))
                .toList();
    }

    private boolean categoryMatches(Category category, RecipeQuery query) {
        if (query.category().isEmpty()) {
            return true;
        }
        String name = Objects.requireNonNullElse(category.getName(), "");
        String title = Objects.requireNonNullElse(category.getTitle(), "");
        String displayName = name.contains("§") ? name : plugin.getApi().getLanguageAPI().replaceKeys(name);
        String displayTitle = plugin.getApi().getLanguageAPI().replaceKeys(title);
        return query.matchesCategory(category.getId(), displayName, displayTitle);
    }

    private boolean matchesQuery(Player player, CustomRecipe<?> recipe, RecipeQuery query) {
        RecipeItems items = items(recipe);
        return query.matchesContent(
                result -> matchesResultName(items, player, result),
                ingredient -> matchesTerms(items.inputs(), items.anyPotionInput(), player, ingredient)
        );
    }

    boolean matchesResultName(RecipeItems items, Player player, String query) {
        return items.outputs().stream().filter(reference -> canViewItem(reference, player))
                .anyMatch(reference -> resultNames.computeIfAbsent(reference, this::describeResultName).stream().anyMatch(name -> name.contains(query)))
                || (items.anyPotionOutput() && POTION_BASES.stream()
                .flatMap(this::localizedNames).anyMatch(name -> name.contains(query)));
    }

    private List<String> describeResultName(StackReference reference) {
        ItemStack item = referencedStack(reference);
        if (item == null || item.isEmpty()) return List.of();
        ItemMeta meta = item.getItemMeta();
        Component name = meta == null ? null : meta.displayName();
        if (isEmptyName(name) && meta != null) name = meta.itemName();
        if (isEmptyName(name)) {
            return localizedNames(item.getType()).toList();
        }
        TranslatableComponent translated = soleTranslation(name);
        if (translated != null) {
            if (translated.key().equals(item.translationKey())) {
                return localizedNames(item.getType()).toList();
            }
            List<String> knownNames = nameTerms(minecraftNames.namesForKey(translated.key())).toList();
            if (!knownNames.isEmpty()) return knownNames;
            String fallback = translated.fallback();
            return fallback == null ? List.of() : nameTerms(fallback).toList();
        }
        return nameTerms(PlainTextComponentSerializer.builder()
                .flattener(ComponentFlattener.textOnly()).build().serialize(name)).toList();
    }

    private static @Nullable TranslatableComponent soleTranslation(Component name) {
        if (name instanceof TranslatableComponent translated && translated.arguments().isEmpty()
                && translated.children().stream().allMatch(RecipeBookIndex::isEmptyName)) {
            return translated;
        }
        if (name instanceof TextComponent text && text.content().isBlank()) {
            List<Component> children = text.children().stream().filter(child -> !isEmptyName(child)).toList();
            if (children.size() == 1) return soleTranslation(children.getFirst());
        }
        return null;
    }

    private static boolean isEmptyName(@Nullable Component name) {
        return name == null || name instanceof TextComponent text && text.content().isBlank()
                && text.children().stream().allMatch(RecipeBookIndex::isEmptyName);
    }

    private Stream<String> localizedNames(Material material) {
        return nameTerms(minecraftNames.terms(material));
    }

    private static Stream<String> nameTerms(String names) {
        return Arrays.stream(names.split("\t")).map(RecipeQuery::normalize).filter(term -> !term.isEmpty());
    }

    private boolean matchesTerms(List<StackReference> choices, boolean anyPotion, Player player, String query) {
        return choices.stream().filter(reference -> canViewItem(reference, player))
                .anyMatch(reference -> searchTerms.computeIfAbsent(reference, this::describe).stream().anyMatch(term -> term.contains(query)))
                || (anyPotion && POTION_BASES.stream().flatMap(material -> materialTerms(material))
                    .anyMatch(term -> RecipeQuery.normalize(term).contains(query)));
    }

    private List<String> describe(StackReference reference) {
        return Stream.concat(identifier(reference).stream().flatMap(this::identifierTerms), referencedStackTerms(reference))
                .map(RecipeQuery::normalize).filter(term -> !term.isEmpty()).distinct().toList();
    }

    private Stream<String> referencedStackTerms(StackReference reference) {
        ItemStack item = referencedStack(reference);
        if (item == null || item.getType().isAir()) {
            return Stream.empty();
        }
        ItemMeta meta = item.getItemMeta();
        Stream<String> names = meta == null ? Stream.empty() : Stream.of(meta.displayName(), meta.itemName())
                .filter(Objects::nonNull).map(PlainTextComponentSerializer.plainText()::serialize);
        return Stream.concat(materialTerms(item.getType()), names);
    }

    private ItemStack referencedStack(StackReference reference) {
        try {
            return reference.referencedStack();
        } catch (RuntimeException | LinkageError ex) {
            plugin.getLogger().log(Level.FINE, "Failed to get the stack for recipe book search", ex);
            return null;
        }
    }

    private Stream<String> materialTerms(Material material) {
        return Stream.of(material.getKey().toString(), material.name().replace('_', ' '), minecraftNames.terms(material));
    }

    private Stream<String> identifierTerms(StackIdentifier identifier) {
        return switch (identifier) {
            case BukkitStackIdentifier ignored -> Stream.empty();
            case WolfyUtilsStackIdentifier custom -> Stream.of(custom.itemKey().toString());
            default -> externalIdentifierTerms(identifier);
        };
    }

    private Stream<String> externalIdentifierTerms(StackIdentifier identifier) {
        // Use the registered identifier's serialized identity without depending on optional plugin APIs.
        try {
            JsonNode fields = plugin.getApi().getJacksonMapperUtil().getGlobalMapper().valueToTree(identifier);
            String source = identifier.getNamespacedKey().getKey();
            return ITEM_ID_PROPERTIES.stream().map(fields::path).filter(JsonNode::isValueNode).filter(field -> !field.isNull())
                    .map(JsonNode::asText).flatMap(id -> Stream.of(id, source + ":" + id));
        } catch (IllegalArgumentException | LinkageError ex) {
            plugin.getLogger().log(Level.FINE, "Failed to read the item ID for recipe book search", ex);
            return Stream.empty();
        }
    }

    private static Optional<StackIdentifier> identifier(StackReference reference) {
        try {
            return reference.identifier();
        } catch (MissingImplementationException | LinkageError ex) {
            return Optional.empty();
        }
    }

    /** @since 4.19.1.4-ELY */
    public static boolean canViewItem(StackReference reference, Player player) {
        return identifier(reference).filter(identifier -> identifier.permission().map(player::hasPermission).orElse(true)).isPresent();
    }

    private RegistryRecipes registry() {
        return plugin.getRegistries().getRecipes();
    }

    private void refreshRegistryRevision() {
        long current = registry().getRevision();
        if (revision != current) {
            clearIndex();
            revision = current;
        }
    }

    private void clearIndex() {
        entries.clear();
        searchTerms.clear();
        resultNames.clear();
        inputs.clear();
        outputs.clear();
        lookupIndexed = false;
    }

    private void buildLookupIndex() {
        if (lookupIndexed) {
            return;
        }
        RegistryRecipes registry = registry();
        for (CustomRecipe<?> recipe : registry.values()) {
            if (registry.isUnavailable(recipe.getNamespacedKey())) {
                continue;
            }
            RecipeItems items = items(recipe);
            inputs.add(recipe, items.inputs(), items.anyPotionInput());
            outputs.add(recipe, items.outputs(), items.anyPotionOutput());
        }
        lookupIndexed = true;
    }

    private RecipeItems items(CustomRecipe<?> recipe) {
        refreshRegistryRevision();
        return entries.computeIfAbsent(recipe.getNamespacedKey(), ignored -> RecipeItems.of(recipe));
    }

    static Stream<StackReference> choices(Stream<? extends Ingredient> ingredients) {
        return ingredients.filter(Objects::nonNull).flatMap(Ingredient::choicesStream);
    }

    static Stream<StackReference> inputs(CustomRecipe<?> recipe) {
        return choices(switch (recipe) {
            case CraftingRecipe<?, ?> crafting -> crafting.getIngredients().stream();
            case CustomRecipeCooking<?, ?> cooking -> Stream.of(cooking.getSource());
            case CustomRecipeStonecutter stonecutter -> Stream.of(stonecutter.getSource());
            case CustomRecipeAnvil anvil -> Stream.of(anvil.getInputLeft(), anvil.getInputRight());
            case CustomRecipeGrindstone grindstone -> Stream.of(grindstone.getInputTop(), grindstone.getInputBottom());
            case CustomRecipeSmithing smithing -> Stream.of(smithing.getTemplate(), smithing.getBase(), smithing.getAddition());
            case CustomRecipeBrewing brewing -> Stream.of(brewing.getIngredient(), brewing.getAllowedItems());
            case CustomRecipeCauldron cauldron -> cauldron.getIngredients().stream();
            default -> Stream.empty();
        });
    }

    static Stream<StackReference> outputs(CustomRecipe<?> recipe) {
        if (recipe instanceof CustomRecipeBrewing brewing && brewing.getResult().isEmpty()) {
            return brewing.getAllowedItems().choicesStream();
        }
        Stream<StackReference> main = recipe.recipeBookStacks().stream();
        if (recipe instanceof CustomRecipeCauldron cauldron) {
            return Stream.concat(main, Arrays.stream(cauldron.getAdditionalResults()).filter(Objects::nonNull).flatMap(Result::choicesStream));
        }
        return main;
    }

    private static boolean isBareMaterial(StackReference reference) {
        return identifier(reference).orElse(null) instanceof BukkitStackIdentifier bukkit
                && bukkit.stack() != null && !bukkit.stack().hasItemMeta();
    }

    private static boolean isVanillaPotion(ItemStack item) {
        if (!POTION_BASES.contains(item.getType())) return false;
        if (!item.hasItemMeta()) return true;
        if (!(item.getItemMeta() instanceof PotionMeta potion) || !potion.getPersistentDataContainer().isEmpty()) return false;
        // A brewed vanilla potion has base potion data but no additional item metadata.
        ItemStack copy = item.clone();
        potion.setBasePotionType(null);
        return copy.setItemMeta(potion) && !copy.hasItemMeta();
    }

    record RecipeItems(List<StackReference> inputs, List<StackReference> outputs, boolean anyPotionInput, boolean anyPotionOutput) {

        static RecipeItems of(CustomRecipe<?> recipe) {
            boolean anyPotionInput = recipe instanceof CustomRecipeBrewing brewing && brewing.getAllowedItems().isEmpty();
            return new RecipeItems(RecipeBookIndex.inputs(recipe).distinct().toList(), RecipeBookIndex.outputs(recipe).distinct().toList(),
                    anyPotionInput, anyPotionInput && recipe.getResult().isEmpty());
        }

        boolean matches(Player player, ItemStack item, boolean uses, boolean exactInput) {
            List<StackReference> references = uses ? inputs : outputs;
            boolean implicitPotions = uses ? anyPotionInput : anyPotionOutput;
            boolean vanillaPotion = isVanillaPotion(item);
            boolean customized = item.hasItemMeta() && !vanillaPotion;
            boolean exact = !uses || exactInput || customized;
            return (implicitPotions && vanillaPotion) || references.stream()
                    .filter(reference -> canViewItem(reference, player))
                    .filter(reference -> !customized || !isBareMaterial(reference))
                    .anyMatch(reference -> reference.matches(item, exact, true));
        }

        boolean hasVisibleOutput(Player player) {
            return anyPotionOutput || outputs.isEmpty() || outputs.stream().anyMatch(reference -> canViewItem(reference, player));
        }
    }

    static final class ItemCandidates {

        private final Map<Material, Set<CustomRecipe<?>>> byMaterial = new EnumMap<>(Material.class);
        private final Set<CustomRecipe<?>> dynamic = new HashSet<>();

        void add(CustomRecipe<?> recipe, List<StackReference> references, boolean anyPotion) {
            if (anyPotion) {
                POTION_BASES.forEach(material -> addMaterial(material, recipe));
            }
            for (StackReference reference : references) {
                StackIdentifier identifier = identifier(reference).orElse(null);
                if (identifier instanceof BukkitStackIdentifier bukkit && bukkit.stack() != null) {
                    addMaterial(bukkit.stack().getType(), recipe);
                } else if (identifier != null) {
                    addDynamic(recipe);
                }
            }
        }

        Stream<CustomRecipe<?>> recipes(Material material) {
            return Stream.concat(byMaterial.getOrDefault(material, Set.of()).stream(), dynamic.stream()).distinct();
        }

        void clear() {
            byMaterial.clear();
            dynamic.clear();
        }

        void addMaterial(Material material, CustomRecipe<?> recipe) {
            byMaterial.computeIfAbsent(material, ignored -> new HashSet<>()).add(recipe);
        }

        void addDynamic(CustomRecipe<?> recipe) {
            dynamic.add(recipe);
        }
    }
}
