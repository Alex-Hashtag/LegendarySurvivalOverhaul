package sfiomn.legendarysurvivaloverhaul.common.temperature.debug;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;
import sfiomn.legendarysurvivaloverhaul.common.temperature.BlockModifier;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureIndexManager;
import sfiomn.legendarysurvivaloverhaul.network.packets.TemperatureDebugViewPacket;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Block temperature on the ground around a player, with the one of the hot springs, which is a hash lookup. One position costs as much as a player's own block temperature, so the map is
 * computed from the center outwards over several ticks, then again around the new position of the player.
 */
final class HeatmapScan
{
    private static final int RADIUS = 8;
    private static final int MAX_UP = 2;
    private static final int MAX_DOWN = 4;
    private static final long TICK_BUDGET_NANOS = 2_000_000L;

    private static final List<BlockPos> OFFSETS = new ArrayList<>();

    static
    {
        for (int x = -RADIUS; x <= RADIUS; x++)
        {
            for (int z = -RADIUS; z <= RADIUS; z++)
                OFFSETS.add(new BlockPos(x, 0, z));
        }
        OFFSETS.sort(Comparator.comparingInt(offset -> offset.getX() * offset.getX() + offset.getZ() * offset.getZ()));
    }

    // Last value of each column, kept until it's computed again
    private final Long2ObjectOpenHashMap<DebugMarker> columns = new Long2ObjectOpenHashMap<>();
    private BlockPos start;
    private int next;

    void clear()
    {
        columns.clear();
        start = null;
    }

    void tick(ServerLevel level, BlockPos pos)
    {
        // Start again at once when the player is leaving the map
        if (start == null || next >= OFFSETS.size() || start.distManhattan(pos) > RADIUS)
        {
            start = pos.immutable();
            next = 0;
        }

        long startTime = System.nanoTime();
        do
        {
            BlockPos column = start.offset(OFFSETS.get(next++));
            BlockPos ground = findGround(level, column);
            long key = ChunkPos.asLong(column.getX(), column.getZ());
            if (ground == null)
                columns.remove(key);
            else
                columns.put(key, new DebugMarker(ground.asLong(), BlockModifier.get().calculate(level, ground) + HotSpringManager.temperatureAt(level, ground), 0, false));
        } while (next < OFFSETS.size() && System.nanoTime() - startTime < TICK_BUDGET_NANOS);
    }

    /**
     * @return the free position above the highest ground of the column near the height of the center, null if there's none. In water
     * it's the bottom, where the heat of a hot spring shows
     */
    @Nullable
    private static BlockPos findGround(ServerLevel level, BlockPos column)
    {
        if (!level.hasChunkAt(column))
            return null;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean freeAbove = false;
        for (int y = column.getY() + MAX_UP; y >= column.getY() - MAX_DOWN; y--)
        {
            pos.set(column.getX(), y, column.getZ());
            if (level.isOutsideBuildHeight(pos))
                continue;
            boolean free = level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
            if (!free && freeAbove)
                return pos.above();
            freeAbove = free;
        }
        return null;
    }

    TemperatureDebugViewPacket payload(ServerLevel level, BlockPos playerPos)
    {
        columns.values().removeIf(marker -> isTooFar(BlockPos.of(marker.pos()), playerPos));
        return new TemperatureDebugViewPacket(TemperatureDebugMode.HEATMAP, true, TemperatureIndexManager.getIndex(level) != null,
                columns.size(), new ArrayList<>(columns.values()));
    }

    private static boolean isTooFar(BlockPos pos, BlockPos center)
    {
        return Math.abs(pos.getX() - center.getX()) > RADIUS + 2 || Math.abs(pos.getZ() - center.getZ()) > RADIUS + 2;
    }
}
