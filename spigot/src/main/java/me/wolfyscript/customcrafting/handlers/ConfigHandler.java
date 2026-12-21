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

package me.wolfyscript.customcrafting.handlers;

import me.wolfyscript.customcrafting.CustomCrafting;
import me.wolfyscript.customcrafting.configs.MainConfig;
import me.wolfyscript.customcrafting.configs.recipebook.RecipeBookConfig;
import me.wolfyscript.customcrafting.data.CCCache;
import me.wolfyscript.lib.com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import me.wolfyscript.lib.com.fasterxml.jackson.databind.InjectableValues;
import me.wolfyscript.utilities.api.WolfyUtilities;
import me.wolfyscript.utilities.api.inventory.gui.GuiHandler;
import me.wolfyscript.utilities.api.inventory.gui.GuiWindow;
import me.wolfyscript.utilities.api.language.Language;
import me.wolfyscript.utilities.api.language.LanguageAPI;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;

public class ConfigHandler {

    private static final String DEFAULT_LANGUAGE = "en_US";
    private static final List<String> BUNDLED_LANGUAGES = List.of(DEFAULT_LANGUAGE, "de_DE", "zh_CN", "ru_RU");

    private final CustomCrafting customCrafting;
    private final LanguageAPI languageAPI;
    private final MainConfig mainConfig;
    private RecipeBookConfig recipeBookConfig;

    public ConfigHandler(CustomCrafting customCrafting) {
        WolfyUtilities api = customCrafting.getApi();
        this.customCrafting = customCrafting;
        var configAPI = api.getConfigAPI();
        this.languageAPI = api.getLanguageAPI();
        var oldConfigFile = new File(customCrafting.getDataFolder().getPath(), "main_config.yml");//Makes sure that if a config with the old name already exists, it's renamed to the new config name.
        if (oldConfigFile.exists() && !oldConfigFile.renameTo(new File(customCrafting.getDataFolder().getPath(), "config.yml"))) {
            customCrafting.getLogger().severe("Couldn't rename 'main_config.yml' to 'config.yml'!");
        }
        this.mainConfig = new MainConfig(configAPI, customCrafting);
        mainConfig.loadDefaults();
        configAPI.registerConfig(mainConfig);
        api.getConfigAPI().setPrettyPrinting(mainConfig.isPrettyPrinting());
    }

    ConfigHandler(CustomCrafting customCrafting, LanguageAPI languageAPI, MainConfig mainConfig) {
        this.customCrafting = customCrafting;
        this.languageAPI = languageAPI;
        this.mainConfig = mainConfig;
    }

