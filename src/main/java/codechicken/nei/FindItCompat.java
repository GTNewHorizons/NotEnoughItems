package codechicken.nei;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import com.gtnh.findit.FindItNetwork;
import com.gtnh.findit.service.blockfinder.FindBlockRequest;
import com.gtnh.findit.service.itemfinder.FindItemRequest;

import codechicken.nei.recipe.StackInfo;

public final class FindItCompat {

    private FindItCompat() {}

    public static boolean isLoaded() {
        return NEIModContainer.isFindItLoaded();
    }

    public static boolean canFindBlock(ItemStack stack) {
        return isLoaded() && stack != null
                && stack.getItem() != null
                && Block.getBlockFromItem(stack.getItem()) != Blocks.air;
    }

    public static boolean findItem(ItemStack stack) {
        if (!isLoaded() || stack == null || stack.getItem() == null) return false;
        FindItNetwork.CHANNEL.sendToServer(new FindItemRequest(StackInfo.withAmount(stack, 1)));
        return true;
    }

    public static boolean findBlock(ItemStack stack) {
        if (!canFindBlock(stack)) return false;
        FindItNetwork.CHANNEL
                .sendToServer(new FindBlockRequest(Block.getBlockFromItem(stack.getItem()), stack.getItemDamage()));
        return true;
    }
}
