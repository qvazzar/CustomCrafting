package me.wolfyscript.customcrafting.handlers;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.MainConfig;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.JsonNode;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.ObjectMapper;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.node.ObjectNode;
import me.wolfyscript.utilities.api.WolfyUtilities;
import me.wolfyscript.utilities.api.language.Language;
import me.wolfyscript.utilities.api.language.LanguageAPI;
import org.bukkit.Bukkit;
import org.bukkit.UnsafeValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConfigHandlerTest {

    @TempDir
    Path folder;

    private final MainConfig config = mock();
    private final LanguageAPI api = mock();
    private ConfigHandler handler;

    @BeforeEach
    void setUp() {
        CustomCrafting plugin;
        UnsafeValues unsafe = mock();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            plugin = mock();
        }
        Logger logger = Logger.getAnonymousLogger();
        WolfyUtilities wolfyUtils = mock(WolfyUtilities.class, RETURNS_DEEP_STUBS);
        when(wolfyUtils.getJacksonMapperUtil().getGlobalMapper()).thenReturn(new ObjectMapper());
        when(wolfyUtils.getChat().getWolfyUtils()).thenReturn(wolfyUtils);
        when(wolfyUtils.getLanguageAPI()).thenReturn(api);
        when(api.convertLegacyToMiniMessage(anyString())).thenAnswer(call -> call.getArgument(0, String.class));
        when(plugin.getDataFolder()).thenReturn(folder.toFile());
        when(plugin.getApi()).thenReturn(wolfyUtils);
        when(plugin.getLogger()).thenReturn(logger);
        when(plugin.getResource(anyString())).thenAnswer(call ->
                ConfigHandlerTest.class.getResourceAsStream("/" + call.getArgument(0, String.class)));
        handler = new ConfigHandler(plugin, api, config);
    }

    @Test
    void firstLoadCreatesBuiltInsAndSetsBothLanguagePointers() {
        Language english = mock();
        Language russian = mock();
        when(config.getLanguage()).thenReturn("ru_RU");
        when(api.loadLangFile("en_US")).thenReturn(english);
        when(api.loadLangFile("ru_RU")).thenReturn(russian);

        handler.loadLang();

        for (String locale : new String[]{"en_US", "ru_RU", "de_DE", "zh_CN"}) {
            assertTrue(Files.isRegularFile(folder.resolve("lang").resolve(locale + ".json")));
        }
        verify(api).setFallbackLanguage(english);
        verify(api).setActiveLanguage(russian);
        verify(api, never()).registerLanguage(english);
        verify(api, never()).registerLanguage(russian);
    }

    @Test
    void keepsBothCustomRussianEliteTitlesAcrossRepeatedReloads() throws IOException {
        Language english = mock();
        Language russian = mock();
        Language reloadedRussian = mock();
        Language finalRussian = mock();
        when(config.getLanguage()).thenReturn("ru_RU");
        when(api.loadLangFile("en_US")).thenReturn(english);
        ObjectMapper json = new ObjectMapper();
        Path file = folder.resolve("lang/ru_RU.json");
        List<JsonNode> loaded = new ArrayList<>();
        List<Language> languages = List.of(russian, reloadedRussian, finalRussian);
        when(api.loadLangFile("ru_RU")).thenAnswer(call -> {
            loaded.add(json.readTree(file.toFile()));
            return languages.get(loaded.size() - 1);
        });
        String shaped = "elite_crafting_shaped";
        String shapeless = "elite_crafting_shapeless";
        String types = "/recipe/type/elite_crafting";
        String ingredients = "/recipe_book/ingredients";
        String restoredKey = "all_available";

        handler.loadLang();
        JsonNode defaults = loaded.getFirst();
        String shapedTitle = defaults.at(types).path(shaped).asText().replaceFirst("^Элитный ", "");
        String shapelessTitle = defaults.at(types).path(shapeless).asText().replaceFirst("^Элитный ", "");
        assertTrue(defaults.at(types).path(shaped).asText().startsWith("Элитный "));
        assertTrue(defaults.at(types).path(shapeless).asText().startsWith("Элитный "));
        JsonNode changed = defaults.deepCopy();
        ObjectNode changedTypes = (ObjectNode) changed.at(types);
        changedTypes.put(shaped, shapedTitle);
        changedTypes.put(shapeless, shapelessTitle);
        ((ObjectNode) changed.at(ingredients)).remove(restoredKey);
        json.writeValue(file.toFile(), changed);

        handler.loadLang();
        handler.loadLang();

        assertEquals(3, loaded.size());
        for (JsonNode reload : loaded.subList(1, loaded.size())) {
            assertEquals(shapedTitle, reload.at(types).path(shaped).asText());
            assertEquals(shapelessTitle, reload.at(types).path(shapeless).asText());
            assertEquals(defaults.at(ingredients).path(restoredKey), reload.at(ingredients).path(restoredKey));
        }
        verify(api).setActiveLanguage(russian);
        verify(api).setActiveLanguage(reloadedRussian);
        verify(api).setActiveLanguage(finalRussian);
    }

    @Test
    void reloadRefreshesEnglishAndSelectsOrFallsBackFromCustomLanguage() throws IOException {
        Language firstEnglish = mock();
        Language reloadedEnglish = mock();
        Language finalEnglish = mock();
        Language custom = mock();
        when(config.getLanguage()).thenReturn("en_US", "server_custom", "server_custom", "unknown");
        when(api.loadLangFile("en_US")).thenReturn(firstEnglish, reloadedEnglish, finalEnglish);
        when(api.loadLangFile("server_custom")).thenReturn(custom, (Language) null);
        handler.loadLang();
        Path customFile = folder.resolve("lang/server_custom.json");
        String customJson = "{\"user\":\"Do not replace\"}";
        Files.writeString(customFile, customJson);

        handler.loadLang();
        handler.loadLang();
        handler.loadLang();

        assertEquals(customJson, Files.readString(customFile));
        verify(api).setFallbackLanguage(firstEnglish);
        verify(api).setFallbackLanguage(reloadedEnglish);
        verify(api, times(2)).setFallbackLanguage(finalEnglish);
        verify(api).setActiveLanguage(firstEnglish);
        verify(api).setActiveLanguage(custom);
        verify(api, times(2)).setActiveLanguage(finalEnglish);
        verify(api, never()).loadLangFile("unknown");
    }

    @Test
    void startsWithBundledEnglishInMemoryIfEnglishFileIsBroken() throws IOException {
        Path languageFolder = Files.createDirectories(folder.resolve("lang"));
        Path englishFile = languageFolder.resolve("en_US.json");
        String invalid = "{\"broken\":";
        Files.writeString(englishFile, invalid);
        when(config.getLanguage()).thenReturn("en_US");

        handler.loadLang();

        ArgumentCaptor<Language> fallback = ArgumentCaptor.forClass(Language.class);
        verify(api).setFallbackLanguage(fallback.capture());
        verify(api).registerLanguage(fallback.getValue());
        verify(api).setActiveLanguage(fallback.getValue());
        verify(api, never()).loadLangFile("en_US");
        assertEquals("en_US", fallback.getValue().getName());
        assertEquals("<green>All ingredients are available!</green>",
                fallback.getValue().getNode("recipe_book.ingredients.all_available").getRaw());
        assertEquals(invalid, Files.readString(englishFile));
    }
}
