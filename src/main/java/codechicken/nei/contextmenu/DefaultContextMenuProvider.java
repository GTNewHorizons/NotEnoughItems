package codechicken.nei.contextmenu;

import static codechicken.nei.NEIClientUtils.ALT_HASH;
import static codechicken.nei.NEIClientUtils.CTRL_HASH;
import static codechicken.nei.NEIClientUtils.SHIFT_HASH;
import static codechicken.nei.NEIClientUtils.translate;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;

import codechicken.nei.BookmarkContainerInfo;
import codechicken.nei.FavoriteRecipes;
import codechicken.nei.FindItCompat;
import codechicken.nei.ItemPanels;
import codechicken.nei.ItemStackAmount;
import codechicken.nei.KeyManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.api.IContextMenuProvider;
import codechicken.nei.api.ShortcutInputHandler;
import codechicken.nei.bookmark.BookmarkGrid;
import codechicken.nei.bookmark.BookmarkItem;
import codechicken.nei.bookmark.BookmarkItem.BookmarkItemType;
import codechicken.nei.bookmark.BookmarkPayload;
import codechicken.nei.bookmark.BookmarksGridSlot;
import codechicken.nei.bookmark.tree.GuiCraftingTree;
import codechicken.nei.recipe.AutoCraftingManager;
import codechicken.nei.recipe.GuiFavoriteButton;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;
import codechicken.nei.recipe.HoveredRecipe;
import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.RecipeCatalysts;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.StackInfo;
import codechicken.nei.recipe.VoltageTierFilter;
import codechicken.nei.recipe.chain.CraftingPlan;
import codechicken.nei.recipe.chain.RecipeChainMath;
import codechicken.nei.util.NEIMouseUtils;

public class DefaultContextMenuProvider implements IContextMenuProvider {

    private static final int MAX_FIND_ENTRIES = 20;

    @Override
    public void addEntries(ContextMenuContext context, ContextMenu menu) {

        if (context.gui instanceof GuiCraftingTree tree && tree.getHoveredRecipeToggle() != null) {
            menu.add(click("bookmark.tree.item.toggle_recipe", ALT_HASH, 0, tree.getHoveredRecipeToggle()));
            menu.addSeparator();
        }

        if (context.isGroup()) {
            addGroupEntries(context, menu, false);
        } else if (context.stack != null) {
            addItemEntries(context, menu);

            if (context.groupId > BookmarkGrid.DEFAULT_GROUP_ID) {
                menu.addSeparator().add(
                        ContextMenuEntry.submenu(
                                translate("context.group"),
                                () -> addGroupEntries(context, new ContextMenu(), true).getEntries()));
            }

            if (context.gui instanceof GuiRecipe && VoltageTierFilter.getTierCount() > 0) {
                menu.addSeparator().add(ContextMenuEntry.submenu(translate("context.voltage"), this::voltageEntries));
            }
        }
    }

    private List<ContextMenuEntry> voltageEntries() {
        final List<ContextMenuEntry> entries = new ArrayList<>();

        for (int tier = 0; tier < VoltageTierFilter.getTierCount(); tier++) {
            final int value = tier;
            entries.add(
                    ContextMenuEntry.action(
                            checked(tier == VoltageTierFilter.getMaxTier(), VoltageTierFilter.getTierName(tier)),
                            () -> VoltageTierFilter.setMaxTier(value)));
        }

        entries.add(ContextMenuEntry.separator());
        entries.add(
                ContextMenuEntry.action(
                        checked(VoltageTierFilter.hideRecipes(), translate("context.voltage.hide")),
                        VoltageTierFilter::toggleHide));
        return entries;
    }

    private static String checked(boolean checked, String label) {
        return (checked ? "\u2714 " : "    ") + label;
    }

