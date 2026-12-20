package me.wolfyscript.customcrafting.recipebook;

import com.wolfyscript.utilities.bukkit.world.items.reference.BukkitStackIdentifier;
import com.wolfyscript.utilities.bukkit.world.items.reference.StackReference;
import me.wolfyscript.customcrafting.recipes.AbstractRecipeShaped;
import me.wolfyscript.customcrafting.recipes.CraftingRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipe;
import me.wolfyscript.customcrafting.recipes.CustomRecipeAnvil;
import me.wolfyscript.customcrafting.recipes.CustomRecipeBrewing;
import me.wolfyscript.customcrafting.recipes.CustomRecipeCauldron;
import me.wolfyscript.customcrafting.recipes.CustomRecipeCooking;
import me.wolfyscript.customcrafting.recipes.CustomRecipeGrindstone;
import me.wolfyscript.customcrafting.recipes.CustomRecipeSmithing;
import me.wolfyscript.customcrafting.recipes.CustomRecipeStonecutter;
import me.wolfyscript.customcrafting.recipes.items.Ingredient;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds ingredient requests from a recipe and allocates equivalent stacks from a storage snapshot.
 *
 * @since 4.19.1.4-ELY
 */
public final class IngredientAvailability {

    private record Request(int button, Ingredient ingredient, boolean anyPotion) {
        boolean optional() {
            return !anyPotion && ingredient != null && ingredient.isAllowEmpty();
        }
    }

    private record Supply(ItemStack example, List<Integer> slots, int count) {}

    private record Match(int supply, int units, int limit, boolean protectedItem, @Nullable StackReference reference) {
        int maxCopies() {
            return limit / units;
        }
    }

    /** @since 4.19.1.4-ELY */
    public enum Status { AVAILABLE, MISSING, OPTIONAL }

    /** @since 4.19.1.4-ELY */
    public enum Failure { SPACE, MISSING, PROTECTED, CONFLICT }

    /** @since 4.19.1.4-ELY */
    public record Summary(Map<Integer, Status> slots, int available, int required) {}

    /** @since 4.19.1.4-ELY */
    public record IngredientCount(@Nullable ItemStack item, int required, int missing) {}

    /** @since 4.19.1.4-ELY */
    public record MissingIngredient(@Nullable ItemStack item, int amount) {}

    /** @since 4.19.1.4-ELY */
    public record Transfer(ItemStack[] storage, ItemStack[] matrix, int copies, Failure failure) {
        private static Transfer failed(Failure failure) {
            return new Transfer(null, null, 0, failure);
        }
    }

    private final Player player;
    private final boolean protect;
    private final boolean exact;

    public IngredientAvailability(Player player, CustomRecipe<?> recipe, boolean protect) {
        this.player = player;
        this.protect = protect;
        this.exact = recipe.isCheckNBT();
    }

    /** @since 4.19.1.4-ELY */
    public Summary summarize(CustomRecipe<?> recipe, ItemStack[] storage) {
        List<Request> requests = requests(recipe);
        List<Request> required = required(requests);
        List<Supply> supplies = supplies(storage);
        AutofillPlanner.Allocation allocation = allocate(matches(required, supplies), supplies, 1, protect);
        Map<Integer, Status> slots = new HashMap<>();
        requests.stream().filter(Request::optional).forEach(request -> slots.put(request.button(), Status.OPTIONAL));
        for (int i = 0; i < required.size(); i++) {
            slots.put(required.get(i).button(), allocation.slots()[i] != null ? Status.AVAILABLE : Status.MISSING);
        }
        return new Summary(Map.copyOf(slots), allocation.count(), required.size());
    }

    /**
     * Finds the additional items needed for one set, using each inventory unit at most once.
     *
     * @since 4.19.1.4-ELY
     */
    public List<MissingIngredient> shortages(CustomRecipe<?> recipe, ItemStack[] storage) {
        return ingredientCounts(recipe, storage).stream().filter(entry -> entry.missing() > 0)
                .map(entry -> new MissingIngredient(entry.item(), entry.missing())).toList();
    }

