package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Finds the sources whose heat reaches the player around the walls. It spreads from the player's feet and head like the
 * legacy engine (same order, same costs, same blocks stopping it), but:
 * <ul>
 *     <li>it's only run when the index knows a source close enough, and stops once all of them are found</li>
 *     <li>it works on primitive arrays kept between searches, instead of creating objects for each block</li>
 *     <li>sources further than their range in a straight line never count. The legacy engine sometimes reaches them, as its
 *     diagonal steps can jump several blocks</li>
 * </ul>
 * With ships around, a {@link GridOverlay} adds the blocks and sources of the other grids. One per thread.
 */
final class WallAwareSearch
{
    /** Receives the sources reached. */
    @FunctionalInterface
    interface SourceVisitor
    {
        void visit(int x, int y, int z, TemperatureProfile profile, float weight);
    }

    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int[] STEP_X = new int[6];
    private static final int[] STEP_Y = new int[6];
    private static final int[] STEP_Z = new int[6];
    private static final int DOWN = Direction.DOWN.ordinal();
    private static final int UP = Direction.UP.ordinal();
    private static final int NONE = -1;

    // Cost of a step to a side, an edge and a corner
    private static final float SIDE = 1.0f;
    private static final float EDGE = 1.414f;
    private static final float CORNER = 1.732f;

    static
    {
        for (Direction direction : DIRECTIONS)
        {
            STEP_X[direction.ordinal()] = direction.getStepX();
            STEP_Y[direction.ordinal()] = direction.getStepY();
            STEP_Z[direction.ordinal()] = direction.getStepZ();
        }
    }

    // Blocks already reached: a cube around the player, a block is reached when it holds the number of the current search
    private int[] reached = new int[0];
    private int search;
    private int half;
    private int size;

    // Blocks to spread from, in the order they're reached
    private int[] nodeX = new int[256];
    private int[] nodeY = new int[256];
    private int[] nodeZ = new int[256];
    private double[] nodeCapacity = new double[256];
    private byte[] nodeOrigin = new byte[256];
    private boolean[] nodeWater = new boolean[256];
    private BlockState[] nodeState = new BlockState[256];
    // Faces closed by the blocks of other grids, one bit per direction
    private byte[] nodeClosed = new byte[256];
    private int nodeCount;

    private ChunkAccess[] chunks = new ChunkAccess[0];
    private boolean[] chunkRead = new boolean[0];
    private int minChunkX;
    private int minChunkZ;
    private int chunksPerSide;

    // Last section read, most reads are in the same one as the previous
    @Nullable
    private LevelChunkSection section;
    private int sectionX;
    private int sectionY;
    private int sectionZ;
    private boolean sectionKnown;

    private TemperatureProfileRegistry.Cache profiles;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private Level level;
    private int centerX;
    private int centerY;
    private int centerZ;
    private double maxCapacity;
    private SourceFalloff possible;
    private long remaining;
    private TemperatureQuery out;
    private SourceVisitor visitor;
    @Nullable
    private GridOverlay overlay;

    /**
     * @param radius         largest radius of the possible sources
     * @param possible       falloff the possible sources were selected with, as if there was no wall
     * @param sourceCount    number of possible sources, the search stops when they're all found
     * @param airCost        cost of each block, more than 1 outside
     * @param waterCost      same, in water
     * @param upCost         the cost is multiplied by this value upward
     * @param visitor        called for each source reached, or null
     * @param overlay        blocks and sources of the ships around, null when there's none. Its sources are part of the source count
     */
    void run(Level level, BlockPos pos, int radius, SourceFalloff possible, long sourceCount, double airCost, double waterCost, double upCost,
             TemperatureQuery out, @Nullable SourceVisitor visitor, @Nullable GridOverlay overlay)
    {
        this.level = level;
        this.centerX = pos.getX();
        this.centerY = pos.getY();
        this.centerZ = pos.getZ();
        this.maxCapacity = radius;
        this.possible = possible;
        this.remaining = sourceCount;
        this.out = out;
        this.visitor = visitor;
        this.overlay = overlay;
        this.profiles = TemperatureProfileRegistry.cache();
        this.sectionKnown = false;
        out.reset();
        prepare(possible.reach(radius) + 2);
        if (overlay != null)
            overlay.prepare(this::cell);

        addStart(0, DOWN);
        addStart(1, UP);
        for (int node = 0; node < nodeCount && remaining > 0; node++)
            spread(node, airCost, waterCost, upCost);

        // Don't keep the level and its chunks in memory
        Arrays.fill(nodeState, 0, nodeCount, null);
        Arrays.fill(chunks, null);
        this.section = null;
        this.profiles = null;
        this.level = null;
        this.out = null;
        this.visitor = null;
        this.overlay = null;
    }

