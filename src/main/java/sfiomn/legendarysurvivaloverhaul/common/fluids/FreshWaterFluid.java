package sfiomn.legendarysurvivaloverhaul.common.fluids;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import org.jetbrains.annotations.NotNull;
import sfiomn.legendarysurvivaloverhaul.common.blocks.FreshWaterBlock;
import sfiomn.legendarysurvivaloverhaul.registry.BlockRegistry;

/**
 * Clean water that runs out: a source holds up to {@link #MAX_USES} portions of {@link #MB_PER_USE} mB, and never refills itself.
 * It has the fluid type of vanilla water, so entities, sounds and fog treat it as water.
 */
public final class FreshWaterFluid
{
    public static final int MAX_USES = 10;
    public static final int MB_PER_USE = 100;

    // Portions left in a source, shared by the source fluid and its block
    public static final IntegerProperty USES = IntegerProperty.create("uses", 1, MAX_USES);

    // Surface of a source with one portion left, and of a full one (the same as vanilla water)
    private static final float MIN_HEIGHT = 3.0f / 9.0f;
    private static final float MAX_HEIGHT = 8.0f / 9.0f;

    private FreshWaterFluid()
    {
    }

    public static class Source extends BaseFlowingFluid.Source
    {
        public Source(Properties properties)
        {
            super(properties);
            registerDefaultState(getStateDefinition().any().setValue(USES, MAX_USES));
        }

        @Override
        protected void createFluidStateDefinition(StateDefinition.@NotNull Builder<Fluid, FluidState> builder)
        {
            super.createFluidStateDefinition(builder);
            builder.add(USES);
        }

        // What flows out of a source shrinks with it: vanilla water reads this to size the stream, 8 for a full source
        // (7 blocks far) down to 2 for the last portion (1 block)
        @Override
        public int getAmount(FluidState state)
        {
            return 1 + Mth.ceil(state.getValue(USES) * 7.0f / MAX_USES);
        }

        // The surface goes down as the source is used
        @Override
        public float getOwnHeight(FluidState state)
        {
            float filled = (state.getValue(USES) - 1) / (float) (MAX_USES - 1);
            return MIN_HEIGHT + filled * (MAX_HEIGHT - MIN_HEIGHT);
        }

        @Override
        protected @NotNull BlockState createLegacyBlock(FluidState state)
        {
            return BlockRegistry.FRESH_WATER.get().defaultBlockState().setValue(FreshWaterBlock.USES, state.getValue(USES));
        }

        @Override
        public boolean canConvertToSource(@NotNull FluidState state, @NotNull Level level, @NotNull BlockPos pos)
        {
            return false;
        }
    }

    public static class Flowing extends BaseFlowingFluid.Flowing
    {
        public Flowing(Properties properties)
        {
            super(properties);
        }

        // Two sources never make a third one, unlike vanilla water
        @Override
        public boolean canConvertToSource(@NotNull FluidState state, @NotNull Level level, @NotNull BlockPos pos)
        {
            return false;
        }
    }
}
