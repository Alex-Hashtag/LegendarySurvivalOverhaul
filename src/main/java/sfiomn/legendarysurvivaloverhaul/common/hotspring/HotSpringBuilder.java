package sfiomn.legendarysurvivaloverhaul.common.hotspring;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureProfileRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.BlockRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.FluidRegistry;

import java.util.function.LongPredicate;

/**
 * Finds the water a hot stone heats: a flood fill from the stone through the liquid, which also goes through the other
 * hot stones it meets.
 * <p>
 * It follows the balloon builder of Create Aeronautics (BalloonBuilder, by The Simulated Team / The Creators of Aeronautics,
 * MIT license): positions packed in longs in a first in first out queue, the visited blocks kept in the layered region
 * itself, and the chunk of the last block kept at hand like the LevelAccelerator of Sable does, since nearly every block
 * read is in the same chunk as the one before. Unlike a balloon the search is breadth first with a limit, so a stone in
 * a lake or an ocean heats the water closest to it and the cost of a search is bounded.
 */
public final class HotSpringBuilder
{
    private static final Direction[] DIRECTIONS = Direction.values();

    private final Level level;
    private LevelChunk lastChunk;
    private int lastChunkX, lastChunkZ;
    private boolean reachedUnloaded;

    public HotSpringBuilder(Level level)
    {
        this.level = level;
    }

    /** @return the block state, null in a chunk which isn't loaded: the search never loads a chunk */
    @Nullable
    private BlockState getBlockState(BlockPos pos)
    {
        if (level.isOutsideBuildHeight(pos))
            return Blocks.VOID_AIR.defaultBlockState();

        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        if (lastChunk == null || chunkX != lastChunkX || chunkZ != lastChunkZ)
        {
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null)
            {
                reachedUnloaded = true;
                return null;
            }
            lastChunk = chunk;
            lastChunkX = chunkX;
            lastChunkZ = chunkZ;
        }
        return lastChunk.getBlockState(pos);
    }

    public static boolean isHotStone(BlockState state)
    {
        return state.is(BlockRegistry.HOT_STONE.get());
    }

    public static boolean isSpringFluid(FluidState fluidState)
    {
        return !fluidState.isEmpty() && fluidState.is(FluidRegistry.HOT_SPRING_FLUIDS);
    }

    /**
     * @param seed      a hot stone
     * @param maxBlocks most blocks of liquid in the spring
     * @param isFree    whether a hot stone met on the way can join this spring
     * @return the spring of this stone, never null: without liquid next to the stone it has no water
     */
    public HotSpring build(BlockPos seed, int maxBlocks, LongPredicate isFree)
    {
        HotSpring spring = new HotSpring();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        reachedUnloaded = false;

        addStone(spring, seed.asLong(), seed);
        visitNeighbors(spring, seed, neighbor, queue, maxBlocks, isFree);
        while (!queue.isEmpty())
        {
            pos.set(queue.dequeueLong());
            visitNeighbors(spring, pos, neighbor, queue, maxBlocks, isFree);
        }

        spring.reachedUnloaded = reachedUnloaded;
        spring.heat = heat(spring);
        return spring;
    }

    private void addStone(HotSpring spring, long packed, BlockPos pos)
    {
        spring.stones.add(packed);
        spring.water.include(pos.getX(), pos.getY(), pos.getZ());
    }

    private void visitNeighbors(HotSpring spring, BlockPos pos, BlockPos.MutableBlockPos neighbor, LongArrayFIFOQueue queue, int maxBlocks, LongPredicate isFree)
    {
        for (Direction direction : DIRECTIONS)
        {
            neighbor.setWithOffset(pos, direction);
            int x = neighbor.getX(), y = neighbor.getY(), z = neighbor.getZ();
            if (spring.water.contains(x, y, z))
                continue;

            BlockState state = getBlockState(neighbor);
            if (state == null)
                continue;

            if (isSpringFluid(state.getFluidState()))
            {
                if (spring.water.size() >= maxBlocks)
                {
                    spring.limited = true;
                    continue;
                }

                spring.water.add(x, y, z);
                queue.enqueue(neighbor.asLong());
                if (direction != Direction.DOWN && isSurface(neighbor))
                    spring.surface.add(neighbor.asLong());
            } else if (isHotStone(state))
            {
                // The heat goes from stone to stone, and to the water on their other sides
                long packed = neighbor.asLong();
                if (!spring.stones.contains(packed) && isFree.test(packed))
                {
                    addStone(spring, packed, neighbor);
                    queue.enqueue(packed);
                }
            }
        }
    }

    private boolean isSurface(BlockPos.MutableBlockPos pos)
    {
        pos.move(Direction.UP);
        BlockState above = getBlockState(pos);
        pos.move(Direction.DOWN);
        return above != null && above.isAir();
    }

    /**
     * @return the temperature the heat sources around the stones of a spring give it. Cold blocks don't count
     */
    public float heat(HotSpring spring)
    {
        float heat = 0.0f;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        for (long stone : spring.stones)
        {
            pos.set(stone);
            for (Direction direction : DIRECTIONS)
            {
                neighbor.setWithOffset(pos, direction);
                BlockState state = getBlockState(neighbor);
                if (state == null || state.isAir())
                    continue;

                int profileId = TemperatureProfileRegistry.profileOf(state);
                if (profileId == TemperatureProfileRegistry.NO_PROFILE)
                    continue;
                float strength = TemperatureProfileRegistry.get(profileId).strength();
                if (strength > 0.0f)
                    heat += strength;
            }
        }
        return heat;
    }
}
