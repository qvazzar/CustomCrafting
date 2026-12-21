package me.wolfyscript.customcrafting.handlers;

import me.wolfyscript.lib.com.fasterxml.jackson.databind.JsonNode;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LanguageFileUpdaterTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path folder;

    @Test
    void createsMissingFileAndDoesNotRewriteItOnReload() throws IOException {
        Path file = folder.resolve("lang/en_US.json");
        String defaults = """
                {"recipe_book":{"ingredients":{"available":"Available"}}}
                """;
        update(file, defaults);
        assertEquals(JSON.readTree(defaults), read(file));

        FileTime earlier = FileTime.fromMillis(1_000);
        Files.setLastModifiedTime(file, earlier);
        update(file, defaults);

        assertEquals(earlier, Files.getLastModifiedTime(file));
    }

    @Test
    void mergesNestedKeysAndPreservesCustomStringsArraysAndConflictingTypes() throws IOException {
        Path file = folder.resolve("ru_RU.json");
        Files.writeString(file, """
                {"recipe_book":{"name":"My title","ingredients":{"list":["first"],"user":"custom","status":null},"legacy":"unchanged"}}
                """);
        update(file, """
                {"recipe_book":{"name":"Bundled title","ingredients":{"list":["first","second"],"status":"default","missing":"New"},
                    "legacy":{"nested":"default"}},"new_group":{"title":"New title"}}
                """);

        assertEquals(JSON.readTree("""
                {"recipe_book":{"name":"My title","ingredients":{"list":["first"],"user":"custom","status":null,"missing":"New"},
                    "legacy":"unchanged"},"new_group":{"title":"New title"}}
                """), read(file));
    }

    @Test
    void mergesDefaultsIntoFlatFilesWithoutCreatingNestedOverrides() throws IOException {
        Path file = folder.resolve("en_US.json");
        Files.writeString(file, """
                {"type":"FLAT","recipe_book.ingredients.available":"Custom","recipe_book.ingredients.lore":["Only this line"]}
                """);
        update(file, """
                {"recipe_book":{"ingredients":{"available":"Bundled","lore":["Bundled line"],"missing":"Missing"}}}
                """);

        assertEquals(JSON.readTree("""
                {"type":"FLAT","recipe_book.ingredients.available":"Custom","recipe_book.ingredients.lore":["Only this line"],
                    "recipe_book.ingredients.missing":"Missing"}
                """), read(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{} []", "{\"a\":1,\"a\":2}", "[1,2]", ""})
    void invalidFilesKeepTheirOriginalBytes(String invalid) throws IOException {
        Path file = folder.resolve("en_US.json");
        Files.writeString(file, invalid);

        assertThrows(IOException.class, () -> update(file, "{\"new\":\"default\"}"));
        assertEquals(invalid, Files.readString(file));
    }

    private static void update(Path file, String defaults) throws IOException {
        LanguageFileUpdater.update(file, new ByteArrayInputStream(defaults.getBytes(StandardCharsets.UTF_8)));
    }

    private static JsonNode read(Path file) throws IOException {
        return JSON.readTree(file.toFile());
    }
}
