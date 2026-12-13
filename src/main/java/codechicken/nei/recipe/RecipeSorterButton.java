package codechicken.nei.recipe;

import java.util.List;

import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.drawable.Drawable;

public abstract class RecipeSorterButton extends RecipeOptionButton implements IRecipeSorter {

    private final String setting;

    protected RecipeSorterButton(Drawable icon, String setting) {
        super(icon);
        this.setting = "recipe.sort." + setting;
    }

    @Override
    protected boolean isActive() {
        return NEIClientConfig.world.nbt.getBoolean(this.setting);
    }

    @Override
    public boolean onButtonPress(boolean rightclick) {
        if (rightclick) return false;

        NEIClientConfig.world.nbt.setBoolean(this.setting, !isActive());
        GuiRecipeOptions.invalidate();
        return true;
    }

    @Override
    public void addTooltips(List<String> tooltip) {
        tooltip.add(NEIClientUtils.translate(this.setting + (isActive() ? ".enabled" : ".disabled")));
    }

    @Override
    public final Ranking getRanking(IRecipeHandler handler) {
        return isActive() ? createActiveRanking(handler) : null;
    }

    protected abstract Ranking createActiveRanking(IRecipeHandler handler);

}
