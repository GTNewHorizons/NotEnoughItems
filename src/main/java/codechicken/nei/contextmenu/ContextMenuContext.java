package codechicken.nei.contextmenu;

import java.awt.Point;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import codechicken.nei.bookmark.BookmarksGridSlot;
import codechicken.nei.recipe.HoveredRecipe;

public class ContextMenuContext {

    public final GuiContainer gui;
    public final Point mouse;
    public final ItemStack stack;
    public final BookmarksGridSlot bookmarkSlot;
    public final int groupId;
    public final HoveredRecipe recipe;

    public ContextMenuContext(GuiContainer gui, Point mouse, ItemStack stack, BookmarksGridSlot bookmarkSlot,
            int groupId, HoveredRecipe recipe) {
        this.gui = gui;
        this.mouse = mouse;
        this.stack = stack;
        this.bookmarkSlot = bookmarkSlot;
        this.groupId = groupId;
        this.recipe = recipe != null && recipe.recipeId != null ? recipe : null;
    }

    public boolean isGroup() {
        return this.stack == null && this.groupId != -1;
    }
}
