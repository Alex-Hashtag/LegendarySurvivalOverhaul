package sfiomn.legendarysurvivaloverhaul.common.ships;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.integration.sable.SableUtil;

import java.util.List;

/**
 * Access to the {@link ShipPose ships} of a level. Without a mod adding them there's never any, at no cost.
 */
public final class Ships
{
    // A player jumping or on a ladder is still aboard
    private static final int MAX_HEIGHT_ABOVE_DECK = 4;

    private Ships()
    {
    }

    public static boolean isLoaded()
    {
        return LegendarySurvivalOverhaul.sableLoaded;
    }

    /** @return the ships touching a box of the world */
    public static List<ShipPose> intersecting(Level level, AABB box)
    {
        return isLoaded() ? SableUtil.getShips(level, box) : List.of();
    }

    /** @return whether a chunk is the storage of a ship instead of a part of the world */
    public static boolean isShipChunk(Level level, int chunkX, int chunkZ)
    {
        return isLoaded() && SableUtil.isShipChunk(level, chunkX, chunkZ);
    }

    /** @return the ship a block is a part of, null if it's a block of the world */
    @Nullable
    public static ShipPose ownerOf(Level level, BlockPos pos)
    {
        return isLoaded() ? SableUtil.getOwner(level, pos) : null;
    }

    /** Same as {@link #ownerOf}, where the ship is drawn in this frame. Only for the client. */
    @Nullable
    public static ShipPose renderedOwnerOf(Level level, BlockPos pos, float partialTick)
    {
        return isLoaded() ? SableUtil.getRenderedOwner(level, pos, partialTick) : null;
    }

    /** @return the position in the world of a block which may be a part of a ship */
    public static BlockPos toWorld(Level level, BlockPos pos)
    {
        ShipPose ship = ownerOf(level, pos);
        return ship == null ? pos : BlockPos.containing(ship.toWorld(Vec3.atCenterOf(pos)));
    }

    /** @return the ship a point of the world is aboard of: in its bounds, with one of its blocks closely below */
    @Nullable
    public static ShipPose aboard(Level level, Vec3 point)
    {
        return isLoaded() ? aboard(level, point, intersecting(level, new AABB(point, point).inflate(0.5))) : null;
    }

    @Nullable
    public static ShipPose aboard(Level level, Vec3 point, List<ShipPose> ships)
    {
        for (ShipPose ship : ships)
        {
            if (!ship.bounds().inflate(1.0).contains(point))
                continue;
            BlockPos.MutableBlockPos pos = ship.blockAt(point).mutable();
            for (int i = 0; i <= MAX_HEIGHT_ABOVE_DECK; i++)
            {
                if (!level.getBlockState(pos).isAir())
                    return ship;
                pos.move(0, -1, 0);
            }
        }
        return null;
    }

    /**
     * @return whether a ship is above a point and stops the rain, same blocks as the rain in the world
     */
    public static boolean isCovered(Level level, Vec3 point)
    {
        if (!isLoaded())
            return false;

        for (ShipPose ship : intersecting(level, new AABB(point.x, point.y, point.z, point.x, level.getMaxBuildHeight() + 512.0, point.z)))
        {
            Vec3 top = new Vec3(point.x, ship.bounds().maxY + 1.0, point.z);
            if (top.y <= point.y)
                continue;
            boolean covered = BlockGetter.traverseBlocks(ship.toShip(point), ship.toShip(top), level, (blocks, pos) -> {
                BlockState state = blocks.getBlockState(pos);
                return !state.isAir() && Heightmap.Types.MOTION_BLOCKING.isOpaque().test(state) ? Boolean.TRUE : null;
            }, blocks -> Boolean.FALSE);
            if (covered)
                return true;
        }
        return false;
    }
}