    private void prepare(int newHalf)
    {
        if (newHalf != half || reached.length == 0)
        {
            half = newHalf;
            size = 2 * half + 1;
            if (reached.length < size * size * size)
                reached = new int[size * size * size];
            else
                Arrays.fill(reached, 0);
            search = 0;
        }
        if (++search == 0)
        {
            Arrays.fill(reached, 0);
            search = 1;
        }
        nodeCount = 0;

        minChunkX = (centerX - half) >> 4;
        minChunkZ = (centerZ - half) >> 4;
        chunksPerSide = ((2 * half) >> 4) + 2;
        if (chunks.length < chunksPerSide * chunksPerSide)
        {
            chunks = new ChunkAccess[chunksPerSide * chunksPerSide];
            chunkRead = new boolean[chunks.length];
        } else
        {
            Arrays.fill(chunkRead, false);
        }
    }

    private void addStart(int dy, int origin)
    {
        reached[cell(0, dy, 0)] = search;
        BlockState state = read(0, dy, 0);
        found(0, dy, 0, state, maxCapacity);
        if (overlay != null)
        {
            remaining -= overlay.found(cell(0, dy, 0), 0.0, possible, out, visitor);
            overlay.read(0, dy, 0);
        }
        addNode(0, dy, 0, origin, maxCapacity, false, state);
    }

    private int cell(int dx, int dy, int dz)
    {
        return ((dy + half) * size + dz + half) * size + dx + half;
    }

    /**
     * @return the block at a position, null if it isn't loaded. Never loads a chunk
     */
    @Nullable
    private BlockState read(int dx, int dy, int dz)
    {
        int x = centerX + dx, y = centerY + dy, z = centerZ + dz;
        if (!sectionKnown || x >> 4 != sectionX || y >> 4 != sectionY || z >> 4 != sectionZ)
        {
            sectionX = x >> 4;
            sectionY = y >> 4;
            sectionZ = z >> 4;
            section = readSection(sectionX, y, sectionZ);
            sectionKnown = true;
        }
        if (section == null)
            return overlay != null && overlay.isHomeShip() ? Blocks.AIR.defaultBlockState() : null;
        return section.getBlockState(x & 15, y & 15, z & 15);
    }

    @Nullable
    private LevelChunkSection readSection(int chunkX, int y, int chunkZ)
    {
        if (level.isOutsideBuildHeight(y))
            return null;
        int index = (chunkX - minChunkX) * chunksPerSide + chunkZ - minChunkZ;
        if (!chunkRead[index])
        {
            chunkRead[index] = true;
            chunks[index] = level.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        }
        ChunkAccess chunk = chunks[index];
        return chunk == null ? null : chunk.getSection(level.getSectionIndex(y));
    }

    private boolean isSturdy(BlockState state, int dx, int dy, int dz, int direction)
    {
        return !state.isAir() && state.isFaceSturdy(level, cursor.set(centerX + dx, centerY + dy, centerZ + dz), DIRECTIONS[direction]);
    }

    private void addNode(int dx, int dy, int dz, int origin, double capacity, boolean water, BlockState state)
    {
        if (nodeCount == nodeX.length)
        {
            int length = nodeCount << 1;
            nodeX = Arrays.copyOf(nodeX, length);
            nodeY = Arrays.copyOf(nodeY, length);
            nodeZ = Arrays.copyOf(nodeZ, length);
            nodeCapacity = Arrays.copyOf(nodeCapacity, length);
            nodeOrigin = Arrays.copyOf(nodeOrigin, length);
            nodeWater = Arrays.copyOf(nodeWater, length);
            nodeState = Arrays.copyOf(nodeState, length);
            nodeClosed = Arrays.copyOf(nodeClosed, length);
        }
        nodeX[nodeCount] = dx;
        nodeY[nodeCount] = dy;
        nodeZ[nodeCount] = dz;
        nodeCapacity[nodeCount] = capacity;
        nodeOrigin[nodeCount] = (byte) origin;
        nodeWater[nodeCount] = water;
        nodeState[nodeCount] = state;
        nodeClosed[nodeCount] = overlay == null ? 0 : (byte) overlay.sturdyFaces;
        nodeCount++;
    }

