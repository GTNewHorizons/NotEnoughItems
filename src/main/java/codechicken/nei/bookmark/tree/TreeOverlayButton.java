package codechicken.nei.bookmark.tree;

import java.util.List;
import java.util.Map;

import codechicken.nei.ItemPanels;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.api.ShortcutInputHandler;
import codechicken.nei.drawable.Drawable;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiRecipeButton;
import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.Recipe.RecipeId;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.theme.UIRecipeTexture;

public class TreeOverlayButton extends GuiRecipeButton {

    protected static final int BUTTON_ID_SHIFT = 4;
    protected static final int CHAIN_ID_SHIFT = 64;

    /** Null on a page opened from a bookmark in a crafting group, where the button sits next to the overlay button. */
    public final GuiCraftingTree treeGui;
    private final RecipeId recipeId;

    public TreeOverlayButton(GuiCraftingTree treeGui, RecipeHandlerRef handlerRef, int x, int y) {
        super(handlerRef, x, y, handlerRef.recipeIndex + (treeGui != null ? BUTTON_ID_SHIFT : CHAIN_ID_SHIFT), "+");
        this.treeGui = treeGui;
        this.recipeId = getRecipe().getRecipeId();
    }

    @Override
    public List<String> handleTooltip(List<String> currenttip) {
        currenttip
                .add(NEIClientUtils.translate(this.treeGui != null ? "bookmark.tree.overlay" : "recipe.add_to_chain"));
        return currenttip;
    }

    @Override
    public Map<String, String> handleHotkeys(int mousex, int mousey, Map<String, String> hotkeys) {
        return hotkeys;
    }

    @Override
    public void update() {
        if (this.treeGui != null) return;

        this.enabled = !(ShortcutInputHandler
                .getChainTarget(NEIClientUtils.mc().currentScreen) instanceof GuiRecipe<?>gui
                && ItemPanels.bookmarkPanel.existsRecipe(this.recipeId, gui.bookmarkGroupId));
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY) {
        if (this.enabled) ShortcutInputHandler.saveRecipeInOpeningGroup(getRecipe());
    }

    @Override
    protected Drawable getIcon(boolean mouseOver) {
        return this.treeGui != null ? UIRecipeTexture.ICON_OVERLAY_FILL : null;
    }

    @Override
    public void drawItemOverlay() {}

    public Recipe getRecipe() {
        return Recipe.of(this.handlerRef);
    }

    @Override
    public void lastKeyTyped(char keyChar, int keyID) {}

}
