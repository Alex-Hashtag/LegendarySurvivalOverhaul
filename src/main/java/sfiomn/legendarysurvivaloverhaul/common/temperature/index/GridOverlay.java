package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.common.ships.ShipPose;

import java.util.ArrayList;
import java.util.List;

/**
 * The blocks of the other grids around a player for a {@link WallAwareSearch}: the ships close to a player on the ground, or the
 * world and the other ships for a player aboard a ship. Each grid is moved and turned, so the search, which goes from block to block in
 * the grid the player is in, reads what's at the center of its blocks in the others. Steps are one block long at most, so a wall
 * one block thick can't be missed whatever its angle. The sources are placed exactly instead, in the block their center is in.
 */
final class GridOverlay
{
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int NONE = -1;

    /** A grid, null for the world. */
    private static final class Grid
    {
        @Nullable
        final ShipPose ship;
        // Position in this grid of the center of the block the search starts from, and the move for a step along each axis
        final Vec3 origin;
        final Vec3 stepX;
        final Vec3 stepY;
        final Vec3 stepZ;
        // Direction in this grid closest to each direction of the search
        final Direction[] directions = new Direction[DIRECTIONS.length];

        // Last section read
        @Nullable
        LevelChunkSection section;
        int sectionX;
        int sectionY;
        int sectionZ;
        boolean sectionKnown;
        boolean loaded;

        Grid(@Nullable ShipPose ship, Vec3 origin, Vec3 stepX, Vec3 stepY, Vec3 stepZ)
        {
            this.ship = ship;
            this.origin = origin;
            this.stepX = stepX;
            this.stepY = stepY;
            this.stepZ = stepZ;
            for (Direction direction : DIRECTIONS)
                directions[direction.ordinal()] = Direction.getNearest(
                        stepX.scale(direction.getStepX()).add(stepY.scale(direction.getStepY())).add(stepZ.scale(direction.getStepZ())));
        }
    }

    private record Source(int profileId, int dx, int dy, int dz, BlockPos pos, boolean ofWorld, int next)
    {
    }

    private final Level level;
    // Grid of the search, null for the world
    @Nullable
    private final ShipPose home;
    private final BlockPos center;
    private final List<Grid> grids = new ArrayList<>();
    private final List<Source> sources = new ArrayList<>();
    private final Int2IntOpenHashMap sourcesByCell = new Int2IntOpenHashMap();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    // Result of the last read
    boolean water;
    boolean loaded;
    // One bit per direction of the search
    int sturdyFaces;

    /**
     * @param home   grid of the search, null for the world
     * @param center block the search starts from, in this grid
     */
    GridOverlay(Level level, @Nullable ShipPose home, BlockPos center)
    {
        this.level = level;
        this.home = home;
        this.center = center;
        this.sourcesByCell.defaultReturnValue(NONE);
    }

    boolean isHomeShip()
    {
        return home != null;
    }

    private Vec3 homeToWorld(Vec3 point)
    {
        return home == null ? point : home.toWorld(point);
    }

    private static Vec3 worldTo(@Nullable ShipPose ship, Vec3 point)
    {
        return ship == null ? point : ship.toShip(point);
    }

    /**
     * @param ship the ship to add, null for the world
     */
    void addGrid(@Nullable ShipPose ship)
    {
        Vec3 start = Vec3.atCenterOf(center);
        Vec3 origin = worldTo(ship, homeToWorld(start));
        grids.add(new Grid(ship, origin,
                worldTo(ship, homeToWorld(start.add(1.0, 0.0, 0.0))).subtract(origin),
                worldTo(ship, homeToWorld(start.add(0.0, 1.0, 0.0))).subtract(origin),
                worldTo(ship, homeToWorld(start.add(0.0, 0.0, 1.0))).subtract(origin)));
    }

    /**
     * Add a source of another grid if it's close enough.
     *
     * @param ship the ship it's a part of, null for the world
     */
    void addSource(@Nullable ShipPose ship, int x, int y, int z, TemperatureProfile profile, SourceFalloff possible)
    {
        Vec3 block = new Vec3(x + 0.5, y + 0.5, z + 0.5);
        Vec3 world = ship == null ? block : ship.toWorld(block);
        Vec3 inHome = worldTo(home, world);
        int dx = Mth.floor(inHome.x) - center.getX();
        int dy = Mth.floor(inHome.y) - center.getY();
        int dz = Mth.floor(inHome.z) - center.getZ();
        if (possible.weight(dx, dy, dz, profile.radius()) > 0.0f)
            sources.add(new Source(profile.id(), dx, dy, dz, new BlockPos(x, y, z), ship == null, NONE));
    }

    int sourceCount()
    {
        return sources.size();
    }

