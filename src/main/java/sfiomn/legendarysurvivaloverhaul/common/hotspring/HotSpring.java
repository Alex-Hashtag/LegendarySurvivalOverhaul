package sfiomn.legendarysurvivaloverhaul.common.hotspring;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;

/**
 * The water heated by one or more hot stones: every block of liquid connected to them, up to a limit.
 * Built by {@link HotSpringBuilder}, never changed afterwards except for its heat: when its water changes it is built again.
 */
public final class HotSpring
{
    /** The liquid. Its bounds also include the hot stones. */
    final WaterRegion water = new WaterRegion();
    /** The hot stones heating this water. */
    final LongOpenHashSet stones = new LongOpenHashSet();
    /** The blocks of liquid with air over them, where the steam rises. */
    final LongArrayList surface = new LongArrayList();
    /** Temperature the heat sources next to the stones give to the water. */
    float heat;
    /** The search stopped at a chunk which wasn't loaded. */
    boolean reachedUnloaded;
    /** The search stopped at the most blocks a spring can have: there is more water than what is heated. */
    boolean limited;

    boolean shapeChanged;
    boolean heatChanged;
    long builtAt;
    int buildPass;

    public float heat()
    {
        return heat;
    }

    public int waterBlocks()
    {
        return water.size();
    }

    public int stoneCount()
    {
        return stones.size();
    }

    public WaterRegion water()
    {
        return water;
    }

    /** The positions of the hot stones. Not to be changed. */
    public LongSet stones()
    {
        return stones;
    }

    public boolean reachedUnloaded()
    {
        return reachedUnloaded;
    }

    public boolean isLimited()
    {
        return limited;
    }

    /** @return whether a block changed in the spring, which waits to be searched again */
    public boolean isOutdated()
    {
        return shapeChanged;
    }

    public boolean contains(BlockPos pos)
    {
        return water.contains(pos.getX(), pos.getY(), pos.getZ());
    }

    public LongArrayList surface()
    {
        return surface;
    }

    public boolean isNear(double x, double y, double z, int margin)
    {
        return water.isNear((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), margin);
    }
}
