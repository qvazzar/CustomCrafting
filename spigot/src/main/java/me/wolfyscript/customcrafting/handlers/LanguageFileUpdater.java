package me.wolfyscript.customcrafting.handlers;

import me.wolfyscript.lib.com.fasterxml.jackson.databind.DeserializationFeature;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.JsonNode;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.ObjectMapper;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.Map;

/** Adds bundled translation keys without replacing existing values. */
final class LanguageFileUpdater {

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    private LanguageFileUpdater() {
    }

    static void update(Path file, InputStream resource) throws IOException {
        ObjectNode defaults = readObject(resource);
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            write(file, defaults);
            return;
        }

        ObjectNode current = read(file);
        boolean changed = "FLAT".equals(current.path("type").asText())
                ? mergeFlat(current, defaults, "")
                : mergeNested(current, defaults);
        if (changed) {
            write(file, current);
        }
    }

    static void validate(Path file) throws IOException {
        read(file);
    }

    private static ObjectNode read(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            return readObject(input);
        }
    }

    private static ObjectNode readObject(InputStream input) throws IOException {
        if (JSON.readTree(input) instanceof ObjectNode object) {
            return object;
        }
        throw new IOException("Expected a JSON object in the language file");
    }

    private static boolean mergeNested(ObjectNode current, ObjectNode defaults) {
        boolean changed = false;
        Iterator<Map.Entry<String, JsonNode>> fields = defaults.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            JsonNode existing = current.get(entry.getKey());
            if (existing == null) {
                current.set(entry.getKey(), entry.getValue());
                changed = true;
            } else if (existing instanceof ObjectNode object && entry.getValue() instanceof ObjectNode defaultObject) {
                changed |= mergeNested(object, defaultObject);
            }
        }
        return changed;
    }

    private static boolean mergeFlat(ObjectNode current, ObjectNode defaults, String prefix) {
        boolean changed = false;
        Iterator<Map.Entry<String, JsonNode>> fields = defaults.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String key = prefix + entry.getKey();
            if (entry.getValue() instanceof ObjectNode object) {
                changed |= mergeFlat(current, object, key + ".");
            } else if (!current.has(key)) {
                current.set(key, entry.getValue());
                changed = true;
            }
        }
        return changed;
    }

    private static void write(Path file, ObjectNode contents) throws IOException {
        Path directory = file.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, ".language-", ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) {
                JSON.writerWithDefaultPrettyPrinter().writeValue(output, contents);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
