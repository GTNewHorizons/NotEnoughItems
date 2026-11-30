package codechicken.nei.recipe.stackinfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;

import codechicken.nei.api.IStackStringifyHandler;
import codechicken.nei.item.ItemFluidDisplay;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.ReflectionHelper;

public class GTFluidStackStringifyHandler implements IStackStringifyHandler {

    protected static Class<?> itemFluidDisplay = null;
    protected static Method getFluidFromDisplayStack = null;
    private static Method getGTFluidAmount = null;
    protected static Class<?> gtMetaGeneratedTool = null;
    protected static Field playSound = null;

    private static final Supplier<Item> AE2FC_FLUID_PACKET = Suppliers
            .memoize(() -> GameRegistry.findItem("ae2fc", "fluid_packet"));
    private static final Supplier<Item> AE2FC_FLUID_DROP = Suppliers
            .memoize(() -> GameRegistry.findItem("ae2fc", "fluid_drop"));

    static {
        try {
            final ClassLoader loader = GTFluidStackStringifyHandler.class.getClassLoader();
            final Class<?> gtUtility = ReflectionHelper
                    .getClass(loader, "gregtech.api.util.GTUtility", "gregtech.api.util.GT_Utility");

            itemFluidDisplay = ReflectionHelper.getClass(
                    loader,
                    "gregtech.common.items.ItemFluidDisplay",
                    "gregtech.common.items.GT_FluidDisplayItem");
            getFluidFromDisplayStack = gtUtility.getMethod("getFluidFromDisplayStack", ItemStack.class);

            try {
                getGTFluidAmount = gtUtility.getMethod("getFluidAmount", FluidStack.class);
            } catch (NoSuchMethodException ignored) {
                /* GregTech without long fluid stacks */
            }

            gtMetaGeneratedTool = ReflectionHelper.getClass(
                    loader,
                    "gregtech.api.items.MetaGeneratedTool",
                    "gregtech.api.items.GT_MetaGenerated_Tool");
            playSound = gtMetaGeneratedTool.getDeclaredField("playSound");
        } catch (Exception ignored) {
            /* Do nothing */
        }
    }

    /** GregTech fluid stacks can hold more than {@link FluidStack#amount} does */
    public static long getFluidAmount(FluidStack fluidStack) {

        if (getGTFluidAmount != null) {
            try {
                return (long) getGTFluidAmount.invoke(null, fluidStack);
            } catch (Exception ignored) {}
        }

        return fluidStack.amount;
    }

    @Override
    public NBTTagCompound convertItemStackToNBT(ItemStack stack, boolean saveStackSize) {

        if (stack != null && isFluidDisplayItem(stack)) {
            final FluidStack fluidStack = getFluid(stack);

            if (fluidStack != null) {
                final NBTTagCompound nbTag = new NBTTagCompound();
                nbTag.setString(FluidDisplayStackStringifyHandler.NBT_FLUID_NAME, fluidStack.getFluid().getName());
                nbTag.setLong("Count", saveStackSize ? getFluidAmount(fluidStack) : 144);
                return nbTag;
            }
        }

        return null;
    }

    @Override
    public ItemStack convertNBTToItemStack(NBTTagCompound nbtTag) {

        if (nbtTag.hasKey("gtFluidName")) {
            final String fluidName = nbtTag.getString("gtFluidName");
            final Fluid fluid = FluidRegistry.getFluid(fluidName);

            if (fluid != null) {
                return ItemFluidDisplay.createStack(fluid, nbtTag.getLong("Count"));
            }
        }

        return null;
    }

    @Override
    public FluidStack getFluid(ItemStack stack) {
        final Item item = stack.getItem();

        try {
            if (getFluidFromDisplayStack != null && itemFluidDisplay != null && itemFluidDisplay.isInstance(item)) {
                final Object obj = getFluidFromDisplayStack.invoke(null, stack);

                if (obj != null) {
                    return (FluidStack) obj;
                }

                final Fluid fluid = FluidRegistry.getFluid(stack.getItemDamage());

                if (fluid != null) {
                    return new FluidStack(fluid, 0);
                }

            } else if (item == AE2FC_FLUID_PACKET.get()) {
                NBTTagCompound nbtTag = stack.getTagCompound();

                return FluidStack.loadFluidStackFromNBT((NBTTagCompound) nbtTag.getTag("FluidStack"));
            } else if (item == AE2FC_FLUID_DROP.get()) {
                NBTTagCompound nbtTag = stack.getTagCompound();
                Fluid fluid = FluidRegistry.getFluid(nbtTag.getString("Fluid").toLowerCase());

                if (fluid != null) {
                    return new FluidStack(fluid, stack.stackSize);
                }
            }
        } catch (Exception e) {}

        return null;
    }

    @Override
    public ItemStack normalizeRecipeQueryStack(ItemStack stack) {
        final Item item = stack.getItem();

        if (gtMetaGeneratedTool != null && gtMetaGeneratedTool.isInstance(item)) {
            final int damage = stack.getItemDamage();
            if (damage > 0 && damage < Short.MAX_VALUE
                    && (damage & 1) == 1
                    && stack.hasTagCompound()
                    && stack.getTagCompound().getCompoundTag("GT.ToolStats").getBoolean("Electric")) {
                final ItemStack normalized = stack.copy();
                normalized.setItemDamage(damage - 1);
                return normalized;
            }
            return null;
        }

        if (item == AE2FC_FLUID_DROP.get() || item == AE2FC_FLUID_PACKET.get()) {
            final FluidStack fluidStack = getFluid(stack);

            if (fluidStack != null) {
                return ItemFluidDisplay.createStack(fluidStack);
            }
        }

        return null;
    }

    @Override
    public void pauseItemDamageSound(boolean pause) {
        if (playSound != null) {
            try {
                playSound.setBoolean(null, !pause);
            } catch (Exception e) {}
        }

    }

    @Override
    public boolean isFluidDisplayItem(ItemStack stack) {
        final Item item = stack.getItem();
        return (itemFluidDisplay != null && itemFluidDisplay.isInstance(item)) || item == AE2FC_FLUID_PACKET.get();
    }

}