    protected void addItemEntries(ContextMenuContext context, ContextMenu menu) {
        final ItemStack stack = context.stack;
        final GuiContainer gui = context.gui;
        final Point mouse = context.mouse;
        final RecipeHandlerRef handler = context.recipe != null ? RecipeHandlerRef.of(context.recipe.recipeId) : null;
        final boolean ownRecipe = context.recipe != null && context.recipe.source != HoveredRecipe.Source.OTHER;
        final BookmarkGrid grid = ItemPanels.bookmarkPanel.getGrid();

        menu.add(entry("context.recipes", "recipe.recipe", 0, () -> ShortcutInputHandler.openRecipes(stack, mouse)));
        menu.add(entry("context.usages", "recipe.usage", 0, () -> GuiUsageRecipe.openRecipeGui("item", stack)));
        menu.addSeparator();

        if (handler != null && NEIClientConfig.autocraftingEnabled()) {
            menu.add(
                    craft(
                            context,
                            "context.craft",
                            SHIFT_HASH,
                            () -> ShortcutInputHandler.createAutoCraftingMath(stack, true, mouse),
                            stack));
            menu.add(
                    craft(
                            context,
                            "context.craft_missing",
                            SHIFT_HASH | CTRL_HASH,
                            () -> ShortcutInputHandler.createAutoCraftingMath(stack, false, mouse),
                            stack));
        }

        if (handler != null && handler.canFillCraftingGrid(gui)) {
            menu.add(entry("context.fill_grid", "gui.overlay", SHIFT_HASH, () -> handler.fillCraftingGrid(gui, 0)));

            if (handler.allowedTransferAlghoritm(gui)) {
                // a bookmark fills its own amount, anything else one recipe
                final int multiplier = context.bookmarkSlot != null
                        ? (int) Math.max(1, Math.min(64, context.bookmarkSlot.getMultiplier()))
                        : 1;
                menu.add(
                        entry(
                                context.bookmarkSlot != null ? "itempanel.fill_crafting_grid_quantity"
                                        : "recipe.overlay.fillCraftingGridOnce",
                                "gui.overlay",
                                SHIFT_HASH | CTRL_HASH,
                                () -> handler.fillCraftingGrid(gui, multiplier)));
            }
        }

        if (handler != null && handler.canUseOverlayRenderer(gui)) {
            menu.add(entry("context.overlay", "gui.overlay", 0, () -> handler.useOverlayRenderer(gui)));
        }

        if (context.groupId > BookmarkGrid.DEFAULT_GROUP_ID && grid.isCraftingMode(context.groupId)) {
            menu.add(
                    entry(
                            "context.group.crafting_tree",
                            null,
                            0,
                            () -> GuiCraftingTree.openCraftingTreeGui(grid, context.groupId)));
        } else if (handler != null && context.recipe.source == HoveredRecipe.Source.RECIPE_GUI) {
            menu.add(
                    entry(
                            "context.group.crafting_tree",
                            null,
                            0,
                            () -> GuiFavoriteButton.openCraftingTree(Recipe.of(handler))));
        }

        menu.addSeparator();
        addBookmarkEntries(context, menu, ownRecipe);

        if (BookmarkContainerInfo.getBookmarkContainerHandler(gui) != null) {
            menu.add(
                    entry(
                            "context.pull_items",
                            "bookmark.pull_items",
                            0,
                            () -> ShortcutInputHandler.pullRecipeItems(stack, false, mouse)));
        }

        if (!(gui instanceof GuiRecipe) && NEIClientConfig.canCheatItem(stack) && NEIClientConfig.hasSMPCounterPart()) {
            menu.add(click("itempanel.infinite_item", CTRL_HASH, 0, () -> NEIClientUtils.giveInfiniteItem(stack)));
        }

        if (FindItCompat.isLoaded()) {
            final String findKey = KeyManager.getKeyBinding("gui.xu_ping") != null ? "gui.xu_ping"
                    : "gui.findit.find_item";
            menu.addSeparator().add(entry("context.find_nearby", findKey, 0, () -> FindItCompat.findItem(stack)));
            addFindMachineEntry(stack, handler, menu);
        }

        menu.addSeparator().add(ContextMenuEntry.submenu(translate("context.copy"), () -> {
            final List<ContextMenuEntry> entries = new ArrayList<>();
            entries.add(
                    entry(
                            "context.copy_name",
                            "copy.name",
                            CTRL_HASH,
                            () -> ShortcutInputHandler.copyItemStackName(stack)));
            entries.add(
                    entry(
                            "context.copy_id",
                            "copy.identifier",
                            CTRL_HASH,
                            () -> ShortcutInputHandler.copyItemStackID(stack)));
            if (stack.getItem() != null && OreDictionary.getOreIDs(stack).length > 0) {
                entries.add(
                        entry(
                                "context.copy_oredict",
                                "copy.oredict",
                                CTRL_HASH,
                                () -> ShortcutInputHandler.copyItemStackOreDictionary(stack)));
            }
            return entries;
        }));

        if (NEIClientConfig.hasSMPCounterPart()) {
            menu.add(
                    entry(
                            "context.chat_link",
                            "bookmark.chat_link",
                            CTRL_HASH,
                            () -> ShortcutInputHandler.sendRecipeInChatLink(stack, false, mouse)));
            // a bookmark that isn't a recipe's result would send the same item link
            if (ownRecipe
                    && (context.bookmarkSlot == null || context.bookmarkSlot.getType() == BookmarkItemType.RESULT)) {
                menu.add(
                        entry(
                                "context.chat_link_recipe",
                                "bookmark.chat_link",
                                SHIFT_HASH | CTRL_HASH,
                                () -> ShortcutInputHandler.sendRecipeInChatLink(stack, true, mouse)));
            }
        }
    }

