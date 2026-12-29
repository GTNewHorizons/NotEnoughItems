package codechicken.nei.bookmark;

import static codechicken.nei.bookmark.BookmarkGrid.DEFAULT_GROUP_ID;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import org.lwjgl.opengl.GL11;

import codechicken.lib.vec.Rectangle4i;
import codechicken.nei.BookmarkPanel.BookmarkViewMode;
import codechicken.nei.ItemsGrid;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.bookmark.BookmarkItem.BookmarkItemType;
import codechicken.nei.bookmark.RecipeChainDetails.BookmarkChainItem;
import codechicken.nei.drawable.Drawable;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.Recipe.RecipeId;
import codechicken.nei.theme.UIBookmarkTexture;

public class SortableItem {

    private static class DropTarget {

        final int groupId;
        final int insertIndex;
        final int x;
        final int y;
        final boolean vertical;

        DropTarget(int groupId, int insertIndex, int x, int y, boolean vertical) {
            this.groupId = groupId;
            this.insertIndex = insertIndex;
            this.x = x;
            this.y = y;
            this.vertical = vertical;
        }
    }

    public final BookmarkGrid grid;
    public final BookmarkItem bookmarkItem;
    public boolean moveRecipe;
    public final boolean isCollapsedRecipe;
    public List<Integer> items = new ArrayList<>();

    public int shiftX = -8;
    public int shiftY = -8;

    public SortableItem(BookmarkGrid grid, BookmarkItem bookmarkItem) {
        final BookmarkGroup group = grid.getGroup(bookmarkItem.groupId);

        this.grid = grid;
        this.bookmarkItem = bookmarkItem.copy();
        this.moveRecipe = bookmarkItem.recipeId != null && bookmarkItem.type == BookmarkItemType.RESULT
                && (group.viewMode == BookmarkViewMode.TODO_LIST || group.crafting != null);
        this.isCollapsedRecipe = group.crafting != null && this.bookmarkItem.recipeId != null
                && group.crafting.recipeToItems.containsKey(this.bookmarkItem.recipeId);

        this.update();
    }

    public void postDraw(int mousex, int mousey) {
        Point startRect = null;

        GuiContainerManager.drawItems.zLevel += 100;

        for (Integer itemIndex : this.grid.getSortedItems()) {
            if (this.items.contains(itemIndex)) {
                final BookmarkItem item = this.grid.getCalculatedItem(itemIndex);
                final int slotIndex = this.grid.gridGenerator.itemToSlot.get(itemIndex);
                final Rectangle4i rect = this.grid
                        .getSlotRect(slotIndex % (this.grid.getRows() * this.grid.getColumns()));

                if (startRect == null) {
                    startRect = new Point(rect.x - this.shiftX, rect.y - this.shiftY);
                }

                GuiContainerManager.drawItem(
                        mousex + rect.x - startRect.x + 1,
                        mousey + rect.y - startRect.y + 1,
                        item.getItemStack(),
                        true,
                        "");

            }
        }

        GuiContainerManager.drawItems.zLevel -= 100;

        final DropTarget target = getDropTarget(mousex, mousey);

        if (target != null) {
            NEIClientUtils.gl2DRenderContext(() -> drawArrow(target));
        }
    }

    private void drawArrow(DropTarget target) {
        GL11.glColor4f(1, 1, 1, 1);

        if (target.vertical) {
            final Drawable arrow = UIBookmarkTexture.ARROW_V;
            arrow.draw(target.x - arrow.getWidth() / 2, target.y);
        } else {
            final Drawable arrow = UIBookmarkTexture.ARROW_H;
            arrow.draw(target.x, target.y - arrow.getHeight() / 2);
        }
    }

    public void update() {
        final BookmarkGroup group = this.grid.getGroup(this.bookmarkItem.groupId);

        this.items.clear();

        if (group.collapsed) {
            return;
        }

        for (Map.Entry<Integer, BookmarkChainItem> entry : this.grid.gridGenerator.caclulatedItems.entrySet()) {
            if (containsItem(entry.getValue().getItem())) {
                this.items.add(entry.getKey());
            }
        }

        if (this.isCollapsedRecipe && group.crafting != null) {
            for (Map.Entry<Integer, RecipeId> entry : group.crafting.itemToRecipe.entrySet()) {
                if (this.bookmarkItem.equalsRecipe(entry.getValue(), this.bookmarkItem.groupId)) {
                    this.items.add(entry.getKey());
                }
            }
        }

    }

