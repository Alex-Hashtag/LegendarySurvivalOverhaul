package sfiomn.legendarysurvivaloverhaul.common.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.common.blockentities.HotStoneBlockEntity;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;

/**
 * Carries the heat of the heat sources next to it to the water it touches, making a hot spring.
 * See {@link HotSpringManager}.
 */
public class HotStoneBlock extends Block implements EntityBlock
{
    public HotStoneBlock(Properties properties)
    {
        super(properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state)
    {
        return new HotStoneBlockEntity(pos, state);
    }
}
