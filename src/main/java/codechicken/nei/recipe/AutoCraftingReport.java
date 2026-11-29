package codechicken.nei.recipe;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import net.minecraft.event.HoverEvent;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

import codechicken.nei.ItemStackAmount;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.Recipe.RecipeId;
import codechicken.nei.recipe.chain.CraftingPlan;

final class AutoCraftingReport {

    private static final int MAX_ITEMS = 8;

    private AutoCraftingReport() {}

    /** @param plan the chain after the run, or null if the run was interrupted */
    static void post(Map<RecipeId, Long> crafted, CraftingPlan plan, ItemStack target) {
        final ItemStackAmount made = new ItemStackAmount();
        final List<ItemStack> missing = plan != null ? plan.missing.values() : Collections.emptyList();

        crafted.forEach((recipeId, times) -> {
            final RecipeHandlerRef handler = RecipeHandlerRef.of(recipeId);
            if (handler == null) return;

            for (PositionedStack result : handler.handler.getResultStacks(handler.recipeIndex)) {
                if (result != null && result.item != null && result.getChance() == PositionedStack.CHANCE_FULL) {
                    made.add(result.item, StackInfo.getAmountLong(result.item) * times);
                }
            }
        });

        if (plan != null && made.isEmpty() && missing.isEmpty()) return;

        final IChatComponent header = new ChatComponentTranslation(
                plan == null ? "nei.autocraft.report.interrupted"
                        : missing.isEmpty() ? "nei.autocraft.report.done" : "nei.autocraft.report.incomplete");
        header.getChatStyle()
                .setColor(plan != null && missing.isEmpty() ? EnumChatFormatting.GREEN : EnumChatFormatting.GOLD);
        if (target != null) header.appendText(" ").appendSibling(stack(target, EnumChatFormatting.WHITE, false));

        // addScheduledTask, as the run is on its own thread
        NEIClientUtils.mc().func_152344_a(() -> {
            NEIClientUtils.printChatMessage(header);
            printList("nei.autocraft.report.crafted", made.values(), EnumChatFormatting.GREEN);
            printList("nei.autocraft.report.missing", missing, EnumChatFormatting.RED);
        });
    }

    private static void printList(String key, List<ItemStack> stacks, EnumChatFormatting color) {
        if (stacks.isEmpty()) return;

        final IChatComponent line = new ChatComponentText("  ")
                .appendSibling(new ChatComponentTranslation(key).setChatStyle(style(EnumChatFormatting.GRAY)));

        for (int i = 0; i < Math.min(stacks.size(), MAX_ITEMS); i++) {
            line.appendText(i > 0 ? ", " : " ").appendSibling(stack(stacks.get(i), color, true));
        }

        if (stacks.size() > MAX_ITEMS) {
            line.appendText(" ").appendSibling(
                    new ChatComponentTranslation("nei.autocraft.preview.more", stacks.size() - MAX_ITEMS)
                            .setChatStyle(style(EnumChatFormatting.DARK_GRAY)));
        }

        NEIClientUtils.printChatMessage(line);
    }

    private static IChatComponent stack(ItemStack stack, EnumChatFormatting color, boolean withAmount) {
        final ChatStyle style = style(color);

        if (!StackInfo.isFluidDisplayItem(stack)) {
            final String nbt = StackInfo.withAmount(stack, 1).writeToNBT(new NBTTagCompound()).toString();
            style.setChatHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new ChatComponentText(nbt)));
        }

        final String name = EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName());
        return new ChatComponentText(withAmount ? CraftingPlan.formatStack(stack) : name).setChatStyle(style);
    }

    private static ChatStyle style(EnumChatFormatting color) {
        return new ChatStyle().setColor(color);
    }
}