    public void load() {
        if (mainConfig != null) {
            mainConfig.load();
        }
        loadLang();
        try {
            loadRecipeBookConfig();
        } catch (IOException e) {
            customCrafting.getLogger().severe("Failed to load recipe_book.conf");
            e.printStackTrace();
            this.recipeBookConfig = new RecipeBookConfig(false);
        }
        renameOldRecipesFolder();
        try {
            loadDefaults();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void loadRecipeBookConfig() throws IOException {
        var recipeBookFileJson = new File(customCrafting.getDataFolder(), "recipe_book.json");
        var recipeBookFile = new File(customCrafting.getDataFolder(), "recipe_book.conf");
        if (!recipeBookFileJson.exists() && !recipeBookFile.exists()) {
            customCrafting.saveResource("recipe_book.conf", true);
        } else if (recipeBookFileJson.exists() && !recipeBookFile.exists()) {
            // The old json file is used and there is no hocon file available, so let's rename it.
            Files.move(recipeBookFileJson.toPath(), recipeBookFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        // At this point both json and hocon file might be present (due to previous conversion logic), so just load the hocon variant.
        this.recipeBookConfig = customCrafting.getApi().getJacksonMapperUtil().getGlobalMapper().readValue(recipeBookFile, RecipeBookConfig.class);
    }

    public void renameOldRecipesFolder() {
        if (!DataHandler.DATA_FOLDER.exists()) { //Check for the old recipes folder and rename it to the new data folder.
            var old = new File(customCrafting.getDataFolder() + File.separator + "recipes");
            if (old.exists() && !old.renameTo(DataHandler.DATA_FOLDER)) {
                customCrafting.getLogger().severe("Couldn't rename folder to the new required names!");
            }
        }
    }

    public void loadDefaults() throws IOException {
        if (mainConfig.resetRecipeBook()) {
            saveDefault("recipe_book");
        }
        if (mainConfig.resetAdvancedWorkbench()) {
            saveDefault("advanced_crafting_table");
        }
    }

    private void saveDefault(String file) throws IOException {
        String itemPath = "data/customcrafting/items/";
        String recipePath = "data/customcrafting/recipes/";

        File jsonFileItem = new File(customCrafting.getDataFolder(), itemPath + file + ".json");
        if (jsonFileItem.exists()) {
            if (!jsonFileItem.renameTo(new File(customCrafting.getDataFolder(), itemPath + file + ".conf"))) {
                Files.delete(jsonFileItem.toPath());
            }
        }
        File jsonFileRecipe = new File(customCrafting.getDataFolder(), recipePath + file + ".json");
        if (jsonFileRecipe.exists()) {
            if (!jsonFileRecipe.renameTo(new File(customCrafting.getDataFolder(), recipePath + file + ".conf"))) {
                Files.delete(jsonFileRecipe.toPath());
            }
        }

        customCrafting.saveResource(itemPath + file + ".conf", true);
        customCrafting.saveResource(recipePath + file + ".conf", true);
    }

    public synchronized void loadLang() {
        Path directory = customCrafting.getDataFolder().toPath().resolve("lang");
        Set<String> ready = new HashSet<>();
        for (String locale : BUNDLED_LANGUAGES) {
            if (updateLanguage(directory, locale)) ready.add(locale);
        }

        Language fallback = ready.contains(DEFAULT_LANGUAGE) ? loadLanguage(DEFAULT_LANGUAGE) : null;
        if (fallback == null) {
            fallback = loadBundledFallback(directory);
            if (fallback == null) fallback = languageAPI.getFallbackLanguage();
            if (fallback != null) languageAPI.registerLanguage(fallback);
        }

        String chosen = mainConfig.getLanguage();
        Language active = DEFAULT_LANGUAGE.equals(chosen) ? fallback
                : loadSelectedLanguage(directory, chosen, ready);
        if (fallback == null) fallback = active;
        if (fallback == null) {
            customCrafting.getLogger().severe("No usable recipe book language could be loaded.");
            return;
        }
        languageAPI.setFallbackLanguage(fallback);
        languageAPI.setActiveLanguage(active == null ? fallback : active);
    }

    private boolean updateLanguage(Path directory, String locale) {
        Path file = directory.resolve(locale + ".json");
        try (InputStream resource = customCrafting.getResource("lang/" + locale + ".json")) {
            if (resource == null) throw new IOException("Bundled language resource is missing");
            LanguageFileUpdater.update(file, resource);
            return true;
        } catch (IOException | RuntimeException exception) {
            customCrafting.getLogger().log(Level.WARNING, "Could not update language file " + file, exception);
            return isReadableLanguage(file);
        }
    }

    private Language loadSelectedLanguage(Path directory, String locale, Set<String> ready) {
        if (locale == null || locale.isBlank()) return null;
        if (locale.indexOf('/') >= 0 || locale.indexOf('\\') >= 0 || locale.indexOf(0) >= 0) {
            customCrafting.getLogger().warning("Invalid configured language name.");
            return null;
        }
        Path file = directory.resolve(locale + ".json");
        boolean available = BUNDLED_LANGUAGES.contains(locale) ? ready.contains(locale) : isReadableLanguage(file);
        if (!available) {
            customCrafting.getLogger().warning("Configured language " + locale + " is unavailable. Using the fallback language.");
            return null;
        }
        return loadLanguage(locale);
    }

    private boolean isReadableLanguage(Path file) {
        try {
            LanguageFileUpdater.validate(file);
            return true;
        } catch (IOException | RuntimeException exception) {
            return false;
        }
    }

    private Language loadLanguage(String locale) {
        try {
            Language language = languageAPI.loadLangFile(locale);
            if (language != null) return language;
        } catch (RuntimeException exception) {
            customCrafting.getLogger().log(Level.WARNING, "Could not load language " + locale, exception);
            return null;
        }
        customCrafting.getLogger().warning("Could not load language " + locale);
        return null;
    }

    private Language loadBundledFallback(Path directory) {
        try (InputStream resource = customCrafting.getResource("lang/" + DEFAULT_LANGUAGE + ".json")) {
            if (resource == null) throw new IOException("Bundled English language resource is missing");
            WolfyUtilities api = customCrafting.getApi();
            InjectableValues values = new InjectableValues.Std()
                    .addValue("file", directory.resolve(DEFAULT_LANGUAGE + ".json").toFile())
                    .addValue("api", api)
                    .addValue("lang", DEFAULT_LANGUAGE);
            return api.getJacksonMapperUtil().getGlobalMapper().reader(values).readValue(resource, Language.class);
        } catch (IOException | RuntimeException exception) {
            customCrafting.getLogger().log(Level.SEVERE, "Could not load the bundled English fallback language", exception);
            return null;
        }
    }

    public void save() throws IOException {
        getConfig().save();
    }

    public MainConfig getConfig() {
        return mainConfig;
    }

    public RecipeBookConfig getRecipeBookConfig() {
        return recipeBookConfig;
    }

    public void saveNewRecipeBookConfig(RecipeBookConfig editorCopy, GuiWindow<CCCache> window, GuiHandler<CCCache> guiHandler) {
        try {
            File recipeBookFile = new File(customCrafting.getDataFolder(), "recipe_book.conf");
            if (!recipeBookFile.renameTo(new File(customCrafting.getDataFolder(), "recipe_book_backup.conf"))) {
                window.sendMessage(guiHandler, window.getCluster().translatedMsgKey("save.failed_backup"));
            }
            customCrafting.getApi().getJacksonMapperUtil().getGlobalMapper().writer(customCrafting.getConfigHandler().getConfig().isPrettyPrinting() ? new DefaultPrettyPrinter() : null)
                    .writeValue(recipeBookFile, editorCopy);
            recipeBookConfig = editorCopy;
            window.sendMessage(guiHandler, window.getCluster().translatedMsgKey("save.success"));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
