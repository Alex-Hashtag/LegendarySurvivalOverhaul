package sfiomn.legendarysurvivaloverhaul.common.integration.sable;

import dev.ryanhcode.sable.companion.ClientSubLevelAccess;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import sfiomn.legendarysurvivaloverhaul.common.ships.ShipPose;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the moving structures ("sub-levels") of Sable, the library of Create Aeronautics, through its companion API, which Sable
 * always includes. Only use it when Sable is loaded, through {@link sfiomn.legendarysurvivaloverhaul.common.ships.Ships}.
 */
public final class SableUtil
{
    private static final Vec3 X = new Vec3(1.0, 0.0, 0.0);
    private static final Vec3 Y = new Vec3(0.0, 1.0, 0.0);
    private static final Vec3 Z = new Vec3(0.0, 0.0, 1.0);

    private SableUtil()
    {
    }

    public static List<ShipPose> getShips(Level level, AABB box)
    {
        List<ShipPose> ships = null;
        for (SubLevelAccess subLevel : SableCompanion.INSTANCE.getAllIntersecting(level, new BoundingBox3d(box)))
        {
            if (ships == null)
                ships = new ArrayList<>();
            // A structure can be given several times, its heat must not count twice
            ShipPose ship = poseOf(subLevel);
            if (ships.stream().noneMatch(ship::isSameAs))
                ships.add(ship);
        }
        return ships == null ? List.of() : ships;
    }

    public static boolean isShipChunk(Level level, int chunkX, int chunkZ)
    {
        return SableCompanion.INSTANCE.isInPlotGrid(level, chunkX, chunkZ);
    }

    @Nullable
    public static ShipPose getOwner(Level level, BlockPos pos)
    {
        SubLevelAccess subLevel = SableCompanion.INSTANCE.getContaining(level, pos);
        return subLevel == null ? null : poseOf(subLevel);
    }

    @Nullable
    public static ShipPose getRenderedOwner(Level level, BlockPos pos, float partialTick)
    {
        SubLevelAccess subLevel = SableCompanion.INSTANCE.getContaining(level, pos);
        if (subLevel == null)
            return null;
        return poseOf(subLevel, subLevel instanceof ClientSubLevelAccess client ? client.renderPose(partialTick) : subLevel.logicalPose());
    }

    private static ShipPose poseOf(SubLevelAccess subLevel)
    {
        return poseOf(subLevel, subLevel.logicalPose());
    }

    private static ShipPose poseOf(SubLevelAccess subLevel, Pose3dc pose)
    {
        BoundingBox3dc box = subLevel.boundingBox();
        return new ShipPose(pose.transformNormal(X), pose.transformNormal(Y), pose.transformNormal(Z),
                pose.transformNormalInverse(X), pose.transformNormalInverse(Y), pose.transformNormalInverse(Z),
                vec(pose.rotationPoint()), vec(pose.position()),
                new AABB(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
    }

    private static Vec3 vec(Vector3dc vector)
    {
        return new Vec3(vector.x(), vector.y(), vector.z());
    }
}
