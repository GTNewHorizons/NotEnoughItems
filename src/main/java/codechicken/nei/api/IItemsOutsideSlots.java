package codechicken.nei.api;

import java.util.List;

import net.minecraft.item.ItemStack;

/**
 * Implemented by a container that holds items outside its slots, such as the fluid in a machine's tanks (as fluid
 * display stacks). NEI counts them as available, so crafting chains neither miss them nor craft them again.
 */
public interface IItemsOutsideSlots {

    List<ItemStack> getItemsOutsideSlots();
}
