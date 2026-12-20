package me.wolfyscript.customcrafting.recipebook;

import me.wolfyscript.customcrafting.CustomCrafting;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;

/**
 * Supplies the English and Russian names of Minecraft materials and server-configured aliases.
 *
 * @since 4.19.1.4-ELY
 */
public final class MinecraftNames {

    private static final String RESOURCE = "/recipebook/minecraft-names.tsv";
    private static final String SYNONYMS = "recipe_book.synonyms";

    private final CustomCrafting plugin;
    private final Map<String, String> translations;
    private Map<Material, String> synonyms = Map.of();

    public MinecraftNames(CustomCrafting plugin) {
        this.plugin = plugin;
        this.translations = loadNames();
        reload();
    }

    /**
     * Reloads the aliases defined in the current plugin configuration.
     */
    public void reload() {
        ConfigurationSection section = plugin.getConfigHandler().getConfig().getConfigurationSection(SYNONYMS);
        Map<Material, String> aliases = new HashMap<>();
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Material material = Material.matchMaterial(key);
                if (material != null) {
                    aliases.put(material, String.join("\t", section.getStringList(key)));
                }
            }
        }
        synonyms = Map.copyOf(aliases);
    }

    /**
     * @return the localized names and aliases of the material, separated by tabs
     */
    public String terms(Material material) {
        String names = names(material);
        String aliases = synonyms.getOrDefault(material, "");
        return names.isEmpty() || aliases.isEmpty() ? names + aliases : names + '\t' + aliases;
    }

    /**
     * @return the Russian and English display names of the material, separated by tabs
     * @since 4.19.1.4-ELY
     */
    public String names(Material material) {
        return translations.getOrDefault(material.name().toLowerCase(Locale.ROOT), "");
    }

    String namesForKey(String translationKey) {
        if (translationKey.startsWith("item.minecraft.") || translationKey.startsWith("block.minecraft.")) {
            return translations.getOrDefault(translationKey.substring(translationKey.indexOf(".minecraft.") + ".minecraft.".length()), "");
        }
        return "";
    }

    private Map<String, String> loadNames() {
        try (InputStream source = MinecraftNames.class.getResourceAsStream(RESOURCE)) {
            if (source != null) {
                return readNames(source);
            }
            plugin.getLogger().warning("The Minecraft material name index is missing.");
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Could not read the Minecraft material name index.", e);
        }
        return Map.of();
    }

    static Map<String, String> readNames(InputStream source) throws IOException {
        Map<String, String> result = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                int separator = line.indexOf('\t');
                if (separator > 0) {
                    result.put(line.substring(0, separator), line.substring(separator + 1));
                }
            }
        }
        return Map.copyOf(result);
    }
}
