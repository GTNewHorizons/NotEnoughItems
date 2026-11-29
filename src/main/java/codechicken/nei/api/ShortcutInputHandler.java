package codechicken.nei.api;

import java.awt.Point;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import org.lwjgl.input.Mouse;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.BookmarkContainerInfo;
import codechicken.nei.FavoriteRecipes;
import codechicken.nei.ItemPanels;
import codechicken.nei.ItemQuantityField;
import codechicken.nei.ItemStackAmount;
import codechicken.nei.KeyManager;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.SearchField;
import codechicken.nei.bookmark.BookmarkGrid;
import codechicken.nei.bookmark.BookmarkGroup;
import codechicken.nei.bookmark.BookmarkItem;
import codechicken.nei.bookmark.BookmarkItem.BookmarkItemType;
import codechicken.nei.bookmark.BookmarkPayload;
import codechicken.nei.bookmark.BookmarksGridSlot;
import codechicken.nei.bookmark.tree.GuiCraftingTree;
import codechicken.nei.recipe.AutoCraftingManager;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiFavoriteButton;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;
import codechicken.nei.recipe.HoveredRecipe;
import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.Recipe.RecipeId;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.StackInfo;
import codechicken.nei.recipe.chain.RecipeChainMath;
import codechicken.nei.util.NEIMouseUtils;

public abstract class ShortcutInputHandler {

    private static class HotkeysCache {

        public int mousex;
        public int mousey;
        public ItemStack stack;
        public int groupId;
        public Map<String, String> hotkeys = new HashMap<>();

        public boolean matches(int mousex, int mousey, ItemStack stack, int groupId) {
            return Math.abs(this.mousex - mousex) < 16 && Math.abs(this.mousey - mousey) < 16
                    && (this.stack == null ? stack == null && this.groupId == groupId
                            : stack != null && NEIClientUtils.areStacksSameTypeWithNBT(stack, this.stack));
        }

        public void update(int mousex, int mousey, ItemStack stack, int groupId, Map<String, String> hotkeys) {
            this.mousex = mousex;
            this.mousey = mousey;
            this.stack = stack != null ? stack.copy() : null;
            this.groupId = groupId;
            this.hotkeys = hotkeys;
        }
    }

    private static HotkeysCache hotkeysCache = new HotkeysCache();