    public void drop(int mousex, int mousey) {
        final DropTarget target = getDropTarget(mousex, mousey);

        if (target == null) {
            return;
        }

        if (target.groupId != this.bookmarkItem.groupId) {
            this.moveRecipe |= this.bookmarkItem.recipeId != null && this.bookmarkItem.type != BookmarkItemType.ITEM;
        }

        final List<BookmarkItem> movedItems = getBookmarkItems();
        final BookmarkItem nextItem = this.grid.bookmarkItems.stream().skip(target.insertIndex)
                .filter(item -> !movedItems.contains(item)).findFirst().orElse(null);

        for (BookmarkItem item : movedItems) {
            item.groupId = target.groupId;
        }

        this.grid.moveItems(nextItem, movedItems);
    }

    private DropTarget getDropTarget(int mousex, int mousey) {

        if (this.items.isEmpty() || !this.grid.contains(mousex, mousey)) {
            return null;
        }

        final BookmarksGridSlot hoveredSlot = this.grid.getSlotMouseOver(mousex, mousey);

        if (hoveredSlot != null && this.items.contains(hoveredSlot.itemIndex)) {
            return null;
        }

        final int lastRowIndex = this.grid.getLastRowIndex();
        int rowIndex = this.grid.getRowIndex(mousey);
        final boolean belowList = rowIndex > lastRowIndex;
        float x = (float) (mousex - this.grid.getSlotRect(0).x) / ItemsGrid.SLOT_SIZE;
        float y = (float) (mousey - this.grid.getSlotRect(0).y) / ItemsGrid.SLOT_SIZE;

        if (belowList) {
            rowIndex = lastRowIndex;
            x = this.grid.getColumns();
            y = lastRowIndex + 1;
        }

        final int groupId = this.grid.getRowGroupId(rowIndex);
        final DropTarget groupTarget = getGroupTarget(groupId, rowIndex, y - rowIndex);

        if (groupTarget != null || !canInsert(groupId)) {
            return groupTarget;
        }

        if (belowList && groupId != DEFAULT_GROUP_ID && groupId != this.bookmarkItem.groupId) {
            return null;
        }

        return getItemTarget(hoveredSlot, groupId, rowIndex, x, y);
    }

    private DropTarget getGroupTarget(int groupId, int rowIndex, float ySlot) {
        final boolean lowerHalf = ySlot > 0.5;
        // Items of a DEFAULT group are sorted horizontally, a wide edge would throw them out of the group
        final float edge = groupId == this.bookmarkItem.groupId
                && this.grid.getViewMode(groupId) == BookmarkViewMode.DEFAULT ? 0.125f : 0.25f;

        if (isTodoIngredient() || groupId == DEFAULT_GROUP_ID
                || !canInsert(DEFAULT_GROUP_ID)
                || this.grid.getRowGroupId(lowerHalf ? rowIndex + 1 : rowIndex - 1) == groupId
                || ySlot >= edge && ySlot <= 1 - edge && canInsert(groupId)) {
            return null;
        }

        final Rectangle4i rect = this.grid.getSlotRect(lowerHalf ? rowIndex + 1 : rowIndex, 0);

        return new DropTarget(
                DEFAULT_GROUP_ID,
                getInsertIndex(item -> item.groupId == groupId, lowerHalf),
                rect.x,
                rect.y,
                false);
    }

