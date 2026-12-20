package me.wolfyscript.customcrafting.gui.recipebook;

record RecipeDetailControls(int back, int home, int previous, int next) {

    static final RecipeDetailControls STANDARD = new RecipeDetailControls(45, 46, 48, 50);
    static final RecipeDetailControls ELITE = new RecipeDetailControls(52, 26, 51, 53);
    static final RecipeDetailControls CAULDRON = new RecipeDetailControls(49, 48, 51, 52);

    static boolean allows(BookControl control, int slot) {
        return switch (control) {
            case FAVORITE_TOGGLE -> slot >= 6 && slot <= 8;
            case AVAILABILITY -> slot == 15 || slot == 35;
            case AUTOFILL -> slot == 16 || slot == 17 || slot == 33 || slot == 34;
            default -> false;
        };
    }
}
