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

package me.wolfyscript.customcrafting.recipes.items;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ResultExtensionRunsTest {

    @ParameterizedTest
    @CsvSource({"-1,0,0", "0,0,0", "1,1,0", "3,1,2", "5,1,4"})
    void runsRegularExtensionsOnceAndBulkOnlyForAdditionalCrafts(int count, int first, int bulk) {
        List<String> runs = new ArrayList<>();
        Result.ExtensionRuns.execute(count, () -> runs.add("first"), () -> runs.add("bulk"));

        List<String> expected = new ArrayList<>(Collections.nCopies(first, "first"));
        expected.addAll(Collections.nCopies(bulk, "bulk"));
        assertEquals(expected, runs);
    }
}
