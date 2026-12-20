package me.wolfyscript.customcrafting.recipebook;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecraftNamesTest {

    @Test
    void generatedResourceContainsEnglishAndRussianMaterialNames() throws IOException {
        try (InputStream source = MinecraftNames.class.getResourceAsStream("/recipebook/minecraft-names.tsv")) {
            assertNotNull(source);
            String diamond = MinecraftNames.readNames(source).get("diamond");
            assertNotNull(diamond);
            List<String> names = List.of(diamond.split("\\t"));
            assertTrue(names.contains("Diamond"));
            assertTrue(names.contains("Алмаз"));
        }
    }
}
