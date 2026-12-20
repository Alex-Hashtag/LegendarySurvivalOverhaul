package sfiomn.legendarysurvivaloverhaul.common.blockentities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;
import sfiomn.legendarysurvivaloverhaul.registry.BlockEntityRegistry;

/**
 * Only there to tell the hot springs where the loaded hot stones are, on the server and on the client, so the world is
 * never searched for them. It doesn't tick and holds no data.
 */
public class HotStoneBlockEntity extends BlockEntity
{
    public HotStoneBlockEntity(BlockPos pos, BlockState state)
    {
        super(BlockEntityRegistry.HOT_STONE_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public void onLoad()
    {
        super.onLoad();
        if (level != null)
            HotSpringManager.addStone(level, worldPosition);
    }

    // Broken, or its chunk unloaded
    @Override
    public void setRemoved()
    {
        super.setRemoved();
        if (level != null)
            HotSpringManager.removeStone(level, worldPosition);
    }

    @Override
    public void clearRemoved()
    {
        super.clearRemoved();
        if (level != null)
            HotSpringManager.addStone(level, worldPosition);
    }
}