    private DropTarget getItemTarget(BookmarksGridSlot hoveredSlot, int groupId, int rowIndex, float x, float y) {
        final boolean sortIngredients = isTodoIngredient();
        final BookmarkGroup group = this.grid.getGroup(groupId);
        final boolean isTodoList = group.viewMode == BookmarkViewMode.TODO_LIST && !sortIngredients;
        final int overItemIndex = hoveredSlot != null && !isTodoList ? hoveredSlot.itemIndex
                : this.grid.getRowItemIndex(rowIndex, isTodoList);

        if (overItemIndex == Integer.MIN_VALUE || this.items.contains(overItemIndex)) {
            return null;
        }

        // Slots of a collapsed recipe have negated item indexes
        final BookmarkItem overItem = this.grid.bookmarkItems.get(Math.abs(overItemIndex));

        if (sortIngredients && !overItem.equalsRecipe(this.bookmarkItem)) {
            return null;
        }

        // The grid keeps items of one recipe together, so only they can be placed between each other
        final boolean sortRecipeItems = overItem.type == BookmarkItemType.ITEM
                && overItem.equalsRecipe(this.bookmarkItem);
        final RecipeId recipeId = !sortIngredients && !sortRecipeItems && (isTodoList || group.crafting != null)
                ? getRecipeId(overItemIndex)
                : null;
        final int[] slots = this.grid.getMask().stream().filter(
                s -> s.itemIndex == overItemIndex
                        || recipeId != null && s.getGroupId() == groupId && recipeId.equals(getRecipeId(s.itemIndex)))
                .mapToInt(s -> s.slotIndex).toArray();
        final int firstSlot = slots[0];
        final int lastSlot = slots[slots.length - 1];
        final int columns = this.grid.getColumns();
        final int firstRow = firstSlot / columns;
        final int lastRow = lastSlot / columns;
        final boolean moveAfter;

        if (isTodoList) {
            moveAfter = y > (firstRow + lastRow + 1) / 2f;
        } else {
            moveAfter = rowIndex * columns + x > (firstSlot + lastSlot + 1) / 2f
                    || sortIngredients && overItem.type == BookmarkItemType.RESULT;
        }

        final boolean beforeRow = !moveAfter && firstSlot % columns == 0;
        final boolean vertical = !isTodoList && !beforeRow;
        final Rectangle4i rect;

        if (!vertical) {
            rect = this.grid.getSlotRect(moveAfter ? lastRow + 1 : firstRow, 0);

            // The arrow on the border itself means that the item goes between the groups
            if (groupId != DEFAULT_GROUP_ID
                    && this.grid.getRowGroupId(moveAfter ? lastRow + 1 : firstRow - 1) != groupId) {
                rect.y += (moveAfter ? -1 : 1) * ItemsGrid.SLOT_SIZE / 4;
            }
        } else {
            rect = this.grid.getSlotRect(moveAfter ? lastSlot : firstSlot);

            if (moveAfter) {
                rect.x += rect.w;
            }
        }

        return new DropTarget(
                groupId,
                getInsertIndex(
                        item -> recipeId != null ? item.equalsRecipe(recipeId, groupId) : item == overItem,
                        moveAfter),
                rect.x,
                rect.y,
                vertical);
    }

    private RecipeId getRecipeId(int itemIndex) {
        return this.grid.gridGenerator.itemToRecipe.getOrDefault(itemIndex, this.grid.getRecipeId(itemIndex));
    }

    private int getInsertIndex(Predicate<BookmarkItem> filter, boolean moveAfter) {
        final int[] indexes = IntStream.range(0, this.grid.bookmarkItems.size())
                .filter(index -> filter.test(this.grid.bookmarkItems.get(index))).toArray();
        return moveAfter ? indexes[indexes.length - 1] + 1 : indexes[0];
    }

    private boolean isTodoIngredient() {
        return this.bookmarkItem.type == BookmarkItemType.INGREDIENT
                && this.grid.getViewMode(this.bookmarkItem.groupId) == BookmarkViewMode.TODO_LIST;
    }

    private boolean canInsert(int groupId) {
        if (groupId == this.bookmarkItem.groupId) {
            return true;
        }

        if (this.isCollapsedRecipe || isTodoIngredient() || this.grid.getGroup(groupId).collapsed) {
            return false;
        }

        final BookmarkItem movedItem = this.bookmarkItem.copy();
        movedItem.groupId = groupId;

        return this.grid.bookmarkItems.stream()
                .noneMatch(item -> item.equals(movedItem) || item.equalsRecipe(movedItem));
    }

    public List<BookmarkItem> getBookmarkItems() {
        final BookmarkGroup group = this.grid.getGroup(this.bookmarkItem.groupId);
        final List<BookmarkItem> items = new ArrayList<>();
        final List<RecipeId> recipeRelations = new ArrayList<>();

        if (this.isCollapsedRecipe && group.crafting != null) {
            recipeRelations.addAll(
                    group.crafting.recipeRelations.getOrDefault(this.bookmarkItem.recipeId, Collections.emptySet()));
        }

        for (BookmarkItem item : this.grid.bookmarkItems) {
            if (containsItem(item)
                    || item.groupId == this.bookmarkItem.groupId && recipeRelations.contains(item.recipeId)) {
                items.add(item);
            }
        }

        return items;
    }

    public boolean containsItem(BookmarkItem slotItem) {
        return this.moveRecipe ? this.bookmarkItem.equalsRecipe(slotItem) : this.bookmarkItem.equals(slotItem);
    }

}
