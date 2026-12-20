package sfiomn.legendarysurvivaloverhaul.common.temperature.debug;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;
import sfiomn.legendarysurvivaloverhaul.common.ships.ShipPose;
import sfiomn.legendarysurvivaloverhaul.common.ships.Ships;
import sfiomn.legendarysurvivaloverhaul.common.temperature.BlockModifier;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureIndexManager;
import sfiomn.legendarysurvivaloverhaul.network.payloads.TemperatureDebugViewPayload;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Block temperature on the ground around a player, with the one of the hot springs, which is a hash lookup, and on the ships close to them. One position costs as much as a player's own block temperature, so the map is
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

    /**
     * The world or a ship, with the position of the player in it.
     */
    private record Grid(BlockPos center, int up, int down)
    {
    }

    // Last value of each column, kept until it's computed again. The ships are far away from the world, their columns never overlap
    private final Long2ObjectOpenHashMap<DebugMarker> columns = new Long2ObjectOpenHashMap<>();
    private final List<Grid> grids = new ArrayList<>();
    private BlockPos start;
    private int next;

    void clear()
    {
        columns.clear();
        grids.clear();
        start = null;
    }

    void tick(ServerLevel level, BlockPos playerPos, Vec3 exact)
    {
        // In the ship's grid for a player aboard, who doesn't leave the map when the ship moves
        Vec3 feet = exact.add(0.0, 0.1, 0.0);
        ShipPose aboard = Ships.aboard(level, feet);
        BlockPos pos = aboard == null ? playerPos : aboard.blockAt(feet);

        // Start again at once when the player is leaving the map
        if (start == null || next >= OFFSETS.size() * grids.size() || start.distManhattan(pos) > RADIUS)
        {
            start = pos.immutable();
            next = 0;
            grids.clear();
            grids.add(new Grid(playerPos.immutable(), MAX_UP, MAX_DOWN));
            for (ShipPose ship : Ships.intersecting(level, new AABB(exact, exact).inflate(RADIUS)))
            {
                // From outside its deck can be a lot higher or lower than the player
                boolean isAboard = aboard != null && ship.isSameAs(aboard);
                grids.add(new Grid(ship.blockAt(feet), isAboard ? MAX_UP : RADIUS, isAboard ? MAX_DOWN : RADIUS));
            }
        }

        long startTime = System.nanoTime();
        do
        {
            Grid grid = grids.get(next % grids.size());
            BlockPos column = grid.center().offset(OFFSETS.get(next / grids.size()));
            next++;
            BlockPos ground = findGround(level, column, grid.up(), grid.down());
            long key = ChunkPos.asLong(column.getX(), column.getZ());
            if (ground == null)
                columns.remove(key);
            else
                columns.put(key, new DebugMarker(ground.asLong(), BlockModifier.get().calculate(level, ground, null) + HotSpringManager.temperatureAt(level, ground), 0, false));
        } while (next < OFFSETS.size() * grids.size() && System.nanoTime() - startTime < TICK_BUDGET_NANOS);
    }

    /**
     * @return the free position above the highest ground of the column near the height of the center, null if there's none. In water
     * it's the bottom, where the heat of a hot spring shows
     */
    @Nullable
    private static BlockPos findGround(ServerLevel level, BlockPos column, int up, int down)
    {
        if (!level.hasChunkAt(column))
            return null;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean freeAbove = false;
        for (int y = column.getY() + up; y >= column.getY() - down; y--)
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

    TemperatureDebugViewPayload payload(ServerLevel level, BlockPos playerPos, Vec3 exact)
    {
        columns.values().removeIf(marker -> isTooFar(level, BlockPos.of(marker.pos()), playerPos, exact));
        return new TemperatureDebugViewPayload(TemperatureDebugMode.HEATMAP, true, TemperatureIndexManager.getIndex(level) != null,
                columns.size(), new ArrayList<>(columns.values()));
    }

    private static boolean isTooFar(ServerLevel level, BlockPos pos, BlockPos playerPos, Vec3 exact)
    {
        BlockPos center = playerPos;
        if (Ships.isShipChunk(level, pos.getX() >> 4, pos.getZ() >> 4))
        {
            ShipPose ship = Ships.ownerOf(level, pos);
            // The ship is gone
            if (ship == null)
                return true;
            center = ship.blockAt(exact);
        }
        return Math.abs(pos.getX() - center.getX()) > RADIUS + 2 || Math.abs(pos.getZ() - center.getZ()) > RADIUS + 2;
    }
}
