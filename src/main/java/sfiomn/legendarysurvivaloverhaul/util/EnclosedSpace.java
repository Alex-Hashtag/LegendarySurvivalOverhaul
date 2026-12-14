package sfiomn.legendarysurvivaloverhaul.util;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.Tags;

import java.util.function.Predicate;

/**
 * Measures the closed space around a position, by following the air from block to block until it's closed or too big.
 */
public final class EnclosedSpace
{
    public static final int NOT_ENCLOSED = -1;

    private static final Direction[] DIRECTIONS = Direction.values();
    // Farmland, dirt paths, soul sand... are a bit lower than a full block, air doesn't go through the gap
    private static final double ALMOST_FULL_HEIGHT = 0.875;

    private EnclosedSpace()
    {
    }

    /**
     * @param maxVolume  largest space measured, the search stops past it, so it costs little outside
     * @param isReadable whether the block at a position can be read (loaded and in the world), the space is open otherwise
     * @return the number of blocks of the space, or {@link #NOT_ENCLOSED} if it's open or bigger than the maximum
     */
    public static int measure(BlockGetter level, BlockPos start, int maxVolume, Predicate<BlockPos> isReadable)
    {
        if (maxVolume <= 0 || !isReadable.test(start) || isSealed(level, start, level.getBlockState(start)))
            return NOT_ENCLOSED;

        LongOpenHashSet visited = new LongOpenHashSet();
        LongArrayFIFOQueue toProcess = new LongArrayFIFOQueue();
        visited.add(start.asLong());
        toProcess.enqueue(start.asLong());

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nextPos = new BlockPos.MutableBlockPos();
        while (!toProcess.isEmpty())
        {
            pos.set(toProcess.dequeueLong());
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);

            for (Direction direction : DIRECTIONS)
            {
                nextPos.setWithOffset(pos, direction);
                if (visited.contains(nextPos.asLong()))
                    continue;
                if (!isReadable.test(nextPos))
                    return NOT_ENCLOSED;

                BlockState nextState = level.getBlockState(nextPos);
                if (isSealed(level, nextPos, nextState))
                    continue;
                // Closed doors, trapdoors and slabs only block the faces they cover
                VoxelShape nextShape = nextState.getCollisionShape(level, nextPos);
                if (!(shape.isEmpty() && nextShape.isEmpty()) && Shapes.mergedFaceOccludes(shape, nextShape, direction))
                    continue;

                if (visited.size() >= maxVolume)
                    return NOT_ENCLOSED;
                visited.add(nextPos.asLong());
                toProcess.enqueue(nextPos.asLong());
            }
        }
        return visited.size();
    }

    /**
     * @return whether the block closes the space whatever the side
     */
    private static boolean isSealed(BlockGetter level, BlockPos pos, BlockState state)
    {
        if (state.isAir())
            return false;
        if (!state.getFluidState().isEmpty() || state.is(Tags.Blocks.GLASS_PANES))
            return true;

        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty())
            return false;
        // A full top or bottom excludes fences and bars, as wide as a block when connected
        return shape.min(Direction.Axis.Y) <= 0 && shape.max(Direction.Axis.Y) >= ALMOST_FULL_HEIGHT
                && (Block.isFaceFull(shape, Direction.DOWN) || Block.isFaceFull(shape, Direction.UP));
    }
}
