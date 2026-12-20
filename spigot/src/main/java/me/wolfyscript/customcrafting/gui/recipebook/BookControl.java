package me.wolfyscript.customcrafting.gui.recipebook;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.MainConfig;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

enum BookControl {
    BACK(45), HOME(46), PREVIOUS(47), FAVORITES(48), FILTER(49), HISTORY(50), NEXT(51), SEARCH(52), CLEAR_HISTORY(53), FAVORITE_TOGGLE(8), AVAILABILITY(15), AUTOFILL(16);

    private final int defaultSlot;
    private final String key;

    BookControl(int defaultSlot) {
        this.defaultSlot = defaultSlot;
        this.key = name().toLowerCase(Locale.ROOT);
    }

    ItemStack icon(CustomCrafting plugin, ItemStack fallback) {
        return icon(plugin.getConfigHandler().getConfig(), fallback);
    }

    ItemStack icon(MainConfig config, ItemStack fallback) {
        String configured = config.getString("recipe_book.navigation.icons." + key);
        Material material = configured == null ? null : Material.matchMaterial(configured);
        return material != null && material.isItem() && !material.isAir() ? new ItemStack(material) : fallback;
    }

    static final class Layout {
        private final Map<BookControl, Integer> slots = new EnumMap<>(BookControl.class);

        void load(MainConfig config) {
            Set<Integer> occupied = new HashSet<>();
            for (BookControl control : values()) {
                int slot = config.getInt("recipe_book.navigation.slots." + control.key, control.defaultSlot);
                if (control == FAVORITE_TOGGLE || control == AVAILABILITY || control == AUTOFILL) {
                    slots.put(control, RecipeDetailControls.allows(control, slot) ? slot : control.defaultSlot);
                    continue;
                }
                if (slot < ClusterRecipeBook.CARDS_PER_PAGE || slot >= ClusterRecipeBook.INVENTORY_SIZE || !occupied.add(slot)) {
                    slots.clear();
                    return;
                }
                slots.put(control, slot);
            }
        }

        int slot(BookControl control) {
            return slots.getOrDefault(control, control.defaultSlot);
        }
    }
}
