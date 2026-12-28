package codechicken.nei.api;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.inventory.SlotCrafting;
import net.minecraft.item.ItemStack;

public interface IBookmarkContainerHandler {

    default List<ItemStack> getStorageStacks(GuiContainer guiContainer) {
        final List<ItemStack> stacks = new ArrayList<>();

        for (Slot slot : guiContainer.inventorySlots.inventorySlots) {
            if (slot.getHasStack() && isStorageSlot(guiContainer, slot)) {
                stacks.add(slot.getStack().copy());
            }
        }

        return stacks;
    }

    default boolean isStorageSlot(GuiContainer guiContainer, Slot slot) {
        return !(slot.inventory instanceof InventoryPlayer || slot instanceof SlotCrafting)
                && slot.canTakeStack(guiContainer.mc.thePlayer);
    }

    void pullBookmarkItemsFromContainer(GuiContainer guiContainer, ArrayList<ItemStack> realItems);
}