    protected void addBookmarkEntries(ContextMenuContext context, ContextMenu menu, boolean ownRecipe) {
        final ItemStack stack = context.stack;
        final Point mouse = context.mouse;
        final BookmarksGridSlot slot = context.bookmarkSlot;

        if (slot != null) {
            final boolean hasRecipe = slot.getRecipeId() != null && slot.getType() != BookmarkItemType.ITEM;
            menu.add(bookmark("context.remove_bookmark", 0, stack, false, false, mouse));

            if (hasRecipe) {
                menu.add(bookmark("context.remove_recipe", SHIFT_HASH, stack, true, false, mouse));
            }

            if (hasRecipe && slot.getGroup().crafting != null && !slot.getGroup().collapsed) {
                final BookmarkGrid grid = ItemPanels.bookmarkPanel.getGrid();
                final boolean collapsed = slot.getGroup().collapsedRecipes
                        .contains(grid.getCollapsibleRecipe(slot.getGroupId(), slot.getRecipeId()));
                menu.add(
                        click(
                                collapsed ? "context.recipe.expand" : "context.recipe.collapse",
                                ALT_HASH,
                                0,
                                () -> grid.toggleCollapsedRecipe(slot.getGroupId(), slot.getRecipeId())));
            }
        } else if (NEIClientConfig.isEnabled() && !NEIClientConfig.isBookmarkPanelHidden()) {
            menu.add(bookmark("context.bookmark", 0, stack, false, false, mouse));

            if (StackInfo.getAmount(stack) > 0) {
                menu.add(bookmark("context.bookmark_count", CTRL_HASH, stack, false, true, mouse));
            }

            if (ownRecipe) {
                menu.add(bookmark("context.bookmark_recipe", SHIFT_HASH, stack, true, false, mouse));
                menu.add(bookmark("context.bookmark_recipe_count", SHIFT_HASH | CTRL_HASH, stack, true, true, mouse));
            }

            if (context.recipe != null && context.recipe.source == HoveredRecipe.Source.ITEM_PANEL
                    && FavoriteRecipes.contains(stack)) {
                menu.add(
                        entry(
                                "recipe.favorite.bookmark_recipe",
                                "bookmark.favorite",
                                SHIFT_HASH,
                                () -> ShortcutInputHandler.saveFavoriteTree(stack, mouse)));
            }
        }
    }

    private static ContextMenuEntry bookmark(String label, int modifiers, ItemStack stack, boolean saveIngredients,
            boolean saveStackSize, Point mouse) {
        return entry(
                label,
                "bookmark.add",
                modifiers,
                () -> ShortcutInputHandler.saveRecipeInBookmark(stack, saveIngredients, saveStackSize, mouse));
    }

    protected void addFindMachineEntry(ItemStack stack, RecipeHandlerRef handler, ContextMenu menu) {
        final List<ItemStack> machines = handler == null ? new ArrayList<>()
                : RecipeCatalysts.getRecipeCatalysts(handler.handler).stream().map(catalyst -> catalyst.item)
                        .filter(FindItCompat::canFindBlock).collect(Collectors.toList());

        if (!machines.isEmpty()) {
            menu.add(
                    ContextMenuEntry.submenu(
                            translate("context.find_machine"),
                            () -> findEntries(machines, false, FindItCompat::findBlock)));
        } else if (FindItCompat.canFindBlock(stack)) {
            menu.add(entry("context.find_block", "gui.findit.find_block", 0, () -> FindItCompat.findBlock(stack)));
        }
    }

