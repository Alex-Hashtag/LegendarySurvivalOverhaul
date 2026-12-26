package sfiomn.legendarysurvivaloverhaul.common.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.NotNull;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWaterFluid;
import sfiomn.legendarysurvivaloverhaul.common.items.FreshWaterBucketItem;

import java.util.function.Supplier;

/**
 * The block of fresh water. A source (level 0) keeps the portions it has left in {@link #USES}, flowing water ignores it.
 */
public class FreshWaterBlock extends LiquidBlock
{
    public static final IntegerProperty USES = FreshWaterFluid.USES;

    public FreshWaterBlock(Supplier<? extends FlowingFluid> fluid, Properties properties)
    {
        super(fluid, properties);
        registerDefaultState(defaultBlockState().setValue(USES, FreshWaterFluid.MAX_USES));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.@NotNull Builder<Block, BlockState> builder)
    {
        super.createBlockStateDefinition(builder);
        builder.add(USES);
    }

    @Override
    @SuppressWarnings("deprecation")
    public @NotNull FluidState getFluidState(@NotNull BlockState state)
    {
        FluidState fluidState = super.getFluidState(state);
        return fluidState.isSource() ? fluidState.setValue(USES, state.getValue(USES)) : fluidState;
    }

    // The bucket keeps what the source had left
    @Override
    public @NotNull ItemStack pickupBlock(@NotNull LevelAccessor level, @NotNull BlockPos pos, BlockState state)
    {
        if (state.getValue(LEVEL) != 0)
            return ItemStack.EMPTY;

        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 11);
        return FreshWaterBucketItem.withUses(state.getValue(USES));
    }
}
