package codechicken.nei.recipe;

import java.awt.Point;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.FavoriteRecipes;
import codechicken.nei.ItemPanels;
import codechicken.nei.ItemsGrid.ItemsGridSlot;
import codechicken.nei.bookmark.BookmarkItem.BookmarkItemType;
import codechicken.nei.bookmark.BookmarksGridSlot;
import codechicken.nei.recipe.Recipe.RecipeId;

public final class HoveredRecipe {

    public enum Source {
        RECIPE_GUI,
        BOOKMARK,
        ITEM_PANEL,
        OTHER
    }

    public final Source source;
    public final boolean favorite;
    private final Supplier<RecipeId> recipeId;
    private final RecipeHandlerRef handlerRef;

    private HoveredRecipe(RecipeId recipeId, Source source, boolean favorite) {
        this(() -> recipeId, null, source, favorite);
    }

    private HoveredRecipe(Supplier<RecipeId> recipeId, RecipeHandlerRef handlerRef, Source source, boolean favorite) {
        this.recipeId = recipeId;
        this.handlerRef = handlerRef;
        this.source = source;
        this.favorite = favorite;
    }

    public RecipeId getRecipeId() {
        return this.recipeId.get();
    }

    public RecipeHandlerRef getHandlerRef() {
        return this.handlerRef != null ? this.handlerRef : RecipeHandlerRef.of(getRecipeId());
    }

    public static HoveredRecipe of(GuiScreen gui, ItemStack stackover) {

        if (gui instanceof GuiRecipe<?>guiRecipe) {
            final RecipeHandlerRef focusedRecipe = guiRecipe.getFocusedRecipeRef();

            if (focusedRecipe != null) {
                return new HoveredRecipe(
                        () -> Recipe.of(focusedRecipe).getRecipeId(),
                        focusedRecipe,
                        Source.RECIPE_GUI,
                        false);
            }
        }

        final Point mouseover = GuiDraw.getMousePosition();
        final BookmarksGridSlot bookmarkSlot = ItemPanels.bookmarkPanel.getSlotMouseOver(mouseover.x, mouseover.y);

        if (bookmarkSlot != null) {

            if (bookmarkSlot.getType() != BookmarkItemType.INGREDIENT && bookmarkSlot.getRecipeId() != null) {
                return new HoveredRecipe(bookmarkSlot.getRecipeId(), Source.BOOKMARK, false);
            }

            return favorite(stackover, Source.BOOKMARK);
        }

        ItemsGridSlot itemSlot = ItemPanels.itemPanel.getSlotMouseOver(mouseover.x, mouseover.y);

        if (itemSlot == null) {
            itemSlot = ItemPanels.itemPanel.historyPanel.getSlotMouseOver(mouseover.x, mouseover.y);
        }

        if (itemSlot == null) {
            itemSlot = ItemPanels.itemPanel.craftablesPanel.getSlotMouseOver(mouseover.x, mouseover.y);
        }

        if (itemSlot != null) {

            if (itemSlot.getRecipeId() != null) {
                return new HoveredRecipe(itemSlot.getRecipeId(), Source.ITEM_PANEL, false);
            }

            return favorite(stackover, Source.ITEM_PANEL);
        }

        if (gui instanceof GuiRecipe<?>guiRecipe && guiRecipe.getSlotAtPosition(mouseover.x, mouseover.y) != null) {
            return favorite(stackover, Source.RECIPE_GUI);
        }

        return favorite(stackover, Source.OTHER);
    }

    private static HoveredRecipe favorite(ItemStack stackover, Source source) {
        final RecipeId recipeId = FavoriteRecipes.getFavorite(stackover);
        return recipeId != null ? new HoveredRecipe(recipeId, source, true) : null;
    }
}