    /**
     * @param fromItem the entries are for the submenu of one of the group's bookmarks, which leaves out what the
     *                 bookmark's own entries already do and shows no keys, as they act on the bookmark
     */
    protected ContextMenu addGroupEntries(ContextMenuContext context, ContextMenu menu, boolean fromItem) {
        final int groupId = context.groupId;
        final BookmarkGrid grid = ItemPanels.bookmarkPanel.getGrid();

        if (grid.getGroup(groupId) == null) return menu;

        if (grid.isCraftingMode(groupId) && !fromItem) {
            if (NEIClientConfig.autocraftingEnabled()) {
                menu.add(
                        craft(
                                context,
                                "context.group.craft_all",
                                SHIFT_HASH,
                                () -> ShortcutInputHandler.createGroupCraftingMath(groupId, true),
                                null));
                menu.add(
                        craft(
                                context,
                                "context.group.craft_missing",
                                SHIFT_HASH | CTRL_HASH,
                                () -> ShortcutInputHandler.createGroupCraftingMath(groupId, false),
                                null));
            }
            menu.add(
                    entry(
                            "context.group.crafting_tree",
                            "bookmark.open_crafting_tree",
                            0,
                            () -> GuiCraftingTree.openCraftingTreeGui(grid, groupId)));
        }

        if (BookmarkContainerInfo.getBookmarkContainerHandler(context.gui) != null && !fromItem) {
            menu.addSeparator();
            menu.add(
                    entry(
                            "context.group.pull_items",
                            "bookmark.pull_items",
                            0,
                            () -> ItemPanels.bookmarkPanel.pullBookmarkItems(groupId, false)));
            menu.add(
                    entry(
                            "context.group.pull_missing",
                            "bookmark.pull_items",
                            SHIFT_HASH,
                            () -> ItemPanels.bookmarkPanel.pullBookmarkItems(groupId, true)));
        }

        menu.addSeparator();
        if (groupId == BookmarkGrid.DEFAULT_GROUP_ID) {
            menu.add(click("bookmark.group.toggle_mode", 0, 0, () -> grid.toggleViewMode(groupId)));
        }
        menu.add(
                click(
                        grid.getGroup(groupId).collapsed ? "context.group.expand" : "context.group.collapse",
                        groupId == BookmarkGrid.DEFAULT_GROUP_ID ? ALT_HASH : 0,
                        0,
                        () -> grid.toggleCollapsedState(groupId)));
        menu.add(
                click(
                        grid.isCraftingMode(groupId) ? "context.group.chain_off" : "context.group.chain_on",
                        0,
                        1,
                        () -> grid.toggleCraftingMode(groupId)));

        if (FindItCompat.isLoaded()) {
            menu.addSeparator().add(
                    ContextMenuEntry.submenu(
                            translate("context.group.find_missing"),
                            () -> findEntries(missingGroupItems(context.gui, groupId), true, FindItCompat::findItem)));
        }

        menu.addSeparator();

        if (NEIClientConfig.hasSMPCounterPart()) {
            menu.add(
                    entry(
                            "context.group.chat_link",
                            "bookmark.chat_link",
                            CTRL_HASH,
                            () -> NEIClientUtils.sendChatItemLink(BookmarkPayload.of(groupId).toNBT())));
        }

        menu.add(
                entry(
                        "context.group.remove",
                        "bookmark.remove_recipe",
                        SHIFT_HASH,
                        () -> ItemPanels.bookmarkPanel.removeGroup(groupId)));

        if (fromItem) menu.getEntries().forEach(entry -> entry.hint(null));
        return menu;
    }

    protected static List<ItemStack> missingGroupItems(GuiContainer gui, int groupId) {
        final BookmarkGrid grid = ItemPanels.bookmarkPanel.getGrid();

        if (grid.isCraftingMode(groupId)) {
            return CraftingPlan.of(ShortcutInputHandler.createGroupCraftingMath(groupId, false), gui).missing.values();
        }

        final RecipeChainMath math = grid.createRecipeChainMath(groupId);
        final List<ItemStack> missing = new ArrayList<>();

        if (math != null) {
            for (BookmarkItem item : AutoCraftingManager.prepareInitialItems(math, ItemStackAmount.of(gui))) {
                missing.add(item.getItemStack(item.getAmount()));
            }
        }

        return missing;
    }

    private static List<ContextMenuEntry> findEntries(List<ItemStack> stacks, boolean withAmount,
            Consumer<ItemStack> find) {
        return stacks.stream().limit(MAX_FIND_ENTRIES).map(stack -> {
            final String label = withAmount ? CraftingPlan.formatStack(stack) : stack.getDisplayName();
            return ContextMenuEntry.action(label, () -> find.accept(stack));
        }).collect(Collectors.toList());
    }

    protected static ContextMenuEntry craft(ContextMenuContext context, String label, int modifiers,
            Supplier<RecipeChainMath> math, ItemStack target) {
        final Supplier<CraftingPlan> plan = Suppliers.memoize(() -> CraftingPlan.of(math.get(), context.gui));

        return entry(label, "gui.craft_items", modifiers, () -> AutoCraftingManager.runProcessing(math.get(), target))
                .tooltip(() -> plan.get().toTooltip()).highlight(() -> plan.get().missing.values());
    }

    protected static ContextMenuEntry entry(String label, String keyIdent, int modifiers, Runnable action) {
        return ContextMenuEntry.action(translate(label), action)
                .hint(keyIdent != null ? KeyManager.getKeyName(keyIdent, modifiers) : null);
    }

    protected static ContextMenuEntry click(String label, int modifiers, int button, Runnable action) {
        return ContextMenuEntry.action(translate(label), action)
                .hint(NEIClientUtils.getKeyName(modifiers, NEIMouseUtils.MOUSE_BTN_LMB + button));
    }
}