    private void found(int dx, int dy, int dz, @Nullable BlockState state, double capacity)
    {
        if (state == null || state.isAir())
            return;
        int profileId = TemperatureProfileRegistry.profileOf(profiles, state);
        if (profileId < 0)
            return;

        TemperatureProfile profile = profiles.profiles.get(profileId);
        if (possible.weight(dx, dy, dz, profile.radius()) <= 0.0f)
            return;
        remaining--;
        float weight = possible.fade(maxCapacity - capacity, profile.radius());
        if (weight <= 0.0f)
            return;
        out.add(profileId, 1, weight);
        if (visitor != null)
            visitor.visit(centerX + dx, centerY + dy, centerZ + dz, profile, weight);
    }

    /**
     * Spread to a block from a node.
     *
     * @return the node of the block, NONE if it was already reached or stops the spread
     */
    private int reach(int dx, int dy, int dz, int origin, double capacity)
    {
        if (Math.abs(dx) > half || Math.abs(dy) > half || Math.abs(dz) > half)
            return NONE;
        int cell = cell(dx, dy, dz);
        if (reached[cell] == search)
            return NONE;
        reached[cell] = search;

        BlockState state = read(dx, dy, dz);
        found(dx, dy, dz, state, capacity);
        if (overlay != null)
            remaining -= overlay.found(cell, maxCapacity - capacity, possible, out, visitor);
        if (capacity <= 0.0 || state == null)
            return NONE;

        boolean water = state.is(Blocks.WATER);
        if (overlay != null)
        {
            overlay.read(dx, dy, dz);
            if (!overlay.loaded || (overlay.sturdyFaces >> (origin ^ 1) & 1) != 0)
                return NONE;
            water |= overlay.water;
        }
        if (!water && isSturdy(state, dx, dy, dz, origin ^ 1))
            return NONE;
        addNode(dx, dy, dz, origin, capacity, water, state);
        return nodeCount - 1;
    }

    private boolean canLeave(int node, int direction)
    {
        BlockState state = nodeState[node];
        return state != null && (nodeClosed[node] >> direction & 1) == 0 && !isSturdy(state, nodeX[node], nodeY[node], nodeZ[node], direction);
    }

    /**
     * To the sides, then to the edges and corners of the sides reached. The offsets are carried over between the edges, as in the
     * legacy engine, so a diagonal step can jump over a block. It can't go through a straight wall, but it could through the hull of a
     * turned ship: with ships around each step starts from the block before.
     * Opposite directions only differ by the last bit of their ordinal.
     */
    private void spread(int node, double airCost, double waterCost, double upCost)
    {
        int x = nodeX[node], y = nodeY[node], z = nodeZ[node];
        double capacity = nodeCapacity[node];
        double cost = nodeWater[node] ? waterCost : airCost;
        double costUp = cost * upCost;
        int back = nodeOrigin[node] ^ 1;
        boolean strict = overlay != null;

        for (int side = 0; side < 6; side++)
        {
            if (side == back || !canLeave(node, side))
                continue;
            int dx = x + STEP_X[side], dy = y + STEP_Y[side], dz = z + STEP_Z[side];
            int sideNode = reach(dx, dy, dz, side, capacity - SIDE * (side == UP ? costUp : cost));
            if (sideNode == NONE || !canLeave(sideNode, side))
                continue;

            for (int edge = 0; edge < 6; edge++)
            {
                if (edge >> 1 == side >> 1 || edge == back || strict && !canLeave(sideNode, edge))
                    continue;
                if (strict)
                {
                    dx = nodeX[sideNode];
                    dy = nodeY[sideNode];
                    dz = nodeZ[sideNode];
                }
                dx += STEP_X[edge];
                dy += STEP_Y[edge];
                dz += STEP_Z[edge];
                int edgeNode = reach(dx, dy, dz, edge, capacity - EDGE * (edge == UP ? costUp : cost));
                if (edgeNode == NONE || !canLeave(edgeNode, side))
                    continue;

                for (int corner = 0; corner < 6; corner++)
                {
                    if (corner >> 1 == edge >> 1 || corner >> 1 == side >> 1 || corner == back || strict && !canLeave(edgeNode, corner))
                        continue;
                    if (strict)
                    {
                        dx = nodeX[edgeNode];
                        dy = nodeY[edgeNode];
                        dz = nodeZ[edgeNode];
                    }
                    dx += STEP_X[corner];
                    dy += STEP_Y[corner];
                    dz += STEP_Z[corner];
                    reach(dx, dy, dz, corner, capacity - CORNER * (corner == UP ? costUp : cost));
                }
            }
        }
    }
}
