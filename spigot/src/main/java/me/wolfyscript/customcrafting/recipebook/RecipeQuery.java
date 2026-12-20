package me.wolfyscript.customcrafting.recipebook;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.ChatColor;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The optional text fields of a recipe book search.
 *
 * @since 4.19.1.4-ELY
 */
public record RecipeQuery(String result, String ingredients, String category) {

    public RecipeQuery {
        result = normalize(result);
        ingredients = normalize(ingredients);
        category = normalize(category);
    }

    List<String> ingredientTerms() {
        return Arrays.stream(ingredients.split(","))
                .map(String::strip)
                .filter(term -> !term.isEmpty())
                .distinct()
                .toList();
    }

    boolean matchesCategory(String id, String displayName, String displayTitle) {
        return category.isEmpty() || Stream.of(id, displayName, displayTitle)
                .map(RecipeQuery::normalize)
                .anyMatch(value -> value.contains(category));
    }

    boolean matchesContent(Predicate<String> matchesResult, Predicate<String> matchesIngredient) {
        return (result.isEmpty() || matchesResult.test(result))
                && (ingredients.isEmpty() || ingredientTerms().stream().allMatch(matchesIngredient));
    }

    static String normalize(String text) {
        return MiniMessage.miniMessage().stripTags(ChatColor.stripColor(Objects.requireNonNullElse(text, "")))
                .strip().toLowerCase(Locale.ROOT);
    }
}