    /**
     * Counts the required and missing items for one set of recipe alternatives.
     *
     * @since 4.19.1.4-ELY
     */
    public List<IngredientCount> ingredientCounts(CustomRecipe<?> recipe, ItemStack[] storage) {
        List<Request> required = required(requests(recipe));
        List<Supply> supplies = supplies(storage);
        List<List<Match>> matches = matches(required, supplies, true);
        AutofillPlanner.Allocation allocation = allocate(matches, supplies, 1, protect);
        int[] remaining = supplies.stream().mapToInt(Supply::count).toArray();
        for (AutofillPlanner.Option option : allocation.slots()) {
            if (option != null) remaining[option.supply()] -= option.amount();
        }

        List<IngredientCount> counts = new ArrayList<>();
        for (int i = 0; i < required.size(); i++) {
            Request request = required.get(i);
            AutofillPlanner.Option option = allocation.slots()[i];
            if (option != null) {
                Match match = matches.get(i).stream().filter(candidate -> candidate.supply() == option.supply()
                        && candidate.units() == option.amount() && (!protect || !candidate.protectedItem()))
                        .findFirst().orElseThrow();
                ItemStack item = ingredientItem(request, match.reference());
                mergeCount(counts, present(item) ? item : supplies.get(option.supply()).example(), option.amount(), 0);
                continue;
            }
            StackReference choice = request.anyPotion() ? null : preferredChoice(request.ingredient().choices());
            int shortage = request.anyPotion() ? 1 : choice != null ? choice.amount() : firstAmount(request.ingredient().choices());
            int units = shortage;
            Match partial = null;
            for (Match match : matches.get(i)) {
                if (protect && match.protectedItem() || remaining[match.supply()] <= 0) continue;
                int needed = Math.max(0, match.units() - remaining[match.supply()]);
                if (needed < shortage) {
                    shortage = needed;
                    partial = match;
                }
            }
            if (partial != null) {
                remaining[partial.supply()] -= partial.units() - shortage;
                choice = partial.reference();
                units = partial.units();
            }
            ItemStack item = ingredientItem(request, choice);
            mergeCount(counts, present(item) ? item : null, units, shortage);
        }
        return List.copyOf(counts);
    }

    private static ItemStack ingredientItem(Request request, @Nullable StackReference choice) {
        if (request.anyPotion()) return new ItemStack(Material.POTION);
        return choice == null ? null : choice.referencedStack();
    }

    private StackReference preferredChoice(List<StackReference> choices) {
        StackReference best = null;
        for (StackReference choice : choices) {
            if (choice.amount() > 0 && (best == null || choice.amount() < best.amount())
                    && RecipeBookIndex.canViewItem(choice, player)) {
                best = choice;
            }
        }
        return best;
    }

    private static int firstAmount(List<StackReference> choices) {
        return choices.stream().mapToInt(StackReference::amount).filter(amount -> amount > 0).findFirst().orElse(1);
    }

    private static void mergeCount(List<IngredientCount> counts, @Nullable ItemStack item, int required, int missing) {
        for (int i = 0; i < counts.size(); i++) {
            IngredientCount entry = counts.get(i);
            if (item != null && entry.item() != null && item.isSimilar(entry.item())) {
                counts.set(i, new IngredientCount(entry.item(), entry.required() + required, entry.missing() + missing));
                return;
            }
        }
        counts.add(new IngredientCount(item, required, missing));
    }

    /** @since 4.19.1.4-ELY */
    public Transfer transfer(CraftingRecipe<?, ?> recipe, ItemStack[] storage, ItemStack[] previous,
                             int gridSize, int inventoryLimit, boolean maximum) {
        ItemStack[] restored = restore(storage, previous, inventoryLimit);
        if (restored == null) return Transfer.failed(Failure.SPACE);

        List<Request> required = required(requests(recipe));
        if (required.isEmpty()) return Transfer.failed(Failure.CONFLICT);
        List<Supply> supplies = supplies(restored);
        List<List<Match>> matches = matches(required, supplies);
        AutofillPlanner.Allocation first = allocate(matches, supplies, 1, protect);
        if (first.count() != required.size()) {
            if (first.limited()) return Transfer.failed(Failure.CONFLICT);
            if (protect && allocate(matches, supplies, 1, false).count() == required.size()) {
                return Transfer.failed(Failure.PROTECTED);
            }
            return Transfer.failed(Failure.MISSING);
        }

        int copies = 1;
        AutofillPlanner.Allocation allocation = first;
        if (maximum) {
            int limit = matches.stream().mapToInt(options -> options.stream()
                    .filter(match -> !protect || !match.protectedItem()).mapToInt(Match::maxCopies).max().orElse(0)).min().orElse(1);
            int next = 2;
            while (next <= limit) {
                int count = next + (limit - next) / 2;
                AutofillPlanner.Allocation candidate = allocate(matches, supplies, count, protect);
                if (candidate.limited()) return Transfer.failed(Failure.CONFLICT);
                if (candidate.count() == required.size()) {
                    copies = count;
                    allocation = candidate;
                    next = count + 1;
                } else {
                    limit = count - 1;
                }
            }
        }

        ItemStack[] matrix = new ItemStack[previous.length];
        int width = recipe instanceof AbstractRecipeShaped<?, ?> shaped ? shaped.getInternalShape().getWidth() : 0;
        for (int i = 0; i < required.size(); i++) {
            int position = required.get(i).button();
            int target = width == 0 ? i : position / width * gridSize + position % width;
            if (target >= matrix.length) return Transfer.failed(Failure.CONFLICT);
            AutofillPlanner.Option option = allocation.slots()[i];
            Supply supply = supplies.get(option.supply());
            matrix[target] = supply.example().asQuantity(option.amount());
            remove(restored, supply, option.amount());
        }
        return new Transfer(restored, matrix, copies, null);
    }