    public static boolean handleKeyEvent(ItemStack stackover) {

        if (!NEIClientConfig.isLoaded()) {
            return false;
        }

        if (KeyManager.isKeyDown("gui.overlay") && stackover == null && LayoutManager.overlayRenderer != null) {
            LayoutManager.overlayRenderer = null;
            return true;
        }

        if (stackover == null) {
            final int groupId = ItemPanels.bookmarkPanel.getHoveredGroupId(true);

            if (groupId != -1) {

                if (KeyManager.isHashDown("bookmark.remove_recipe", NEIClientUtils.SHIFT_HASH)) {
                    ItemPanels.bookmarkPanel.removeGroup(groupId);
                    return true;
                }

                if (KeyManager.isKeyDown("bookmark.pull_items")) {
                    return ItemPanels.bookmarkPanel.pullBookmarkItems(groupId, NEIClientUtils.shiftKey());
                }

                if (KeyManager.isKeyDown("bookmark.chat_link") && NEIClientUtils.controlKey()) {
                    NEIClientUtils.sendChatItemLink(BookmarkPayload.of(groupId).toNBT());
                    return true;
                }

                if (ItemPanels.bookmarkPanel.getGrid().isCraftingMode(groupId)
                        && KeyManager.isKeyDown("bookmark.open_crafting_tree")) {
                    GuiCraftingTree.openCraftingTreeGui(ItemPanels.bookmarkPanel.getGrid(), groupId);
                    return true;
                }

                if (NEIClientConfig.autocraftingEnabled() && KeyManager.isKeyDown("gui.craft_items")
                        && NEIClientUtils.shiftKey()
                        && craftBookmarkGroup(groupId, !NEIClientUtils.controlKey())) {
                    return true;
                }

            }

            return false;
        }

        stackover = stackover.copy();
        final Point mouse = GuiDraw.getMousePosition();

        if (KeyManager.isKeyDown("gui.overlay")) {
            return openOverlayRecipe(stackover);
        }

        if (KeyManager.isHashDown("copy.name", NEIClientUtils.CTRL_HASH)) {
            return copyItemStackName(stackover);
        }

        if (KeyManager.isHashDown("copy.identifier", NEIClientUtils.CTRL_HASH)) {
            return copyItemStackID(stackover);
        }

        if (KeyManager.isHashDown("copy.oredict", NEIClientUtils.CTRL_HASH)) {
            return copyItemStackOreDictionary(stackover);
        }

        if (KeyManager.isKeyDown("bookmark.chat_link") && NEIClientUtils.controlKey()) {
            return sendRecipeInChatLink(stackover, NEIClientUtils.shiftKey(), mouse);
        }

        if (KeyManager.isKeyDown("recipe.recipe")) {
            return openRecipes(stackover, mouse);
        }

        if (KeyManager.isKeyDown("recipe.usage")) {
            return GuiUsageRecipe.openRecipeGui("item", stackover);
        }

        if (KeyManager.isHashDown("bookmark.favorite", NEIClientUtils.SHIFT_HASH)) {
            return saveFavoriteTree(stackover, mouse);
        }

        if (KeyManager.isKeyDown("bookmark.add")) {
            return saveRecipeInBookmark(stackover, NEIClientUtils.shiftKey(), NEIClientUtils.controlKey(), mouse);
        }

        if (KeyManager.isKeyDown("bookmark.pull_items")) {
            return pullRecipeItems(stackover, NEIClientUtils.shiftKey(), mouse);
        }

        if (NEIClientConfig.autocraftingEnabled() && KeyManager.isKeyDown("gui.craft_items")
                && NEIClientUtils.shiftKey()) {
            return runAutoCrafting(stackover, !NEIClientUtils.controlKey());
        }

        return false;
    }

    public static boolean handleMouseClick(ItemStack stackover) {

        if (!NEIClientConfig.isLoaded()) {
            return false;
        }

        if (stackover != null) {
            final int button = Mouse.getEventButton();

            if (button == 0) {
                return openRecipes(stackover.copy(), GuiDraw.getMousePosition());
            } else if (button == 1) {
                return GuiUsageRecipe.openRecipeGui("item", stackover.copy());
            }
        }

        return false;
    }

    public static boolean copyItemStackName(ItemStack stackover) {
        GuiScreen.setClipboardString(SearchField.getEscapedSearchText(stackover));
        return true;
    }

    public static boolean copyItemStackID(ItemStack stackover) {
        if (stackover == null || stackover.getItem() == null) return false;

        String clipboard;

        if (StackInfo.isFluidDisplayItem(stackover)) {
            final FluidStack fluid = StackInfo.getFluid(stackover);

            if (fluid == null) {
                return false;
            }

            clipboard = FluidRegistry.getDefaultFluidName(fluid.getFluid());
        } else {
            clipboard = stackover.getItem().delegate.name()
                    + (stackover.getItemDamage() != 0 ? "/" + stackover.getItemDamage() : "");
        }

        GuiScreen.setClipboardString(clipboard);

        return true;
    }

    public static boolean sendRecipeInChatLink(ItemStack stackover, boolean saveIngredients, Point mousePos) {
        final BookmarksGridSlot slot = ItemPanels.bookmarkPanel.getSlotMouseOver(mousePos.x, mousePos.y);

        if (slot != null && saveIngredients && slot.getType() == BookmarkItemType.RESULT) {
            NEIClientUtils.sendChatItemLink(BookmarkPayload.of(slot.getBookmarkItem()).toNBT());
            return true;
        }

        final Recipe recipe = getFocusedRecipe(stackover, mousePos.x, mousePos.y, saveIngredients);

        if (recipe != null && saveIngredients) {
            NEIClientUtils.sendChatItemLink(BookmarkPayload.of(recipe).toNBT());
            return true;
        }

        final RecipeId recipeId;

        if (slot != null) {
            recipeId = slot.getType() == BookmarkItemType.INGREDIENT ? null : slot.getRecipeId();
        } else {
            recipeId = recipe != null ? recipe.getRecipeId() : null;
        }

        final boolean existsRecipe = NEIClientConfig.getBooleanSetting("inventory.bookmarks.bookmarkItemsWithRecipe");

        if (ItemPanels.itemPanel.containsWithSubpanels(mousePos.x, mousePos.y)) {
            stackover = ItemQuantityField.prepareStackWithQuantity(stackover, 0);
        }

        NEIClientUtils.sendChatItemLink(BookmarkPayload.of(stackover, existsRecipe ? recipeId : null).toNBT());
        return true;
    }

