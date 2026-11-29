package codechicken.nei.recipe;

import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.NEIModContainer;
import codechicken.nei.api.IRecipeFilter;
import codechicken.nei.api.IRecipeFilter.IRecipeFilterProvider;
import cpw.mods.fml.relauncher.ReflectionHelper;

/**
 * Hides GregTech recipes that need more than the chosen voltage tier. Recipes without a voltage are never hidden.
 * GregTech is read through reflection like {@link RecipeJsonWriter} does.
 */
public final class VoltageTierFilter implements IRecipeFilterProvider, IRecipeFilter {

    public static final String TIER_SETTING = "inventory.guirecipe.voltageCap";
    public static final String HIDE_SETTING = "inventory.guirecipe.voltageTierHide";
    public static final VoltageTierFilter INSTANCE = new VoltageTierFilter();

    private static long[] voltages = new long[0];
    private static String[] tierNames = new String[0];

    static {
        if (NEIModContainer.isGT5Loaded() && RecipeJsonWriter.mRecipe != null) {
            try {
                final Class<?> gtValues = ReflectionHelper.getClass(
                        VoltageTierFilter.class.getClassLoader(),
                        "gregtech.api.enums.GTValues",
                        "gregtech.api.enums.GT_Values");
                voltages = (long[]) gtValues.getField("V").get(null);
                tierNames = (String[]) gtValues.getField("VN").get(null);
            } catch (Throwable ignored) {}
        }
    }

    private VoltageTierFilter() {}

    public static int getTierCount() {
        return Math.min(voltages.length, tierNames.length);
    }

    public static int getMaxTier() {
        return Math.max(0, Math.min(NEIClientConfig.getIntSetting(TIER_SETTING), getTierCount() - 1));
    }

    public static String getTierName(int tier) {
        return tierNames[tier];
    }

    public static void setMaxTier(int tier) {
        NEIClientConfig.setIntSetting(TIER_SETTING, tier);
        if (hideRecipes()) refresh();
    }

    public static boolean hideRecipes() {
        return NEIClientConfig.getBooleanSetting(HIDE_SETTING);
    }

    public static void toggleHide() {
        NEIClientConfig.getSetting(HIDE_SETTING).setBooleanValue(!hideRecipes());
        refresh();
    }

    private static void refresh() {
        if (NEIClientUtils.mc().currentScreen instanceof GuiRecipe<?>gui) {
            gui.refreshRecipeFilter();
        }
    }

    @Override
    public IRecipeFilter getRecipeFilter() {
        return hideRecipes() && getTierCount() > 0 ? this : null;
    }

    @Override
    public boolean matches(IRecipeHandler handler, int recipeIndex) {
        try {
            final Object gtRecipe = RecipeJsonWriter.getGTRecipe(handler, recipeIndex);
            // generators have a negative EU/t and pass at any tier
            return gtRecipe == null
                    || ((Number) RecipeJsonWriter.mEUt.get(gtRecipe)).longValue() <= voltages[getMaxTier()];
        } catch (Exception e) {
            return true;
        }
    }
}
