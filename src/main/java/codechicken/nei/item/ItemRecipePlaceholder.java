package codechicken.nei.item;

import java.util.List;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import codechicken.nei.recipe.Recipe.RecipeId;
import codechicken.nei.recipe.StackInfo;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public class ItemRecipePlaceholder extends Item {

    public static final ItemRecipePlaceholder INSTANCE = new ItemRecipePlaceholder();

    private ItemRecipePlaceholder() {
        setUnlocalizedName("nei.recipePlaceholder");
    }

    public static ItemStack createStack(List<ItemStack> listedStacks) {
        final NBTTagList stackTags = new NBTTagList();

        for (ItemStack stack : listedStacks) {
            final NBTTagCompound stackTag = StackInfo.itemStackToNBT(stack);
            if (stackTag != null) stackTags.appendTag(stackTag);
        }

        final ItemStack placeholder = new ItemStack(INSTANCE);
        placeholder.setTagCompound(new NBTTagCompound());
        placeholder.getTagCompound().setTag("stacks", stackTags);
        return placeholder;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister register) {}

    @Override
    @SideOnly(Side.CLIENT)
    public void getSubItems(Item item, CreativeTabs tab, List<ItemStack> list) {}
}
