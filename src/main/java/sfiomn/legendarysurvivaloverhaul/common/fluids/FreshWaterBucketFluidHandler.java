package sfiomn.legendarysurvivaloverhaul.common.fluids;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.wrappers.FluidBucketWrapper;
import org.jetbrains.annotations.NotNull;
import sfiomn.legendarysurvivaloverhaul.common.items.FreshWaterBucketItem;
import sfiomn.legendarysurvivaloverhaul.registry.FluidRegistry;

/**
 * Lets tanks and machines empty a fresh water bucket: it holds 100 mB per portion left, taken all at once.
 */
public class FreshWaterBucketFluidHandler extends FluidBucketWrapper
{
    public FreshWaterBucketFluidHandler(ItemStack container)
    {
        super(container);
    }

    @Override
    public @NotNull FluidStack getFluid()
    {
        if (!(container.getItem() instanceof FreshWaterBucketItem))
            return FluidStack.EMPTY;
        return new FluidStack(FluidRegistry.FRESH_WATER.get(), FreshWaterBucketItem.getUses(container) * FreshWaterFluid.MB_PER_USE);
    }

    @Override
    public @NotNull FluidStack drain(FluidStack resource, @NotNull FluidAction action)
    {
        FluidStack fluidStack = getFluid();
        if (fluidStack.isEmpty() || resource.getFluid() != fluidStack.getFluid())
            return FluidStack.EMPTY;
        return drain(resource.getAmount(), action);
    }

    @Override
    public @NotNull FluidStack drain(int maxDrain, @NotNull FluidAction action)
    {
        FluidStack fluidStack = getFluid();
        if (container.getCount() != 1 || fluidStack.isEmpty() || maxDrain < fluidStack.getAmount())
            return FluidStack.EMPTY;

        if (action.execute())
            setFluid(FluidStack.EMPTY);
        return fluidStack;
    }
}
