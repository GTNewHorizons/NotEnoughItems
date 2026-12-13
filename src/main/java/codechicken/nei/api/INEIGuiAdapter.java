package codechicken.nei.api;

import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import codechicken.nei.VisiblityData;

/**
 * Lets you just override those things you want to
 */
public class INEIGuiAdapter implements INEIGuiHandler {

    static final Pattern SPECIAL_REGEX_CHARS = Pattern.compile("[{}()\\[\\].+*?^$\\\\|]");

    // Kept for backward compatibility with subclasses calling super on these methods.
    @Override
    public VisiblityData modifyVisiblity(GuiContainer gui, VisiblityData currentVisibility) {
        return INEIGuiHandler.super.modifyVisiblity(gui, currentVisibility);
    }

    @Override
    public Iterable<Integer> getItemSpawnSlots(GuiContainer gui, ItemStack item) {
        return INEIGuiHandler.super.getItemSpawnSlots(gui, item);
    }

    @Override
    public List<TaggedInventoryArea> getInventoryAreas(GuiContainer gui) {
        return INEIGuiHandler.super.getInventoryAreas(gui);
    }

    @Override
    public boolean handleDragNDrop(GuiContainer gui, int mousex, int mousey, ItemStack draggedStack, int button) {
        return INEIGuiHandler.super.handleDragNDrop(gui, mousex, mousey, draggedStack, button);
    }

    @Override
    public boolean hideItemPanelSlot(GuiContainer gui, int x, int y, int w, int h) {
        return INEIGuiHandler.super.hideItemPanelSlot(gui, x, y, w, h);
    }

    protected String formattingText(String displayName) {
        return SPECIAL_REGEX_CHARS.matcher(EnumChatFormatting.getTextWithoutFormattingCodes(displayName))
                .replaceAll("\\\\$0");
    }
}