    private List<List<Match>> matches(List<Request> required, List<Supply> supplies) {
        return matches(required, supplies, false);
    }

    private List<List<Match>> matches(List<Request> required, List<Supply> supplies, boolean includePartial) {
        List<List<Match>> options = new ArrayList<>();
        for (Request request : required) {
            List<StackReference> choices = request.anyPotion() ? List.of() : request.ingredient().choices();
            List<Match> matches = new ArrayList<>();
            for (int supplyIndex = 0; supplyIndex < supplies.size(); supplyIndex++) {
                Supply supply = supplies.get(supplyIndex);
                int max = includePartial ? supply.example().getMaxStackSize() : Math.min(supply.count(), supply.example().getMaxStackSize());
                if (request.anyPotion()) {
                    if (supply.example().getType() == Material.POTION) matches.add(new Match(supplyIndex, 1, max, false, null));
                    continue;
                }
                int earlierAmount = Integer.MAX_VALUE;
                for (StackReference reference : choices) {
                    if (reference.amount() <= 0 || !reference.matches(supply.example(), exact, true)) continue;
                    int limit = Math.min(max, earlierAmount - 1);
                    if (reference.amount() <= limit && RecipeBookIndex.canViewItem(reference, player)) {
                        boolean protectedItem = supply.example().hasItemMeta() && !explicitlyRequires(reference, supply.example());
                        matches.add(new Match(supplyIndex, reference.amount(), limit, protectedItem, reference));
                    }
                    // The engine takes the first matching reference once its amount threshold is met.
                    earlierAmount = Math.min(earlierAmount, reference.amount());
                }
            }
            options.add(matches);
        }
        return options;
    }

    private static AutofillPlanner.Allocation allocate(List<List<Match>> matches, List<Supply> supplies, int copies, boolean protectItems) {
        List<List<AutofillPlanner.Option>> options = matches.stream().map(choices -> choices.stream()
                .filter(match -> (!protectItems || !match.protectedItem()) && copies <= match.maxCopies())
                .map(match -> new AutofillPlanner.Option(match.supply(), match.units() * copies)).toList()).toList();
        return AutofillPlanner.allocate(options, supplies.stream().mapToInt(Supply::count).toArray());
    }

    private static boolean explicitlyRequires(StackReference reference, ItemStack stack) {
        return reference.identifier().map(identifier -> identifier instanceof BukkitStackIdentifier bukkit
                ? bukkit.stack() != null && bukkit.stack().hasItemMeta() && bukkit.stack().isSimilar(stack)
                : identifier.matchesIgnoreCount(stack, true)).orElse(false);
    }

    private static List<Supply> supplies(ItemStack[] storage) {
        List<Supply> supplies = new ArrayList<>();
        for (int i = 0; i < storage.length; i++) {
            ItemStack stack = storage[i];
            if (!present(stack)) continue;
            int group = 0;
            while (group < supplies.size() && !supplies.get(group).example().isSimilar(stack)) group++;
            if (group == supplies.size()) {
                supplies.add(new Supply(stack, new ArrayList<>(List.of(i)), stack.getAmount()));
            } else {
                Supply previous = supplies.get(group);
                previous.slots().add(i);
                supplies.set(group, new Supply(previous.example(), previous.slots(), previous.count() + stack.getAmount()));
            }
        }
        return supplies;
    }