    int maxRadius()
    {
        int radius = 0;
        for (Source source : sources)
            radius = Math.max(radius, TemperatureProfileRegistry.get(source.profileId()).radius());
        return radius;
    }

    /** Add every source without looking for walls. */
    void addAll(TemperatureQuery query, SourceFalloff falloff)
    {
        for (Source source : sources)
        {
            if (!isThere(source))
                continue;
            query.add(source.profileId(), 1, falloff.weight(source.dx(), source.dy(), source.dz(), TemperatureProfileRegistry.get(source.profileId()).radius()));
        }
    }

    /**
     * The blocks becoming a ship leave the world without telling it: the index can still have them for a while, where they were.
     */
    private boolean isThere(Source source)
    {
        return !source.ofWorld() || TemperatureProfileRegistry.profileOf(level.getBlockState(source.pos())) == source.profileId();
    }

    @FunctionalInterface
    interface CellIndex
    {
        int cell(int dx, int dy, int dz);
    }

    /** Sort the sources by block of the search, once the numbers of its blocks are known. */
    void prepare(CellIndex cells)
    {
        sourcesByCell.clear();
        for (int i = 0; i < sources.size(); i++)
        {
            Source source = sources.get(i);
            int previous = sourcesByCell.put(cells.cell(source.dx(), source.dy(), source.dz()), i);
            sources.set(i, new Source(source.profileId(), source.dx(), source.dy(), source.dz(), source.pos(), source.ofWorld(), previous));
        }
    }

    /**
     * The search reached a block: count the sources of the other grids in it.
     *
     * @return the number of sources in this block
     */
    int found(int cell, double distance, SourceFalloff possible, TemperatureQuery out, @Nullable WallAwareSearch.SourceVisitor visitor)
    {
        int count = 0;
        for (int i = sourcesByCell.get(cell); i != NONE; i = sources.get(i).next())
        {
            Source source = sources.get(i);
            TemperatureProfile profile = TemperatureProfileRegistry.get(source.profileId());
            float weight = possible.fade(distance, profile.radius());
            count++;
            if (weight <= 0.0f || !isThere(source))
                continue;
            out.add(source.profileId(), 1, weight);
            if (visitor != null)
                visitor.visit(source.pos().getX(), source.pos().getY(), source.pos().getZ(), profile, weight);
        }
        return count;
    }

    /**
     * Read what the other grids have at a block of the search, in {@link #water}, {@link #loaded} and {@link #sturdyFaces}.
     */
    void read(int dx, int dy, int dz)
    {
        water = false;
        loaded = true;
        sturdyFaces = 0;
        for (Grid grid : grids)
        {
            int x = Mth.floor(grid.origin.x + grid.stepX.x * dx + grid.stepY.x * dy + grid.stepZ.x * dz);
            int y = Mth.floor(grid.origin.y + grid.stepX.y * dx + grid.stepY.y * dy + grid.stepZ.y * dz);
            int z = Mth.floor(grid.origin.z + grid.stepX.z * dx + grid.stepY.z * dy + grid.stepZ.z * dz);
            BlockState state = blockAt(grid, x, y, z);
            if (grid.ship == null && !grid.loaded)
                loaded = false;
            if (state == null || state.isAir())
                continue;
            if (state.is(Blocks.WATER))
            {
                // The sea doesn't get in a ship: its hull keeps the water out even where the world has some
                water |= grid.ship != null;
                continue;
            }
            cursor.set(x, y, z);
            for (int direction = 0; direction < DIRECTIONS.length; direction++)
            {
                if (state.isFaceSturdy(level, cursor, grid.directions[direction]))
                    sturdyFaces |= 1 << direction;
            }
        }
    }

    @Nullable
    private BlockState blockAt(Grid grid, int x, int y, int z)
    {
        int sectionX = SectionPos.blockToSectionCoord(x), sectionY = SectionPos.blockToSectionCoord(y), sectionZ = SectionPos.blockToSectionCoord(z);
        if (!grid.sectionKnown || grid.sectionX != sectionX || grid.sectionY != sectionY || grid.sectionZ != sectionZ)
        {
            grid.sectionKnown = true;
            grid.sectionX = sectionX;
            grid.sectionY = sectionY;
            grid.sectionZ = sectionZ;
            // Never load a chunk
            ChunkAccess chunk = level.getChunk(sectionX, sectionZ, ChunkStatus.FULL, false);
            grid.loaded = chunk != null;
            grid.section = chunk == null || level.isOutsideBuildHeight(y) ? null : chunk.getSection(level.getSectionIndexFromSectionY(sectionY));
            if (grid.section != null && grid.section.hasOnlyAir())
                grid.section = null;
        }
        return grid.section == null ? null : grid.section.getBlockState(x & 15, y & 15, z & 15);
    }
}
