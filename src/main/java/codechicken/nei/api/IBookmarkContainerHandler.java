package codechicken.nei.api;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.InventoryCraftResult;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.inventory.SlotCrafting;
import net.minecraft.item.ItemStack;

public interface IBookmarkContainerHandler {

    /**
     * Items currently in the container's own storage, i.e. in the slots returned by {@link #getStorageSlots}.
     */
    default List<ItemStack> getStorageStacks(GuiContainer guiContainer) {
        final List<Slot> slots = guiContainer.inventorySlots.inventorySlots;
        final List<ItemStack> stacks = new ArrayList<>();

        for (int index : getStorageSlots(guiContainer)) {
            final Slot slot = slots.get(index);

            if (slot.getHasStack()) {
                stacks.add(slot.getStack().copy());
            }
        }

        return stacks;
    }

    /**
     * Indexes of the container's own storage slots.
     * <p>
     * Tries to identify player owned/crafting slots and skips them. If player's slots are not detected returns slots
     * without last 36 slots(previous default behaviour).
     */
    default List<Integer> getStorageSlots(GuiContainer guiContainer) {
        final List<Slot> slots = guiContainer.inventorySlots.inventorySlots;
        final List<Integer> storage = new ArrayList<>();
        boolean hasPlayerSlots = false;

        for (Slot slot : slots) {
            if (slot.inventory instanceof InventoryPlayer) {
                hasPlayerSlots = true;
                break;
            }
        }

        if (!hasPlayerSlots) {
            for (int i = 0; i < slots.size() - 4 * 9; i++) {
                storage.add(i);
            }

            return storage;
        }

        final EntityPlayer player = guiContainer.mc.thePlayer;

        for (int i = 0; i < slots.size(); i++) {
            final Slot slot = slots.get(i);

            if (isStorageSlot(slot) && (!slot.getHasStack() || slot.canTakeStack(player))) {
                storage.add(i);
            }
        }

        return storage;
    }

    void pullBookmarkItemsFromContainer(GuiContainer guiContainer, ArrayList<ItemStack> realItems);

    static boolean isStorageSlot(Slot slot) {
        return !(slot.inventory instanceof InventoryPlayer || slot.inventory instanceof InventoryCrafting
                || slot.inventory instanceof InventoryCraftResult
                || slot instanceof SlotCrafting);
    }
}