    public static boolean copyItemStackOreDictionary(ItemStack stackover) {
        StringBuilder builder = new StringBuilder();

        for (int id : OreDictionary.getOreIDs(stackover)) {
            String oreDictionaryName = OreDictionary.getOreName(id);
            if (!"Unknown".equals(oreDictionaryName)) {
                builder.append(oreDictionaryName).append(",");
            }
        }

        if (builder.length() > 0) {
            builder.deleteCharAt(builder.length() - 1);
        }

        GuiScreen.setClipboardString(builder.toString());
        return true;
    }

    private static boolean runAutoCrafting(ItemStack stackover, boolean ignoreInventory) {
        final RecipeChainMath math = createAutoCraftingMath(stackover, ignoreInventory, GuiDraw.getMousePosition());
        if (math != null) AutoCraftingManager.runProcessing(math, stackover);
        return math != null;
    }

    private static boolean craftBookmarkGroup(int groupId, boolean ignoreInventory) {
        final RecipeChainMath math = createGroupCraftingMath(groupId, ignoreInventory);
        if (math != null) AutoCraftingManager.runProcessing(math);
        return math != null;
    }

    public static RecipeChainMath createGroupCraftingMath(int groupId, boolean ignoreInventory) {
        final RecipeChainMath math = ItemPanels.bookmarkPanel.getGrid().isCraftingMode(groupId)
                ? ItemPanels.bookmarkPanel.getGrid().createRecipeChainMath(groupId)
                : null;
        if (math != null && ignoreInventory) autocraftingIgnoreInventory(math);
        return math;
    }

    public static RecipeChainMath createAutoCraftingMath(ItemStack stackover, boolean ignoreInventory,
            Point mouseover) {
        final HoveredRecipe hovered = HoveredRecipe.of(NEIClientUtils.getGuiContainer(), stackover, mouseover);
        final RecipeId recipeId = hovered != null ? hovered.recipeId : null;

        if (recipeId != null) {
            final BookmarksGridSlot slot = ItemPanels.bookmarkPanel.getSlotMouseOver(mouseover.x, mouseover.y);
            RecipeChainMath math = null;

            if (slot == null) {
                final Recipe recipe = Recipe.of(recipeId);
                if (recipe != null) {
                    math = RecipeChainMath.of(recipe, 1);
                }
            } else if (slot.getRecipeId() != null && slot.getType() != BookmarkItemType.INGREDIENT) {

                if (slot.getGroup().crafting == null) {
                    final Recipe recipe = Recipe.of(slot.getRecipeId());
                    if (recipe != null) {
                        math = RecipeChainMath.of(recipe, Math.max(1, slot.getMultiplier()));
                    }
                } else {
                    math = ItemPanels.bookmarkPanel.getGrid()
                            .createRecipeChainMath(slot.getGroupId(), slot.getRecipeId());
                }

            }

            if (math != null && ignoreInventory) autocraftingIgnoreInventory(math);
            return math;
        }

        return null;
    }