    /** @since 4.19.1.4-ELY */
    public static ItemStack[] restore(ItemStack[] storage, ItemStack[] matrix, int inventoryLimit) {
        ItemStack[] restored = copy(storage);
        for (ItemStack stack : matrix) {
            if (present(stack) && !add(restored, stack, inventoryLimit)) return null;
        }
        return restored;
    }

    private static boolean add(ItemStack[] storage, ItemStack incoming, int inventoryLimit) {
        int left = incoming.getAmount();
        int limit = Math.min(inventoryLimit, incoming.getMaxStackSize());
        for (int i = 0; i < storage.length && left > 0; i++) {
            ItemStack stack = storage[i];
            if (!present(stack) || !stack.isSimilar(incoming)) continue;
            int change = Math.min(left, Math.max(0, limit - stack.getAmount()));
            storage[i] = stack.asQuantity(stack.getAmount() + change);
            left -= change;
        }
        for (int i = 0; i < storage.length && left > 0; i++) {
            if (present(storage[i])) continue;
            int change = Math.min(left, limit);
            storage[i] = incoming.asQuantity(change);
            left -= change;
        }
        return left == 0;
    }

    private static void remove(ItemStack[] storage, Supply supply, int amount) {
        for (int slot : supply.slots()) {
            if (!present(storage[slot])) continue;
            int taken = Math.min(amount, storage[slot].getAmount());
            int left = storage[slot].getAmount() - taken;
            storage[slot] = left == 0 ? null : storage[slot].asQuantity(left);
            amount -= taken;
            if (amount == 0) return;
        }
        throw new IllegalStateException("Ingredient allocation exceeds the storage snapshot");
    }

    /** @since 4.19.1.4-ELY */
    public static ItemStack[] copy(ItemStack[] stacks) {
        return Arrays.stream(stacks).map(stack -> present(stack) ? stack.clone() : null).toArray(ItemStack[]::new);
    }

    private static boolean present(ItemStack stack) {
        return stack != null && !stack.isEmpty();
    }

    /**
     * Checks whether a recipe book button represents an input for this recipe.
     *
     * @since 4.19.1.4-ELY
     */
    public static boolean isIngredientButton(CustomRecipe<?> recipe, int button) {
        return requests(recipe).stream().anyMatch(request -> request.button() == button);
    }

    private static List<Request> required(List<Request> requests) {
        return requests.stream().filter(request -> !request.optional()).toList();
    }

    private static List<Request> requests(CustomRecipe<?> recipe) {
        List<Request> requests = switch (recipe) {
            case CraftingRecipe<?, ?> crafting -> indexed(crafting.getIngredients(), crafting instanceof AbstractRecipeShaped<?, ?>);
            case CustomRecipeCooking<?, ?> cooking -> List.of(request(11, cooking.getSource()));
            case CustomRecipeStonecutter stonecutter -> List.of(request(20, stonecutter.getSource()));
            case CustomRecipeAnvil anvil -> List.of(request(10, anvil.getInputLeft()), request(13, anvil.getInputRight()));
            case CustomRecipeGrindstone grindstone -> List.of(request(11, grindstone.getInputTop()), request(29, grindstone.getInputBottom()));
            case CustomRecipeSmithing smithing -> List.of(request(0, smithing.getTemplate()), request(1, smithing.getBase()), request(2, smithing.getAddition()));
            case CustomRecipeBrewing brewing -> List.of(new Request(0, brewing.getAllowedItems(), brewing.getAllowedItems().isEmpty()),
                    request(3, brewing.getIngredient()));
            case CustomRecipeCauldron cauldron -> indexed(cauldron.getIngredients().stream().toList(), false);
            default -> List.of();
        };
        return requests.stream().filter(request -> request.anyPotion() || request.ingredient() != null && !request.ingredient().isEmpty()).toList();
    }

    private static Request request(int button, Ingredient ingredient) {
        return new Request(button, ingredient, false);
    }

    private static List<Request> indexed(List<Ingredient> ingredients, boolean shaped) {
        List<Request> slots = new ArrayList<>();
        for (int i = 0; i < ingredients.size(); i++) {
            Ingredient ingredient = ingredients.get(i);
            if (!shaped || ingredient != null) slots.add(request(i, ingredient));
        }
        return slots;
    }
}
