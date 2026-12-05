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

package me.wolfyscript.customcrafting.gui.recipe_creator;

import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.customcrafting.recipes.items.Result;
import me.wolfyscript.customcrafting.recipes.items.target.MergeAdapter;
import me.wolfyscript.customcrafting.recipes.items.target.MergeOption;
import me.wolfyscript.customcrafting.recipes.items.target.ResultTarget;
import me.wolfyscript.customcrafting.recipes.items.target.adapters.DamageMergeAdapter;
import me.wolfyscript.utilities.api.inventory.gui.button.ButtonState;
import me.wolfyscript.utilities.api.inventory.gui.button.buttons.ToggleButton;
import org.bukkit.Material;

import java.util.Arrays;
import java.util.List;

class ButtonKeepWear extends ToggleButton<CCCache> {

    private static final int[] ALL_INGREDIENT_SLOTS = createAllIngredientSlots();

    ButtonKeepWear() {
        super(ClusterRecipeCreator.KEEP_WEAR.getKey(),
                (cache, guiHandler, player, guiInventory, i) -> isKeepWear(cache.getRecipeCreatorCache().getRecipeCache().getResult()),
                new ButtonState<>(ClusterRecipeCreator.KEEP_WEAR_ENABLED, Material.DAMAGED_ANVIL, (cache, guiHandler, player, inventory, slot, event) -> {
                    setKeepWear(cache.getRecipeCreatorCache().getRecipeCache().getResult(), false);
                    return true;
                }), new ButtonState<>(ClusterRecipeCreator.KEEP_WEAR_DISABLED, Material.ANVIL, (cache, guiHandler, player, inventory, slot, event) -> {
                    setKeepWear(cache.getRecipeCreatorCache().getRecipeCache().getResult(), true);
                    return true;
                }));
    }

    private static int[] createAllIngredientSlots() {
        int[] slots = new int[36];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = i;
        }
        return slots;
    }

    private static boolean isKeepWear(Result result) {
        ResultTarget target = result.getTarget();
        if (target == null) {
            return false;
        }
        for (MergeOption option : target.getMergeOptions()) {
            List<MergeAdapter> adapters = option.getAdapters();
            if (adapters == null) {
                continue;
            }
            for (MergeAdapter adapter : adapters) {
                if (adapter instanceof DamageMergeAdapter damage && damage.isKeepWear()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void setKeepWear(Result result, boolean keepWear) {
        ResultTarget target = result.getTarget();
        result.setTarget(keepWear ? enableKeepWear(target) : disableKeepWear(target));
    }

    private static ResultTarget enableKeepWear(ResultTarget target) {
        ResultTarget newTarget = new ResultTarget();
        boolean hasDamageAdapter = false;
        if (target != null) {
            for (MergeOption option : target.getMergeOptions()) {
                MergeOption copy = option.clone();
                List<MergeAdapter> adapters = copy.getAdapters();
                if (adapters != null) {
                    for (MergeAdapter adapter : adapters) {
                        if (adapter instanceof DamageMergeAdapter damage) {
                            damage.setKeepWear(true);
                            hasDamageAdapter = true;
                        }
                    }
                }
                newTarget.addOption(copy);
            }
        }
        if (!hasDamageAdapter) {
            DamageMergeAdapter adapter = new DamageMergeAdapter();
            adapter.setKeepWear(true);
            MergeOption option = new MergeOption(ALL_INGREDIENT_SLOTS.clone());
            option.setAdapters(List.of(adapter));
            newTarget.addOption(option);
        }
        return newTarget;
    }

    private static ResultTarget disableKeepWear(ResultTarget target) {
        if (target == null) {
            return null;
        }
        ResultTarget newTarget = new ResultTarget();
        for (MergeOption option : target.getMergeOptions()) {
            if (isButtonOption(option)) {
                continue;
            }
            MergeOption copy = option.clone();
            List<MergeAdapter> adapters = copy.getAdapters();
            if (adapters != null) {
                for (MergeAdapter adapter : adapters) {
                    if (adapter instanceof DamageMergeAdapter damage) {
                        damage.setKeepWear(false);
                    }
                }
            }
            newTarget.addOption(copy);
        }
        return newTarget.getMergeOptions().isEmpty() ? null : newTarget;
    }

    private static boolean isButtonOption(MergeOption option) {
        if (!Arrays.equals(option.getSlots(), ALL_INGREDIENT_SLOTS)) {
            return false;
        }
        List<MergeAdapter> adapters = option.getAdapters();
        if (adapters == null || adapters.size() != 1 || !(adapters.get(0) instanceof DamageMergeAdapter damage)) {
            return false;
        }
        return damage.getAdditionalDamage() == 0 && !damage.isRepairBonus();
    }
}
