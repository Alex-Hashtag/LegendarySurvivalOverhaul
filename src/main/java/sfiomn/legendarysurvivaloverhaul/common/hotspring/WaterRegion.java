package sfiomn.legendarysurvivaloverhaul.common.hotspring;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;

/**
 * A set of block positions, made for the water of a hot spring: one bit per block, and one hash lookup to know whether a
 * position is in it.
 * <p>
 * Each horizontal layer is cut in tiles of 8x8 blocks, and a tile is the 64 bits of a single long. This layout comes from
 * the balloons of Create Aeronautics (BalloonLayerData, by The Simulated Team / The Creators of Aeronautics, MIT license),
 * which store the air of a balloon this way. Here the layers share one map instead of forming a graph.
 */
public final class WaterRegion
{
    private final Long2LongOpenHashMap tiles = new Long2LongOpenHashMap();
    private int size;
    private int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
    private int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

    private static long tile(int x, int y, int z)
    {
        return BlockPos.asLong(x >> 3, y, z >> 3);
    }

    private static long bit(int x, int z)
    {
        return 1L << (((x & 7) << 3) | (z & 7));
    }

    /**
     * @return false if the position was already in the region
     */
    public boolean add(int x, int y, int z)
    {
        long tile = tile(x, y, z);
        long bits = tiles.get(tile);
        long bit = bit(x, z);
        if ((bits & bit) != 0L)
            return false;

        tiles.put(tile, bits | bit);
        size++;
        include(x, y, z);
        return true;
    }

    public boolean contains(int x, int y, int z)
    {
        if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ)
            return false;
        return (tiles.get(tile(x, y, z)) & bit(x, z)) != 0L;
    }

    @FunctionalInterface
    public interface BlockConsumer
    {
        void accept(int x, int y, int z);
    }

    /** Every block of the region, in no order. For the debug views: nothing in the game goes through a whole region. */
    public void forEach(BlockConsumer consumer)
    {
        for (Long2LongMap.Entry entry : tiles.long2LongEntrySet())
        {
            long tile = entry.getLongKey();
            int tileX = BlockPos.getX(tile) << 3, y = BlockPos.getY(tile), tileZ = BlockPos.getZ(tile) << 3;
            for (long bits = entry.getLongValue(); bits != 0L; bits &= bits - 1)
            {
                int bit = Long.numberOfTrailingZeros(bits);
                consumer.accept(tileX + (bit >> 3), y, tileZ + (bit & 7));
            }
        }
    }

    /** Grows the bounds without adding a block, for the blocks around the water which matter to the spring. */
    public void include(int x, int y, int z)
    {
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
        maxZ = Math.max(maxZ, z);
    }

    /** @return whether the position is in the bounds, grown by a margin */
    public boolean isNear(int x, int y, int z, int margin)
    {
        return x >= minX - margin && x <= maxX + margin && y >= minY - margin && y <= maxY + margin && z >= minZ - margin && z <= maxZ + margin;
    }

    /** @return the number of blocks */
    public int size()
    {
        return size;
    }

    public int minX()
    {
        return minX;
    }

    public int minZ()
    {
        return minZ;
    }

    public int maxX()
    {
        return maxX;
    }

    public int maxZ()
    {
        return maxZ;
    }
}