    private static boolean openOverlayRecipe(ItemStack stackover) {
        final GuiContainer gui = NEIClientUtils.getGuiContainer();
        final RecipeId recipeId = GuiCraftingRecipe.getRecipeId(gui, stackover);

        if (recipeId != null) {
            final RecipeHandlerRef handlerRef = RecipeHandlerRef.of(recipeId);

            if (handlerRef != null) {

                if (NEIClientUtils.shiftKey() && handlerRef.canFillCraftingGrid(gui)) {
                    int multiplier = 0;

                    if (NEIClientUtils.controlKey()) {
                        final Point mouseover = GuiDraw.getMousePosition();
                        final BookmarksGridSlot slot = ItemPanels.bookmarkPanel
                                .getSlotMouseOver(mouseover.x, mouseover.y);
                        multiplier = slot != null ? (int) Math.min(64, slot.getMultiplier()) : 1;
                    }

                    handlerRef.fillCraftingGrid(gui, multiplier);
                } else if (!NEIClientUtils.shiftKey() && handlerRef.canUseOverlayRenderer(gui)) {
                    handlerRef.useOverlayRenderer(gui);
                }
            }
        }

        return false;
    }

    public static boolean saveFavoriteTree(ItemStack stackover, Point mouse) {

        if (ItemPanels.itemPanel.contains(mouse.x, mouse.y)
                || ItemPanels.itemPanel.historyPanel.contains(mouse.x, mouse.y)) {
            final RecipeHandlerRef handlerRef = RecipeHandlerRef.of(FavoriteRecipes.getFavorite(stackover));

            if (handlerRef != null) {
                GuiFavoriteButton.saveRecipeInBookmark(Recipe.of(handlerRef));
            }

            return true;
        }

        return false;
    }

    public static boolean openRecipes(ItemStack stackover, Point mouse) {
        final BookmarksGridSlot slot = ItemPanels.bookmarkPanel.getSlotMouseOver(mouse.x, mouse.y);
        final GuiRecipe<?> gui = GuiCraftingRecipe.createRecipeGui("item", true, stackover);

        if (gui != null && slot != null && slot.getGroup().crafting != null) {
            gui.bookmarkGroupId = slot.getGroupId();
        }

        return gui != null;
    }

    public static boolean saveRecipeInOpeningGroup(Recipe recipe) {
        final GuiScreen target = getChainTarget(NEIClientUtils.mc().currentScreen);

        if (target instanceof GuiCraftingTree tree) {
            tree.addRecipe(recipe);
        } else if (target instanceof GuiRecipe<?>gui) {
            ItemPanels.bookmarkPanel.addRecipe(recipe, 1, gui.bookmarkGroupId);
        }

        return target != null;
    }

    public static GuiScreen getChainTarget(GuiScreen screen) {
        if (!(screen instanceof GuiRecipe)) return null;

        while (screen instanceof GuiRecipe<?>gui && gui.bookmarkGroupId == BookmarkGrid.DEFAULT_GROUP_ID) {
            screen = gui.prevGui;
        }

        if (screen instanceof GuiCraftingTree) return screen;
        return screen instanceof GuiRecipe<?>gui
                && ItemPanels.bookmarkPanel.getGrid().getGroup(gui.bookmarkGroupId) != null ? screen : null;
    }

