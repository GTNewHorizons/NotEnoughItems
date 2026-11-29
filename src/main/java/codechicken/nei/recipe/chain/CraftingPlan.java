package codechicken.nei.recipe.chain;

import static codechicken.nei.NEIClientUtils.translate;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import codechicken.nei.ItemStackAmount;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.bookmark.BookmarkItem;
import codechicken.nei.recipe.AutoCraftingManager;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.StackInfo;

public class CraftingPlan {

    private static final int MAX_LINES = 10;

    public final ItemStackAmount toCraft = new ItemStackAmount();
    public final ItemStackAmount missing = new ItemStackAmount();

    /** Plans a run of the chain, which nothing else may use, against the inventory of the GUI. */
    public static CraftingPlan of(RecipeChainMath math, GuiContainer gui) {
        if (math == null) return new CraftingPlan();

        final ItemStackAmount inventory = ItemStackAmount.of(gui);
        if (!math.hasMasterRoot()) math.createMasterRoot();

        final List<BookmarkItem> initialItems = AutoCraftingManager.prepareInitialItems(math, inventory);
        math.initialItems.clear();
        math.initialItems.addAll(initialItems);
        inventory.values().forEach(stack -> math.initialItems.add(BookmarkItem.of(-1, stack)));
        math.refresh();

        return analyze(math, gui);
    }

    public static CraftingPlan analyze(RecipeChainMath math, GuiContainer gui) {
        final CraftingPlan plan = new CraftingPlan();

        for (BookmarkItem item : math.recipeResults) {
            final long amount = item.getAmount();
            if (amount <= 0 || item.getMultiplier() <= 0 || RecipeChainMath.ROOT_RECIPE_ID.equals(item.recipeId)) {
                continue;
            }

            final RecipeHandlerRef handler = item.recipeId != null ? RecipeHandlerRef.of(item.recipeId) : null;
            (handler != null && handler.canCraft(gui) ? plan.toCraft : plan.missing)
                    .add(item.itemStack, item.getStackSize(amount));
        }

        for (BookmarkItem item : math.recipeIngredients) {
            final long amount = math.requiredAmount.containsKey(math.preferredItems.get(item)) ? 0
                    : math.requiredAmount.getOrDefault(item, item.getAmount());
            if (amount > 0) plan.missing.add(item.itemStack, item.getStackSize(amount));
        }

        return plan;
    }

    public List<String> toTooltip() {
        final List<String> lines = new ArrayList<>();
        addLines(lines, "autocraft.preview.will_craft", this.toCraft, EnumChatFormatting.GREEN);
        addLines(lines, "autocraft.preview.missing", this.missing, EnumChatFormatting.RED);
        if (this.missing.isEmpty())
            lines.add(EnumChatFormatting.GREEN + translate("autocraft.preview.nothing_missing"));
        return lines;
    }

    private static void addLines(List<String> lines, String title, ItemStackAmount items, EnumChatFormatting color) {
        final List<ItemStack> stacks = items.values();
        if (stacks.isEmpty()) return;

        lines.add(EnumChatFormatting.GRAY + translate(title));
        stacks.stream().limit(MAX_LINES).forEach(stack -> lines.add("  " + color + formatStack(stack)));

        if (stacks.size() > MAX_LINES) {
            lines.add(
                    EnumChatFormatting.DARK_GRAY + "  "
                            + translate("autocraft.preview.more", stacks.size() - MAX_LINES));
        }
    }

    public static String formatStack(ItemStack stack) {
        final long amount = StackInfo.getAmountLong(stack);
        final String count = StackInfo.isFluidDisplayItem(stack) ? NEIClientUtils.formatFluid(amount)
                : NEIClientUtils.formatNumber(amount) + "x";
        return count + " " + EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName());
    }
}
