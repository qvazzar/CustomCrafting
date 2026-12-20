package me.wolfyscript.customcrafting.gui.recipebook;

record RecipeDetailControls(int back, int home, int previous, int next) {

    static final RecipeDetailControls STANDARD = new RecipeDetailControls(49, 46, 48, 50);
    static final RecipeDetailControls ELITE = new RecipeDetailControls(52, 26, 51, 53);
    static final RecipeDetailControls CAULDRON = new RecipeDetailControls(49, 48, 51, 52);
}