    public static boolean saveRecipeInBookmark(ItemStack stackover, boolean saveIngredients, boolean saveStackSize,
            Point mousePos) {

        // If no slot was removed from the bookmark panel on click:
        if (!ItemPanels.bookmarkPanel.removeSlot(mousePos.x, mousePos.y, saveIngredients)) {
            final Recipe recipe = getFocusedRecipe(stackover, mousePos.x, mousePos.y, saveIngredients);

            // --- Case 1: saving a recipe (with ingredients) ---
            if (recipe != null && saveIngredients) {
                final Recipe singleRecipe = Recipe.of(
                        Arrays.asList(recipe.getResult(stackover)),
                        recipe.getHandlerName(),
                        recipe.getIngredients());
                singleRecipe.setCustomRecipeId(recipe.getRecipeId());

                // If the recipe is not already bookmarked, add it
                if (!saveRecipeInOpeningGroup(singleRecipe) && !ItemPanels.bookmarkPanel
                        .removeRecipe(recipe.getRecipeId(), BookmarkGrid.DEFAULT_GROUP_ID)) {
                    ItemPanels.bookmarkPanel.addRecipe(
                            singleRecipe,
                            // Determine if stack size should be saved
                            saveStackSize
                                    || NEIClientConfig.getBooleanSetting("inventory.bookmarks.bookmarkRecipeWithCount")
                                            ? 1
                                            : 0,
                            BookmarkGrid.DEFAULT_GROUP_ID);
                }

                // --- Case 2: saving an item only ---
            } else {
                final RecipeId recipeId = recipe != null ? recipe.getRecipeId() : null;

                // Determine if the item is associated with a recipe and should be saved with it
                final boolean existsRecipe = recipeId != null
                        && ItemPanels.bookmarkPanel.existsRecipe(recipeId, BookmarkGrid.DEFAULT_GROUP_ID)
                        || NEIClientConfig.getBooleanSetting("inventory.bookmarks.bookmarkItemsWithRecipe");

                // If the item was not removed from the bookmarks, add it
                if (!ItemPanels.bookmarkPanel
                        .removeItem(stackover, existsRecipe ? recipeId : null, BookmarkGrid.DEFAULT_GROUP_ID)) {

                    // Determine whether to preserve the item count
                    saveStackSize = saveStackSize || saveIngredients
                            || ItemPanels.bookmarkPanel.existsRecipe(recipeId, BookmarkGrid.DEFAULT_GROUP_ID);

                    if (!saveStackSize) {
                        stackover = StackInfo.withAmount(stackover, 0);
                    } else if (ItemPanels.itemPanel.containsWithSubpanels(mousePos.x, mousePos.y)) {
                        stackover = ItemQuantityField.prepareStackWithQuantity(stackover, 0);
                    }

                    ItemPanels.bookmarkPanel
                            .addItem(stackover, existsRecipe ? recipeId : null, BookmarkGrid.DEFAULT_GROUP_ID);
                }

            }
        }

        return true;
    }

    private static Recipe getFocusedRecipe(ItemStack stackover, int mousex, int mousey, boolean useFavorites) {
        final GuiContainer gui = NEIClientUtils.getGuiContainer();

        if (gui instanceof GuiRecipe<?>guiRecipe) {
            final Recipe focusedRecipe = guiRecipe.getFocusedRecipe(mousex, mousey);

            if (focusedRecipe != null) {
                return focusedRecipe;
            }
        }

        if (!useFavorites) {
            return null;
        }

        final HoveredRecipe hovered = HoveredRecipe.of(gui, stackover, new Point(mousex, mousey));

        if (hovered == null || hovered.source != HoveredRecipe.Source.ITEM_PANEL) {
            return null;
        }

        final Recipe recipe = Recipe.of(hovered.recipeId);

        if (recipe != null) {
            recipe.getIngredients().stream().forEach(ingr -> {
                final List<ItemStack> permutations = ingr.getPermutations();
                for (int index = 0; index < permutations.size(); index++) {
                    if (FavoriteRecipes.contains(permutations.get(index))) {
                        ingr.setActiveIndex(index);
                        break;
                    }
                }
            });
        }

        return recipe;
    }

    public static boolean pullRecipeItems(ItemStack stackover, boolean shift, Point mousePos) {

        if (ItemPanels.bookmarkPanel.contains(mousePos.x, mousePos.y)) {
            stackover = ItemPanels.bookmarkPanel.getStackMouseOverWithQuantity(mousePos.x, mousePos.y);
        } else if (ItemPanels.itemPanel.contains(mousePos.x, mousePos.y)) {
            stackover = ItemPanels.itemPanel.getStackMouseOverWithQuantity(mousePos.x, mousePos.y);
        } else if (ItemPanels.itemPanel.historyPanel.contains(mousePos.x, mousePos.y)) {
            stackover = ItemPanels.itemPanel.historyPanel.getStackMouseOverWithQuantity(mousePos.x, mousePos.y);
        } else {
            stackover = ItemQuantityField.prepareStackWithQuantity(stackover, 0);
        }

        final RecipeChainMath math = RecipeChainMath
                .of(Arrays.asList(BookmarkItem.of(-3, stackover)), Collections.emptySet());
        return ItemPanels.bookmarkPanel.pullBookmarkItems(math, shift);
    }

    public static Map<String, String> handleHotkeys(int mousex, int mousey, ItemStack stack) {
        final int groupId = ItemPanels.bookmarkPanel.getHoveredGroupId(true);

        if (hotkeysCache.matches(mousex, mousey, stack, groupId)) {
            return hotkeysCache.hotkeys;
        }

        final GuiContainer gui = NEIClientUtils.getGuiContainer();
        final Map<String, String> hotkeys = new HashMap<>();

        if (groupId != -1) {
            final boolean isCraftingMode = ItemPanels.bookmarkPanel.getGrid().isCraftingMode(groupId);

            hotkeys.put(
                    KeyManager.getKeyName("bookmark.remove_recipe", NEIClientUtils.SHIFT_HASH),
                    NEIClientUtils.translate("bookmark.group.remove_recipe"));

            hotkeys.put(
                    KeyManager.getKeyName("bookmark.chat_link", NEIClientUtils.CTRL_HASH),
                    NEIClientUtils.translate("bookmark.group.chat_link"));

            if (isCraftingMode) {
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.open_crafting_tree"),
                        NEIClientUtils.translate("bookmark.group.open_crafting_tree"));
            }

            if (BookmarkContainerInfo.getBookmarkContainerHandler(gui) != null) {
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.pull_items"),
                        NEIClientUtils.translate("bookmark.group.pull_items"));
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.pull_items", NEIClientUtils.SHIFT_HASH),
                        NEIClientUtils.translate("bookmark.group.pull_items_shift"));
            }

            if (NEIClientConfig.autocraftingEnabled() && isCraftingMode) {
                hotkeys.put(
                        NEIClientConfig
                                .getKeyName("gui.craft_items", NEIClientUtils.SHIFT_HASH + NEIClientUtils.CTRL_HASH),
                        NEIClientUtils.translate("bookmark.group.craft_missing"));
                hotkeys.put(
                        KeyManager.getKeyName("gui.craft_items", NEIClientUtils.SHIFT_HASH),
                        NEIClientUtils.translate("bookmark.group.craft_all"));
            }

            hotkeysCache.update(mousex, mousey, stack, groupId, hotkeys);
            return hotkeys;
        }

        if (stack == null) {
            hotkeysCache.update(mousex, mousey, stack, groupId, hotkeys);
            return hotkeys;
        }

        final BookmarksGridSlot slot = ItemPanels.bookmarkPanel.getSlotMouseOver(mousex, mousey);
        final HoveredRecipe hovered = HoveredRecipe.of(gui, stack);
        final RecipeId recipeId = hovered == null || hovered.source == HoveredRecipe.Source.OTHER
                || hovered.source == HoveredRecipe.Source.BOOKMARK && hovered.favorite ? null : hovered.recipeId;

        if (slot != null) {
            final BookmarkGroup group = slot.getGroup();

            if (group.crafting != null && group.collapsed) {
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.add", NEIClientUtils.SHIFT_HASH),
                        NEIClientUtils.translate("bookmark.group.remove_recipe"));
            } else if (slot.getRecipeId() == null || slot.getType() == BookmarkItemType.ITEM) {
                hotkeys.put(KeyManager.getKeyName("bookmark.add"), NEIClientUtils.translate("bookmark.remove_item"));
            } else if (group.crafting != null && group.crafting.recipeRelations.entrySet().stream().anyMatch(
                    entry -> entry.getKey().equals(slot.getRecipeId())
                            || entry.getValue().contains(slot.getRecipeId()))) {
                                hotkeys.put(
                                        KeyManager.getKeyName("bookmark.add", NEIClientUtils.SHIFT_HASH),
                                        NEIClientUtils.translate("bookmark.remove_recipe"));
                            } else {
                                hotkeys.put(
                                        KeyManager.getKeyName("bookmark.add", NEIClientUtils.SHIFT_HASH),
                                        NEIClientUtils.translate("bookmark.remove_recipe"));

                                if (slot.getType() == BookmarkItemType.INGREDIENT) {
                                    hotkeys.put(
                                            KeyManager.getKeyName("bookmark.add"),
                                            NEIClientUtils.translate("bookmark.remove_item"));

                                    hotkeys.put(
                                            KeyManager.getKeyName("bookmark.add", NEIClientUtils.SHIFT_HASH),
                                            NEIClientUtils.translate("bookmark.remove_recipe"));
                                } else {
                                    final BookmarkItem item = slot.getBookmarkItem();

                                    if (ItemPanels.bookmarkPanel.getGrid().createChainItems(groupId).values().stream()
                                            .noneMatch(
                                                    m -> m.type == BookmarkItemType.RESULT && !m.equals(item)
                                                            && item.equalsRecipe(m))) {
                                        hotkeys.put(
                                                KeyManager.getKeyName("bookmark.add"),
                                                NEIClientUtils.translate("bookmark.remove_recipe"));
                                    } else {
                                        hotkeys.put(
                                                KeyManager.getKeyName("bookmark.add"),
                                                NEIClientUtils.translate("bookmark.remove_item"));
                                        hotkeys.put(
                                                KeyManager.getKeyName("bookmark.add", NEIClientUtils.SHIFT_HASH),
                                                NEIClientUtils.translate("bookmark.remove_recipe"));
                                    }

                                }

                            }

            if (BookmarkContainerInfo.getBookmarkContainerHandler(gui) != null) {
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.pull_items"),
                        NEIClientUtils.translate("bookmark.group.pull_items"));
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.pull_items", NEIClientUtils.SHIFT_HASH),
                        NEIClientUtils.translate("bookmark.group.pull_items_shift"));
            }

        } else {
            hotkeys.put(KeyManager.getKeyName("bookmark.add"), NEIClientUtils.translate("bookmark.add_item"));

            if (StackInfo.getAmount(stack) > 0) {
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.add", NEIClientUtils.CTRL_HASH),
                        NEIClientUtils.translate("bookmark.add_item_with_count"));
            }

            if (recipeId != null) {
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.add", NEIClientUtils.SHIFT_HASH + NEIClientUtils.CTRL_HASH),
                        NEIClientUtils.translate("bookmark.add_item_with_recipe_and_count"));
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.add", NEIClientUtils.SHIFT_HASH),
                        NEIClientUtils.translate("bookmark.add_item_with_recipe"));
            }

            if ((ItemPanels.itemPanel.contains(mousex, mousey)
                    || ItemPanels.itemPanel.historyPanel.contains(mousex, mousey)) && FavoriteRecipes.contains(stack)) {
                hotkeys.put(
                        KeyManager.getKeyName("bookmark.favorite", NEIClientUtils.SHIFT_HASH),
                        NEIClientUtils.translate("recipe.favorite.bookmark_recipe"));
            }

        }

        hotkeys.put(KeyManager.getKeyName("recipe.recipe"), NEIClientUtils.translate("itempanel.open_crafting"));
        hotkeys.put(KeyManager.getKeyName("recipe.usage"), NEIClientUtils.translate("itempanel.open_usage"));

        hotkeys.put(
                KeyManager.getKeyName("copy.name", NEIClientUtils.CTRL_HASH),
                NEIClientUtils.translate("itempanel.copy_name"));
        hotkeys.put(
                KeyManager.getKeyName("copy.oredict", NEIClientUtils.CTRL_HASH),
                NEIClientUtils.translate("itempanel.copy_oredict"));
        hotkeys.put(
                KeyManager.getKeyName("copy.identifier", NEIClientUtils.CTRL_HASH),
                NEIClientUtils.translate("itempanel.copy_id"));

        hotkeys.put(
                KeyManager.getKeyName("bookmark.chat_link", NEIClientUtils.CTRL_HASH),
                NEIClientUtils.translate("bookmark.item.chat_link"));

        if (!(gui instanceof GuiRecipe) && NEIClientConfig.canCheatItem(stack)) {
            hotkeys.put(
                    KeyManager.getKeyName(NEIClientUtils.SHIFT_HASH, NEIMouseUtils.MOUSE_BTN_LMB),
                    NEIClientUtils.translate("itempanel.open_crafting"));
            hotkeys.put(
                    KeyManager.getKeyName(NEIClientUtils.SHIFT_HASH, NEIMouseUtils.MOUSE_BTN_RMB),
                    NEIClientUtils.translate("itempanel.open_usage"));
            hotkeys.put(
                    KeyManager.getKeyName(NEIClientUtils.CTRL_HASH, NEIMouseUtils.MOUSE_BTN_LMB),
                    NEIClientUtils.translate("itempanel.infinite_item"));
        } else {
            hotkeys.put(
                    NEIMouseUtils.getKeyName(NEIMouseUtils.MOUSE_BTN_LMB),
                    NEIClientUtils.translate("itempanel.open_crafting"));
            hotkeys.put(
                    NEIMouseUtils.getKeyName(NEIMouseUtils.MOUSE_BTN_RMB),
                    NEIClientUtils.translate("itempanel.open_usage"));
        }

        if (recipeId != null) {
            final RecipeHandlerRef handlerRef = RecipeHandlerRef.of(recipeId);

            if (handlerRef != null) {

                if (handlerRef.canUseOverlayRenderer(gui)) {
                    hotkeys.put(
                            KeyManager.getKeyName("gui.overlay"),
                            NEIClientUtils.translate("itempanel.overlay_recipe"));
                }

                if (handlerRef.canFillCraftingGrid(gui)) {
                    hotkeys.put(
                            KeyManager.getKeyName("gui.overlay", NEIClientUtils.SHIFT_HASH),
                            NEIClientUtils.translate("itempanel.fill_crafting_grid"));

                    if (handlerRef.allowedTransferAlghoritm(gui)) {
                        hotkeys.put(
                                KeyManager.getKeyName(
                                        "gui.overlay",
                                        NEIClientUtils.SHIFT_HASH + NEIClientUtils.CTRL_HASH),
                                NEIClientUtils.translate("itempanel.fill_crafting_grid_quantity"));
                    }
                }

                if (NEIClientConfig.autocraftingEnabled()) {
                    hotkeys.put(
                            KeyManager.getKeyName(
                                    "gui.craft_items",
                                    NEIClientUtils.SHIFT_HASH + NEIClientUtils.CTRL_HASH),
                            NEIClientUtils.translate("itempanel.craft_missing"));
                    hotkeys.put(
                            KeyManager.getKeyName("gui.craft_items", NEIClientUtils.SHIFT_HASH),
                            NEIClientUtils.translate("itempanel.craft_all"));
                }
            }

            hotkeys.put(
                    KeyManager.getKeyName("bookmark.chat_link", NEIClientUtils.SHIFT_HASH + NEIClientUtils.CTRL_HASH),
                    NEIClientUtils.translate("bookmark.recipe.chat_link"));
        }

        hotkeysCache.update(mousex, mousey, stack, groupId, hotkeys);

        return hotkeys;
    }

    private static void autocraftingIgnoreInventory(RecipeChainMath math) {
        final GuiContainer guiContainer = NEIClientUtils.getGuiContainer();
        final List<ItemStack> playerInventory = ItemStackAmount.of(guiContainer).values();
        final RecipeId rootRecipeId = math.createMasterRoot();

        for (int i = 0; i < math.recipeIngredients.size(); i++) {
            final BookmarkItem item = math.recipeIngredients.get(i);

            if (item.getAmount() > 0 && rootRecipeId.equals(item.recipeId)) {
                long amount = 0;

                for (ItemStack stack : playerInventory) {
                    if (NEIClientUtils.areStacksSameTypeCraftingWithNBT(stack, item.itemStack)) {
                        amount += StackInfo.getAmountLong(stack);
                    }
                }

                if (amount >= item.getAmount()) {
                    math.recipeIngredients.set(
                            i,
                            BookmarkItem.builder(item).multiplier(1)
                                    .factor(amount + item.getAmount() - (amount % item.getAmount()))
                                    .chance(PositionedStack.CHANCE_FULL).build());
                }
            }
        }
    }

}
